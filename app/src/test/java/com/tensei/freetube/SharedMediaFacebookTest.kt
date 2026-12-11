package com.tensei.freetube

import okhttp3.HttpUrl.Companion.toHttpUrl
import org.junit.Assert.*
import org.junit.Test

class SharedMediaFacebookTest {
    @Test fun videoIdFromKnownShapes() {
        assertEquals("10153231379946729",
            SharedMediaResolver.videoIdFrom("https://www.facebook.com/watch/?v=10153231379946729".toHttpUrl()))
        assertEquals("904257972017956",
            SharedMediaResolver.videoIdFrom("https://www.facebook.com/reel/904257972017956/".toHttpUrl()))
        assertEquals("1283403743160634",
            SharedMediaResolver.videoIdFrom("https://www.facebook.com/somepage/videos/1283403743160634/".toHttpUrl()))
        assertEquals("1234567890123",
            SharedMediaResolver.videoIdFrom("https://www.facebook.com/video.php?v=1234567890123".toHttpUrl()))
        assertNull(SharedMediaResolver.videoIdFrom("https://www.facebook.com/share/r/1DAbRRy2xW/".toHttpUrl()))
        assertNull(SharedMediaResolver.videoIdFrom("https://fb.watch/abc123/".toHttpUrl()))
    }

    @Test fun extractFormatsPrefersHdAndUnescapes() {
        val html = """
            <html><head><meta property="og:title" content="Test"></head><body>
            <script>{"playable_url":"https:\/\/video.xx.fbcdn.net\/v\/sd.mp4?oh=1",
            "playable_url_quality_hd":"https:\/\/video.xx.fbcdn.net\/v\/hd.mp4?oh=2",
            "browser_native_sd_url":"https:\/\/video.xx.fbcdn.net\/v\/sd.mp4?oh=3",
            "playable_url_dash":"https:\/\/video.xx.fbcdn.net\/v\/manifest.mpd"}</script>
            </body></html>
        """.trimIndent()
        val formats = SharedMediaResolver.extractFormats(html)
        assertEquals(2, formats.size)
        assertTrue(formats.first().hd)
        assertEquals("https://video.xx.fbcdn.net/v/hd.mp4?oh=2", formats.first().url)
        assertFalse(formats.last().hd)
    }

    @Test fun extractFormatsRejectsForeignHosts() {
        val html = """{"playable_url_quality_hd":"https://evil.example.com/hd.mp4",
            "browser_native_hd_url":"http://video.xx.fbcdn.net/v/hd.mp4"}"""
        assertTrue(SharedMediaResolver.extractFormats(html).isEmpty())
    }

    @Test fun extractFormatsFallsBackToOgVideo() {
        val html = """<meta property="og:video:secure_url" content="https://video.xx.fbcdn.net/v/og.mp4?oh=9">"""
        val formats = SharedMediaResolver.extractFormats(html)
        assertEquals(1, formats.size)
        assertEquals("https://video.xx.fbcdn.net/v/og.mp4?oh=9", formats.first().url)
    }
}
