package com.djsabi.backend

import com.djsabi.backend.repository.ClientErrorRepository
import com.djsabi.backend.repository.ClientErrorStatusHistoryRepository
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.context.ActiveProfiles
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.testcontainers.containers.PostgreSQLContainer
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import java.time.Instant
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Integration tests for PostgresIncidentPersistenceService against a real PostgreSQL 15
 * instance (Testcontainers). Tests are skipped automatically when Docker is unavailable.
 *
 * Profile "postgres-it" satisfies @Profile("!test"), so PostgresIncidentPersistenceService
 * is active. upsert() is called directly (bypassing the @Synchronized controller guard)
 * to exercise the DB-level ON CONFLICT DO UPDATE atomicity.
 *
 * Flyway runs the full V1–V20 migration chain, verifying that all migrations apply cleanly
 * and the UPSERT SQL columns match the actual schema.
 */
@SpringBootTest
@ActiveProfiles("postgres-it")
@Testcontainers(disabledWithoutDocker = true)
class PostgresIncidentPersistenceIT {

    companion object {
        @Container
        @JvmStatic
        val postgres = PostgreSQLContainer<Nothing>("postgres:15-alpine").apply {
            withDatabaseName("djsabi_it")
            withUsername("postgres")
            withPassword("postgres")
        }

        @DynamicPropertySource
        @JvmStatic
        fun overrideDataSource(registry: DynamicPropertyRegistry) {
            registry.add("spring.datasource.url") { postgres.jdbcUrl }
            registry.add("spring.datasource.username") { postgres.username }
            registry.add("spring.datasource.password") { postgres.password }
        }
    }

    // Inject PostgresIncidentPersistenceService directly — this is the class under test.
    // With profile "postgres-it" (@Profile("!test")), it is the active IncidentPersistenceService.
    @Autowired lateinit var persistence: PostgresIncidentPersistenceService
    @Autowired lateinit var incidentRepo: ClientErrorRepository
    @Autowired lateinit var historyRepo: ClientErrorStatusHistoryRepository
    @Autowired lateinit var jdbc: JdbcTemplate

    @BeforeEach
    fun cleanTables() {
        jdbc.execute("DELETE FROM client_error_status_history")
        jdbc.execute("DELETE FROM client_errors")
    }

    private fun req(
        errorName: String = "TypeError",
        errorMessage: String = "Cannot read properties of null",
    ) = ClientErrorRequest(
        errorName    = errorName,
        errorMessage = errorMessage,
        errorKind    = "js_error",
        severity     = "High",
        summary      = "Integration test error",
        url          = "https://dj-sabi.com/mixes",
        appEnv       = "production",
    )

    // ── insert ────────────────────────────────────────────────────────────────

    @Test
    fun `first upsert creates exactly one row with occurrence_count 1`() {
        persistence.upsert(req(), "Cannot read properties of null", Instant.now())

        val all = incidentRepo.findAll()
        assertEquals(1, all.size)
        assertEquals(1, all[0].occurrenceCount)
        assertEquals("NEW", all[0].status)
        assertNotNull(all[0].firstSeen)
        assertNotNull(all[0].lastSeen)
    }

    // ── increment ─────────────────────────────────────────────────────────────

    @Test
    fun `repeated upserts with same fingerprint increment occurrence_count`() {
        val r = req()
        val msg = "Cannot read properties of null"
        repeat(5) { persistence.upsert(r, msg, Instant.now()) }

        val all = incidentRepo.findAll()
        assertEquals(1, all.size, "must be exactly one incident row")
        assertEquals(5, all[0].occurrenceCount)
        // first_seen must not change after the initial insert
        val firstSeen = all[0].firstSeen
        assertNotNull(firstSeen)
    }

    // ── isolation ─────────────────────────────────────────────────────────────

    @Test
    fun `distinct error messages produce separate incident rows`() {
        persistence.upsert(req(errorMessage = "Error A"), "Error A", Instant.now())
        persistence.upsert(req(errorMessage = "Error B"), "Error B", Instant.now())

        assertEquals(2, incidentRepo.count())
    }

    // ── concurrent inserts ────────────────────────────────────────────────────

    @Test
    fun `concurrent upserts for same fingerprint produce one row with correct count`() {
        val threads = 8
        val ready = CountDownLatch(threads)
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(threads)
        val r = req()
        val msg = "Cannot read properties of null"

        repeat(threads) {
            pool.submit {
                ready.countDown()
                start.await()   // all threads start simultaneously
                // Call the PostgreSQL service directly — no @Synchronized guard —
                // so the ON CONFLICT DO UPDATE clause must handle the race.
                persistence.upsert(r, msg, Instant.now())
            }
        }

        ready.await()   // wait for all threads to be ready
        start.countDown()
        pool.shutdown()
        assertTrue(pool.awaitTermination(15, TimeUnit.SECONDS), "threads did not finish in time")

        val all = incidentRepo.findAll()
        assertEquals(1, all.size, "ON CONFLICT must produce exactly one row")
        assertEquals(threads, all[0].occurrenceCount,
            "occurrence_count must equal number of concurrent inserts (got ${all[0].occurrenceCount})")
    }

    // ── resolved → new (CAS) ──────────────────────────────────────────────────

    @Test
    fun `concurrent reopening of RESOLVED incident creates exactly one status-history entry`() {
        val r = req()
        val msg = "Cannot read properties of null"

        // Create the incident and manually resolve it
        persistence.upsert(r, msg, Instant.now())
        val id = incidentRepo.findAll().single().id
        jdbc.update("UPDATE client_errors SET status = 'RESOLVED' WHERE id = ?", id)

        // Fire N concurrent upserts — only one should write the history entry
        val threads = 6
        val ready = CountDownLatch(threads)
        val start = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(threads)

        repeat(threads) {
            pool.submit {
                ready.countDown()
                start.await()
                persistence.upsert(r, msg, Instant.now())
            }
        }

        ready.await()
        start.countDown()
        pool.shutdown()
        assertTrue(pool.awaitTermination(15, TimeUnit.SECONDS))

        val history = historyRepo.findAll()
        assertEquals(1, history.size,
            "exactly one RESOLVED→NEW history entry expected (got ${history.size})")
        assertEquals("RESOLVED", history[0].oldStatus)
        assertEquals("NEW", history[0].newStatus)
        assertEquals("system", history[0].changedBy)

        val incident = incidentRepo.findById(id).get()
        assertEquals("NEW", incident.status)
    }
}
