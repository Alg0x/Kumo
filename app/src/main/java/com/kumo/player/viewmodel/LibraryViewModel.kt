package com.kumo.player.viewmodel

import android.app.Application
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kumo.player.data.model.ALL_VIDEOS_BUCKET_ID
import com.kumo.player.data.model.BatchOperationProgress
import com.kumo.player.data.model.FAVORITES_BUCKET_ID
import com.kumo.player.data.model.PendingSystemAction
import com.kumo.player.data.model.VideoDateSection
import com.kumo.player.data.model.VideoFolder
import com.kumo.player.data.model.VideoItem
import com.kumo.player.data.model.VideoQuickFilter
import com.kumo.player.data.model.VideoSortOption
import com.kumo.player.data.model.computePinchColumns
import com.kumo.player.data.model.filterFavoriteVideos
import com.kumo.player.data.model.filterVideos
import com.kumo.player.data.model.filterVideosByQuickFilter
import com.kumo.player.data.model.groupVideosByDateSection
import com.kumo.player.data.model.sortVideos
import com.kumo.player.data.preferences.LibraryPreferences
import com.kumo.player.data.repository.HideToVaultResult
import com.kumo.player.data.repository.MediaFileOperationsRepository
import com.kumo.player.data.repository.MediaStoreVideoRepository
import com.kumo.player.data.repository.MoveVideosResult
import com.kumo.player.data.repository.VaultRepository
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryUiState(
    val isLoading: Boolean = false,
    val hasLoadedOnce: Boolean = false,
    val folders: List<VideoFolder> = emptyList(),
    val allVideos: List<VideoItem> = emptyList(),
    val quickFilter: VideoQuickFilter = VideoQuickFilter.ALL,
    val displayedAllVideos: List<VideoItem> = emptyList(),
    val groupedAllVideos: List<VideoDateSection> = emptyList(),
    val favoriteIds: Set<Long> = emptySet(),
    val favoriteVideos: List<VideoItem> = emptyList(),
    val trashCount: Int = 0,
    val errorMessage: String? = null,
    val gridColumns: Int = 1,
    val libraryGridColumns: Int = 2,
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
            libraryGridColumns = preferences.getLibraryGridColumns(),
            favoriteIds = preferences.getFavoriteVideoIds(),
            sortOption = preferences.getSortOption(),
            sortAscending = preferences.isSortAscending(),
            vaultDiscreetMode = preferences.isVaultDiscreetMode()
        )
    )
    val uiState: StateFlow<LibraryUiState> = _uiState.asStateFlow()

    private val mediaObserverUri: Uri = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
        MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
    } else {
        MediaStore.Video.Media.EXTERNAL_CONTENT_URI
    }
    private var observerRefreshJob: Job? = null
    private var refreshJob: Job? = null
    private val mediaContentObserver = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) {
            scheduleObserverRefresh()
        }

        override fun onChange(selfChange: Boolean, uri: Uri?) {
            scheduleObserverRefresh()
        }
    }

    init {
        runCatching {
            application.contentResolver.registerContentObserver(
                mediaObserverUri,
                true,
                mediaContentObserver
            )
        }
    }

    private fun scheduleObserverRefresh() {
        observerRefreshJob?.cancel()
        observerRefreshJob = viewModelScope.launch {
            delay(600L)
            refreshVideos()
        }
    }

    override fun onCleared() {
        super.onCleared()
        observerRefreshJob?.cancel()
        refreshJob?.cancel()
        runCatching {
            getApplication<Application>().contentResolver.unregisterContentObserver(mediaContentObserver)
        }
    }

    fun refreshVideos() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true, errorMessage = null) }
            val foldersDeferred = async { runCatching { repository.getVideoFolders() } }
            val trashDeferred = async { runCatching { fileOpsRepository.loadTrashedVideos().size } }

            val foldersResult = foldersDeferred.await()
            val trashCount = trashDeferred.await().getOrDefault(_uiState.value.trashCount)

            foldersResult.onSuccess { folders ->
                _uiState.update { state ->
                    val allVideos = folders.flatMap { it.videos }.distinctBy { it.id }
                    val validIds = allVideos.map { it.id }.toSet()
                    val filteredSelected = state.selectedVideoIds.intersect(validIds)
                    applyAllVideosTransforms(
                        state.copy(
                            isLoading = false,
                            hasLoadedOnce = true,
                            folders = folders,
                            allVideos = allVideos,
                            trashCount = trashCount,
                            errorMessage = null,
                            selectedVideoIds = filteredSelected,
                            selectedTotalBytes = computeSelectedBytes(allVideos, filteredSelected)
                        )
                    )
                }
            }.onFailure { throwable ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        trashCount = trashCount,
                        errorMessage = throwable.localizedMessage ?: "Error al escanear videos"
                    )
                }
            }
        }
    }

    fun refreshTrashCount() {
        viewModelScope.launch {
            val count = runCatching { fileOpsRepository.loadTrashedVideos().size }
                .getOrNull() ?: return@launch
            _uiState.update { it.copy(trashCount = count) }
        }
    }

    fun refreshSettings() {
        _uiState.update { state ->
            applyAllVideosTransforms(
                state.copy(
                    gridColumns = preferences.getGridColumns(),
                    libraryGridColumns = preferences.getLibraryGridColumns(),
                    favoriteIds = preferences.getFavoriteVideoIds(),
                    sortOption = preferences.getSortOption(),
                    sortAscending = preferences.isSortAscending(),
                    vaultDiscreetMode = preferences.isVaultDiscreetMode()
                )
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

    fun getPlaylistForBucket(bucketId: String): List<VideoItem> {
        return when (bucketId) {
            ALL_VIDEOS_BUCKET_ID -> _uiState.value.displayedAllVideos
            FAVORITES_BUCKET_ID -> _uiState.value.favoriteVideos
            else -> getSortedVideosInFolder(bucketId)
        }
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

    fun setLibraryGridColumns(columns: Int) {
        val clamped = columns.coerceIn(1, 3)
        preferences.setLibraryGridColumns(clamped)
        _uiState.update { it.copy(libraryGridColumns = clamped) }
    }

    fun applyLibraryPinchZoom(zoomFactor: Float): Boolean {
        val current = _uiState.value.libraryGridColumns
        val updated = computePinchColumns(current, zoomFactor, minCols = 1, maxCols = 3)
        if (updated == current) return false
        setLibraryGridColumns(updated)
        return true
    }

    fun toggleFavorite(videoId: Long) {
        _uiState.update { state ->
            val nextFavorites = if (videoId in state.favoriteIds) {
                state.favoriteIds - videoId
            } else {
                state.favoriteIds + videoId
            }
            preferences.setFavoriteVideoIds(nextFavorites)
            applyAllVideosTransforms(state.copy(favoriteIds = nextFavorites))
        }
    }

    fun removeSelectedFromFavorites() {
        val selected = _uiState.value.selectedVideoIds
        if (selected.isEmpty()) return
        _uiState.update { state ->
            val nextFavorites = state.favoriteIds - selected
            preferences.setFavoriteVideoIds(nextFavorites)
            applyAllVideosTransforms(
                state.copy(
                    favoriteIds = nextFavorites,
                    selectedVideoIds = emptySet(),
                    selectedTotalBytes = 0L,
                    snackbarMessage = "Quitado de Favoritos"
                )
            )
        }
    }

    fun setSort(option: VideoSortOption, ascending: Boolean) {
        preferences.setSortOption(option)
        preferences.setSortAscending(ascending)
        _uiState.update { state ->
            applyAllVideosTransforms(
                state.copy(sortOption = option, sortAscending = ascending)
            )
        }
    }

    fun setQuickFilter(filter: VideoQuickFilter) {
        _uiState.update { state ->
            applyAllVideosTransforms(state.copy(quickFilter = filter))
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { state ->
            applyAllVideosTransforms(state.copy(searchQuery = query))
        }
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
                selectedTotalBytes = computeSelectedBytes(state.allVideos, next)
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
                selectedTotalBytes = computeSelectedBytes(state.allVideos, next)
            )
        }
    }

    fun clearSelection() {
        _uiState.update {
            it.copy(selectedVideoIds = emptySet(), selectedTotalBytes = 0L)
        }
    }

    fun getSelectedVideos(): List<VideoItem> {
        val selectedIds = _uiState.value.selectedVideoIds
        if (selectedIds.isEmpty()) return emptyList()
        return _uiState.value.allVideos.filter { it.id in selectedIds }
    }

    fun showSnackbar(message: String) {
        _uiState.update { it.copy(snackbarMessage = message) }
    }

    fun requestMoveSelected(
        bucketId: String,
        targetFolder: VideoFolder?,
        newFolderName: String?
    ) {
        val selectedVideos = resolveSelectedVideosInBucket(bucketId)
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
                        migrateFavoriteIds(moveResult.movedIdPairs)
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
                                        migrateFavoriteIds(moveResult.movedIdPairs)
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
        val selectedVideos = resolveSelectedVideosInBucket(bucketId)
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
        val selectedVideos = resolveSelectedVideosInBucket(bucketId)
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

    private fun migrateFavoriteIds(idPairs: List<Pair<Long, Long>>) {
        if (idPairs.isEmpty()) return
        val mapping = idPairs.toMap()
        _uiState.update { state ->
            var changed = false
            val updatedFavorites = state.favoriteIds.map { favId ->
                val mapped = mapping[favId]
                if (mapped != null) {
                    changed = true
                    mapped
                } else {
                    favId
                }
            }.toSet()
            if (!changed) return@update state
            preferences.setFavoriteVideoIds(updatedFavorites)
            applyAllVideosTransforms(state.copy(favoriteIds = updatedFavorites))
        }
    }

    private fun applyAllVideosTransforms(state: LibraryUiState): LibraryUiState {
        val searched = filterVideos(state.allVideos, state.searchQuery)
        val quickFiltered = filterVideosByQuickFilter(searched, state.quickFilter)
        val sorted = sortVideos(quickFiltered, state.sortOption, state.sortAscending)
        val grouped = if (state.sortOption == VideoSortOption.DATE) {
            groupVideosByDateSection(sorted)
        } else {
            emptyList()
        }
        val favFiltered = filterFavoriteVideos(state.allVideos, state.favoriteIds)
        val favSorted = sortVideos(favFiltered, state.sortOption, state.sortAscending)
        return state.copy(
            displayedAllVideos = sorted,
            groupedAllVideos = grouped,
            favoriteVideos = favSorted
        )
    }

    private fun resolveSelectedVideosInBucket(bucketId: String): List<VideoItem> {
        val selectedIds = _uiState.value.selectedVideoIds
        val sourceVideos = when (bucketId) {
            ALL_VIDEOS_BUCKET_ID -> _uiState.value.allVideos
            FAVORITES_BUCKET_ID -> _uiState.value.favoriteVideos
            else -> getFolderById(bucketId)?.videos.orEmpty()
        }
        return sourceVideos.filter { it.id in selectedIds }
    }

    private fun computeSelectedBytes(
        allVideos: List<VideoItem>,
        selectedIds: Set<Long>
    ): Long {
        if (selectedIds.isEmpty()) return 0L
        return allVideos
            .asSequence()
            .filter { it.id in selectedIds }
            .sumOf { it.sizeBytes.coerceAtLeast(0L) }
    }
}
