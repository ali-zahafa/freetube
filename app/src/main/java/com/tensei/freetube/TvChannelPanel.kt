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
import kotlinx.coroutines.CancellationException

@Composable
internal fun TvChannelPanel(current: VideoItem, related: List<VideoItem>, onOpen: (VideoItem) -> Unit, close: () -> Unit) {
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
    val series = TvChannelQueue.series(current.title)
    var matches by remember(current.id) { mutableStateOf(emptyList<VideoItem>()) }
    LaunchedEffect(current.id, url) {
        if (series != null) {
            matches = try {
                InnerTube.search("$series ${current.channel}", null).videos.filter { it.sameChannel(current) }
            } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
        }
    }
    val same = related.filter { it.sameChannel(current) }
    val videos = TvChannelQueue.following(current, (feed.videos + same).distinctBy { it.id }, matches)
    Dialog(onDismissRequest = close) {
        Surface(shape = RoundedCornerShape(16.dp)) {
            Column(Modifier.fillMaxWidth().heightIn(max = 420.dp).padding(16.dp)) {
                Row {
                    Text(if (series == null) current.channel else "$series · ${current.channel}",
                        Modifier.weight(1f), maxLines = 2, style = MaterialTheme.typography.titleMedium)
                    TextButton(onClick = close, modifier = Modifier.focusRequester(focus).tvFocusRing()) { Text("Close") }
                }
                LaunchedEffect(Unit) { focus.requestFocus() }
                LazyColumn {
                    items(videos, key = { it.id }) { video -> VideoRow(video, onClick = { onOpen(video) }) }
                    if (videos.isEmpty() && !feed.loading && !feed.hasMore && feed.error == null) item {
                        Text(if (series == null) "No more channel videos available." else "No later episodes found.")
                    }
                    if (feed.error != null) item {
                        TextButton(onClick = { if (feed.hasMore) feed.loadMore() else feed.refresh() }) { Text("Retry") }
                    } else if (feed.hasMore && videos.isEmpty()) item {
                        TextButton(onClick = feed::loadMore) { Text("Search older uploads") }
                    } else item { PageTail(feed) }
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
