package com.tensei.freetube

import org.junit.Assert.assertEquals
import org.junit.Test

class TvChannelQueueTest {
    private fun video(title: String) = VideoItem(title, title, "Channel", null, null, null, 0, 0, null)

    @Test fun laterEpisodesOfSameSeriesInNumericOrder() {
        val current = video("مسلسل الرحلة الحلقة ٦")
        val seven = video("مسلسل الرحلة الحلقة ٧")
        val ten = video("مسلسل الرحلة الحلقة 10")
        assertEquals(listOf(seven, ten), TvChannelQueue.following(current.id, listOf(current.title),
            listOf(ten, current, video("مسلسل مختلف الحلقة 7"), video("مسلسل الرحلة الحلقة 5")) +
            listOf(seven, ten)))
    }

    @Test fun laterChannelResultsCannotReplaceEpisodesWithUnrelatedUploads() {
        val playing = video("The Devil's Game Series Episode 28 | Starring Youssef El Sherif")
        val next = video("The Devil's Game Series Episode 29 | Starring Youssef El Sherif")
        val uploads = listOf(video("Living the Role | Aisha Rode a Motorcycle"), video("Mamoon & Co. Episode 29"), next)
        assertEquals(listOf(next), TvChannelQueue.following(playing.id, listOf("وصف الفيديو", playing.title), uploads))
        assertEquals(emptyList<VideoItem>(), TvChannelQueue.following(playing.id, listOf("وصف الفيديو"), uploads))
    }
}
