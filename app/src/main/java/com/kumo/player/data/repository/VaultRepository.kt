package com.kumo.player.data.repository

import android.content.ContentResolver
import android.content.Context
import android.content.IntentSender
import android.net.Uri
import android.os.Build
import android.os.StatFs
import android.provider.MediaStore
import com.kumo.player.data.model.BatchOperationProgress
import com.kumo.player.data.model.VaultVideoItem
import com.kumo.player.data.model.VideoItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.UUID

sealed class HideToVaultResult {
    data class Completed(val hiddenCount: Int) : HideToVaultResult()
    data class RequiresSystemDelete(
        val createdItems: List<VaultVideoItem>,
        val intentSender: IntentSender
    ) : HideToVaultResult()
}

class VaultRepository(context: Context) {

    private val appContext = context.applicationContext
    private val contentResolver: ContentResolver = appContext.contentResolver
    private val fileOpsRepository = MediaFileOperationsRepository(appContext)
    val vaultDir: File = File(appContext.noBackupFilesDir, VAULT_DIR_NAME)
    private val indexFile: File = File(vaultDir, VAULT_INDEX_FILE)
    private val vaultMutex = Mutex()

    suspend fun loadVaultVideos(): List<VaultVideoItem> = withContext(Dispatchers.IO) {
        vaultMutex.withLock {
            ensureVaultDirLocked()
            val entries = readIndexLocked()
            val existing = entries.filter { File(vaultDir, it.fileName).exists() }
            if (existing.size != entries.size) {
                writeIndexLocked(existing)
            }
            existing.sortedByDescending { it.addedAtMs }
        }
    }

    suspend fun hideVideosToVault(
        videos: List<VideoItem>,
        onProgress: (BatchOperationProgress) -> Unit
    ): Result<HideToVaultResult> = withContext(Dispatchers.IO) {
        runCatching {
            if (videos.isEmpty()) {
                return@runCatching HideToVaultResult.Completed(0)
            }

            ensureVaultDirLocked()
            val totalBytes = videos.sumOf { it.sizeBytes.coerceAtLeast(0L) }
            if (!hasEnoughSpace(totalBytes)) {
                throw IllegalStateException("Espacio insuficiente para ocultar los videos en la Bóveda")
            }

            vaultMutex.withLock {
                val existingEntries = readIndexLocked().toMutableList()
                val createdItems = mutableListOf<VaultVideoItem>()
                val sourceUris = mutableListOf<Uri>()
                val pathsToScan = mutableListOf<String>()

                try {
                    videos.forEachIndexed { index, video ->
                        onProgress(
                            BatchOperationProgress(
                                current = index + 1,
                                total = videos.size,
                                label = "Ocultando en Bóveda (${index + 1}/${videos.size})"
                            )
                        )
                        val uuid = UUID.randomUUID().toString()
                        val tmpFile = File(vaultDir, "$uuid.tmp")
                        val vaultFile = File(vaultDir, "$uuid.kumo")

                        try {
                            openVideoInputStream(video).use { input ->
                                FileOutputStream(tmpFile).use { output ->
                                    val buffer = ByteArray(COPY_BUFFER_SIZE)
                                    while (true) {
                                        val read = input.read(buffer)
                                        if (read <= 0) break
                                        output.write(buffer, 0, read)
                                    }
                                    output.flush()
                                }
                            }
                            if (!tmpFile.exists() || tmpFile.length() <= 0L) {
                                throw IllegalStateException("Error al cifrar/copiar ${video.displayName}")
                            }
                            if (!tmpFile.renameTo(vaultFile)) {
                                throw IllegalStateException("No se pudo mover ${video.displayName} a la Bóveda")
                            }

                            val item = VaultVideoItem(
                                id = uuid,
                                fileName = vaultFile.name,
                                originalDisplayName = video.displayName,
                                originalRelativePath = video.relativePath.ifBlank { "Movies/Kumo/" },
                                durationMs = video.durationMs,
                                width = video.width,
                                height = video.height,
                                sizeBytes = vaultFile.length(),
                                mimeType = fileOpsRepository.resolveMimeType(
                                    video.contentUri,
                                    video.displayName
                                ),
                                addedAtMs = System.currentTimeMillis()
                            )
                            createdItems.add(item)
                            sourceUris.add(video.contentUri)
                        } catch (e: Exception) {
                            tmpFile.delete()
                            vaultFile.delete()
                            throw e
                        }
                    }

                    existingEntries.addAll(createdItems)
                    writeIndexLocked(existingEntries)
                } catch (e: Exception) {
                    createdItems.forEach { File(vaultDir, it.fileName).delete() }
                    throw e
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val intentSender = try {
                        MediaStore.createDeleteRequest(
                            contentResolver,
                            sourceUris
                        ).intentSender
                    } catch (e: Exception) {
                        val createdIds = createdItems.map { it.id }.toSet()
                        createdItems.forEach { File(vaultDir, it.fileName).delete() }
                        val reverted = existingEntries.filterNot { it.id in createdIds }
                        writeIndexLocked(reverted)
                        throw e
                    }
                    HideToVaultResult.RequiresSystemDelete(
                        createdItems = createdItems,
                        intentSender = intentSender
                    )
                } else {
                    var hiddenCount = 0
                    val failedItems = mutableListOf<VaultVideoItem>()
                    try {
                        videos.forEachIndexed { idx, video ->
                            val created = createdItems[idx]
                            val deletedRows = runCatching {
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
                            if (deletedRows > 0 || fileDeleted) {
                                hiddenCount++
                            } else {
                                failedItems.add(created)
                            }
                        }
                        if (failedItems.isNotEmpty()) {
                            val failedIds = failedItems.map { it.id }.toSet()
                            failedItems.forEach { File(vaultDir, it.fileName).delete() }
                            val updated = readIndexLocked().filterNot { it.id in failedIds }
                            writeIndexLocked(updated)
                            if (hiddenCount == 0) {
                                throw SecurityException("Sin permiso para eliminar los archivos originales")
                            }
                        }
                    } finally {
                        if (pathsToScan.isNotEmpty()) {
                            fileOpsRepository.scanFiles(pathsToScan)
                        }
                    }
                    HideToVaultResult.Completed(hiddenCount)
                }
            }
        }
    }

    suspend fun rollbackHiddenVideos(items: List<VaultVideoItem>) = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext
        vaultMutex.withLock {
            val idsToRemove = items.map { it.id }.toSet()
            items.forEach { item ->
                File(vaultDir, item.fileName).delete()
            }
            val remaining = readIndexLocked().filterNot { it.id in idsToRemove }
            writeIndexLocked(remaining)
        }
    }

    suspend fun restoreFromVault(
        items: List<VaultVideoItem>,
        onProgress: (BatchOperationProgress) -> Unit
    ): Result<Int> = withContext(Dispatchers.IO) {
        runCatching {
            if (items.isEmpty()) return@runCatching 0
            vaultMutex.withLock {
                val entries = readIndexLocked().toMutableList()
                val restoredPathsToScan = mutableListOf<String>()
                var restoredCount = 0

                items.forEachIndexed { index, item ->
                    onProgress(
                        BatchOperationProgress(
                            current = index + 1,
                            total = items.size,
                            label = "Restaurando de Bóveda (${index + 1}/${items.size})"
                        )
                    )
                    val sourceFile = File(vaultDir, item.fileName)
                    if (!sourceFile.exists()) {
                        entries.removeAll { it.id == item.id }
                        return@forEachIndexed
                    }

                    val restoredOk = fileOpsRepository.restoreFileToPublicStorage(
                        sourceFile = sourceFile,
                        displayName = item.originalDisplayName,
                        mimeType = item.mimeType,
                        relativePath = item.originalRelativePath.ifBlank { "Movies/Kumo/" },
                        restoredPathsToScan = restoredPathsToScan
                    )
                    if (restoredOk) {
                        sourceFile.delete()
                        entries.removeAll { it.id == item.id }
                        restoredCount++
                    }
                }

                writeIndexLocked(entries)
                if (restoredPathsToScan.isNotEmpty()) {
                    fileOpsRepository.scanFiles(restoredPathsToScan)
                }
                restoredCount
            }
        }
    }

    suspend fun deleteFromVaultPermanently(items: List<VaultVideoItem>): Result<Int> =
        withContext(Dispatchers.IO) {
            runCatching {
                if (items.isEmpty()) return@runCatching 0
                vaultMutex.withLock {
                    val entries = readIndexLocked().toMutableList()
                    val idsToRemove = items.map { it.id }.toSet()
                    var deletedCount = 0
                    items.forEach { item ->
                        File(vaultDir, item.fileName).delete()
                        deletedCount++
                    }
                    entries.removeAll { it.id in idsToRemove }
                    writeIndexLocked(entries)
                    deletedCount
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

    private fun hasEnoughSpace(requiredBytes: Long): Boolean {
        return runCatching {
            val dir = if (vaultDir.exists()) vaultDir else appContext.noBackupFilesDir
            val stat = StatFs(dir.absolutePath)
            stat.availableBytes >= requiredBytes + SPACE_MARGIN_BYTES
        }.getOrDefault(true)
    }

    private fun ensureVaultDirLocked() {
        if (!vaultDir.exists()) {
            vaultDir.mkdirs()
        }
        val nomedia = File(vaultDir, ".nomedia")
        if (!nomedia.exists()) {
            runCatching { nomedia.createNewFile() }
        }
    }

    private fun readIndexLocked(): List<VaultVideoItem> {
        if (!indexFile.exists()) return emptyList()
        return runCatching {
            val raw = indexFile.readText()
            if (raw.isBlank()) return emptyList()
            val array = JSONArray(raw)
            buildList {
                for (i in 0 until array.length()) {
                    val obj = array.getJSONObject(i)
                    add(
                        VaultVideoItem(
                            id = obj.getString("id"),
                            fileName = obj.getString("fileName"),
                            originalDisplayName = obj.getString("originalDisplayName"),
                            originalRelativePath = obj.optString("originalRelativePath", "Movies/Kumo/"),
                            durationMs = obj.optLong("durationMs", 0L),
                            width = obj.optInt("width", 0),
                            height = obj.optInt("height", 0),
                            sizeBytes = obj.optLong("sizeBytes", 0L),
                            mimeType = obj.optString("mimeType", "video/mp4"),
                            addedAtMs = obj.optLong("addedAtMs", System.currentTimeMillis())
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    private fun writeIndexLocked(items: List<VaultVideoItem>) {
        ensureVaultDirLocked()
        val array = JSONArray()
        items.forEach { item ->
            val obj = JSONObject().apply {
                put("id", item.id)
                put("fileName", item.fileName)
                put("originalDisplayName", item.originalDisplayName)
                put("originalRelativePath", item.originalRelativePath)
                put("durationMs", item.durationMs)
                put("width", item.width)
                put("height", item.height)
                put("sizeBytes", item.sizeBytes)
                put("mimeType", item.mimeType)
                put("addedAtMs", item.addedAtMs)
            }
            array.put(obj)
        }
        indexFile.writeText(array.toString())
    }

    companion object {
        private const val COPY_BUFFER_SIZE = 64 * 1024
        private const val SPACE_MARGIN_BYTES = 1024L * 1024L
        private const val VAULT_DIR_NAME = "kumo_vault"
        private const val VAULT_INDEX_FILE = "vault_index.json"
    }
}
