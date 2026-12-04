package com.kumo.player.ui.player

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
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
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kumo.player.player.PlaybackUtils
import com.kumo.player.player.PlayerUiState
import com.kumo.player.player.RepeatModeState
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
    onToggleOrientation: () -> Unit
) {
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showSubtitleDialog by remember { mutableStateOf(false) }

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
                        TextButton(onClick = { showSpeedMenu = true }) {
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
                            onDismissRequest = { showSpeedMenu = false },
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
                    IconButton(onClick = { showSubtitleDialog = true }) {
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
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                            )
                        )
                        .safeDrawingPadding()
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    val safeDuration = uiState.durationMs.coerceAtLeast(1L)
                    val sliderValue = uiState.currentPositionMs.coerceIn(0L, safeDuration).toFloat()

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = PlaybackUtils.formatTime(uiState.currentPositionMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = KumoPlayerTextPrimary
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Slider(
                            value = sliderValue,
                            onValueChange = { newValue ->
                                onScrubStart()
                                onScrubChange(newValue.toLong())
                            },
                            onValueChangeFinished = {
                                onScrubFinish(uiState.currentPositionMs)
                            },
                            valueRange = 0f..safeDuration.toFloat(),
                            colors = SliderDefaults.colors(
                                thumbColor = KumoPlayerAccent,
                                activeTrackColor = KumoPlayerAccent,
                                inactiveTrackColor = DarkSurfaceVariant
                            ),
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = PlaybackUtils.formatTime(uiState.durationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = KumoPlayerTextSecondary
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Shuffle
                        IconButton(onClick = onToggleShuffle) {
                            Icon(
                                imageVector = Icons.Rounded.Shuffle,
                                contentDescription = "Modo aleatorio",
                                tint = if (uiState.isShuffleEnabled) {
                                    KumoPlayerAccent
                                } else {
                                    KumoPlayerTextSecondary
                                }
                            )
                        }

                        // Repeat 3-state selector
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.clip(RoundedCornerShape(8.dp))
                        ) {
                            IconButton(onClick = onCycleRepeat) {
                                val repeatIcon = if (uiState.repeatMode == RepeatModeState.ONE) {
                                    Icons.Rounded.RepeatOne
                                } else {
                                    Icons.Rounded.Repeat
                                }
                                val repeatTint = if (uiState.repeatMode == RepeatModeState.OFF) {
                                    KumoPlayerTextSecondary
                                } else {
                                    KumoPlayerAccent
                                }
                                Icon(
                                    imageVector = repeatIcon,
                                    contentDescription = uiState.repeatMode.label,
                                    tint = repeatTint
                                )
                            }
                            Text(
                                text = uiState.repeatMode.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (uiState.repeatMode == RepeatModeState.OFF) {
                                    KumoPlayerTextSecondary
                                } else {
                                    KumoPlayerAccent
                                }
                            )
                        }

                        // Manual Orientation toggle
                        IconButton(onClick = onToggleOrientation) {
                            Icon(
                                imageVector = Icons.Rounded.ScreenRotation,
                                contentDescription = if (uiState.isLandscape) {
                                    "Cambiar a vertical"
                                } else {
                                    "Cambiar a horizontal"
                                },
                                tint = if (uiState.isLandscape) {
                                    KumoPlayerAccent
                                } else {
                                    KumoPlayerTextPrimary
                                }
                            )
                        }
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
