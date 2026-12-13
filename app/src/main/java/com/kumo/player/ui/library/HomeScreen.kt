package com.kumo.player.ui.library

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Sort
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kumo.player.R
import com.kumo.player.data.model.ALL_VIDEOS_BUCKET_ID
import com.kumo.player.data.model.VideoFolder
import com.kumo.player.data.model.VideoItem
import com.kumo.player.data.model.VideoQuickFilter
import com.kumo.player.data.model.VideoSortOption
import com.kumo.player.data.model.filterFolders
import com.kumo.player.player.VideoShareUtils
import com.kumo.player.ui.theme.AmoledBlack
import com.kumo.player.ui.theme.KumoBrandPink
import com.kumo.player.ui.theme.LightBorder
import com.kumo.player.viewmodel.LibraryUiState
import com.kumo.player.viewmodel.LibraryViewModel

private enum class HomeTab(val label: String) {
    VIDEOS("Videos"),
    LIBRARY("Biblioteca")
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    libraryViewModel: LibraryViewModel,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit,
    onFolderClick: (VideoFolder) -> Unit,
    onVideoClick: (String, Int) -> Unit,
    onOpenFavorites: () -> Unit,
    onOpenTrash: () -> Unit,
    onOpenVault: () -> Unit,
    onShufflePlayAll: () -> Unit,
    miniPlayerBar: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val uiState by libraryViewModel.uiState.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTab by rememberSaveable { mutableStateOf(HomeTab.VIDEOS) }
    var isSearchExpanded by rememberSaveable { mutableStateOf(false) }
    var librarySearchQuery by rememberSaveable { mutableStateOf("") }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showSortSheet by remember { mutableStateOf(false) }
    var showMoveSheet by remember { mutableStateOf(false) }

    val videosGridState = rememberLazyGridState()
    val libraryGridState = rememberLazyGridState()

    val intentSenderLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        libraryViewModel.onSystemIntentResult(result.resultCode == Activity.RESULT_OK)
    }

    LaunchedEffect(Unit) {
        libraryViewModel.refreshSettings()
        libraryViewModel.refreshTrashCount()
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

    BackHandler(enabled = selectedTab == HomeTab.VIDEOS && uiState.isSelectionMode) {
        libraryViewModel.clearSelection()
    }

    val allDisplayedSelected = uiState.displayedAllVideos.isNotEmpty() &&
        uiState.displayedAllVideos.all { it.id in uiState.selectedVideoIds }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            Column {
                if (selectedTab == HomeTab.VIDEOS && uiState.isSelectionMode) {
                    SelectionTopAppBar(
                        selectedCount = uiState.selectedVideoIds.size,
                        selectedTotalBytes = uiState.selectedTotalBytes,
                        allSelected = allDisplayedSelected,
                        onClearSelection = libraryViewModel::clearSelection,
                        onToggleSelectAll = {
                            libraryViewModel.selectAllInFolder(uiState.displayedAllVideos)
                        }
                    )
                } else {
                    TopAppBar(
                        title = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                val logoShape = RoundedCornerShape(10.dp)
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .then(
                                            if (!isDarkTheme) {
                                                Modifier.shadow(elevation = 1.dp, shape = logoShape)
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .clip(logoShape)
                                        .background(AmoledBlack)
                                        .border(
                                            width = 1.dp,
                                            color = if (isDarkTheme) {
                                                KumoBrandPink.copy(alpha = 0.45f)
                                            } else {
                                                LightBorder
                                            },
                                            shape = logoShape
                                        )
                                        .combinedClickable(
                                            onClick = {},
                                            onLongClick = {
                                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                onOpenVault()
                                            }
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Image(
                                        painter = painterResource(id = R.drawable.ic_kumo_logo),
                                        contentDescription = "Kumo",
                                        modifier = Modifier.size(24.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(12.dp))
                                Text(
                                    text = "Kumo",
                                    style = MaterialTheme.typography.headlineSmall,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                            }
                        },
                        actions = {
                            IconButton(
                                onClick = {
                                    isSearchExpanded = !isSearchExpanded
                                    if (!isSearchExpanded) {
                                        libraryViewModel.setSearchQuery("")
                                        librarySearchQuery = ""
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Search,
                                    contentDescription = "Buscar",
                                    tint = if (isSearchExpanded) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onBackground
                                    }
                                )
                            }

                            if (selectedTab == HomeTab.VIDEOS) {
                                ViewColumnsToggleButton(
                                    columns = uiState.gridColumns,
                                    onClick = {
                                        val nextCols = if (uiState.gridColumns >= 4) 1 else uiState.gridColumns + 1
                                        libraryViewModel.setGridColumns(nextCols)
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                )
                                IconButton(onClick = { showSortSheet = true }) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Rounded.Sort,
                                        contentDescription = "Ordenar",
                                        tint = MaterialTheme.colorScheme.onBackground
                                    )
                                }
                            } else {
                                ViewColumnsToggleButton(
                                    columns = uiState.libraryGridColumns,
                                    onClick = {
                                        val nextCols = if (uiState.libraryGridColumns >= 3) {
                                            1
                                        } else {
                                            uiState.libraryGridColumns + 1
                                        }
                                        libraryViewModel.setLibraryGridColumns(nextCols)
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                )
                            }

                            Box {
                                IconButton(onClick = { showOverflowMenu = true }) {
                                    Icon(
                                        imageVector = Icons.Rounded.MoreVert,
                                        contentDescription = "Más opciones",
                                        tint = MaterialTheme.colorScheme.onBackground
                                    )
                                }
                                DropdownMenu(
                                    expanded = showOverflowMenu,
                                    onDismissRequest = { showOverflowMenu = false },
                                    containerColor = MaterialTheme.colorScheme.surface
                                ) {
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Star,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        },
                                        text = {
                                            Text("Favoritos (${uiState.favoriteVideos.size})")
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            onOpenFavorites()
                                        }
                                    )
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            Icon(
                                                imageVector = if (isDarkTheme) {
                                                    Icons.Rounded.LightMode
                                                } else {
                                                    Icons.Rounded.DarkMode
                                                },
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary
                                            )
                                        },
                                        text = {
                                            Text(if (isDarkTheme) "Tema claro" else "Tema oscuro")
                                        },
                                        onClick = {
                                            showOverflowMenu = false
                                            onToggleTheme()
                                        }
                                    )
                                    DropdownMenuItem(
                                        leadingIcon = {
                                            Icon(
                                                imageVector = Icons.Rounded.Refresh,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurface
                                            )
                                        },
                                        text = { Text("Actualizar biblioteca") },
                                        onClick = {
                                            showOverflowMenu = false
                                            libraryViewModel.refreshVideos()
                                        }
                                    )
                                }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = MaterialTheme.colorScheme.background
                        )
                    )

                    AnimatedVisibility(visible = isSearchExpanded) {
                        if (selectedTab == HomeTab.VIDEOS) {
                            InlineSearchBar(
                                query = uiState.searchQuery,
                                onQueryChange = libraryViewModel::setSearchQuery,
                                placeholder = "Buscar en todos los videos...",
                                onClose = {
                                    libraryViewModel.setSearchQuery("")
                                    librarySearchQuery = ""
                                    isSearchExpanded = false
                                }
                            )
                        } else {
                            InlineSearchBar(
                                query = librarySearchQuery,
                                onQueryChange = { librarySearchQuery = it },
                                placeholder = "Buscar carpeta...",
                                onClose = {
                                    libraryViewModel.setSearchQuery("")
                                    librarySearchQuery = ""
                                    isSearchExpanded = false
                                }
                            )
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            AnimatedVisibility(
                visible = selectedTab == HomeTab.VIDEOS &&
                    !uiState.isSelectionMode &&
                    uiState.displayedAllVideos.isNotEmpty(),
                enter = scaleIn() + fadeIn(),
                exit = scaleOut() + fadeOut()
            ) {
                val fabInteraction = remember { MutableInteractionSource() }
                FloatingActionButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onShufflePlayAll()
                    },
                    interactionSource = fabInteraction,
                    shape = RoundedCornerShape(20.dp),
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.pressScale(fabInteraction, pressedScale = 0.92f)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Shuffle,
                        contentDescription = "Reproducir todos en aleatorio",
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        },
        bottomBar = {
            AnimatedVisibility(
                visible = !(selectedTab == HomeTab.VIDEOS && uiState.isSelectionMode),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut()
            ) {
                Column(modifier = Modifier.fillMaxWidth()) {
                    miniPlayerBar?.invoke()
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 4.dp
                    ) {
                    NavigationBarItem(
                        selected = selectedTab == HomeTab.VIDEOS,
                        onClick = {
                            if (selectedTab != HomeTab.VIDEOS) {
                                libraryViewModel.clearSelection()
                                selectedTab = HomeTab.VIDEOS
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.VideoLibrary,
                                contentDescription = HomeTab.VIDEOS.label
                            )
                        },
                        label = { Text(HomeTab.VIDEOS.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
                    NavigationBarItem(
                        selected = selectedTab == HomeTab.LIBRARY,
                        onClick = {
                            if (selectedTab != HomeTab.LIBRARY) {
                                libraryViewModel.clearSelection()
                                selectedTab = HomeTab.LIBRARY
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Folder,
                                contentDescription = HomeTab.LIBRARY.label
                            )
                        },
                        label = { Text(HomeTab.LIBRARY.label) },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = MaterialTheme.colorScheme.primary,
                            selectedTextColor = MaterialTheme.colorScheme.primary,
                            indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                            unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    )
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
            when (selectedTab) {
                HomeTab.VIDEOS -> {
                    AllVideosTimelineTab(
                        uiState = uiState,
                        gridState = videosGridState,
                        haptic = haptic,
                        onRefresh = libraryViewModel::refreshVideos,
                        onSelectQuickFilter = libraryViewModel::setQuickFilter,
                        onApplyPinchZoom = libraryViewModel::applyPinchZoom,
                        onToggleFavorite = libraryViewModel::toggleFavorite,
                        onVideoTap = { video ->
                            if (uiState.isSelectionMode) {
                                libraryViewModel.toggleVideoSelection(video.id)
                            } else {
                                val index = uiState.displayedAllVideos
                                    .indexOfFirst { it.id == video.id }
                                    .coerceAtLeast(0)
                                onVideoClick(ALL_VIDEOS_BUCKET_ID, index)
                            }
                        },
                        onVideoLongPress = { video ->
                            if (!uiState.isSelectionMode) {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            }
                            libraryViewModel.toggleVideoSelection(video.id)
                        }
                    )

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
                            onVault = { libraryViewModel.requestHideSelectedToVault(ALL_VIDEOS_BUCKET_ID) },
                            onTrash = { libraryViewModel.requestTrashSelected(ALL_VIDEOS_BUCKET_ID) }
                        )
                    }
                }

                HomeTab.LIBRARY -> {
                    LibraryAlbumsTab(
                        uiState = uiState,
                        searchQuery = librarySearchQuery,
                        gridState = libraryGridState,
                        haptic = haptic,
                        onRefresh = libraryViewModel::refreshVideos,
                        onApplyPinchZoom = libraryViewModel::applyLibraryPinchZoom,
                        onOpenTrash = onOpenTrash,
                        onOpenVault = onOpenVault,
                        onFolderClick = onFolderClick
                    )
                }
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
            folders = uiState.folders,
            onMoveToExisting = { target ->
                showMoveSheet = false
                libraryViewModel.requestMoveSelected(
                    bucketId = ALL_VIDEOS_BUCKET_ID,
                    targetFolder = target,
                    newFolderName = null
                )
            },
            onCreateAndMove = { newName ->
                showMoveSheet = false
                libraryViewModel.requestMoveSelected(
                    bucketId = ALL_VIDEOS_BUCKET_ID,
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

@Composable
private fun ViewColumnsToggleButton(
    columns: Int,
    onClick: () -> Unit
) {
    IconButton(onClick = onClick) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = if (columns == 1) Icons.Rounded.ViewAgenda else Icons.Rounded.GridView,
                contentDescription = "Cambiar vista ($columns columnas)",
                tint = MaterialTheme.colorScheme.onBackground
            )
            Text(
                text = "$columns",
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
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AllVideosTimelineTab(
    uiState: LibraryUiState,
    gridState: LazyGridState,
    haptic: HapticFeedback,
    onRefresh: () -> Unit,
    onSelectQuickFilter: (VideoQuickFilter) -> Unit,
    onApplyPinchZoom: (Float) -> Boolean,
    onToggleFavorite: (Long) -> Unit,
    onVideoTap: (VideoItem) -> Unit,
    onVideoLongPress: (VideoItem) -> Unit
) {
    Column(modifier = Modifier.fillMaxSize()) {
        AnimatedVisibility(visible = !uiState.isSelectionMode) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(VideoQuickFilter.entries, key = { it.name }) { filter ->
                    val selected = filter == uiState.quickFilter
                    FilterChip(
                        selected = selected,
                        onClick = { onSelectQuickFilter(filter) },
                        label = {
                            Text(
                                text = filter.label,
                                style = MaterialTheme.typography.labelLarge
                            )
                        },
                        shape = CircleShape,
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                            labelColor = MaterialTheme.colorScheme.onSurfaceVariant
                        ),
                        border = null
                    )
                }
            }
        }

        PullToRefreshBox(
            isRefreshing = uiState.isLoading && uiState.allVideos.isNotEmpty(),
            onRefresh = onRefresh,
            modifier = Modifier
                .fillMaxSize()
                .kumoPinchToZoom(haptic = haptic, onApplyPinchZoom = onApplyPinchZoom)
        ) {
            when {
                uiState.isLoading && uiState.allVideos.isEmpty() -> {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                uiState.errorMessage != null && uiState.allVideos.isEmpty() -> {
                    Text(
                        text = uiState.errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp)
                    )
                }

                uiState.displayedAllVideos.isEmpty() -> {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.VideoLibrary,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(52.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = if (uiState.searchQuery.isNotBlank() || uiState.quickFilter != VideoQuickFilter.ALL) {
                                "Sin videos que coincidan con el filtro"
                            } else {
                                "No se encontraron videos locales"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                    }
                }

                else -> {
                    val spacing = if (uiState.gridColumns >= 3) 6.dp else 10.dp
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(uiState.gridColumns),
                        contentPadding = PaddingValues(
                            start = 16.dp,
                            end = 16.dp,
                            top = 6.dp,
                            bottom = if (uiState.isSelectionMode) {
                                112.dp
                            } else if (uiState.displayedAllVideos.isNotEmpty()) {
                                88.dp
                            } else {
                                16.dp
                            }
                        ),
                        horizontalArrangement = Arrangement.spacedBy(spacing),
                        verticalArrangement = Arrangement.spacedBy(spacing),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (uiState.sortOption == VideoSortOption.DATE && uiState.groupedAllVideos.isNotEmpty()) {
                            uiState.groupedAllVideos.forEach { section ->
                                item(
                                    key = "header_${section.title}",
                                    span = { GridItemSpan(maxLineSpan) }
                                ) {
                                    DateSectionHeader(
                                        title = section.title,
                                        modifier = Modifier.animateItem()
                                    )
                                }
                                items(
                                    items = section.videos,
                                    key = { it.id }
                                ) { video ->
                                    TimelineVideoGridItem(
                                        video = video,
                                        gridColumns = uiState.gridColumns,
                                        isSelectionMode = uiState.isSelectionMode,
                                        isSelected = video.id in uiState.selectedVideoIds,
                                        isFavorite = video.id in uiState.favoriteIds,
                                        onToggleFavorite = { onToggleFavorite(video.id) },
                                        onClick = { onVideoTap(video) },
                                        onLongClick = { onVideoLongPress(video) },
                                        modifier = Modifier.animateItem()
                                    )
                                }
                            }
                        } else {
                            items(
                                items = uiState.displayedAllVideos,
                                key = { it.id }
                            ) { video ->
                                TimelineVideoGridItem(
                                    video = video,
                                    gridColumns = uiState.gridColumns,
                                    isSelectionMode = uiState.isSelectionMode,
                                    isSelected = video.id in uiState.selectedVideoIds,
                                    isFavorite = video.id in uiState.favoriteIds,
                                    onToggleFavorite = { onToggleFavorite(video.id) },
                                    onClick = { onVideoTap(video) },
                                    onLongClick = { onVideoLongPress(video) },
                                    modifier = Modifier.animateItem()
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TimelineVideoGridItem(
    video: VideoItem,
    gridColumns: Int,
    isSelectionMode: Boolean,
    isSelected: Boolean,
    isFavorite: Boolean,
    onToggleFavorite: () -> Unit,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (gridColumns == 1) {
        GooglePhotosVideoListRow(
            video = video,
            isSelectionMode = isSelectionMode,
            isSelected = isSelected,
            isFavorite = isFavorite,
            onToggleFavorite = onToggleFavorite,
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = modifier
        )
    } else {
        GooglePhotosVideoGridCard(
            video = video,
            gridColumns = gridColumns,
            isSelectionMode = isSelectionMode,
            isSelected = isSelected,
            isFavorite = isFavorite,
            onToggleFavorite = onToggleFavorite,
            onClick = onClick,
            onLongClick = onLongClick,
            modifier = modifier
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun LibraryAlbumsTab(
    uiState: LibraryUiState,
    searchQuery: String,
    gridState: LazyGridState,
    haptic: HapticFeedback,
    onRefresh: () -> Unit,
    onApplyPinchZoom: (Float) -> Boolean,
    onOpenTrash: () -> Unit,
    onOpenVault: () -> Unit,
    onFolderClick: (VideoFolder) -> Unit
) {
    val displayedFolders = remember(uiState.folders, searchQuery) {
        filterFolders(uiState.folders, searchQuery)
    }

    PullToRefreshBox(
        isRefreshing = uiState.isLoading && uiState.folders.isNotEmpty(),
        onRefresh = onRefresh,
        modifier = Modifier
            .fillMaxSize()
            .kumoPinchToZoom(haptic = haptic, onApplyPinchZoom = onApplyPinchZoom)
    ) {
        val spacing = if (uiState.libraryGridColumns == 3) 8.dp else 12.dp
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(uiState.libraryGridColumns),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(spacing),
            verticalArrangement = Arrangement.spacedBy(spacing),
            modifier = Modifier.fillMaxSize()
        ) {
            item(
                key = "bento_utilities",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    BentoUtilityCard(
                        icon = Icons.Rounded.DeleteOutline,
                        title = "Papelera",
                        subtitle = if (uiState.trashCount == 1) {
                            "1 elemento"
                        } else {
                            "${uiState.trashCount} elementos"
                        },
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = onOpenTrash,
                        modifier = if (uiState.vaultDiscreetMode) {
                            Modifier.fillMaxWidth()
                        } else {
                            Modifier.weight(1f)
                        }
                    )
                    if (!uiState.vaultDiscreetMode) {
                        BentoUtilityCard(
                            icon = Icons.Rounded.Lock,
                            title = "Bóveda",
                            subtitle = "Videos privados",
                            accentColor = MaterialTheme.colorScheme.primary,
                            onClick = onOpenVault,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            item(
                key = "albums_section_header",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                Text(
                    text = "Carpetas",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(top = 6.dp, bottom = 2.dp)
                )
            }

            when {
                uiState.isLoading && uiState.folders.isEmpty() -> {
                    item(
                        key = "albums_loading",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }

                displayedFolders.isEmpty() -> {
                    item(
                        key = "albums_empty",
                        span = { GridItemSpan(maxLineSpan) }
                    ) {
                        Text(
                            text = if (searchQuery.isNotBlank()) {
                                "Sin carpetas para \"$searchQuery\""
                            } else {
                                "No hay carpetas de video disponibles"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(vertical = 28.dp)
                        )
                    }
                }

                else -> {
                    items(
                        items = displayedFolders,
                        key = { it.bucketId }
                    ) { folder ->
                        when (uiState.libraryGridColumns) {
                            1 -> FolderRowCard(
                                folder = folder,
                                onClick = { onFolderClick(folder) },
                                modifier = Modifier.animateItem()
                            )
                            3 -> FolderCompactCard(
                                folder = folder,
                                onClick = { onFolderClick(folder) },
                                modifier = Modifier.animateItem()
                            )
                            else -> AlbumGridCard(
                                folder = folder,
                                onClick = { onFolderClick(folder) },
                                modifier = Modifier.animateItem()
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BentoUtilityCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accentColor: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(18.dp)
    Surface(
        shape = shape,
        tonalElevation = 3.dp,
        shadowElevation = 2.dp,
        color = MaterialTheme.colorScheme.surface,
        modifier = modifier
            .pressScale(interactionSource)
            .clip(shape)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            MaterialTheme.colorScheme.surface
                        )
                    )
                )
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = onClick
                )
                .padding(14.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = title,
                        tint = accentColor,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
