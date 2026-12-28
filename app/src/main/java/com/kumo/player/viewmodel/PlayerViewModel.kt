package com.kumo.player.viewmodel

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import com.kumo.player.data.model.VaultVideoItem
import com.kumo.player.data.model.VideoItem
import com.kumo.player.data.preferences.LibraryPreferences
import com.kumo.player.player.GestureFeedback
import com.kumo.player.player.GestureFeedbackType
import com.kumo.player.player.HoldSpeedUtils
import com.kumo.player.player.KumoPlayerController
import com.kumo.player.player.OrientationMode
import com.kumo.player.player.PlaybackUtils
import com.kumo.player.player.PlayerUiState
import com.kumo.player.player.RepeatModeState
import com.kumo.player.player.SubtitleResolver
import com.kumo.player.player.SubtitleTrackInfo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class PlayerViewModel(application: Application) : AndroidViewModel(application) {

    private val preferences = LibraryPreferences(application)
    private val controller = KumoPlayerController(application)
    val exoPlayer: Player
        get() = controller.exoPlayer

    private val _uiState = MutableStateFlow(
        PlayerUiState(orientationMode = preferences.getPlayerOrientationMode())
    )
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private val _gestureFeedback = MutableStateFlow<GestureFeedback?>(null)
    val gestureFeedback: StateFlow<GestureFeedback?> = _gestureFeedback.asStateFlow()

    private var hudAutoHideJob: Job? = null
    private var unlockAutoHideJob: Job? = null
    private var gestureAutoHideJob: Job? = null
    private var progressPollingJob: Job? = null
    private var subtitleLookupJob: Job? = null
    private val checkedSubtitleVideoIds = mutableSetOf<Long>()
    private val manualSubtitleVideoIds = mutableSetOf<Long>()
    private var isUserScrubbing = false
    private var latestScrubPositionMs: Long? = null
    private var lastLiveSeekElapsedMs: Long = 0L
    private var lastLiveSeekTargetMs: Long = -1L
    private var pendingSeekTargetMs: Long? = null
    private var pendingSeekDeadlineMs: Long = 0L
    private var isReleased = false
    private var loadedPlaylistKey: String? = null
    private var lastConsumedShuffleSessionKey: String? = null
    private var speedBeforeHold: Float? = null
    private var autoRetriedVideoId: Long? = null

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _uiState.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                startProgressPolling()
                scheduleHudAutoHide()
            } else {
                progressPollingJob?.cancel()
                hudAutoHideJob?.cancel()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            if (playbackState == Player.STATE_ENDED) {
                endHoldSpeed()
            } else if (playbackState == Player.STATE_READY) {
                autoRetriedVideoId = null
            }
            val isBuffering = playbackState == Player.STATE_BUFFERING
            val duration = controller.exoPlayer.duration.takeIf { it > 0L }
                ?: _uiState.value.currentVideo?.durationMs
                ?: 0L
            val resolvedPos = resolvePosition(
                playerPositionMs = controller.exoPlayer.currentPosition,
                currentUiPositionMs = _uiState.value.currentPositionMs
            )
            _uiState.update {
                it.copy(
                    isBuffering = isBuffering,
                    durationMs = duration,
                    currentPositionMs = resolvedPos,
                    errorMessage = if (playbackState == Player.STATE_READY) null else it.errorMessage
                )
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                loadedPlaylistKey = null
            }
            autoRetriedVideoId = null
            clearPendingSeek()
            controller.setFastSeekMode(false)
            isUserScrubbing = false
            latestScrubPositionMs = null
            lastLiveSeekElapsedMs = 0L
            lastLiveSeekTargetMs = -1L
            syncCurrentVideoFromPlayer()
            _uiState.update { it.copy(errorMessage = null) }
            _uiState.value.currentVideo?.let { video ->
                resolveSubtitleForCurrentVideoAsync(video)
            }
        }

        override fun onTracksChanged(tracks: Tracks) {
            syncCurrentVideoFromPlayer()
        }

        override fun onPlayerError(error: PlaybackException) {
            controller.setFastSeekMode(false)
            endHoldSpeed()
            clearPendingSeek()
            isUserScrubbing = false
            latestScrubPositionMs = null
            val currentVideoId = _uiState.value.currentVideo?.id
            if (currentVideoId != null &&
                PlaybackUtils.isRecoverableDecoderError(error.errorCode) &&
                autoRetriedVideoId != currentVideoId
            ) {
                autoRetriedVideoId = currentVideoId
                if (controller.retryCurrentVideo()) {
                    return
                }
            }
            _uiState.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    isHudVisible = true,
                    errorMessage = PlaybackUtils.formatPlaybackErrorMessage(
                        errorCode = error.errorCode,
                        fallback = error.localizedMessage
                    )
                )
            }
        }
    }

    init {
        controller.addListener(playerListener)
    }

    fun loadPlaylist(
        videos: List<VideoItem>,
        startIndex: Int,
        folderKey: String,
        forceShuffle: Boolean = false,
        sessionKey: String? = null
    ) {
        if (videos.isEmpty()) return
        val safeIndex = startIndex.coerceIn(0, videos.lastIndex)
        val shouldReshuffle = forceShuffle && (sessionKey == null || sessionKey != lastConsumedShuffleSessionKey)
        val effectiveVideos = if (shouldReshuffle) {
            lastConsumedShuffleSessionKey = sessionKey
            PlaybackUtils.buildShuffledPlaylist(
                videos = videos,
                seed = System.nanoTime(),
                avoidFirstVideoId = _uiState.value.currentVideo?.id
            )
        } else {
            videos
        }
        val effectiveStartIndex = if (shouldReshuffle) 0 else safeIndex
        val requestKey = "$folderKey:${effectiveVideos.size}:$effectiveStartIndex:${effectiveVideos[effectiveStartIndex].id}"
        val isSameActiveItem = !shouldReshuffle &&
            (loadedPlaylistKey == requestKey || (forceShuffle && sessionKey != null && sessionKey == lastConsumedShuffleSessionKey)) &&
            controller.exoPlayer.playbackState != Player.STATE_IDLE &&
            _uiState.value.currentVideo != null &&
            (if (forceShuffle) true else controller.exoPlayer.currentMediaItemIndex == effectiveStartIndex && _uiState.value.currentVideo?.id == effectiveVideos[effectiveStartIndex].id)
        if (isSameActiveItem) return
        loadedPlaylistKey = requestKey

        autoRetriedVideoId = null
        clearPendingSeek()
        controller.setFastSeekMode(false)
        isUserScrubbing = false
        latestScrubPositionMs = null
        lastLiveSeekElapsedMs = 0L
        lastLiveSeekTargetMs = -1L
        val initialVideo = effectiveVideos[effectiveStartIndex]
        val effectiveShuffle = if (shouldReshuffle || forceShuffle) true else _uiState.value.isShuffleEnabled
        _uiState.update {
            it.copy(
                playlist = effectiveVideos,
                currentIndex = effectiveStartIndex,
                currentVideo = initialVideo,
                currentPositionMs = 0L,
                durationMs = initialVideo.durationMs,
                isShuffleEnabled = effectiveShuffle,
                errorMessage = null,
                isHudVisible = true
            )
        }

        val currentState = _uiState.value
        controller.setPlaylist(
            videos = effectiveVideos,
            startIndex = effectiveStartIndex,
            initialSubtitles = emptyMap(),
            repeatModeState = currentState.repeatMode,
            shuffleEnabled = effectiveShuffle,
            playbackSpeed = currentState.playbackSpeed,
            subtitlesEnabled = currentState.subtitlesEnabled
        )
        scheduleHudAutoHide()
        resolveSubtitleForCurrentVideoAsync(initialVideo)
    }

    fun retryPlayback() {
        _uiState.update { it.copy(errorMessage = null) }
        controller.retryCurrentVideo()
    }

    fun togglePlayPause() {
        controller.togglePlayPause()
        onUserInteraction()
    }

    fun nextVideo() {
        if (controller.next()) {
            onUserInteraction()
        }
    }

    fun previousVideo() {
        if (controller.previous()) {
            onUserInteraction()
        }
    }

    fun onScrubStart() {
        if (!isUserScrubbing) {
            isUserScrubbing = true
            latestScrubPositionMs = null
            lastLiveSeekElapsedMs = 0L
            lastLiveSeekTargetMs = -1L
            clearPendingSeek()
            controller.setFastSeekMode(true)
        }
        hudAutoHideJob?.cancel()
    }

    fun onScrubChange(positionMs: Long) {
        val clamped = clampPositionToDuration(positionMs)
        latestScrubPositionMs = clamped
        _uiState.update { it.copy(currentPositionMs = clamped) }
        val now = SystemClock.elapsedRealtime()
        if (PlaybackUtils.shouldEmitLiveSeek(now, lastLiveSeekElapsedMs, clamped, lastLiveSeekTargetMs)) {
            lastLiveSeekElapsedMs = now
            lastLiveSeekTargetMs = clamped
            val safeLiveTarget = PlaybackUtils.clampLiveScrubPosition(clamped, _uiState.value.durationMs)
            controller.seekTo(safeLiveTarget)
        }
    }

    fun onScrubFinish(positionMs: Long) {
        finishScrub(positionMs = positionMs, showHudOnFinish = true)
    }

    fun onHorizontalSeekStart() {
        onScrubStart()
    }

    fun onHorizontalSeekChange(targetMs: Long, deltaMs: Long) {
        onScrubChange(targetMs)
        val duration = _uiState.value.durationMs
        val clampedTarget = clampPositionToDuration(targetMs)
        showGestureFeedback(
            type = if (deltaMs >= 0L) GestureFeedbackType.SEEK_FORWARD else GestureFeedbackType.SEEK_BACKWARD,
            label = PlaybackUtils.formatSwipeSeekLabel(deltaMs, clampedTarget),
            progress = if (duration > 0L) (clampedTarget.toFloat() / duration.toFloat()).coerceIn(0f, 1f) else null
        )
    }

    fun onHorizontalSeekFinish(targetMs: Long) {
        finishScrub(positionMs = targetMs, showHudOnFinish = false)
    }

    private fun finishScrub(positionMs: Long, showHudOnFinish: Boolean) {
        controller.setFastSeekMode(false)
        if (!isUserScrubbing && latestScrubPositionMs == null) {
            if (showHudOnFinish) {
                onUserInteraction()
            }
            return
        }
        val targetMs = clampPositionToDuration(latestScrubPositionMs ?: positionMs)
        latestScrubPositionMs = null
        lastLiveSeekElapsedMs = 0L
        lastLiveSeekTargetMs = -1L
        isUserScrubbing = false
        setPendingSeek(targetMs)
        controller.seekTo(targetMs)
        _uiState.update { it.copy(currentPositionMs = targetMs) }
        if (showHudOnFinish) {
            onUserInteraction()
        } else if (_uiState.value.isHudVisible) {
            scheduleHudAutoHide()
        }
    }

    fun seekBackward10s() {
        controller.seekBackward10s()
        val targetPos = controller.exoPlayer.currentPosition.coerceAtLeast(0L)
        setPendingSeek(targetPos)
        _uiState.update {
            it.copy(currentPositionMs = targetPos)
        }
        showGestureFeedback(
            type = GestureFeedbackType.SEEK_BACKWARD,
            label = "-10s"
        )
    }

    fun seekForward10s() {
        controller.seekForward10s()
        val targetPos = controller.exoPlayer.currentPosition.coerceAtLeast(0L)
        setPendingSeek(targetPos)
        _uiState.update {
            it.copy(currentPositionMs = targetPos)
        }
        showGestureFeedback(
            type = GestureFeedbackType.SEEK_FORWARD,
            label = "+10s"
        )
    }

    fun selectPlaybackSpeed(speed: Float) {
        endHoldSpeed()
        controller.setPlaybackSpeed(speed)
        _uiState.update { it.copy(playbackSpeed = speed) }
        onUserInteraction()
    }

    fun startHoldSpeed() {
        val state = _uiState.value
        if (state.isHoldSpeedActive) return
        val transition = HoldSpeedUtils.startHold(
            currentSpeed = state.playbackSpeed,
            isPlaying = state.isPlaying,
            isLocked = state.isLocked
        )
        if (!transition.isActive || transition.targetSpeed == null) return
        speedBeforeHold = transition.speedBeforeHold
        controller.setPlaybackSpeed(transition.targetSpeed)
        _uiState.update { it.copy(isHoldSpeedActive = true) }
    }

    fun endHoldSpeed() {
        val restoreSpeed = HoldSpeedUtils.endHold(speedBeforeHold)
        speedBeforeHold = null
        if (restoreSpeed != null) {
            controller.setPlaybackSpeed(restoreSpeed)
        }
        if (_uiState.value.isHoldSpeedActive) {
            _uiState.update { it.copy(isHoldSpeedActive = false) }
        }
    }

    fun cyclePlaybackSpeed() {
        val speeds = PlaybackUtils.SUPPORTED_SPEEDS
        val currentIdx = speeds.indexOf(_uiState.value.playbackSpeed)
        val nextSpeed = speeds[(currentIdx + 1) % speeds.size]
        selectPlaybackSpeed(nextSpeed)
    }

    fun toggleShuffle() {
        val nextShuffle = !_uiState.value.isShuffleEnabled
        controller.setShuffleEnabled(nextShuffle)
        _uiState.update { it.copy(isShuffleEnabled = nextShuffle) }
        onUserInteraction()
    }

    fun cycleRepeatMode() {
        val nextRepeat = _uiState.value.repeatMode.next()
        controller.applyRepeatMode(nextRepeat)
        _uiState.update { it.copy(repeatMode = nextRepeat) }
        onUserInteraction()
    }

    fun toggleSubtitlesEnabled() {
        val nextEnabled = !_uiState.value.subtitlesEnabled
        controller.setSubtitlesEnabled(nextEnabled)
        _uiState.update { it.copy(subtitlesEnabled = nextEnabled) }
        onUserInteraction()
    }

    fun loadExternalSubtitle(uri: Uri): Boolean {
        val context = getApplication<Application>()
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        }
        val displayName = SubtitleResolver.resolveDisplayName(context, uri)
        val mimeType = SubtitleResolver.resolveSubtitleMimeType(context, uri, displayName)
            ?: return false

        val subtitle = SubtitleTrackInfo(
            uri = uri,
            label = displayName,
            mimeType = mimeType,
            isAutoDetected = false
        )
        val currentVideoId = _uiState.value.currentVideo?.id
        val attached = controller.attachSubtitleToCurrentVideo(
            subtitle = subtitle,
            enableSubtitles = true
        )
        if (attached) {
            if (currentVideoId != null) {
                manualSubtitleVideoIds.add(currentVideoId)
            }
            _uiState.update {
                it.copy(
                    subtitlesEnabled = true,
                    activeSubtitle = subtitle
                )
            }
            onUserInteraction()
        }
        return attached
    }

    fun toggleHudVisibility() {
        if (_uiState.value.isLocked) {
            showUnlockButtonTemporarily()
            return
        }
        val nextVisible = !_uiState.value.isHudVisible
        _uiState.update { it.copy(isHudVisible = nextVisible) }
        if (nextVisible) {
            scheduleHudAutoHide()
        } else {
            hudAutoHideJob?.cancel()
        }
    }

    fun onUserInteraction() {
        if (_uiState.value.isLocked) {
            showUnlockButtonTemporarily()
            return
        }
        _uiState.update { it.copy(isHudVisible = true) }
        scheduleHudAutoHide()
    }

    fun lockScreen() {
        endHoldSpeed()
        hudAutoHideJob?.cancel()
        _uiState.update {
            it.copy(
                isLocked = true,
                isHudVisible = false,
                isUnlockButtonVisible = true
            )
        }
        scheduleUnlockButtonAutoHide()
    }

    fun unlockScreen() {
        unlockAutoHideJob?.cancel()
        _uiState.update {
            it.copy(
                isLocked = false,
                isUnlockButtonVisible = false,
                isHudVisible = true
            )
        }
        scheduleHudAutoHide()
    }

    fun toggleOrientation() {
        val nextMode = _uiState.value.orientationMode.next()
        preferences.setPlayerOrientationMode(nextMode)
        _uiState.update { it.copy(orientationMode = nextMode) }
        onUserInteraction()
    }

    fun showBrightnessFeedback(fraction: Float) {
        val percent = (fraction * 100f).toInt().coerceIn(1, 100)
        showGestureFeedback(
            type = GestureFeedbackType.BRIGHTNESS,
            label = "$percent%",
            progress = fraction
        )
    }

    fun showVolumeFeedback(fraction: Float) {
        val percent = (fraction * 100f).toInt().coerceIn(0, 100)
        showGestureFeedback(
            type = GestureFeedbackType.VOLUME,
            label = "$percent%",
            progress = fraction
        )
    }

    fun onHostPause() {
        controller.setFastSeekMode(false)
        isUserScrubbing = false
        latestScrubPositionMs = null
        lastLiveSeekElapsedMs = 0L
        lastLiveSeekTargetMs = -1L
        endHoldSpeed()
        controller.pause()
    }

    fun onEnterPipMode() {
        controller.setFastSeekMode(false)
        isUserScrubbing = false
        latestScrubPositionMs = null
        lastLiveSeekElapsedMs = 0L
        lastLiveSeekTargetMs = -1L
        endHoldSpeed()
    }

    fun stopAndDismiss() {
        controller.setFastSeekMode(false)
        hudAutoHideJob?.cancel()
        unlockAutoHideJob?.cancel()
        gestureAutoHideJob?.cancel()
        progressPollingJob?.cancel()
        subtitleLookupJob?.cancel()
        endHoldSpeed()
        isUserScrubbing = false
        latestScrubPositionMs = null
        lastLiveSeekElapsedMs = 0L
        lastLiveSeekTargetMs = -1L
        clearPendingSeek()
        loadedPlaylistKey = null
        lastConsumedShuffleSessionKey = null
        autoRetriedVideoId = null
        controller.exoPlayer.stop()
        controller.exoPlayer.clearMediaItems()
        _uiState.update { state ->
            PlayerUiState(
                repeatMode = state.repeatMode,
                isShuffleEnabled = state.isShuffleEnabled,
                playbackSpeed = state.playbackSpeed,
                subtitlesEnabled = state.subtitlesEnabled,
                orientationMode = state.orientationMode
            )
        }
    }

    fun validateActiveVideoExists(allVideos: List<VideoItem>) {
        val activeId = _uiState.value.currentVideo?.id ?: return
        if (allVideos.none { it.id == activeId }) {
            stopAndDismiss()
        }
    }

    fun releasePlayer() {
        if (isReleased) return
        endHoldSpeed()
        clearPendingSeek()
        isUserScrubbing = false
        latestScrubPositionMs = null
        lastLiveSeekElapsedMs = 0L
        lastLiveSeekTargetMs = -1L
        isReleased = true
        lastConsumedShuffleSessionKey = null
        hudAutoHideJob?.cancel()
        unlockAutoHideJob?.cancel()
        gestureAutoHideJob?.cancel()
        progressPollingJob?.cancel()
        subtitleLookupJob?.cancel()
        controller.removeListener(playerListener)
        controller.release()
    }

    private fun resolveSubtitleForCurrentVideoAsync(video: VideoItem) {
        subtitleLookupJob?.cancel()
        if (video.id in checkedSubtitleVideoIds ||
            video.id in manualSubtitleVideoIds ||
            video.bucketId == VaultVideoItem.VAULT_BUCKET_ID ||
            !video.contentUri.scheme.equals("content", ignoreCase = true)
        ) {
            return
        }
        val appContext = getApplication<Application>()
        subtitleLookupJob = viewModelScope.launch {
            val subtitle = withContext(Dispatchers.IO) {
                SubtitleResolver.findMatchingSubtitle(appContext, video)
            }
            checkedSubtitleVideoIds.add(video.id)
            if (subtitle == null) return@launch

            if (isReleased) return@launch
            val state = _uiState.value
            if (state.currentVideo?.id != video.id) return@launch
            if (video.id in manualSubtitleVideoIds) return@launch

            val attached = controller.attachSubtitleToCurrentVideo(
                subtitle = subtitle,
                enableSubtitles = state.subtitlesEnabled
            )
            if (attached) {
                _uiState.update { it.copy(activeSubtitle = subtitle) }
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        releasePlayer()
    }

    private fun syncCurrentVideoFromPlayer() {
        val index = controller.exoPlayer.currentMediaItemIndex
        val playlist = _uiState.value.playlist
        val video = playlist.getOrNull(index)
        val duration = controller.exoPlayer.duration.takeIf { it > 0L }
            ?: video?.durationMs
            ?: 0L
        val resolvedPos = resolvePosition(
            playerPositionMs = controller.exoPlayer.currentPosition,
            currentUiPositionMs = _uiState.value.currentPositionMs
        )

        _uiState.update {
            it.copy(
                currentIndex = index,
                currentVideo = video,
                durationMs = duration,
                currentPositionMs = resolvedPos,
                activeSubtitle = video?.let { v -> controller.subtitleForVideo(v.id) }
            )
        }
    }

    private fun startProgressPolling() {
        progressPollingJob?.cancel()
        progressPollingJob = viewModelScope.launch {
            while (isActive) {
                if (!isUserScrubbing) {
                    val resolvedPos = resolvePosition(
                        playerPositionMs = controller.exoPlayer.currentPosition,
                        currentUiPositionMs = _uiState.value.currentPositionMs
                    )
                    val dur = controller.exoPlayer.duration.takeIf { it > 0L }
                        ?: _uiState.value.durationMs
                    _uiState.update {
                        it.copy(
                            currentPositionMs = resolvedPos,
                            durationMs = dur
                        )
                    }
                }
                delay(PROGRESS_POLL_INTERVAL_MS)
            }
        }
    }

    private fun clampPositionToDuration(positionMs: Long): Long {
        val effectiveDuration = _uiState.value.durationMs.coerceAtLeast(0L)
        return if (effectiveDuration > 0L) {
            positionMs.coerceIn(0L, effectiveDuration)
        } else {
            positionMs.coerceAtLeast(0L)
        }
    }

    private fun setPendingSeek(targetMs: Long) {
        pendingSeekTargetMs = targetMs.coerceAtLeast(0L)
        pendingSeekDeadlineMs = SystemClock.elapsedRealtime() + PlaybackUtils.PENDING_SEEK_TIMEOUT_MS
    }

    private fun clearPendingSeek() {
        pendingSeekTargetMs = null
        pendingSeekDeadlineMs = 0L
    }

    private fun resolvePosition(
        playerPositionMs: Long,
        currentUiPositionMs: Long
    ): Long {
        val resolution = PlaybackUtils.resolveDisplayedPositionMs(
            isUserScrubbing = isUserScrubbing,
            currentUiPositionMs = currentUiPositionMs,
            playerPositionMs = playerPositionMs,
            pendingSeekTargetMs = pendingSeekTargetMs,
            nowElapsedMs = SystemClock.elapsedRealtime(),
            pendingSeekDeadlineMs = pendingSeekDeadlineMs
        )
        if (resolution.shouldClearPendingSeek) {
            clearPendingSeek()
        }
        return resolution.displayedPositionMs
    }

    private fun scheduleHudAutoHide() {
        hudAutoHideJob?.cancel()
        if (!_uiState.value.isPlaying || isUserScrubbing || _uiState.value.isLocked) return
        hudAutoHideJob = viewModelScope.launch {
            delay(HUD_AUTO_HIDE_MS)
            if (_uiState.value.isPlaying && !isUserScrubbing && !_uiState.value.isLocked) {
                _uiState.update { it.copy(isHudVisible = false) }
            }
        }
    }

    private fun showUnlockButtonTemporarily() {
        _uiState.update { it.copy(isUnlockButtonVisible = true) }
        scheduleUnlockButtonAutoHide()
    }

    private fun scheduleUnlockButtonAutoHide() {
        unlockAutoHideJob?.cancel()
        unlockAutoHideJob = viewModelScope.launch {
            delay(HUD_AUTO_HIDE_MS)
            if (_uiState.value.isLocked) {
                _uiState.update { it.copy(isUnlockButtonVisible = false) }
            }
        }
    }

    private fun showGestureFeedback(
        type: GestureFeedbackType,
        label: String,
        progress: Float? = null
    ) {
        _gestureFeedback.value = GestureFeedback(
            type = type,
            label = label,
            progress = progress
        )
        gestureAutoHideJob?.cancel()
        gestureAutoHideJob = viewModelScope.launch {
            delay(GESTURE_FEEDBACK_DURATION_MS)
            _gestureFeedback.value = null
        }
    }

    companion object {
        private const val HUD_AUTO_HIDE_MS = 3_000L
        private const val GESTURE_FEEDBACK_DURATION_MS = 850L
        private const val PROGRESS_POLL_INTERVAL_MS = 250L
    }
}
