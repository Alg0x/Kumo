package com.kumo.player.ui.library

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kumo.player.data.model.filterVideos
import com.kumo.player.data.model.sortVideos
import com.kumo.player.player.VideoShareUtils
import com.kumo.player.viewmodel.LibraryViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoListScreen(
    bucketId: String,
    libraryViewModel: LibraryViewModel,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onBack: () -> Unit,
    onVideoClick: (Int) -> Unit,
    miniPlayerBar: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val uiState by libraryViewModel.uiState.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }

    val folder = uiState.folders.firstOrNull { it.bucketId == bucketId }
    val rawVideos = folder?.videos.orEmpty()

    val sortedVideos = remember(rawVideos, uiState.sortOption, uiState.sortAscending) {
        sortVideos(rawVideos, uiState.sortOption, uiState.sortAscending)
    }
    var folderSearchQuery by remember { mutableStateOf("") }
    val displayedVideos = remember(sortedVideos, folderSearchQuery) {
        filterVideos(sortedVideos, folderSearchQuery)
    }

    var isSearchExpanded by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var showMoveSheet by remember { mutableStateOf(false) }

    val intentSenderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        libraryViewModel.onSystemIntentResult(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(bucketId) {
        libraryViewModel.clearSelection()
    }

    LaunchedEffect(uiState.pendingIntentSender) {
        val pending = uiState.pendingIntentSender ?: return@LaunchedEffect
        val request = IntentSenderRequest.Builder(pending.intentSender).build()
        runCatching {
            intentSenderLauncher.launch(request)
        }.onFailure {
            libraryViewModel.onSystemIntentResult(false)
        }
    }

    LaunchedEffect(uiState.snackbarMessage) {
        val msg = uiState.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        libraryViewModel.consumeSnackbarMessage()
    }

    BackHandler(enabled = uiState.isSelectionMode) {
        libraryViewModel.clearSelection()
    }

    val allDisplayedSelected = displayedVideos.isNotEmpty() &&
        displayedVideos.all { it.id in uiState.selectedVideoIds }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            Column {
                if (uiState.isSelectionMode) {
                    SelectionTopAppBar(
                        selectedCount = uiState.selectedVideoIds.size,
                        selectedTotalBytes = uiState.selectedTotalBytes,
                        allSelected = allDisplayedSelected,
                        onClearSelection = libraryViewModel::clearSelection,
                        onToggleSelectAll = { libraryViewModel.selectAllInFolder(displayedVideos) }
                    )
                } else {
                    TopAppBar(
                        title = {
                            Column {
                                Text(
                                    text = folder?.name ?: "Videos",
                                    style = MaterialTheme.typography.titleLarge,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (displayedVideos.isNotEmpty()) {
                                    Text(
                                        text = if (displayedVideos.size == 1) {
                                            "1 video"
                                        } else {
                                            "${displayedVideos.size} videos"
                                        },
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        },
                        navigationIcon = {
                            IconButton(onClick = onBack) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Volver",
                                    tint = MaterialTheme.colorScheme.onBackground
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = {
                                    isSearchExpanded = !isSearchExpanded
                                    if (!isSearchExpanded) {
                                        folderSearchQuery = ""
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "Buscar videos",
                                    tint = if (isSearchExpanded) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onBackground
                                    }
                                )
                            }
                            IconButton(
                                onClick = {
                                    val nextCols = if (uiState.gridColumns >= 4) 1 else uiState.gridColumns + 1
                                    libraryViewModel.setGridColumns(nextCols)
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (uiState.gridColumns == 1) {
                                            Icons.Rounded.ViewAgenda
                                        } else {
                                            Icons.Rounded.GridView
                                        },
                                        contentDescription = "Cambiar vista (${uiState.gridColumns} columnas)",
                                        tint = MaterialTheme.colorScheme.onBackground
                                    )
                                    Text(
                                        text = "${uiState.gridColumns}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier
                                            .align(Alignment.BottomEnd)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surface)
                                            .padding(horizontal = 3.dp)
                                    )
                                }
                            }
                            IconButton(onClick = { showSortSheet = true }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.Sort,
                                    contentDescription = "Ordenar",
                                    tint = MaterialTheme.colorScheme.onBackground
                                )
                            }
                            IconButton(onClick = onToggleTheme) {
                                Icon(
                                    imageVector = if (isDarkTheme) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                                    contentDescription = if (isDarkTheme) "Cambiar a modo claro" else "Cambiar a modo oscuro",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background
                        )
                    )

                    AnimatedVisibility(visible = isSearchExpanded) {
                        InlineSearchBar(
                            query = folderSearchQuery,
                            onQueryChange = { folderSearchQuery = it },
                            placeholder = "Buscar video en carpeta...",
                            onClose = {
                                folderSearchQuery = ""
                                isSearchExpanded = false
                            }
                        )
                    }
                }
            }
        },
        bottomBar = {
            if (miniPlayerBar != null) {
                AnimatedVisibility(
                    visible = !uiState.isSelectionMode,
                    enter = slideInVertically { it } + fadeIn(),
                    exit = slideOutVertically { it } + fadeOut()
                ) {
                    Box(modifier = Modifier.navigationBarsPadding()) {
                        miniPlayerBar()
                    }
                }
            }
        }
    ) { innerPadding ->
        PullToRefreshBox(
            isRefreshing = uiState.isLoading && displayedVideos.isNotEmpty(),
            onRefresh = libraryViewModel::refreshVideos,
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(innerPadding)
                .kumoPinchToZoom(haptic = haptic, onApplyPinchZoom = libraryViewModel::applyPinchZoom)
        ) {
            if (displayedVideos.isEmpty()) {
                Text(
                    text = if (folderSearchQuery.isNotBlank()) {
                        "Sin resultados para \"$folderSearchQuery\""
                    } else {
                        "Esta carpeta no tiene videos disponibles."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                val spacing = if (uiState.gridColumns >= 3) 6.dp else 10.dp
                LazyVerticalGrid(
                    columns = GridCells.Fixed(uiState.gridColumns),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = 10.dp,
                        bottom = if (uiState.isSelectionMode) 96.dp else 16.dp
                    ),
                    horizontalArrangement = Arrangement.spacedBy(spacing),
                    verticalArrangement = Arrangement.spacedBy(spacing),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(
                        items = displayedVideos,
                        key = { it.id }
                    ) { video ->
                        val isSelected = video.id in uiState.selectedVideoIds
                        val isFavorite = video.id in uiState.favoriteIds
                        val onItemClick = {
                            if (uiState.isSelectionMode) {
                                libraryViewModel.toggleVideoSelection(video.id)
                            } else {
                                val targetIndex = sortedVideos
                                    .indexOfFirst { it.id == video.id }
                                    .coerceAtLeast(0)
                                onVideoClick(targetIndex)
                            }
                        }
                        val onItemLongClick = {
                            if (!uiState.isSelectionMode) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            libraryViewModel.toggleVideoSelection(video.id)
                        }

                        if (uiState.gridColumns == 1) {
                            GooglePhotosVideoListRow(
                                video = video,
                                isSelectionMode = uiState.isSelectionMode,
                                isSelected = isSelected,
                                isFavorite = isFavorite,
                                onToggleFavorite = { libraryViewModel.toggleFavorite(video.id) },
                                onClick = onItemClick,
                                onLongClick = onItemLongClick,
                                modifier = Modifier.animateItem()
                            )
                        } else {
                            GooglePhotosVideoGridCard(
                                video = video,
                                gridColumns = uiState.gridColumns,
                                isSelectionMode = uiState.isSelectionMode,
                                isSelected = isSelected,
                                isFavorite = isFavorite,
                                onToggleFavorite = { libraryViewModel.toggleFavorite(video.id) },
                                onClick = onItemClick,
                                onLongClick = onItemLongClick,
                                modifier = Modifier.animateItem()
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(
                visible = uiState.isSelectionMode,
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut(),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 16.dp, start = 12.dp, end = 12.dp)
            ) {
                SelectionFloatingDock(
                    onMove = { showMoveSheet = true },
                    onShare = {
                        val selected = libraryViewModel.getSelectedVideos()
                        if (VideoShareUtils.shareVideos(context, selected)) {
                            libraryViewModel.clearSelection()
                        } else {
                            libraryViewModel.showSnackbar("No se pudieron compartir los videos")
                        }
                    },
                    onVault = { libraryViewModel.requestHideSelectedToVault(bucketId) },
                    onTrash = { libraryViewModel.requestTrashSelected(bucketId) }
                )
            }
        }
    }

    if (showSortSheet) {
        SortOptionsBottomSheet(
            currentOption = uiState.sortOption,
            currentAscending = uiState.sortAscending,
            onSelectSort = { option, ascending ->
                libraryViewModel.setSort(option, ascending)
                showSortSheet = false
            },
            onDismiss = { showSortSheet = false }
        )
    }

    if (showMoveSheet) {
        MoveToFolderBottomSheet(
            folders = uiState.folders.filter { it.bucketId != bucketId },
            onMoveToExisting = { target ->
                showMoveSheet = false
                libraryViewModel.requestMoveSelected(
                    bucketId = bucketId,
                    targetFolder = target,
                    newFolderName = null
                )
            },
            onCreateAndMove = { newName ->
                showMoveSheet = false
                libraryViewModel.requestMoveSelected(
                    bucketId = bucketId,
                    targetFolder = null,
                    newFolderName = newName
                )
            },
            onDismiss = { showMoveSheet = false }
        )
    }

    uiState.operationProgress?.let { progress ->
        BatchProgressDialog(progress = progress)
    }
}
