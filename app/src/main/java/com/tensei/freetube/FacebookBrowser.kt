package com.tensei.freetube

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
import androidx.compose.material.icons.rounded.Headphones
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
import java.net.URLEncoder
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONTokener

/**
 * XPlayer-style fallback: the Facebook link opens in an internal browser (cookies
 * persist, so an optional Facebook login unlocks gated videos), media files are
 * sniffed from network requests and page data, and a red download button offers
 * the detected formats. Downloads go into the app library (Saved tab), HD comes
 * from the DASH manifest (muxed on-device), and background listening streams
 * through the normal player.
 *
 * Playback: m.facebook.com first; if the video does not actually play there
 * (loading spinner forever, as on 2.6.9), fall back to the www page with the
 * Chrome UA, then to the official embed player. A JS nudge starts the video
 * muted inline; tapping unmutes.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FacebookBrowserDialog(
    link: SharedMedia,
    onBackgroundListen: (VideoItem) -> Unit,
    dismiss: () -> Unit,
) {
    val context = LocalContext.current
    val ar = LanguageSettings.effectiveLanguageCode().startsWith("ar")
    fun label(en: String, arabic: String) = if (ar) arabic else en
    val scope = rememberCoroutineScope()
    // Raw detections in trust order (page JSON first, then sniffed requests);
    // the sheet shows them collapsed to HD/SD/audio.
    val detected = remember(link) { mutableStateListOf<FacebookFormat>() }
    val formats = SharedMediaResolver.collapseFormats(detected)
    var pageTitle by remember(link) { mutableStateOf("") }
    var thumbnail by remember(link) { mutableStateOf<String?>(null) }
    var currentUrl by remember(link) { mutableStateOf(SharedMediaResolver.mobileRewrite(link.url)) }
    var canGoBack by remember(link) { mutableStateOf(false) }
    var canGoForward by remember(link) { mutableStateOf(false) }
    var loading by remember(link) { mutableStateOf(true) }
    var showSheet by remember(link) { mutableStateOf(false) }
    var status by remember(link) { mutableStateOf<String?>(null) }
    var webView by remember(link) { mutableStateOf<WebView?>(null) }
    // 0 = m.facebook, 1 = www, 2 = embed plugin. www must not be rewritten
    // back to mobile once the fallback reaches it.
    var stage by remember(link) { mutableIntStateOf(0) }

    fun addFormat(format: FacebookFormat, trusted: Boolean) {
        val key = SharedMediaResolver.renditionKey(format.url)
        if (detected.any { SharedMediaResolver.renditionKey(it.url) == key && it.audioOnly == format.audioOnly }) return
        if (trusted) detected.add(0, format) else detected.add(format)
    }

    fun currentVideo(): FacebookVideo {
        val id = currentUrl.toHttpUrlOrNull()?.let { SharedMediaResolver.videoIdFrom(it) }
            ?: SharedMediaResolver.videoIdFrom(link.url)
        return FacebookVideo(
            title = pageTitle.ifBlank { "Facebook video" },
            formats = formats,
            id = id,
            thumbnail = thumbnail,
        )
    }

    fun queue(format: FacebookFormat, audioOnly: Boolean = false) {
        showSheet = false
        val queued = runCatching {
            FacebookDownloads.enqueue(context, currentVideo(), format, audioOnly)
        }.getOrDefault(false)
        status = if (queued) {
            label(
                "Added to Downloads. Find it in the Saved tab.",
                "اتضاف للتنزيلات. هتلاقيه في تبويب Saved.",
            )
        } else {
            label("Already in Downloads.", "موجود أصلًا في التنزيلات.")
        }
    }

    // Probe sizes when the sheet opens; dead URLs are dropped from the sheet
    // instead of being offered and failing silently.
    var sheetFormats by remember(link) { mutableStateOf<List<FacebookFormat>?>(null) }
    LaunchedEffect(showSheet) {
        if (!showSheet) { sheetFormats = null; return@LaunchedEffect }
        sheetFormats = SharedMediaResolver.withSizes(formats, SharedMediaResolver.sessionCookie())
    }

    // Playback watchdog: nudge the video element, and if nothing is playing
    // after a while on this stage, try the next page variant.
    LaunchedEffect(webView, stage) {
        val view = webView ?: return@LaunchedEffect
        var waitedMs = 0L
        while (true) {
            delay(2_500)
            waitedMs += 2_500
            val state = kotlinx.coroutines.suspendCancellableCoroutine<String> { cont ->
                view.evaluateJavascript(PLAY_JS) { result ->
                    if (cont.isActive) cont.resume(
                        runCatching { JSONTokener(result ?: "\"\"").nextValue().toString() }
                            .getOrDefault(""),
                    ) { }
                }
            }
            if (state == "playing") break
            if (waitedMs >= 12_500 && stage < 2) {
                stage += 1
                val id = SharedMediaResolver.videoIdFrom(link.url)
                    ?: currentUrl.toHttpUrlOrNull()?.let { SharedMediaResolver.videoIdFrom(it) }
                val next = when (stage) {
                    1 -> if (id != null) "https://www.facebook.com/watch/?v=$id" else link.url.toString()
                    else -> "https://www.facebook.com/plugins/video.php?href=" +
                        URLEncoder.encode(link.url.toString(), "UTF-8") + "&show_text=false"
                }
                view.loadUrl(next)
                break
            }
        }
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
                                        // Keep video pages on the mobile site
                                        // first; once the playback fallback has
                                        // moved to www/embed, let it stay there.
                                        if (stage == 0 && host != "m.facebook.com") {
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
                                            val extracted = parseExtracted(result)
                                            extracted.formats.forEach { addFormat(it, trusted = true) }
                                            extracted.thumbnail?.let { thumbnail = it }
                                            extracted.manifestUrl?.let { manifestUrl ->
                                                scope.launch {
                                                    SharedMediaResolver.fetchManifest(manifestUrl)?.let { xml ->
                                                        SharedMediaResolver.dashFormats(xml)
                                                            .forEach { addFormat(it, trusted = true) }
                                                    }
                                                }
                                            }
                                        }
                                        view.evaluateJavascript(PLAY_JS, null)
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
                            TextButton(onClick = { queue(format) }, modifier = Modifier.fillMaxWidth()) {
                                Text(
                                    label(
                                        "Video ${format.label}${if (format.height > 0) " ${format.height}p" else ""} (MP4)",
                                        "فيديو ${format.label}${if (format.height > 0) " ${format.height}p" else ""} (MP4)",
                                    ) + (size?.let { " · $it" } ?: ""),
                                    Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        val audioFormat = shown.firstOrNull { it.audioOnly }
                            ?: shown.firstOrNull { !it.audioOnly }
                        val audioSize = SharedMediaResolver.formatSize(
                            shown.firstOrNull { it.audioOnly }?.sizeBytes
                        )
                        if (audioFormat != null) {
                            TextButton(
                                onClick = { queue(audioFormat, audioOnly = true) },
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Text(
                                    label("Audio only (M4A)", "صوت فقط (M4A)") +
                                        (audioSize?.let { " · $it" } ?: ""),
                                    Modifier.fillMaxWidth(),
                                )
                            }
                        }
                        FacebookDownloads.backgroundListenItem(currentVideo().copy(formats = shown))
                            ?.let { item ->
                                TextButton(
                                    onClick = {
                                        showSheet = false
                                        dismiss()
                                        onBackgroundListen(item)
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Row(Modifier.fillMaxWidth()) {
                                        Icon(Icons.Rounded.Headphones, contentDescription = null)
                                        Spacer(Modifier.width(8.dp))
                                        Text(label("Background listening", "الاستماع في الخلفية"))
                                    }
                                }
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
  var keys = ['playable_url_quality_hd','browser_native_hd_url','hd_src','playable_url','browser_native_sd_url','sd_src','dash_manifest_url'];
  var out = [];
  keys.forEach(function(k){
    var re = new RegExp('"' + k + '"\\s*:\\s*"((?:\\\\.|[^"\\\\])*)"');
    var m = re.exec(h);
    if (m) {
      try { out.push(k + '\t' + JSON.parse('"' + m[1] + '"')); } catch (e) {}
    }
  });
  var og = document.querySelector('meta[property="og:image"]');
  if (og && og.content) out.push('og_image\t' + og.content);
  return out.join('\n');
})()
"""

/**
 * Start the page's video inline, muted (autoplay policies allow muted), and
 * unmute on tap. Also clicks Facebook's own play overlay when present.
 * Returns "playing", "video" (element exists, not playing) or "none".
 */
private const val PLAY_JS = """
(function(){
  var v = document.querySelector('video');
  if (!v) return 'none';
  v.setAttribute('playsinline', '');
  v.setAttribute('webkit-playsinline', '');
  if (!v.dataset.ftNudged) {
    v.dataset.ftNudged = '1';
    v.muted = true;
    v.addEventListener('click', function(){ v.muted = false; });
  }
  var overlay = document.querySelector('[data-sigil="playInlineVideo"], [aria-label="Play"], [aria-label="تشغيل"]');
  if (overlay && v.paused) { try { overlay.click(); } catch (e) {} }
  if (v.paused) {
    var p = v.play();
    if (p && p.catch) p.catch(function(){});
  }
  v.scrollIntoView({block: 'center'});
  return (!v.paused && v.readyState >= 2) ? 'playing' : 'video';
})()
"""

private data class ExtractedPage(
    val formats: List<FacebookFormat>,
    val manifestUrl: String?,
    val thumbnail: String?,
)

private fun parseExtracted(result: String?): ExtractedPage {
    if (result.isNullOrBlank() || result == "null") return ExtractedPage(emptyList(), null, null)
    val text = runCatching { JSONTokener(result).nextValue().toString() }.getOrNull()
        ?: return ExtractedPage(emptyList(), null, null)
    val formats = mutableListOf<FacebookFormat>()
    var manifestUrl: String? = null
    var thumbnail: String? = null
    for (line in text.lineSequence()) {
        val parts = line.split('\t', limit = 2)
        if (parts.size != 2) continue
        when (parts[0]) {
            "dash_manifest_url" ->
                if (SharedMediaResolver.isMediaUrl(parts[1])) manifestUrl = parts[1]
            "og_image" -> thumbnail = parts[1]
            else -> {
                if (!SharedMediaResolver.isMediaUrl(parts[1])) continue
                val hd = parts[0].contains("hd")
                formats += FacebookFormat(if (hd) "HD" else "SD", parts[1], hd)
            }
        }
    }
    return ExtractedPage(formats, manifestUrl, thumbnail)
}
