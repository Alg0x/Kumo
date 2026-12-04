package com.kumo.player.data.repository

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.database.Cursor
import android.os.Build
import android.provider.MediaStore
import com.kumo.player.data.model.VideoFolder
import com.kumo.player.data.model.VideoItem
import com.kumo.player.player.PlaybackUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class MediaStoreVideoRepository(context: Context) {

    private val contentResolver: ContentResolver = context.applicationContext.contentResolver

    suspend fun getVideoFolders(): List<VideoFolder> = withContext(Dispatchers.IO) {
        val videos = queryAllVideos()
        PlaybackUtils.groupVideosIntoFolders(videos)
    }

    private fun queryAllVideos(): List<VideoItem> {
        val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        } else {
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        }

        val projection = buildList {
            add(MediaStore.Video.Media._ID)
            add(MediaStore.Video.Media.TITLE)
            add(MediaStore.Video.Media.DISPLAY_NAME)
            add(MediaStore.Video.Media.DURATION)
            add(MediaStore.Video.Media.WIDTH)
            add(MediaStore.Video.Media.HEIGHT)
            add(MediaStore.Video.Media.SIZE)
            add(MediaStore.Video.Media.BUCKET_ID)
            add(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            add(MediaStore.Video.Media.DATE_MODIFIED)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.Video.Media.RELATIVE_PATH)
            }
            @Suppress("DEPRECATION")
            add(MediaStore.Video.Media.DATA)
        }.toTypedArray()

        val sortOrder = "${MediaStore.Video.Media.DISPLAY_NAME} COLLATE NOCASE ASC"
        val items = mutableListOf<VideoItem>()

        contentResolver.query(
            collection,
            projection,
            null,
            null,
            sortOrder
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
            val titleCol = cursor.getColumnIndex(MediaStore.Video.Media.TITLE)
            val displayNameCol = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
            val durationCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
            val widthCol = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
            val heightCol = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
            val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
            val bucketIdCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_ID)
            val bucketNameCol = cursor.getColumnIndex(MediaStore.Video.Media.BUCKET_DISPLAY_NAME)
            val dateModifiedCol = cursor.getColumnIndex(MediaStore.Video.Media.DATE_MODIFIED)
            val relativePathCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
            } else {
                -1
            }
            @Suppress("DEPRECATION")
            val dataCol = cursor.getColumnIndex(MediaStore.Video.Media.DATA)

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val sizeBytes = cursor.getLongOrDefault(sizeCol, 0L)
                if (sizeBytes <= 0L) continue

                val dataPath = cursor.getStringOrNull(dataCol)
                val displayName = cursor.getStringOrNull(displayNameCol)
                    ?: dataPath?.let { File(it).name }
                    ?: "video_$id"
                val title = cursor.getStringOrNull(titleCol)
                    ?: displayName.substringBeforeLast('.')
                val durationMs = cursor.getLongOrDefault(durationCol, 0L).coerceAtLeast(0L)
                val width = cursor.getIntOrDefault(widthCol, 0).coerceAtLeast(0)
                val height = cursor.getIntOrDefault(heightCol, 0).coerceAtLeast(0)
                val dateModified = cursor.getLongOrDefault(dateModifiedCol, 0L)
                val relativePath = cursor.getStringOrNull(relativePathCol)
                    ?: dataPath?.let { File(it).parentFile?.name?.plus("/") }
                    ?: ""

                val rawBucketName = cursor.getStringOrNull(bucketNameCol)?.takeIf { it.isNotBlank() }
                    ?: dataPath?.let { File(it).parentFile?.name }
                    ?: relativePath.trimEnd('/').substringAfterLast('/', "Almacenamiento")
                val bucketId = cursor.getStringOrNull(bucketIdCol)?.takeIf { it.isNotBlank() }
                    ?: rawBucketName

                val contentUri = ContentUris.withAppendedId(
                    MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    id
                )

                items.add(
                    VideoItem(
                        id = id,
                        title = title,
                        displayName = displayName,
                        contentUriString = contentUri.toString(),
                        durationMs = durationMs,
                        width = width,
                        height = height,
                        sizeBytes = sizeBytes,
                        bucketId = bucketId,
                        bucketName = rawBucketName,
                        relativePath = relativePath,
                        dataPath = dataPath,
                        dateModified = dateModified
                    )
                )
            }
        }

        return items
    }

    private fun Cursor.getStringOrNull(columnIndex: Int): String? =
        if (columnIndex >= 0 && !isNull(columnIndex)) getString(columnIndex) else null

    private fun Cursor.getLongOrDefault(columnIndex: Int, defaultValue: Long): Long =
        if (columnIndex >= 0 && !isNull(columnIndex)) getLong(columnIndex) else defaultValue

    private fun Cursor.getIntOrDefault(columnIndex: Int, defaultValue: Int): Int =
        if (columnIndex >= 0 && !isNull(columnIndex)) getInt(columnIndex) else defaultValue
}
