package com.kumo.player.ui.player

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import com.kumo.player.player.PlaybackUtils
import com.kumo.player.ui.theme.DarkSurfaceVariant
import com.kumo.player.ui.theme.KumoHudScrim
import com.kumo.player.ui.theme.KumoPlayerAccent
import com.kumo.player.ui.theme.KumoPlayerTextPrimary
import kotlin.math.roundToInt

@Composable
fun KumoSeekBar(
    positionMs: Long,
    durationMs: Long,
    onScrubStart: () -> Unit,
    onScrubChange: (Long) -> Unit,
    onScrubFinish: (Long) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    activeTrackColor: Color = KumoPlayerAccent,
    inactiveTrackColor: Color = DarkSurfaceVariant,
    thumbColor: Color = KumoPlayerAccent,
    showFloatingTimePill: Boolean = !compact
) {
    val safeDuration = durationMs.coerceAtLeast(1L)
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current

    var isDragging by remember { mutableStateOf(false) }
    var localPositionMs by remember { mutableLongStateOf(0L) }
    var barWidthPx by remember { mutableIntStateOf(0) }
    var pillWidthPx by remember { mutableIntStateOf(0) }
    var pillHeightPx by remember { mutableIntStateOf(0) }

    val currentSafeDuration by rememberUpdatedState(safeDuration)
    val currentOnScrubStart by rememberUpdatedState(onScrubStart)
    val currentOnScrubChange by rememberUpdatedState(onScrubChange)
    val currentOnScrubFinish by rememberUpdatedState(onScrubFinish)

    val displayedMs = if (isDragging) {
        localPositionMs.coerceIn(0L, safeDuration)
    } else {
        positionMs.coerceIn(0L, safeDuration)
    }
    val fraction = (displayedMs.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)

    val trackHeight by animateDpAsState(
        targetValue = when {
            compact && isDragging -> 5.dp
            compact -> 3.dp
            isDragging -> 7.dp
            else -> 4.dp
        },
        animationSpec = tween(durationMillis = 120),
        label = "kumo_seek_track_height"
    )
    val thumbSize by animateDpAsState(
        targetValue = when {
            compact && isDragging -> 15.dp
            compact -> 10.dp
            isDragging -> 20.dp
            else -> 14.dp
        },
        animationSpec = tween(durationMillis = 120),
        label = "kumo_seek_thumb_size"
    )
    val haloSize = if (compact) 22.dp else 28.dp
    val hitboxHeight = if (compact) 34.dp else 44.dp

    val thumbSizePx = with(density) { thumbSize.roundToPx() }
    val haloSizePx = with(density) { haloSize.roundToPx() }
    val pillGapPx = with(density) { 8.dp.roundToPx() }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(hitboxHeight)
            .onSizeChanged { barWidthPx = it.width }
            .pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val durationSnapshot = currentSafeDuration
                    val widthPx = size.width.toFloat().coerceAtLeast(1f)

                    fun xToMs(x: Float): Long {
                        val f = (x / widthPx).coerceIn(0f, 1f)
                        return (f * durationSnapshot).toLong().coerceIn(0L, durationSnapshot)
                    }

                    var lastTargetMs = xToMs(down.position.x)
                    isDragging = true
                    localPositionMs = lastTargetMs
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    currentOnScrubStart()
                    currentOnScrubChange(lastTargetMs)
                    down.consume()

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val activeChange = event.changes.firstOrNull { it.id == down.id }
                                ?: event.changes.firstOrNull()
                            if (activeChange == null || !activeChange.pressed) {
                                activeChange?.consume()
                                break
                            }
                            val nextTargetMs = xToMs(activeChange.position.x)
                            lastTargetMs = nextTargetMs
                            localPositionMs = nextTargetMs
                            currentOnScrubChange(nextTargetMs)
                            activeChange.consume()
                        }
                    } finally {
                        isDragging = false
                        currentOnScrubFinish(lastTargetMs)
                    }
                }
            },
        contentAlignment = Alignment.CenterStart
    ) {
        // Inactive track
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(trackHeight)
                .clip(CircleShape)
                .background(inactiveTrackColor)
        )

        // Active track
        Box(
            modifier = Modifier
                .fillMaxWidth(fraction)
                .height(trackHeight)
                .clip(CircleShape)
                .background(activeTrackColor)
        )

        // Thumb + dragging halo
        if (barWidthPx > 0) {
            val thumbCenterX = (fraction * barWidthPx).roundToInt()
            if (isDragging) {
                val haloOffsetX = (thumbCenterX - haloSizePx / 2)
                    .coerceIn(0, (barWidthPx - haloSizePx).coerceAtLeast(0))
                Box(
                    modifier = Modifier
                        .offset { IntOffset(haloOffsetX, 0) }
                        .size(haloSize)
                        .clip(CircleShape)
                        .background(thumbColor.copy(alpha = 0.25f))
                )
            }

            val thumbOffsetX = (thumbCenterX - thumbSizePx / 2)
                .coerceIn(0, (barWidthPx - thumbSizePx).coerceAtLeast(0))
            Box(
                modifier = Modifier
                    .offset { IntOffset(thumbOffsetX, 0) }
                    .size(thumbSize)
                    .clip(CircleShape)
                    .background(thumbColor)
            )

            if (showFloatingTimePill && isDragging) {
                val pillX = (thumbCenterX - pillWidthPx / 2)
                    .coerceIn(0, (barWidthPx - pillWidthPx).coerceAtLeast(0))
                val pillY = -(pillHeightPx + pillGapPx)
                Popup(
                    alignment = Alignment.TopStart,
                    offset = IntOffset(pillX, pillY),
                    properties = PopupProperties(
                        focusable = false,
                        clippingEnabled = false
                    )
                ) {
                    Box(
                        modifier = Modifier
                            .graphicsLayer {
                                alpha = if (pillWidthPx > 0 && pillHeightPx > 0) 1f else 0f
                            }
                            .onSizeChanged {
                                pillWidthPx = it.width
                                pillHeightPx = it.height
                            }
                            .clip(CircleShape)
                            .background(KumoHudScrim)
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = PlaybackUtils.formatTime(displayedMs),
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = KumoPlayerTextPrimary
                        )
                    }
                }
            }
        }
    }
}
