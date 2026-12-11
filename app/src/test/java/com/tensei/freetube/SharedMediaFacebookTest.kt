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

    @Test fun mobileRewriteSendsVideoPagesToMobileSite() {
        assertEquals("https://m.facebook.com/watch/?v=1415621234567890",
            SharedMediaResolver.mobileRewrite("https://www.facebook.com/reel/1415621234567890/".toHttpUrl()))
        assertEquals("https://m.facebook.com/watch/?v=10153231379946729",
            SharedMediaResolver.mobileRewrite("https://www.facebook.com/watch/?v=10153231379946729".toHttpUrl()))
        assertEquals("https://m.facebook.com/share/r/1DAbRRy2xW/",
            SharedMediaResolver.mobileRewrite("https://www.facebook.com/share/r/1DAbRRy2xW/".toHttpUrl()))
        assertEquals("https://fb.watch/abc123/",
            SharedMediaResolver.mobileRewrite("https://fb.watch/abc123/".toHttpUrl()))
    }

    private fun mediaUrl(file: String, efg: String, extra: String = "") =
        "https://video.xx.fbcdn.net/v/t42.1790-2/$file?efg=$efg&oh=00_sig&oe=65F0$extra"

    @Test fun classifyKeepsSignatureAndDropsRangeParams() {
        val hd = SharedMediaResolver.classifyMediaUrl(
            mediaUrl("hd.mp4", "eyJ2ZW5jb2RlX3RhZyI6ICJwcm9ncmVzc2l2ZV9oZCJ9", "&bytestart=0&byteend=999"))
        assertNotNull(hd)
        assertTrue(hd!!.hd)
        assertTrue(hd.url.contains("oh=00_sig"))
        assertFalse(hd.url.contains("bytestart"))
        assertFalse(hd.url.contains("byteend"))
    }

    @Test fun classifyRejectsDashVideoTracksAndSegments() {
        // DASH video-only track: downloading it would be a silent file.
        assertNull(SharedMediaResolver.classifyMediaUrl(
            mediaUrl("v720.mp4", "eyJ2ZW5jb2RlX3RhZyI6ICJkYXNoX2gyNjRfYmFzaWNfNzIwcF92aWRlbyJ9", "&bytestart=100")))
        assertNull(SharedMediaResolver.classifyMediaUrl(
            "https://video.xx.fbcdn.net/v/seg.m4s?oh=1"))
        assertNull(SharedMediaResolver.classifyMediaUrl(
            "https://video.xx.fbcdn.net/v/manifest.mpd?oh=1"))
        assertNull(SharedMediaResolver.classifyMediaUrl("https://evil.example.com/v/hd.mp4?oh=1"))
    }

    @Test fun classifyAudioTrackAndSd() {
        val audio = SharedMediaResolver.classifyMediaUrl(
            mediaUrl("audio.mp4", "eyJ2ZW5jb2RlX3RhZyI6ICJkYXNoX2F1ZGlvX2FhYyJ9"))
        assertTrue(audio!!.audioOnly)
        val sd = SharedMediaResolver.classifyMediaUrl(
            mediaUrl("sd.mp4", "eyJ2ZW5jb2RlX3RhZyI6ICJwcm9ncmVzc2l2ZV9zZCJ9"))
        assertFalse(sd!!.hd)
        assertFalse(sd.audioOnly)
    }

    @Test fun collapseKeepsBestHdSdAudioOnly() {
        val formats = listOf(
            FacebookFormat("SD", mediaUrl("sd1.mp4", "eyJ2ZW5jb2RlX3RhZyI6ICJwcm9ncmVzc2l2ZV9zZCJ9"), false),
            FacebookFormat("HD", mediaUrl("hd.mp4", "eyJ2ZW5jb2RlX3RhZyI6ICJwcm9ncmVzc2l2ZV9oZCJ9"), true),
            // Same SD rendition re-requested with a rotated signature.
            FacebookFormat("SD", mediaUrl("sd2.mp4", "eyJ2ZW5jb2RlX3RhZyI6ICJwcm9ncmVzc2l2ZV9zZCJ9")
                .replace("oh=00_sig", "oh=99_other"), false),
            FacebookFormat("Audio", mediaUrl("a.mp4", "eyJ2ZW5jb2RlX3RhZyI6ICJkYXNoX2F1ZGlvX2FhYyJ9"),
                false, audioOnly = true),
        )
        val collapsed = SharedMediaResolver.collapseFormats(formats)
        assertEquals(3, collapsed.size)
        assertEquals(listOf("HD", "SD", "Audio"), collapsed.map { it.label })
        assertTrue(collapsed[1].url.contains("sd1.mp4"))
    }
}
