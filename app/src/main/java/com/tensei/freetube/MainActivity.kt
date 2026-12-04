package com.tensei.freetube

import android.Manifest
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.tappableElement
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import kotlin.math.roundToInt
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.outlined.Download
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Subscriptions
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.AlertDialog
import androidx.compose.ui.res.stringResource
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val remotePointer by lazy { TvRemotePointer(this) }
    var voiceQuery by mutableStateOf<String?>(null)
    private val speech = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == RESULT_OK) {
            voiceQuery = result.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull { it.isNotBlank() }
        }
    }

    fun startVoiceSearch() {
        val intent = Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL, android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "Search FreeTube TV")
        try { speech.launch(intent) }
        catch (_: android.content.ActivityNotFoundException) {
            android.widget.Toast.makeText(this, "Voice recognition is unavailable on this box. Use the keyboard.", android.widget.Toast.LENGTH_LONG).show()
        }
    }

    fun toggleRemotePointer() = remotePointer.toggle()

    override fun dispatchKeyEvent(event: android.view.KeyEvent): Boolean {
        when (event.keyCode) {
            android.view.KeyEvent.KEYCODE_VOICE_ASSIST, android.view.KeyEvent.KEYCODE_SEARCH,
            android.view.KeyEvent.KEYCODE_ASSIST -> {
                if (event.action == android.view.KeyEvent.ACTION_UP) startVoiceSearch()
                return true
            }
        }
        return remotePointer.handle(event) || super.dispatchKeyEvent(event)
    }

    override fun dispatchGenericMotionEvent(event: android.view.MotionEvent): Boolean {
        if (event.isFromSource(android.view.InputDevice.SOURCE_MOUSE)) remotePointer.hide()
        return super.dispatchGenericMotionEvent(event)
    }

    private val notificationPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    private val storagePermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) {}
    internal var playerHolder: PlayerState? = null
    internal var shortsPlayerHolder: androidx.media3.exoplayer.ExoPlayer? = null
    internal var pipController: PipController? = null
    internal var intentHandler: ((Intent) -> Unit)? = null
    internal var clipboardVideo by mutableStateOf<YouTubeLinkTarget?>(null)
    private var checkedClipboard = false
    private var explicitVideoLink: YouTubeLinkTarget? = null
    private var lastClipboardVideo: Pair<YouTubeLinkTarget, Long>? = null
    private val exitFromNotification: () -> Unit = { finishAndRemoveTask() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        explicitVideoLink = parseIncomingIntent(intent)
        // The notification's close button stops playback in the service; it then asks the
        // visible UI (if any) to leave too, so freetube exits completely.
        AppExit.onExit = exitFromNotification
        enableEdgeToEdge()
        setHighestRefreshRate()
        enableHdrOutput()

        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        requestLegacyStoragePermissionOnce()
        setContent { FreeTubeTheme { FreeTubeApp() } }
    }

    /**
     * Android 10 and older need WRITE_EXTERNAL_STORAGE to save into the public Download folder.
     * Asked once; if refused, downloads still work and go to the app's own folder instead.
     */
    private fun requestLegacyStoragePermissionOnce() {
        if (Build.VERSION.SDK_INT > Build.VERSION_CODES.Q) return
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED) return
        val prefs = getSharedPreferences("downloads", MODE_PRIVATE)
        if (prefs.getBoolean("storage_permission_asked", false)) return
        prefs.edit().putBoolean("storage_permission_asked", true).apply()
        storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
    }

    override fun onDestroy() {
        if (AppExit.onExit === exitFromNotification) AppExit.onExit = null
        super.onDestroy()
    }

    override fun onResume() {
        super.onResume()
        setHighestRefreshRate()
        window.decorView.post { checkClipboardVideo() }
    }

    override fun onPause() {
        checkedClipboard = false
        super.onPause()
        shortsPlayerHolder?.pause()
    }

    override fun onStop() {
        super.onStop()
        shortsPlayerHolder?.pause()
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (!PipSettings.enabled) return
        val sp = shortsPlayerHolder
        if (sp != null && sp.isPlaying) {
            // Shorts should not enter PiP or play in background
            sp.pause()
            return
        }
        val pip = pipController ?: return
        if (!pip.supported) return
        val p = playerHolder
        if (p != null && p.isPlaying && !p.isMusicMode && !p.audioOnlyActive) {
            pip.enter(p.videoAspect.takeIf { it > 0 } ?: (16f / 9f))
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        explicitVideoLink = parseIncomingIntent(intent)
        if (explicitVideoLink != null) clipboardVideo = null
        intentHandler?.invoke(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) checkClipboardVideo()
    }

    private fun checkClipboardVideo() {
        if (checkedClipboard || !hasWindowFocus() ||
            !lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED) ||
            isInPictureInPictureMode
        ) return
        checkedClipboard = true
        val explicitTarget = explicitVideoLink
        explicitVideoLink = null
        val clipboard = getSystemService(ClipboardManager::class.java) ?: return
        val clip = runCatching { clipboard.primaryClip }.getOrNull() ?: return
        if (clip.itemCount == 0 ||
            clip.description.extras?.getBoolean("android.content.extra.IS_SENSITIVE") == true
        ) return
        val item = clip.getItemAt(0)
        val target = parseClipboardVideo(item.text?.toString() ?: item.uri?.toString().orEmpty()) ?: return
        val timestamp = if (Build.VERSION.SDK_INT >= 26) clip.description.timestamp else 0L
        val entry = target to timestamp
        if (lastClipboardVideo == entry) return
        lastClipboardVideo = entry
        if (target != explicitTarget) clipboardVideo = target
    }

    private fun setHighestRefreshRate() {
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val disp = display ?: return
                val currentMode = disp.mode
                val modes = disp.supportedModes
                val bestMode = modes
                    .filter { it.physicalWidth == currentMode.physicalWidth && it.physicalHeight == currentMode.physicalHeight }
                    .maxByOrNull { it.refreshRate }
                    ?: modes.maxByOrNull { it.refreshRate }
                if (bestMode != null) {
                    val lp = window.attributes
                    lp.preferredDisplayModeId = bestMode.modeId
                    lp.preferredRefreshRate = bestMode.refreshRate
                    window.attributes = lp
                }
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                @Suppress("DEPRECATION")
                val disp = windowManager.defaultDisplay ?: return
                val currentMode = disp.mode
                val modes = disp.supportedModes
                val bestMode = modes
                    .filter { it.physicalWidth == currentMode.physicalWidth && it.physicalHeight == currentMode.physicalHeight }
                    .maxByOrNull { it.refreshRate }
                    ?: modes.maxByOrNull { it.refreshRate }
                if (bestMode != null) {
                    val lp = window.attributes
                    lp.preferredDisplayModeId = bestMode.modeId
                    window.attributes = lp
                }
            }
        }
    }

    /**
     * HDR video only reaches the panel when the window opts into the HDR color mode.
     * Without this the compositor tone-maps 10-bit BT.2020 frames back to SDR.
     */
    private fun enableHdrOutput() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        runCatching {
            @Suppress("DEPRECATION")
            val disp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                display ?: return
            } else {
                windowManager.defaultDisplay
            }
            if (disp.hdrCapabilities?.supportedHdrTypes?.isNotEmpty() == true) {
                window.colorMode = android.content.pm.ActivityInfo.COLOR_MODE_HDR
            }
        }
    }
}

enum class Tab(val defaultLabel: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    Home("Home", Icons.Outlined.Home, Icons.Rounded.Home),
    Music("Music", Icons.Outlined.MusicNote, Icons.Rounded.MusicNote),
    Shorts("Shorts", Icons.Outlined.PlayCircle, Icons.Rounded.PlayCircle),
    Library("Library", Icons.Outlined.VideoLibrary, Icons.Rounded.VideoLibrary),
    Downloads("Saved", Icons.Outlined.Download, Icons.Rounded.Download);

    val label: String
        get() = when (this) {
            Home -> I18n.t("tab_home", defaultLabel)
            Music -> I18n.t("tab_music", defaultLabel)
            Shorts -> I18n.t("tab_shorts", defaultLabel)
            Library -> I18n.t("tab_library", defaultLabel)
            Downloads -> I18n.t("tab_downloads", defaultLabel)
        }
}


private val NavHeight = 64.dp
private val NavWidth = 368.dp
private val NavLift = 10.dp
private val MiniWidth = 368.dp
private val MiniGap = 8.dp

@Composable
fun FreeTubeApp() {
    val activity = LocalActivity.current as? ComponentActivity ?: return
    val c = MaterialTheme.colorScheme
    val player = rememberPlayerState()
    val scope = rememberCoroutineScope()
    val search = remember { SearchState(scope) }
    val lib = remember { LibraryData(scope) }
    var signingIn by remember { mutableStateOf(false) }
    var openHistory by rememberSaveable { mutableStateOf(false) }
    var openSettings by remember { mutableStateOf(false) }
    var openPlaylist by remember { mutableStateOf<PlaylistRef?>(null) }
    var openChannel by remember { mutableStateOf<String?>(null) }
    var shortsEntry by remember { mutableStateOf<VideoItem?>(null) }
    // Channel a Short was opened from, so the Shorts player can swipe through that channel's Shorts.
    var shortsEntryChannel by remember { mutableStateOf<ChannelState?>(null) }
    var openAllSubscriptions by remember { mutableStateOf(false) }
    var openSearch by remember { mutableStateOf(false) }
    var tab by rememberSaveable { mutableStateOf(Tab.Home) }
    var isShortsCommentsOpen by remember { mutableStateOf(false) }


    LaunchedEffect(tab) { if (tab == Tab.Shorts && player.isPlaying) player.togglePlay() }
    val tvActivity = activity as MainActivity
    LaunchedEffect(openSearch, tvActivity.voiceQuery) {
        val query = tvActivity.voiceQuery
        if (query != null) {
            if (!openSearch) {
                player.expanded = false
                player.fullscreen = false
                player.portraitFullscreen = false
                signingIn = false
                openSettings = false
                openHistory = false
                openPlaylist = null
                openChannel = null
                shortsEntry = null
                openAllSubscriptions = false
                openSearch = true
            } else {
                search.updateQuery(query)
                search.submit()
                tvActivity.voiceQuery = null
            }
        } else if (!openSearch) search.reset()
    }

    var channelState by remember { mutableStateOf<ChannelState?>(null) }
    val playlistFeed = remember(openPlaylist?.id) { openPlaylist?.let { lib.playlistFeed(it.id) } }
    val updateState = remember { UpdateState(scope) }
    val appFlipRotation = remember { androidx.compose.animation.core.Animatable(0f) }
    val appContext = LocalContext.current

    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(1_400)
        updateState.check()
    }
    LaunchedEffect(updateState.message) {
        updateState.message?.let { message ->
            android.widget.Toast.makeText(appContext, message, android.widget.Toast.LENGTH_SHORT).show()
            updateState.message = null
        }
    }

    val scrollToTop = remember { mutableStateMapOf<Tab, Int>() }
    val reduced = rememberReducedMotion()
    val morph = remember { PlayerMorph(scope) { expanded -> player.expanded = expanded } }
    var miniOffsetX by remember { mutableFloatStateOf(0f) }
    var miniOffsetY by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(player.current?.id) {
        miniOffsetX = 0f
        miniOffsetY = 0f
    }


    val pageBackdrop = rememberLayerBackdrop()
    val playerBackdrop = rememberLayerBackdrop()
    val glassBackdrop = rememberCombinedBackdrop(pageBackdrop, playerBackdrop)



    val rootView = LocalView.current
    DisposableEffect(player.isPlaying) {
        rootView.keepScreenOn = player.isPlaying
        onDispose { rootView.keepScreenOn = false }
    }




    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    LaunchedEffect(player.expanded) {
        if (player.expanded) {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        }
    }


    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle, activity) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            when (event) {
                androidx.lifecycle.Lifecycle.Event.ON_STOP -> player.setBackground(
                    background = true,
                    changingConfigurations = activity.isChangingConfigurations,
                )
                androidx.lifecycle.Lifecycle.Event.ON_START -> player.setBackground(false)
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val stackBottom = navBottom.coerceAtLeast(8.dp) +
        if (WindowInsets.tappableElement.asPaddingValues().calculateBottomPadding() > 0.dp) 10.dp else 0.dp

    val navTop = stackBottom + NavLift + NavHeight
    var optionsFor by remember { mutableStateOf<VideoItem?>(null) }
    var downloadNotice by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(downloadNotice) {
        if (downloadNotice != null) {
            kotlinx.coroutines.delay(4000)
            downloadNotice = null
        }
    }
    val hasMini = player.current != null

    val contentPadding = PaddingValues(
        bottom = navTop + (if (hasMini) MiniHeight + MiniGap else 0.dp) + 16.dp,
    )


    val mainActivity = activity as? MainActivity
    val orientation = rememberOrientationController(activity)
    val playerOpen = player.current != null && player.expanded
    // Restore remote focus to the card that opened the player when it closes.
    LaunchedEffect(player.current == null) {
        if (TvMode.isTv && player.current == null) TvFocusMemory.restoreTick++
    }

    orientation.Bind(playerOpen && !player.audioOnlyActive && !player.isMusicMode)
    val pip = remember(activity) { PipController(activity) }

    SideEffect {
        mainActivity?.playerHolder = player
        mainActivity?.pipController = pip
    }

    // "Play in background" means audio only with no floating window, so PiP stays off for it.
    val isVideoPlaying = player.isPlaying && !player.isMusicMode && !player.audioOnlyActive
    val isShortsPlaying = (tab == Tab.Shorts || shortsEntry != null) && mainActivity?.shortsPlayerHolder?.isPlaying == true

    LaunchedEffect(isVideoPlaying, isShortsPlaying, player.videoAspect) {
        if (isShortsPlaying) {
            pip.updateAutoPip(true, 9f / 16f)
        } else if (isVideoPlaying) {
            pip.updateAutoPip(true, player.videoAspect.takeIf { it > 0 } ?: (16f / 9f))
        } else {
            pip.updateAutoPip(false)
        }
    }

    // A Short handed to the main player as background audio: straight to the home screen,
    // auto-PiP switched off first so no floating window opens.
    fun playShortInBackground(item: VideoItem, positionMs: Long) {
        player.playInBackground(item, positionMs)
        pip.updateAutoPip(false)
        activity.moveTaskToBack(true)
    }

    fun openVideoLink(target: YouTubeLinkTarget) {
        if (target.isShort) {
            shortsEntry = VideoItem(
                id = target.videoId,
                title = "",
                channel = "",
                channelUrl = null,
                thumbnail = "https://i.ytimg.com/vi/${target.videoId}/hqdefault.jpg",
                avatar = null,
                durationSec = 0L,
                views = 0L,
                uploaded = null,
            )
        } else {
            player.open(
                VideoItem(
                    id = target.videoId,
                    title = "",
                    channel = "",
                    channelUrl = null,
                    thumbnail = "https://i.ytimg.com/vi/${target.videoId}/hqdefault.jpg",
                    avatar = null,
                    durationSec = 0L,
                    views = 0L,
                    uploaded = null,
                )
            )
            player.expanded = true
        }
    }

    DisposableEffect(mainActivity) {
        mainActivity?.intentHandler = { parseIncomingIntent(it)?.let(::openVideoLink) }
        parseIncomingIntent(mainActivity?.intent)?.let(::openVideoLink)
        onDispose { mainActivity?.intentHandler = null }
    }

    mainActivity?.clipboardVideo?.let { target ->
        AlertDialog(
            onDismissRequest = { mainActivity.clipboardVideo = null },
            title = { Text(stringResource(R.string.clipboard_video_title)) },
            text = { Text(stringResource(R.string.clipboard_video_message)) },
            confirmButton = {
                TextButton(onClick = {
                    mainActivity.clipboardVideo = null
                    openVideoLink(target)
                }) { Text(stringResource(R.string.clipboard_video_open)) }
            },
            dismissButton = {
                TextButton(onClick = { mainActivity.clipboardVideo = null }) {
                    Text(stringResource(android.R.string.cancel))
                }
            },
        )
    }

    pip.Bind(player, onClosed = { player.controller?.pause() })
    val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
    val isTabletOrTv = TvMode.isTv || LocalConfiguration.current.smallestScreenWidthDp >= 600

    val fullscreenBeforePip = remember { mutableStateOf(false) }
    val showFullscreen = if (pip.active) fullscreenBeforePip.value
        else if (isTabletOrTv) (playerOpen && (player.fullscreen || player.portraitFullscreen) && !player.isMusicMode)
        else (playerOpen && (landscape || player.fullscreen || player.portraitFullscreen) && !player.isMusicMode)
    SideEffect { if (!pip.active) fullscreenBeforePip.value = showFullscreen }
    LaunchedEffect(showFullscreen) { player.fullscreen = showFullscreen }
    SystemBarsHidden(showFullscreen)

    fun exitFullscreen() {
        player.portraitFullscreen = false
        player.fullscreen = false
        player.expanded = true
        orientation.exitFullscreen()
    }

    fun toggleFullscreen() {
        when {
            showFullscreen -> exitFullscreen()
            // A vertical video fills the portrait screen instead of being letterboxed in landscape.
            player.portraitVideo -> player.portraitFullscreen = true
            isTabletOrTv -> player.fullscreen = true
            else -> orientation.enterFullscreen()
        }
    }

    BackHandler(enabled = showFullscreen) { exitFullscreen() }
    // TV: no touch to dismiss the mini player, so Back stops playback instead of minimising.
    BackHandler(enabled = !showFullscreen && player.expanded) { if (TvMode.isTv && !player.isMusicMode) player.close() else player.expanded = false }
    BackHandler(enabled = !player.expanded && openSettings) { openSettings = false }
    BackHandler(enabled = !player.expanded && openAllSubscriptions && openChannel == null) { openAllSubscriptions = false }
    BackHandler(enabled = !player.expanded && tab != Tab.Home && openPlaylist == null && openChannel == null && !openAllSubscriptions) {
        if (tab == Tab.Shorts && isShortsPlaying && pip.supported) {
            val entered = pip.enter(9f / 16f)
            if (!entered) tab = Tab.Home
        } else {
            tab = Tab.Home
        }
    }
    BackHandler(enabled = !player.expanded && openSearch) { openSearch = false }
    BackHandler(enabled = !player.expanded && openPlaylist != null) { openPlaylist = null }
    BackHandler(enabled = !player.expanded && openHistory) { openHistory = false }
    BackHandler(enabled = signingIn) { signingIn = false }
    BackHandler(enabled = !player.expanded && openChannel != null) { openChannel = null }

    BackHandler(enabled = showFullscreen) { exitFullscreen() }
    BackHandler(enabled = shortsEntry != null) {
        mainActivity?.shortsPlayerHolder?.pause()
        shortsEntry = null
    }
    BackHandler(enabled = updateState.visible) { updateState.dismiss() }

    val navFocus = remember { FocusRequester() }
    var navFocused by remember { mutableStateOf(false) }
    val tvBackToNav = TvMode.isTv && !navFocused && !player.expanded && !openHistory &&
        !openSettings && !openAllSubscriptions && openPlaylist == null && openChannel == null &&
        !openSearch && !signingIn && !showFullscreen && shortsEntry == null && !updateState.visible

    val canHandleRootBack = !player.expanded && !openHistory && !openSettings && !openAllSubscriptions &&
        tab == Tab.Home && openPlaylist == null && openChannel == null &&
        !openSearch && !signingIn && !showFullscreen && shortsEntry == null && !updateState.visible
    BackHandler(enabled = canHandleRootBack) {
        if (isVideoPlaying && pip.supported) {
            val entered = pip.enter(player.videoAspect.takeIf { it > 0 } ?: (16f / 9f))
            if (!entered) {
                pip.updateAutoPip(false)
                activity.moveTaskToBack(true)
            }
        } else {
            mainActivity?.shortsPlayerHolder?.pause()
            pip.updateAutoPip(false)
            activity.moveTaskToBack(true)
        }
    }
    // Registered last so it wins over the tab/root handlers above.
    BackHandler(enabled = tvBackToNav) { runCatching { navFocus.requestFocus() } }
    // Keep the nav focus ring on the selected tab when Back switches tabs.
    LaunchedEffect(tab) { if (TvMode.isTv && navFocused) runCatching { navFocus.requestFocus() } }

    val density = LocalDensity.current



    LaunchedEffect(player.expanded, player.current?.id) {
        if (player.current == null) morph.progress.snapTo(0f) else morph.animateTo(player.expanded, reduced)
    }
    val showPlayer by remember {

        derivedStateOf { player.current != null && (player.expanded || morph.dragging || morph.progress.isRunning || morph.progress.value > 0f) }
    }

    BoxWithConstraints(Modifier.fillMaxSize().background(c.surface)) {

        val stageAspect = player.stageAspect
        val stageTopPx = with(density) {
            WindowInsets.statusBars.asPaddingValues().calculateTopPadding().toPx()
        }
        val isLiquidMini = player.isMusicMode || MiniPlayerSettings.useLiquidMiniPlayer
        val geometry = remember(constraints.maxWidth, constraints.maxHeight, stackBottom, density, stageAspect, stageTopPx, miniOffsetX, miniOffsetY, isLiquidMini) {
            with(density) {
                val w = constraints.maxWidth.toFloat()
                val h = constraints.maxHeight.toFloat()
                val miniBottom = h - (navTop + MiniGap).toPx()
                val side = StageSideGap.toPx()
                val stageTop = stageTopPx
                val stage = Rect(side, stageTop, w - side, stageTop + (w - 2 * side) / stageAspect)

                if (isLiquidMini) {
                    val miniW = minOf(w - 32.dp.toPx(), MiniWidth.toPx())
                    val miniLeft = (w - miniW) / 2f
                    val miniCard = Rect(miniLeft, miniBottom - MiniHeight.toPx(), miniLeft + miniW, miniBottom)
                    val thumb = Rect(
                        Offset(miniCard.left + MiniThumbStart.toPx(), miniCard.top + (MiniHeight - MiniThumbHeight).toPx() / 2f),
                        Size(MiniThumbWidth.toPx(), MiniThumbHeight.toPx()),
                    )
                    MorphGeometry(
                        screen = Size(w, h),
                        miniCard = miniCard,
                        miniThumb = thumb,
                        stage = stage,
                        miniRadius = MiniRadius.toPx(),
                        thumbRadius = MiniThumbRadius.toPx(),
                        stageRadius = StageRadius.toPx(),
                    )
                } else {
                    val cardWidth = 200.dp.toPx().coerceAtMost(w - 32.dp.toPx())
                    val cardHeight = cardWidth * 9f / 16f
                    val cardRight = w - 16.dp.toPx()
                    val baseCard = Rect(cardRight - cardWidth, miniBottom - cardHeight, cardRight, miniBottom)
                    val miniCard = baseCard.translate(miniOffsetX, miniOffsetY)
                    MorphGeometry(
                        screen = Size(w, h),
                        miniCard = miniCard,
                        miniThumb = miniCard,
                        stage = stage,
                        miniRadius = 12.dp.toPx(),
                        thumbRadius = 12.dp.toPx(),
                        stageRadius = StageRadius.toPx(),
                    )
                }
            }
        }
        SideEffect { morph.geometry = geometry }



        val sharedSurface = remember(player) {
            androidx.compose.runtime.movableContentOf { m: Modifier -> VideoSurface(player.controller, m) }
        }
        CompositionLocalProvider(
            LocalVideoSurface provides if (pip.active) NoVideoSurface else sharedSurface,
            LocalPictureInPicture provides pip,
            LocalVideoMenu provides { optionsFor = it },
            LocalChannelOpener provides { url ->

                player.expanded = false
                if (channelState?.url != url) channelState = ChannelState(url, scope)
                openChannel = url
            },
        ) {
        Box(
            Modifier
                .fillMaxSize()
                .layerBackdrop(pageBackdrop)
                .background(c.surface)
                .graphicsLayer {
                    rotationY = appFlipRotation.value
                    cameraDistance = 16f
                }
        ) {
        AnimatedContent(
            targetState = tab,
            modifier = Modifier
                .align(Alignment.TopCenter)
                // TV: end pages above the nav bar's bottom edge, else D-pad Up from the nav skips them.
                .padding(bottom = if (TvMode.isTv) 32.dp + (if (hasMini) MiniHeight + MiniGap else 0.dp) else 0.dp)
                .widthIn(max = if (TvMode.isTv) 1280.dp else Dp.Unspecified)
                .fillMaxHeight(),
            transitionSpec = {
                if (reduced) fadeIn(snap()) togetherWith fadeOut(snap())
                else (fadeIn(tween(Motion.PageEnterMs, easing = Motion.Emphasized)) +
                    slideInVertically(tween(Motion.PageRiseMs, easing = Motion.Emphasized)) { (it / 35).coerceIn(8, 24) }) togetherWith
                    fadeOut(tween(Motion.PageExitMs))
            },
            label = "tabs",
        ) { t ->
            when (t) {
                Tab.Home -> HomeScreen(
                    lib, contentPadding, onOpen = player::open, onSearch = { openSearch = true },
                    onSignIn = { signingIn = true }, onAccount = { openSettings = true },
                    scrollToTop = scrollToTop[Tab.Home] ?: 0,
                )
                Tab.Music -> MusicScreen(
                    lib, contentPadding, onOpen = player::openMusic, onSearch = { openSearch = true },
                    onAccount = { openSettings = true },
                    onPlayNext = player::playNextMusic,
                    onOpenQueue = { items, index -> player.openMusicQueue(items, index) },
                    scrollToTop = scrollToTop[Tab.Music] ?: 0,
                )
                Tab.Shorts -> ShortsScreen(
                    onBack = { tab = Tab.Home },
                    onSignIn = { signingIn = true },
                    onSearch = { openSearch = true },
                    bottomInset = navTop + 12.dp,
                    active = openChannel == null && !openSearch && !openSettings,
                    onOpenChannel = { url ->
                        player.expanded = false
                        if (channelState?.url != url) channelState = ChannelState(url, scope)
                        openChannel = url
                    },
                    onCommentsOpenChange = { isShortsCommentsOpen = it },
                    onPlayInBackground = { item, position -> playShortInBackground(item, position) },
                )
                Tab.Library -> LibraryScreen(
                    lib, contentPadding, onOpen = player::open, onOpenPlaylist = { ref -> if (ref.id == "DL") tab = Tab.Downloads else openPlaylist = ref },
                    onOpenChannel = { url ->
                        player.expanded = false
                        if (channelState?.url != url) channelState = ChannelState(url, scope)
                        openChannel = url
                    },
                    onOpenAllSubscriptions = { openAllSubscriptions = true },
                    onOpenHistory = { openHistory = true },
                    onSearch = { openSearch = true },
                    onSignIn = { signingIn = true }, onAccount = { openSettings = true },
                    scrollToTop = scrollToTop[Tab.Library] ?: 0,
                )
                Tab.Downloads -> DownloadsScreen(
                    contentPadding,
                    onOpen = player::open,
                    onOpenMusic = player::openMusic,
                    onBrowse = { tab = Tab.Home },
                    onBrowseMusic = { tab = Tab.Music },
                    onSearch = { openSearch = true },
                    onAccount = { openSettings = true },
                    scrollToTop = scrollToTop[Tab.Downloads] ?: 0,
                )
            }
        }

        AnimatedVisibility(
            visible = openSearch,
            enter = if (reduced) fadeIn(snap()) else slideInHorizontally(tween(340, easing = Motion.Emphasized)) { it } + fadeIn(tween(120)),
            exit = if (reduced) fadeOut(snap()) else slideOutHorizontally(tween(300, easing = Motion.Emphasized)) { it } + fadeOut(tween(220)),
        ) {
            SearchScreen(
                search,
                contentPadding,
                onBack = { openSearch = false },
                onOpen = player::open,
            )
        }


        AnimatedVisibility(
            visible = openPlaylist != null,
            modifier = Modifier.tvFocusOnShow(), // TV: the item that opened this page is gone; focus would be lost
            enter = if (reduced) fadeIn(snap()) else slideInHorizontally(tween(340, easing = Motion.Emphasized)) { it } + fadeIn(tween(120)),
            exit = if (reduced) fadeOut(snap()) else slideOutHorizontally(tween(300, easing = Motion.Emphasized)) { it } + fadeOut(tween(220)),
        ) {
            val pl = openPlaylist
            val feed = playlistFeed
            if (pl != null && feed != null) {
                PlaylistScreen(
                    pl, feed, contentPadding,
                    onBack = { openPlaylist = null },
                    onOpen = { video ->
                        if (pl.id == "MDL") player.openMusic(video)
                        else player.open(video)
                    },
                    channelAvatarSeed = lib.channels.associate { it.id to it.avatar },
                )
            }
        }


        AnimatedVisibility(
            visible = openAllSubscriptions,
            modifier = Modifier.tvFocusOnShow(), // TV: the item that opened this page is gone; focus would be lost
            enter = if (reduced) fadeIn(snap()) else slideInHorizontally(tween(340, easing = Motion.Emphasized)) { it } + fadeIn(tween(120)),
            exit = if (reduced) fadeOut(snap()) else slideOutHorizontally(tween(300, easing = Motion.Emphasized)) { it } + fadeOut(tween(220)),
        ) {
            AllSubscriptionsScreen(
                channels = lib.channels,
                contentPadding = contentPadding,
                onBack = { openAllSubscriptions = false },
            )
        }


        AnimatedVisibility(
            visible = openChannel != null,
            modifier = Modifier.tvFocusOnShow(), // TV: the item that opened this page is gone; focus would be lost
            enter = if (reduced) fadeIn(snap()) else slideInHorizontally(tween(340, easing = Motion.Emphasized)) { it } + fadeIn(tween(120)),
            exit = if (reduced) fadeOut(snap()) else slideOutHorizontally(tween(300, easing = Motion.Emphasized)) { it } + fadeOut(tween(220)),
        ) {
            channelState?.let { ch ->
                ChannelScreen(
                    ch,
                    contentPadding,
                    onBack = { openChannel = null },
                    onOpen = player::open,
                    onOpenShort = { video ->
                        player.expanded = false
                        shortsEntryChannel = ch
                        shortsEntry = video
                    },
                    onMessage = { player.actionMessage = it },
                )
            }
        }


        AnimatedVisibility(
            visible = openSettings,
            modifier = Modifier.tvFocusOnShow(), // TV: the item that opened this page is gone; focus would be lost
            enter = if (reduced) fadeIn(snap()) else slideInHorizontally(tween(340, easing = Motion.Emphasized)) { it } + fadeIn(tween(120)),
            exit = if (reduced) fadeOut(snap()) else slideOutHorizontally(tween(300, easing = Motion.Emphasized)) { it } + fadeOut(tween(220)),
        ) {
            SettingsScreen(
                onBack = { openSettings = false },
                onSignIn = { signingIn = true },
                onSignedOut = { lib.reset(); lib.home.refresh(); player.refreshAccountState() },
                onAccountSwitched = {
                    scope.launch {
                        appFlipRotation.animateTo(90f, tween(240, easing = androidx.compose.animation.core.FastOutLinearInEasing))
                        lib.reset()
                        lib.home.refresh()
                        player.refreshAccountState()
                        appFlipRotation.snapTo(-90f)
                        appFlipRotation.animateTo(0f, tween(300, easing = androidx.compose.animation.core.LinearOutSlowInEasing))
                    }
                },
                contentPadding = PaddingValues(bottom = navBottom),
                onCheckUpdate = { updateState.check(manual = true) },
            )
        }


        if (openHistory) {
            WatchHistoryScreen(
                onBack = { openHistory = false },
                onOpen = player::openFromHistory,
            )
        }

        BottomGestureGuard(Modifier.align(Alignment.BottomCenter))

        }

        if (hasMini && !openHistory && !openSettings && tab != Tab.Shorts && shortsEntry == null) {
            val dismiss = remember { androidx.compose.animation.core.Animatable(0f) }
            LaunchedEffect(player.current?.id) { dismiss.snapTo(0f) }
            val dismissDistance = with(density) { 56.dp.toPx() }

            if (player.isMusicMode || MiniPlayerSettings.useLiquidMiniPlayer) {
                LiquidMiniPlayer(
                    player,
                    onExpand = { player.expanded = true },
                    showVideo = !showPlayer && !showFullscreen,
                    backdrop = pageBackdrop,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 16.dp, end = 16.dp, bottom = navTop + MiniGap)
                        .widthIn(max = MiniWidth)
                        .graphicsLayer {
                            translationY = dismiss.value
                            alpha = (if (showPlayer) 0f else 1f) * (1f - (dismiss.value / (dismissDistance * 1.6f)).coerceIn(0f, 1f))
                        }
                        .draggable(
                            state = rememberDraggableState { delta ->
                                if (morph.progress.value <= 0f && (delta > 0f || dismiss.value > 0f)) {
                                    scope.launch { dismiss.snapTo((dismiss.value + delta).coerceAtLeast(0f)) }
                                } else {
                                    morph.dragBy(delta)
                                }
                            },
                            orientation = Orientation.Vertical,
                            onDragStopped = { velocity ->
                                if (dismiss.value > 0f) {
                                    if (dismiss.value > dismissDistance || velocity > 800f) {
                                        scope.launch {
                                            if (!reduced) dismiss.animateTo(dismissDistance * 2.2f, tween(200, easing = Motion.Emphasized))
                                            player.close()
                                        }
                                    } else {
                                        scope.launch { dismiss.snapTo(0f) }
                                    }
                                } else {
                                    morph.settle(velocity, reduced)
                                }
                            },
                        ),
                )
            } else {
                val cardWidthPx = with(density) { 200.dp.toPx() }
                val screenW = constraints.maxWidth.toFloat()
                val screenH = constraints.maxHeight.toFloat()
                MiniPlayer(
                    state = player,
                    onExpand = { player.expanded = true },
                    showVideo = !showPlayer && !showFullscreen,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .offset { IntOffset(miniOffsetX.roundToInt(), miniOffsetY.roundToInt()) }
                        .padding(start = 16.dp, end = 16.dp, bottom = navTop + MiniGap)
                        .widthIn(max = 200.dp)
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                val minX = -(screenW - cardWidthPx - 32.dp.toPx())
                                val maxX = 0f
                                miniOffsetX = (miniOffsetX + dragAmount.x).coerceIn(minX, maxX)
                                val minY = -(screenH - 240.dp.toPx())
                                val maxY = 80.dp.toPx()
                                miniOffsetY = (miniOffsetY + dragAmount.y).coerceIn(minY, maxY)
                            }
                        }
                        .graphicsLayer {
                            translationY = dismiss.value
                            alpha = (if (showPlayer) 0f else 1f) * (1f - (dismiss.value / (dismissDistance * 1.6f)).coerceIn(0f, 1f))
                        },
                )
            }
        }

        val selectTab: (Tab) -> Unit = { selected ->
            when {

                selected == tab && openSearch -> openSearch = false
                selected == tab && openChannel != null -> openChannel = null
                selected == tab && openPlaylist != null -> openPlaylist = null
                selected == tab && openAllSubscriptions -> openAllSubscriptions = false
                selected == tab -> scrollToTop[selected] = (scrollToTop[selected] ?: 0) + 1
                else -> {
                    openPlaylist = null
                    openChannel = null
                    openAllSubscriptions = false
                    openSearch = false
                    tab = selected
                }
            }
        }


        val showBottomBar = !openHistory && !openSettings && shortsEntry == null && !pip.active && (tab != Tab.Shorts || !isShortsCommentsOpen)
        AnimatedVisibility(
            visible = showBottomBar,
            enter = slideInVertically(tween(260, easing = Motion.Emphasized)) { it } + fadeIn(tween(160)),
            exit = slideOutVertically(tween(200, easing = Motion.Emphasized)) { it } + fadeOut(tween(140)),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(start = 16.dp, end = 16.dp, bottom = stackBottom + NavLift)
                .widthIn(max = NavWidth)
                .fillMaxWidth(),
        ) {
            LiquidBottomBar(
                selectedTabIndex = { Tab.entries.indexOf(tab) },
                onTabSelected = { index -> Tab.entries.getOrNull(index)?.let(selectTab) },
                backdrop = pageBackdrop,
                isDarkSurface = tab == Tab.Shorts,
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { navFocused = it.hasFocus },
            ) {
                Tab.entries.forEach { t ->
                    LiquidNavTab(
                        t, t == tab, isDarkSurface = tab == Tab.Shorts,
                        modifier = if (t == tab) Modifier.focusRequester(navFocus) else Modifier,
                    ) { selectTab(t) }
                }
            }
        }



        shortsEntry?.let { entry ->
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                ShortsScreen(
                    onBack = { shortsEntry = null },
                    onSignIn = { signingIn = true },
                    onSearch = { openSearch = true },
                    bottomInset = 12.dp,
                    startItem = entry,
                    channel = shortsEntryChannel?.takeIf { ch -> ch.shorts.any { it.id == entry.id } },
                    active = openChannel == null && !openSearch,
                    onPlayInBackground = { item, position -> playShortInBackground(item, position) },
                    onOpenChannel = { url ->
                        shortsEntry = null
                        player.expanded = false
                        if (channelState?.url != url) channelState = ChannelState(url, scope)
                        openChannel = url
                    },
                )
            }
        }

        if (showFullscreen) {
            Box(Modifier.fillMaxSize().layerBackdrop(playerBackdrop)) {
                FullscreenPlayer(player, onExit = { exitFullscreen() })
            }
        } else if (showPlayer) {
            Box(Modifier.fillMaxSize().layerBackdrop(playerBackdrop)) {
                PlayerScreen(
                    player, morph,
                    onOpen = player::open,
                    onCollapse = { player.expanded = false },
                    onFullscreen = { toggleFullscreen() },
                    onSignIn = { signingIn = true },
                )
            }
        }

        // Keep website fallback above both watch-page and fullscreen/TV scenes.
        // PlayerScreen is not composed while FullscreenPlayer is visible.
        if (player.webPlayerEnabled) {
            player.current?.let { webItem ->
                YouTubeWebPlayerDialog(
                    videoId = webItem.id,
                    startPositionMs = player.positionMs,
                    onBackground = { player.hideWebPlayerForBackground() },
                    onClose = { player.switchWebPlayer(false) },
                )
            }
        }

        if (signingIn) {
            SignInScreen(
                onDone = {
                    signingIn = false
                    lib.reset()
                    lib.home.refresh()
                    lib.loadChannels()
                    player.refreshAccountState()
                },
                onCancel = { signingIn = false },
            )
        }

        when (player.sheet) {
            PlayerSheet.Quality -> QualitySheet(player, onDismiss = { player.sheet = null })
            PlayerSheet.Subtitles -> SubtitlesSheet(player, onDismiss = { player.sheet = null })
            PlayerSheet.Translate -> SubtitlesSheet(player, onDismiss = { player.sheet = null }, translateOnly = true)
            PlayerSheet.Settings -> Unit
            PlayerSheet.Comments -> Unit
            PlayerSheet.Queue -> QueueSheet(player, onDismiss = { player.sheet = null })
            PlayerSheet.Speed -> Unit
            PlayerSheet.Audio -> Unit
            null -> Unit
        }

        AnimatedVisibility(
            visible = player.sheet == PlayerSheet.Settings,
            enter = fadeIn(tween(180, easing = Motion.Emphasized)),
            exit = fadeOut(tween(150)),
        ) {
            PlayerSettingsSheet(player, glassBackdrop, onDismiss = { player.sheet = null })
        }

        AnimatedVisibility(
            visible = player.sheet == PlayerSheet.Speed,
            enter = fadeIn(tween(180, easing = Motion.Emphasized)),
            exit = fadeOut(tween(150)),
        ) {
            SpeedSheet(player, glassBackdrop, onDismiss = { player.sheet = null })
        }

        AnimatedVisibility(
            visible = player.sheet == PlayerSheet.Audio,
            enter = fadeIn(tween(180, easing = Motion.Emphasized)),
            exit = fadeOut(tween(150)),
        ) {
            AudioTrackSheet(player, glassBackdrop, onDismiss = { player.sheet = null })
        }



        player.downloadFor?.let { video ->
            DownloadQualitySheet(
                video = video,
                onDownloadStarted = { msg -> downloadNotice = msg },
                onDismiss = { player.downloadFor = null },
            )
        }

        AnimatedVisibility(
            visible = downloadNotice != null,
            enter = slideInVertically(tween(280, easing = Motion.Emphasized)) { it } + fadeIn(),
            exit = slideOutVertically(tween(200, easing = Motion.Emphasized)) { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = navTop + (if (hasMini) MiniHeight + MiniGap else 0.dp) + 12.dp)
                .padding(horizontal = 20.dp),
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = c.surfaceContainerHighest,
                tonalElevation = 6.dp,
                shadowElevation = 8.dp,
                modifier = Modifier.widthIn(max = 420.dp),
            ) {
                Row(
                    modifier = Modifier.padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(
                        Icons.Rounded.Download,
                        contentDescription = null,
                        tint = c.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        downloadNotice.orEmpty(),
                        color = c.onSurface,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(8.dp))
                    TextButton(
                        onClick = {
                            tab = Tab.Downloads
                            downloadNotice = null
                            if (showPlayer) player.expanded = false
                        },
                    ) {
                        Text("VIEW", fontWeight = FontWeight.Bold, color = c.primary, fontSize = 13.sp)
                    }
                }
            }
        }
        optionsFor?.let { video -> VideoOptionsSheet(video, player, onDismiss = { optionsFor = null }) }

        if (!showPlayer) {
            QueueMessage(player, Modifier.align(Alignment.BottomCenter).padding(bottom = navTop + (if (hasMini) MiniHeight + MiniGap else 0.dp) + 12.dp))
        }


        if (pip.active) {
            Box(Modifier.fillMaxSize().background(Color.Black)) {
                sharedSurface(Modifier.fillMaxSize().aspectFit(player.videoAspect))
            }
        }

        UpdateOverlay(updateState, pageBackdrop)
        }
    }
}

@Composable
private fun QueueMessage(player: PlayerState, modifier: Modifier) {
    val message = player.actionMessage ?: return
    LaunchedEffect(message) {
        kotlinx.coroutines.delay(2_000)
        player.actionMessage = null
    }
    val c = MaterialTheme.colorScheme
    Box(modifier.clip(RoundedCornerShape(50)).background(c.inverseSurface).padding(horizontal = 18.dp, vertical = 11.dp)) {
        Text(message, color = c.inverseOnSurface, fontWeight = FontWeight.Bold, fontSize = 13.sp)
    }
}






@Composable
private fun NavPill(selected: Tab, onSelect: (Tab) -> Unit, modifier: Modifier = Modifier) {
    val c = MaterialTheme.colorScheme
    val view = LocalView.current
    val reduced = rememberReducedMotion()
    val shape = RoundedCornerShape(32.dp)

    Surface(
        modifier = modifier
            .widthIn(max = NavWidth)
            .height(NavHeight)
            .fillMaxWidth()
            .shadow(
                elevation = 16.dp,
                shape = shape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.20f),
                spotColor = Color.Black.copy(alpha = 0.30f),
            ),
        shape = shape,
        color = c.surfaceContainerHigh,
        tonalElevation = 6.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Tab.entries.forEach { t ->
                val active = t == selected
                val contentColor by animateColorAsState(
                    if (active) c.onSurface else c.onSurfaceVariant,
                    animationSpec = tween(180),
                    label = "tabContentColor",
                )
                val pillColor by animateColorAsState(
                    if (active) c.onSurface.copy(alpha = 0.12f) else Color.Transparent,
                    animationSpec = tween(180),
                    label = "tabPillColor",
                )
                val iconScale by animateFloatAsState(
                    if (active) 1.08f else 1.0f,
                    animationSpec = if (reduced) snap() else spring(dampingRatio = 0.65f, stiffness = 450f),
                    label = "iconScale",
                )
                val interaction = remember(t) { MutableInteractionSource() }

                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable(interactionSource = interaction, indication = null) {
                            view.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
                            onSelect(t)
                        },
                    shape = RoundedCornerShape(24.dp),
                    color = pillColor,
                    contentColor = contentColor,
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            modifier = Modifier.padding(top = 2.5.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            Icon(
                                if (active) t.selectedIcon else t.icon,
                                contentDescription = t.label,
                                tint = contentColor,
                                modifier = Modifier
                                    .size(22.dp)
                                    .graphicsLayer {
                                        scaleX = iconScale
                                        scaleY = iconScale
                                    },
                            )
                            Text(
                                t.label,
                                color = contentColor,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 10.sp,
                                maxLines = 1,
                                softWrap = false,
                            )
                        }
                    }
                }
            }
        }
    }
}

internal data class YouTubeLinkTarget(val videoId: String, val isShort: Boolean)

internal fun parseClipboardVideo(text: String): YouTubeLinkTarget? {
    val url = text.trim().toHttpUrlOrNull() ?: return null
    val parts = url.pathSegments
    val route = parts.firstOrNull()
    val id = when (url.host) {
        "youtu.be" -> parts.singleOrNull()
        "youtube.com", "www.youtube.com", "m.youtube.com", "music.youtube.com" -> when (route) {
            "watch" -> if (parts.size == 1) url.queryParameter("v") else null
            "shorts", "live", "embed", "v" -> if (parts.size == 2) parts[1] else null
            else -> null
        }
        else -> null
    } ?: return null
    if (!id.matches(Regex("[A-Za-z0-9_-]{11}"))) return null
    return YouTubeLinkTarget(id, url.host != "youtu.be" && route == "shorts")
}

internal fun parseIncomingIntent(intent: Intent?): YouTubeLinkTarget? {
    if (intent == null) return null
    val raw = when (intent.action) {
        Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
        Intent.ACTION_VIEW -> intent.dataString
        else -> intent.dataString ?: intent.getStringExtra(Intent.EXTRA_TEXT)
    } ?: return null
    return parseYouTubeLink(raw)
}

internal fun parseYouTubeLink(text: String): YouTubeLinkTarget? {
    if (text.isBlank()) return null
    val urlRegex = Regex("""(?i)\b(?:https?://|vnd\.youtube:)?(?:(?:www\.|m\.)?youtube\.com/(?:watch\?(?:.*&)?v=|shorts/|live/|embed/|v/)|youtu\.be/)([\w-]{11})""")
    val match = urlRegex.find(text)
    if (match != null) {
        val videoId = match.groupValues[1]
        val isShort = text.contains("/shorts/", ignoreCase = true)
        return YouTubeLinkTarget(videoId, isShort)
    }
    if (text.matches(Regex("""^[\w-]{11}$"""))) {
        return YouTubeLinkTarget(text, false)
    }
    return null
}
