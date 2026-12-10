package com.tensei.freetube

import android.app.DownloadManager
import android.webkit.WebView
import android.webkit.WebViewClient
import android.webkit.WebResourceRequest
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
internal fun SharedMediaDialog(link: SharedMedia, dismiss: () -> Unit) {
    val context = LocalContext.current
    val ar = LanguageSettings.effectiveLanguageCode().startsWith("ar")
    fun label(en: String, arabic: String) = if (ar) arabic else en
    var message by remember(link) { mutableStateOf(label("Finding media…", "جاري البحث…")) }
    var choices by remember(link) { mutableStateOf(emptyList<VideoItem>()) }
    var selected by remember(link) { mutableStateOf<VideoItem?>(null) }
    var web by remember(link) { mutableStateOf(false) }
    val failed = label("Download unavailable.", "التحميل غير متاح.")
    LaunchedEffect(link) {
        try {
            val id = link.spotifyId
            if (id == null) {
                val job = SharedMediaResolver.facebook(context, link)
                message = label("Downloading in Android Downloads…", "جاري التحميل في تنزيلات أندرويد…")
                val manager = checkNotNull(context.getSystemService(DownloadManager::class.java))
                while (true) {
                    delay(1200)
                    val status = withContext(Dispatchers.IO) {
                        manager.query(DownloadManager.Query().setFilterById(job))?.use {
                            if (it.moveToFirst()) it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) else null
                        }
                    }
                    if (status == DownloadManager.STATUS_SUCCESSFUL) {
                        message = label("Facebook video downloaded.", "تم تحميل فيديو فيسبوك.")
                        break
                    }
                    if (status == null || status == DownloadManager.STATUS_FAILED) error("Download failed")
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
        catch (_: Exception) { message = failed }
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
        Dialog(onDismissRequest = dismiss) {
            Column {
                TextButton(onClick = dismiss) { Text(label("Close", "إغلاق")) }
                AndroidView(modifier = Modifier.fillMaxSize(), factory = { ctx -> WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            val uri = request.url
                            return uri.scheme != "https" || !(SharedMedia.facebookHost(uri.host.orEmpty()) || uri.host == "fb.watch")
                        }
                    }
                    loadUrl(link.url.toString())
                } }, onRelease = { it.stopLoading(); it.destroy() })
            }
        }
    } else {
        AlertDialog(onDismissRequest = dismiss, title = { Text(if (link.spotifyId == null) "Facebook" else "Spotify → YouTube") },
            text = { Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(message)
                choices.forEach { video ->
                    TextButton(onClick = { selected = video }) { Text("${video.title} · ${video.channel}") }
                }
            } },
            confirmButton = { TextButton(onClick = dismiss) { Text(label("Close", "إغلاق")) } },
            dismissButton = { if (link.spotifyId == null) TextButton(onClick = { web = true }) {
                Text(label("Open in FreeTube", "افتح جوّه FreeTube"))
            } })
    }
}
