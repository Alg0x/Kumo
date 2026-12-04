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
import com.kumo.player.player.PinVerifyResult
import com.kumo.player.player.VaultPinManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.ceil

enum class VaultPinFlowMode {
    UNLOCK,
    SETUP_ENTER,
    SETUP_CONFIRM,
    CHANGE_VERIFY,
    CHANGE_ENTER,
    CHANGE_CONFIRM,
    DISABLE_VERIFY
}

data class VaultUiState(
    val isUnlocked: Boolean = false,
    val isAuthenticating: Boolean = false,
    val biometricEnabled: Boolean = true,
    val pinEnabled: Boolean = false,
    val pinFlowMode: VaultPinFlowMode = VaultPinFlowMode.UNLOCK,
    val enteredDigits: String = "",
    val pinError: String? = null,
    val shakeTrigger: Int = 0,
    val lockoutRemainingSeconds: Int = 0,
    val discreetMode: Boolean = false,
    val vaultVideos: List<VaultVideoItem> = emptyList(),
    val selectedIds: Set<String> = emptySet(),
    val isLoading: Boolean = false,
    val operationProgress: BatchOperationProgress? = null,
    val snackbarMessage: String? = null,
    val authErrorMessage: String? = null
) {
    val isAuthRequired: Boolean
        get() = biometricEnabled || pinEnabled

    val isSelectionMode: Boolean
        get() = selectedIds.isNotEmpty()
}

class VaultViewModel(application: Application) : AndroidViewModel(application) {

    private val vaultRepository = VaultRepository(application)
    private val preferences = LibraryPreferences(application)
    private val pinManager = VaultPinManager(application)

    private var pendingFirstPin: String = ""
    private var isVerifyingPin: Boolean = false
    private var lockoutTickerJob: Job? = null

    private val _uiState = MutableStateFlow(
        run {
            val bio = preferences.isVaultBiometricEnabled()
            val pin = pinManager.isPinConfigured()
            val authRequired = bio || pin
            VaultUiState(
                isUnlocked = !authRequired,
                biometricEnabled = bio,
                pinEnabled = pin,
                discreetMode = preferences.isVaultDiscreetMode()
            )
        }
    )
    val uiState: StateFlow<VaultUiState> = _uiState.asStateFlow()

    init {
        refreshLockoutTicker()
    }

    fun lockVault() {
        pendingFirstPin = ""
        isVerifyingPin = false
        _uiState.update { state ->
            if (state.isAuthRequired) {
                state.copy(
                    isUnlocked = false,
                    isAuthenticating = false,
                    vaultVideos = emptyList(),
                    selectedIds = emptySet(),
                    enteredDigits = "",
                    pinError = null,
                    pinFlowMode = VaultPinFlowMode.UNLOCK,
                    authErrorMessage = null
                )
            } else {
                state.copy(
                    isUnlocked = true,
                    isAuthenticating = false,
                    selectedIds = emptySet(),
                    enteredDigits = "",
                    pinError = null,
                    pinFlowMode = VaultPinFlowMode.UNLOCK,
                    authErrorMessage = null
                )
            }
        }
    }

    fun unlockDirectIfDisabled() {
        if (!_uiState.value.isAuthRequired) {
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
        if (current.isAuthenticating || current.isUnlocked || !current.biometricEnabled) return
        _uiState.update { it.copy(isAuthenticating = true, authErrorMessage = null) }

        BiometricAuthHelper.authenticate(
            activity = activity,
            onSuccess = {
                _uiState.update {
                    it.copy(
                        isUnlocked = true,
                        isAuthenticating = false,
                        enteredDigits = "",
                        pinError = null,
                        authErrorMessage = null
                    )
                }
                loadVaultVideos()
            },
            onFallbackNoSecurity = {
                _uiState.update { state ->
                    if (state.pinEnabled) {
                        state.copy(
                            isUnlocked = false,
                            isAuthenticating = false,
                            authErrorMessage = null,
                            snackbarMessage = "Usa tu PIN de 4 dígitos para desbloquear"
                        )
                    } else {
                        state.copy(
                            isUnlocked = true,
                            isAuthenticating = false,
                            authErrorMessage = null,
                            snackbarMessage = "Sin bloqueo biométrico o PIN configurado en el equipo"
                        )
                    }
                }
                if (_uiState.value.isUnlocked) {
                    loadVaultVideos()
                }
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

    fun onPinDigitInput(digit: Char) {
        if (digit !in '0'..'9' || isVerifyingPin) return
        val state = _uiState.value
        val lockoutApplies = state.pinFlowMode == VaultPinFlowMode.UNLOCK ||
            state.pinFlowMode == VaultPinFlowMode.CHANGE_VERIFY ||
            state.pinFlowMode == VaultPinFlowMode.DISABLE_VERIFY
        if (lockoutApplies && state.lockoutRemainingSeconds > 0) return
        if (state.enteredDigits.length >= 4) return

        val nextDigits = state.enteredDigits + digit
        _uiState.update {
            it.copy(enteredDigits = nextDigits, pinError = null)
        }
        if (nextDigits.length == 4) {
            handleCompletedPin(nextDigits, state.pinFlowMode)
        }
    }

    fun onPinBackspace() {
        if (isVerifyingPin) return
        _uiState.update { state ->
            if (state.enteredDigits.isEmpty()) state
            else state.copy(enteredDigits = state.enteredDigits.dropLast(1), pinError = null)
        }
    }

    fun startSetupPinFlow() {
        pendingFirstPin = ""
        _uiState.update {
            it.copy(
                pinFlowMode = VaultPinFlowMode.SETUP_ENTER,
                enteredDigits = "",
                pinError = null
            )
        }
    }

    fun startChangePinFlow() {
        pendingFirstPin = ""
        refreshLockoutTicker()
        _uiState.update {
            it.copy(
                pinFlowMode = VaultPinFlowMode.CHANGE_VERIFY,
                enteredDigits = "",
                pinError = null
            )
        }
    }

    fun startDisablePinFlow() {
        pendingFirstPin = ""
        refreshLockoutTicker()
        _uiState.update {
            it.copy(
                pinFlowMode = VaultPinFlowMode.DISABLE_VERIFY,
                enteredDigits = "",
                pinError = null
            )
        }
    }

    fun verifyPinFlowWithBiometrics(activity: FragmentActivity) {
        val current = _uiState.value
        if (!current.biometricEnabled || current.isAuthenticating) return
        if (current.pinFlowMode != VaultPinFlowMode.CHANGE_VERIFY &&
            current.pinFlowMode != VaultPinFlowMode.DISABLE_VERIFY
        ) return

        _uiState.update {
            it.copy(
                isAuthenticating = true,
                enteredDigits = "",
                pinError = null
            )
        }
        BiometricAuthHelper.authenticate(
            activity = activity,
            onSuccess = {
                if (!_uiState.value.isUnlocked) return@authenticate
                lockoutTickerJob?.cancel()
                if (current.pinFlowMode == VaultPinFlowMode.CHANGE_VERIFY) {
                    _uiState.update {
                        it.copy(
                            isAuthenticating = false,
                            pinFlowMode = VaultPinFlowMode.CHANGE_ENTER,
                            enteredDigits = "",
                            pinError = null,
                            lockoutRemainingSeconds = 0
                        )
                    }
                } else {
                    viewModelScope.launch {
                        pinManager.clearPin()
                        _uiState.update {
                            it.copy(
                                isAuthenticating = false,
                                pinEnabled = false,
                                pinFlowMode = VaultPinFlowMode.UNLOCK,
                                enteredDigits = "",
                                pinError = null,
                                lockoutRemainingSeconds = 0,
                                snackbarMessage = "PIN desactivado"
                            )
                        }
                    }
                }
            },
            onFallbackNoSecurity = {
                _uiState.update {
                    it.copy(
                        isAuthenticating = false,
                        pinError = "Usa tu PIN actual para verificar"
                    )
                }
            },
            onError = { msg ->
                _uiState.update {
                    it.copy(
                        isAuthenticating = false,
                        pinError = msg
                    )
                }
            },
            onCancelled = {
                _uiState.update { it.copy(isAuthenticating = false) }
            }
        )
    }

    fun cancelPinFlow() {
        pendingFirstPin = ""
        isVerifyingPin = false
        _uiState.update {
            it.copy(
                pinFlowMode = VaultPinFlowMode.UNLOCK,
                enteredDigits = "",
                pinError = null
            )
        }
    }

    private fun handleCompletedPin(pin: String, mode: VaultPinFlowMode) {
        when (mode) {
            VaultPinFlowMode.SETUP_ENTER -> {
                pendingFirstPin = pin
                _uiState.update {
                    it.copy(
                        pinFlowMode = VaultPinFlowMode.SETUP_CONFIRM,
                        enteredDigits = "",
                        pinError = null
                    )
                }
            }

            VaultPinFlowMode.CHANGE_ENTER -> {
                pendingFirstPin = pin
                _uiState.update {
                    it.copy(
                        pinFlowMode = VaultPinFlowMode.CHANGE_CONFIRM,
                        enteredDigits = "",
                        pinError = null
                    )
                }
            }

            VaultPinFlowMode.SETUP_CONFIRM,
            VaultPinFlowMode.CHANGE_CONFIRM -> {
                if (pin == pendingFirstPin) {
                    isVerifyingPin = true
                    viewModelScope.launch {
                        val saved = pinManager.setPin(pin)
                        isVerifyingPin = false
                        pendingFirstPin = ""
                        if (saved) {
                            _uiState.update {
                                it.copy(
                                    pinEnabled = true,
                                    pinFlowMode = VaultPinFlowMode.UNLOCK,
                                    enteredDigits = "",
                                    pinError = null,
                                    lockoutRemainingSeconds = 0,
                                    snackbarMessage = if (mode == VaultPinFlowMode.CHANGE_CONFIRM) {
                                        "PIN actualizado"
                                    } else {
                                        "PIN de Bóveda configurado"
                                    }
                                )
                            }
                        } else {
                            _uiState.update {
                                it.copy(
                                    enteredDigits = "",
                                    shakeTrigger = it.shakeTrigger + 1,
                                    pinError = "No se pudo guardar el PIN"
                                )
                            }
                        }
                    }
                } else {
                    pendingFirstPin = ""
                    val retryMode = if (mode == VaultPinFlowMode.CHANGE_CONFIRM) {
                        VaultPinFlowMode.CHANGE_ENTER
                    } else {
                        VaultPinFlowMode.SETUP_ENTER
                    }
                    _uiState.update {
                        it.copy(
                            pinFlowMode = retryMode,
                            enteredDigits = "",
                            shakeTrigger = it.shakeTrigger + 1,
                            pinError = "Los PIN no coinciden. Inténtalo de nuevo"
                        )
                    }
                }
            }

            VaultPinFlowMode.UNLOCK,
            VaultPinFlowMode.CHANGE_VERIFY,
            VaultPinFlowMode.DISABLE_VERIFY -> {
                isVerifyingPin = true
                viewModelScope.launch {
                    val result = pinManager.verifyPin(pin)
                    isVerifyingPin = false
                    when (result) {
                        is PinVerifyResult.Success -> {
                            when (mode) {
                                VaultPinFlowMode.UNLOCK -> {
                                    _uiState.update {
                                        it.copy(
                                            isUnlocked = true,
                                            enteredDigits = "",
                                            pinError = null,
                                            lockoutRemainingSeconds = 0,
                                            authErrorMessage = null
                                        )
                                    }
                                    loadVaultVideos()
                                }

                                VaultPinFlowMode.CHANGE_VERIFY -> {
                                    _uiState.update {
                                        it.copy(
                                            pinFlowMode = VaultPinFlowMode.CHANGE_ENTER,
                                            enteredDigits = "",
                                            pinError = null,
                                            lockoutRemainingSeconds = 0
                                        )
                                    }
                                }

                                VaultPinFlowMode.DISABLE_VERIFY -> {
                                    pinManager.clearPin()
                                    _uiState.update {
                                        it.copy(
                                            pinEnabled = false,
                                            pinFlowMode = VaultPinFlowMode.UNLOCK,
                                            enteredDigits = "",
                                            pinError = null,
                                            lockoutRemainingSeconds = 0,
                                            snackbarMessage = "PIN desactivado"
                                        )
                                    }
                                }

                                else -> Unit
                            }
                        }

                        is PinVerifyResult.Invalid -> {
                            _uiState.update {
                                it.copy(
                                    enteredDigits = "",
                                    shakeTrigger = it.shakeTrigger + 1,
                                    pinError = if (result.remainingAttempts > 0) {
                                        "PIN incorrecto (${result.remainingAttempts} intentos restantes)"
                                    } else {
                                        "PIN incorrecto"
                                    }
                                )
                            }
                        }

                        is PinVerifyResult.LockedOut -> {
                            val seconds = ceil(result.remainingMs / 1000.0).toInt().coerceAtLeast(1)
                            _uiState.update {
                                it.copy(
                                    enteredDigits = "",
                                    shakeTrigger = it.shakeTrigger + 1,
                                    lockoutRemainingSeconds = seconds,
                                    pinError = "Demasiados intentos fallidos"
                                )
                            }
                            refreshLockoutTicker()
                        }
                    }
                }
            }
        }
    }

    private fun refreshLockoutTicker() {
        val remainingMs = pinManager.getLockoutRemainingMs()
        if (remainingMs <= 0L) {
            lockoutTickerJob?.cancel()
            _uiState.update { it.copy(lockoutRemainingSeconds = 0) }
            return
        }
        lockoutTickerJob?.cancel()
        lockoutTickerJob = viewModelScope.launch {
            while (true) {
                val ms = pinManager.getLockoutRemainingMs()
                if (ms <= 0L) {
                    _uiState.update {
                        it.copy(lockoutRemainingSeconds = 0, pinError = null)
                    }
                    break
                }
                val secs = ceil(ms / 1000.0).toInt().coerceAtLeast(1)
                _uiState.update { it.copy(lockoutRemainingSeconds = secs) }
                delay(1_000L)
            }
        }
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

    override fun onCleared() {
        lockoutTickerJob?.cancel()
        super.onCleared()
    }
}
