package com.kumo.player.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kumo.player.data.model.VideoFolder
import com.kumo.player.data.repository.MediaStoreVideoRepository
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryUiState(
    val isLoading: Boolean = false,
    val folders: List<VideoFolder> = emptyList(),
    val errorMessage: String? = null
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = MediaStoreVideoRepository(application)

    private val _uiState = MutableStateFlow(LibraryUiState())
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    fun refreshVideos() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            runCatching {
                repository.getVideoFolders()
            }.onSuccess { folders ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        folders = folders,
                        errorMessage = null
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

    fun getFolderById(bucketId: String): VideoFolder? {
        return _uiState.value.folders.firstOrNull { it.bucketId == bucketId }
    }
}
