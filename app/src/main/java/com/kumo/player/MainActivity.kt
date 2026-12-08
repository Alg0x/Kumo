package com.kumo.player

import android.Manifest
import android.app.PictureInPictureParams
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Rational
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kumo.player.player.PipUtils
import com.kumo.player.ui.library.PermissionScreen
import com.kumo.player.ui.navigation.KumoNavHost
import com.kumo.player.ui.theme.KumoTheme
import com.kumo.player.viewmodel.LibraryViewModel
import com.kumo.player.viewmodel.ThemeViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

class MainActivity : FragmentActivity() {

    private val _isInPipMode = MutableStateFlow(false)
    val isInPipMode: StateFlow<Boolean> = _isInPipMode.asStateFlow()

    private var isPipEligible: Boolean = false
    private var pipVideoWidth: Int = 0
    private var pipVideoHeight: Int = 0

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )
        super.onCreate(savedInstanceState)

        val requiredPermissions = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> {
                arrayOf(Manifest.permission.READ_MEDIA_VIDEO)
            }
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> {
                arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
            else -> {
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE
                )
            }
        }

        setContent {
            val themeViewModel: ThemeViewModel = viewModel()
            val isDarkTheme by themeViewModel.isDarkTheme.collectAsStateWithLifecycle()

            DisposableEffect(isDarkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = if (isDarkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    },
                    navigationBarStyle = if (isDarkTheme) {
                        SystemBarStyle.dark(Color.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT)
                    }
                )
                onDispose {}
            }

            KumoTheme(darkTheme = isDarkTheme) {
                val lifecycleOwner = LocalLifecycleOwner.current
                var hasPermission by remember {
                    mutableStateOf(arePermissionsGranted(requiredPermissions))
                }
                var hasRequestedOnce by remember { mutableStateOf(false) }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { results ->
                    hasRequestedOnce = true
                    hasPermission = results.values.all { it } ||
                        arePermissionsGranted(requiredPermissions)
                }

                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            hasPermission = arePermissionsGranted(requiredPermissions)
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose {
                        lifecycleOwner.lifecycle.removeObserver(observer)
                    }
                }

                if (hasPermission) {
                    val libraryViewModel: LibraryViewModel = viewModel()
                    LaunchedEffect(Unit) {
                        libraryViewModel.refreshVideos()
                    }
                    KumoNavHost(
                        libraryViewModel = libraryViewModel,
                        isDarkTheme = isDarkTheme,
                        onToggleTheme = themeViewModel::toggleTheme
                    )
                } else {
                    val showRationale = requiredPermissions.any { permission ->
                        ActivityCompat.shouldShowRequestPermissionRationale(this, permission)
                    }
                    val permanentlyDenied = hasRequestedOnce && !showRationale

                    PermissionScreen(
                        permanentlyDenied = permanentlyDenied,
                        isDarkTheme = isDarkTheme,
                        onToggleTheme = themeViewModel::toggleTheme,
                        onRequestPermission = {
                            permissionLauncher.launch(requiredPermissions)
                        },
                        onOpenAppSettings = {
                            val intent = Intent(
                                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                Uri.fromParts("package", packageName, null)
                            )
                            startActivity(intent)
                        }
                    )
                }
            }
        }
    }

    fun updatePipConfig(eligible: Boolean, videoWidth: Int, videoHeight: Int) {
        isPipEligible = eligible
        pipVideoWidth = videoWidth
        pipVideoHeight = videoHeight

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val (w, h) = PipUtils.computePipAspectRatio(videoWidth, videoHeight)
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(w, h))
                .setAutoEnterEnabled(eligible)
                .build()
            runCatching { setPictureInPictureParams(params) }
        }
    }

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (Build.VERSION.SDK_INT in Build.VERSION_CODES.O until Build.VERSION_CODES.S && isPipEligible) {
            val (w, h) = PipUtils.computePipAspectRatio(pipVideoWidth, pipVideoHeight)
            val params = PictureInPictureParams.Builder()
                .setAspectRatio(Rational(w, h))
                .build()
            runCatching { enterPictureInPictureMode(params) }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        _isInPipMode.value = isInPictureInPictureMode
    }

    private fun arePermissionsGranted(permissions: Array<String>): Boolean {
        return permissions.all { permission ->
            ContextCompat.checkSelfPermission(this, permission) ==
                PackageManager.PERMISSION_GRANTED
        }
    }
}
