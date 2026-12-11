package com.tensei.freetube

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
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

/** One downloadable progressive file for a Facebook video. */
internal data class FacebookFormat(val label: String, val url: String, val hd: Boolean)

internal data class FacebookVideo(val title: String, val formats: List<FacebookFormat>)

internal object SharedMediaResolver {
    private val client = OkHttpClient.Builder().followRedirects(false).callTimeout(20, TimeUnit.SECONDS).build()
    private const val mobileAgent =
        "Mozilla/5.0 (Linux; Android 13; SM-S931B) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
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

    private val formatKeys = listOf(
        "playable_url_quality_hd" to true,
        "browser_native_hd_url" to true,
        "playable_url" to false,
        "browser_native_sd_url" to false,
    )

    fun isMediaUrl(raw: String): Boolean {
        val url = raw.toHttpUrlOrNull() ?: return false
        return url.isHttps && url.port == 443 && url.host.endsWith(".fbcdn.net")
    }

    /** Progressive HD/SD files embedded in a Facebook page's JSON payloads. */
    fun extractFormats(html: String): List<FacebookFormat> {
        val found = LinkedHashMap<String, FacebookFormat>()
        for ((key, hd) in formatKeys) {
            val pattern = Regex(""""$key"\s*:\s*("(?:\\.|[^"\\])*")""")
            for (match in pattern.findAll(html)) {
                val value = runCatching { JSONTokener(match.groupValues[1]).nextValue().toString() }.getOrNull() ?: continue
                if (!isMediaUrl(value)) continue
                val dedupeKey = value.substringBefore('?')
                if (dedupeKey !in found) {
                    found[dedupeKey] = FacebookFormat(if (hd) "HD" else "SD", value, hd)
                }
            }
        }
        val doc = runCatching { Jsoup.parse(html) }.getOrNull()
        doc?.select("meta[property=og:video:secure_url], meta[property=og:video:url], meta[property=og:video]")
            ?.forEach { meta ->
                val value = meta.attr("content")
                if (isMediaUrl(value) && value.substringBefore('?') !in found) {
                    found[value.substringBefore('?')] = FacebookFormat("SD", value, false)
                }
            }
        return found.values.sortedByDescending { it.hd }
    }

    private fun fetch(initial: HttpUrl, agent: String, allowed: (String) -> Boolean): Pair<HttpUrl, String>? {
        var url = initial
        repeat(6) {
            if (!url.isHttps || url.port != 443 || !allowed(url.host)) return null
            val request = Request.Builder().url(url)
                .header("User-Agent", agent)
                .header("Accept", "text/html,application/xhtml+xml")
                .header("Accept-Language", "ar,en;q=0.8")
                .build()
            val result = runCatching {
                client.newCall(request).execute().use { response ->
                    when {
                        response.isRedirect -> response.header("Location")?.let { url.resolve(it) } to null
                        response.isSuccessful -> {
                            val body = response.body ?: return@use null to null
                            if (body.source().request(8L * 1024 * 1024 + 1)) null to null
                            else url to body.string()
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
        fetch(initial, mobileAgent, allowed)?.second ?: error("Page unavailable")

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
            val landed = fetch(link.url, mobileAgent, allowed)
            if (landed != null) {
                id = videoIdFrom(landed.first)
                title = ogTitle(landed.second)
                extractFormats(landed.second).takeIf { it.isNotEmpty() }?.let {
                    return@withContext FacebookVideo(title.ifBlank { "Facebook video" }, it)
                }
            }
        }
        val pages = buildList {
            if (id != null) {
                add("https://m.facebook.com/watch/?v=$id" to mobileAgent)
                add("https://www.facebook.com/watch/?v=$id" to desktopAgent)
            }
            val encoded = URLEncoder.encode(link.url.toString(), "UTF-8")
            add("https://www.facebook.com/plugins/video.php?href=$encoded&show_text=false" to desktopAgent)
            add(link.url.toString() to desktopAgent)
        }
        for ((pageUrl, agent) in pages) {
            val url = pageUrl.toHttpUrlOrNull() ?: continue
            val fetched = fetch(url, agent, allowed) ?: continue
            if (title.isBlank()) title = ogTitle(fetched.second)
            val formats = extractFormats(fetched.second)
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

    /** Enqueue one format with Android DownloadManager; returns the download id. */
    fun downloadFormat(context: Context, format: FacebookFormat, title: String): Long {
        val safeTitle = title.replace(Regex("""[\\/:*?"<>|]"""), " ").trim().take(80)
        val filename = (safeTitle.ifBlank { "Facebook video" }) + " ${format.label}.mp4"
        val request = DownloadManager.Request(Uri.parse(format.url)).setTitle(title.ifBlank { "Facebook video" })
            .setMimeType("video/mp4")
            .addRequestHeader("User-Agent", mobileAgent)
            .addRequestHeader("Referer", "https://www.facebook.com/")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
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
