package com.djsabi.backend

import com.djsabi.backend.model.ExternalMix
import com.djsabi.backend.repository.ExternalMixRepository
import jakarta.servlet.http.HttpServletRequest
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.*

data class ExternalMixRequest(
    val embedUrl: String,
    val title: String,
    val year: Int,
    val style: String,
    val event: String,
    val city: String
)

// Package-level so it can be unit-tested without Spring context.
internal fun toYouTubeEmbedUrl(raw: String): String {
    val url = raw.trim()
    return try {
        val parsed = java.net.URI(url)
        val host = parsed.host ?: ""
        val path = parsed.path ?: ""

        if (!host.contains("youtube.com") && host != "youtu.be") return url

        val videoId: String? = when {
            host == "youtu.be" ->
                path.trimStart('/').substringBefore("?").substringBefore("/").takeIf { it.isNotBlank() }
            path.startsWith("/watch") -> {
                val query = parsed.query ?: ""
                val params = query.split("&").associate {
                    val kv = it.split("=", limit = 2)
                    kv[0] to kv.getOrElse(1) { "" }
                }
                params["v"]?.takeIf { it.isNotBlank() }
            }
            path.startsWith("/shorts/") ->
                path.removePrefix("/shorts/").substringBefore("/").substringBefore("?").takeIf { it.isNotBlank() }
            path.startsWith("/live/") ->
                path.removePrefix("/live/").substringBefore("/").substringBefore("?").takeIf { it.isNotBlank() }
            path.startsWith("/embed/") ->
                path.removePrefix("/embed/").substringBefore("/").substringBefore("?").takeIf { it.isNotBlank() }
            else -> null
        }

        if (!videoId.isNullOrBlank()) "https://www.youtube.com/embed/$videoId" else url
    } catch (_: Exception) {
        url
    }
}

@RestController
@RequestMapping("/api/admin/external-mixes")
class AdminExternalMixController(
    private val repo: ExternalMixRepository,
    private val authService: AdminAuthService
) {

    private fun authorized(req: HttpServletRequest): Boolean {
        val header = req.getHeader("Authorization") ?: return false
        val token = header.removePrefix("Bearer ").trim()
        return authService.isValid(token)
    }

    private fun detectType(url: String) = when {
        url.contains("youtube.com") || url.contains("youtu.be") -> "youtube"
        url.contains("soundcloud.com") -> "soundcloud"
        url.contains("mixcloud.com") -> "mixcloud"
        else -> "other"
    }

    private fun toEmbedUrl(raw: String): String {
        val url = raw.trim()
        return try {
            val parsed = java.net.URI(url)
            val host = parsed.host ?: ""
            when {
                host.contains("youtube.com") || host == "youtu.be" -> toYouTubeEmbedUrl(url)
                host.contains("mixcloud.com") && !host.contains("player-widget") && !url.contains("widget/iframe") -> {
                    val path = parsed.path
                    "https://player-widget.mixcloud.com/widget/iframe/?hide_cover=1&feed=${java.net.URLEncoder.encode(path, "UTF-8")}"
                }
                host.contains("soundcloud.com") && !host.startsWith("w.") ->
                    "https://w.soundcloud.com/player/?url=${java.net.URLEncoder.encode(url, "UTF-8")}&color=%23ff5500&auto_play=false&hide_related=false&show_comments=false&show_user=true"
                else -> url
            }
        } catch (_: Exception) {
            url
        }
    }

    private fun toResponse(m: ExternalMix) =
        ExternalMixResponse(m.id, m.embedUrl, m.embedType, m.title, m.year, m.style, m.event, m.city, m.homeFeatured, m.homeDisplayOrder)

    @GetMapping
    fun list(req: HttpServletRequest): ResponseEntity<List<ExternalMixResponse>> {
        if (!authorized(req)) return ResponseEntity.status(401).build()
        return ResponseEntity.ok(repo.findAllByOrderByYearDesc().map { toResponse(it) })
    }

    @PostMapping
    fun create(@RequestBody body: ExternalMixRequest, req: HttpServletRequest): ResponseEntity<ExternalMixResponse> {
        if (!authorized(req)) return ResponseEntity.status(401).build()
        val embedUrl = toEmbedUrl(body.embedUrl)
        val mix = repo.save(
            ExternalMix(
                embedUrl = embedUrl,
                embedType = detectType(embedUrl),
                title = body.title.trim(),
                year = body.year,
                style = body.style.trim(),
                event = body.event.trim(),
                city = body.city.trim()
            )
        )
        return ResponseEntity.ok(toResponse(mix))
    }

    @PutMapping("/{id}")
    fun update(@PathVariable id: Long, @RequestBody body: ExternalMixRequest, req: HttpServletRequest): ResponseEntity<ExternalMixResponse> {
        if (!authorized(req)) return ResponseEntity.status(401).build()
        val mix = repo.findById(id).orElse(null) ?: return ResponseEntity.notFound().build()
        val embedUrl = toEmbedUrl(body.embedUrl)
        mix.embedUrl = embedUrl
        mix.embedType = detectType(embedUrl)
        mix.title = body.title.trim()
        mix.year = body.year
        mix.style = body.style.trim()
        mix.event = body.event.trim()
        mix.city = body.city.trim()
        return ResponseEntity.ok(toResponse(repo.save(mix)))
    }

    @PatchMapping("/{id}/featured")
    fun toggleFeatured(@PathVariable id: Long, req: HttpServletRequest): ResponseEntity<ExternalMixResponse> {
        if (!authorized(req)) return ResponseEntity.status(401).build()
        val mix = repo.findById(id).orElse(null) ?: return ResponseEntity.notFound().build()
        mix.homeFeatured = !mix.homeFeatured
        return ResponseEntity.ok(toResponse(repo.save(mix)))
    }

    data class HomeOrderRequest(val order: Int)

    @PatchMapping("/{id}/home-order")
    fun setHomeOrder(@PathVariable id: Long, @RequestBody body: HomeOrderRequest, req: HttpServletRequest): ResponseEntity<ExternalMixResponse> {
        if (!authorized(req)) return ResponseEntity.status(401).build()
        val mix = repo.findById(id).orElse(null) ?: return ResponseEntity.notFound().build()
        mix.homeDisplayOrder = body.order
        return ResponseEntity.ok(toResponse(repo.save(mix)))
    }

    @DeleteMapping("/{id}")
    fun delete(@PathVariable id: Long, req: HttpServletRequest): ResponseEntity<Void> {
        if (!authorized(req)) return ResponseEntity.status(401).build()
        if (!repo.existsById(id)) return ResponseEntity.notFound().build()
        repo.deleteById(id)
        return ResponseEntity.noContent().build()
    }
}
