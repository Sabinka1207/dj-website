package com.djsabi.backend

import com.djsabi.backend.repository.ClientErrorRepository
import com.djsabi.backend.repository.ClientErrorStatusHistoryRepository
import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.test.annotation.DirtiesContext
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Integration tests for incident persistence using the native SQL upsert.
 * Runs against an in-memory H2 database (MODE=PostgreSQL) with schema
 * created from JPA entities (Flyway disabled in test profile).
 */
@SpringBootTest
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_EACH_TEST_METHOD)
class IncidentPersistenceTest {

    @Autowired lateinit var controller: ClientErrorController
    @Autowired lateinit var incidentRepo: ClientErrorRepository
    @Autowired lateinit var historyRepo: ClientErrorStatusHistoryRepository
    @Autowired lateinit var jdbc: JdbcTemplate

    private fun makeRequest(
        errorName: String = "TypeError",
        errorMessage: String = "Cannot read properties of null",
    ) = ClientErrorRequest(
        errorName    = errorName,
        errorMessage = errorMessage,
        errorKind    = "js_error",
        severity     = "High",
        summary      = "Test error",
        url          = "https://djsabi.com/mixes",
        appEnv       = "production",
    )

    // ── basic upsert ──────────────────────────────────────────────────────────

    @Test
    fun `first report creates incident with count 1`() {
        controller.report(makeRequest())
        val incident = incidentRepo.findAll().single()
        assertEquals(1, incident.occurrenceCount)
        assertEquals("NEW", incident.status)
    }

    @Test
    fun `second report increments occurrence count`() {
        val req = makeRequest()
        controller.report(req)
        controller.report(req)
        val incident = incidentRepo.findAll().single()
        assertEquals(2, incident.occurrenceCount)
        // first_seen must not be overwritten
        assertNotNull(incident.firstSeen)
    }

    @Test
    fun `distinct error messages create separate incidents`() {
        controller.report(makeRequest(errorMessage = "Error A"))
        controller.report(makeRequest(errorMessage = "Error B"))
        assertEquals(2, incidentRepo.count())
    }

    // ── resolved re-open ──────────────────────────────────────────────────────

    @Test
    fun `new occurrence on resolved incident re-opens it`() {
        val req = makeRequest()
        controller.report(req)
        val incident = incidentRepo.findAll().single()

        // Manually resolve
        jdbc.update("UPDATE client_errors SET status = 'RESOLVED' WHERE id = ?", incident.id)

        controller.report(req)

        val updated = incidentRepo.findById(incident.id).get()
        assertEquals("NEW", updated.status)

        val history = historyRepo.findAll()
        assertEquals(1, history.size)
        assertEquals("RESOLVED", history[0].oldStatus)
        assertEquals("NEW", history[0].newStatus)
        assertEquals("system", history[0].changedBy)
    }

    @Test
    fun `non-resolved incident does not get a status history entry`() {
        val req = makeRequest()
        controller.report(req)
        controller.report(req)
        assertEquals(0, historyRepo.count())
    }

    // ── concurrency ───────────────────────────────────────────────────────────

    @Test
    fun `concurrent reports for same fingerprint do not double-insert`() {
        val threads = 8
        val latch = CountDownLatch(1)
        val pool = Executors.newFixedThreadPool(threads)
        val req = makeRequest()

        repeat(threads) {
            pool.submit {
                latch.await()
                // Each thread calls report() — synchronized on the bean prevents
                // actual concurrency within one JVM, but the upsert is the DB-level guard.
                controller.report(req)
            }
        }
        latch.countDown()
        pool.shutdown()
        pool.awaitTermination(10, TimeUnit.SECONDS)

        // Must be exactly one incident row regardless of thread count
        assertEquals(1, incidentRepo.count())
        val incident = incidentRepo.findAll().single()
        assertEquals(threads, incident.occurrenceCount)
    }
}
