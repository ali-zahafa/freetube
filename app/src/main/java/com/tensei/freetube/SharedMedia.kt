package com.tensei.freetube

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.webkit.CookieManager
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Jsoup

internal data class SharedMedia(val url: HttpUrl, val spotifyId: String? = null) {
    companion object {
        fun parse(raw: String): SharedMedia? {
            val url = raw.trim().toHttpUrlOrNull() ?: return null
            if (url.scheme != "https" || url.port != 443 || url.username.isNotEmpty() || url.password.isNotEmpty()) return null
            if (url.host == "open.spotify.com") {
                val parts = url.pathSegments.dropWhile { it.startsWith("intl-") }
                if (parts.size == 2 && parts[0] == "track" && parts[1].matches(Regex("[A-Za-z0-9]{22}"))) return SharedMedia(url, parts[1])
            }
            if ((url.host == "fb.watch" && url.encodedPath.length > 1) ||
                (facebookHost(url.host) && url.pathSegments.any { it in setOf("watch", "videos", "reel", "reels", "share", "video.php") })) return SharedMedia(url)
            return null
        }

        fun facebookHost(host: String) = host == "facebook.com" || host.endsWith(".facebook.com")
    }
}

/** One downloadable file for a Facebook video (progressive MP4, or audio-only M4A). */
internal data class FacebookFormat(
    val label: String,
    val url: String,
    val hd: Boolean,
    val sizeBytes: Long? = null,
    val audioOnly: Boolean = false,
)

internal data class FacebookVideo(val title: String, val formats: List<FacebookFormat>)

internal object SharedMediaResolver {
    private val client = OkHttpClient.Builder().followRedirects(false).callTimeout(20, TimeUnit.SECONDS).build()
    private val probeClient = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()

    /**
     * Current Chrome-for-Android UA. The default WebView UA carries the `wv`
     * marker and Facebook serves it a broken, black-screen page, so the
     * internal browser and every request must present as plain Chrome.
     */
    const val MOBILE_UA =
        "Mozilla/5.0 (Linux; Android 14; SM-S931B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.200 Mobile Safari/537.36"
    private const val desktopAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    /** Numeric video id from watch/reel/videos/video.php URLs, or null for share links. */
    fun videoIdFrom(url: HttpUrl): String? {
        url.queryParameter("v")?.takeIf { it.all(Char::isDigit) && it.length >= 8 }?.let { return it }
        val segments = url.pathSegments
        for (i in segments.indices) {
            if (segments[i] in setOf("reel", "reels", "videos") && i + 1 < segments.size) {
                segments[i + 1].takeIf { it.all(Char::isDigit) && it.length >= 8 }?.let { return it }
            }
        }
        return segments.firstOrNull { it.all(Char::isDigit) && it.length >= 10 }
    }

    /**
     * Mobile-site equivalent for the internal browser. The www reel/watch app
     * black-screens in WebView; m.facebook.com pages are server-rendered and
     * play reliably. Share/fb.watch links keep their URL (they redirect, and
     * the browser rewrites the landing page the same way).
     */
    fun mobileRewrite(url: HttpUrl): String {
        if (!SharedMedia.facebookHost(url.host)) return url.toString()
        videoIdFrom(url)?.let { return "https://m.facebook.com/watch/?v=$it" }
        if (url.host == "m.facebook.com") return url.toString()
        return url.newBuilder().host("m.facebook.com").build().toString()
    }

    private val formatKeys = listOf(
        "playable_url_quality_hd" to true,
        "browser_native_hd_url" to true,
        "hd_src" to true,
        "playable_url" to false,
        "browser_native_sd_url" to false,
        "sd_src" to false,
    )

    fun isMediaUrl(raw: String): Boolean {
        val url = raw.toHttpUrlOrNull() ?: return false
        return url.isHttps && url.port == 443 && url.host.endsWith(".fbcdn.net")
    }

    /**
     * The `efg` query param is base64 JSON naming the rendition, e.g.
     * {"vencode_tag":"progressive_hd"} / "dash_h264_..._video" / "..._audio".
     * It is the only reliable way to tell a progressive file (audio+video)
     * from a DASH video-only track, and HD from SD.
     */
    fun vencodeTag(url: HttpUrl): String? {
        val efg = url.queryParameter("efg") ?: return null
        val decoded = decodeBase64Url(efg) ?: return null
        return Regex(""""vencode_tag"\s*:\s*"([^"]+)"""").find(decoded)?.groupValues?.get(1)
    }

    /** Identity of one rendition across re-requests (signature params rotate). */
    fun renditionKey(url: String): String {
        val parsed = url.toHttpUrlOrNull() ?: return url.substringBefore('?')
        return vencodeTag(parsed) ?: parsed.pathSegments.lastOrNull().orEmpty()
    }

    /**
     * Classify one fbcdn media URL the page requested. Returns null for DASH
     * segments and video-only tracks (downloading those yields a silent or
     * partial file). The signature query (oh/oe/_nc_*) is KEPT — stripping it
     * was why every download 403'd; only the range params are dropped.
     */
    fun classifyMediaUrl(raw: String): FacebookFormat? {
        val url = raw.toHttpUrlOrNull() ?: return null
        if (!isMediaUrl(raw)) return null
        val path = url.encodedPath.lowercase()
        if (path.endsWith(".m4s") || path.endsWith(".mpd") || path.endsWith(".ts")) return null
        val clean = url.newBuilder()
            .removeAllQueryParameters("bytestart")
            .removeAllQueryParameters("byteend")
            .build().toString()
        val tag = vencodeTag(url)?.lowercase()
        return when {
            tag != null && "audio" in tag -> FacebookFormat("Audio", clean, hd = false, audioOnly = true)
            tag != null && "progressive" in tag -> {
                val hd = "hd" in tag
                FacebookFormat(if (hd) "HD" else "SD", clean, hd)
            }
            tag != null -> null // DASH video-only track or other non-progressive rendition
            path.endsWith(".m4a") -> FacebookFormat("Audio", clean, hd = false, audioOnly = true)
            path.endsWith(".mp4") -> FacebookFormat("SD", clean, hd = false)
            else -> null
        }
    }

    /**
     * Collapse everything detected for one video to at most best HD + best SD
     * + best audio. Input order is trust order: first entry per class wins.
     */
    fun collapseFormats(formats: List<FacebookFormat>): List<FacebookFormat> {
        val seen = HashSet<String>()
        val unique = formats.filter { seen.add(renditionKey(it.url) + "|" + it.audioOnly) }
        val result = mutableListOf<FacebookFormat>()
        unique.firstOrNull { it.hd && !it.audioOnly }?.let(result::add)
        unique.firstOrNull { !it.hd && !it.audioOnly }?.let(result::add)
        unique.firstOrNull { it.audioOnly }?.let(result::add)
        return result
    }

    /** Progressive HD/SD files embedded in a Facebook page's JSON payloads. */
    fun extractFormats(html: String): List<FacebookFormat> {
        val found = mutableListOf<FacebookFormat>()
        for ((key, hd) in formatKeys) {
            // First match per key only: reel pages embed other reels' URLs
            // further down, and those are not this video.
            val pattern = Regex(""""$key"\s*:\s*("(?:\\.|[^"\\])*")""")
            for (match in pattern.findAll(html)) {
                val value = runCatching { JSONTokener(match.groupValues[1]).nextValue().toString() }.getOrNull() ?: continue
                if (!isMediaUrl(value)) continue
                found += FacebookFormat(if (hd) "HD" else "SD", value, hd)
                break
            }
        }
        if (found.isEmpty()) {
            val doc = runCatching { Jsoup.parse(html) }.getOrNull()
            doc?.select("meta[property=og:video:secure_url], meta[property=og:video:url], meta[property=og:video]")
                ?.firstOrNull { isMediaUrl(it.attr("content")) }
                ?.let { found += FacebookFormat("SD", it.attr("content"), false) }
        }
        return collapseFormats(found)
    }

    private fun fetch(initial: HttpUrl, agent: String, allowed: (String) -> Boolean): Pair<HttpUrl, String>? {
        var url = initial
        repeat(6) {
            if (!url.isHttps || url.port != 443 || !allowed(url.host)) return null
            val request = Request.Builder().url(url)
                .header("User-Agent", agent)
                .header("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,image/avif,image/webp,*/*;q=0.8")
                .header("Accept-Language", "ar,en;q=0.8")
                .header("Upgrade-Insecure-Requests", "1")
                .header("Sec-Fetch-Mode", "navigate")
                .header("Sec-Fetch-Dest", "document")
                .build()
            val result = runCatching {
                client.newCall(request).execute().use { response ->
                    when {
                        response.isRedirect -> response.header("Location")?.let { url.resolve(it) } to null
                        response.isSuccessful -> {
                            val body = response.body ?: return@use null to null
                            // Facebook pages routinely exceed 8 MB; read a
                            // capped prefix (the JSON payloads sit early)
                            // instead of failing the whole fetch.
                            val cap = 20L * 1024 * 1024
                            val source = body.source()
                            source.request(cap + 1)
                            val buffer = source.buffer
                            url to buffer.readUtf8(minOf(buffer.size, cap))
                        }
                        else -> null to null
                    }
                }
            }.getOrNull() ?: return null
            val (next, html) = result
            if (html != null) return url to html
            url = next ?: return null
        }
        return null
    }

    private fun page(initial: HttpUrl, allowed: (String) -> Boolean): String =
        fetch(initial, MOBILE_UA, allowed)?.second ?: error("Page unavailable")

    /**
     * Size of one media file via a 1-byte range GET. Returns bytes > 0,
     * 0 when alive but size unknown, -1 when the URL is dead (403/404/410).
     */
    suspend fun probeSize(url: String, cookie: String? = null): Long = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder().url(url)
                .header("User-Agent", MOBILE_UA)
                .header("Referer", "https://m.facebook.com/")
                .header("Range", "bytes=0-0")
                .apply { if (!cookie.isNullOrBlank()) header("Cookie", cookie) }
                .build()
            probeClient.newCall(request).execute().use { response ->
                when {
                    response.code in setOf(403, 404, 410) -> -1L
                    !response.isSuccessful -> 0L
                    else -> {
                        val range = response.header("Content-Range")
                        val total = range?.substringAfterLast('/')?.toLongOrNull()
                        total ?: if (response.code == 200) response.body?.contentLength()?.takeIf { it > 0 } ?: 0L else 0L
                    }
                }
            }
        }.getOrDefault(0L)
    }

    /** Probe all formats in parallel, drop dead ones, attach sizes. */
    suspend fun withSizes(formats: List<FacebookFormat>, cookie: String? = null): List<FacebookFormat> =
        coroutineScope {
            formats.map { format ->
                async {
                    val size = probeSize(format.url, cookie)
                    if (size < 0) null else format.copy(sizeBytes = size.takeIf { it > 0 })
                }
            }.awaitAll().filterNotNull()
        }

    fun formatSize(bytes: Long?): String? {
        if (bytes == null || bytes <= 0) return null
        val mb = bytes / (1024.0 * 1024.0)
        return if (mb >= 1) "%.1f MB".format(mb) else "%.0f KB".format(bytes / 1024.0)
    }

    /**
     * Direct extraction for public videos, yt-dlp style: resolve the id, then read the
     * mobile watch page, the official embed page, and the desktop watch page.
     * Returns null when Facebook gates the video behind login; the internal
     * browser is the fallback for that case.
     */
    suspend fun resolveFacebook(link: SharedMedia): FacebookVideo? = withContext(Dispatchers.IO) {
        val allowed = { host: String -> SharedMedia.facebookHost(host) || host == "fb.watch" }
        var id = videoIdFrom(link.url)
        var title = ""
        if (id == null) {
            // Share / fb.watch links carry no id; follow them once to learn it.
            val landed = fetch(link.url, MOBILE_UA, allowed)
            if (landed != null) {
                id = videoIdFrom(landed.first)
                title = ogTitle(landed.second)
                val formats = withSizes(extractFormats(landed.second))
                if (formats.isNotEmpty()) {
                    return@withContext FacebookVideo(title.ifBlank { "Facebook video" }, formats)
                }
            }
        }
        val pages = buildList {
            if (id != null) {
                add("https://m.facebook.com/watch/?v=$id" to MOBILE_UA)
            }
            val encoded = URLEncoder.encode(link.url.toString(), "UTF-8")
            add("https://www.facebook.com/plugins/video.php?href=$encoded&show_text=false" to desktopAgent)
            add(link.url.toString() to MOBILE_UA)
            if (id != null) {
                add("https://www.facebook.com/watch/?v=$id" to desktopAgent)
            }
            add(link.url.toString() to desktopAgent)
        }
        for ((pageUrl, agent) in pages) {
            val url = pageUrl.toHttpUrlOrNull() ?: continue
            val fetched = fetch(url, agent, allowed) ?: continue
            if (title.isBlank()) title = ogTitle(fetched.second)
            val formats = withSizes(extractFormats(fetched.second))
            if (formats.isNotEmpty()) {
                return@withContext FacebookVideo(title.ifBlank { "Facebook video" }, formats)
            }
        }
        null
    }

    private fun ogTitle(html: String): String =
        runCatching {
            Jsoup.parse(html).selectFirst("meta[property=og:title]")?.attr("content").orEmpty()
        }.getOrDefault("")

    /** Cookies the internal browser holds, for downloads that need the session. */
    fun sessionCookie(): String? =
        runCatching {
            val manager = CookieManager.getInstance()
            listOf("https://www.facebook.com", "https://m.facebook.com")
                .mapNotNull { manager.getCookie(it) }
                .joinToString("; ").ifBlank { null }
        }.getOrNull()

    /** Enqueue one format with Android DownloadManager; returns the download id. */
    fun downloadFormat(context: Context, format: FacebookFormat, title: String): Long {
        val safeTitle = title.replace(Regex("""[\\/:*?"<>|]"""), " ").trim().take(80)
        val extension = if (format.audioOnly) "m4a" else "mp4"
        val filename = (safeTitle.ifBlank { "Facebook video" }) + " ${format.label}.$extension"
        val request = DownloadManager.Request(Uri.parse(format.url)).setTitle(title.ifBlank { "Facebook video" })
            .setMimeType(if (format.audioOnly) "audio/mp4" else "video/mp4")
            .addRequestHeader("User-Agent", MOBILE_UA)
            .addRequestHeader("Referer", "https://m.facebook.com/")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        sessionCookie()?.let { request.addRequestHeader("Cookie", it) }
        if (android.os.Build.VERSION.SDK_INT >= 29 ||
            context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED
        ) request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
        else request.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, filename)
        val manager = checkNotNull(context.getSystemService(DownloadManager::class.java))
        return manager.enqueue(request)
    }

    suspend fun facebook(context: Context, link: SharedMedia): Long {
        val video = resolveFacebook(link) ?: error("No public video file")
        return downloadFormat(context, video.formats.first(), video.title)
    }

    data class Track(val title: String, val artist: String, val seconds: Long)

    suspend fun track(id: String): Track = withContext(Dispatchers.IO) {
        val url = checkNotNull("https://open.spotify.com/embed/track/$id".toHttpUrlOrNull())
        val html = page(url) { it == "open.spotify.com" }
        val data = Jsoup.parse(html).getElementById("__NEXT_DATA__")?.data() ?: error("No track metadata")
        val entity = JSONObject(data).getJSONObject("props").getJSONObject("pageProps")
            .getJSONObject("state").getJSONObject("data").getJSONObject("entity")
        val title = entity.optString("name").ifBlank { entity.optString("title") }
        val artist = entity.optJSONArray("artists")?.optJSONObject(0)?.optString("name").orEmpty()
            .ifBlank { entity.optString("subtitle") }
        require(title.isNotBlank() && artist.isNotBlank())
        Track(title, artist, entity.optLong("duration") / 1000)
    }

    fun matches(track: Track, video: VideoItem): Boolean {
        fun words(value: String) = Regex("""[\p{L}\p{N}]+""").findAll(value.lowercase()).map { it.value }.toSet()
        val title = words(video.title)
        val expected = words(track.title)
        val artist = words(track.artist)
        val versions = setOf("live", "cover", "remix", "karaoke", "sped", "slowed", "instrumental", "حفلة", "ريمكس")
        return expected.isNotEmpty() && artist.isNotEmpty() && title.containsAll(expected) &&
            (title + words(video.channel)).containsAll(artist) && (title intersect versions).all { it in expected } &&
            track.seconds > 0 && kotlin.math.abs(track.seconds - video.durationSec) <= 3
    }
}

/** Minimal base64url decoder (java.util.Base64 needs API 26, minSdk is 24). */
private fun decodeBase64Url(value: String): String? {
    val alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789-_"
    val clean = value.trimEnd('=')
    if (clean.isEmpty() || clean.any { it !in alphabet }) return null
    val out = StringBuilder()
    var buffer = 0
    var bits = 0
    for (char in clean) {
        buffer = (buffer shl 6) or alphabet.indexOf(char)
        bits += 6
        if (bits >= 8) {
            bits -= 8
            out.append(((buffer shr bits) and 0xFF).toChar())
        }
    }
    return out.toString()
}
