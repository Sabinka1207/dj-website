package com.djsabi.backend

import com.djsabi.backend.model.ClientError
import com.djsabi.backend.model.ClientErrorStatusHistory
import com.djsabi.backend.repository.ClientErrorRepository
import com.djsabi.backend.repository.ClientErrorStatusHistoryRepository
import com.fasterxml.jackson.databind.ObjectMapper
import org.slf4j.LoggerFactory
import org.springframework.context.annotation.Profile
import org.springframework.jdbc.core.JdbcTemplate
import org.springframework.stereotype.Service
import java.sql.Timestamp
import java.time.Instant

/**
 * Atomically upserts a client error incident and handles the RESOLVED → NEW re-open flow.
 *
 * Two implementations:
 *  - PostgreSQL (default): uses INSERT … ON CONFLICT DO UPDATE for true atomicity under
 *    concurrent requests across any number of JVM instances.
 *  - H2 / test: uses JPA find-then-save which is correct under the @Synchronized guard on
 *    ClientErrorController and safe for the single-process test environment.
 */
interface IncidentPersistenceService {
    fun upsert(body: ClientErrorRequest, effectiveMessage: String, now: Instant)
}

// ── PostgreSQL implementation ─────────────────────────────────────────────────

@Service
@Profile("!test")
class PostgresIncidentPersistenceService(
    private val jdbc: JdbcTemplate,
    private val historyRepo: ClientErrorStatusHistoryRepository,
    private val objectMapper: ObjectMapper,
) : IncidentPersistenceService {

    private val log = LoggerFactory.getLogger(PostgresIncidentPersistenceService::class.java)

    override fun upsert(body: ClientErrorRequest, effectiveMessage: String, now: Instant) {
        val fingerprint = fingerprintOf(body, effectiveMessage)
        val breadcrumbsJson = breadcrumbsJson(body, objectMapper)
        val nowTs = Timestamp.from(now)

        // Atomic upsert — PostgreSQL guarantees the DO UPDATE is atomic with the INSERT,
        // so concurrent requests with the same fingerprint never double-insert.
        jdbc.update(UPSERT_SQL,
            fingerprint,
            body.errorName.take(255), effectiveMessage, body.errorKind.take(100),
            body.severity.take(50), body.summary,
            body.possibleCause, body.action.take(255), body.sourceFile,
            body.stack.ifBlank { null },
            nowTs, nowTs,
            body.url.take(2000), body.appVersion.take(100), body.gitCommit.take(100),
            body.appEnv.take(50),
            body.browserName.take(100), body.browserVersion.take(100),
            body.os.take(100), body.deviceType.take(50),
            body.language.take(20), body.timezone.take(100),
            body.isLikelyBot, body.botConfidence.take(20),
            body.sessionId.take(255), body.authState.take(50),
            breadcrumbsJson,
            nowTs, nowTs,
        )

        // Conditionally re-open RESOLVED incidents. The WHERE clause is a CAS operation —
        // at most one concurrent caller succeeds the UPDATE.
        val reopened = jdbc.update(
            "UPDATE client_errors SET status = 'NEW', updated_at = ? WHERE fingerprint = ? AND status = 'RESOLVED'",
            nowTs, fingerprint,
        )
        if (reopened > 0) {
            val incidentId = jdbc.queryForObject(
                "SELECT id FROM client_errors WHERE fingerprint = ?",
                Long::class.java, fingerprint,
            )!!
            log.info("Incident re-opened after new occurrence [id={} fingerprint-prefix={}]",
                incidentId, fingerprint.take(16))
            historyRepo.save(ClientErrorStatusHistory(
                incidentId = incidentId,
                oldStatus  = "RESOLVED",
                newStatus  = "NEW",
                changedBy  = "system",
                changedAt  = now,
                note       = "Re-opened: new occurrence after resolution",
            ))
        }
    }

    companion object {
        private val UPSERT_SQL = """
            INSERT INTO client_errors (
                fingerprint, status,
                error_name, error_message, error_kind, severity, summary,
                possible_cause, action, source_file, stack_trace,
                first_seen, last_seen, occurrence_count,
                url, app_version, git_commit, app_env,
                browser_name, browser_version, os, device_type,
                language, timezone, is_likely_bot, bot_confidence,
                session_id, auth_state, breadcrumbs_json,
                created_at, updated_at
            ) VALUES (
                ?, 'NEW',
                ?, ?, ?, ?, ?,
                ?, ?, ?, ?,
                ?, ?, 1,
                ?, ?, ?, ?,
                ?, ?, ?, ?,
                ?, ?, ?, ?,
                ?, ?, ?,
                ?, ?
            )
            ON CONFLICT (fingerprint) DO UPDATE SET
                occurrence_count = client_errors.occurrence_count + 1,
                last_seen        = EXCLUDED.last_seen,
                url              = EXCLUDED.url,
                app_version      = EXCLUDED.app_version,
                git_commit       = EXCLUDED.git_commit,
                app_env          = EXCLUDED.app_env,
                browser_name     = EXCLUDED.browser_name,
                browser_version  = EXCLUDED.browser_version,
                os               = EXCLUDED.os,
                device_type      = EXCLUDED.device_type,
                is_likely_bot    = EXCLUDED.is_likely_bot,
                bot_confidence   = EXCLUDED.bot_confidence,
                session_id       = EXCLUDED.session_id,
                auth_state       = EXCLUDED.auth_state,
                breadcrumbs_json = EXCLUDED.breadcrumbs_json,
                updated_at       = EXCLUDED.updated_at
        """.trimIndent()
    }
}

// ── H2 / test implementation ──────────────────────────────────────────────────

@Service
@Profile("test")
class H2IncidentPersistenceService(
    private val incidentRepo: ClientErrorRepository,
    private val historyRepo: ClientErrorStatusHistoryRepository,
    private val objectMapper: ObjectMapper,
) : IncidentPersistenceService {

    override fun upsert(body: ClientErrorRequest, effectiveMessage: String, now: Instant) {
        val fingerprint = fingerprintOf(body, effectiveMessage)
        val breadcrumbsJson = breadcrumbsJson(body, objectMapper)

        val existing = incidentRepo.findByFingerprint(fingerprint)
        if (existing == null) {
            incidentRepo.save(ClientError(
                fingerprint     = fingerprint,
                status          = "NEW",
                errorName       = body.errorName.take(255),
                errorMessage    = effectiveMessage,
                errorKind       = body.errorKind.take(100),
                severity        = body.severity.take(50),
                summary         = body.summary,
                possibleCause   = body.possibleCause,
                action          = body.action.take(255),
                sourceFile      = body.sourceFile,
                stackTrace      = body.stack.ifBlank { null },
                firstSeen       = now,
                lastSeen        = now,
                occurrenceCount = 1,
                url             = body.url.take(2000),
                appVersion      = body.appVersion.take(100),
                gitCommit       = body.gitCommit.take(100),
                appEnv          = body.appEnv.take(50),
                browserName     = body.browserName.take(100),
                browserVersion  = body.browserVersion.take(100),
                os              = body.os.take(100),
                deviceType      = body.deviceType.take(50),
                language        = body.language.take(20),
                timezone        = body.timezone.take(100),
                isLikelyBot     = body.isLikelyBot,
                botConfidence   = body.botConfidence.take(20),
                sessionId       = body.sessionId.take(255),
                authState       = body.authState.take(50),
                breadcrumbsJson = breadcrumbsJson,
            ))
        } else {
            existing.occurrenceCount++
            existing.lastSeen        = now
            existing.url             = body.url.take(2000)
            existing.appVersion      = body.appVersion.take(100)
            existing.gitCommit       = body.gitCommit.take(100)
            existing.appEnv          = body.appEnv.take(50)
            existing.browserName     = body.browserName.take(100)
            existing.browserVersion  = body.browserVersion.take(100)
            existing.os              = body.os.take(100)
            existing.deviceType      = body.deviceType.take(50)
            existing.isLikelyBot     = body.isLikelyBot
            existing.botConfidence   = body.botConfidence.take(20)
            existing.sessionId       = body.sessionId.take(255)
            existing.authState       = body.authState.take(50)
            existing.breadcrumbsJson = breadcrumbsJson
            existing.updatedAt       = now

            if (existing.status == "RESOLVED") {
                existing.status = "NEW"
                incidentRepo.save(existing)
                historyRepo.save(ClientErrorStatusHistory(
                    incidentId = existing.id,
                    oldStatus  = "RESOLVED",
                    newStatus  = "NEW",
                    changedBy  = "system",
                    changedAt  = now,
                    note       = "Re-opened: new occurrence after resolution",
                ))
            } else {
                incidentRepo.save(existing)
            }
        }
    }
}

// ── shared helpers ────────────────────────────────────────────────────────────

internal fun fingerprintOf(body: ClientErrorRequest, effectiveMessage: String): String =
    body.errorId.takeIf { it.isNotBlank() }
        ?: sha256hex("${body.errorName}:${effectiveMessage.take(120)}")

private fun sha256hex(key: String): String {
    val bytes = java.security.MessageDigest.getInstance("SHA-256").digest(key.toByteArray())
    return bytes.joinToString("") { "%02x".format(it) }.take(64)
}

internal fun breadcrumbsJson(body: ClientErrorRequest, objectMapper: ObjectMapper): String? =
    if (body.breadcrumbs.isNotEmpty()) objectMapper.writeValueAsString(body.breadcrumbs) else null
