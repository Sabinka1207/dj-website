package com.djsabi.backend

import com.djsabi.backend.model.ClientErrorStatusHistory
import com.djsabi.backend.repository.ClientErrorRepository
import com.djsabi.backend.repository.ClientErrorStatusHistoryRepository
import jakarta.servlet.http.HttpServletRequest
import org.springframework.data.domain.PageRequest
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.*
import java.time.Instant

private val VALID_STATUSES = setOf("NEW", "REVIEWED", "ACTION_REQUIRED", "IN_PROGRESS", "RESOLVED")

@RestController
@RequestMapping("/api/admin/incidents")
class AdminIncidentController(
    private val repo: ClientErrorRepository,
    private val historyRepo: ClientErrorStatusHistoryRepository,
    private val authService: AdminAuthService,
) {

    private fun authorized(req: HttpServletRequest): Boolean {
        val header = req.getHeader("Authorization") ?: return false
        val token = header.removePrefix("Bearer ").trim()
        return authService.isValid(token)
    }

    data class IncidentSummary(
        val id: Long,
        val fingerprint: String,
        val status: String,
        val errorKind: String,
        val severity: String,
        val summary: String,
        val errorName: String,
        val errorMessage: String,
        val occurrenceCount: Int,
        val firstSeen: Instant,
        val lastSeen: Instant,
        val url: String,
        val browserName: String,
        val os: String,
        val deviceType: String,
        val appVersion: String,
        val gitCommit: String,
        val isLikelyBot: Boolean,
    )

    data class IncidentDetail(
        val id: Long,
        val fingerprint: String,
        val status: String,
        val errorKind: String,
        val severity: String,
        val summary: String,
        val possibleCause: String,
        val action: String,
        val errorName: String,
        val errorMessage: String,
        val sourceFile: String,
        val stackTrace: String?,
        val occurrenceCount: Int,
        val firstSeen: Instant,
        val lastSeen: Instant,
        val url: String,
        val appVersion: String,
        val gitCommit: String,
        val appEnv: String,
        val browserName: String,
        val browserVersion: String,
        val os: String,
        val deviceType: String,
        val language: String,
        val timezone: String,
        val isLikelyBot: Boolean,
        val botConfidence: String,
        val sessionId: String,
        val authState: String,
        val breadcrumbsJson: String?,
        val notes: String?,
        val createdAt: Instant,
        val updatedAt: Instant,
        val history: List<StatusHistoryEntry>,
    )

    data class StatusHistoryEntry(
        val id: Long,
        val oldStatus: String?,
        val newStatus: String,
        val changedBy: String?,
        val changedAt: Instant,
        val note: String?,
    )

    data class StatusCounts(
        val NEW: Long,
        val REVIEWED: Long,
        val ACTION_REQUIRED: Long,
        val IN_PROGRESS: Long,
        val RESOLVED: Long,
        val total: Long,
    )

    @GetMapping
    fun list(
        @RequestParam(required = false) status: String?,
        @RequestParam(defaultValue = "0") page: Int,
        @RequestParam(defaultValue = "50") size: Int,
        req: HttpServletRequest,
    ): ResponseEntity<Map<String, Any>> {
        if (!authorized(req)) return ResponseEntity.status(401).build()
        val effectiveStatus = status?.uppercase()?.takeIf { it in VALID_STATUSES }
        val pageable = PageRequest.of(page, size.coerceIn(1, 200))
        val results = repo.findByStatusOrderByLastSeenDesc(effectiveStatus, pageable)
        val items = results.content.map { e ->
            IncidentSummary(
                id = e.id,
                fingerprint = e.fingerprint,
                status = e.status,
                errorKind = e.errorKind,
                severity = e.severity,
                summary = e.summary,
                errorName = e.errorName,
                errorMessage = e.errorMessage.take(200),
                occurrenceCount = e.occurrenceCount,
                firstSeen = e.firstSeen,
                lastSeen = e.lastSeen,
                url = e.url,
                browserName = e.browserName,
                os = e.os,
                deviceType = e.deviceType,
                appVersion = e.appVersion,
                gitCommit = e.gitCommit,
                isLikelyBot = e.isLikelyBot,
            )
        }
        return ResponseEntity.ok(
            mapOf(
                "items" to items,
                "totalElements" to results.totalElements,
                "totalPages" to results.totalPages,
                "page" to page,
            )
        )
    }

    @GetMapping("/counts")
    fun counts(req: HttpServletRequest): ResponseEntity<StatusCounts> {
        if (!authorized(req)) return ResponseEntity.status(401).build()
        return ResponseEntity.ok(
            StatusCounts(
                NEW = repo.countByStatus("NEW"),
                REVIEWED = repo.countByStatus("REVIEWED"),
                ACTION_REQUIRED = repo.countByStatus("ACTION_REQUIRED"),
                IN_PROGRESS = repo.countByStatus("IN_PROGRESS"),
                RESOLVED = repo.countByStatus("RESOLVED"),
                total = repo.count(),
            )
        )
    }

    @GetMapping("/{id}")
    fun detail(@PathVariable id: Long, req: HttpServletRequest): ResponseEntity<IncidentDetail> {
        if (!authorized(req)) return ResponseEntity.status(401).build()
        val e = repo.findById(id).orElse(null) ?: return ResponseEntity.notFound().build()
        val history = historyRepo.findByIncidentIdOrderByChangedAtDesc(id).map { h ->
            StatusHistoryEntry(h.id, h.oldStatus, h.newStatus, h.changedBy, h.changedAt, h.note)
        }
        return ResponseEntity.ok(
            IncidentDetail(
                id = e.id,
                fingerprint = e.fingerprint,
                status = e.status,
                errorKind = e.errorKind,
                severity = e.severity,
                summary = e.summary,
                possibleCause = e.possibleCause,
                action = e.action,
                errorName = e.errorName,
                errorMessage = e.errorMessage,
                sourceFile = e.sourceFile,
                stackTrace = e.stackTrace,
                occurrenceCount = e.occurrenceCount,
                firstSeen = e.firstSeen,
                lastSeen = e.lastSeen,
                url = e.url,
                appVersion = e.appVersion,
                gitCommit = e.gitCommit,
                appEnv = e.appEnv,
                browserName = e.browserName,
                browserVersion = e.browserVersion,
                os = e.os,
                deviceType = e.deviceType,
                language = e.language,
                timezone = e.timezone,
                isLikelyBot = e.isLikelyBot,
                botConfidence = e.botConfidence,
                sessionId = e.sessionId,
                authState = e.authState,
                breadcrumbsJson = e.breadcrumbsJson,
                notes = e.notes,
                createdAt = e.createdAt,
                updatedAt = e.updatedAt,
                history = history,
            )
        )
    }

    data class StatusChangeRequest(val status: String, val note: String? = null)

    @PatchMapping("/{id}/status")
    fun changeStatus(
        @PathVariable id: Long,
        @RequestBody body: StatusChangeRequest,
        req: HttpServletRequest,
    ): ResponseEntity<Void> {
        if (!authorized(req)) return ResponseEntity.status(401).build()
        val newStatus = body.status.uppercase()
        if (newStatus !in VALID_STATUSES) return ResponseEntity.badRequest().build()
        val e = repo.findById(id).orElse(null) ?: return ResponseEntity.notFound().build()
        val oldStatus = e.status
        if (oldStatus == newStatus) return ResponseEntity.ok().build()
        e.status = newStatus
        e.updatedAt = Instant.now()
        repo.save(e)
        historyRepo.save(
            ClientErrorStatusHistory(
                incidentId = id,
                oldStatus = oldStatus,
                newStatus = newStatus,
                changedBy = "admin",
                changedAt = Instant.now(),
                note = body.note?.takeIf { it.isNotBlank() },
            )
        )
        return ResponseEntity.ok().build()
    }

    data class NotesRequest(val notes: String)

    @PatchMapping("/{id}/notes")
    fun updateNotes(
        @PathVariable id: Long,
        @RequestBody body: NotesRequest,
        req: HttpServletRequest,
    ): ResponseEntity<Void> {
        if (!authorized(req)) return ResponseEntity.status(401).build()
        val e = repo.findById(id).orElse(null) ?: return ResponseEntity.notFound().build()
        e.notes = body.notes.take(10000)
        e.updatedAt = Instant.now()
        repo.save(e)
        return ResponseEntity.ok().build()
    }

    @DeleteMapping("/{id}")
    fun delete(@PathVariable id: Long, req: HttpServletRequest): ResponseEntity<Void> {
        if (!authorized(req)) return ResponseEntity.status(401).build()
        if (!repo.existsById(id)) return ResponseEntity.notFound().build()
        repo.deleteById(id)
        return ResponseEntity.noContent().build()
    }
}
