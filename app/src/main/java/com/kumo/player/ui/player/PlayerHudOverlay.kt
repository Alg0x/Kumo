package com.kumo.player.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionDisabled
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.ScreenRotation
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kumo.player.player.PlaybackUtils
import com.kumo.player.player.PlayerUiState
import com.kumo.player.player.RepeatModeState
import com.kumo.player.ui.theme.DarkOnPrimaryContainer
import com.kumo.player.ui.theme.DarkSurface
import com.kumo.player.ui.theme.DarkSurfaceVariant
import com.kumo.player.ui.theme.KumoHudScrim
import com.kumo.player.ui.theme.KumoPlayerAccent
import com.kumo.player.ui.theme.KumoPlayerTextPrimary
import com.kumo.player.ui.theme.KumoPlayerTextSecondary

@Composable
fun PlayerHudOverlay(
    uiState: PlayerUiState,
    isFavorite: Boolean = false,
    onToggleFavorite: (() -> Unit)? = null,
    onShare: (() -> Unit)? = null,
    onBack: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onScrubStart: () -> Unit,
    onScrubChange: (Long) -> Unit,
    onScrubFinish: (Long) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onToggleSubtitles: () -> Unit,
    onPickSubtitleFile: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onLockScreen: () -> Unit,
    onUnlockScreen: () -> Unit,
    onToggleOrientation: () -> Unit,
    onHudInteraction: () -> Unit = {}
) {
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }
    var isLocalScrubbing by remember(uiState.currentVideo?.id) { mutableStateOf(false) }
    var localScrubPositionMs by remember(uiState.currentVideo?.id) { mutableLongStateOf(0L) }

    LaunchedEffect(uiState.isLocked, uiState.isHudVisible) {
        if (uiState.isLocked || !uiState.isHudVisible) {
            isLocalScrubbing = false
        }
    }

    LaunchedEffect(showSpeedMenu, showSubtitleDialog, uiState.isHudVisible) {
        if ((showSpeedMenu || showSubtitleDialog) && !uiState.isHudVisible && !uiState.isLocked) {
            onHudInteraction()
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // Locked mode: only show floating unlock button briefly on tap
        AnimatedVisibility(
            visible = uiState.isLocked && uiState.isUnlockButtonVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .safeDrawingPadding()
                .padding(bottom = 28.dp)
        ) {
            FilledIconButton(
                onClick = onUnlockScreen,
                colors = IconButtonDefaults.filledIconButtonColors(
                    containerColor = KumoHudScrim,
                    contentColor = KumoPlayerAccent
                ),
                modifier = Modifier.size(56.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.LockOpen,
                    contentDescription = "Desbloquear pantalla"
                )
            }
        }

        // Normal HUD
        AnimatedVisibility(
            visible = !uiState.isLocked && uiState.isHudVisible,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.85f), Color.Transparent)
                            )
                        )
                        .consumeOrphanHudGestures(onHudInteraction)
                        .safeDrawingPadding()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                            contentDescription = "Volver",
                            tint = KumoPlayerTextPrimary
                        )
                    }

                    Text(
                        text = uiState.currentVideo?.displayName.orEmpty(),
                        style = MaterialTheme.typography.titleMedium,
                        color = KumoPlayerTextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (onToggleFavorite != null) {
                        IconButton(onClick = onToggleFavorite) {
                            Icon(
                                imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarOutline,
                                contentDescription = if (isFavorite) "Quitar de favoritos" else "Agregar a favoritos",
                                tint = if (isFavorite) KumoPlayerAccent else KumoPlayerTextPrimary
                            )
                        }
                    }

                    if (onShare != null) {
                        IconButton(onClick = onShare) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = "Compartir video",
                                tint = KumoPlayerTextPrimary
                            )
                        }
                    }

                    // Playback speed selector
                    Box {
                        TextButton(
                            onClick = {
                                showSpeedMenu = true
                                onHudInteraction()
                            }
                        ) {
                            Text(
                                text = "${uiState.playbackSpeed}x",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (uiState.playbackSpeed != 1.0f) {
                                    KumoPlayerAccent
                                } else {
                                    KumoPlayerTextPrimary
                                }
                            )
                        }
                        DropdownMenu(
                            expanded = showSpeedMenu,
                            onDismissRequest = {
                                showSpeedMenu = false
                                onHudInteraction()
                            },
                            containerColor = DarkSurface
                        ) {
                            PlaybackUtils.SUPPORTED_SPEEDS.forEach { speed ->
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            text = "${speed}x",
                                            color = if (speed == uiState.playbackSpeed) {
                                                KumoPlayerAccent
                                            } else {
                                                KumoPlayerTextPrimary
                                            }
                                        )
                                    },
                                    onClick = {
                                        showSpeedMenu = false
                                        onSelectSpeed(speed)
                                    }
                                )
                            }
                        }
                    }

                    // Subtitles button
                    IconButton(
                        onClick = {
                            showSubtitleDialog = true
                            onHudInteraction()
                        }
                    ) {
                        val hasSubAndEnabled = uiState.activeSubtitle != null && uiState.subtitlesEnabled
                        Icon(
                            imageVector = if (hasSubAndEnabled) {
                                Icons.Rounded.ClosedCaption
                            } else {
                                Icons.Rounded.ClosedCaptionDisabled
                            },
                            contentDescription = "Subtítulos",
                            tint = if (hasSubAndEnabled) KumoPlayerAccent else KumoPlayerTextPrimary
                        )
                    }

                    // Touch Lock button
                    IconButton(onClick = onLockScreen) {
                        Icon(
                            imageVector = Icons.Rounded.Lock,
                            contentDescription = "Bloquear pantalla",
                            tint = KumoPlayerTextPrimary
                        )
                    }
                }

                // Center Transport Controls
                Row(
                    modifier = Modifier.align(Alignment.Center),
                    horizontalArrangement = Arrangement.spacedBy(28.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    FilledIconButton(
                        onClick = onPrevious,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = KumoHudScrim,
                            contentColor = KumoPlayerTextPrimary
                        ),
                        modifier = Modifier.size(52.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipPrevious,
                            contentDescription = "Anterior",
                            modifier = Modifier.size(30.dp)
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(70.dp)
                            .clip(CircleShape)
                            .background(KumoHudScrim),
                        contentAlignment = Alignment.Center
                    ) {
                        if (uiState.isBuffering) {
                            CircularProgressIndicator(
                                color = KumoPlayerAccent,
                                modifier = Modifier.size(34.dp),
                                strokeWidth = 3.dp
                            )
                        } else {
                            IconButton(
                                onClick = onTogglePlayPause,
                                modifier = Modifier.fillMaxSize()
                            ) {
                                Icon(
                                    imageVector = if (uiState.isPlaying) {
                                        Icons.Rounded.Pause
                                    } else {
                                        Icons.Rounded.PlayArrow
                                    },
                                    contentDescription = if (uiState.isPlaying) "Pausar" else "Reproducir",
                                    tint = KumoPlayerTextPrimary,
                                    modifier = Modifier.size(40.dp)
                                )
                            }
                        }
                    }

                    FilledIconButton(
                        onClick = onNext,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = KumoHudScrim,
                            contentColor = KumoPlayerTextPrimary
                        ),
                        modifier = Modifier.size(52.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SkipNext,
                            contentDescription = "Siguiente",
                            modifier = Modifier.size(30.dp)
                        )
                    }
                }

                // Bottom Bar (SeekBar + Shuffle / Repeat / Orientation)
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                            )
                        )
                        .consumeOrphanHudGestures(onHudInteraction)
                        .safeDrawingPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    val safeDuration = uiState.durationMs.coerceAtLeast(1L)
                    val displayedPositionMs = if (isLocalScrubbing) {
                        localScrubPositionMs.coerceIn(0L, safeDuration)
                    } else {
                        uiState.currentPositionMs.coerceIn(0L, safeDuration)
                    }
                    val sliderValue = displayedPositionMs.toFloat()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = PlaybackUtils.formatTime(displayedPositionMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = KumoPlayerTextPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Slider(
                            value = sliderValue,
                            onValueChange = { newValue ->
                                val targetMs = newValue.toLong().coerceIn(0L, safeDuration)
                                if (!isLocalScrubbing) {
                                    isLocalScrubbing = true
                                    onScrubStart()
                                }
                                localScrubPositionMs = targetMs
                                onScrubChange(targetMs)
                            },
                            onValueChangeFinished = {
                                if (isLocalScrubbing) {
                                    val finalPosition = localScrubPositionMs.coerceIn(0L, safeDuration)
                                    isLocalScrubbing = false
                                    onScrubFinish(finalPosition)
                                } else {
                                    onHudInteraction()
                                }
                            },
                            valueRange = 0f..safeDuration.toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = KumoPlayerAccent,
                                activeTrackColor = KumoPlayerAccent,
                                inactiveTrackColor = DarkSurfaceVariant
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 40.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = PlaybackUtils.formatTime(uiState.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = KumoPlayerTextSecondary
                        )
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 520.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        ExpressivePlayerPillButton(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.Shuffle,
                            label = "Aleatorio",
                            isActive = uiState.isShuffleEnabled,
                            contentDescription = if (uiState.isShuffleEnabled) {
                                "Modo aleatorio activado"
                            } else {
                                "Activar modo aleatorio"
                            },
                            onClick = onToggleShuffle
                        )

                        ExpressivePlayerPillButton(
                            modifier = Modifier.weight(1f),
                            icon = if (uiState.repeatMode == RepeatModeState.ONE) {
                                Icons.Rounded.RepeatOne
                            } else {
                                Icons.Rounded.Repeat
                            },
                            label = when (uiState.repeatMode) {
                                RepeatModeState.OFF -> "Sin rep."
                                RepeatModeState.ALL -> "Lista"
                                RepeatModeState.ONE -> "Uno"
                            },
                            isActive = uiState.repeatMode != RepeatModeState.OFF,
                            contentDescription = uiState.repeatMode.label,
                            onClick = onCycleRepeat
                        )

                        ExpressivePlayerPillButton(
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.ScreenRotation,
                            label = if (uiState.isLandscape) "Vertical" else "Horizontal",
                            isActive = uiState.isLandscape,
                            contentDescription = if (uiState.isLandscape) {
                                "Cambiar a vertical"
                            } else {
                                "Cambiar a horizontal"
                            },
                            onClick = onToggleOrientation
                        )
                    }
                }
            }
        }
    }

    if (showSubtitleDialog) {
        AlertDialog(
            onDismissRequest = { showSubtitleDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Text(
                    text = "Subtítulos (CC)",
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Mostrar subtítulos",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Switch(
                            checked = uiState.subtitlesEnabled,
                            onCheckedChange = { onToggleSubtitles() }
                        )
                    }

                    val activeLabel = uiState.activeSubtitle?.let { sub ->
                        val origin = if (sub.isAutoDetected) "Auto-detectado" else "Externo"
                        "$origin: ${sub.label}"
                    } ?: "Ningún archivo .srt/.vtt cargado para este video."

                    Text(
                        text = activeLabel,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Button(
                        onClick = {
                            showSubtitleDialog = false
                            onPickSubtitleFile()
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(text = "Cargar archivo .srt / .vtt")
                    }
                }
            },
            confirmButton = {
                OutlinedButton(onClick = { showSubtitleDialog = false }) {
                    Text(text = "Cerrar")
                }
            }
        )
    }
}

@Composable
private fun ExpressivePlayerPillButton(
    icon: ImageVector,
    label: String,
    isActive: Boolean,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val haptic = LocalHapticFeedback.current

    val cornerRadius by animateDpAsState(
        targetValue = when {
            isPressed -> 11.dp
            isActive -> 14.dp
            else -> 22.dp
        },
        animationSpec = spring(
            dampingRatio = 0.65f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "expressive_pill_corner"
    )
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.94f else 1f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "expressive_pill_scale"
    )
    val containerColor by animateColorAsState(
        targetValue = if (isActive) {
            KumoPlayerAccent.copy(alpha = 0.92f)
        } else {
            KumoPlayerAccent.copy(alpha = 0.14f)
        },
        label = "expressive_pill_container"
    )
    val borderColor by animateColorAsState(
        targetValue = if (isActive) {
            DarkOnPrimaryContainer
        } else {
            KumoPlayerAccent.copy(alpha = 0.55f)
        },
        label = "expressive_pill_border"
    )
    val contentColor by animateColorAsState(
        targetValue = if (isActive) Color.White else DarkOnPrimaryContainer,
        label = "expressive_pill_content"
    )
    val borderWidth = if (isActive) 1.5.dp else 1.2.dp

    Surface(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onClick()
        },
        interactionSource = interactionSource,
        shape = RoundedCornerShape(cornerRadius),
        color = containerColor,
        contentColor = contentColor,
        border = BorderStroke(borderWidth, borderColor),
        modifier = modifier
            .heightIn(min = 42.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .semantics {
                role = Role.Button
                selected = isActive
                this.contentDescription = contentDescription
            }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                modifier = Modifier.size(18.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(
                    fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Medium
                ),
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

private fun Modifier.consumeOrphanHudGestures(onHudInteraction: () -> Unit): Modifier =
    this.pointerInput(Unit) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (!down.isConsumed) {
                onHudInteraction()
                down.consume()
                do {
                    val event = awaitPointerEvent()
                    event.changes.forEach { change ->
                        if (!change.isConsumed) {
                            change.consume()
                        }
                    }
                } while (event.changes.any { it.pressed })
            }
        }
    }
