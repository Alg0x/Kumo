package com.kumo.player.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Deselect
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pin
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RadioButtonUnchecked
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SelectAll
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.kumo.player.data.model.VaultVideoItem
import com.kumo.player.ui.player.SystemUiUtils.findActivity
import com.kumo.player.ui.theme.KumoHudScrim
import com.kumo.player.ui.theme.KumoPlayerTextPrimary
import com.kumo.player.viewmodel.VaultPinFlowMode
import com.kumo.player.viewmodel.VaultViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VaultScreen(
    vaultViewModel: VaultViewModel,
    onBack: () -> Unit,
    onVideoClick: (Int) -> Unit,
    onLibraryChanged: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val fragmentActivity = activity as? FragmentActivity

    val uiState by vaultViewModel.uiState.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }

    var showSettingsDialog by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var hasPromptedThisLock by remember { mutableStateOf(false) }

    LaunchedEffect(
        uiState.isUnlocked,
        uiState.biometricEnabled,
        uiState.isAuthRequired,
        uiState.isAuthenticating
    ) {
        if (uiState.isUnlocked) {
            hasPromptedThisLock = false
            vaultViewModel.loadVaultVideos()
        } else if (!uiState.isAuthRequired) {
            vaultViewModel.unlockDirectIfDisabled()
        } else if (
            uiState.biometricEnabled &&
            !hasPromptedThisLock &&
            !uiState.isAuthenticating &&
            fragmentActivity != null
        ) {
            hasPromptedThisLock = true
            vaultViewModel.unlockWithBiometrics(fragmentActivity)
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        if (msg.contains("restaurado", ignoreCase = true)) {
            onLibraryChanged()
        }
        vaultViewModel.consumeSnackbarMessage()
    }

    val isConfiguringPin = uiState.isUnlocked && uiState.pinFlowMode != VaultPinFlowMode.UNLOCK

    BackHandler(enabled = isConfiguringPin) {
        vaultViewModel.cancelPinFlow()
    }

    BackHandler(enabled = !isConfiguringPin && uiState.isSelectionMode) {
        vaultViewModel.clearSelection()
    }

    BackHandler(enabled = !isConfiguringPin && !uiState.isSelectionMode) {
        vaultViewModel.lockVault()
        onBack()
    }

    val allSelected = uiState.vaultVideos.isNotEmpty() &&
        uiState.vaultVideos.all { it.id in uiState.selectedIds }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            if (uiState.isUnlocked && uiState.isSelectionMode && !isConfiguringPin) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { vaultViewModel.clearSelection() }) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Salir de selección",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    },
                    title = {
                        Text(
                            text = "${uiState.selectedIds.size} seleccionado(s)",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    },
                    actions = {
                        TextButton(onClick = { vaultViewModel.selectAll() }) {
                            Icon(
                                imageVector = if (allSelected) {
                                    Icons.Rounded.Deselect
                                } else {
                                    Icons.Rounded.SelectAll
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (allSelected) "Deseleccionar" else "Todo",
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "Bóveda",
                                style = MaterialTheme.typography.titleLarge,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            if (uiState.isUnlocked && !isConfiguringPin) {
                                Text(
                                    text = "${uiState.vaultVideos.size} video(s) protegido(s)",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    navigationIcon = {
                        IconButton(
                            onClick = {
                                if (isConfiguringPin) {
                                    vaultViewModel.cancelPinFlow()
                                } else {
                                    vaultViewModel.lockVault()
                                    onBack()
                                }
                            }
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                contentDescription = "Volver",
                                tint = MaterialTheme.colorScheme.onBackground
                            )
                        }
                    },
                    actions = {
                        if (uiState.isUnlocked && !isConfiguringPin) {
                            IconButton(onClick = { showSettingsDialog = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.Settings,
                                    contentDescription = "Ajustes de Bóveda",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )
            }
        },
        bottomBar = {
            if (uiState.isUnlocked && uiState.isSelectionMode && !isConfiguringPin) {
                Surface(
                    color = MaterialTheme.colorScheme.surface,
                    tonalElevation = 6.dp,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Button(
                            onClick = { vaultViewModel.restoreSelected() },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Restore,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Restaurar")
                        }

                        OutlinedButton(
                            onClick = { showDeleteConfirm = true },
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteForever,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Eliminar")
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
        ) {
            when {
                !uiState.isUnlocked -> {
                    if (uiState.pinEnabled) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            VaultPinKeypad(
                                title = "Bóveda protegida",
                                subtitle = uiState.authErrorMessage
                                    ?: "Ingresa tu PIN de 4 dígitos para acceder",
                                enteredDigits = uiState.enteredDigits,
                                pinError = uiState.pinError,
                                shakeTrigger = uiState.shakeTrigger,
                                lockoutRemainingSeconds = uiState.lockoutRemainingSeconds,
                                showBiometricButton = uiState.biometricEnabled && fragmentActivity != null,
                                onDigitClick = vaultViewModel::onPinDigitInput,
                                onBackspaceClick = vaultViewModel::onPinBackspace,
                                onBiometricClick = {
                                    vaultViewModel.clearAuthError()
                                    fragmentActivity?.let { vaultViewModel.unlockWithBiometrics(it) }
                                }
                            )
                        }
                    } else {
                        LockedVaultView(
                            errorMessage = uiState.authErrorMessage,
                            isAuthenticating = uiState.isAuthenticating,
                            onUnlockClick = {
                                vaultViewModel.clearAuthError()
                                if (fragmentActivity != null) {
                                    vaultViewModel.unlockWithBiometrics(fragmentActivity)
                                } else {
                                    vaultViewModel.unlockDirectIfDisabled()
                                }
                            },
                            modifier = Modifier.align(Alignment.Center)
                        )
                    }
                }

                isConfiguringPin -> {
                    val (flowTitle, flowSubtitle) = when (uiState.pinFlowMode) {
                        VaultPinFlowMode.SETUP_ENTER ->
                            "Configurar PIN" to "Elige un PIN de 4 dígitos para proteger tu Bóveda"
                        VaultPinFlowMode.SETUP_CONFIRM ->
                            "Confirma tu PIN" to "Vuelve a ingresar los 4 dígitos"
                        VaultPinFlowMode.CHANGE_VERIFY ->
                            "Verifica tu identidad" to "Ingresa tu PIN actual para cambiarlo"
                        VaultPinFlowMode.CHANGE_ENTER ->
                            "Nuevo PIN" to "Ingresa el nuevo PIN de 4 dígitos"
                        VaultPinFlowMode.CHANGE_CONFIRM ->
                            "Confirma el nuevo PIN" to "Vuelve a ingresar los 4 dígitos"
                        VaultPinFlowMode.DISABLE_VERIFY ->
                            "Desactivar PIN" to "Ingresa tu PIN actual para eliminarlo"
                        VaultPinFlowMode.UNLOCK -> "" to null
                    }
                    val allowBioInVerify = (uiState.pinFlowMode == VaultPinFlowMode.CHANGE_VERIFY ||
                        uiState.pinFlowMode == VaultPinFlowMode.DISABLE_VERIFY) &&
                        uiState.biometricEnabled &&
                        fragmentActivity != null

                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(vertical = 20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        VaultPinKeypad(
                            title = flowTitle,
                            subtitle = flowSubtitle,
                            enteredDigits = uiState.enteredDigits,
                            pinError = uiState.pinError,
                            shakeTrigger = uiState.shakeTrigger,
                            lockoutRemainingSeconds = uiState.lockoutRemainingSeconds,
                            showBiometricButton = allowBioInVerify,
                            onDigitClick = vaultViewModel::onPinDigitInput,
                            onBackspaceClick = vaultViewModel::onPinBackspace,
                            onBiometricClick = {
                                fragmentActivity?.let {
                                    vaultViewModel.verifyPinFlowWithBiometrics(it)
                                }
                            }
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        TextButton(onClick = vaultViewModel::cancelPinFlow) {
                            Text(
                                text = "Cancelar",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }

                uiState.isLoading && uiState.vaultVideos.isEmpty() -> {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                uiState.vaultVideos.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Text(
                            text = "Tu Bóveda está vacía",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Selecciona videos en tus carpetas y envíalos a Bóveda para ocultarlos del sistema.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                }

                else -> {
                    val playableVideos = remember(uiState.vaultVideos) {
                        vaultViewModel.getPlayableVideos()
                    }
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(
                            items = uiState.vaultVideos,
                            key = { _, item -> item.id }
                        ) { index, item ->
                            val isSelected = item.id in uiState.selectedIds
                            val modelUri = playableVideos.getOrNull(index)?.contentUri
                            VaultVideoRow(
                                item = item,
                                thumbnailModel = modelUri,
                                isSelectionMode = uiState.isSelectionMode,
                                isSelected = isSelected,
                                onClick = {
                                    if (uiState.isSelectionMode) {
                                        vaultViewModel.toggleSelection(item.id)
                                    } else {
                                        onVideoClick(index)
                                    }
                                },
                                onLongClick = {
                                    if (!uiState.isSelectionMode) {
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                    }
                                    vaultViewModel.toggleSelection(item.id)
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showSettingsDialog) {
        VaultSettingsDialog(
            biometricEnabled = uiState.biometricEnabled,
            pinEnabled = uiState.pinEnabled,
            discreetMode = uiState.discreetMode,
            onToggleBiometric = vaultViewModel::toggleBiometricEnabled,
            onToggleDiscreet = {
                vaultViewModel.toggleDiscreetMode()
                onLibraryChanged()
            },
            onSetupPin = {
                showSettingsDialog = false
                vaultViewModel.startSetupPinFlow()
            },
            onChangePin = {
                showSettingsDialog = false
                vaultViewModel.startChangePinFlow()
            },
            onDisablePin = {
                showSettingsDialog = false
                vaultViewModel.startDisablePinFlow()
            },
            onDismiss = { showSettingsDialog = false }
        )
    }

    if (showDeleteConfirm) {
        ConfirmDestructiveDialog(
            title = "Eliminar definitivamente",
            message = "Se eliminarán permanentemente ${uiState.selectedIds.size} video(s) de la Bóveda. Esta acción no se puede deshacer.",
            confirmLabel = "Eliminar",
            onConfirm = {
                showDeleteConfirm = false
                vaultViewModel.deleteSelectedPermanently()
            },
            onDismiss = { showDeleteConfirm = false }
        )
    }

    uiState.operationProgress?.let { progress ->
        BatchProgressDialog(progress = progress)
    }
}

@Composable
private fun LockedVaultView(
    errorMessage: String?,
    isAuthenticating: Boolean,
    onUnlockClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(38.dp)
            )
        }
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = "Bóveda protegida",
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.onBackground
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = errorMessage ?: "Verifica tu identidad para ver y reproducir tus videos ocultos.",
            style = MaterialTheme.typography.bodyMedium,
            color = if (errorMessage != null) {
                MaterialTheme.colorScheme.error
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onUnlockClick,
            enabled = !isAuthenticating,
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary
            )
        ) {
            Icon(
                imageVector = Icons.Rounded.Fingerprint,
                contentDescription = null,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(8.dp))
            Text("Desbloquear")
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun VaultVideoRow(
    item: VaultVideoItem,
    thumbnailModel: Any?,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val context = LocalContext.current
    val imageRequest = remember(context, thumbnailModel) {
        ImageRequest.Builder(context)
            .data(thumbnailModel)
            .diskCachePolicy(CachePolicy.DISABLED)
            .memoryCachePolicy(CachePolicy.DISABLED)
            .build()
    }
    val borderColor = if (isSelected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outline
    }
    val containerColor = if (isSelected) {
        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f)
    } else {
        MaterialTheme.colorScheme.surface
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(containerColor)
            .border(if (isSelected) 2.dp else 1.dp, borderColor, RoundedCornerShape(16.dp))
            .combinedClickable(
                onClick = onClick,
                onLongClick = onLongClick
            )
            .padding(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 112.dp, height = 68.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            AsyncImage(
                model = imageRequest,
                contentDescription = item.originalDisplayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (!isSelectionMode) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(26.dp)
                        .clip(CircleShape)
                        .background(KumoHudScrim),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = KumoPlayerTextPrimary,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            Text(
                text = item.formattedDuration,
                style = MaterialTheme.typography.labelSmall,
                color = KumoPlayerTextPrimary,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(KumoHudScrim)
                    .padding(horizontal = 5.dp, vertical = 2.dp)
            )
        }

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = item.originalDisplayName,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                KumoMetadataChip(text = item.resolutionLabel)
                KumoMetadataChip(text = item.formattedSize)
            }
        }

        if (isSelectionMode) {
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
                imageVector = if (isSelected) {
                    Icons.Rounded.CheckCircle
                } else {
                    Icons.Rounded.RadioButtonUnchecked
                },
                contentDescription = null,
                tint = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .size(22.dp)
                    .clip(CircleShape)
            )
        }
    }
}

@Composable
private fun VaultSettingsDialog(
    biometricEnabled: Boolean,
    pinEnabled: Boolean,
    discreetMode: Boolean,
    onToggleBiometric: () -> Unit,
    onToggleDiscreet: () -> Unit,
    onSetupPin: () -> Unit,
    onChangePin: () -> Unit,
    onDisablePin: () -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Text(
                text = "Ajustes de Bóveda",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Bloqueo biométrico",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Solicitar huella o credencial del sistema al entrar",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = biometricEnabled,
                        onCheckedChange = { onToggleBiometric() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Modo discreto",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "Oculta la tarjeta Bóveda en Biblioteca. Mantén pulsado el logo de Kumo para abrirla.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = discreetMode,
                        onCheckedChange = { onToggleDiscreet() },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                            checkedTrackColor = MaterialTheme.colorScheme.primary
                        )
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outline)

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Rounded.Pin,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = if (pinEnabled) "PIN de 4 dígitos activo" else "PIN de 4 dígitos",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }

                if (!pinEnabled) {
                    Button(
                        onClick = onSetupPin,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Configurar PIN")
                    }
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = onChangePin,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Cambiar PIN")
                        }
                        OutlinedButton(
                            onClick = onDisablePin,
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Desactivar")
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(
                    text = "Listo",
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    )
}
