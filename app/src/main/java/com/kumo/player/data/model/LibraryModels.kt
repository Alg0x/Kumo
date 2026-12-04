package com.kumo.player.data.model

import android.content.IntentSender
import android.net.Uri
import com.kumo.player.player.PlaybackUtils
import java.io.File
import java.util.Locale

enum class VideoSortOption(val label: String) {
    NAME("Nombre"),
    DATE("Fecha"),
    DURATION("Duración"),
    SIZE("Tamaño")
}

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
        VideoSortOption.DATE -> compareBy { it.dateModified }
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

fun computePinchColumns(currentCols: Int, zoomFactor: Float): Int {
    val clampedCurrent = currentCols.coerceIn(1, 4)
    return when {
        zoomFactor >= 1.25f -> (clampedCurrent - 1).coerceIn(1, 4)
        zoomFactor <= 0.78f -> (clampedCurrent + 1).coerceIn(1, 4)
        else -> clampedCurrent
    }
}
