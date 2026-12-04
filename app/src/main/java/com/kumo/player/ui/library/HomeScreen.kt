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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VideoLibrary
import androidx.compose.material.icons.rounded.ViewAgenda
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.kumo.player.R
import com.kumo.player.data.model.ALL_VIDEOS_BUCKET_ID
import com.kumo.player.data.model.VideoFolder
import com.kumo.player.data.model.VideoItem
import com.kumo.player.data.model.VideoQuickFilter
import com.kumo.player.data.model.VideoSortOption
import com.kumo.player.data.model.filterFolders
import com.kumo.player.player.PlaybackUtils
import com.kumo.player.ui.theme.KumoBrandPink
import com.kumo.player.ui.theme.KumoPlayerTextPrimary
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
    onOpenTrash: () -> Unit,
    onOpenVault: () -> Unit
) {
    val uiState by libraryViewModel.uiState.collectAsStateWithLifecycle()
    val haptic = LocalHapticFeedback.current
    val snackbarHostState = remember { SnackbarHostState() }

    var selectedTab by rememberSaveable { mutableStateOf(HomeTab.VIDEOS) }
    var isSearchExpanded by rememberSaveable { mutableStateOf(false) }
    var librarySearchQuery by rememberSaveable { mutableStateOf("") }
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
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(KumoBrandPink)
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
        bottomBar = {
            AnimatedVisibility(
                visible = !(selectedTab == HomeTab.VIDEOS && uiState.isSelectionMode),
                enter = slideInVertically { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut()
            ) {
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
                            .padding(bottom = 16.dp, start = 20.dp, end = 20.dp)
                    ) {
                        SelectionFloatingDock(
                            onMove = { showMoveSheet = true },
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
                        onRefresh = libraryViewModel::refreshVideos,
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AllVideosTimelineTab(
    uiState: LibraryUiState,
    gridState: LazyGridState,
    haptic: HapticFeedback,
    onRefresh: () -> Unit,
    onSelectQuickFilter: (VideoQuickFilter) -> Unit,
    onApplyPinchZoom: (Float) -> Boolean,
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
                            bottom = if (uiState.isSelectionMode) 96.dp else 16.dp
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
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (gridColumns == 1) {
        GooglePhotosVideoListRow(
            video = video,
            isSelectionMode = isSelectionMode,
            isSelected = isSelected,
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
    onRefresh: () -> Unit,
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
        modifier = Modifier.fillMaxSize()
    ) {
        LazyVerticalGrid(
            state = gridState,
            columns = GridCells.Fixed(2),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.fillMaxSize()
        ) {
            if (uiState.vaultDiscreetMode) {
                item(
                    key = "bento_trash",
                    span = { GridItemSpan(2) }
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
                        onClick = onOpenTrash
                    )
                }
            } else {
                item(key = "bento_trash") {
                    BentoUtilityCard(
                        icon = Icons.Rounded.DeleteOutline,
                        title = "Papelera",
                        subtitle = if (uiState.trashCount == 1) {
                            "1 elemento"
                        } else {
                            "${uiState.trashCount} elementos"
                        },
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = onOpenTrash
                    )
                }
                item(key = "bento_vault") {
                    BentoUtilityCard(
                        icon = Icons.Rounded.Lock,
                        title = "Bóveda",
                        subtitle = "Videos privados",
                        accentColor = MaterialTheme.colorScheme.primary,
                        onClick = onOpenVault
                    )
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
                        AlbumGridCard(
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

@Composable
private fun BentoUtilityCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accentColor: Color,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(18.dp)
    Surface(
        shape = shape,
        tonalElevation = 3.dp,
        shadowElevation = 2.dp,
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier
            .fillMaxWidth()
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

@Composable
private fun AlbumGridCard(
    folder: VideoFolder,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interactionSource = remember { MutableInteractionSource() }
    val shape = RoundedCornerShape(18.dp)

    Surface(
        shape = shape,
        tonalElevation = 2.dp,
        shadowElevation = 2.dp,
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = modifier
            .fillMaxWidth()
            .aspectRatio(1.1f)
            .pressScale(interactionSource)
            .clip(shape)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .clickable(
                    interactionSource = interactionSource,
                    indication = LocalIndication.current,
                    onClick = onClick
                )
        ) {
            if (folder.thumbnailUri != null) {
                AsyncImage(
                    model = folder.thumbnailUri,
                    contentDescription = folder.name,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Folder,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(40.dp)
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                        )
                    )
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = KumoPlayerTextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val countLabel = if (folder.videoCount == 1) "1 video" else "${folder.videoCount} videos"
                Text(
                    text = "$countLabel · ${PlaybackUtils.formatTime(folder.totalDurationMs)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = KumoPlayerTextPrimary.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}
