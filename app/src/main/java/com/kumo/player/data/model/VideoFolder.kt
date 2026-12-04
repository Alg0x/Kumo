package com.kumo.player.data.model

import android.net.Uri

data class VideoFolder(
    val bucketId: String,
    val name: String,
    val videos: List<VideoItem>,
    val totalDurationMs: Long
) {
    val videoCount: Int
        get() = videos.size

    val thumbnailUri: Uri?
        get() = videos.firstOrNull()?.contentUri
}
