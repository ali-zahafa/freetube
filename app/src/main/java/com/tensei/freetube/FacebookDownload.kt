package com.tensei.freetube

import android.content.Context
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
import java.io.IOException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * Facebook downloads run through the app's own download library, exactly
 * like YouTube downloads: the finished file lands in the download folder and
 * the item appears in Saved > Downloads (Videos, or Music for audio-only),
 * playable offline and deletable from there.
 */
internal object FacebookDownloads {
    private val client = OkHttpClient.Builder()
        .callTimeout(0, TimeUnit.MILLISECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .build()

    /** Library height for a format: real DASH tier, nominal for progressive. */
    fun libraryHeight(format: FacebookFormat, audioOnly: Boolean): Int = when {
        audioOnly -> 0
        format.height > 0 -> format.height
        format.hd -> 720
        else -> 480
    }

    fun detail(format: FacebookFormat, audioOnly: Boolean): String = when {
        audioOnly -> "Facebook · Audio M4A"
        format.height > 0 -> "Facebook · ${format.label} ${format.height}p"
        else -> "Facebook · ${format.label}"
    }

    /**
     * Queue one format (or its audio) in the library. Returns false when the
     * same item is already in Downloads.
     */
    fun enqueue(
        context: Context,
        video: FacebookVideo,
        format: FacebookFormat,
        audioOnly: Boolean = false,
    ): Boolean {
        val appContext = context.applicationContext
        return Downloads.enqueueExternal(
            videoId = video.libraryId,
            title = video.title,
            channel = "Facebook",
            thumbnail = video.thumbnail,
            durationSec = video.durationSec,
            height = libraryHeight(format, audioOnly),
            container = if (audioOnly) "m4a" else "mp4",
            detail = detail(format, audioOnly),
            total = format.sizeBytes ?: -1L,
        ) { task -> run(appContext, task, format, audioOnly) }
    }

    private suspend fun run(
        context: Context,
        task: DownloadTask,
        format: FacebookFormat,
        audioOnly: Boolean,
    ) {
        val dir = task.file.parentFile ?: error("No download folder")
        dir.mkdirs()
        val videoPart = File(dir, task.fileName + ".video.part")
        val audioPart = File(dir, task.fileName + ".audio.part")
        try {
            when {
                audioOnly && format.audioOnly -> {
                    // DASH audio track: already a standalone M4A file.
                    transfer(format.url, audioPart, task, 0L)
                    moveInto(audioPart, task.file)
                }
                audioOnly && format.audioUrl != null -> {
                    transfer(format.audioUrl, audioPart, task, 0L)
                    moveInto(audioPart, task.file)
                }
                audioOnly -> {
                    // Strip the audio out of the progressive MP4 on-device.
                    task.status = DownloadStatus.Processing
                    extractAudioToFile(context, format.url, audioPart)
                    moveInto(audioPart, task.file)
                }
                format.audioUrl != null -> {
                    // DASH HD: video-only + audio-only tracks, muxed here.
                    val videoBytes = transfer(format.url, videoPart, task, 0L)
                    transfer(format.audioUrl, audioPart, task, videoBytes)
                    task.status = DownloadStatus.Processing
                    val ctx = currentCoroutineContext()
                    task.file.delete()
                    Downloads.mux(videoPart, audioPart, task.file, "mp4") { ctx.ensureActive() }
                }
                else -> {
                    transfer(format.url, videoPart, task, 0L)
                    moveInto(videoPart, task.file)
                }
            }
        } finally {
            videoPart.delete()
            audioPart.delete()
        }
    }

    private fun moveInto(part: File, target: File) {
        target.delete()
        if (!part.renameTo(target)) {
            part.copyTo(target, overwrite = true)
            part.delete()
        }
    }

    /**
     * Stream one fbcdn file to [target], reporting into the task. [base] is
     * bytes already fetched (the other DASH track) so progress is combined.
     * Returns bytes written.
     */
    private suspend fun transfer(
        url: String,
        target: File,
        task: DownloadTask,
        base: Long,
    ): Long = withContext(Dispatchers.IO) {
        val ctx = currentCoroutineContext()
        val request = Request.Builder().url(url)
            .header("User-Agent", SharedMediaResolver.MOBILE_UA)
            .header("Referer", "https://m.facebook.com/")
            .apply { SharedMediaResolver.sessionCookie()?.let { header("Cookie", it) } }
            .build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("Facebook refused the download (HTTP ${response.code})")
            val body = response.body ?: throw IOException("Empty response from Facebook")
            val length = body.contentLength()
            if (task.total <= 0 && length > 0) task.total = base + length
            var written = 0L
            body.byteStream().use { input ->
                target.outputStream().use { output ->
                    val buffer = ByteArray(128 * 1024)
                    while (true) {
                        ctx.ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        output.write(buffer, 0, read)
                        written += read
                        task.downloaded = base + written
                    }
                }
            }
            if (length > 0 && written < length) {
                throw IOException("Download incomplete ($written of $length bytes)")
            }
            written
        }
    }

    /** Audio-only fallback: strip the video track from a progressive MP4. */
    @androidx.annotation.OptIn(UnstableApi::class)
    private suspend fun extractAudioToFile(context: Context, videoUrl: String, output: File) {
        withContext(Dispatchers.Main.immediate) {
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
                output.delete()
                transformer.start(Composition.Builder(listOf(sequence)).build(), output.absolutePath)
                done.await()
            } finally {
                if (!done.isCompleted) transformer.cancel()
            }
        }
    }

    /**
     * Item for background listening: streams the audio track (or the
     * progressive file's audio) through the normal player/media session, so
     * notification controls, screen-off playback and title/thumbnail come
     * from the existing machinery. Null when no streamable URL is known.
     */
    fun backgroundListenItem(video: FacebookVideo): VideoItem? {
        val url = video.formats.firstOrNull { it.audioOnly }?.url
            ?: video.formats.firstOrNull { it.audioUrl != null }?.audioUrl
            ?: video.formats.filter { !it.audioOnly }.minByOrNull { it.sizeBytes ?: Long.MAX_VALUE }?.url
            ?: return null
        return VideoItem(
            id = video.libraryId,
            title = video.title,
            channel = "Facebook",
            channelUrl = null,
            thumbnail = video.thumbnail,
            avatar = null,
            durationSec = video.durationSec,
            views = 0L,
            uploaded = null,
            localUri = url,
        )
    }
}
