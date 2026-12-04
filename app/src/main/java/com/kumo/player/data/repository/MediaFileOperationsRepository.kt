package com.kumo.player.data.repository

import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.IntentSender
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import androidx.annotation.RequiresApi
import com.kumo.player.data.model.BatchOperationProgress
import com.kumo.player.data.model.TrashVideoItem
import com.kumo.player.data.model.VideoFolder
import com.kumo.player.data.model.VideoItem
import com.kumo.player.data.model.sanitizeFolderName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.Locale
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume
import kotlin.math.ceil

sealed class MoveVideosResult {
    data class Completed(
        val movedCount: Int,
        val movedIdPairs: List<Pair<Long, Long>> = emptyList()
    ) : MoveVideosResult()

    data class RequiresSystemDelete(
        val createdUris: List<Uri>,
        val intentSender: IntentSender,
        val movedCount: Int,
        val movedIdPairs: List<Pair<Long, Long>> = emptyList()
    ) : MoveVideosResult()
}

class MediaFileOperationsRepository(context: Context) {

    private val appContext = context.applicationContext
    private val contentResolver: ContentResolver = appContext.contentResolver
    private val trashDir = File(appContext.noBackupFilesDir, TRASH_DIR_NAME)
    private val trashIndexFile = File(trashDir, TRASH_INDEX_FILE)
    private val trashMutex = Mutex()

    // region Trash (Papelera)

    @RequiresApi(Build.VERSION_CODES.R)
    fun createTrashIntentSender(uris: List<Uri>, trashed: Boolean): IntentSender? {
        if (uris.isEmpty()) return null
        return runCatching {
            MediaStore.createTrashRequest(contentResolver, uris, trashed).intentSender
        }.getOrNull()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    fun createDeleteIntentSender(uris: List<Uri>): IntentSender? {
        if (uris.isEmpty()) return null
        return runCatching {
            MediaStore.createDeleteRequest(contentResolver, uris).intentSender
        }.getOrNull()
    }

    suspend fun loadTrashedVideos(): List<TrashVideoItem> = withContext(Dispatchers.IO) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            loadTrashedVideosApi30()
        } else {
            trashMutex.withLock {
                purgeExpiredLegacyTrashLocked()
                readLegacyTrashIndexLocked().map { entry ->
                    val now = System.currentTimeMillis()
                    val daysRemaining = computeDaysRemaining(entry.expiresAtMs, now)
                    val file = File(trashDir, entry.fileName)
                    TrashVideoItem(
                        id = entry.id,
                        mediaStoreId = null,
                        trashFileName = entry.fileName,
                        displayName = entry.originalDisplayName,
                        contentUriString = Uri.fromFile(file).toString(),
                        durationMs = entry.durationMs,
                        width = entry.width,
                        height = entry.height,
                        sizeBytes = entry.sizeBytes,
                        mimeType = entry.mimeType,
                        originalRelativePath = entry.originalRelativePath,
                        expiresAtMs = entry.expiresAtMs,
                        daysRemaining = daysRemaining
                    )
                }.sortedByDescending { it.expiresAtMs }
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun loadTrashedVideosApi30(): List<TrashVideoItem> {
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        val projection = arrayOf(
            MediaStore.Video.Media._ID,
            MediaStore.Video.Media.DISPLAY_NAME,
            MediaStore.Video.Media.DURATION,
            MediaStore.Video.Media.WIDTH,
            MediaStore.Video.Media.HEIGHT,
            MediaStore.Video.Media.SIZE,
            MediaStore.Video.Media.MIME_TYPE,
            MediaStore.Video.Media.RELATIVE_PATH,
            MediaStore.MediaColumns.DATE_EXPIRES
        )
        val queryArgs = Bundle().apply {
            putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_ONLY)
        }
        val now = System.currentTimeMillis()
        val items = mutableListOf<TrashVideoItem>()

        runCatching {
            contentResolver.query(collection, projection, queryArgs, null)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.Video.Media.DISPLAY_NAME)
                val durationCol = cursor.getColumnIndex(MediaStore.Video.Media.DURATION)
                val widthCol = cursor.getColumnIndex(MediaStore.Video.Media.WIDTH)
                val heightCol = cursor.getColumnIndex(MediaStore.Video.Media.HEIGHT)
                val sizeCol = cursor.getColumnIndex(MediaStore.Video.Media.SIZE)
                val mimeCol = cursor.getColumnIndex(MediaStore.Video.Media.MIME_TYPE)
                val relPathCol = cursor.getColumnIndex(MediaStore.Video.Media.RELATIVE_PATH)
                val expiresCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_EXPIRES)

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val displayName = if (nameCol >= 0 && !cursor.isNull(nameCol)) {
                        cursor.getString(nameCol)
                    } else {
                        "video_$id"
                    }
                    val durationMs = if (durationCol >= 0 && !cursor.isNull(durationCol)) {
                        cursor.getLong(durationCol).coerceAtLeast(0L)
                    } else {
                        0L
                    }
                    val width = if (widthCol >= 0 && !cursor.isNull(widthCol)) {
                        cursor.getInt(widthCol).coerceAtLeast(0)
                    } else {
                        0
                    }
                    val height = if (heightCol >= 0 && !cursor.isNull(heightCol)) {
                        cursor.getInt(heightCol).coerceAtLeast(0)
                    } else {
                        0
                    }
                    val sizeBytes = if (sizeCol >= 0 && !cursor.isNull(sizeCol)) {
                        cursor.getLong(sizeCol).coerceAtLeast(0L)
                    } else {
                        0L
                    }
                    val mimeType = if (mimeCol >= 0 && !cursor.isNull(mimeCol)) {
                        cursor.getString(mimeCol)
                    } else {
                        guessMimeType(displayName)
                    }
                    val relPath = if (relPathCol >= 0 && !cursor.isNull(relPathCol)) {
                        cursor.getString(relPathCol)
                    } else {
                        "Movies/"
                    }
                    val dateExpiresSec = if (expiresCol >= 0 && !cursor.isNull(expiresCol)) {
                        cursor.getLong(expiresCol)
                    } else {
                        0L
                    }
                    val expiresAtMs = if (dateExpiresSec > 0L) {
                        dateExpiresSec * 1000L
                    } else {
                        now + TRASH_RETENTION_MS
                    }
                    val daysRemaining = computeDaysRemaining(expiresAtMs, now)
                    val uri = ContentUris.withAppendedId(
                        MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                        id
                    )
                    items.add(
                        TrashVideoItem(
                            id = id.toString(),
                            mediaStoreId = id,
                            trashFileName = null,
                            displayName = displayName,
                            contentUriString = uri.toString(),
                            durationMs = durationMs,
                            width = width,
                            height = height,
                            sizeBytes = sizeBytes,
                            mimeType = mimeType,
                            originalRelativePath = relPath,
                            expiresAtMs = expiresAtMs,
                            daysRemaining = daysRemaining
                        )
                    )
                }
            }
        }
        return items.sortedBy { it.daysRemaining }
    }

    suspend fun moveToLegacyTrash(
        videos: List<VideoItem>,
        onProgress: (BatchOperationProgress) -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (videos.isEmpty()) return@runCatching 0
            ensureTrashDirectoryLocked()
            val totalBytes = videos.sumOf { it.sizeBytes.coerceAtLeast(0L) }
            if (!hasEnoughSpace(trashDir, totalBytes)) {
                throw IllegalStateException("Espacio insuficiente para mover los videos a la papelera")
            }

            trashMutex.withLock {
                purgeExpiredLegacyTrashLocked()
                val entries = readLegacyTrashIndexLocked().toMutableList()
                var movedCount = 0
                val pathsToScan = mutableListOf<String>()

                try {
                    videos.forEachIndexed { index, video ->
                        onProgress(
                            BatchOperationProgress(
                                current = index + 1,
                                total = videos.size,
                                label = "Moviendo a papelera (${index + 1}/${videos.size})"
                            )
                        )
                        val uuid = UUID.randomUUID().toString()
                        val tmpFile = File(trashDir, "$uuid.tmp")
                        val finalFile = File(trashDir, "$uuid.trash")

                        try {
                            openVideoInputStream(video).use { input ->
                                FileOutputStream(tmpFile).use { output ->
                                    copyWithBuffer(input, output)
                                }
                            }
                            if (!tmpFile.exists() || tmpFile.length() <= 0L) {
                                throw IllegalStateException("Error al copiar ${video.displayName}")
                            }
                            if (!tmpFile.renameTo(finalFile)) {
                                throw IllegalStateException("No se pudo guardar ${video.displayName} en papelera")
                            }

                            val deleted = deleteLegacySourceVideo(video, pathsToScan)
                            if (!deleted) {
                                finalFile.delete()
                                throw SecurityException("Sin permiso para eliminar ${video.displayName}")
                            }

                            val now = System.currentTimeMillis()
                            entries.add(
                                LegacyTrashEntry(
                                    id = uuid,
                                    fileName = finalFile.name,
                                    originalDisplayName = video.displayName,
                                    originalRelativePath = video.relativePath.ifBlank { "Movies/Kumo/" },
                                    durationMs = video.durationMs,
                                    width = video.width,
                                    height = video.height,
                                    sizeBytes = finalFile.length(),
                                    mimeType = resolveMimeType(video.contentUri, video.displayName),
                                    trashedAtMs = now,
                                    expiresAtMs = now + TRASH_RETENTION_MS
                                )
                            )
                            movedCount++
                        } catch (e: Exception) {
                            tmpFile.delete()
                            throw e
                        } finally {
                            writeLegacyTrashIndexLocked(entries)
                        }
                    }
                } finally {
                    if (pathsToScan.isNotEmpty()) {
                        scanFiles(pathsToScan)
                    }
                }
                movedCount
            }
        }
    }

    suspend fun restoreLegacyTrash(
        items: List<TrashVideoItem>,
        onProgress: (BatchOperationProgress) -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (items.isEmpty()) return@runCatching 0
            trashMutex.withLock {
                val entries = readLegacyTrashIndexLocked().toMutableList()
                val restoredPaths = mutableListOf<String>()
                var restoredCount = 0

                items.forEachIndexed { index, item ->
                    onProgress(
                        BatchOperationProgress(
                            current = index + 1,
                            total = items.size,
                            label = "Restaurando (${index + 1}/${items.size})"
                        )
                    )
                    val fileName = item.trashFileName ?: return@forEachIndexed
                    val sourceFile = File(trashDir, fileName)
                    if (!sourceFile.exists()) {
                        entries.removeAll { it.id == item.id }
                        return@forEachIndexed
                    }

                    val targetRelPath = normalizeRelativePath(item.originalRelativePath)
                        .ifBlank { "Movies/Kumo/" }
                    val restoredOk = restoreFileToPublicStorage(
                        sourceFile = sourceFile,
                        displayName = item.displayName,
                        mimeType = item.mimeType,
                        relativePath = targetRelPath,
                        restoredPathsToScan = restoredPaths
                    )
                    if (restoredOk) {
                        sourceFile.delete()
                        entries.removeAll { it.id == item.id }
                        restoredCount++
                    }
                }

                writeLegacyTrashIndexLocked(entries)
                if (restoredPaths.isNotEmpty()) {
                    scanFiles(restoredPaths)
                }
                restoredCount
            }
        }
    }

    suspend fun deleteLegacyTrashPermanently(items: List<TrashVideoItem>): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (items.isEmpty()) return@runCatching 0
                trashMutex.withLock {
                    val entries = readLegacyTrashIndexLocked().toMutableList()
                    val idsToRemove = items.map { it.id }.toSet()
                    var removedCount = 0
                    items.forEach { item ->
                        val fileName = item.trashFileName
                        if (fileName != null) {
                            File(trashDir, fileName).delete()
                        }
                        removedCount++
                    }
                    entries.removeAll { it.id in idsToRemove }
                    writeLegacyTrashIndexLocked(entries)
                    removedCount
                }
            }
        }

    // endregion

    // region Move to Folder (Mover a Carpetas)

    suspend fun moveVideos(
        videos: List<VideoItem>,
        targetFolder: VideoFolder?,
        newFolderName: String?,
        onProgress: (BatchOperationProgress) -> Unit
    ): Result<MoveVideosResult> = withContext(Dispatchers.IO) {
        runCatching {
            if (videos.isEmpty()) {
                return@runCatching MoveVideosResult.Completed(0)
            }

            val sanitizedNewName = if (newFolderName != null) {
                sanitizeFolderName(newFolderName)
                    ?: throw IllegalArgumentException(
                        "Nombre de carpeta inválido. Evita caracteres '/', '\\', '.' o '..'"
                    )
            } else {
                null
            }

            val rawDestRelativePath = when {
                sanitizedNewName != null -> "Movies/$sanitizedNewName/"
                targetFolder != null -> {
                    val rawRel = targetFolder.videos.firstOrNull()?.relativePath.orEmpty()
                    if (rawRel.isNotBlank()) normalizeRelativePath(rawRel)
                    else "Movies/${targetFolder.name}/"
                }
                else -> throw IllegalArgumentException("Selecciona una carpeta destino")
            }
            val destRelativePath = sanitizeMediaStoreVideoRelativePath(
                rawRelativePath = rawDestRelativePath,
                fallbackSubfolder = sanitizedNewName ?: targetFolder?.name ?: "Kumo"
            )

            val videosToMove = videos.filter { video ->
                val sameBucket = targetFolder != null && video.bucketId == targetFolder.bucketId
                val sameRel = normalizeRelativePath(video.relativePath) == destRelativePath
                !(sameBucket || sameRel)
            }
            if (videosToMove.isEmpty()) {
                return@runCatching MoveVideosResult.Completed(0)
            }

            val totalBytes = videosToMove.sumOf { it.sizeBytes.coerceAtLeast(0L) }
            val storageRoot = Environment.getExternalStorageDirectory()
            if (!hasEnoughSpace(storageRoot, totalBytes)) {
                throw IllegalStateException("Espacio insuficiente en almacenamiento para mover los videos")
            }

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                moveVideosApi29Plus(videosToMove, destRelativePath, onProgress)
            } else {
                moveVideosLegacyApi24To28(
                    videos = videosToMove,
                    targetFolder = targetFolder,
                    sanitizedNewName = sanitizedNewName,
                    onProgress = onProgress
                )
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private suspend fun moveVideosApi29Plus(
        videos: List<VideoItem>,
        destRelativePath: String,
        onProgress: (BatchOperationProgress) -> Unit
    ): MoveVideosResult {
        val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        val createdUris = mutableListOf<Uri>()
        val sourceUris = mutableListOf<Uri>()
        val movedIdPairs = mutableListOf<Pair<Long, Long>>()

        try {
            videos.forEachIndexed { index, video ->
                onProgress(
                    BatchOperationProgress(
                        current = index + 1,
                        total = videos.size,
                        label = "Moviendo (${index + 1}/${videos.size})"
                    )
                )
                val mimeType = resolveMimeType(video.contentUri, video.displayName)
                val values = ContentValues().apply {
                    put(MediaStore.Video.Media.DISPLAY_NAME, video.displayName)
                    put(MediaStore.Video.Media.MIME_TYPE, mimeType)
                    put(MediaStore.Video.Media.RELATIVE_PATH, destRelativePath)
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }

                val destUri = contentResolver.insert(collection, values)
                    ?: throw IllegalStateException("No se pudo crear ${video.displayName} en $destRelativePath")

                try {
                    val input = contentResolver.openInputStream(video.contentUri)
                        ?: throw IllegalStateException("No se pudo leer ${video.displayName}")
                    val output = contentResolver.openOutputStream(destUri)
                        ?: throw IllegalStateException("No se pudo escribir ${video.displayName}")

                    input.use { inStream ->
                        output.use { outStream ->
                            copyWithBuffer(inStream, outStream)
                        }
                    }

                    val finalizeValues = ContentValues().apply {
                        put(MediaStore.Video.Media.IS_PENDING, 0)
                    }
                    contentResolver.update(destUri, finalizeValues, null, null)

                    createdUris.add(destUri)
                    sourceUris.add(video.contentUri)
                    val newId = runCatching { ContentUris.parseId(destUri) }.getOrDefault(-1L)
                    if (newId > 0L) {
                        movedIdPairs.add(video.id to newId)
                    }
                } catch (e: Exception) {
                    runCatching { contentResolver.delete(destUri, null, null) }
                    throw e
                }
            }
        } catch (e: Exception) {
            rollbackCreatedUris(createdUris)
            throw e
        }

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val deleteIntentSender = try {
                MediaStore.createDeleteRequest(
                    contentResolver,
                    sourceUris
                ).intentSender
            } catch (e: Exception) {
                rollbackCreatedUris(createdUris)
                throw e
            }
            MoveVideosResult.RequiresSystemDelete(
                createdUris = createdUris,
                intentSender = deleteIntentSender,
                movedCount = createdUris.size,
                movedIdPairs = movedIdPairs
            )
        } else {
            var movedCount = 0
            val confirmedIdPairs = mutableListOf<Pair<Long, Long>>()
            sourceUris.forEachIndexed { idx, sourceUri ->
                val deleted = runCatching {
                    contentResolver.delete(sourceUri, null, null) > 0
                }.getOrDefault(false)
                if (deleted) {
                    movedCount++
                    movedIdPairs.getOrNull(idx)?.let { confirmedIdPairs.add(it) }
                } else {
                    runCatching { contentResolver.delete(createdUris[idx], null, null) }
                }
            }
            if (movedCount == 0 && createdUris.isNotEmpty()) {
                throw SecurityException("No se pudieron eliminar los archivos originales tras copiar")
            }
            MoveVideosResult.Completed(movedCount, confirmedIdPairs)
        }
    }

    private suspend fun moveVideosLegacyApi24To28(
        videos: List<VideoItem>,
        targetFolder: VideoFolder?,
        sanitizedNewName: String?,
        onProgress: (BatchOperationProgress) -> Unit
    ): MoveVideosResult {
        val destDir = when {
            sanitizedNewName != null -> File(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                sanitizedNewName
            )
            targetFolder != null -> {
                val existingParent = targetFolder.videos
                    .firstOrNull()
                    ?.dataPath
                    ?.let { File(it).parentFile }
                existingParent ?: File(
                    Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                    targetFolder.name
                )
            }
            else -> Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
        }

        if (!destDir.exists() && !destDir.mkdirs()) {
            throw IllegalStateException("No se pudo crear la carpeta destino ${destDir.name}")
        }

        val destCanonical = runCatching { destDir.canonicalPath }.getOrNull()
        val eligibleVideos = videos.filter { video ->
            val srcCanonical = video.dataPath?.let { path ->
                runCatching { File(path).parentFile?.canonicalPath }.getOrNull()
            }
            destCanonical == null || srcCanonical == null || destCanonical != srcCanonical
        }
        if (eligibleVideos.isEmpty()) {
            return MoveVideosResult.Completed(0)
        }

        val pathsToScan = mutableListOf<String>()
        var movedCount = 0

        try {
            eligibleVideos.forEachIndexed { index, video ->
                onProgress(
                    BatchOperationProgress(
                        current = index + 1,
                        total = eligibleVideos.size,
                        label = "Moviendo (${index + 1}/${eligibleVideos.size})"
                    )
                )
                val destFile = resolveUniqueFile(destDir, video.displayName)
                try {
                    openVideoInputStream(video).use { input ->
                        FileOutputStream(destFile).use { output ->
                            copyWithBuffer(input, output)
                        }
                    }
                    if (!destFile.exists() || destFile.length() <= 0L) {
                        throw IllegalStateException("Error al copiar ${video.displayName}")
                    }
                    val deleted = deleteLegacySourceVideo(video, pathsToScan)
                    if (!deleted) {
                        destFile.delete()
                        throw SecurityException("Sin permiso para mover ${video.displayName}")
                    }
                    pathsToScan.add(destFile.absolutePath)
                    movedCount++
                } catch (e: Exception) {
                    destFile.delete()
                    throw e
                }
            }
        } finally {
            if (pathsToScan.isNotEmpty()) {
                scanFiles(pathsToScan)
            }
        }
        return MoveVideosResult.Completed(movedCount)
    }

    suspend fun rollbackCreatedUris(uris: List<Uri>) = withContext(Dispatchers.IO) {
        uris.forEach { uri ->
            runCatching { contentResolver.delete(uri, null, null) }
        }
    }

    // endregion

    // region Helpers

    internal fun restoreFileToPublicStorage(
        sourceFile: File,
        displayName: String,
        mimeType: String,
        relativePath: String,
        restoredPathsToScan: MutableList<String>
    ): Boolean {
        val safeMime = mimeType.ifBlank { guessMimeType(displayName) }
        val normalizedRel = normalizeRelativePath(relativePath).ifBlank { "Movies/Kumo/" }

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val safeRelPath = sanitizeMediaStoreVideoRelativePath(normalizedRel, "Kumo")
            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, safeMime)
                put(MediaStore.Video.Media.RELATIVE_PATH, safeRelPath)
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            var destUri: Uri? = null
            try {
                destUri = contentResolver.insert(collection, values)
                    ?: throw IllegalStateException("No se pudo insertar en MediaStore")
                FileInputStream(sourceFile).use { input ->
                    val output = contentResolver.openOutputStream(destUri)
                        ?: throw IllegalStateException("No se pudo abrir stream de destino")
                    output.use { outStream ->
                        copyWithBuffer(input, outStream)
                    }
                }
                val finalizeValues = ContentValues().apply {
                    put(MediaStore.Video.Media.IS_PENDING, 0)
                }
                contentResolver.update(destUri, finalizeValues, null, null)
                true
            } catch (_: Exception) {
                destUri?.let { uri -> runCatching { contentResolver.delete(uri, null, null) } }
                false
            }
        } else {
            val moviesDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES)
            val targetDir = if (normalizedRel.startsWith("Movies/", ignoreCase = true)) {
                val sub = normalizedRel.removePrefix("Movies/").trim('/')
                if (sub.isNotEmpty()) File(moviesDir, sub) else moviesDir
            } else {
                File(moviesDir, "Kumo")
            }
            if (!targetDir.exists() && !targetDir.mkdirs()) {
                return false
            }
            val destFile = resolveUniqueFile(targetDir, displayName)
            return try {
                FileInputStream(sourceFile).use { input ->
                    FileOutputStream(destFile).use { output ->
                        copyWithBuffer(input, output)
                    }
                }
                if (destFile.exists() && destFile.length() > 0L) {
                    restoredPathsToScan.add(destFile.absolutePath)
                    true
                } else {
                    destFile.delete()
                    false
                }
            } catch (_: Exception) {
                destFile.delete()
                false
            }
        }
    }

    private fun openVideoInputStream(video: VideoItem): InputStream {
        return runCatching {
            contentResolver.openInputStream(video.contentUri)
        }.getOrNull() ?: run {
            val path = video.dataPath
                ?: throw IllegalStateException("No se puede leer ${video.displayName}")
            FileInputStream(File(path))
        }
    }

    private fun deleteLegacySourceVideo(
        video: VideoItem,
        pathsToScan: MutableList<String>
    ): Boolean {
        val rowsDeleted = runCatching {
            contentResolver.delete(video.contentUri, null, null)
        }.getOrDefault(0)
        val dataFile = video.dataPath?.let { File(it) }
        val fileDeleted = if (dataFile != null && dataFile.exists()) {
            dataFile.delete()
        } else {
            true
        }
        if (dataFile != null) {
            pathsToScan.add(dataFile.absolutePath)
        }
        return rowsDeleted > 0 || fileDeleted
    }

    private fun ensureTrashDirectoryLocked() {
        if (!trashDir.exists()) {
            trashDir.mkdirs()
        }
        val nomedia = File(trashDir, ".nomedia")
        if (!nomedia.exists()) {
            runCatching { nomedia.createNewFile() }
        }
    }

    private fun purgeExpiredLegacyTrashLocked() {
        ensureTrashDirectoryLocked()
        val entries = readLegacyTrashIndexLocked()
        if (entries.isEmpty()) return
        val now = System.currentTimeMillis()
        val validEntries = entries.filter { entry ->
            val file = File(trashDir, entry.fileName)
            val isExpired = now >= entry.expiresAtMs || (now - entry.trashedAtMs) > TRASH_RETENTION_MS
            if (isExpired || !file.exists()) {
                file.delete()
                false
            } else {
                true
            }
        }
        if (validEntries.size != entries.size) {
            writeLegacyTrashIndexLocked(validEntries)
        }
    }

    private fun readLegacyTrashIndexLocked(): List<LegacyTrashEntry> {
        if (!trashIndexFile.exists()) return emptyList()
        return runCatching {
            val raw = trashIndexFile.readText()
            if (raw.isBlank()) return emptyList()
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        LegacyTrashEntry(
                            id = obj.getString("id"),
                            fileName = obj.getString("fileName"),
                            originalDisplayName = obj.getString("originalDisplayName"),
                            originalRelativePath = obj.optString("originalRelativePath", "Movies/Kumo/"),
                            durationMs = obj.optLong("durationMs", 0L),
                            width = obj.optInt("width", 0),
                            height = obj.optInt("height", 0),
                            sizeBytes = obj.optLong("sizeBytes", 0L),
                            mimeType = obj.optString("mimeType", "video/mp4"),
                            trashedAtMs = obj.optLong("trashedAtMs", System.currentTimeMillis()),
                            expiresAtMs = obj.optLong("expiresAtMs", System.currentTimeMillis() + TRASH_RETENTION_MS)
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeLegacyTrashIndexLocked(entries: List<LegacyTrashEntry>) {
        ensureTrashDirectoryLocked()
        val array = JSONArray()
        entries.forEach { entry ->
            val obj = JSONObject().apply {
                put("id", entry.id)
                put("fileName", entry.fileName)
                put("originalDisplayName", entry.originalDisplayName)
                put("originalRelativePath", entry.originalRelativePath)
                put("durationMs", entry.durationMs)
                put("width", entry.width)
                put("height", entry.height)
                put("sizeBytes", entry.sizeBytes)
                put("mimeType", entry.mimeType)
                put("trashedAtMs", entry.trashedAtMs)
                put("expiresAtMs", entry.expiresAtMs)
            }
            array.put(obj)
        }
        trashIndexFile.writeText(array.toString())
    }

    private fun copyWithBuffer(input: InputStream, output: OutputStream) {
        val buffer = ByteArray(COPY_BUFFER_SIZE)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            output.write(buffer, 0, read)
        }
        output.flush()
    }

    private fun hasEnoughSpace(targetDir: File, requiredBytes: Long): Boolean {
        return runCatching {
            val existingDir = if (targetDir.exists()) targetDir else appContext.noBackupFilesDir
            val stat = StatFs(existingDir.absolutePath)
            stat.availableBytes >= requiredBytes + SPACE_MARGIN_BYTES
        }.getOrDefault(true)
    }

    internal fun resolveMimeType(uri: Uri, displayName: String): String {
        val fromResolver = runCatching { contentResolver.getType(uri) }.getOrNull()
        if (!fromResolver.isNullOrBlank()) return fromResolver
        return guessMimeType(displayName)
    }

    internal suspend fun scanFiles(paths: List<String>) {
        if (paths.isEmpty()) return
        suspendCancellableCoroutine { continuation ->
            val remaining = AtomicInteger(paths.size)
            MediaScannerConnection.scanFile(
                appContext,
                paths.toTypedArray(),
                null
            ) { _, _ ->
                if (remaining.decrementAndGet() <= 0 && continuation.isActive) {
                    continuation.resume(Unit)
                }
            }
        }
    }

    private fun computeDaysRemaining(expiresAtMs: Long, nowMs: Long): Int {
        val diff = (expiresAtMs - nowMs).coerceAtLeast(0L)
        return ceil(diff.toDouble() / DAY_MILLIS).toInt().coerceAtLeast(0)
    }

    private fun normalizeRelativePath(raw: String): String {
        val trimmed = raw.trim().trimStart('/')
        if (trimmed.isEmpty()) return ""
        return if (trimmed.endsWith('/')) trimmed else "$trimmed/"
    }

    private fun sanitizeMediaStoreVideoRelativePath(
        rawRelativePath: String,
        fallbackSubfolder: String = "Kumo"
    ): String {
        val normalized = normalizeRelativePath(rawRelativePath)
        val safeFallback = sanitizeFolderName(fallbackSubfolder) ?: "Kumo"
        if (normalized.isEmpty() || normalized.contains("..")) {
            return "Movies/$safeFallback/"
        }
        return when {
            normalized.startsWith("Movies/", ignoreCase = true) -> {
                "Movies/" + normalized.substring("Movies/".length)
            }
            normalized.equals("Movies", ignoreCase = true) -> "Movies/"
            normalized.startsWith("DCIM/", ignoreCase = true) -> {
                "DCIM/" + normalized.substring("DCIM/".length)
            }
            normalized.equals("DCIM", ignoreCase = true) -> "DCIM/"
            else -> "Movies/$safeFallback/"
        }
    }

    private fun resolveUniqueFile(dir: File, displayName: String): File {
        var candidate = File(dir, displayName)
        if (!candidate.exists()) return candidate
        val dotIndex = displayName.lastIndexOf('.')
        val base = if (dotIndex > 0) displayName.substring(0, dotIndex) else displayName
        val ext = if (dotIndex > 0) displayName.substring(dotIndex) else ""
        var counter = 1
        while (candidate.exists()) {
            candidate = File(dir, "${base}_$counter$ext")
            counter++
        }
        return candidate
    }

    private fun guessMimeType(displayName: String): String {
        val lower = displayName.lowercase(Locale.US)
        return when {
            lower.endsWith(".mkv") -> "video/x-matroska"
            lower.endsWith(".webm") -> "video/webm"
            lower.endsWith(".avi") -> "video/x-msvideo"
            lower.endsWith(".mov") -> "video/quicktime"
            lower.endsWith(".3gp") -> "video/3gpp"
            lower.endsWith(".m4v") -> "video/x-m4v"
            else -> "video/mp4"
        }
    }

    private data class LegacyTrashEntry(
        val id: String,
        val fileName: String,
        val originalDisplayName: String,
        val originalRelativePath: String,
        val durationMs: Long,
        val width: Int,
        val height: Int,
        val sizeBytes: Long,
        val mimeType: String,
        val trashedAtMs: Long,
        val expiresAtMs: Long
    )

    // endregion

    companion object {
        const val COPY_BUFFER_SIZE = 64 * 1024
        private const val SPACE_MARGIN_BYTES = 1024L * 1024L
        private const val TRASH_DIR_NAME = "kumo_trash"
        private const val TRASH_INDEX_FILE = "trash_index.json"
        private const val DAY_MILLIS = 86_400_000L
        private const val TRASH_RETENTION_MS = 30L * DAY_MILLIS
    }
}
