package com.kumo.player.player

import android.app.Activity
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.kumo.player.data.model.VideoItem

object VideoShareUtils {

    fun isShareableUriString(uriString: String): Boolean {
        return uriString.trim().startsWith("content://", ignoreCase = true)
    }

    fun filterShareableVideos(videos: List<VideoItem>): List<VideoItem> {
        return videos.filter { isShareableUriString(it.contentUriString) }
    }

    fun filterShareableUris(videos: List<VideoItem>): List<Uri> {
        return filterShareableVideos(videos)
            .asSequence()
            .map { it.contentUri }
            .filter { it.scheme.equals("content", ignoreCase = true) }
            .toList()
    }

    fun shareVideos(context: Context, videos: List<VideoItem>): Boolean {
        val uris = filterShareableUris(videos)
        if (uris.isEmpty()) return false

        val shareIntent = if (uris.size == 1) {
            val uri = uris.first()
            Intent(Intent.ACTION_SEND).apply {
                type = "video/*"
                putExtra(Intent.EXTRA_STREAM, uri)
                clipData = ClipData.newRawUri("video", uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            val clipData = ClipData.newRawUri("videos", uris.first()).apply {
                uris.drop(1).forEach { uri ->
                    addItem(ClipData.Item(uri))
                }
            }
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "video/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, ArrayList(uris))
                this.clipData = clipData
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }

        val chooserTitle = if (uris.size == 1) "Compartir video" else "Compartir ${uris.size} videos"
        val chooser = Intent.createChooser(shareIntent, chooserTitle).apply {
            if (context !is Activity) {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        }
        return runCatching {
            context.startActivity(chooser)
        }.isSuccess
    }
}
