package com.kumo.player.viewmodel

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kumo.player.data.model.BatchOperationProgress
import com.kumo.player.data.model.PendingSystemAction
import com.kumo.player.data.model.VideoFolder
import com.kumo.player.data.model.VideoItem
import com.kumo.player.data.model.VideoSortOption
import com.kumo.player.data.model.computePinchColumns
import com.kumo.player.data.model.sortVideos
import com.kumo.player.data.preferences.LibraryPreferences
import com.kumo.player.data.repository.HideToVaultResult
import com.kumo.player.data.repository.MediaFileOperationsRepository
import com.kumo.player.data.repository.MediaStoreVideoRepository
import com.kumo.player.data.repository.MoveVideosResult
import com.kumo.player.data.repository.VaultRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryUiState(
    val isLoading: Boolean = false,
    val folders: List<VideoFolder> = emptyList(),
    val errorMessage: String? = null,
    val gridColumns: Int = 1,
    val sortOption: VideoSortOption = VideoSortOption.NAME,
    val sortAscending: Boolean = true,
    val searchQuery: String = "",
    val selectedVideoIds: Set<Long> = emptySet(),
    val selectedTotalBytes: Long = 0L,
    val operationProgress: BatchOperationProgress? = null,
    val pendingIntentSender: PendingSystemAction? = null,
    val snackbarMessage: String? = null,
    val vaultDiscreetMode: Boolean = false
) {
    val isSelectionMode: Boolean
        get() = selectedVideoIds.isNotEmpty()
}

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = MediaStoreVideoRepository(application)
    private val fileOpsRepository = MediaFileOperationsRepository(application)
    private val vaultRepository = VaultRepository(application)
    private val preferences = LibraryPreferences(application)

    private val _uiState = MutableStateFlow(
        LibraryUiState(
            gridColumns = preferences.getGridColumns(),
            sortOption = preferences.getSortOption(),
            sortAscending = preferences.isSortAscending(),
            vaultDiscreetMode = preferences.isVaultDiscreetMode()
        )
    )
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    fun refreshVideos() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching {
                repository.getVideoFolders()
            }.onSuccess { folders ->
                _uiState.update { state ->
                    val validIds = folders.flatMap { f -> f.videos.map { it.id } }.toSet()
                    val filteredSelected = state.selectedVideoIds.intersect(validIds)
                    state.copy(
                        isLoading = false,
                        folders = folders,
                        errorMessage = null,
                        selectedVideoIds = filteredSelected,
                        selectedTotalBytes = computeSelectedBytes(folders, filteredSelected)
                    )
                }
            }.onFailure { throwable ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        errorMessage = throwable.localizedMessage ?: "Error al escanear videos"
                    )
                }
            }
        }
    }

    fun refreshSettings() {
        _uiState.update {
            it.copy(
                gridColumns = preferences.getGridColumns(),
                sortOption = preferences.getSortOption(),
                sortAscending = preferences.isSortAscending(),
                vaultDiscreetMode = preferences.isVaultDiscreetMode()
            )
        }
    }

    fun getFolderById(bucketId: String): VideoFolder? {
        return _uiState.value.folders.firstOrNull { it.bucketId == bucketId }
    }

    fun getSortedVideosInFolder(bucketId: String): List<VideoItem> {
        val folder = getFolderById(bucketId) ?: return emptyList()
        val state = _uiState.value
        return sortVideos(folder.videos, state.sortOption, state.sortAscending)
    }

    fun setGridColumns(columns: Int) {
        val clamped = columns.coerceIn(1, 4)
        preferences.setGridColumns(clamped)
        _uiState.update { it.copy(gridColumns = clamped) }
    }

    fun applyPinchZoom(zoomFactor: Float): Boolean {
        val current = _uiState.value.gridColumns
        val updated = computePinchColumns(current, zoomFactor)
        if (updated == current) return false
        setGridColumns(updated)
        return true
    }

    fun setSort(option: VideoSortOption, ascending: Boolean) {
        preferences.setSortOption(option)
        preferences.setSortAscending(ascending)
        _uiState.update {
            it.copy(sortOption = option, sortAscending = ascending)
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun toggleVideoSelection(videoId: Long) {
        _uiState.update { state ->
            val next = if (videoId in state.selectedVideoIds) {
                state.selectedVideoIds - videoId
            } else {
                state.selectedVideoIds + videoId
            }
            state.copy(
                selectedVideoIds = next,
                selectedTotalBytes = computeSelectedBytes(state.folders, next)
            )
        }
    }

    fun selectAllInFolder(videos: List<VideoItem>) {
        val ids = videos.map { it.id }.toSet()
        if (ids.isEmpty()) return
        _uiState.update { state ->
            val allSelected = ids.all { it in state.selectedVideoIds }
            val next = if (allSelected) {
                state.selectedVideoIds - ids
            } else {
                state.selectedVideoIds + ids
            }
            state.copy(
                selectedVideoIds = next,
                selectedTotalBytes = computeSelectedBytes(state.folders, next)
            )
        }
    }

    fun clearSelection() {
        _uiState.update {
            it.copy(selectedVideoIds = emptySet(), selectedTotalBytes = 0L)
        }
    }

    fun requestMoveSelected(
        bucketId: String,
        targetFolder: VideoFolder?,
        newFolderName: String?
    ) {
        val selectedVideos = resolveSelectedVideosInFolder(bucketId)
        if (selectedVideos.isEmpty()) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    operationProgress = BatchOperationProgress(
                        current = 0,
                        total = selectedVideos.size,
                        label = "Preparando movimiento..."
                    )
                )
            }

            val result = fileOpsRepository.moveVideos(
                videos = selectedVideos,
                targetFolder = targetFolder,
                newFolderName = newFolderName,
                onProgress = { progress ->
                    _uiState.update { it.copy(operationProgress = progress) }
                }
            )

            result.onSuccess { moveResult ->
                when (moveResult) {
                    is MoveVideosResult.Completed -> {
                        val msg = if (moveResult.movedCount == 0) {
                            "Los videos ya están en la carpeta seleccionada"
                        } else {
                            "${moveResult.movedCount} video(s) movido(s)"
                        }
                        _uiState.update {
                            it.copy(
                                operationProgress = null,
                                selectedVideoIds = emptySet(),
                                selectedTotalBytes = 0L,
                                snackbarMessage = msg
                            )
                        }
                        refreshVideos()
                    }

                    is MoveVideosResult.RequiresSystemDelete -> {
                        _uiState.update {
                            it.copy(
                                operationProgress = null,
                                pendingIntentSender = PendingSystemAction(
                                    intentSender = moveResult.intentSender,
                                    onSuccess = {
                                        clearSelection()
                                        refreshVideos()
                                    },
                                    onCancelOrFail = {
                                        fileOpsRepository.rollbackCreatedUris(moveResult.createdUris)
                                    },
                                    successMessage = "${moveResult.movedCount} video(s) movido(s)",
                                    cancelMessage = "Movimiento cancelado, cambios revertidos"
                                )
                            )
                        }
                    }
                }
            }.onFailure { throwable ->
                _uiState.update {
                    it.copy(
                        operationProgress = null,
                        snackbarMessage = throwable.localizedMessage ?: "Error al mover videos"
                    )
                }
                refreshVideos()
            }
        }
    }

    fun requestTrashSelected(bucketId: String) {
        val selectedVideos = resolveSelectedVideosInFolder(bucketId)
        if (selectedVideos.isEmpty()) return

        viewModelScope.launch {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val uris = selectedVideos.map { it.contentUri }
                val sender = fileOpsRepository.createTrashIntentSender(uris, trashed = true)
                if (sender == null) {
                    _uiState.update {
                        it.copy(snackbarMessage = "No se pudo solicitar mover a la papelera")
                    }
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        pendingIntentSender = PendingSystemAction(
                            intentSender = sender,
                            onSuccess = {
                                clearSelection()
                                refreshVideos()
                            },
                            successMessage = "${selectedVideos.size} video(s) enviado(s) a la papelera",
                            cancelMessage = "Operación cancelada"
                        )
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        operationProgress = BatchOperationProgress(
                            current = 0,
                            total = selectedVideos.size,
                            label = "Moviendo a papelera..."
                        )
                    )
                }
                val result = fileOpsRepository.moveToLegacyTrash(
                    videos = selectedVideos,
                    onProgress = { progress ->
                        _uiState.update { it.copy(operationProgress = progress) }
                    }
                )
                result.onSuccess { count ->
                    _uiState.update {
                        it.copy(
                            operationProgress = null,
                            selectedVideoIds = emptySet(),
                            selectedTotalBytes = 0L,
                            snackbarMessage = "$count video(s) enviado(s) a la papelera"
                        )
                    }
                    refreshVideos()
                }.onFailure { throwable ->
                    _uiState.update {
                        it.copy(
                            operationProgress = null,
                            snackbarMessage = throwable.localizedMessage
                                ?: "Error al mover a la papelera"
                        )
                    }
                    refreshVideos()
                }
            }
        }
    }

    fun requestHideSelectedToVault(bucketId: String) {
        val selectedVideos = resolveSelectedVideosInFolder(bucketId)
        if (selectedVideos.isEmpty()) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    operationProgress = BatchOperationProgress(
                        current = 0,
                        total = selectedVideos.size,
                        label = "Preparando Bóveda..."
                    )
                )
            }

            val result = vaultRepository.hideVideosToVault(
                videos = selectedVideos,
                onProgress = { progress ->
                    _uiState.update { it.copy(operationProgress = progress) }
                }
            )

            result.onSuccess { hideResult ->
                when (hideResult) {
                    is HideToVaultResult.Completed -> {
                        _uiState.update {
                            it.copy(
                                operationProgress = null,
                                selectedVideoIds = emptySet(),
                                selectedTotalBytes = 0L,
                                snackbarMessage = "${hideResult.hiddenCount} video(s) guardado(s) en Bóveda"
                            )
                        }
                        refreshVideos()
                    }

                    is HideToVaultResult.RequiresSystemDelete -> {
                        _uiState.update {
                            it.copy(
                                operationProgress = null,
                                pendingIntentSender = PendingSystemAction(
                                    intentSender = hideResult.intentSender,
                                    onSuccess = {
                                        clearSelection()
                                        refreshVideos()
                                    },
                                    onCancelOrFail = {
                                        vaultRepository.rollbackHiddenVideos(hideResult.createdItems)
                                    },
                                    successMessage = "${hideResult.createdItems.size} video(s) guardado(s) en Bóveda",
                                    cancelMessage = "Bóveda cancelada, archivos restaurados"
                                )
                            )
                        }
                    }
                }
            }.onFailure { throwable ->
                _uiState.update {
                    it.copy(
                        operationProgress = null,
                        snackbarMessage = throwable.localizedMessage ?: "Error al ocultar en Bóveda"
                    )
                }
                refreshVideos()
            }
        }
    }

    fun onSystemIntentResult(ok: Boolean) {
        val action = _uiState.value.pendingIntentSender ?: return
        _uiState.update { it.copy(pendingIntentSender = null) }

        viewModelScope.launch {
            if (ok) {
                runCatching { action.onSuccess() }
                if (action.successMessage.isNotBlank()) {
                    _uiState.update { it.copy(snackbarMessage = action.successMessage) }
                }
            } else {
                runCatching { action.onCancelOrFail() }
                if (action.cancelMessage.isNotBlank()) {
                    _uiState.update { it.copy(snackbarMessage = action.cancelMessage) }
                }
            }
        }
    }

    fun consumeSnackbarMessage() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    private fun resolveSelectedVideosInFolder(bucketId: String): List<VideoItem> {
        val selectedIds = _uiState.value.selectedVideoIds
        val folderVideos = getFolderById(bucketId)?.videos.orEmpty()
        return folderVideos.filter { it.id in selectedIds }
    }

    private fun computeSelectedBytes(
        folders: List<VideoFolder>,
        selectedIds: Set<Long>
    ): Long {
        if (selectedIds.isEmpty()) return 0L
        return folders
            .asSequence()
            .flatMap { it.videos.asSequence() }
            .filter { it.id in selectedIds }
            .distinctBy { it.id }
            .sumOf { it.sizeBytes.coerceAtLeast(0L) }
    }
}
