package com.kumo.player.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.extractor.DefaultExtractorsFactory
import com.kumo.player.data.model.VideoItem

@OptIn(UnstableApi::class)
class KumoPlayerController(context: Context) {

    private val renderersFactory = DefaultRenderersFactory(context.applicationContext)
        .setEnableDecoderFallback(true)

    private val mediaSourceFactory = DefaultMediaSourceFactory(
        context.applicationContext,
        DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true)
    )

    private val loadControl = DefaultLoadControl.Builder()
        .setBufferDurationsMs(
            MIN_BUFFER_MS,
            MAX_BUFFER_MS,
            BUFFER_FOR_PLAYBACK_MS,
            BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS
        )
        .setBackBuffer(BACK_BUFFER_DURATION_MS, true)
        .setPrioritizeTimeOverSizeThresholds(true)
        .build()

    val exoPlayer: ExoPlayer = ExoPlayer.Builder(context.applicationContext, renderersFactory)
        .setMediaSourceFactory(mediaSourceFactory)
        .setLoadControl(loadControl)
        .setSeekParameters(SeekParameters.EXACT)
        .setSeekBackIncrementMs(SEEK_INCREMENT_MS)
        .setSeekForwardIncrementMs(SEEK_INCREMENT_MS)
        .setHandleAudioBecomingNoisy(true)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(C.USAGE_MEDIA)
                .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                .build(),
            true
        )
        .build()

    private var currentVideos: List<VideoItem> = emptyList()
    private val subtitlesByVideoId = mutableMapOf<Long, SubtitleTrackInfo>()

    fun addListener(listener: Player.Listener) {
        exoPlayer.addListener(listener)
    }

    fun removeListener(listener: Player.Listener) {
        exoPlayer.removeListener(listener)
    }

    fun setPlaylist(
        videos: List<VideoItem>,
        startIndex: Int,
        initialSubtitles: Map<Long, SubtitleTrackInfo>,
        repeatModeState: RepeatModeState,
        shuffleEnabled: Boolean,
        playbackSpeed: Float,
        subtitlesEnabled: Boolean
    ) {
        currentVideos = videos
        subtitlesByVideoId.clear()
        subtitlesByVideoId.putAll(initialSubtitles)

        val mediaItems = videos.map { video ->
            buildMediaItem(video, subtitlesByVideoId[video.id])
        }

        val safeIndex = startIndex.coerceIn(0, (mediaItems.size - 1).coerceAtLeast(0))
        if (exoPlayer.playerError != null) {
            exoPlayer.stop()
        }
        exoPlayer.setMediaItems(mediaItems, safeIndex, 0L)
        if (shuffleEnabled) {
            applyFreshShuffleOrder(mediaItems.size, safeIndex)
        }
        exoPlayer.shuffleModeEnabled = shuffleEnabled
        applyRepeatMode(repeatModeState)
        setPlaybackSpeed(playbackSpeed)
        setSubtitlesEnabled(subtitlesEnabled)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    fun attachSubtitleToCurrentVideo(
        subtitle: SubtitleTrackInfo,
        enableSubtitles: Boolean = true
    ): Boolean {
        val currentIndex = exoPlayer.currentMediaItemIndex
        val video = currentVideos.getOrNull(currentIndex) ?: return false
        subtitlesByVideoId[video.id] = subtitle

        val positionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
        val shouldPlay = exoPlayer.playWhenReady
        val updatedItem = buildMediaItem(video, subtitle)

        exoPlayer.replaceMediaItem(currentIndex, updatedItem)
        exoPlayer.seekTo(currentIndex, positionMs)
        exoPlayer.playWhenReady = shouldPlay
        setSubtitlesEnabled(enableSubtitles)
        return true
    }

    fun setSubtitlesEnabled(enabled: Boolean) {
        val updatedParams = exoPlayer.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !enabled)
            .build()
        exoPlayer.trackSelectionParameters = updatedParams
    }

    fun applyRepeatMode(state: RepeatModeState) {
        when (state) {
            RepeatModeState.OFF -> {
                exoPlayer.repeatMode = Player.REPEAT_MODE_OFF
                exoPlayer.pauseAtEndOfMediaItems = true
            }
            RepeatModeState.ALL -> {
                exoPlayer.repeatMode = Player.REPEAT_MODE_ALL
                exoPlayer.pauseAtEndOfMediaItems = false
            }
            RepeatModeState.ONE -> {
                exoPlayer.repeatMode = Player.REPEAT_MODE_ONE
                exoPlayer.pauseAtEndOfMediaItems = false
            }
        }
    }

    fun setShuffleEnabled(enabled: Boolean) {
        if (enabled) {
            applyFreshShuffleOrder(currentVideos.size, exoPlayer.currentMediaItemIndex)
        }
        exoPlayer.shuffleModeEnabled = enabled
    }

    private fun applyFreshShuffleOrder(
        itemCount: Int,
        anchorIndex: Int,
        seed: Long = System.nanoTime()
    ) {
        if (itemCount > 1) {
            val indices = PlaybackUtils.buildAnchoredShuffleIndices(
                itemCount = itemCount,
                currentIndex = anchorIndex,
                seed = seed
            )
            exoPlayer.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(indices, seed))
        }
    }

    fun setPlaybackSpeed(speed: Float) {
        exoPlayer.playbackParameters = PlaybackParameters(speed)
    }

    fun togglePlayPause() {
        if (exoPlayer.playbackState == Player.STATE_IDLE) {
            exoPlayer.prepare()
            exoPlayer.playWhenReady = true
            exoPlayer.play()
        } else if (exoPlayer.playbackState == Player.STATE_ENDED) {
            exoPlayer.seekTo(0L)
            exoPlayer.playWhenReady = true
            exoPlayer.play()
        } else if (exoPlayer.isPlaying) {
            exoPlayer.pause()
        } else {
            exoPlayer.play()
        }
    }

    fun retryCurrentVideo(): Boolean {
        if (currentVideos.isEmpty()) return false
        val index = exoPlayer.currentMediaItemIndex.coerceIn(0, currentVideos.lastIndex)
        val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
        exoPlayer.stop()
        exoPlayer.prepare()
        exoPlayer.seekTo(index, pos)
        exoPlayer.playWhenReady = true
        return true
    }

    fun play() {
        exoPlayer.play()
    }

    fun pause() {
        exoPlayer.pause()
    }

    fun seekTo(positionMs: Long) {
        exoPlayer.seekTo(positionMs.coerceAtLeast(0L))
    }

    fun setFastSeekMode(enabled: Boolean) {
        exoPlayer.setSeekParameters(
            if (enabled) SeekParameters.CLOSEST_SYNC else SeekParameters.EXACT
        )
    }

    fun seekForward10s() {
        exoPlayer.seekForward()
    }

    fun seekBackward10s() {
        exoPlayer.seekBack()
    }

    fun next(): Boolean {
        return if (exoPlayer.hasNextMediaItem()) {
            exoPlayer.seekToNextMediaItem()
            if (exoPlayer.playbackState == Player.STATE_IDLE) {
                exoPlayer.prepare()
            }
            exoPlayer.playWhenReady = true
            true
        } else {
            false
        }
    }

    fun previous(): Boolean {
        val handled = if (exoPlayer.currentPosition > RESTART_THRESHOLD_MS && !exoPlayer.hasPreviousMediaItem()) {
            exoPlayer.seekTo(0L)
            true
        } else if (exoPlayer.hasPreviousMediaItem()) {
            exoPlayer.seekToPreviousMediaItem()
            true
        } else {
            exoPlayer.seekTo(0L)
            true
        }
        if (exoPlayer.playbackState == Player.STATE_IDLE) {
            exoPlayer.prepare()
        }
        exoPlayer.playWhenReady = true
        return handled
    }

    fun subtitleForVideo(videoId: Long): SubtitleTrackInfo? = subtitlesByVideoId[videoId]

    fun release() {
        exoPlayer.release()
    }

    private fun buildMediaItem(
        video: VideoItem,
        subtitle: SubtitleTrackInfo?
    ): MediaItem {
        val builder = MediaItem.Builder()
            .setMediaId(video.id.toString())
            .setUri(video.contentUri)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(video.title)
                    .build()
            )

        if (subtitle?.uri != null) {
            val subtitleConfig = MediaItem.SubtitleConfiguration.Builder(subtitle.uri)
                .setMimeType(subtitle.mimeType)
                .setLabel(subtitle.label)
                .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
                .build()
            builder.setSubtitleConfigurations(listOf(subtitleConfig))
        }

        return builder.build()
    }

    companion object {
        const val SEEK_INCREMENT_MS = 10_000L
        private const val RESTART_THRESHOLD_MS = 3_000L
        private const val MIN_BUFFER_MS = 15_000
        private const val MAX_BUFFER_MS = 30_000
        private const val BUFFER_FOR_PLAYBACK_MS = 250
        private const val BUFFER_FOR_PLAYBACK_AFTER_REBUFFER_MS = 500
        private const val BACK_BUFFER_DURATION_MS = 5_000
    }
}
