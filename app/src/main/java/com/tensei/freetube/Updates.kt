package com.tensei.freetube

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.kyant.backdrop.Backdrop
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Request
import org.json.JSONObject
import java.io.File

@Immutable
data class UpdateInfo(
    val version: String,
    val tag: String,
    val notes: String,
    val apkUrl: String,
    val sizeBytes: Long,
)

/**
 * Shown when the GitHub release body is empty (or when testing an APK that is
 * newer than the latest published release). Keep this in sync with the build.
 */
internal val RELEASE_NOTES = """
    • Added Caption support: Choose from all available subtitle and caption languages in the player without playback interruption.
    • Fixed bottom bar: Liquid Glass active pill now renders behind tab icons and labels, matches glass blur at rest, and clears on hold.
    • Added multiple Google/YouTube account login: Easily add, switch between, or remove accounts with smooth switching animations.
    • Added landscape video gestures switch: Easily turn on or off volume (right edge) and brightness (left edge) vertical swipes in Settings.
    • Adaptive stream quality: Auto resolution adapts to your measured connection speed to prevent buffering on videos and Shorts.
    • Reorganized Settings: Appearance & Theme followed by General with corrected switch text layouts.
    • Replaced header mark with the official freetube app icon.
""".trimIndent()

/**
 * Checks the GitHub releases feed, downloads the newest APK and hands it to the system installer.
 * No server, no account: the release page is the source of truth.
 */
@Stable
class UpdateState(private val scope: CoroutineScope) {

    var info by mutableStateOf<UpdateInfo?>(null)
        private set
    var visible by mutableStateOf(false)
        private set
    var checking by mutableStateOf(false)
        private set
    var downloading by mutableStateOf(false)
        private set
    var progress by mutableFloatStateOf(0f)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var downloaded by mutableStateOf<File?>(null)
        private set
    var message by mutableStateOf<String?>(null)

    private var downloadJob: Job? = null

    fun check(manual: Boolean = false) {
        if (checking) return
        checking = true
        scope.launch {
            val latest = withContext(Dispatchers.IO) { runCatching { fetchLatest() }.getOrNull() }
            checking = false
            if (latest == null) {
                if (manual) message = "Couldn't check for updates. Try again in a moment."
                return@launch
            }
            if (isNewer(latest.version, BuildConfig.VERSION_NAME)) {
                info = latest
                error = null
                visible = true
            } else if (manual) {
                message = "You're on the latest version (${BuildConfig.VERSION_NAME})."
            }
        }
    }

    fun download(context: Context) {
        val update = info ?: return
        if (downloading) return
        downloading = true
        error = null
        progress = 0f
        downloadJob = scope.launch {
            val file = withContext(Dispatchers.IO) {
                runCatching { downloadApk(context, update) { p -> progress = p } }.getOrNull()
            }
            downloading = false
            downloadJob = null
            if (file != null) {
                downloaded = file
                install(context)
            } else {
                error = "Download failed. Check your connection and try again."
            }
        }
    }

    fun cancelDownload() {
        downloadJob?.cancel()
        downloadJob = null
        downloading = false
        progress = 0f
    }

    fun install(context: Context) {
        val file = downloaded ?: return
        if (Build.VERSION.SDK_INT >= 26 && !context.packageManager.canRequestPackageInstalls()) {
            error = "Allow installs from freetube, then tap Install again."
            runCatching {
                context.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.parse("package:${context.packageName}"),
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            }
            return
        }
        error = null
        runCatching {
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
        }.onFailure {
            error = "Couldn't open the installer. Try again."
        }
    }

    fun dismiss() {
        if (!downloading) visible = false
    }

    private fun fetchLatest(): UpdateInfo? {
        if (BuildConfig.REPOSITORY.isBlank()) return null
        var page = 1
        while (true) {
            val request = Request.Builder()
                .url("https://api.github.com/repos/${BuildConfig.REPOSITORY}/releases?per_page=50&page=$page")
                .header("Accept", "application/vnd.github+json").build()
            Net.client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return null
                val releases = org.json.JSONArray(response.body?.string().orEmpty())
                for (i in 0 until releases.length()) {
                    val release = releases.getJSONObject(i)
                    val tag = release.optString("tag_name")
                    if (!tag.matches(Regex("""tv-v\d+\.\d+\.\d+""")) ||
                        release.optBoolean("draft") || release.optBoolean("prerelease")) continue
                    val assets = release.optJSONArray("assets") ?: continue
                    for (j in 0 until assets.length()) {
                        val asset = assets.getJSONObject(j)
                        if (asset.optString("name") == "freetubeTV-${tag.removePrefix("tv-v")}.apk" ||
                            asset.optString("name") == "freetube-$tag.apk") {
                            return UpdateInfo(tag.removePrefix("tv-v"), tag, release.optString("body"),
                                asset.getString("browser_download_url"), asset.optLong("size"))
                        }
                    }
                }
                if (releases.length() < 50) return null
            }
            page++
        }
    }

    private suspend fun downloadApk(
        context: Context,
        update: UpdateInfo,
        onProgress: (Float) -> Unit,
    ): File {
        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val target = File(dir, "freetube.apk")
        if (target.exists()) target.delete()
        val request = Request.Builder()
            .url(update.apkUrl)
            .header("User-Agent", "freetube/${BuildConfig.VERSION_NAME}")
            .build()
        Net.client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) error("HTTP ${response.code}")
            val body = response.body ?: error("Empty download")
            val total = body.contentLength().takeIf { it > 0 } ?: update.sizeBytes
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var read: Int
                    var done = 0L
                    var lastTick = 0L
                    while (input.read(buffer).also { read = it } > 0) {
                        output.write(buffer, 0, read)
                        done += read
                        if (total > 0) {
                            val p = (done.toFloat() / total).coerceIn(0f, 1f)
                            val now = System.currentTimeMillis()
                            if (now - lastTick > 80 || p >= 1f) {
                                lastTick = now
                                withContext(Dispatchers.Main) { onProgress(p) }
                            }
                        }
                    }
                }
            }
        }
        if (target.length() <= 0L) error("Empty download")
        return target
    }
}

fun isNewerVersion(remote: String, current: String): Boolean {
    fun parts(value: String) = value.trim()
        .removePrefix("v")
        .removePrefix("V")
        .substringBefore('-')
        .split('.')
        .map { it.toIntOrNull() ?: 0 }
    val r = parts(remote)
    val c = parts(current)
    for (i in 0 until maxOf(r.size, c.size)) {
        val a = r.getOrElse(i) { 0 }
        val b = c.getOrElse(i) { 0 }
        if (a != b) return a > b
    }
    return false
}

private fun isNewer(remote: String, current: String) = isNewerVersion(remote, current)

private fun formatUpdateSize(bytes: Long): String = when {
    bytes <= 0L -> ""
    bytes >= 1024L * 1024L -> String.format("%.1f MB", bytes / (1024f * 1024f))
    bytes >= 1024L -> "${bytes / 1024L} KB"
    else -> "$bytes B"
}

@Composable
fun UpdateOverlay(state: UpdateState, backdrop: Backdrop) {
    val update = state.info ?: return
    if (!state.visible) return
    val context = LocalContext.current
    val install = remember { androidx.compose.ui.focus.FocusRequester() }
    val cancel = remember { androidx.compose.ui.focus.FocusRequester() }
    androidx.compose.ui.window.Dialog(onDismissRequest = { state.dismiss() }) {
        Column(Modifier.background(MaterialTheme.colorScheme.surface, RoundedCornerShape(18.dp)).padding(20.dp)) {
            Text("freetubeTV ${update.version}", style = MaterialTheme.typography.titleLarge)
            Text(state.error ?: update.notes, maxLines = 4, overflow = TextOverflow.Ellipsis)
            if (state.downloading) LinearProgressIndicator(progress = { state.progress })
            Button(modifier = Modifier.focusRequester(install).tvFocusRing(), enabled = !state.downloading,
                onClick = { if (state.downloaded != null) state.install(context) else state.download(context) }) {
                Text("Install")
            }
            TextButton(modifier = Modifier.focusRequester(cancel).tvFocusRing(),
                onClick = { if (state.downloading) state.cancelDownload() else state.dismiss() }) { Text("Cancel") }
        }
        androidx.compose.runtime.LaunchedEffect(state.downloading) {
            (if (state.downloading) cancel else install).requestFocus()
        }
    }
}
