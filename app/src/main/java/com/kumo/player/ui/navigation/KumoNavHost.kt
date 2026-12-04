package com.kumo.player.ui.navigation

import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kumo.player.ui.library.FolderListScreen
import com.kumo.player.ui.library.VideoListScreen
import com.kumo.player.ui.player.PlayerScreen
import com.kumo.player.viewmodel.LibraryViewModel
import com.kumo.player.viewmodel.PlayerViewModel

private object Routes {
    const val FOLDERS = "folders"
    const val VIDEOS = "videos/{bucketId}"
    const val PLAYER = "player/{bucketId}/{videoIndex}"

    fun videos(bucketId: String): String = "videos/${Uri.encode(bucketId)}"
    fun player(bucketId: String, videoIndex: Int): String =
        "player/${Uri.encode(bucketId)}/$videoIndex"
}

@Composable
fun KumoNavHost(
    libraryViewModel: LibraryViewModel,
    isDarkTheme: Boolean,
    onToggleTheme: () -> Unit
) {
    val navController = rememberNavController()

    NavHost(
        navController = navController,
        startDestination = Routes.FOLDERS
    ) {
        composable(Routes.FOLDERS) {
            FolderListScreen(
                libraryViewModel = libraryViewModel,
                isDarkTheme = isDarkTheme,
                onToggleTheme = onToggleTheme,
                onFolderClick = { folder ->
                    navController.navigate(Routes.videos(folder.bucketId))
                }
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
                }
            )
        }

        composable(
            route = Routes.PLAYER,
            arguments = listOf(
                navArgument("bucketId") { type = NavType.StringType },
                navArgument("videoIndex") { type = NavType.IntType }
            )
        ) { backStackEntry ->
            val encodedBucketId = backStackEntry.arguments?.getString("bucketId").orEmpty()
            val bucketId = Uri.decode(encodedBucketId)
            val videoIndex = backStackEntry.arguments?.getInt("videoIndex") ?: 0
            val folder = libraryViewModel.getFolderById(bucketId)
            val playerViewModel: PlayerViewModel = viewModel()

            PlayerScreen(
                folderKey = bucketId,
                videos = folder?.videos.orEmpty(),
                initialIndex = videoIndex,
                viewModel = playerViewModel,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
