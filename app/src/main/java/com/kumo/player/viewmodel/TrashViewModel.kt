package com.kumo.player.viewmodel

import android.app.Application
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kumo.player.data.model.BatchOperationProgress
import com.kumo.player.data.model.PendingSystemAction
import com.kumo.player.data.model.TrashVideoItem
import com.kumo.player.data.repository.MediaFileOperationsRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TrashUiState(
    val isLoading: Boolean = false,
    val trashedVideos: List<TrashVideoItem> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val operationProgress: BatchOperationProgress? = null,
    val pendingIntentSender: PendingSystemAction? = null,
    val snackbarMessage: String? = null
) {
    val isSelectionMode: Boolean
        get() = selectedIds.isNotEmpty()
}

class TrashViewModel(application: Application) : AndroidViewModel(application) {

    private val fileOpsRepository = MediaFileOperationsRepository(application)

    private val _uiState = MutableStateFlow(TrashUiState())
    val uiState: StateFlow<TrashUiState> = _uiState.asStateFlow()

    fun loadTrash() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            runCatching {
                fileOpsRepository.loadTrashedVideos()
            }.onSuccess { videos ->
                _uiState.update { state ->
                    val validIds = videos.map { it.id }.toSet()
                    state.copy(
                        isLoading = false,
                        trashedVideos = videos,
                        selectedIds = state.selectedIds.intersect(validIds)
                    )
                }
            }.onFailure { throwable ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        snackbarMessage = throwable.localizedMessage ?: "Error al cargar papelera"
                    )
                }
            }
        }
    }

    fun toggleSelection(id: String) {
        _uiState.update { state ->
            val next = if (id in state.selectedIds) {
                state.selectedIds - id
            } else {
                state.selectedIds + id
            }
            state.copy(selectedIds = next)
        }
    }

    fun selectAll() {
        _uiState.update { state ->
            val allIds = state.trashedVideos.map { it.id }.toSet()
            val allSelected = allIds.isNotEmpty() && state.selectedIds.containsAll(allIds)
            state.copy(selectedIds = if (allSelected) emptySet() else allIds)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedIds = emptySet()) }
    }

    fun restoreSelected() {
        val selected = _uiState.value.trashedVideos.filter { it.id in _uiState.value.selectedIds }
        if (selected.isEmpty()) return

        viewModelScope.launch {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val uris = selected.map { it.contentUri }
                val sender = fileOpsRepository.createTrashIntentSender(uris, trashed = false)
                if (sender == null) {
                    _uiState.update {
                        it.copy(snackbarMessage = "No se pudo solicitar la restauración")
                    }
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        pendingIntentSender = PendingSystemAction(
                            intentSender = sender,
                            onSuccess = {
                                clearSelection()
                                loadTrash()
                            },
                            successMessage = "${selected.size} video(s) restaurado(s)",
                            cancelMessage = "Restauración cancelada"
                        )
                    )
                }
            } else {
                _uiState.update {
                    it.copy(
                        operationProgress = BatchOperationProgress(
                            current = 0,
                            total = selected.size,
                            label = "Restaurando..."
                        )
                    )
                }
                val result = fileOpsRepository.restoreLegacyTrash(
                    items = selected,
                    onProgress = { progress ->
                        _uiState.update { it.copy(operationProgress = progress) }
                    }
                )
                result.onSuccess { count ->
                    _uiState.update {
                        it.copy(
                            operationProgress = null,
                            selectedIds = emptySet(),
                            snackbarMessage = "$count video(s) restaurado(s)"
                        )
                    }
                    loadTrash()
                }.onFailure { throwable ->
                    _uiState.update {
                        it.copy(
                            operationProgress = null,
                            snackbarMessage = throwable.localizedMessage ?: "Error al restaurar"
                        )
                    }
                }
            }
        }
    }

    fun deleteSelectedPermanently() {
        val selected = _uiState.value.trashedVideos.filter { it.id in _uiState.value.selectedIds }
        deleteItemsPermanently(selected)
    }

    fun emptyTrash() {
        val all = _uiState.value.trashedVideos
        deleteItemsPermanently(all)
    }

    private fun deleteItemsPermanently(items: List<TrashVideoItem>) {
        if (items.isEmpty()) return
        viewModelScope.launch {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val uris = items.map { it.contentUri }
                val sender = fileOpsRepository.createDeleteIntentSender(uris)
                if (sender == null) {
                    _uiState.update {
                        it.copy(snackbarMessage = "No se pudo solicitar el borrado definitivo")
                    }
                    return@launch
                }
                _uiState.update {
                    it.copy(
                        pendingIntentSender = PendingSystemAction(
                            intentSender = sender,
                            onSuccess = {
                                clearSelection()
                                loadTrash()
                            },
                            successMessage = "${items.size} video(s) eliminado(s) definitivamente",
                            cancelMessage = "Eliminación cancelada"
                        )
                    )
                }
            } else {
                val result = fileOpsRepository.deleteLegacyTrashPermanently(items)
                result.onSuccess { count ->
                    _uiState.update {
                        it.copy(
                            selectedIds = emptySet(),
                            snackbarMessage = "$count video(s) eliminado(s) definitivamente"
                        )
                    }
                    loadTrash()
                }.onFailure { throwable ->
                    _uiState.update {
                        it.copy(
                            snackbarMessage = throwable.localizedMessage
                                ?: "Error al eliminar definitivamente"
                        )
                    }
                }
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
}
