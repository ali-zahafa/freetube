package com.tensei.freetube

import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Test

class DiscoveryPaginationTest {
    @Test fun continuesPastTwoPagesAndStopsOnReusedCursor() = runBlocking {
        val calls = mutableListOf<String?>()
        val feed = FeedState(this) { token ->
            calls.add(token)
            FeedPage(emptyList(), when (token) {
                null -> "a"
                "a" -> "b"
                else -> "a"
            })
        }
        feed.refresh()
        yield()
        feed.loadMore()
        yield()
        assertTrue(feed.manualMore)
        feed.loadMore()
        yield()
        assertEquals(listOf(null, "a", "b"), calls)
        assertFalse(feed.hasMore)
    }
}
