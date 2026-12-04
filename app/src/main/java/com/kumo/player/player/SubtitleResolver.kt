package com.kumo.player.player

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import androidx.media3.common.MimeTypes
import com.kumo.player.data.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

object SubtitleResolver {

    suspend fun findMatchingSubtitle(context: Context, video: VideoItem): SubtitleTrackInfo? =
        withContext(Dispatchers.IO) {
            val baseName = video.displayName.substringBeforeLast('.')
            if (baseName.isBlank()) return@withContext null

            val candidateExtensions = listOf("srt", "vtt")

            // 1. Direct file sibling lookup (works on Android 7-10 or app-accessible directories)
            val videoPath = video.dataPath
            if (!videoPath.isNullOrBlank()) {
                val parentDir = File(videoPath).parentFile
                if (parentDir != null) {
                    for (ext in candidateExtensions) {
                        val candidate = File(parentDir, "$baseName.$ext")
                        if (candidate.exists() && candidate.isFile && candidate.canRead()) {
                            val mime = PlaybackUtils.mimeTypeForSubtitleFileName(candidate.name)
                                ?: continue
                            return@withContext SubtitleTrackInfo(
                                uri = Uri.fromFile(candidate),
                                label = candidate.name,
                                mimeType = mime,
                                isAutoDetected = true
                            )
                        }
                    }
                }
            }

            // 2. Best-effort MediaStore.Files lookup in the same folder
            val collection = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL)
            } else {
                MediaStore.Files.getContentUri("external")
            }

            val candidateNames = candidateExtensions.map { "$baseName.$it" }
            val projection = buildList {
                add(MediaStore.Files.FileColumns._ID)
                add(MediaStore.Files.FileColumns.DISPLAY_NAME)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    add(MediaStore.Files.FileColumns.RELATIVE_PATH)
                }
                @Suppress("DEPRECATION")
                add(MediaStore.Files.FileColumns.DATA)
            }.toTypedArray()

            val placeholders = candidateNames.joinToString(",") { "?" }
            val selection = "${MediaStore.Files.FileColumns.DISPLAY_NAME} IN ($placeholders)"
            val selectionArgs = candidateNames.toTypedArray()

            runCatching {
                context.contentResolver.query(
                    collection,
                    projection,
                    selection,
                    selectionArgs,
                    null
                )?.use { cursor ->
                    val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                    val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                    val relCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        cursor.getColumnIndex(MediaStore.Files.FileColumns.RELATIVE_PATH)
                    } else {
                        -1
                    }
                    @Suppress("DEPRECATION")
                    val dataCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATA)
                    val expectedParent = videoPath?.let { File(it).parent }

                    while (cursor.moveToNext()) {
                        val name = cursor.getString(nameCol) ?: continue
                        val relPath = if (relCol >= 0 && !cursor.isNull(relCol)) {
                            cursor.getString(relCol)
                        } else {
                            ""
                        }
                        val subDataPath = if (dataCol >= 0 && !cursor.isNull(dataCol)) {
                            cursor.getString(dataCol)
                        } else {
                            null
                        }

                        val sameFolder = when {
                            video.relativePath.isNotBlank() && relPath.isNotBlank() ->
                                video.relativePath == relPath
                            expectedParent != null && subDataPath != null ->
                                File(subDataPath).parent == expectedParent
                            else -> false
                        }
                        if (!sameFolder) continue

                        val id = cursor.getLong(idCol)
                        val uri = ContentUris.withAppendedId(collection, id)
                        if (isReadableUri(context, uri)) {
                            val mime = PlaybackUtils.mimeTypeForSubtitleFileName(name)
                                ?: MimeTypes.APPLICATION_SUBRIP
                            return@withContext SubtitleTrackInfo(
                                uri = uri,
                                label = name,
                                mimeType = mime,
                                isAutoDetected = true
                            )
                        }
                    }
                }
            }

            null
        }

    fun resolveDisplayName(context: Context, uri: Uri): String {
        if (uri.scheme == "file") {
            return uri.lastPathSegment ?: "subtitle.srt"
        }
        runCatching {
            context.contentResolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0 && !cursor.isNull(idx)) {
                        return cursor.getString(idx)
                    }
                }
            }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "subtitle.srt"
    }

    fun resolveSubtitleMimeType(context: Context, uri: Uri, displayName: String): String? {
        PlaybackUtils.mimeTypeForSubtitleFileName(displayName)?.let { return it }
        val rawMime = context.contentResolver.getType(uri)?.lowercase(Locale.US)
        return when {
            rawMime == null -> null
            rawMime.contains("subrip") || rawMime.contains("srt") -> MimeTypes.APPLICATION_SUBRIP
            rawMime.contains("vtt") -> MimeTypes.TEXT_VTT
            else -> null
        }
    }

    private fun isReadableUri(context: Context, uri: Uri): Boolean {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { true } ?: false
        }.getOrDefault(false)
    }
}
