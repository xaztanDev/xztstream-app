package com.example.ui.screens

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.WindowManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackGroup
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.BuildConfig
import com.example.data.preferences.AppLanguage
import com.example.domain.model.NetworkStatus
import com.example.provider.normalizedLanguage
import com.example.ui.components.ErrorRecoveryScreen
import com.example.ui.components.formatDurationMs
import com.example.ui.theme.MonoTimecodeStyle
import com.example.ui.theme.TextMuted
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import com.example.ui.theme.XztMotion
import com.example.ui.viewmodel.PlayerViewModel
import com.example.ui.viewmodel.PlayerEngineMode
import kotlinx.coroutines.delay

private data class SelectableTrackOption(
    val id: String,
    val label: String,
    val subLabel: String,
    val trackGroup: TrackGroup?,
    val trackIndex: Int,
    val isSelected: Boolean
)

@kotlin.OptIn(ExperimentalMaterial3Api::class)
@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    viewModel: PlayerViewModel,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val initialState by viewModel.state.collectAsStateWithLifecycle()
    val networkStatus by viewModel.networkStatus.collectAsStateWithLifecycle()
    val userSettings by viewModel.settings.collectAsStateWithLifecycle()
    val colorScheme = MaterialTheme.colorScheme
    val context = LocalContext.current
    val view = LocalView.current
    val activity = remember(context) { context.findActivity() }

    if (initialState.isLoading && initialState.activeStreamUrl.isBlank()) {
        Box(
            modifier = modifier
                .fillMaxSize()
                .background(colorScheme.background),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                CircularProgressIndicator(color = colorScheme.primary)
                Text(
                    text = "Menghubungkan ke server stream\n(Mencari provider terbaik...)",
                    color = TextPrimary,
                    style = MaterialTheme.typography.bodyLarge
                )
                initialState.activeProviderName?.let { providerName ->
                    Text(
                        text = "Mencoba: $providerName",
                        color = TextSecondary,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        }
        return
    }

    val media = initialState.media
    if (media == null || initialState.activeStreamUrl.isBlank()) {
        ErrorRecoveryScreen(
            title = "Stream Unavailable",
            message = initialState.errorMessage ?: "Stream tidak tersedia untuk provider ini.",
            primaryActionLabel = "Coba Lagi",
            onPrimaryAction = { viewModel.loadStreamTarget() },
            secondaryActionLabel = "Kembali",
            onSecondaryAction = onBack,
            modifier = modifier
        )
        return
    }

    var allowMeteredBypass by remember { mutableStateOf(false) }
    val requiresWifiWarning = userSettings.wifiOnlyStreaming &&
        viewModel.isMeteredConnection() &&
        !allowMeteredBypass

    if (requiresWifiWarning) {
        val isId = userSettings.language == AppLanguage.INDONESIAN
        ErrorRecoveryScreen(
            title = if (isId) "Mode Khusus Wi-Fi Aktif" else "Wi-Fi Only Mode Active",
            message = if (isId) {
                "Koneksi saat ini terdeteksi sebagai data seluler/terbatas. Putar tetap atau kembali."
            } else {
                "Your connection is metered. Play anyway or go back."
            },
            primaryActionLabel = if (isId) "Putar Sekarang" else "Play Anyway",
            onPrimaryAction = { allowMeteredBypass = true },
            secondaryActionLabel = if (isId) "Kembali" else "Go Back",
            onSecondaryAction = onBack,
            modifier = modifier
        )
        return
    }

    val trackSelector = remember { DefaultTrackSelector(context) }
    val exoPlayer = remember(context) {
        val httpDataSourceFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("XZTstream/Android")
        val dataSourceFactory = DefaultDataSource.Factory(context, httpDataSourceFactory)
        ExoPlayer.Builder(context)
            .setTrackSelector(trackSelector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dataSourceFactory))
            .build()
    }

    var isPlaying by remember { mutableStateOf(true) }
    var isBuffering by remember { mutableStateOf(true) }
    var currentPositionMs by remember { mutableLongStateOf(initialState.resumePositionMs) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var bufferedPositionMs by remember { mutableLongStateOf(0L) }
    var isSeeking by remember { mutableStateOf(false) }
    var sliderPreviewMs by remember { mutableLongStateOf(0L) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isLandscape by remember { mutableStateOf(false) }
    var playerError by remember { mutableStateOf<String?>(null) }
    var showTracksSheet by remember { mutableStateOf(false) }
    var serverMenuExpanded by remember { mutableStateOf(false) }
    var currentTracks by remember { mutableStateOf(Tracks.EMPTY) }
    var subtitleEnabled by remember(userSettings.subtitlesDefaultOn) {
        mutableStateOf(userSettings.subtitlesDefaultOn)
    }

    LaunchedEffect(exoPlayer, userSettings.defaultQuality, userSettings.subtitlesDefaultOn) {
        val maxH = userSettings.defaultQuality.maxHeight
        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setMaxVideoSize(Int.MAX_VALUE, maxH)
            .setPreferredTextLanguages("id", "ind")
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !userSettings.subtitlesDefaultOn)
            .build()
    }

    // Configure immersive fullscreen bars & orientation restore on exit
    DisposableEffect(activity, view) {
        val window = activity?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            if (window != null) {
                val controller = WindowCompat.getInsetsController(window, view)
                controller.show(WindowInsetsCompat.Type.systemBars())
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Keep screen awake while playing
    val shouldKeepScreenOn = isPlaying ||
        initialState.playerEngineMode == PlayerEngineMode.WEBVIEW_EMBED
    DisposableEffect(shouldKeepScreenOn, activity) {
        val window = activity?.window
        if (shouldKeepScreenOn) {
            window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        onDispose {
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Attach listener and prepare MediaItem whenever stream URL changes
    DisposableEffect(
        exoPlayer,
        initialState.activeStreamUrl,
        initialState.playerEngineMode,
        initialState.resumePositionMs
    ) {
        playerError = null
        if (initialState.playerEngineMode == PlayerEngineMode.WEBVIEW_EMBED) {
            exoPlayer.pause()
            isPlaying = false
            isBuffering = false
            onDispose { }
        } else {
            isBuffering = true
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                    if (!playing && exoPlayer.duration > 0L) {
                        viewModel.persistProgress(exoPlayer.currentPosition, exoPlayer.duration)
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    isBuffering = playbackState == Player.STATE_BUFFERING
                    if (playbackState == Player.STATE_READY) {
                        durationMs = exoPlayer.duration.coerceAtLeast(0L)
                        playerError = null
                    }
                    if (playbackState == Player.STATE_ENDED && exoPlayer.duration > 0L) {
                        viewModel.persistProgress(exoPlayer.duration, exoPlayer.duration)
                    }
                }

                override fun onTracksChanged(tracks: Tracks) {
                    currentTracks = tracks
                }

                override fun onPlayerError(error: PlaybackException) {
                    if (viewModel.handleExoPlayerError(exoPlayer.currentPosition)) {
                        isBuffering = true
                        isPlaying = true
                        playerError = null
                        return
                    }
                    isBuffering = false
                    isPlaying = false
                    playerError = if (networkStatus == NetworkStatus.OFFLINE) {
                        "You are offline. Reconnect to stream \"${media.title}\" or retry once signal returns."
                    } else {
                        "Stream gagal dimuat (${error.errorCodeName}). Semua provider dan stream yang tersedia sudah dicoba."
                    }
                }
            }

            exoPlayer.addListener(listener)
            val subtitleConfigurations = initialState.streamSubtitles
                .filter { subtitle ->
                    subtitle.uri.startsWith("https://", ignoreCase = true) ||
                        subtitle.uri.startsWith("http://", ignoreCase = true)
                }
                .map { subtitle ->
                    val mimeType = when (subtitle.type?.lowercase()) {
                        "vtt", "text/vtt" -> MimeTypes.TEXT_VTT
                        "srt", "text/srt", "application/x-subrip" -> MimeTypes.APPLICATION_SUBRIP
                        else -> MimeTypes.TEXT_VTT
                    }
                    val language = subtitle.normalizedLanguage()
                    MediaItem.SubtitleConfiguration.Builder(Uri.parse(subtitle.uri))
                        .setMimeType(mimeType)
                        .setLanguage(language)
                        .setLabel(subtitle.title ?: subtitle.language ?: "Subtitle")
                        .setSelectionFlags(
                            if (language == "id") C.SELECTION_FLAG_DEFAULT else 0
                        )
                        .build()
                }
            val mediaItem = MediaItem.Builder()
                .setUri(initialState.activeStreamUrl)
                .setSubtitleConfigurations(subtitleConfigurations)
                .build()
            exoPlayer.setMediaItem(mediaItem)
            if (initialState.resumePositionMs > 0L) {
                exoPlayer.seekTo(initialState.resumePositionMs)
            }
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true

            onDispose {
                val pos = exoPlayer.currentPosition
                val dur = exoPlayer.duration
                if (dur > 0L) {
                    viewModel.persistProgress(pos, dur)
                }
                exoPlayer.removeListener(listener)
            }
        }
    }

    // Release player once PlayerScreen leaves composition
    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer.release()
        }
    }

    // Poll playback position & persist every 2.5s while playing
    LaunchedEffect(exoPlayer, isPlaying) {
        var tick = 0
        while (true) {
            if (!isSeeking) {
                currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
                bufferedPositionMs = exoPlayer.bufferedPosition.coerceAtLeast(0L)
                if (exoPlayer.duration > 0L) {
                    durationMs = exoPlayer.duration
                }
            }
            if (isPlaying && tick % 5 == 0 && exoPlayer.duration > 0L) {
                viewModel.persistProgress(exoPlayer.currentPosition, exoPlayer.duration)
            }
            tick++
            delay(500L)
        }
    }

    // Auto-hide HUD after 3.5 seconds while playing
    LaunchedEffect(controlsVisible, isPlaying, showTracksSheet) {
        if (controlsVisible && isPlaying && !showTracksSheet && playerError == null) {
            delay(3_500L)
            controlsVisible = false
        }
    }

    BackHandler {
        if (isLandscape) {
            isLandscape = false
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        } else {
            if (exoPlayer.duration > 0L) {
                viewModel.persistProgress(exoPlayer.currentPosition, exoPlayer.duration)
            }
            onBack()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                controlsVisible = !controlsVisible
            }
            .testTag("player_root")
    ) {
        if (initialState.playerEngineMode == PlayerEngineMode.NATIVE_EXOPLAYER) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        keepScreenOn = true
                        player = exoPlayer
                    }
                },
                update = { playerView ->
                    playerView.player = exoPlayer
                    playerView.keepScreenOn = isPlaying
                },
                modifier = Modifier.fillMaxSize()
            )
        } else {
            EmbeddedVideoPlayer(
                mediaUrl = initialState.activeStreamUrl,
                onLoadingChanged = { isBuffering = it },
                onPlaybackError = { message ->
                    playerError = message
                    isBuffering = false
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        if (isBuffering && playerError == null) {
            CircularProgressIndicator(
                color = colorScheme.primary,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(44.dp)
            )
        }

        // Custom Obsidian HUD Overlay
        AnimatedVisibility(
            visible = controlsVisible && playerError == null,
            enter = fadeIn(tween(XztMotion.FastMs)),
            exit = fadeOut(tween(XztMotion.FastMs))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colorStops = arrayOf(
                                0.0f to colorScheme.background.copy(alpha = 0.85f),
                                0.35f to colorScheme.background.copy(alpha = 0.25f),
                                0.65f to colorScheme.background.copy(alpha = 0.25f),
                                1.0f to colorScheme.background.copy(alpha = 0.9f)
                            )
                        )
                    )
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        IconButton(
                            onClick = {
                                if (exoPlayer.duration > 0L) {
                                    viewModel.persistProgress(exoPlayer.currentPosition, exoPlayer.duration)
                                }
                                onBack()
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("player_back_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Exit player",
                                tint = TextPrimary
                            )
                        }
                        Column {
                            Text(
                                text = media.title,
                                style = MaterialTheme.typography.titleMedium,
                                color = TextPrimary,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = media.streamSource.qualityLabel,
                                style = MaterialTheme.typography.labelSmall,
                                color = TextSecondary
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        IconButton(
                            onClick = {
                                subtitleEnabled = !subtitleEnabled
                                exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                                    .buildUpon()
                                    .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !subtitleEnabled)
                                    .build()
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("player_subtitle_quick_toggle")
                        ) {
                            Icon(
                                imageVector = Icons.Default.ClosedCaption,
                                contentDescription = if (subtitleEnabled) "Disable subtitles" else "Enable subtitles",
                                tint = if (subtitleEnabled) colorScheme.primary else TextSecondary
                            )
                        }
                        IconButton(
                            onClick = { showTracksSheet = true },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("player_tracks_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Tune,
                                contentDescription = "Quality, audio, and subtitle tracks",
                                tint = TextPrimary
                            )
                        }
                        IconButton(
                            onClick = {
                                val next = !isLandscape
                                isLandscape = next
                                activity?.requestedOrientation = if (next) {
                                    ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                                } else {
                                    ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                                }
                            },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("player_orientation_button")
                        ) {
                            Icon(
                                imageVector = if (isLandscape) Icons.Default.FullscreenExit else Icons.Default.Fullscreen,
                                contentDescription = if (isLandscape) "Exit landscape" else "Rotate to landscape",
                                tint = TextPrimary
                            )
                        }
                    }
                }

                if (initialState.playerEngineMode == PlayerEngineMode.NATIVE_EXOPLAYER) {
                    // Center Transport Controls
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(28.dp)
                    ) {
                        IconButton(
                            onClick = {
                                val target = (exoPlayer.currentPosition - 10_000L).coerceAtLeast(0L)
                                exoPlayer.seekTo(target)
                                currentPositionMs = target
                            },
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(colorScheme.background.copy(alpha = 0.6f))
                                .border(1.dp, colorScheme.outline, CircleShape)
                                .testTag("player_rewind_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Replay10,
                                contentDescription = "Rewind 10 seconds",
                                tint = TextPrimary,
                                modifier = Modifier.size(28.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                if (exoPlayer.isPlaying) {
                                    exoPlayer.pause()
                                } else {
                                    if (exoPlayer.playbackState == Player.STATE_ENDED) {
                                        exoPlayer.seekTo(0L)
                                    }
                                    exoPlayer.play()
                                }
                            },
                            modifier = Modifier
                                .size(68.dp)
                                .clip(CircleShape)
                                .background(colorScheme.primary)
                                .testTag("player_play_pause_button")
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = TextPrimary,
                                modifier = Modifier.size(36.dp)
                            )
                        }

                        IconButton(
                            onClick = {
                                val maxDur = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
                                val target = (exoPlayer.currentPosition + 10_000L).coerceAtMost(maxDur)
                                exoPlayer.seekTo(target)
                                currentPositionMs = target
                            },
                            modifier = Modifier
                                .size(52.dp)
                                .clip(CircleShape)
                                .background(colorScheme.background.copy(alpha = 0.6f))
                                .border(1.dp, colorScheme.outline, CircleShape)
                                .testTag("player_forward_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Forward10,
                                contentDescription = "Forward 10 seconds",
                                tint = TextPrimary,
                                modifier = Modifier.size(28.dp)
                            )
                        }
                    }
                }

                // Bottom Timeline Scrubber & Timecodes
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { serverMenuExpanded = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("player_server_selector")
                        ) {
                            val modeLabel = if (
                                initialState.playerEngineMode == PlayerEngineMode.NATIVE_EXOPLAYER
                            ) {
                                "Native ExoPlayer"
                            } else {
                                "WebView (direct stream)"
                            }
                            Text(
                                text = "Pilih Server / Engine · $modeLabel",
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        DropdownMenu(
                            expanded = serverMenuExpanded,
                            onDismissRequest = { serverMenuExpanded = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Engine: Native ExoPlayer") },
                                onClick = {
                                    serverMenuExpanded = false
                                    playerError = null
                                    viewModel.selectPlayerEngine(
                                        PlayerEngineMode.NATIVE_EXOPLAYER,
                                        exoPlayer.currentPosition
                                    )
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Engine: WebView (direct stream)") },
                                onClick = {
                                    serverMenuExpanded = false
                                    playerError = null
                                    viewModel.selectPlayerEngine(
                                        PlayerEngineMode.WEBVIEW_EMBED,
                                        exoPlayer.currentPosition
                                    )
                                }
                            )
                            initialState.availableStreams.forEachIndexed { index, candidate ->
                                val serverLabel = candidate.stream.server
                                    .ifBlank { candidate.stream.quality }
                                    .ifBlank { "Stream ${index + 1}" }
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            "Server ${index + 1}: ${candidate.providerName} · $serverLabel",
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    onClick = {
                                        serverMenuExpanded = false
                                        playerError = null
                                        isBuffering = true
                                        viewModel.selectStream(index, exoPlayer.currentPosition)
                                    }
                                )
                            }
                        }
                    }

                    if (initialState.playerEngineMode == PlayerEngineMode.NATIVE_EXOPLAYER) {
                        val effectiveDuration = durationMs.coerceAtLeast(1L)
                        val displayPosition = if (isSeeking) sliderPreviewMs else currentPositionMs
                        val remaining = (durationMs - displayPosition).coerceAtLeast(0L)

                        Slider(
                            value = displayPosition.toFloat().coerceIn(0f, effectiveDuration.toFloat()),
                            onValueChange = { value ->
                                isSeeking = true
                                sliderPreviewMs = value.toLong()
                            },
                            onValueChangeFinished = {
                                exoPlayer.seekTo(sliderPreviewMs)
                                currentPositionMs = sliderPreviewMs
                                isSeeking = false
                                if (durationMs > 0L) {
                                    viewModel.persistProgress(sliderPreviewMs, durationMs)
                                }
                            },
                            valueRange = 0f..effectiveDuration.toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = colorScheme.primary,
                                activeTrackColor = colorScheme.primary,
                                inactiveTrackColor = colorScheme.outline
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("player_seek_slider")
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = formatDurationMs(displayPosition),
                                style = MonoTimecodeStyle,
                                color = TextPrimary
                            )
                            Text(
                                text = "-${formatDurationMs(remaining)}  /  ${formatDurationMs(durationMs)}",
                                style = MonoTimecodeStyle,
                                color = TextSecondary
                            )
                        }
                    }
                }
            }
        }

        // Stream Error Recovery Overlay
        if (playerError != null) {
            ErrorRecoveryScreen(
                title = "Playback Interrupted",
                message = playerError ?: "Unable to stream video.",
                primaryActionLabel = "Retry Stream",
                onPrimaryAction = { viewModel.loadStreamTarget() },
                secondaryActionLabel = "Exit Player",
                onSecondaryAction = onBack,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Track Selection Modal Sheet (Quality, Audio, Subtitles)
        if (showTracksSheet) {
            ModalBottomSheet(
                onDismissRequest = { showTracksSheet = false },
                sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
                containerColor = colorScheme.surface,
                contentColor = TextPrimary
            ) {
                TrackSelectionSheetContent(
                    tracks = currentTracks,
                    subtitlesDisabled = !subtitleEnabled,
                    onSelectAutoQuality = {
                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                            .buildUpon()
                            .clearOverridesOfType(C.TRACK_TYPE_VIDEO)
                            .setMaxVideoSize(Int.MAX_VALUE, Int.MAX_VALUE)
                            .build()
                        showTracksSheet = false
                    },
                    onSelectTrack = { trackType, group, trackIndex ->
                        val builder = exoPlayer.trackSelectionParameters.buildUpon()
                        if (trackType == C.TRACK_TYPE_TEXT) {
                            subtitleEnabled = true
                            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                        }
                        if (group != null) {
                            builder.setOverrideForType(
                                TrackSelectionOverride(group, trackIndex)
                            )
                        }
                        exoPlayer.trackSelectionParameters = builder.build()
                        showTracksSheet = false
                    },
                    onDisableSubtitles = {
                        subtitleEnabled = false
                        exoPlayer.trackSelectionParameters = exoPlayer.trackSelectionParameters
                            .buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                            .build()
                        showTracksSheet = false
                    }
                )
            }
        }
    }
}

@Composable
private fun EmbeddedVideoPlayer(
    mediaUrl: String,
    onLoadingChanged: (Boolean) -> Unit,
    onPlaybackError: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    key(mediaUrl) {
        AndroidView(
            factory = { context ->
                val sourceUri = Uri.parse(mediaUrl)
                val sourceScheme = sourceUri.scheme?.lowercase()
                val sourceHost = sourceUri.host
                val normalizedHost = sourceHost?.lowercase()
                val isTrustedPlayerHost = normalizedHost == TRUSTED_PLAYER_HOST ||
                    (BuildConfig.DEBUG &&
                        normalizedHost != null &&
                        normalizedHost in DEBUG_PLAYER_HOSTS)
                if (sourceScheme !in setOf("http", "https") || sourceHost.isNullOrBlank()) {
                    onPlaybackError("URL stream tidak valid untuk WebView.")
                }

                WebView(context).apply {
                    setBackgroundColor(android.graphics.Color.BLACK)
                    settings.javaScriptEnabled = isTrustedPlayerHost
                    settings.domStorageEnabled = true
                    settings.mediaPlaybackRequiresUserGesture = false
                    settings.allowFileAccess = false
                    settings.allowContentAccess = false
                    settings.javaScriptCanOpenWindowsAutomatically = false
                    settings.setSupportMultipleWindows(false)
                    webChromeClient = WebChromeClient()
                    webViewClient = object : WebViewClient() {
                        private fun isAllowedNavigation(candidate: Uri): Boolean {
                            val candidateScheme = candidate.scheme?.lowercase()
                            if (candidateScheme !in setOf("http", "https")) return false
                            if (!candidate.host.equals(sourceHost, ignoreCase = true)) return false
                            if (candidateScheme != sourceScheme) return false
                            val sourcePort = sourceUri.port.takeUnless { it == -1 }
                                ?: if (sourceScheme == "https") 443 else 80
                            val candidatePort = candidate.port.takeUnless { it == -1 }
                                ?: if (candidateScheme == "https") 443 else 80
                            return candidatePort == sourcePort
                        }

                        override fun onPageStarted(
                            view: WebView,
                            url: String,
                            favicon: android.graphics.Bitmap?
                        ) {
                            onLoadingChanged(true)
                        }

                        override fun onPageFinished(view: WebView, url: String) {
                            onLoadingChanged(false)
                        }

                        override fun shouldOverrideUrlLoading(
                            view: WebView,
                            request: WebResourceRequest
                        ): Boolean = !isAllowedNavigation(request.url)

                        override fun onReceivedError(
                            view: WebView,
                            request: WebResourceRequest,
                            error: android.webkit.WebResourceError
                        ) {
                            if (request.isForMainFrame) {
                                onLoadingChanged(false)
                                onPlaybackError("WebView gagal memuat stream.")
                            }
                        }

                        override fun onReceivedHttpError(
                            view: WebView,
                            request: WebResourceRequest,
                            errorResponse: android.webkit.WebResourceResponse
                        ) {
                            if (request.isForMainFrame && errorResponse.statusCode >= 400) {
                                onLoadingChanged(false)
                                onPlaybackError(
                                    "Server stream merespons HTTP ${errorResponse.statusCode}."
                                )
                            }
                        }
                    }
                    if (sourceScheme in setOf("http", "https") && !sourceHost.isNullOrBlank()) {
                        loadUrl(mediaUrl)
                    }
                }
            },
            modifier = modifier
        )
    }
}

private const val TRUSTED_PLAYER_HOST = "stream.xztstream.app"
private val DEBUG_PLAYER_HOSTS = setOf("localhost", "127.0.0.1")

@Composable
private fun TrackSelectionSheetContent(
    tracks: Tracks,
    subtitlesDisabled: Boolean,
    onSelectAutoQuality: () -> Unit,
    onSelectTrack: (trackType: Int, group: TrackGroup?, trackIndex: Int) -> Unit,
    onDisableSubtitles: () -> Unit
) {
    val videoOptions = remember(tracks) { buildTrackOptions(tracks, C.TRACK_TYPE_VIDEO) }
    val audioOptions = remember(tracks) { buildTrackOptions(tracks, C.TRACK_TYPE_AUDIO) }
    val textOptions = remember(tracks) { buildTrackOptions(tracks, C.TRACK_TYPE_TEXT) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .navigationBarsPadding(),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Text(
            text = "Stream Quality & Tracks",
            style = MaterialTheme.typography.headlineSmall,
            color = TextPrimary
        )

        // Video Quality Section
        Text(
            text = "VIDEO QUALITY",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
        val hasExplicitVideoOverride = videoOptions.any { it.isSelected }
        TrackRowItem(
            title = "Auto (Adaptive)",
            subtitle = "Matches available bandwidth",
            selected = !hasExplicitVideoOverride || videoOptions.isEmpty(),
            onClick = onSelectAutoQuality
        )
        videoOptions.forEach { opt ->
            TrackRowItem(
                title = opt.label,
                subtitle = opt.subLabel,
                selected = opt.isSelected,
                onClick = { onSelectTrack(C.TRACK_TYPE_VIDEO, opt.trackGroup, opt.trackIndex) }
            )
        }

        // Audio Section
        Text(
            text = "AUDIO TRACK",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
        if (audioOptions.isEmpty()) {
            Text(
                text = "Default stereo audio active",
                style = MaterialTheme.typography.bodySmall,
                color = TextSecondary
            )
        } else {
            audioOptions.forEach { opt ->
                TrackRowItem(
                    title = opt.label,
                    subtitle = opt.subLabel,
                    selected = opt.isSelected,
                    onClick = { onSelectTrack(C.TRACK_TYPE_AUDIO, opt.trackGroup, opt.trackIndex) }
                )
            }
        }

        // Subtitles Section
        Text(
            text = "SUBTITLES & CAPTIONS",
            style = MaterialTheme.typography.labelSmall,
            color = TextMuted
        )
        TrackRowItem(
            title = "Off",
            subtitle = "Hide closed captions",
            selected = subtitlesDisabled || textOptions.none { it.isSelected },
            onClick = onDisableSubtitles
        )
        textOptions.forEach { opt ->
            TrackRowItem(
                title = opt.label,
                subtitle = opt.subLabel,
                selected = !subtitlesDisabled && opt.isSelected,
                onClick = { onSelectTrack(C.TRACK_TYPE_TEXT, opt.trackGroup, opt.trackIndex) }
            )
        }

        Spacer(modifier = Modifier.height(12.dp))
    }
}

@Composable
private fun TrackRowItem(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        color = if (selected) colorScheme.surfaceVariant else colorScheme.background,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) colorScheme.primary else colorScheme.outline),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = TextPrimary
                )
                if (subtitle.isNotBlank()) {
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = TextSecondary
                    )
                }
            }
            if (selected) {
                Icon(
                    imageVector = Icons.Default.Check,
                    contentDescription = "Selected",
                    tint = colorScheme.primary,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

private fun buildTrackOptions(tracks: Tracks, trackType: Int): List<SelectableTrackOption> {
    val options = mutableListOf<SelectableTrackOption>()
    tracks.groups.forEachIndexed { groupIdx, group ->
        if (group.type != trackType) return@forEachIndexed
        for (i in 0 until group.length) {
            if (!group.isTrackSupported(i)) continue
            val format = group.getTrackFormat(i)
            val label: String
            val subLabel: String
            when (trackType) {
                C.TRACK_TYPE_VIDEO -> {
                    val height = format.height.takeIf { it > 0 }
                    label = if (height != null) "${height}p" else "Video Stream ${i + 1}"
                    val kbps = format.bitrate.takeIf { it > 0 }?.div(1000)
                    subLabel = if (kbps != null) "${kbps} kbps" else "Adaptive video"
                }
                C.TRACK_TYPE_AUDIO -> {
                    label = format.label ?: format.language?.uppercase() ?: "Audio ${i + 1}"
                    val channels = format.channelCount.takeIf { it > 0 }
                    subLabel = listOfNotNull(
                        format.language?.uppercase(),
                        channels?.let { "${it}ch" }
                    ).joinToString(" • ").ifEmpty { "Audio track" }
                }
                else -> {
                    label = format.label ?: format.language?.uppercase() ?: "Captions ${i + 1}"
                    subLabel = format.language?.uppercase() ?: "Subtitles"
                }
            }
            options += SelectableTrackOption(
                id = "${groupIdx}_$i",
                label = label,
                subLabel = subLabel,
                trackGroup = group.mediaTrackGroup,
                trackIndex = i,
                isSelected = group.isTrackSelected(i)
            )
        }
    }
    return options.distinctBy { it.label }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
