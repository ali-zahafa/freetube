package com.tensei.freetube

import android.app.DownloadManager
import android.content.Context
import android.net.Uri
import android.os.Environment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import org.json.JSONTokener
import org.jsoup.Jsoup
import java.util.concurrent.TimeUnit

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

internal object SharedMediaResolver {
    private val client = OkHttpClient.Builder().followRedirects(false).callTimeout(15, TimeUnit.SECONDS).build()
    private const val agent = "Mozilla/5.0 (Linux; Android 13) AppleWebKit/537.36 Chrome/131.0 Mobile Safari/537.36"

    class PageRejected(val status: Int) : java.io.IOException("HTTP $status")
    class NoVideoFile : java.io.IOException("No public video file")

    private fun page(initial: HttpUrl, allowed: (String) -> Boolean): String {
        var url = initial
        repeat(5) {
            require(url.isHttps && url.port == 443 && allowed(url.host))
            client.newCall(Request.Builder().url(url).header("User-Agent", agent).build()).execute().use { response ->
                if (response.isRedirect) {
                    url = requireNotNull(response.header("Location")?.let { url.resolve(it) })
                } else {
                    if (!response.isSuccessful) throw PageRejected(response.code)
                    val body = checkNotNull(response.body)
                    val source = body.source()
                    check(!source.request(6L * 1024 * 1024 + 1))
                    return body.string()
                }
            }
        }
        error("Too many redirects")
    }

    suspend fun facebook(context: Context, link: SharedMedia): Long = withContext(Dispatchers.IO) {
        val html = page(link.url) { SharedMedia.facebookHost(it) || it == "fb.watch" }
        val doc = Jsoup.parse(html)
        val candidates = sequence {
            for (node in doc.select("video[src], video source[src]")) yield(node.attr("src"))
            for (node in doc.select("meta[itemprop=contentUrl]")) yield(node.attr("content"))
            for (key in listOf("browser_native_hd_url", "browser_native_sd_url", "playable_url_quality_hd", "playable_url", "contentUrl")) {
                val pattern = Regex(""""$key"\s*:\s*("(?:\\.|[^"\\])*")""")
                for (match in pattern.findAll(html)) yield(JSONTokener(match.groupValues[1]).nextValue().toString())
            }
            for (meta in doc.select("meta[property=og:video:secure_url], meta[property=og:video:url], meta[property=og:video]")) yield(meta.attr("content"))
        }
        val media = candidates.mapNotNull { it.toHttpUrlOrNull() }.firstOrNull {
            it.isHttps && it.port == 443 && it.host.endsWith(".fbcdn.net")
        } ?: throw NoVideoFile()
        val title = doc.selectFirst("meta[property=og:title]")?.attr("content").orEmpty().ifBlank { "Facebook video" }
        val filename = "Facebook-${System.currentTimeMillis()}.mp4"
        val request = DownloadManager.Request(Uri.parse(media.toString())).setTitle(title)
            .setMimeType("video/mp4").addRequestHeader("User-Agent", agent)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
        if (android.os.Build.VERSION.SDK_INT >= 29 || context.checkSelfPermission(android.Manifest.permission.WRITE_EXTERNAL_STORAGE) == android.content.pm.PackageManager.PERMISSION_GRANTED)
            request.setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
        else request.setDestinationInExternalFilesDir(context, Environment.DIRECTORY_DOWNLOADS, filename)
        val manager = checkNotNull(context.getSystemService(DownloadManager::class.java))
        manager.enqueue(request)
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
