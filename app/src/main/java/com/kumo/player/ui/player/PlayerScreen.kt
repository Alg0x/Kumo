package com.kumo.player.ui.player

import android.content.Context
import android.media.AudioManager
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.OptIn
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.kumo.player.MainActivity
import com.kumo.player.data.model.VideoItem
import com.kumo.player.player.PipUtils
import com.kumo.player.player.VideoShareUtils
import com.kumo.player.ui.player.SystemUiUtils.findActivity
import com.kumo.player.ui.theme.AmoledBlack
import com.kumo.player.ui.theme.DarkBorder
import com.kumo.player.ui.theme.DarkSurface
import com.kumo.player.ui.theme.KumoPlayerAccent
import com.kumo.player.ui.theme.KumoPlayerTextPrimary
import com.kumo.player.ui.theme.KumoPlayerTextSecondary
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
    resumeCurrent: Boolean = false,
    forceShuffle: Boolean = false,
    sessionKey: String? = null,
    isInPipMode: Boolean = false,
    favoriteIds: Set<Long> = emptySet(),
    onToggleFavorite: ((Long) -> Unit)? = null
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val mainActivity = activity as? MainActivity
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

    LaunchedEffect(folderKey, videos, initialIndex, resumeCurrent, forceShuffle, sessionKey) {
        if (!resumeCurrent && videos.isNotEmpty()) {
            viewModel.loadPlaylist(
                videos = videos,
                startIndex = initialIndex,
                folderKey = folderKey,
                forceShuffle = forceShuffle,
                sessionKey = sessionKey
            )
        }
    }

    // Sync Picture-in-Picture configuration
    LaunchedEffect(
        mainActivity,
        isSecureMode,
        uiState.isPlaying,
        uiState.currentVideo?.id,
        uiState.currentVideo?.width,
        uiState.currentVideo?.height
    ) {
        val eligible = PipUtils.isPipEligible(
            isPlayerRoute = true,
            isSecureMode = isSecureMode,
            isPlaying = uiState.isPlaying
        )
        mainActivity?.updatePipConfig(
            eligible = eligible,
            videoWidth = uiState.currentVideo?.width ?: 0,
            videoHeight = uiState.currentVideo?.height ?: 0
        )
    }

    // Sync orientation mode (disabled while in PiP)
    LaunchedEffect(uiState.orientationMode, isInPipMode) {
        if (!isInPipMode) {
            activity?.let {
                SystemUiUtils.applyOrientationMode(it, uiState.orientationMode)
            }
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

    // Lifecycle management & Immersive Edge-to-Edge cleanup
    DisposableEffect(lifecycleOwner, activity, isSecureMode) {
        activity?.window?.let { SystemUiUtils.enterImmersiveMode(it) }

        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    activity?.window?.let { SystemUiUtils.enterImmersiveMode(it) }
                }
                Lifecycle.Event.ON_PAUSE -> {
                    if (isSecureMode) {
                        viewModel.endHoldSpeed()
                        viewModel.onHostPause()
                    } else if (activity?.isInPictureInPictureMode == true) {
                        viewModel.onEnterPipMode()
                    } else {
                        viewModel.endHoldSpeed()
                        viewModel.onHostPause()
                    }
                }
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
            mainActivity?.updatePipConfig(eligible = false, videoWidth = 0, videoHeight = 0)
            activity?.let { act ->
                act.window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                SystemUiUtils.resetWindowBrightness(act)
                SystemUiUtils.exitImmersiveMode(act.window)
                SystemUiUtils.restoreOrientation(act)
            }
            if (isSecureMode) {
                viewModel.releasePlayer()
            }
        }
    }

    val hasPlayableContent = videos.isNotEmpty() || (resumeCurrent && uiState.currentVideo != null)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(AmoledBlack)
    ) {
        if (!hasPlayableContent) {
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
                        setKeepContentOnPlayerReset(false)
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        setShowBuffering(PlayerView.SHOW_BUFFERING_NEVER)
                        player = viewModel.exoPlayer
                    }
                },
                update = { playerView ->
                    if (playerView.player !== viewModel.exoPlayer) {
                        playerView.player = viewModel.exoPlayer
                    }
                },
                onRelease = { playerView ->
                    playerView.player = null
                },
                modifier = Modifier.fillMaxSize()
            )

            if (!isInPipMode) {
                GestureOverlay(
                    isLocked = uiState.isLocked,
                    isPlaying = uiState.isPlaying,
                    isHoldSpeedActive = uiState.isHoldSpeedActive,
                    currentPositionMs = uiState.currentPositionMs,
                    durationMs = uiState.durationMs,
                    activity = activity,
                    audioManager = audioManager,
                    gestureFeedback = gestureFeedback,
                    onSingleTap = viewModel::toggleHudVisibility,
                    onDoubleTapLeft = viewModel::seekBackward10s,
                    onDoubleTapRight = viewModel::seekForward10s,
                    onHoldSpeedStart = viewModel::startHoldSpeed,
                    onHoldSpeedEnd = viewModel::endHoldSpeed,
                    onHorizontalSeekStart = viewModel::onHorizontalSeekStart,
                    onHorizontalSeekChange = viewModel::onHorizontalSeekChange,
                    onHorizontalSeekFinish = viewModel::onHorizontalSeekFinish,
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
                        viewModel.onHostPause()
                        subtitlePickerLauncher.launch(arrayOf("*/*"))
                    },
                    onToggleShuffle = viewModel::toggleShuffle,
                    onCycleRepeat = viewModel::cycleRepeatMode,
                    onLockScreen = viewModel::lockScreen,
                    onUnlockScreen = viewModel::unlockScreen,
                    onToggleOrientation = viewModel::toggleOrientation,
                    onHudInteraction = viewModel::onUserInteraction
                )

                val playbackError = uiState.errorMessage
                if (playbackError != null) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = DarkSurface.copy(alpha = 0.94f),
                        border = BorderStroke(1.dp, DarkBorder),
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 24.dp)
                            .widthIn(max = 360.dp)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {}
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = null,
                                tint = KumoPlayerAccent,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "No se pudo reproducir el video",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.SemiBold
                                ),
                                color = KumoPlayerTextPrimary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = playbackError,
                                style = MaterialTheme.typography.bodyMedium,
                                color = KumoPlayerTextSecondary,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
                            ) {
                                if (uiState.playlist.size > 1) {
                                    OutlinedButton(
                                        onClick = viewModel::nextVideo,
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, DarkBorder),
                                        colors = ButtonDefaults.outlinedButtonColors(
                                            contentColor = KumoPlayerTextPrimary
                                        )
                                    ) {
                                        Text("Siguiente")
                                    }
                                }
                                Button(
                                    onClick = viewModel::retryPlayback,
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = KumoPlayerAccent,
                                        contentColor = Color.White
                                    )
                                ) {
                                    Text("Reintentar")
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
