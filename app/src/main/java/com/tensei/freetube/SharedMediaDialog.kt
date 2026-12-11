package com.tensei.freetube

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Headphones
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

@Composable
internal fun SharedMediaDialog(
    link: SharedMedia,
    onBackgroundListen: (VideoItem) -> Unit,
    dismiss: () -> Unit,
) {
    val context = LocalContext.current
    val ar = LanguageSettings.effectiveLanguageCode().startsWith("ar")
    fun label(en: String, arabic: String) = if (ar) arabic else en
    val scope = rememberCoroutineScope()
    var message by remember(link) { mutableStateOf(label("Finding media…", "جاري البحث…")) }
    var choices by remember(link) { mutableStateOf(emptyList<VideoItem>()) }
    var selected by remember(link) { mutableStateOf<VideoItem?>(null) }
    var facebookVideo by remember(link) { mutableStateOf<FacebookVideo?>(null) }
    var web by remember(link) { mutableStateOf(false) }
    val failed = label("Download unavailable.", "التحميل غير متاح.")

    fun queueFacebook(format: FacebookFormat, audioOnly: Boolean = false) {
        val video = facebookVideo ?: return
        val queued = runCatching { FacebookDownloads.enqueue(context, video, format, audioOnly) }
            .getOrDefault(false)
        message = if (queued) {
            label(
                "Added to Downloads. Find it in the Saved tab.",
                "اتضاف للتنزيلات. هتلاقيه في تبويب Saved.",
            )
        } else {
            label("Already in Downloads.", "موجود أصلًا في التنزيلات.")
        }
    }

    LaunchedEffect(link) {
        try {
            val id = link.spotifyId
            if (id == null) {
                val video = SharedMediaResolver.resolveFacebook(link)
                if (video == null) {
                    // Gated behind login or markup changed: open the internal
                    // browser instead of leaving a dead error.
                    web = true
                } else {
                    facebookVideo = video
                    message = video.title + "\n" + label("Choose quality", "اختار الجودة")
                }
            } else {
                val track = SharedMediaResolver.track(id)
                val results = YouTube.search("${track.title} ${track.artist} official audio").distinctBy { it.id }.take(6)
                val match = results.singleOrNull { SharedMediaResolver.matches(track, it) }
                if (match != null) selected = match else {
                    choices = results
                    message = if (results.isEmpty()) failed else label("Choose the YouTube recording", "اختار التسجيل من يوتيوب")
                }
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) {
            if (link.spotifyId == null) web = true else message = failed
        }
    }
    LaunchedEffect(selected) {
        val video = selected ?: return@LaunchedEffect
        choices = emptyList()
        try {
            val best = Downloads.audioOptions(video.id).first()
            message = if (Downloads.enqueueAudio(video, best))
                "YouTube · ${video.title}\n${best.formatDetail}\n" + label("Added to Downloads", "اتضاف للتنزيلات")
            else label("Already queued or unavailable", "موجود في التنزيلات أو غير متاح")
        } catch (e: CancellationException) { throw e }
        catch (_: Exception) { message = failed }
    }
    if (web) {
        FacebookBrowserDialog(link, onBackgroundListen, dismiss)
    } else {
        AlertDialog(onDismissRequest = dismiss, title = { Text(if (link.spotifyId == null) "Facebook" else "Spotify → YouTube") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(message)
                facebookVideo?.formats?.filter { !it.audioOnly }?.forEach { format ->
                    val size = SharedMediaResolver.formatSize(format.sizeBytes)
                    TextButton(onClick = { queueFacebook(format) }) {
                        Text(
                            label(
                                "Download video ${format.label}${if (format.height > 0) " ${format.height}p" else ""} (MP4)",
                                "تحميل فيديو ${format.label}${if (format.height > 0) " ${format.height}p" else ""} (MP4)",
                            ) + (size?.let { " · $it" } ?: "")
                        )
                    }
                }
                facebookVideo?.formats?.firstOrNull { !it.audioOnly }?.let { best ->
                    val audioFormat = facebookVideo?.formats?.firstOrNull { it.audioOnly } ?: best
                    val audioSize = SharedMediaResolver.formatSize(
                        facebookVideo?.formats?.firstOrNull { it.audioOnly }?.sizeBytes
                    )
                    TextButton(onClick = { queueFacebook(audioFormat, audioOnly = true) }) {
                        Text(
                            label("Audio only (M4A)", "صوت فقط (M4A)") +
                                (audioSize?.let { " · $it" } ?: "")
                        )
                    }
                }
                facebookVideo?.let { video ->
                    FacebookDownloads.backgroundListenItem(video)?.let { item ->
                        TextButton(onClick = {
                            dismiss()
                            onBackgroundListen(item)
                        }) {
                            Row {
                                Icon(Icons.Rounded.Headphones, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text(label("Background listening", "الاستماع في الخلفية"))
                            }
                        }
                    }
                }
                choices.forEach { video ->
                    TextButton(onClick = { selected = video }) { Text("${video.title} · ${video.channel}") }
                }
            } },
            confirmButton = { TextButton(onClick = dismiss) { Text(label("Close", "إغلاق")) } },
            dismissButton = { if (link.spotifyId == null) TextButton(onClick = { web = true }) {
                Text(label("Open in internal browser", "افتح في المتصفح الداخلي"))
            } })
    }
}
