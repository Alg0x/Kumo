package com.kumo.player

import com.kumo.player.data.model.VideoFolder
import com.kumo.player.data.model.VideoItem
import com.kumo.player.data.model.VideoQuickFilter
import com.kumo.player.data.model.VideoSortOption
import com.kumo.player.data.model.computePinchColumns
import com.kumo.player.data.model.filterFavoriteVideos
import com.kumo.player.data.model.filterFolders
import com.kumo.player.data.model.filterVideos
import com.kumo.player.data.model.filterVideosByQuickFilter
import com.kumo.player.data.model.groupVideosByDateSection
import com.kumo.player.data.model.sanitizeFolderName
import com.kumo.player.data.model.sortVideos
import com.kumo.player.player.VideoShareUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Calendar
import java.util.Locale

class LibraryOperationsTest {

    private fun sampleVideo(
        id: Long,
        displayName: String,
        title: String = displayName.substringBeforeLast('.'),
        durationMs: Long = 10_000L,
        width: Int = 1920,
        height: Int = 1080,
        sizeBytes: Long = 1_000L,
        dateModified: Long = 100L
    ): VideoItem = VideoItem(
        id = id,
        title = title,
        displayName = displayName,
        contentUriString = "content://media/external/video/media/$id",
        durationMs = durationMs,
        width = width,
        height = height,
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
        assertEquals(2, computePinchColumns(2, 1.0f))
        assertEquals(2, computePinchColumns(2, 1.24f))
        assertEquals(2, computePinchColumns(2, 0.79f))

        assertEquals(1, computePinchColumns(2, 1.25f))
        assertEquals(1, computePinchColumns(1, 1.50f))
        assertEquals(3, computePinchColumns(4, 1.30f))

        assertEquals(3, computePinchColumns(2, 0.78f))
        assertEquals(4, computePinchColumns(3, 0.50f))
        assertEquals(4, computePinchColumns(4, 0.60f))

        assertEquals(1, computePinchColumns(0, 1.0f))
        assertEquals(4, computePinchColumns(9, 1.0f))

        // Library mode bounds 1..3
        assertEquals(2, computePinchColumns(3, 1.25f, minCols = 1, maxCols = 3))
        assertEquals(1, computePinchColumns(1, 1.35f, minCols = 1, maxCols = 3))
        assertEquals(3, computePinchColumns(2, 0.78f, minCols = 1, maxCols = 3))
        assertEquals(3, computePinchColumns(3, 0.65f, minCols = 1, maxCols = 3))
    }

    @Test
    fun filterShareableVideos_blocksFileUrisAndAllowsContentUris() {
        val publicVideo = sampleVideo(1L, "public.mp4")
        val vaultVideo = sampleVideo(2L, "secret.kumo").copy(
            contentUriString = "file:///data/user/0/com.kumo.player/no_backup/kumo_vault/abc.kumo"
        )
        val filtered = VideoShareUtils.filterShareableVideos(listOf(publicVideo, vaultVideo))
        assertEquals(listOf(publicVideo), filtered)
    }

    @Test
    fun filterFavoriteVideos_keepsOnlyMatchingFavoriteIds() {
        val v1 = sampleVideo(10L, "fav1.mp4")
        val v2 = sampleVideo(20L, "other.mp4")
        val v3 = sampleVideo(30L, "fav2.mp4")

        assertEquals(
            listOf(v1, v3),
            filterFavoriteVideos(listOf(v1, v2, v3), setOf(10L, 30L, 999L))
        )
        assertEquals(emptyList<VideoItem>(), filterFavoriteVideos(listOf(v1, v2), emptySet()))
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

    @Test
    fun filterVideosByQuickFilter_handlesRecentHd4kAndLong5m() {
        val nowMs = 1_765_000_000_000L // ~2025-12-06
        val twoDaysAgoSec = (nowMs - 2L * 86_400_000L) / 1000L
        val twentyDaysAgoMs = nowMs - 20L * 86_400_000L

        val recentShortSd = sampleVideo(
            id = 1L,
            displayName = "clip.mp4",
            durationMs = 45_000L,
            width = 854,
            height = 480,
            dateModified = twoDaysAgoSec
        )
        val oldLong4k = sampleVideo(
            id = 2L,
            displayName = "movie_4k.mp4",
            durationMs = 420_000L,
            width = 3840,
            height = 2160,
            dateModified = twentyDaysAgoMs
        )
        val oldHdPortrait = sampleVideo(
            id = 3L,
            displayName = "vertical_hd.mp4",
            durationMs = 299_999L,
            width = 720,
            height = 1280,
            dateModified = twentyDaysAgoMs
        )
        val all = listOf(recentShortSd, oldLong4k, oldHdPortrait)

        assertEquals(all, filterVideosByQuickFilter(all, VideoQuickFilter.ALL, nowMs))
        assertEquals(listOf(recentShortSd), filterVideosByQuickFilter(all, VideoQuickFilter.RECENT, nowMs))
        assertEquals(
            listOf(oldLong4k, oldHdPortrait),
            filterVideosByQuickFilter(all, VideoQuickFilter.HD_4K, nowMs)
        )
        assertEquals(listOf(oldLong4k), filterVideosByQuickFilter(all, VideoQuickFilter.LONG_5M, nowMs))
    }

    @Test
    fun groupVideosByDateSection_groupsTodayYesterdayThisWeekAndMonthYear() {
        val locale = Locale("es", "ES")
        val cal = Calendar.getInstance(locale).apply {
            set(2026, Calendar.DECEMBER, 4, 15, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nowMs = cal.timeInMillis

        val todayMs = nowMs - 3_600_000L
        val yesterdaySec = (nowMs - 24L * 3_600_000L) / 1000L
        val threeDaysAgoMs = nowMs - 3L * 86_400_000L
        val octCal = Calendar.getInstance(locale).apply {
            set(2026, Calendar.OCTOBER, 12, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val vToday = sampleVideo(1L, "today.mp4", dateModified = todayMs)
        val vYesterday = sampleVideo(2L, "yesterday.mp4", dateModified = yesterdaySec)
        val vWeek = sampleVideo(3L, "week.mp4", dateModified = threeDaysAgoMs)
        val vOlder = sampleVideo(4L, "october.mp4", dateModified = octCal.timeInMillis)

        val sections = groupVideosByDateSection(
            videos = listOf(vToday, vYesterday, vWeek, vOlder),
            nowEpochMs = nowMs,
            locale = locale
        )

        assertEquals(4, sections.size)
        assertEquals("Hoy", sections[0].title)
        assertEquals(listOf(vToday), sections[0].videos)
        assertEquals("Ayer", sections[1].title)
        assertEquals(listOf(vYesterday), sections[1].videos)
        assertEquals("Esta semana", sections[2].title)
        assertEquals(listOf(vWeek), sections[2].videos)
        assertTrueOrEqualsMonth(sections[3].title)
        assertEquals(listOf(vOlder), sections[3].videos)
    }

    private fun assertTrueOrEqualsMonth(title: String) {
        // Spanish locale month-year formatted and capitalized: e.g. "Octubre 2026"
        assertEquals("Octubre 2026", title)
    }
}
