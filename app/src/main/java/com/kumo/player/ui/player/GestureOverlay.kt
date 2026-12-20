package com.kumo.player.ui.player

import android.app.Activity
import android.media.AudioManager
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Brightness6
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.kumo.player.player.GestureFeedback
import com.kumo.player.player.GestureFeedbackType
import com.kumo.player.player.PlaybackUtils
import com.kumo.player.ui.theme.DarkSurfaceVariant
import com.kumo.player.ui.theme.KumoHudScrim
import com.kumo.player.ui.theme.KumoPlayerAccent
import com.kumo.player.ui.theme.KumoPlayerTextPrimary

private enum class DragSide {
    LEFT_BRIGHTNESS,
    RIGHT_VOLUME
}

@Composable
fun GestureOverlay(
    isLocked: Boolean,
    isPlaying: Boolean,
    isHoldSpeedActive: Boolean,
    currentPositionMs: Long,
    durationMs: Long,
    activity: Activity?,
    audioManager: AudioManager,
    gestureFeedback: GestureFeedback?,
    onSingleTap: () -> Unit,
    onDoubleTapLeft: () -> Unit,
    onDoubleTapRight: () -> Unit,
    onHoldSpeedStart: () -> Unit,
    onHoldSpeedEnd: () -> Unit,
    onHorizontalSeekStart: () -> Unit,
    onHorizontalSeekChange: (targetMs: Long, deltaMs: Long) -> Unit,
    onHorizontalSeekFinish: (targetMs: Long) -> Unit,
    onBrightnessChanged: (Float) -> Unit,
    onVolumeChanged: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    var containerSize by remember { mutableStateOf(IntSize.Zero) }
    val edgeMarginPx = with(LocalDensity.current) { 40.dp.toPx() }
    val haptic = LocalHapticFeedback.current

    val currentIsLocked by rememberUpdatedState(isLocked)
    val currentIsPlaying by rememberUpdatedState(isPlaying)
    val currentIsHoldActive by rememberUpdatedState(isHoldSpeedActive)
    val latestPositionMs by rememberUpdatedState(currentPositionMs)
    val latestDurationMs by rememberUpdatedState(durationMs)
    val currentOnSingleTap by rememberUpdatedState(onSingleTap)
    val currentOnDoubleTapLeft by rememberUpdatedState(onDoubleTapLeft)
    val currentOnDoubleTapRight by rememberUpdatedState(onDoubleTapRight)
    val currentOnHoldStart by rememberUpdatedState(onHoldSpeedStart)
    val currentOnHoldEnd by rememberUpdatedState(onHoldSpeedEnd)
    val currentOnHorizontalSeekStart by rememberUpdatedState(onHorizontalSeekStart)
    val currentOnHorizontalSeekChange by rememberUpdatedState(onHorizontalSeekChange)
    val currentOnHorizontalSeekFinish by rememberUpdatedState(onHorizontalSeekFinish)

    Box(
        modifier = modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(Unit) {
                var holdTriggered = false
                detectTapGestures(
                    onPress = {
                        try {
                            tryAwaitRelease()
                        } finally {
                            if (holdTriggered) {
                                holdTriggered = false
                                currentOnHoldEnd()
                            }
                        }
                    },
                    onLongPress = {
                        if (!currentIsLocked && currentIsPlaying) {
                            holdTriggered = true
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            currentOnHoldStart()
                        }
                    },
                    onTap = { currentOnSingleTap() },
                    onDoubleTap = { offset ->
                        if (currentIsLocked) {
                            currentOnSingleTap()
                            return@detectTapGestures
                        }
                        val midX = size.width / 2f
                        if (offset.x < midX) {
                            currentOnDoubleTapLeft()
                        } else {
                            currentOnDoubleTapRight()
                        }
                    }
                )
            }
            .pointerInput(Unit) {
                var activeSide: DragSide? = null
                var currentBrightness = 0.5f
                var currentVolume = 0.5f

                detectVerticalDragGestures(
                    onDragStart = { startOffset ->
                        if (currentIsLocked || currentIsHoldActive) {
                            activeSide = null
                            return@detectVerticalDragGestures
                        }
                        val height = size.height.toFloat()
                        if (startOffset.y < edgeMarginPx || startOffset.y > height - edgeMarginPx) {
                            activeSide = null
                            return@detectVerticalDragGestures
                        }
                        activeSide = if (startOffset.x < size.width / 2f) {
                            currentBrightness = activity?.let { SystemUiUtils.getWindowBrightness(it) } ?: 0.5f
                            DragSide.LEFT_BRIGHTNESS
                        } else {
                            currentVolume = SystemUiUtils.getMusicVolumeFraction(audioManager)
                            DragSide.RIGHT_VOLUME
                        }
                    },
                    onVerticalDrag = { change, dragAmount ->
                        if (currentIsLocked || currentIsHoldActive) {
                            activeSide = null
                            return@detectVerticalDragGestures
                        }
                        val side = activeSide ?: return@detectVerticalDragGestures
                        change.consume()
                        val usableHeight = (size.height.toFloat() * 0.65f).coerceAtLeast(200f)
                        val delta = -dragAmount / usableHeight

                        when (side) {
                            DragSide.LEFT_BRIGHTNESS -> {
                                if (activity != null) {
                                    currentBrightness = SystemUiUtils.setWindowBrightness(
                                        activity,
                                        currentBrightness + delta
                                    )
                                    onBrightnessChanged(currentBrightness)
                                }
                            }
                            DragSide.RIGHT_VOLUME -> {
                                currentVolume = (currentVolume + delta).coerceIn(0f, 1f)
                                val applied = SystemUiUtils.setMusicVolumeFraction(
                                    audioManager,
                                    currentVolume
                                )
                                onVolumeChanged(applied)
                            }
                        }
                    },
                    onDragEnd = { activeSide = null },
                    onDragCancel = { activeSide = null }
                )
            }
            .pointerInput(Unit) {
                var active = false
                var startPos = 0L
                var accumulatedDragPx = 0f
                var lastTargetMs = 0L

                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        val width = size.width.toFloat()
                        val height = size.height.toFloat()
                        if (currentIsLocked ||
                            currentIsHoldActive ||
                            latestDurationMs <= 0L ||
                            startOffset.x < edgeMarginPx ||
                            startOffset.x > width - edgeMarginPx ||
                            startOffset.y < edgeMarginPx ||
                            startOffset.y > height - edgeMarginPx
                        ) {
                            active = false
                            return@detectHorizontalDragGestures
                        }
                        active = true
                        startPos = latestPositionMs.coerceIn(0L, latestDurationMs)
                        accumulatedDragPx = 0f
                        lastTargetMs = startPos
                        currentOnHorizontalSeekStart()
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        if (!active || currentIsLocked || currentIsHoldActive) {
                            if (active) {
                                active = false
                                currentOnHorizontalSeekFinish(lastTargetMs)
                            }
                            return@detectHorizontalDragGestures
                        }
                        change.consume()
                        accumulatedDragPx += dragAmount
                        val targetMs = PlaybackUtils.computeHorizontalSwipeSeekTarget(
                            startPositionMs = startPos,
                            totalDragPx = accumulatedDragPx,
                            containerWidthPx = size.width.toFloat(),
                            durationMs = latestDurationMs
                        )
                        val deltaMs = targetMs - startPos
                        lastTargetMs = targetMs
                        currentOnHorizontalSeekChange(targetMs, deltaMs)
                    },
                    onDragEnd = {
                        if (active) {
                            active = false
                            currentOnHorizontalSeekFinish(lastTargetMs)
                        }
                    },
                    onDragCancel = {
                        if (active) {
                            active = false
                            currentOnHorizontalSeekFinish(lastTargetMs)
                        }
                    }
                )
            }
    ) {
        AnimatedVisibility(
            visible = isHoldSpeedActive && !isLocked,
            enter = fadeIn() + scaleIn(initialScale = 0.92f),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .safeDrawingPadding()
                .padding(top = 18.dp)
        ) {
            HoldSpeedPill()
        }

        AnimatedVisibility(
            visible = gestureFeedback != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.Center)
        ) {
            gestureFeedback?.let { feedback ->
                GestureFeedbackPill(feedback = feedback)
            }
        }
    }
}

@Composable
private fun HoldSpeedPill() {
    val infiniteTransition = rememberInfiniteTransition(label = "hold_speed_pulse")
    val iconPulse by infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 500),
            repeatMode = RepeatMode.Reverse
        ),
        label = "hold_speed_alpha"
    )

    Row(
        modifier = Modifier
            .clip(CircleShape)
            .background(KumoHudScrim)
            .border(1.dp, KumoPlayerAccent.copy(alpha = 0.5f), CircleShape)
            .padding(horizontal = 14.dp, vertical = 7.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Rounded.FastForward,
            contentDescription = "Velocidad 2.0x",
            tint = KumoPlayerAccent,
            modifier = Modifier
                .size(18.dp)
                .graphicsLayer { alpha = iconPulse }
        )
        Text(
            text = "2.0x",
            style = MaterialTheme.typography.labelLarge,
            color = KumoPlayerTextPrimary
        )
    }
}

@Composable
private fun GestureFeedbackPill(feedback: GestureFeedback) {
    val icon = when (feedback.type) {
        GestureFeedbackType.BRIGHTNESS -> Icons.Rounded.Brightness6
        GestureFeedbackType.VOLUME -> Icons.AutoMirrored.Rounded.VolumeUp
        GestureFeedbackType.SEEK_BACKWARD -> Icons.Rounded.FastRewind
        GestureFeedbackType.SEEK_FORWARD -> Icons.Rounded.FastForward
    }

    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .background(KumoHudScrim)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = KumoPlayerAccent,
            modifier = Modifier.size(32.dp)
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = feedback.label,
            style = MaterialTheme.typography.titleMedium,
            color = KumoPlayerTextPrimary
        )
        if (feedback.progress != null) {
            Spacer(modifier = Modifier.height(8.dp))
            LinearProgressIndicator(
                progress = { feedback.progress.coerceIn(0f, 1f) },
                color = KumoPlayerAccent,
                trackColor = DarkSurfaceVariant,
                modifier = Modifier
                    .width(96.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
            )
        }
    }
}
