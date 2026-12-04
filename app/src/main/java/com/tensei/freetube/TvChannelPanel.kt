package com.tensei.freetube

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.saveable.rememberSaveable

@Composable
internal fun TvChannelPanel(current: VideoItem, openedTitle: String, related: List<VideoItem>, onOpen: (VideoItem) -> Unit, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val url = current.channelUrl
    val focus = remember { FocusRequester() }
    val feed = remember(url, current.id) {
        var channel: ChannelDetails? = null
        FeedState(scope) { next ->
            val id = current.channelId()
            if (id != null) {
                val page = InnerTube.channelVideos(id, next)
                page.copy(videos = page.videos.map { it.copy(channel = current.channel,
                    channelUrl = url, avatar = it.avatar ?: current.avatar) })
            } else if (url == null) FeedPage(emptyList(), null) else {
                val details = channel ?: YouTube.channel(url).also { channel = it }
                YouTube.channelVideos(details, next)
            }
        }
    }
    DisposableEffect(feed) { feed.ensureLoaded(); onDispose { feed.reset() } }
    var channelTab by rememberSaveable(current.id) { mutableStateOf(false) }
    val same = related.filter { it.sameChannel(current) }
    // The card, player and channel may provide localized titles for the same video ID.
    val titles = (listOf(openedTitle, current.title) +
        (feed.videos + same).filter { it.id == current.id }.map { it.title }).distinct()
    val series = titles.firstNotNullOfOrNull(TvChannelQueue::series)
    val search = remember(current.id, series, current.channel) {
        FeedState(scope) { token ->
            if (series == null) FeedPage(emptyList(), null) else
                InnerTube.search("$series ${current.channel}", null, token)
        }
    }
    DisposableEffect(search) { search.ensureLoaded(); onDispose { search.reset() } }
    val videos = if (channelTab) feed.videos.filter { it.id != current.id } else
        TvChannelQueue.following(current.id, titles, feed.videos + same + search.videos.filter { it.sameChannel(current) })
    Dialog(onDismissRequest = close) {
        Surface(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).padding(16.dp)) {
                Row {
                    Text(current.channel, Modifier.weight(1f), maxLines = 2, style = MaterialTheme.typography.titleMedium)
                    FilterChip(selected = !channelTab, onClick = { channelTab = false },
                        modifier = Modifier.focusRequester(focus).tvFocusRing(), label = { Text("التالي") })
                    Spacer(Modifier.width(6.dp))
                    FilterChip(selected = channelTab, onClick = { channelTab = true },
                        modifier = Modifier.tvFocusRing(), label = { Text("القناة") })
                    TextButton(onClick = close, modifier = Modifier.tvFocusRing()) { Text("Close") }
                }
                LaunchedEffect(Unit) { focus.requestFocus() }
                key(channelTab) {
                    LazyColumn {
                        items(videos, key = { it.id }) { video -> VideoRow(video, onClick = { onOpen(video) }) }
                        if (channelTab) {
                            item { PageTail(feed) }
                        } else {
                            if (videos.isEmpty() && !feed.loading && !search.loading) item {
                                Text(if (series == null) "تعذّر تحديد اسم المسلسل ورقم الحلقة من العنوان."
                                    else "لم نجد حلقات تالية من نفس المسلسل في النتائج المحمّلة.")
                            }
                            if (videos.isEmpty() && search.hasMore && !search.loading && search.error == null) item {
                                TextButton(onClick = search::loadMore) { Text("المزيد من نتائج البحث عن الحلقات") }
                            } else item { PageTail(search) }
                            if (feed.loading || feed.hasMore || feed.error != null) item {
                                if (feed.loading) CircularProgressIndicator()
                                else TextButton(onClick = { if (feed.hasMore) feed.loadMore() else feed.refresh() }) {
                                    Text("بحث في المزيد من فيديوهات القناة")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun VideoItem.sameChannel(other: VideoItem): Boolean {
    val id = channelId()
    val otherId = other.channelId()
    return if (id != null && otherId != null) id == otherId
    else channel.isNotBlank() && channel.equals(other.channel, ignoreCase = true)
}
