package com.tensei.freetube

import org.junit.Assert.*
import org.junit.Test

class SharedMediaRecoveryTest {
    @Test fun frozenBufferResetsOnGrowthAndSeek() {
        val stall = BufferingProgress()
        assertFalse(stall.sample(0, 59000, 59000))
        assertFalse(stall.sample(18000, 59000, 60000))
        assertFalse(stall.sample(30000, 59000, 60000))
        assertTrue(stall.sample(39000, 59000, 60000))
        stall.reset()
        assertFalse(stall.sample(62000, 50000, 50000))
    }

    @Test fun recognisesOnlyExpectedLinkTypes() {
        assertNull(SharedMedia.parse("https://evilfacebook.com/reel/123"))
        assertNull(SharedMedia.parse("https://open.spotify.com/album/123"))
        assertNotNull(SharedMedia.parse("https://www.facebook.com/share/r/123/"))
        assertNotNull(SharedMedia.parse("https://fb.watch/abc/"))
        val id = "a".repeat(22)
        assertEquals(id, SharedMedia.parse("https://open.spotify.com/intl-ar/track/$id?si=x")?.spotifyId)
    }

    @Test fun liveOrWrongDurationRequiresAChoice() {
        val track = SharedMediaResolver.Track("Song", "Singer", 180)
        val video = VideoItem("x", "Song", "Singer - Topic", null, null, null, 180, 0, null)
        assertTrue(SharedMediaResolver.matches(track, video))
        assertFalse(SharedMediaResolver.matches(track, video.copy(title = "Song live")))
        assertFalse(SharedMediaResolver.matches(track, video.copy(durationSec = 201)))
    }
}
