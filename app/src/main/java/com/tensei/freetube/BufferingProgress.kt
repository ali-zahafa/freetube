package com.tensei.freetube

internal class BufferingProgress {
    private var since = -1L
    private var lastPosition = -1L
    private var lastBuffered = -1L

    fun reset() { since = -1L }

    fun sample(now: Long, position: Long, buffered: Long): Boolean {
        if (since < 0 || lastPosition != position || lastBuffered != buffered) {
            since = now
            lastPosition = position
            lastBuffered = buffered
        }
        if (now - since < 20_000L) return false
        reset()
        return true
    }
}
