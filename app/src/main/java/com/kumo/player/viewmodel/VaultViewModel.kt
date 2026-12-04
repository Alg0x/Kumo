package com.kumo.player.viewmodel

import android.app.Application
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.kumo.player.data.model.BatchOperationProgress
import com.kumo.player.data.model.VaultVideoItem
import com.kumo.player.data.model.VideoItem
import com.kumo.player.data.preferences.LibraryPreferences
import com.kumo.player.data.repository.VaultRepository
import com.kumo.player.player.BiometricAuthHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class VaultUiState(
    val isUnlocked: Boolean = false,
    val isAuthenticating: Boolean = false,
    val biometricEnabled: Boolean = true,
    val discreetMode: Boolean = false,
    val vaultVideos: List<VaultVideoItem> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val isLoading: Boolean = false,
    val operationProgress: BatchOperationProgress? = null,
    val snackbarMessage: String? = null,
    val authErrorMessage: String? = null
) {
    val isSelectionMode: Boolean
        get() = selectedIds.isNotEmpty()
}

class VaultViewModel(application: Application) : AndroidViewModel(application) {

    private val vaultRepository = VaultRepository(application)
    private val preferences = LibraryPreferences(application)

    private val _uiState = MutableStateFlow(
        VaultUiState(
            isUnlocked = !preferences.isVaultBiometricEnabled(),
            biometricEnabled = preferences.isVaultBiometricEnabled(),
            discreetMode = preferences.isVaultDiscreetMode()
        )
    )
    val uiState: StateFlow<VaultUiState> = _uiState.asStateFlow()

    fun lockVault() {
        _uiState.update {
            it.copy(
                isUnlocked = !it.biometricEnabled,
                isAuthenticating = false,
                vaultVideos = if (it.biometricEnabled) emptyList() else it.vaultVideos,
                selectedIds = emptySet(),
                authErrorMessage = null
            )
        }
    }

    fun unlockDirectIfDisabled() {
        if (!_uiState.value.biometricEnabled) {
            _uiState.update {
                it.copy(
                    isUnlocked = true,
                    isAuthenticating = false,
                    authErrorMessage = null
                )
            }
            loadVaultVideos()
        }
    }

    fun unlockWithBiometrics(activity: FragmentActivity) {
        val current = _uiState.value
        if (current.isAuthenticating || current.isUnlocked) return
        _uiState.update { it.copy(isAuthenticating = true, authErrorMessage = null) }

        BiometricAuthHelper.authenticate(
            activity = activity,
            onSuccess = {
                _uiState.update {
                    it.copy(
                        isUnlocked = true,
                        isAuthenticating = false,
                        authErrorMessage = null
                    )
                }
                loadVaultVideos()
            },
            onFallbackNoSecurity = {
                _uiState.update {
                    it.copy(
                        isUnlocked = true,
                        isAuthenticating = false,
                        authErrorMessage = null,
                        snackbarMessage = "Sin bloqueo biométrico o PIN configurado en el equipo"
                    )
                }
                loadVaultVideos()
            },
            onError = { errorMsg ->
                _uiState.update {
                    it.copy(
                        isUnlocked = false,
                        isAuthenticating = false,
                        authErrorMessage = errorMsg
                    )
                }
            },
            onCancelled = {
                _uiState.update {
                    it.copy(
                        isUnlocked = false,
                        isAuthenticating = false,
                        authErrorMessage = null
                    )
                }
            }
        )
    }

    fun toggleBiometricEnabled() {
        val next = !_uiState.value.biometricEnabled
        preferences.setVaultBiometricEnabled(next)
        _uiState.update { it.copy(biometricEnabled = next) }
    }

    fun toggleDiscreetMode() {
        val next = !_uiState.value.discreetMode
        preferences.setVaultDiscreetMode(next)
        _uiState.update { it.copy(discreetMode = next) }
    }

    fun loadVaultVideos() {
        viewModelScope.launch {
            _uiState.update { it.copy(isLoading = true) }
            runCatching {
                vaultRepository.loadVaultVideos()
            }.onSuccess { videos ->
                _uiState.update { state ->
                    val validIds = videos.map { it.id }.toSet()
                    state.copy(
                        isLoading = false,
                        vaultVideos = videos,
                        selectedIds = state.selectedIds.intersect(validIds)
                    )
                }
            }.onFailure { throwable ->
                _uiState.update {
                    it.copy(
                        isLoading = false,
                        snackbarMessage = throwable.localizedMessage ?: "Error al cargar Bóveda"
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
            val allIds = state.vaultVideos.map { it.id }.toSet()
            val allSelected = allIds.isNotEmpty() && state.selectedIds.containsAll(allIds)
            state.copy(selectedIds = if (allSelected) emptySet() else allIds)
        }
    }

    fun clearSelection() {
        _uiState.update { it.copy(selectedIds = emptySet()) }
    }

    fun restoreSelected() {
        val selected = _uiState.value.vaultVideos.filter { it.id in _uiState.value.selectedIds }
        if (selected.isEmpty()) return

        viewModelScope.launch {
            _uiState.update {
                it.copy(
                    operationProgress = BatchOperationProgress(
                        current = 0,
                        total = selected.size,
                        label = "Restaurando de Bóveda..."
                    )
                )
            }
            val result = vaultRepository.restoreFromVault(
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
                        snackbarMessage = "$count video(s) restaurado(s) a la biblioteca"
                    )
                }
                loadVaultVideos()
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

    fun deleteSelectedPermanently() {
        val selected = _uiState.value.vaultVideos.filter { it.id in _uiState.value.selectedIds }
        if (selected.isEmpty()) return

        viewModelScope.launch {
            val result = vaultRepository.deleteFromVaultPermanently(selected)
            result.onSuccess { count ->
                _uiState.update {
                    it.copy(
                        selectedIds = emptySet(),
                        snackbarMessage = "$count video(s) eliminado(s) definitivamente"
                    )
                }
                loadVaultVideos()
            }.onFailure { throwable ->
                _uiState.update {
                    it.copy(
                        snackbarMessage = throwable.localizedMessage ?: "Error al eliminar"
                    )
                }
            }
        }
    }

    fun getPlayableVideos(): List<VideoItem> {
        return _uiState.value.vaultVideos.map { it.toVideoItem(vaultRepository.vaultDir) }
    }

    fun consumeSnackbarMessage() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun clearAuthError() {
        _uiState.update { it.copy(authErrorMessage = null) }
    }
}
