package com.tensei.freetube

import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.Timeline
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.analytics.AnalyticsListener
import androidx.media3.exoplayer.source.LoadEventInfo
import androidx.media3.exoplayer.source.MediaLoadData
import androidx.media3.exoplayer.source.MediaSource
import java.io.IOException

object StreamRecovery {
    // Compose-observable state is required here: PlayerState observes recovery completion
    // to switch to the website player when every direct-stream route has failed.
    var recovering: String? by androidx.compose.runtime.mutableStateOf(null)
        internal set
    var failed: Pair<String, String>? by androidx.compose.runtime.mutableStateOf(null)
        internal set

    internal enum class Route { DirectProgressive, Muxed, Hls, Dash, ExtractedMuxed, ExtractedHls, ExtractedDash }

    private val routes = android.util.LruCache<String, Route>(64)
    fun reset(videoId: String) {
        routes.remove(videoId)
        if (failed?.first == videoId) failed = null
    }
    internal fun routeFor(videoId: String): Route? = routes.get(videoId)
    internal fun setRoute(videoId: String, route: Route) { routes.put(videoId, route) }
}

@OptIn(UnstableApi::class)
internal class StreamRecoverer(
    private val player: ExoPlayer,
    private val sources: MediaSource.Factory,
    private val resolver: java.util.concurrent.Executor,
    private val cache: androidx.media3.datasource.cache.SimpleCache?,
) : Player.Listener {
    private val main = Handler(Looper.getMainLooper())
    private val generation = PlaybackRecoveryGeneration()
    private var lastId: String? = null
    private var attempt = 0
    private var activeRecovery = false

    private var firstFailure: String? = null
    private var latestFailure: String? = null
    private var firstRequest: android.net.Uri? = null
    private val loads = object : AnalyticsListener {
        override fun onLoadError(
            eventTime: AnalyticsListener.EventTime,
            loadEventInfo: LoadEventInfo,
            mediaLoadData: MediaLoadData,
            error: IOException,
            wasCanceled: Boolean,
        ) {
            val timeline = eventTime.timeline
            if (wasCanceled || eventTime.windowIndex !in 0 until timeline.windowCount) return
            val window = timeline.getWindow(eventTime.windowIndex, Timeline.Window())
            if (window.mediaItem.mediaId != player.currentMediaItem?.mediaId) return
            val http = httpStatus(error) ?: return
            val request = loadEventInfo.dataSpec.uri
            val track = when {
                mediaLoadData.dataType == C.DATA_TYPE_MANIFEST -> "manifest"
                mediaLoadData.trackType == C.TRACK_TYPE_AUDIO -> "audio"
                mediaLoadData.trackType == C.TRACK_TYPE_VIDEO -> "video"
                else -> mediaLoadData.trackFormat?.sampleMimeType ?: "unknown"
            }
            val protocol = when (window.manifest) {
                is androidx.media3.exoplayer.dash.manifest.DashManifest -> "DASH"
                is androidx.media3.exoplayer.hls.HlsManifest -> "HLS"
                else -> "unknown"
            }
            val entry = "$http $track/$protocol @${eventTime.eventPlaybackPositionMs}ms"
            if (firstFailure == null) {
                firstFailure = entry
                firstRequest = request
            }
            val comparison = if (request == firstRequest) "same URL" else "different URL"
            latestFailure = "$entry ($comparison)"
        }
    }

    init { player.addAnalyticsListener(loads) }

    private val stall = BufferingProgress()
    private val checkStall = object : Runnable {
        override fun run() {
            if (!watchBuffering()) return
            if (stall.sample(android.os.SystemClock.elapsedRealtime(), player.currentPosition, player.bufferedPosition)) {
                Log.w(TAG, "Buffer stopped advancing at ${player.currentPosition} ms; stage=$attempt")
                recover(-1)
            }
            scheduleCheck()
        }
    }

    private fun watchBuffering() = !activeRecovery && player.playWhenReady &&
        player.playbackState == Player.STATE_BUFFERING &&
        player.playbackSuppressionReason == Player.PLAYBACK_SUPPRESSION_REASON_NONE &&
        player.currentMediaItem?.localConfiguration?.uri?.scheme != "file" &&
        StreamRecovery.failed?.first != player.currentMediaItem?.mediaId

    private fun scheduleCheck() {
        main.removeCallbacks(checkStall)
        if (watchBuffering()) main.postDelayed(checkStall, 2000) else stall.reset()
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.contains(Player.EVENT_POSITION_DISCONTINUITY) || events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)) stall.reset()
        if (events.contains(Player.EVENT_PLAYBACK_STATE_CHANGED) || events.contains(Player.EVENT_PLAY_WHEN_READY_CHANGED) ||
            events.contains(Player.EVENT_POSITION_DISCONTINUITY) || events.contains(Player.EVENT_PLAYBACK_SUPPRESSION_REASON_CHANGED)) scheduleCheck()
    }

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        val id = mediaItem?.mediaId
        if (id == lastId) return
        generation.invalidate()
        StreamRecovery.recovering = null
        lastId = id
        firstFailure = null
        latestFailure = null
        firstRequest = null
        attempt = 0
        activeRecovery = false
        id?.let(StreamRecovery::reset)
        StreamRecovery.failed = null
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
        if (playWhenReady && WebPlaybackSession.background) WebPlaybackSession.stop()
        if (!playWhenReady && activeRecovery) {
            generation.invalidate()
            activeRecovery = false
            StreamRecovery.recovering = null
        }
    }

    fun release() {
        generation.invalidate()
        activeRecovery = false
        StreamRecovery.recovering = null
        main.removeCallbacksAndMessages(null)
        player.removeAnalyticsListener(loads)
        player.removeListener(this)
    }

    override fun onPlayerError(error: PlaybackException) {
        val status = httpStatus(error) ?: -1
        if (status !in setOf(400, 403, 404, 410) &&
            error.errorCode != PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED &&
            error.errorCode != PlaybackException.ERROR_CODE_IO_UNSPECIFIED) return
        recover(status)
    }

    private fun recover(status: Int) {
        val item = player.currentMediaItem ?: return
        if (item.localConfiguration?.uri?.scheme == "file") return
        val id = item.mediaId
        if (activeRecovery) return
        if (id != lastId) { lastId = id; attempt = 0 }

        if (attempt >= MAX_ATTEMPTS) {
            StreamRecovery.failed = id to diagnosticMessage(id, status, attempt)
            return
        }

        val position = player.currentPosition.coerceAtLeast(0L)
        val shouldPlay = player.playWhenReady
        activeRecovery = true
        StreamRecovery.failed = null
        StreamRecovery.recovering = id
        runStage(item, id, position, shouldPlay, status, ++attempt, generation.snapshot())
    }

    private fun runStage(
        item: MediaItem,
        id: String,
        position: Long,
        shouldPlay: Boolean,
        status: Int,
        stage: Int,
        token: Long,
    ) {
        resolver.execute {
            if (!generation.isCurrent(token)) return@execute
            val result = runCatching {
                when (stage) {
                    1 -> {
                        evictFailedCache(id)
                        StreamCache.invalidate(id)
                        VisitorDataProvider.invalidate()
                        kotlinx.coroutines.runBlocking { FreeTubeApplication.poTokenGenerator.invalidate() }
                        StreamCache.getOrLoad(id)
                        null
                    }
                    2, 3, 4 -> {
                        val info = StreamCache.get(id) ?: StreamCache.getOrLoad(id)
                        val picked = StreamSelection.pick(info)
                        when {
                            stage == 2 && !info.hlsUrl.isNullOrBlank() -> StreamRecovery.Route.ExtractedHls
                            stage == 3 && !info.dashMpdUrl.isNullOrBlank() -> StreamRecovery.Route.ExtractedDash
                            stage == 4 && picked.muxed != null -> StreamRecovery.Route.ExtractedMuxed
                            else -> error("Source unavailable for stage $stage")
                        }
                    }
                    else -> {
                        evictFailedCache(id)
                        StreamCache.invalidate(id)
                        val clientIndex = stage - 5
                        check(PlayerFallback.forceClientFallback(id, clientIndex)) {
                            "No playable direct stream from fallback clients"
                        }
                        val direct = checkNotNull(PlayerFallback.directStreams(id)) {
                            "Fallback player response contained no supported direct URLs"
                        }
                        when {
                            direct.hlsUrl != null -> StreamRecovery.Route.Hls
                            direct.dashManifestUrl != null -> StreamRecovery.Route.Dash
                            direct.muxedUrl != null -> StreamRecovery.Route.Muxed
                            else -> StreamRecovery.Route.DirectProgressive
                        }
                    }
                }
            }
            main.post {
                // Ignore stale callbacks without clearing a newer video's recovery state.
                if (!generation.isCurrent(token) || player.currentMediaItem?.mediaId != id) return@post
                result.mapCatching { route ->
                    if (route == null) StreamRecovery.reset(id) else StreamRecovery.setRoute(id, route)
                    // MediaSource creation can also fail synchronously; keep it inside
                    // the same bounded recovery sequence instead of crashing main.
                    resume(item, position, shouldPlay)
                }.onFailure { failure ->
                    Log.w(TAG, "Recovery stage $stage failed for $id", failure)
                    if (stage < MAX_ATTEMPTS) {
                        attempt = stage + 1
                        runStage(item, id, position, shouldPlay, httpStatus(failure) ?: status, stage + 1, token)
                    } else {
                        activeRecovery = false
                        StreamRecovery.recovering = null
                        StreamRecovery.failed = id to diagnosticMessage(id, httpStatus(failure) ?: status, stage)
                    }
                }
            }
        }
    }

    private fun evictFailedCache(id: String) {
        StreamCache.get(id)?.let { info ->
            val picked = StreamSelection.pick(info)
            listOfNotNull(picked.video?.content, picked.muxed?.content, picked.audio?.content)
                .forEach { url -> runCatching { cache?.removeResource(url) } }
        }
    }

    private fun resume(item: MediaItem, positionMs: Long, playWhenReady: Boolean) {
        val index = player.currentMediaItemIndex
        if (index < 0) {
            activeRecovery = false
            StreamRecovery.recovering = null
            return
        }
        player.addMediaSource(index + 1, sources.createMediaSource(item))
        player.removeMediaItem(index)
        player.seekTo(index, positionMs)
        player.prepare()
        player.playWhenReady = playWhenReady
        activeRecovery = false
        StreamRecovery.recovering = null
    }

    private fun diagnosticMessage(id: String, status: Int, stage: Int): String {
        val route = StreamRecovery.routeFor(id)?.name ?: "Default"
        val reason = PlayerFallback.lastFailureReason(id)?.substringAfterLast(" | ") ?: "unknown"
        return "First load error: ${firstFailure ?: "unobserved"}\n" +
            "Last load error: ${latestFailure ?: "unobserved"}\n" +
            "Recovery $stage: $route | HTTP $status\n$reason"
    }

    private fun httpStatus(error: Throwable): Int? =
        generateSequence(error) { it.cause }
            .filterIsInstance<HttpDataSource.InvalidResponseCodeException>()
            .firstOrNull()?.responseCode

    private companion object {
        const val TAG = "freetubeRecovery"
        const val MAX_ATTEMPTS = 8
    }
}
