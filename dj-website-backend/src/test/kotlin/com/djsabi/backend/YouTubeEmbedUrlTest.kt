package com.djsabi.backend

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class YouTubeEmbedUrlTest {

    private fun embed(url: String) = toYouTubeEmbedUrl(url)
    private fun expect(id: String) = "https://www.youtube.com/embed/$id"

    // ── standard watch URLs ───────────────────────────────────────────────────

    @Test fun `watch url converts correctly`() =
        assertEquals(expect("dQw4w9WgXcQ"), embed("https://www.youtube.com/watch?v=dQw4w9WgXcQ"))

    @Test fun `watch url with leading extra param`() =
        assertEquals(expect("dQw4w9WgXcQ"), embed("https://www.youtube.com/watch?feature=shared&v=dQw4w9WgXcQ"))

    @Test fun `watch url with trailing extra params`() =
        assertEquals(expect("dQw4w9WgXcQ"), embed("https://www.youtube.com/watch?v=dQw4w9WgXcQ&list=PLxxx&index=1"))

    @Test fun `watch url with si tracking param`() =
        assertEquals(expect("dQw4w9WgXcQ"), embed("https://www.youtube.com/watch?v=dQw4w9WgXcQ&si=AAAAAAAAAAAA"))

    // ── youtu.be short links ──────────────────────────────────────────────────

    @Test fun `youtu be short link`() =
        assertEquals(expect("dQw4w9WgXcQ"), embed("https://youtu.be/dQw4w9WgXcQ"))

    @Test fun `youtu be with time param`() =
        assertEquals(expect("dQw4w9WgXcQ"), embed("https://youtu.be/dQw4w9WgXcQ?t=42"))

    @Test fun `youtu be with si tracking param`() =
        assertEquals(expect("dQw4w9WgXcQ"), embed("https://youtu.be/dQw4w9WgXcQ?si=AAAAAAAAAAAA"))

    // ── shorts ────────────────────────────────────────────────────────────────

    @Test fun `shorts url converts correctly`() =
        assertEquals(expect("dQw4w9WgXcQ"), embed("https://www.youtube.com/shorts/dQw4w9WgXcQ"))

    @Test fun `shorts url with query params`() =
        assertEquals(expect("dQw4w9WgXcQ"), embed("https://www.youtube.com/shorts/dQw4w9WgXcQ?si=AAAAAAAAAAAA"))

    // ── live ──────────────────────────────────────────────────────────────────

    @Test fun `live url converts correctly`() =
        assertEquals(expect("dQw4w9WgXcQ"), embed("https://www.youtube.com/live/dQw4w9WgXcQ"))

    @Test fun `live url with query params`() =
        assertEquals(expect("dQw4w9WgXcQ"), embed("https://www.youtube.com/live/dQw4w9WgXcQ?si=AAAAAAAAAAAA"))

    // ── already-converted embed URLs ──────────────────────────────────────────

    @Test fun `embed url is normalised idempotently`() =
        assertEquals(expect("dQw4w9WgXcQ"), embed("https://www.youtube.com/embed/dQw4w9WgXcQ"))

    @Test fun `embed url with autoplay param is normalised`() =
        assertEquals(expect("dQw4w9WgXcQ"), embed("https://www.youtube.com/embed/dQw4w9WgXcQ?autoplay=1"))

    // ── invalid / degenerate inputs ───────────────────────────────────────────

    @Test fun `watch url with no v param returns url unchanged`() {
        val url = "https://www.youtube.com/watch?list=PLxxx"
        assertEquals(url, embed(url))
    }

    @Test fun `non-youtube url is returned unchanged`() {
        val url = "https://soundcloud.com/artist/track"
        assertEquals(url, embed(url))
    }

    @Test fun `empty string returns empty string`() =
        assertEquals("", embed(""))

    @Test fun `malformed url is returned unchanged`() {
        val url = "not a url at all"
        assertEquals(url, embed(url))
    }

    @Test fun `whitespace is trimmed before processing`() =
        assertEquals(expect("dQw4w9WgXcQ"), embed("  https://www.youtube.com/watch?v=dQw4w9WgXcQ  "))
}
