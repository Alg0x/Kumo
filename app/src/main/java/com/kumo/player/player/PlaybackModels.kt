package com.kumo.player.player

import android.net.Uri
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import com.kumo.player.data.model.VideoFolder
import com.kumo.player.data.model.VideoItem
import java.util.Locale
import kotlin.math.abs
import kotlin.random.Random

enum class RepeatModeState(val label: String) {
    OFF("Sin repetición"),
    ALL("Repetir todo"),
    ONE("Repetir actual");

    fun next(): RepeatModeState = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }
}

enum class OrientationMode(val label: String) {
    AUTO("Auto"),
    PORTRAIT("Vertical"),
    LANDSCAPE("Horizontal");

    fun next(): OrientationMode = when (this) {
        AUTO -> PORTRAIT
        PORTRAIT -> LANDSCAPE
        LANDSCAPE -> AUTO
    }
}

enum class GestureFeedbackType {
    BRIGHTNESS,
    VOLUME,
    SEEK_BACKWARD,
    SEEK_FORWARD
}

data class GestureFeedback(
    val type: GestureFeedbackType,
    val label: String,
    val progress: Float? = null,
    val id: Long = System.nanoTime()
)

data class SubtitleTrackInfo(
    val uri: Uri? = null,
    val label: String,
    val mimeType: String,
    val isAutoDetected: Boolean
)

data class PlayerUiState(
    val playlist: List<VideoItem> = emptyList(),
    val currentIndex: Int = 0,
    val currentVideo: VideoItem? = null,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val currentPositionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val isShuffleEnabled: Boolean = false,
    val repeatMode: RepeatModeState = RepeatModeState.OFF,
    val subtitlesEnabled: Boolean = true,
    val activeSubtitle: SubtitleTrackInfo? = null,
    val isHudVisible: Boolean = true,
    val isLocked: Boolean = false,
    val isUnlockButtonVisible: Boolean = false,
    val orientationMode: OrientationMode = OrientationMode.AUTO,
    val isHoldSpeedActive: Boolean = false,
    val errorMessage: String? = null
)

data class HoldSpeedTransition(
    val isActive: Boolean,
    val speedBeforeHold: Float? = null,
    val targetSpeed: Float? = null
)

object HoldSpeedUtils {
    const val HOLD_TARGET_SPEED = 2.0f

    fun startHold(
        currentSpeed: Float,
        isPlaying: Boolean,
        isLocked: Boolean
    ): HoldSpeedTransition {
        if (!isPlaying || isLocked || currentSpeed >= HOLD_TARGET_SPEED) {
            return HoldSpeedTransition(isActive = false)
        }
        return HoldSpeedTransition(
            isActive = true,
            speedBeforeHold = currentSpeed,
            targetSpeed = HOLD_TARGET_SPEED
        )
    }

    fun endHold(speedBeforeHold: Float?): Float? = speedBeforeHold
}

data class PositionResolution(
    val displayedPositionMs: Long,
    val shouldClearPendingSeek: Boolean
)

object PipUtils {
    private const val MIN_ASPECT_NUM = 100
    private const val MIN_ASPECT_DEN = 239
    private const val MAX_ASPECT_NUM = 239
    private const val MAX_ASPECT_DEN = 100

    fun computePipAspectRatio(width: Int, height: Int): Pair<Int, Int> {
        if (width <= 0 || height <= 0) return 16 to 9
        val ratio = width.toDouble() / height.toDouble()
        val minRatio = MIN_ASPECT_NUM.toDouble() / MIN_ASPECT_DEN.toDouble()
        val maxRatio = MAX_ASPECT_NUM.toDouble() / MAX_ASPECT_DEN.toDouble()
        return when {
            ratio < minRatio -> MIN_ASPECT_NUM to MIN_ASPECT_DEN
            ratio > maxRatio -> MAX_ASPECT_NUM to MAX_ASPECT_DEN
            else -> {
                val divisor = gcd(width, height)
                (width / divisor) to (height / divisor)
            }
        }
    }

    fun isPipEligible(
        isPlayerRoute: Boolean,
        isSecureMode: Boolean,
        isPlaying: Boolean
    ): Boolean = isPlayerRoute && !isSecureMode && isPlaying

    private tailrec fun gcd(a: Int, b: Int): Int = if (b == 0) a else gcd(b, a % b)
}

object PlaybackUtils {

    val SUPPORTED_SPEEDS: List<Float> = listOf(0.5f, 1.0f, 1.25f, 1.5f, 2.0f)
    const val PENDING_SEEK_CONVERGENCE_TOLERANCE_MS = 1_500L
    const val PENDING_SEEK_TIMEOUT_MS = 750L
    const val LIVE_SCRUB_THROTTLE_MS = 100L
    const val LIVE_SCRUB_MIN_DELTA_MS = 250L
    const val LIVE_SCRUB_END_MARGIN_MS = 500L

    fun clampLiveScrubPosition(targetMs: Long, durationMs: Long): Long {
        if (durationMs <= 0L) return 0L
        val maxLiveMs = (durationMs - LIVE_SCRUB_END_MARGIN_MS).coerceAtLeast(0L)
        return targetMs.coerceIn(0L, maxLiveMs)
    }

    fun shouldEmitLiveSeek(
        nowElapsedMs: Long,
        lastEmitElapsedMs: Long,
        targetMs: Long,
        lastSeekTargetMs: Long
    ): Boolean {
        val elapsedEnough = lastEmitElapsedMs <= 0L ||
            (nowElapsedMs - lastEmitElapsedMs) >= LIVE_SCRUB_THROTTLE_MS
        val movedEnough = lastSeekTargetMs < 0L ||
            abs(targetMs - lastSeekTargetMs) >= LIVE_SCRUB_MIN_DELTA_MS
        return elapsedEnough && movedEnough
    }

    fun resolveDisplayedPositionMs(
        isUserScrubbing: Boolean,
        currentUiPositionMs: Long,
        playerPositionMs: Long,
        pendingSeekTargetMs: Long?,
        nowElapsedMs: Long,
        pendingSeekDeadlineMs: Long
    ): PositionResolution {
        val safeUiPos = currentUiPositionMs.coerceAtLeast(0L)
        val safePlayerPos = playerPositionMs.coerceAtLeast(0L)
        if (isUserScrubbing) {
            return PositionResolution(
                displayedPositionMs = safeUiPos,
                shouldClearPendingSeek = false
            )
        }
        if (pendingSeekTargetMs != null) {
            val safeTarget = pendingSeekTargetMs.coerceAtLeast(0L)
            val converged = abs(safePlayerPos - safeTarget) <= PENDING_SEEK_CONVERGENCE_TOLERANCE_MS
            val timedOut = nowElapsedMs >= pendingSeekDeadlineMs
            return if (!converged && !timedOut) {
                PositionResolution(
                    displayedPositionMs = safeTarget,
                    shouldClearPendingSeek = false
                )
            } else {
                PositionResolution(
                    displayedPositionMs = safePlayerPos,
                    shouldClearPendingSeek = true
                )
            }
        }
        return PositionResolution(
            displayedPositionMs = safePlayerPos,
            shouldClearPendingSeek = false
        )
    }

    fun isRecoverableDecoderError(errorCode: Int): Boolean {
        return when (errorCode) {
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED,
            PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSOR_INIT_FAILED,
            PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED,
            PlaybackException.ERROR_CODE_TIMEOUT -> true
            else -> false
        }
    }

    fun formatPlaybackErrorMessage(errorCode: Int, fallback: String?): String {
        return when (errorCode) {
            PlaybackException.ERROR_CODE_DECODER_INIT_FAILED,
            PlaybackException.ERROR_CODE_DECODING_FAILED ->
                "El dispositivo no pudo decodificar este video. Toca Reintentar o pasa al siguiente."
            PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND,
            PlaybackException.ERROR_CODE_IO_NO_PERMISSION ->
                "No se pudo leer el archivo del video."
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED,
            PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED ->
                "Formato de video no compatible o archivo dañado."
            else -> fallback?.takeIf { it.isNotBlank() }
                ?: "No se pudo reproducir el video. Toca Reintentar o pasa al siguiente."
        }
    }

    fun computeHorizontalSwipeSeekTarget(
        startPositionMs: Long,
        totalDragPx: Float,
        containerWidthPx: Float,
        durationMs: Long,
        maxSwipeSeekWindowMs: Long = 90_000L
    ): Long {
        if (durationMs <= 0L || containerWidthPx <= 0f) {
            return startPositionMs.coerceAtLeast(0L)
        }
        val effectiveWindow = minOf(maxSwipeSeekWindowMs, durationMs)
        val deltaMs = ((totalDragPx / containerWidthPx) * effectiveWindow).toLong()
        return (startPositionMs + deltaMs).coerceIn(0L, durationMs)
    }

    fun formatSwipeSeekLabel(deltaMs: Long, targetMs: Long): String {
        val sign = if (deltaMs >= 0L) "+" else "-"
        return "$sign${formatTime(abs(deltaMs))} → ${formatTime(targetMs)}"
    }

    fun formatTime(millis: Long): String {
        val safeMs = millis.coerceAtLeast(0L)
        val totalSeconds = safeMs / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }

    fun mimeTypeForSubtitleFileName(fileName: String): String? {
        val normalized = fileName.trim().lowercase(Locale.US)
        return when {
            normalized.endsWith(".srt") -> MimeTypes.APPLICATION_SUBRIP
            normalized.endsWith(".vtt") -> MimeTypes.TEXT_VTT
            else -> null
        }
    }

    fun clampBrightness(value: Float): Float = value.coerceIn(0.01f, 1.0f)

    fun buildShuffledPlaylist(
        videos: List<VideoItem>,
        seed: Long = System.nanoTime(),
        avoidFirstVideoId: Long? = null
    ): List<VideoItem> {
        if (videos.size <= 1) return videos
        val random = Random(seed)
        val shuffled = videos.shuffled(random).toMutableList()
        if (avoidFirstVideoId != null && shuffled.first().id == avoidFirstVideoId) {
            val swapIndex = random.nextInt(1, shuffled.size)
            val first = shuffled[0]
            shuffled[0] = shuffled[swapIndex]
            shuffled[swapIndex] = first
        }
        return shuffled
    }

    fun buildAnchoredShuffleIndices(
        itemCount: Int,
        currentIndex: Int,
        seed: Long = System.nanoTime()
    ): IntArray {
        if (itemCount <= 0) return IntArray(0)
        val safeCurrent = currentIndex.coerceIn(0, itemCount - 1)
        val rest = (0 until itemCount).filter { it != safeCurrent }.shuffled(Random(seed))
        return IntArray(itemCount).also { arr ->
            arr[0] = safeCurrent
            rest.forEachIndexed { i, v -> arr[i + 1] = v }
        }
    }

    fun groupVideosIntoFolders(videos: List<VideoItem>): List<VideoFolder> {
        return videos
            .groupBy { it.bucketId }
            .map { (bucketId, folderVideos) ->
                val sortedVideos = folderVideos.sortedBy { it.displayName.lowercase(Locale.US) }
                val folderName = sortedVideos.firstOrNull()?.bucketName ?: bucketId
                VideoFolder(
                    bucketId = bucketId,
                    name = folderName,
                    videos = sortedVideos,
                    totalDurationMs = sortedVideos.sumOf { it.durationMs }
                )
            }
            .sortedBy { it.name.lowercase(Locale.US) }
    }
}
