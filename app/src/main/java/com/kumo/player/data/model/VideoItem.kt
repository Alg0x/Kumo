package com.kumo.player.data.model

import android.net.Uri
import com.kumo.player.player.PlaybackUtils

data class VideoItem(
    val id: Long,
    val title: String,
    val displayName: String,
    val contentUriString: String,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val sizeBytes: Long,
    val bucketId: String,
    val bucketName: String,
    val relativePath: String,
    val dataPath: String?,
    val dateModified: Long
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
