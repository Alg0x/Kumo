package com.kumo.player

import com.kumo.player.data.model.VideoFolder
import com.kumo.player.data.model.VideoItem
import com.kumo.player.data.model.VideoSortOption
import com.kumo.player.data.model.computePinchColumns
import com.kumo.player.data.model.filterFolders
import com.kumo.player.data.model.filterVideos
import com.kumo.player.data.model.sanitizeFolderName
import com.kumo.player.data.model.sortVideos
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LibraryOperationsTest {

    private fun sampleVideo(
        id: Long,
        displayName: String,
        title: String = displayName.substringBeforeLast('.'),
        durationMs: Long = 10_000L,
        sizeBytes: Long = 1_000L,
        dateModified: Long = 100L
    ): VideoItem = VideoItem(
        id = id,
        title = title,
        displayName = displayName,
        contentUriString = "content://media/external/video/media/$id",
        durationMs = durationMs,
        width = 1920,
        height = 1080,
        sizeBytes = sizeBytes,
        bucketId = "bucket_1",
        bucketName = "Movies",
        relativePath = "Movies/",
        dataPath = null,
        dateModified = dateModified
    )

    @Test
    fun sortVideos_sortsByNameDateDurationSizeAscAndDesc() {
        val a = sampleVideo(1L, "Alpha.mp4", durationMs = 30_000L, sizeBytes = 500L, dateModified = 200L)
        val b = sampleVideo(2L, "beta.mp4", durationMs = 10_000L, sizeBytes = 3_000L, dateModified = 300L)
        val c = sampleVideo(3L, "Gamma.mp4", durationMs = 20_000L, sizeBytes = 1_500L, dateModified = 100L)
        val list = listOf(c, a, b)

        assertEquals(
            listOf("Alpha.mp4", "beta.mp4", "Gamma.mp4"),
            sortVideos(list, VideoSortOption.NAME, ascending = true).map { it.displayName }
        )
        assertEquals(
            listOf("Gamma.mp4", "beta.mp4", "Alpha.mp4"),
            sortVideos(list, VideoSortOption.NAME, ascending = false).map { it.displayName }
        )

        assertEquals(
            listOf(3L, 1L, 2L),
            sortVideos(list, VideoSortOption.DATE, ascending = true).map { it.id }
        )
        assertEquals(
            listOf(2L, 1L, 3L),
            sortVideos(list, VideoSortOption.DATE, ascending = false).map { it.id }
        )

        assertEquals(
            listOf(2L, 3L, 1L),
            sortVideos(list, VideoSortOption.DURATION, ascending = true).map { it.id }
        )
        assertEquals(
            listOf(1L, 3L, 2L),
            sortVideos(list, VideoSortOption.DURATION, ascending = false).map { it.id }
        )

        assertEquals(
            listOf(1L, 3L, 2L),
            sortVideos(list, VideoSortOption.SIZE, ascending = true).map { it.id }
        )
        assertEquals(
            listOf(2L, 3L, 1L),
            sortVideos(list, VideoSortOption.SIZE, ascending = false).map { it.id }
        )
    }

    @Test
    fun sanitizeFolderName_validatesAndRejectsUnsafeInputs() {
        assertNull(sanitizeFolderName(""))
        assertNull(sanitizeFolderName("   "))
        assertNull(sanitizeFolderName("."))
        assertNull(sanitizeFolderName(".."))
        assertNull(sanitizeFolderName(" .. "))
        assertNull(sanitizeFolderName("foo/bar"))
        assertNull(sanitizeFolderName("foo\\bar"))
        assertNull(sanitizeFolderName("bad\u0000name"))

        assertEquals("Mis Videos", sanitizeFolderName("  Mis Videos  "))
        assertEquals("Anime-2026_HD", sanitizeFolderName("Anime-2026_HD"))
    }

    @Test
    fun computePinchColumns_respectsHysteresisAndBounds() {
        // Hysteresis neutral zone keeps current columns
        assertEquals(2, computePinchColumns(2, 1.0f))
        assertEquals(2, computePinchColumns(2, 1.24f))
        assertEquals(2, computePinchColumns(2, 0.79f))

        // Pinch out (>= 1.25f) reduces columns (larger cards), clamped at 1
        assertEquals(1, computePinchColumns(2, 1.25f))
        assertEquals(1, computePinchColumns(1, 1.50f))
        assertEquals(3, computePinchColumns(4, 1.30f))

        // Pinch in (<= 0.78f) increases columns (smaller cards), clamped at 4
        assertEquals(3, computePinchColumns(2, 0.78f))
        assertEquals(4, computePinchColumns(3, 0.50f))
        assertEquals(4, computePinchColumns(4, 0.60f))

        // Input out of range still clamps to 1..4
        assertEquals(1, computePinchColumns(0, 1.0f))
        assertEquals(4, computePinchColumns(9, 1.0f))
    }

    @Test
    fun filterVideosAndFolders_filtersCaseInsensitively() {
        val v1 = sampleVideo(1L, "Viaje_Japon.mp4", title = "Kyoto Trip")
        val v2 = sampleVideo(2L, "Concierto_Rock.mkv", title = "Live Concert")
        val videos = listOf(v1, v2)

        assertEquals(2, filterVideos(videos, "").size)
        assertEquals(2, filterVideos(videos, "   ").size)
        assertEquals(listOf(v1), filterVideos(videos, "japon"))
        assertEquals(listOf(v1), filterVideos(videos, "KYOTO"))
        assertEquals(listOf(v2), filterVideos(videos, "mkv"))
        assertEquals(emptyList<VideoItem>(), filterVideos(videos, "inexistente"))

        val f1 = VideoFolder("1", "Descargas", listOf(v1), 10_000L)
        val f2 = VideoFolder("2", "Cámara", listOf(v2), 20_000L)
        val folders = listOf(f1, f2)

        assertEquals(2, filterFolders(folders, "").size)
        assertEquals(listOf(f1), filterFolders(folders, "descar"))
        assertEquals(listOf(f2), filterFolders(folders, "CÁMARA"))
        assertEquals(emptyList<VideoFolder>(), filterFolders(folders, "peliculas"))
    }
}
