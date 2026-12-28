package com.kumo.player

import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import com.kumo.player.data.model.VideoItem
import com.kumo.player.player.HoldSpeedUtils
import com.kumo.player.player.OrientationMode
import com.kumo.player.player.PipUtils
import com.kumo.player.player.PlaybackUtils
import com.kumo.player.player.RepeatModeState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaybackUtilsTest {

    @Test
    fun formatTime_formatsMinutesAndHoursCorrectly() {
        assertEquals("00:00", PlaybackUtils.formatTime(0L))
        assertEquals("00:09", PlaybackUtils.formatTime(9_000L))
        assertEquals("01:05", PlaybackUtils.formatTime(65_000L))
        assertEquals("1:01:01", PlaybackUtils.formatTime(3_661_000L))
        assertEquals("00:00", PlaybackUtils.formatTime(-500L))
    }

    @Test
    fun formatFileSize_formatsUnitsCorrectly() {
        assertEquals("0 B", PlaybackUtils.formatFileSize(0L))
        assertEquals("512 B", PlaybackUtils.formatFileSize(512L))
        assertEquals("2 KB", PlaybackUtils.formatFileSize(2048L))
        assertEquals("1.5 MB", PlaybackUtils.formatFileSize(1_572_864L))
    }

    @Test
    fun repeatModeState_cyclesThroughAllThreeStates() {
        assertEquals(RepeatModeState.ALL, RepeatModeState.OFF.next())
        assertEquals(RepeatModeState.ONE, RepeatModeState.ALL.next())
        assertEquals(RepeatModeState.OFF, RepeatModeState.ONE.next())
    }

    @Test
    fun mimeTypeForSubtitleFileName_detectsSrtAndVtt() {
        assertEquals(
            MimeTypes.APPLICATION_SUBRIP,
            PlaybackUtils.mimeTypeForSubtitleFileName("movie.SRT")
        )
        assertEquals(
            MimeTypes.TEXT_VTT,
            PlaybackUtils.mimeTypeForSubtitleFileName("episode_01.vtt")
        )
        assertNull(PlaybackUtils.mimeTypeForSubtitleFileName("notes.txt"))
    }

    @Test
    fun clampBrightness_staysWithinValidWindowRange() {
        assertEquals(0.01f, PlaybackUtils.clampBrightness(-0.5f), 0.0001f)
        assertEquals(0.55f, PlaybackUtils.clampBrightness(0.55f), 0.0001f)
        assertEquals(1.0f, PlaybackUtils.clampBrightness(1.8f), 0.0001f)
    }

    @Test
    fun groupVideosIntoFolders_groupsAndSortsAlphabetically() {
        val v1 = VideoItem(
            id = 1L,
            title = "zeta",
            displayName = "zeta.mp4",
            contentUriString = "content://media/external/video/media/1",
            durationMs = 10_000L,
            width = 1920,
            height = 1080,
            sizeBytes = 1000L,
            bucketId = "b2",
            bucketName = "Movies",
            relativePath = "Movies/",
            dataPath = null,
            dateModified = 1L
        )
        val v2 = v1.copy(
            id = 2L,
            title = "alpha",
            displayName = "alpha.mp4",
            contentUriString = "content://media/external/video/media/2",
            durationMs = 20_000L
        )
        val v3 = v1.copy(
            id = 3L,
            title = "clip",
            displayName = "clip.mp4",
            contentUriString = "content://media/external/video/media/3",
            durationMs = 5_000L,
            bucketId = "b1",
            bucketName = "Camera",
            relativePath = "DCIM/Camera/"
        )

        val folders = PlaybackUtils.groupVideosIntoFolders(listOf(v1, v2, v3))
        assertEquals(2, folders.size)
        assertEquals("Camera", folders[0].name)
        assertEquals(1, folders[0].videoCount)
        assertEquals("Movies", folders[1].name)
        assertEquals(2, folders[1].videoCount)
        assertEquals(30_000L, folders[1].totalDurationMs)
        assertEquals("alpha.mp4", folders[1].videos[0].displayName)
        assertEquals("zeta.mp4", folders[1].videos[1].displayName)
    }

    @Test
    fun holdSpeedUtils_handlesStartEndGuardsAndIdempotency() {
        val holdFrom1x = HoldSpeedUtils.startHold(currentSpeed = 1.0f, isPlaying = true, isLocked = false)
        assertTrue(holdFrom1x.isActive)
        assertEquals(2.0f, holdFrom1x.targetSpeed ?: 0f, 0.0001f)
        assertEquals(1.0f, HoldSpeedUtils.endHold(holdFrom1x.speedBeforeHold) ?: 0f, 0.0001f)

        val holdFrom125x = HoldSpeedUtils.startHold(currentSpeed = 1.25f, isPlaying = true, isLocked = false)
        assertTrue(holdFrom125x.isActive)
        assertEquals(2.0f, holdFrom125x.targetSpeed ?: 0f, 0.0001f)
        assertEquals(1.25f, HoldSpeedUtils.endHold(holdFrom125x.speedBeforeHold) ?: 0f, 0.0001f)

        val holdAt2x = HoldSpeedUtils.startHold(currentSpeed = 2.0f, isPlaying = true, isLocked = false)
        assertFalse(holdAt2x.isActive)
        assertNull(holdAt2x.speedBeforeHold)

        val holdLocked = HoldSpeedUtils.startHold(currentSpeed = 1.0f, isPlaying = true, isLocked = true)
        assertFalse(holdLocked.isActive)

        val holdPaused = HoldSpeedUtils.startHold(currentSpeed = 1.0f, isPlaying = false, isLocked = false)
        assertFalse(holdPaused.isActive)

        assertNull(HoldSpeedUtils.endHold(null))
    }

    @Test
    fun resolveDisplayedPositionMs_preservesScrubAndPendingSeekWithoutBounce() {
        // 1. During active scrubbing, polling/state updates must not overwrite UI position
        val duringScrub = PlaybackUtils.resolveDisplayedPositionMs(
            isUserScrubbing = true,
            currentUiPositionMs = 42_000L,
            playerPositionMs = 5_000L,
            pendingSeekTargetMs = null,
            nowElapsedMs = 1_000L,
            pendingSeekDeadlineMs = 0L
        )
        assertEquals(42_000L, duringScrub.displayedPositionMs)
        assertFalse(duringScrub.shouldClearPendingSeek)

        // 2. While pending seek is active before timeout and player is still far (> 1500ms), keep target
        val whileSeeking = PlaybackUtils.resolveDisplayedPositionMs(
            isUserScrubbing = false,
            currentUiPositionMs = 60_000L,
            playerPositionMs = 5_000L,
            pendingSeekTargetMs = 60_000L,
            nowElapsedMs = 1_200L,
            pendingSeekDeadlineMs = 1_750L
        )
        assertEquals(60_000L, whileSeeking.displayedPositionMs)
        assertFalse(whileSeeking.shouldClearPendingSeek)

        // 3. Once ExoPlayer converges within 1500ms tolerance, clear pending seek and adopt player position
        val converged = PlaybackUtils.resolveDisplayedPositionMs(
            isUserScrubbing = false,
            currentUiPositionMs = 60_000L,
            playerPositionMs = 59_100L,
            pendingSeekTargetMs = 60_000L,
            nowElapsedMs = 1_300L,
            pendingSeekDeadlineMs = 1_750L
        )
        assertEquals(59_100L, converged.displayedPositionMs)
        assertTrue(converged.shouldClearPendingSeek)

        // 4. Once deadline expires, clear pending seek and adopt player position even if not converged
        val timedOut = PlaybackUtils.resolveDisplayedPositionMs(
            isUserScrubbing = false,
            currentUiPositionMs = 60_000L,
            playerPositionMs = 50_000L,
            pendingSeekTargetMs = 60_000L,
            nowElapsedMs = 1_750L,
            pendingSeekDeadlineMs = 1_750L
        )
        assertEquals(50_000L, timedOut.displayedPositionMs)
        assertTrue(timedOut.shouldClearPendingSeek)
    }

    @Test
    fun pipUtils_computePipAspectRatio_handlesNormalClampedAndInvalidBounds() {
        assertEquals(16 to 9, PipUtils.computePipAspectRatio(1920, 1080))
        assertEquals(9 to 16, PipUtils.computePipAspectRatio(1080, 1920))
        assertEquals(100 to 239, PipUtils.computePipAspectRatio(400, 1200))
        assertEquals(239 to 100, PipUtils.computePipAspectRatio(3000, 1000))
        assertEquals(16 to 9, PipUtils.computePipAspectRatio(0, 1080))
        assertEquals(16 to 9, PipUtils.computePipAspectRatio(1920, -1))
    }

    @Test
    fun pipUtils_isPipEligible_onlyTrueWhenPlayingNonSecureOnPlayerRoute() {
        assertTrue(PipUtils.isPipEligible(isPlayerRoute = true, isSecureMode = false, isPlaying = true))
        assertFalse(PipUtils.isPipEligible(isPlayerRoute = true, isSecureMode = true, isPlaying = true))
        assertFalse(PipUtils.isPipEligible(isPlayerRoute = true, isSecureMode = false, isPlaying = false))
        assertFalse(PipUtils.isPipEligible(isPlayerRoute = false, isSecureMode = false, isPlaying = true))
    }

    @Test
    fun playbackUtils_shouldEmitLiveSeek_respectsThrottleAndDeltaThresholds() {
        assertTrue(
            PlaybackUtils.shouldEmitLiveSeek(
                nowElapsedMs = 1_000L,
                lastEmitElapsedMs = 0L,
                targetMs = 5_000L,
                lastSeekTargetMs = -1L
            )
        )
        assertFalse(
            PlaybackUtils.shouldEmitLiveSeek(
                nowElapsedMs = 1_090L,
                lastEmitElapsedMs = 1_000L,
                targetMs = 6_000L,
                lastSeekTargetMs = 5_000L
            )
        )
        assertFalse(
            PlaybackUtils.shouldEmitLiveSeek(
                nowElapsedMs = 1_200L,
                lastEmitElapsedMs = 1_000L,
                targetMs = 5_150L,
                lastSeekTargetMs = 5_000L
            )
        )
        assertTrue(
            PlaybackUtils.shouldEmitLiveSeek(
                nowElapsedMs = 1_100L,
                lastEmitElapsedMs = 1_000L,
                targetMs = 5_250L,
                lastSeekTargetMs = 5_000L
            )
        )
    }

    @Test
    fun playbackUtils_isRecoverableDecoderError_matchesDecoderAndTimeoutCodes() {
        assertTrue(PlaybackUtils.isRecoverableDecoderError(PlaybackException.ERROR_CODE_DECODER_INIT_FAILED))
        assertTrue(PlaybackUtils.isRecoverableDecoderError(PlaybackException.ERROR_CODE_DECODING_FAILED))
        assertTrue(PlaybackUtils.isRecoverableDecoderError(PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSOR_INIT_FAILED))
        assertTrue(PlaybackUtils.isRecoverableDecoderError(PlaybackException.ERROR_CODE_VIDEO_FRAME_PROCESSING_FAILED))
        assertTrue(PlaybackUtils.isRecoverableDecoderError(PlaybackException.ERROR_CODE_TIMEOUT))
        assertFalse(PlaybackUtils.isRecoverableDecoderError(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND))
        assertFalse(PlaybackUtils.isRecoverableDecoderError(PlaybackException.ERROR_CODE_PARSING_CONTAINER_MALFORMED))
    }

    @Test
    fun playbackUtils_formatPlaybackErrorMessage_returnsClearSpanishMessages() {
        assertEquals(
            "El dispositivo no pudo decodificar este video. Toca Reintentar o pasa al siguiente.",
            PlaybackUtils.formatPlaybackErrorMessage(PlaybackException.ERROR_CODE_DECODING_FAILED, null)
        )
        assertEquals(
            "No se pudo leer el archivo del video.",
            PlaybackUtils.formatPlaybackErrorMessage(PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND, null)
        )
        assertEquals(
            "Formato de video no compatible o archivo dañado.",
            PlaybackUtils.formatPlaybackErrorMessage(PlaybackException.ERROR_CODE_PARSING_CONTAINER_UNSUPPORTED, null)
        )
        assertEquals(
            "Detalle personalizado",
            PlaybackUtils.formatPlaybackErrorMessage(PlaybackException.ERROR_CODE_UNSPECIFIED, "Detalle personalizado")
        )
        assertEquals(
            "No se pudo reproducir el video. Toca Reintentar o pasa al siguiente.",
            PlaybackUtils.formatPlaybackErrorMessage(PlaybackException.ERROR_CODE_UNSPECIFIED, "   ")
        )
    }

    @Test
    fun playbackUtils_buildShuffledPlaylist_preservesElementsAvoidsFirstAndVariesBySeed() {
        val videos = (1L..20L).map { id ->
            VideoItem(
                id = id,
                title = "Video $id",
                displayName = "video_$id.mp4",
                contentUriString = "content://media/external/video/media/$id",
                durationMs = 10_000L,
                width = 1920,
                height = 1080,
                sizeBytes = 1_000L,
                bucketId = "b1",
                bucketName = "Camera",
                relativePath = "DCIM/Camera/",
                dataPath = null,
                dateModified = 1_700_000_000L
            )
        }

        val shuffledA = PlaybackUtils.buildShuffledPlaylist(videos, seed = 101L)
        val shuffledB = PlaybackUtils.buildShuffledPlaylist(videos, seed = 202L)

        assertEquals(videos.map { it.id }.toSet(), shuffledA.map { it.id }.toSet())
        assertEquals(videos.size, shuffledA.size)
        assertNotEquals(shuffledA.map { it.id }, shuffledB.map { it.id })

        val forcedFirstId = shuffledA.first().id
        val avoided = PlaybackUtils.buildShuffledPlaylist(
            videos = videos,
            seed = 101L,
            avoidFirstVideoId = forcedFirstId
        )
        assertNotEquals(forcedFirstId, avoided.first().id)
        assertEquals(videos.map { it.id }.toSet(), avoided.map { it.id }.toSet())

        assertTrue(PlaybackUtils.buildShuffledPlaylist(emptyList(), seed = 1L).isEmpty())
        val single = listOf(videos.first())
        assertEquals(single, PlaybackUtils.buildShuffledPlaylist(single, seed = 1L, avoidFirstVideoId = videos.first().id))
    }

    @Test
    fun playbackUtils_buildAnchoredShuffleIndices_anchorsCurrentIndexWithoutDuplicates() {
        val indices = PlaybackUtils.buildAnchoredShuffleIndices(
            itemCount = 12,
            currentIndex = 5,
            seed = 777L
        )
        assertEquals(12, indices.size)
        assertEquals(5, indices[0])
        assertEquals((0 until 12).toSet(), indices.toSet())

        val single = PlaybackUtils.buildAnchoredShuffleIndices(
            itemCount = 1,
            currentIndex = 0,
            seed = 777L
        )
        assertEquals(listOf(0), single.toList())

        val empty = PlaybackUtils.buildAnchoredShuffleIndices(
            itemCount = 0,
            currentIndex = 0,
            seed = 777L
        )
        assertEquals(0, empty.size)
    }

    @Test
    fun playbackUtils_computeHorizontalSwipeSeekTarget_computesClampsAndHandlesBounds() {
        assertEquals(
            105_000L,
            PlaybackUtils.computeHorizontalSwipeSeekTarget(
                startPositionMs = 60_000L,
                totalDragPx = 500f,
                containerWidthPx = 1000f,
                durationMs = 300_000L
            )
        )
        assertEquals(
            15_000L,
            PlaybackUtils.computeHorizontalSwipeSeekTarget(
                startPositionMs = 60_000L,
                totalDragPx = -500f,
                containerWidthPx = 1000f,
                durationMs = 300_000L
            )
        )
        assertEquals(
            0L,
            PlaybackUtils.computeHorizontalSwipeSeekTarget(
                startPositionMs = 10_000L,
                totalDragPx = -900f,
                containerWidthPx = 1000f,
                durationMs = 300_000L
            )
        )
        assertEquals(
            300_000L,
            PlaybackUtils.computeHorizontalSwipeSeekTarget(
                startPositionMs = 280_000L,
                totalDragPx = 900f,
                containerWidthPx = 1000f,
                durationMs = 300_000L
            )
        )
        assertEquals(
            45_000L,
            PlaybackUtils.computeHorizontalSwipeSeekTarget(
                startPositionMs = 15_000L,
                totalDragPx = 500f,
                containerWidthPx = 1000f,
                durationMs = 60_000L
            )
        )
        assertEquals(
            20_000L,
            PlaybackUtils.computeHorizontalSwipeSeekTarget(
                startPositionMs = 20_000L,
                totalDragPx = 300f,
                containerWidthPx = 1000f,
                durationMs = 0L
            )
        )
        assertEquals(
            20_000L,
            PlaybackUtils.computeHorizontalSwipeSeekTarget(
                startPositionMs = 20_000L,
                totalDragPx = 300f,
                containerWidthPx = 0f,
                durationMs = 100_000L
            )
        )
    }

    @Test
    fun playbackUtils_formatSwipeSeekLabel_formatsPositiveAndNegativeDeltas() {
        assertEquals(
            "+00:12 → 02:45",
            PlaybackUtils.formatSwipeSeekLabel(deltaMs = 12_000L, targetMs = 165_000L)
        )
        assertEquals(
            "-00:08 → 01:10",
            PlaybackUtils.formatSwipeSeekLabel(deltaMs = -8_000L, targetMs = 70_000L)
        )
    }

    @Test
    fun orientationMode_cyclesThroughAutoPortraitAndLandscape() {
        assertEquals(OrientationMode.PORTRAIT, OrientationMode.AUTO.next())
        assertEquals(OrientationMode.LANDSCAPE, OrientationMode.PORTRAIT.next())
        assertEquals(OrientationMode.AUTO, OrientationMode.LANDSCAPE.next())
    }

    @Test
    fun playbackUtils_clampLiveScrubPosition_preventsEndOfVideoJumpAndHandlesBounds() {
        assertEquals(9_500L, PlaybackUtils.clampLiveScrubPosition(10_000L, 10_000L))
        assertEquals(4_000L, PlaybackUtils.clampLiveScrubPosition(4_000L, 10_000L))
        assertEquals(0L, PlaybackUtils.clampLiveScrubPosition(-100L, 10_000L))
        assertEquals(0L, PlaybackUtils.clampLiveScrubPosition(250L, 300L))
        assertEquals(0L, PlaybackUtils.clampLiveScrubPosition(500L, 0L))
        assertEquals(0L, PlaybackUtils.clampLiveScrubPosition(500L, -100L))
    }
}
