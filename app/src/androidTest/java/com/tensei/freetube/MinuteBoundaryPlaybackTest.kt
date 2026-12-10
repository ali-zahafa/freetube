package com.tensei.freetube

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Test

class MinuteBoundaryPlaybackTest {
    @Test fun elephantStoryPassesTwoMinutesAndReplaysMinuteBoundary() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val id = "3S2b1Ju7W6Q"
        val intent = Intent(ctx, MainActivity::class.java).setAction(Intent.ACTION_VIEW)
            .setData(Uri.parse("https://www.youtube.com/watch?v=$id"))
        ActivityScenario.launch<MainActivity>(intent).use { scenario ->
            fun awaitPosition(target: Long, timeout: Long) {
                val end = SystemClock.elapsedRealtime() + timeout
                var last = -1L
                while (SystemClock.elapsedRealtime() < end) {
                    var reached = false
                    scenario.onActivity { activity ->
                        val state = activity.playerHolder ?: return@onActivity
                        assertFalse("Native player fell back: ${state.error}", state.webPlayerEnabled)
                        val controller = state.controller ?: return@onActivity
                        if (controller.currentMediaItem?.mediaId == id) {
                            last = controller.currentPosition
                            reached = controller.isPlaying && last >= target
                        }
                    }
                    if (reached) return
                    SystemClock.sleep(500)
                }
                fail("Expected $target ms for $id; last native position $last")
            }
            awaitPosition(120000, 210000)
            scenario.onActivity { it.playerHolder!!.seekTo(50000) }
            awaitPosition(65000, 60000)
        }
    }
}
