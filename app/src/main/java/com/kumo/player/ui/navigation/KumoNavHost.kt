package com.kumo.player.ui.navigation

import android.net.Uri
import android.os.Build
import android.view.WindowManager
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kumo.player.MainActivity
import com.kumo.player.data.model.ALL_VIDEOS_BUCKET_ID
import com.kumo.player.data.model.FAVORITES_BUCKET_ID
import com.kumo.player.data.model.VaultVideoItem
import com.kumo.player.ui.library.FavoritesScreen
import com.kumo.player.ui.library.HomeScreen
import com.kumo.player.ui.library.TrashScreen
import com.kumo.player.ui.library.VaultScreen
import com.kumo.player.ui.library.VideoListScreen
import com.kumo.player.ui.player.KumoMiniPlayerBar
import com.kumo.player.ui.player.PlayerScreen
import com.kumo.player.ui.player.SystemUiUtils.findActivity
import com.kumo.player.viewmodel.LibraryViewModel
import com.kumo.player.viewmodel.PlayerViewModel
import com.kumo.player.viewmodel.TrashViewModel
import com.kumo.player.viewmodel.VaultViewModel
import kotlinx.coroutines.flow.MutableStateFlow

private object Routes {
    const val HOME = "home"
    const val VIDEOS = "videos/{bucketId}"
    const val PLAYER = "player/{bucketId}/{videoIndex}?shuffle={shuffle}"
    const val PLAYER_RESUME = "player_resume"
    const val FAVORITES = "favorites"
    const val TRASH = "trash"
    const val VAULT = "vault"
    const val VAULT_PLAYER = "vault_player/{videoIndex}"

    fun videos(bucketId: String): String = "videos/${Uri.encode(bucketId)}"
    fun player(bucketId: String, videoIndex: Int, shuffle: Boolean = false): String =
        "player/${Uri.encode(bucketId)}/$videoIndex?shuffle=$shuffle"
    fun vaultPlayer(videoIndex: Int): String = "vault_player/$videoIndex"

    fun isVaultRoute(route: String?): Boolean {
        return route == VAULT || route?.startsWith("vault_player/") == true
    }

    fun isPlayerRoute(route: String?): Boolean {
        return route == PLAYER_RESUME ||
            route?.startsWith("player/") == true ||
            route?.startsWith("vault_player/") == true
    }
}

@Composable
fun KumoNavHost(
    libraryViewModel: LibraryViewModel,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit
) {
    val navController = rememberNavController()
    val vaultViewModel: VaultViewModel = viewModel()
    val sharedPlayerViewModel: PlayerViewModel = viewModel()
    val sharedPlayerState by sharedPlayerViewModel.uiState.collectAsStateWithLifecycle()
    val libraryState by libraryViewModel.uiState.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val mainActivity = activity as? MainActivity
    val fallbackPipFlow = remember { MutableStateFlow(false) }
    val isInPipMode by (mainActivity?.isInPipMode ?: fallbackPipFlow).collectAsStateWithLifecycle()
    val localLifecycleOwner = LocalLifecycleOwner.current
    val activityLifecycleOwner = (activity as? LifecycleOwner) ?: localLifecycleOwner

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route
    val currentRouteState by rememberUpdatedState(currentRoute)

    LaunchedEffect(activity, currentRoute) {
        if (Routes.isVaultRoute(currentRoute)) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            sharedPlayerViewModel.stopAndDismiss()
        } else {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            vaultViewModel.lockVault()
        }
    }

    LaunchedEffect(libraryState.hasLoadedOnce, libraryState.allVideos, sharedPlayerState.currentVideo?.id) {
        if (libraryState.hasLoadedOnce && !Routes.isVaultRoute(currentRoute)) {
            sharedPlayerViewModel.validateActiveVideoExists(libraryState.allVideos)
        }
    }

    DisposableEffect(activity) {
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    DisposableEffect(activityLifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                if (Routes.isVaultRoute(currentRouteState)) {
                    vaultViewModel.lockVault()
                }
                val activeInPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
                    activity?.isInPictureInPictureMode == true
                if (!Routes.isPlayerRoute(currentRouteState) && !activeInPip) {
                    sharedPlayerViewModel.onHostPause()
                }
            }
        }
        activityLifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            activityLifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    val showMiniPlayer = sharedPlayerState.currentVideo != null &&
        !Routes.isPlayerRoute(currentRoute) &&
        !Routes.isVaultRoute(currentRoute) &&
        currentRoute != Routes.TRASH

    val miniPlayerBar: (@Composable () -> Unit)? = if (showMiniPlayer) {
        {
            KumoMiniPlayerBar(
                uiState = sharedPlayerState,
                onExpand = {
                    navController.navigate(Routes.PLAYER_RESUME) {
                        launchSingleTop = true
                    }
                },
                onTogglePlayPause = sharedPlayerViewModel::togglePlayPause,
                onPrevious = sharedPlayerViewModel::previousVideo,
                onNext = sharedPlayerViewModel::nextVideo,
                onScrubStart = sharedPlayerViewModel::onScrubStart,
                onScrubChange = sharedPlayerViewModel::onScrubChange,
                onScrubFinish = sharedPlayerViewModel::onScrubFinish,
                onClose = sharedPlayerViewModel::stopAndDismiss
            )
        }
    } else {
        null
    }

    NavHost(
        navController = navController,
        startDestination = Routes.HOME
    ) {
        composable(Routes.HOME) {
            HomeScreen(
                libraryViewModel = libraryViewModel,
                isDarkTheme = isDarkTheme,
                onToggleTheme = onToggleTheme,
                onFolderClick = { folder ->
                    navController.navigate(Routes.videos(folder.bucketId))
                },
                onVideoClick = { bucketId, index ->
                    navController.navigate(Routes.player(bucketId, index))
                },
                onOpenFavorites = {
                    navController.navigate(Routes.FAVORITES)
                },
                onOpenTrash = {
                    navController.navigate(Routes.TRASH)
                },
                onOpenVault = {
                    navController.navigate(Routes.VAULT)
                },
                onShufflePlayAll = {
                    val allVideos = libraryViewModel.getPlaylistForBucket(ALL_VIDEOS_BUCKET_ID)
                    if (allVideos.isNotEmpty()) {
                        val randomIndex = kotlin.random.Random.nextInt(allVideos.size)
                        navController.navigate(
                            Routes.player(
                                bucketId = ALL_VIDEOS_BUCKET_ID,
                                videoIndex = randomIndex,
                                shuffle = true
                            )
                        )
                    }
                },
                miniPlayerBar = miniPlayerBar
            )
        }

        composable(Routes.FAVORITES) {
            FavoritesScreen(
                libraryViewModel = libraryViewModel,
                onBack = { navController.popBackStack() },
                onVideoClick = { index ->
                    navController.navigate(Routes.player(FAVORITES_BUCKET_ID, index))
                },
                miniPlayerBar = miniPlayerBar
            )
        }

        composable(
            route = Routes.VIDEOS,
            arguments = listOf(
                navArgument("bucketId") { type = NavType.StringType }
            )
        ) { backStackEntry ->
            val encodedBucketId = backStackEntry.arguments?.getString("bucketId").orEmpty()
            val bucketId = Uri.decode(encodedBucketId)
            VideoListScreen(
                bucketId = bucketId,
                libraryViewModel = libraryViewModel,
                isDarkTheme = isDarkTheme,
                onToggleTheme = onToggleTheme,
                onBack = { navController.popBackStack() },
                onVideoClick = { index ->
                    navController.navigate(Routes.player(bucketId, index))
                },
                miniPlayerBar = miniPlayerBar
            )
        }

        composable(
            route = Routes.PLAYER,
            arguments = listOf(
                navArgument("bucketId") { type = NavType.StringType },
                navArgument("videoIndex") { type = NavType.IntType },
                navArgument("shuffle") {
                    type = NavType.BoolType
                    defaultValue = false
                }
            ),
            enterTransition = { fadeIn() + scaleIn(initialScale = 0.96f) },
            exitTransition = { fadeOut() },
            popEnterTransition = { fadeIn() },
            popExitTransition = { fadeOut() }
        ) { backStackEntry ->
            val encodedBucketId = backStackEntry.arguments?.getString("bucketId").orEmpty()
            val bucketId = Uri.decode(encodedBucketId)
            val videoIndex = backStackEntry.arguments?.getInt("videoIndex") ?: 0
            val forceShuffle = backStackEntry.arguments?.getBoolean("shuffle") ?: false
            val videos = remember(bucketId) { libraryViewModel.getPlaylistForBucket(bucketId) }

            PlayerScreen(
                folderKey = bucketId,
                videos = videos,
                initialIndex = videoIndex,
                viewModel = sharedPlayerViewModel,
                onBack = { navController.popBackStack() },
                isSecureMode = false,
                resumeCurrent = false,
                forceShuffle = forceShuffle,
                isInPipMode = isInPipMode,
                favoriteIds = libraryState.favoriteIds,
                onToggleFavorite = libraryViewModel::toggleFavorite
            )
        }

        composable(
            route = Routes.PLAYER_RESUME,
            enterTransition = { fadeIn() + scaleIn(initialScale = 0.96f) },
            exitTransition = { fadeOut() },
            popEnterTransition = { fadeIn() },
            popExitTransition = { fadeOut() }
        ) {
            val activeVideo = sharedPlayerState.currentVideo
            if (activeVideo == null) {
                LaunchedEffect(Unit) {
                    navController.popBackStack()
                }
            } else {
                val resumeVideos = remember(sharedPlayerState.playlist, activeVideo.id) {
                    sharedPlayerState.playlist.ifEmpty { listOf(activeVideo) }
                }
                val resumeIndex = remember(sharedPlayerState.currentIndex, resumeVideos.size) {
                    sharedPlayerState.currentIndex.coerceIn(0, (resumeVideos.size - 1).coerceAtLeast(0))
                }
                PlayerScreen(
                    folderKey = ALL_VIDEOS_BUCKET_ID,
                    videos = resumeVideos,
                    initialIndex = resumeIndex,
                    viewModel = sharedPlayerViewModel,
                    onBack = { navController.popBackStack() },
                    isSecureMode = false,
                    resumeCurrent = true,
                    isInPipMode = isInPipMode,
                    favoriteIds = libraryState.favoriteIds,
                    onToggleFavorite = libraryViewModel::toggleFavorite
                )
            }
        }

        composable(Routes.TRASH) {
            val trashViewModel: TrashViewModel = viewModel()
            TrashScreen(
                trashViewModel = trashViewModel,
                onBack = { navController.popBackStack() },
                onLibraryChanged = { libraryViewModel.refreshVideos() }
            )
        }

        composable(Routes.VAULT) {
            VaultScreen(
                vaultViewModel = vaultViewModel,
                onBack = { navController.popBackStack() },
                onVideoClick = { index ->
                    navController.navigate(Routes.vaultPlayer(index))
                },
                onLibraryChanged = {
                    libraryViewModel.refreshSettings()
                    libraryViewModel.refreshVideos()
                }
            )
        }

        composable(
            route = Routes.VAULT_PLAYER,
            arguments = listOf(
                navArgument("videoIndex") { type = NavType.IntType }
            ),
            enterTransition = { fadeIn() + scaleIn(initialScale = 0.96f) },
            exitTransition = { fadeOut() },
            popEnterTransition = { fadeIn() },
            popExitTransition = { fadeOut() }
        ) { backStackEntry ->
            val vaultState by vaultViewModel.uiState.collectAsStateWithLifecycle()
            if (vaultState.isAuthRequired && !vaultState.isUnlocked) {
                LaunchedEffect(Unit) {
                    navController.popBackStack()
                }
            } else {
                val videoIndex = backStackEntry.arguments?.getInt("videoIndex") ?: 0
                val videos = remember { vaultViewModel.getPlayableVideos() }
                val playerViewModel: PlayerViewModel = viewModel()

                PlayerScreen(
                    folderKey = VaultVideoItem.VAULT_BUCKET_ID,
                    videos = videos,
                    initialIndex = videoIndex,
                    viewModel = playerViewModel,
                    onBack = { navController.popBackStack() },
                    isSecureMode = true,
                    favoriteIds = emptySet(),
                    onToggleFavorite = null
                )
            }
        }
    }
}
