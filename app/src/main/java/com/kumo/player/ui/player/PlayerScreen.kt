package com.kumo.player.ui.player

import android.content.Context
import android.media.AudioManager
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.kumo.player.data.model.VideoItem
import com.kumo.player.player.VideoShareUtils
import com.kumo.player.ui.player.SystemUiUtils.findActivity
import com.kumo.player.ui.theme.AmoledBlack
import com.kumo.player.ui.theme.KumoPlayerTextPrimary
import com.kumo.player.viewmodel.PlayerViewModel

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    folderKey: String,
    videos: List<VideoItem>,
    initialIndex: Int,
    viewModel: PlayerViewModel,
    onBack: () -> Unit,
    isSecureMode: Boolean = false,
    favoriteIds: Set<Long> = emptySet(),
    onToggleFavorite: ((Long) -> Unit)? = null
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    }
    val lifecycleOwner = LocalLifecycleOwner.current

    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val gestureFeedback by viewModel.gestureFeedback.collectAsStateWithLifecycle()

    val subtitlePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            val loaded = viewModel.loadExternalSubtitle(uri)
            if (!loaded) {
                Toast.makeText(
                    context,
                    "Formato no soportado. Selecciona un archivo .srt o .vtt",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    LaunchedEffect(folderKey, videos, initialIndex) {
        if (videos.isNotEmpty()) {
            viewModel.loadPlaylist(
                videos = videos,
                startIndex = initialIndex,
                folderKey = folderKey
            )
        }
    }

    // Sync manual orientation
    LaunchedEffect(uiState.isLandscape) {
        activity?.let {
            SystemUiUtils.setManualOrientation(it, uiState.isLandscape)
        }
    }

    // Keep screen on while video is playing
    LaunchedEffect(uiState.isPlaying) {
        val window = activity?.window ?: return@LaunchedEffect
        if (uiState.isPlaying) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Show playback errors
    LaunchedEffect(uiState.errorMessage) {
        val error = uiState.errorMessage ?: return@LaunchedEffect
        Toast.makeText(context, error, Toast.LENGTH_LONG).show()
        viewModel.clearError()
    }

    // Lifecycle management & Immersive Edge-to-Edge cleanup
    DisposableEffect(lifecycleOwner, activity) {
        activity?.window?.let { SystemUiUtils.enterImmersiveMode(it) }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    activity?.window?.let { SystemUiUtils.enterImmersiveMode(it) }
                }
                Lifecycle.Event.ON_PAUSE,
                Lifecycle.Event.ON_STOP -> {
                    viewModel.endHoldSpeed()
                    viewModel.onHostPause()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            viewModel.endHoldSpeed()
            activity?.let { act ->
                act.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                SystemUiUtils.resetWindowBrightness(act)
                SystemUiUtils.exitImmersiveMode(act.window)
                SystemUiUtils.restoreOrientation(act)
            }
            viewModel.releasePlayer()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBlack)
    ) {
        if (videos.isEmpty()) {
            Text(
                text = "No se encontró el video seleccionado.",
                color = KumoPlayerTextPrimary,
                modifier = Modifier.align(Alignment.Center)
            )
        } else {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        player = viewModel.exoPlayer
                    }
                },
                update = { playerView ->
                    if (playerView.player !== viewModel.exoPlayer) {
                        playerView.player = viewModel.exoPlayer
                    }
                },
                modifier = Modifier.fillMaxSize()
            )

            GestureOverlay(
                isLocked = uiState.isLocked,
                isPlaying = uiState.isPlaying,
                isHoldSpeedActive = uiState.isHoldSpeedActive,
                activity = activity,
                audioManager = audioManager,
                gestureFeedback = gestureFeedback,
                onSingleTap = viewModel::toggleHudVisibility,
                onDoubleTapLeft = viewModel::seekBackward10s,
                onDoubleTapRight = viewModel::seekForward10s,
                onHoldSpeedStart = viewModel::startHoldSpeed,
                onHoldSpeedEnd = viewModel::endHoldSpeed,
                onBrightnessChanged = viewModel::showBrightnessFeedback,
                onVolumeChanged = viewModel::showVolumeFeedback
            )

            val currentVideo = uiState.currentVideo
            val isFavorite = currentVideo != null && currentVideo.id in favoriteIds
            PlayerHudOverlay(
                uiState = uiState,
                isFavorite = isFavorite,
                onToggleFavorite = if (!isSecureMode && onToggleFavorite != null && currentVideo != null) {
                    { onToggleFavorite(currentVideo.id) }
                } else {
                    null
                },
                onShare = if (!isSecureMode && currentVideo != null) {
                    {
                        if (!VideoShareUtils.shareVideos(context, listOf(currentVideo))) {
                            Toast.makeText(
                                context,
                                "No se pudo compartir el video",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                } else {
                    null
                },
                onBack = onBack,
                onTogglePlayPause = viewModel::togglePlayPause,
                onPrevious = viewModel::previousVideo,
                onNext = viewModel::nextVideo,
                onScrubStart = viewModel::onScrubStart,
                onScrubChange = viewModel::onScrubChange,
                onScrubFinish = viewModel::onScrubFinish,
                onSelectSpeed = viewModel::selectPlaybackSpeed,
                onToggleSubtitles = viewModel::toggleSubtitlesEnabled,
                onPickSubtitleFile = {
                    subtitlePickerLauncher.launch(arrayOf("*/*"))
                },
                onToggleShuffle = viewModel::toggleShuffle,
                onCycleRepeat = viewModel::cycleRepeatMode,
                onLockScreen = viewModel::lockScreen,
                onUnlockScreen = viewModel::unlockScreen,
                onToggleOrientation = viewModel::toggleOrientation,
                onHudInteraction = viewModel::onUserInteraction
            )
        }
    }
}
