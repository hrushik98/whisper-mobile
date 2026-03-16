package com.whisper.mobile

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.whisper.mobile.data.ModelState
import com.whisper.mobile.ui.screens.DownloadScreen
import com.whisper.mobile.ui.screens.MainScreen
import com.whisper.mobile.ui.screens.SettingsScreen
import com.whisper.mobile.ui.theme.WhisperMobileTheme
import com.whisper.mobile.viewmodel.WhisperViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            WhisperMobileTheme {
                val navController = rememberNavController()
                val viewModel: WhisperViewModel = viewModel()
                val modelState by viewModel.modelState.collectAsState()

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    if (!granted) {
                        // Permission denied — ViewModel will handle this gracefully
                    }
                }

                LaunchedEffect(Unit) {
                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }

                val startDestination = when (modelState) {
                    is ModelState.Downloaded -> "main"
                    else -> "download"
                }

                NavHost(navController = navController, startDestination = startDestination) {
                    composable("download") {
                        DownloadScreen(
                            viewModel = viewModel,
                            onModelReady = {
                                navController.navigate("main") {
                                    popUpTo("download") { inclusive = true }
                                }
                            }
                        )
                    }
                    composable("main") {
                        MainScreen(
                            viewModel = viewModel,
                            onNavigateToSettings = {
                                navController.navigate("settings")
                            }
                        )
                    }
                    composable("settings") {
                        SettingsScreen(
                            viewModel = viewModel,
                            onBack = { navController.popBackStack() },
                            onModelDeleted = {
                                navController.navigate("download") {
                                    popUpTo("main") { inclusive = true }
                                }
                            }
                        )
                    }
                }
            }
        }
    }
}
