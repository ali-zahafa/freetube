package com.tensei.freetube

import android.app.DownloadManager
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.Clock
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSourceBitmapLoader
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultAssetLoaderFactory
import androidx.media3.transformer.DefaultDecoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONTokener

/**
 * XPlayer-style fallback: the Facebook link opens in an internal browser (cookies
 * persist, so an optional Facebook login unlocks gated videos), media files are
 * sniffed from network requests and page data, and a red download button offers
 * the detected formats.
 *
 * Two things make the video actually play, both learned from the 2.6.8 test:
 * a plain Chrome UA (the default WebView UA's `wv` marker gets a black-screen
 * page from Facebook) and the m.facebook.com page instead of the www app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FacebookBrowserDialog(link: SharedMedia, dismiss: () -> Unit) {
    val context = LocalContext.current
    val ar = LanguageSettings.effectiveLanguageCode().startsWith("ar")
    fun label(en: String, arabic: String) = if (ar) arabic else en
    val scope = rememberCoroutineScope()
    // Raw detections in trust order (page JSON playable URLs first, then
    // sniffed requests); the sheet shows them collapsed to HD/SD/audio.
    val detected = remember(link) { mutableStateListOf<FacebookFormat>() }
    val formats = SharedMediaResolver.collapseFormats(detected)
    var pageTitle by remember(link) { mutableStateOf("") }
    var currentUrl by remember(link) { mutableStateOf(SharedMediaResolver.mobileRewrite(link.url)) }
    var canGoBack by remember(link) { mutableStateOf(false) }
    var canGoForward by remember(link) { mutableStateOf(false) }
    var loading by remember(link) { mutableStateOf(true) }
    var showSheet by remember(link) { mutableStateOf(false) }
    var status by remember(link) { mutableStateOf<String?>(null) }
    var webView by remember(link) { mutableStateOf<WebView?>(null) }

    fun addFormat(format: FacebookFormat, trusted: Boolean) {
        val key = SharedMediaResolver.renditionKey(format.url)
        if (detected.any { SharedMediaResolver.renditionKey(it.url) == key && it.audioOnly == format.audioOnly }) return
        if (trusted) detected.add(0, format) else detected.add(format)
    }

    fun trackDownload(job: Long) {
        scope.launch {
            status = label("Downloading in Android Downloads…", "جاري التحميل في تنزيلات أندرويد…")
            val manager = checkNotNull(context.getSystemService(DownloadManager::class.java))
            while (true) {
                delay(1200)
                val state = withContext(Dispatchers.IO) {
                    manager.query(DownloadManager.Query().setFilterById(job))?.use {
                        if (it.moveToFirst()) it.getInt(it.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS)) else null
                    }
                }
                when (state) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        status = label("Downloaded to Android Downloads.", "تم التحميل في تنزيلات أندرويد.")
                        break
                    }
                    null, DownloadManager.STATUS_FAILED -> {
                        status = label(
                            "Download failed. Play the video first, then try again.",
                            "فشل التحميل. شغّل الفيديو الأول وبعدين جرّب تاني.",
                        )
                        break
                    }
                }
            }
        }
    }

    fun download(format: FacebookFormat) {
        showSheet = false
        runCatching { SharedMediaResolver.downloadFormat(context, format, pageTitle) }
            .onSuccess { trackDownload(it) }
            .onFailure { status = label("Download failed.", "فشل التحميل.") }
    }

    fun downloadAudio() {
        // A sniffed DASH audio track downloads directly; otherwise strip the
        // audio out of the best progressive MP4 on-device.
        formats.firstOrNull { it.audioOnly }?.let { download(it); return }
        val best = formats.firstOrNull { !it.audioOnly } ?: return
        showSheet = false
        status = label("Extracting audio…", "جاري استخراج الصوت…")
        scope.launch {
            try {
                extractFacebookAudio(context, best.url, pageTitle)
                status = label("Audio saved to Downloads.", "تم حفظ الصوت في التنزيلات.")
            } catch (e: CancellationException) { throw e }
            catch (_: Exception) { status = label("Audio extraction failed.", "فشل استخراج الصوت.") }
        }
    }

    // Probe sizes when the sheet opens; dead URLs are dropped from the sheet
    // instead of being offered and failing silently.
    var sheetFormats by remember(link) { mutableStateOf<List<FacebookFormat>?>(null) }
    LaunchedEffect(showSheet) {
        if (!showSheet) { sheetFormats = null; return@LaunchedEffect }
        sheetFormats = SharedMediaResolver.withSizes(formats, SharedMediaResolver.sessionCookie())
    }

    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = dismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = label("Close", "إغلاق"))
                    }
                    Text(
                        currentUrl, Modifier.weight(1f), maxLines = 1,
                        overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodySmall,
                    )
                    IconButton(onClick = { webView?.reload() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = label("Reload", "تحديث"))
                    }
                }
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                status?.let {
                    Text(
                        it, Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    AndroidView(
                        modifier = Modifier.fillMaxSize(),
                        factory = { ctx ->
                            WebView(ctx).apply {
                                webView = this
                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.mediaPlaybackRequiresUserGesture = false
                                settings.userAgentString = SharedMediaResolver.MOBILE_UA
                                settings.useWideViewPort = true
                                settings.loadWithOverviewMode = true
                                settings.loadsImagesAutomatically = true
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                settings.allowFileAccess = false
                                settings.allowContentAccess = false
                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                                webChromeClient = object : WebChromeClient() {
                                    override fun onReceivedTitle(view: WebView, title: String?) {
                                        if (!title.isNullOrBlank() && !title.contains("facebook", ignoreCase = true)) {
                                            pageTitle = title
                                        }
                                    }
                                }
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        view: WebView, request: WebResourceRequest,
                                    ): Boolean {
                                        val uri = request.url
                                        val host = uri.host.orEmpty()
                                        if (uri.scheme != "https") return true
                                        if (host == "fb.watch") return false
                                        if (!SharedMedia.facebookHost(host)) return true
                                        // Keep video pages on the mobile site,
                                        // which plays in WebView; www black-screens.
                                        if (host != "m.facebook.com") {
                                            val parsed = uri.toString().toHttpUrlOrNull()
                                            if (parsed != null && SharedMediaResolver.videoIdFrom(parsed) != null) {
                                                view.loadUrl(SharedMediaResolver.mobileRewrite(parsed))
                                                return true
                                            }
                                        }
                                        return false
                                    }

                                    override fun shouldInterceptRequest(
                                        view: WebView, request: WebResourceRequest,
                                    ): WebResourceResponse? {
                                        SharedMediaResolver.classifyMediaUrl(request.url.toString())?.let { format ->
                                            view.post { addFormat(format, trusted = false) }
                                        }
                                        return null
                                    }

                                    override fun onPageStarted(view: WebView, url: String?, favicon: android.graphics.Bitmap?) {
                                        loading = true
                                        currentUrl = url ?: currentUrl
                                    }

                                    override fun onPageFinished(view: WebView, url: String?) {
                                        loading = false
                                        currentUrl = url ?: currentUrl
                                        canGoBack = view.canGoBack()
                                        canGoForward = view.canGoForward()
                                        CookieManager.getInstance().flush()
                                        view.evaluateJavascript(EXTRACT_JS) { result ->
                                            parseExtracted(result).forEach { addFormat(it, trusted = true) }
                                        }
                                    }
                                }
                                loadUrl(SharedMediaResolver.mobileRewrite(link.url))
                            }
                        },
                        onRelease = { it.stopLoading(); it.destroy() },
                    )
                    if (formats.isNotEmpty()) {
                        FloatingActionButton(
                            onClick = { showSheet = true },
                            containerColor = Color(0xFFE53935),
                            contentColor = Color.White,
                            modifier = Modifier.align(Alignment.CenterEnd).padding(end = 16.dp),
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = label("Download", "تحميل"))
                        }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = { webView?.goBack() }, enabled = canGoBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = label("Back", "رجوع"))
                    }
                    IconButton(onClick = { webView?.goForward() }, enabled = canGoForward) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = label("Forward", "تقديم"))
                    }
                    TextButton(onClick = { if (formats.isNotEmpty()) showSheet = true }, enabled = formats.isNotEmpty()) {
                        Icon(Icons.Rounded.Download, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (formats.isEmpty()) label("Play the video to detect it", "شغّل الفيديو عشان يظهر")
                            else label("Download (${formats.size})", "تحميل (${formats.size})")
                        )
                    }
                }
            }
        }
    }

    if (showSheet) {
        ModalBottomSheet(onDismissRequest = { showSheet = false }) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                Text(
                    pageTitle.ifBlank { "Facebook" },
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(8.dp))
                val shown = sheetFormats
                when {
                    shown == null -> Text(
                        label("Checking formats…", "جاري فحص الصيغ…"),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    shown.isEmpty() -> Text(
                        label(
                            "No working format yet. Play the video, then try again.",
                            "لسه مفيش صيغة شغالة. شغّل الفيديو وبعدين جرّب تاني.",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    else -> {
                        shown.filter { !it.audioOnly }.forEach { format ->
                            val size = SharedMediaResolver.formatSize(format.sizeBytes)
                            TextButton(onClick = { download(format) }, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    label("Video ${format.label} (MP4)", "فيديو ${format.label} (MP4)") +
                                        (size?.let { " · $it" } ?: ""),
                                    Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        val audioSize = SharedMediaResolver.formatSize(
                            shown.firstOrNull { it.audioOnly }?.sizeBytes
                        )
                        TextButton(onClick = { downloadAudio() }, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                label("Audio only (M4A)", "صوت فقط (M4A)") +
                                    (audioSize?.let { " · $it" } ?: ""),
                                Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

// First match per key only: reel pages embed other reels' URLs further down.
private const val EXTRACT_JS = """
(function(){
  var h = document.documentElement.innerHTML;
  var keys = ['playable_url_quality_hd','browser_native_hd_url','hd_src','playable_url','browser_native_sd_url','sd_src'];
  var out = [];
  keys.forEach(function(k){
    var re = new RegExp('"' + k + '"\\s*:\\s*"((?:\\\\.|[^"\\\\])*)"');
    var m = re.exec(h);
    if (m) {
      try { out.push(k + '\t' + JSON.parse('"' + m[1] + '"')); } catch (e) {}
    }
  });
  return out.join('\n');
})()
"""

private fun parseExtracted(result: String?): List<FacebookFormat> {
    if (result.isNullOrBlank() || result == "null") return emptyList()
    val text = runCatching { JSONTokener(result).nextValue().toString() }.getOrNull() ?: return emptyList()
    return text.lineSequence().mapNotNull { line ->
        val parts = line.split('\t', limit = 2)
        if (parts.size != 2 || !SharedMediaResolver.isMediaUrl(parts[1])) return@mapNotNull null
        val hd = parts[0].contains("hd")
        FacebookFormat(if (hd) "HD" else "SD", parts[1], hd)
    }.toList()
}

/** Audio-only: strip the video track from the progressive MP4 into Downloads. */
@androidx.annotation.OptIn(UnstableApi::class)
internal suspend fun extractFacebookAudio(context: Context, videoUrl: String, title: String) {
    val temp = withContext(Dispatchers.Main.immediate) {
        val output = File(context.cacheDir, "facebook-audio-${System.currentTimeMillis()}.m4a")
        val media = MediaItem.Builder().setUri(videoUrl).build()
        val item = EditedMediaItem.Builder(media).setRemoveVideo(true).build()
        val sequence = EditedMediaItemSequence.withAudioFrom(listOf(item))
        val headers = buildMap {
            put("Referer", "https://m.facebook.com/")
            SharedMediaResolver.sessionCookie()?.let { put("Cookie", it) }
        }
        val http = DefaultHttpDataSource.Factory()
            .setUserAgent(SharedMediaResolver.MOBILE_UA)
            .setDefaultRequestProperties(headers)
        val factory = DefaultAssetLoaderFactory(
            context, DefaultDecoderFactory.Builder(context).build(), Clock.DEFAULT,
            DefaultMediaSourceFactory(http), DataSourceBitmapLoader.Builder(context).build(),
        )
        val done = CompletableDeferred<Unit>()
        val transformer = Transformer.Builder(context)
            .setAssetLoaderFactory(factory)
            .setAudioMimeType(MimeTypes.AUDIO_AAC)
            .addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    done.complete(Unit)
                }

                override fun onError(
                    composition: Composition, exportResult: ExportResult,
                    exportException: ExportException,
                ) {
                    done.completeExceptionally(exportException)
                }
            }).build()
        try {
            transformer.start(Composition.Builder(listOf(sequence)).build(), output.absolutePath)
            done.await()
        } finally {
            if (!done.isCompleted) transformer.cancel()
        }
        output
    }
    withContext(Dispatchers.IO) {
        val safeTitle = title.replace(Regex("""[\\/:*?"<>|]"""), " ").trim().take(80)
            .ifBlank { "Facebook audio" }
        val filename = "$safeTitle.m4a"
        if (Build.VERSION.SDK_INT >= 29) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, filename)
                put(MediaStore.Downloads.MIME_TYPE, "audio/mp4")
                put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = checkNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
            resolver.openOutputStream(uri)?.use { out -> temp.inputStream().use { it.copyTo(out) } }
                ?: error("Cannot write audio")
            values.clear()
            values.put(MediaStore.Downloads.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
        } else {
            val dir = context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS)
            temp.copyTo(File(dir, filename), overwrite = true)
        }
        temp.delete()
    }
}
