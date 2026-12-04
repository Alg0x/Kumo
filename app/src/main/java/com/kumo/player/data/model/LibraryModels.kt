package com.kumo.player.data.model

import android.content.IntentSender
import android.net.Uri
import com.kumo.player.player.PlaybackUtils
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

const val ALL_VIDEOS_BUCKET_ID = "__kumo_all_videos__"
const val FAVORITES_BUCKET_ID = "__kumo_favorites__"

enum class VideoSortOption(val label: String) {
    NAME("Nombre"),
    DATE("Fecha"),
    DURATION("Duración"),
    SIZE("Tamaño")
}

enum class VideoQuickFilter(val label: String) {
    ALL("Todos"),
    RECENT("Recientes"),
    HD_4K("HD / 4K"),
    LONG_5M("+5 min")
}

data class VideoDateSection(
    val title: String,
    val videos: List<VideoItem>
)

data class TrashVideoItem(
    val id: String,
    val mediaStoreId: Long?,
    val trashFileName: String?,
    val displayName: String,
    val contentUriString: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val mimeType: String,
    val originalRelativePath: String,
    val expiresAtMs: Long,
    val daysRemaining: Int
) {
    val contentUri: Uri
        get() = Uri.parse(contentUriString)

    val resolutionLabel: String
        get() = if (width > 0 && height > 0) "${width}×${height}" else "—"

    val formattedDuration: String
        get() = PlaybackUtils.formatTime(durationMs)

    val formattedSize: String
        get() = PlaybackUtils.formatFileSize(sizeBytes)
}

data class VaultVideoItem(
    val id: String,
    val fileName: String,
    val originalDisplayName: String,
    val originalRelativePath: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val mimeType: String,
    val addedAtMs: Long
) {
    val resolutionLabel: String
        get() = if (width > 0 && height > 0) "${width}×${height}" else "—"

    val formattedDuration: String
        get() = PlaybackUtils.formatTime(durationMs)

    val formattedSize: String
        get() = PlaybackUtils.formatFileSize(sizeBytes)

    fun toVideoItem(vaultDir: File): VideoItem {
        val file = File(vaultDir, fileName)
        return VideoItem(
            id = id.hashCode().toLong(),
            title = originalDisplayName.substringBeforeLast('.').ifBlank { originalDisplayName },
            displayName = originalDisplayName,
            contentUriString = Uri.fromFile(file).toString(),
            durationMs = durationMs,
            width = width,
            height = height,
            sizeBytes = sizeBytes,
            bucketId = VAULT_BUCKET_ID,
            bucketName = "Bóveda",
            relativePath = originalRelativePath,
            dataPath = file.absolutePath,
            dateModified = addedAtMs / 1000L
        )
    }

    companion object {
        const val VAULT_BUCKET_ID = "kumo_vault"
    }
}

data class BatchOperationProgress(
    val current: Int,
    val total: Int,
    val label: String
)

data class PendingSystemAction(
    val intentSender: IntentSender,
    val onSuccess: suspend () -> Unit = {},
    val onCancelOrFail: suspend () -> Unit = {},
    val successMessage: String = "",
    val cancelMessage: String = "Operación cancelada"
)

fun sanitizeFolderName(raw: String): String? {
    val trimmed = raw.trim()
    if (trimmed.isEmpty()) return null
    if (trimmed == "." || trimmed == "..") return null
    if (trimmed.contains('/') || trimmed.contains('\\')) return null
    if (trimmed.any { it.code < 32 }) return null
    return trimmed
}

fun sortVideos(
    videos: List<VideoItem>,
    option: VideoSortOption,
    ascending: Boolean
): List<VideoItem> {
    val baseComparator: Comparator<VideoItem> = when (option) {
        VideoSortOption.NAME -> compareBy { it.displayName.lowercase(Locale.US) }
        VideoSortOption.DATE -> compareBy { normalizeEpochMillis(it.dateModified) }
        VideoSortOption.DURATION -> compareBy { it.durationMs }
        VideoSortOption.SIZE -> compareBy { it.sizeBytes }
    }
    val directedComparator = if (ascending) baseComparator else baseComparator.reversed()
    return videos.sortedWith(
        directedComparator
            .thenBy { it.displayName.lowercase(Locale.US) }
            .thenBy { it.id }
    )
}

fun filterVideos(videos: List<VideoItem>, query: String): List<VideoItem> {
    val normalizedQuery = query.trim()
    if (normalizedQuery.isEmpty()) return videos
    return videos.filter { video ->
        video.displayName.contains(normalizedQuery, ignoreCase = true) ||
            video.title.contains(normalizedQuery, ignoreCase = true)
    }
}

fun filterFolders(folders: List<VideoFolder>, query: String): List<VideoFolder> {
    val normalizedQuery = query.trim()
    if (normalizedQuery.isEmpty()) return folders
    return folders.filter { folder ->
        folder.name.contains(normalizedQuery, ignoreCase = true)
    }
}

fun normalizeEpochMillis(rawTimestamp: Long): Long {
    if (rawTimestamp <= 0L) return 0L
    return if (rawTimestamp < 10_000_000_000L) rawTimestamp * 1000L else rawTimestamp
}

fun filterVideosByQuickFilter(
    videos: List<VideoItem>,
    filter: VideoQuickFilter,
    nowEpochMs: Long = System.currentTimeMillis()
): List<VideoItem> {
    return when (filter) {
        VideoQuickFilter.ALL -> videos
        VideoQuickFilter.RECENT -> {
            val sevenDaysAgoMs = nowEpochMs - 7L * 86_400_000L
            videos.filter { normalizeEpochMillis(it.dateModified) >= sevenDaysAgoMs }
        }
        VideoQuickFilter.HD_4K -> videos.filter { maxOf(it.width, it.height) >= 1280 }
        VideoQuickFilter.LONG_5M -> videos.filter { it.durationMs >= 300_000L }
    }
}

fun groupVideosByDateSection(
    videos: List<VideoItem>,
    nowEpochMs: Long = System.currentTimeMillis(),
    locale: Locale = Locale("es", "ES")
): List<VideoDateSection> {
    if (videos.isEmpty()) return emptyList()

    val cal = Calendar.getInstance(locale).apply {
        timeInMillis = nowEpochMs
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }
    val todayStartMs = cal.timeInMillis
    cal.add(Calendar.DAY_OF_YEAR, -1)
    val yesterdayStartMs = cal.timeInMillis
    cal.add(Calendar.DAY_OF_YEAR, -5)
    val weekStartMs = cal.timeInMillis

    val monthYearFormatter = SimpleDateFormat("MMMM yyyy", locale)
    val grouped = LinkedHashMap<String, MutableList<VideoItem>>()

    videos.forEach { video ->
        val videoMs = normalizeEpochMillis(video.dateModified)
        val header = when {
            videoMs <= 0L -> "Sin fecha"
            videoMs >= todayStartMs -> "Hoy"
            videoMs >= yesterdayStartMs -> "Ayer"
            videoMs >= weekStartMs -> "Esta semana"
            else -> {
                val rawLabel = monthYearFormatter.format(Date(videoMs))
                rawLabel.replaceFirstChar { ch ->
                    if (ch.isLowerCase()) ch.titlecase(locale) else ch.toString()
                }
            }
        }
        grouped.getOrPut(header) { mutableListOf() }.add(video)
    }

    return grouped.map { (title, items) -> VideoDateSection(title = title, videos = items) }
}

fun filterFavoriteVideos(
    videos: List<VideoItem>,
    favoriteIds: Set<Long>
): List<VideoItem> {
    if (favoriteIds.isEmpty()) return emptyList()
    return videos.filter { it.id in favoriteIds }
}

fun computePinchColumns(
    currentCols: Int,
    zoomFactor: Float,
    minCols: Int = 1,
    maxCols: Int = 4
): Int {
    val clampedCurrent = currentCols.coerceIn(minCols, maxCols)
    return when {
        zoomFactor >= 1.25f -> (clampedCurrent - 1).coerceIn(minCols, maxCols)
        zoomFactor <= 0.78f -> (clampedCurrent + 1).coerceIn(minCols, maxCols)
        else -> clampedCurrent
    }
}
