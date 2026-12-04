package com.tensei.freetube

import org.junit.Assert.assertEquals
import org.junit.Test

class TvChannelQueueTest {
    private fun video(title: String) = VideoItem(title, title, "Channel", null, null, null, 0, 0, null)

    @Test fun laterEpisodesOfSameSeriesInNumericOrder() {
        val current = video("مسلسل الرحلة الحلقة ٦")
        val seven = video("مسلسل الرحلة الحلقة ٧")
        val ten = video("مسلسل الرحلة الحلقة 10")
        assertEquals(listOf(seven, ten), TvChannelQueue.following(current,
            listOf(ten, current, video("مسلسل مختلف الحلقة 7"), video("مسلسل الرحلة الحلقة 5")),
            listOf(seven, ten)))
    }

    @Test fun nearestNewerUploadFirst() {
        val list = listOf("Newest", "Next", "Current", "Previous").map(::video)
        assertEquals(listOf(list[1], list[0], list[3]), TvChannelQueue.following(list[2], list, emptyList()))
    }
}
