package com.example

import android.graphics.Color as AndroidColor
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.ui.ApiSourcesScreen
import com.example.ui.ApiSourcesViewModel
import com.example.ui.EditorViewModel
import com.example.ui.MultiVoiceEditorScreen
import com.example.ui.UserManualScreen
import com.example.ui.theme.MyApplicationTheme

private const val ROUTE_EDITOR = "editor"
private const val ROUTE_API_SOURCES = "api_sources"
private const val ROUTE_USER_MANUAL = "user_manual"

class MainActivity : ComponentActivity() {
  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    enableEdgeToEdge(
      statusBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
      navigationBarStyle = SystemBarStyle.dark(AndroidColor.TRANSPARENT),
    )

    val app = application as VoxScriptApplication

    setContent {
      MyApplicationTheme {
        VoxScriptAppRoot(app = app)
      }
    }
  }
}

@Composable
private fun VoxScriptAppRoot(app: VoxScriptApplication) {
  val navController = rememberNavController()

  val editorViewModel: EditorViewModel =
    viewModel(
      factory =
        EditorViewModel.Factory(
          playbackController = app.playbackController,
          ttsRouter = app.ttsRouter,
          voicePresetRepository = app.voicePresetRepository,
          workspaceAutoSaveRepository = app.workspaceAutoSaveRepository,
          audioDownloadManager = app.audioDownloadManager,
          exportTempDir = app.cacheDir,
        ),
    )

  val apiSourcesViewModel: ApiSourcesViewModel =
    viewModel(
      factory =
        ApiSourcesViewModel.Factory(
          repository = app.providerConfigRepository,
          ttsRouter = app.ttsRouter,
          playbackController = app.playbackController,
          voicePresetRepository = app.voicePresetRepository,
        ),
    )

  val providerConfigs by apiSourcesViewModel.providerConfigs.collectAsStateWithLifecycle()

  // Keep EditorViewModel voices and router configs synchronized with persisted DataStore changes
  LaunchedEffect(providerConfigs) {
    editorViewModel.refreshVoicesAndProviders(providerConfigs)
  }

  NavHost(
    navController = navController,
    startDestination = ROUTE_EDITOR,
  ) {
    composable(ROUTE_EDITOR) {
      MultiVoiceEditorScreen(
        viewModel = editorViewModel,
        audioDownloadManager = app.audioDownloadManager,
        onOpenApiManager = {
          navController.navigate(ROUTE_API_SOURCES) {
            launchSingleTop = true
          }
        },
        onOpenHelpManual = {
          navController.navigate(ROUTE_USER_MANUAL) {
            launchSingleTop = true
          }
        },
      )
    }
    composable(ROUTE_API_SOURCES) {
      ApiSourcesScreen(
        viewModel = apiSourcesViewModel,
        onAssignVoiceToActiveSegment = { voice ->
          editorViewModel.assignVoiceToActiveSegment(voice.id)
        },
        onNavigateBack = { navController.popBackStack() },
        onOpenHelpManual = {
          navController.navigate(ROUTE_USER_MANUAL) {
            launchSingleTop = true
          }
        },
      )
    }
    composable(ROUTE_USER_MANUAL) {
      UserManualScreen(
        onNavigateBack = { navController.popBackStack() },
      )
    }
  }
}
