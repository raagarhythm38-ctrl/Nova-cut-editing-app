package com.example

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.example.novacut.core.NovaCutContainer
import com.example.novacut.core.configureAppCheck
import com.example.novacut.editor.AiStudioViewModel
import com.example.novacut.editor.EditorViewModel
import com.example.novacut.editor.HomeViewModel
import com.example.novacut.editor.SettingsViewModel
import com.example.novacut.media.VideoPreviewController
import com.example.novacut.settings.UserSettings
import com.example.novacut.ui.localization.LocalNovaCutStrings
import com.example.novacut.ui.localization.LocalizedStrings
import com.example.novacut.ui.screens.AiStudioScreen
import com.example.novacut.ui.screens.EditorScreen
import com.example.novacut.ui.screens.HomeScreen
import com.example.novacut.ui.screens.SettingsScreen
import com.example.novacut.ui.screens.TutorialsScreen
import com.example.ui.theme.NovaCutTheme

object NovaCutRoutes {
    const val HOME = "home"
    const val EDITOR = "editor/{projectId}"
    const val AI_STUDIO = "ai_studio?projectId={projectId}"
    const val SETTINGS = "settings"
    const val TUTORIALS = "tutorials"

    fun editor(projectId: String) = "editor/$projectId"
    fun aiStudio(projectId: String? = null) =
        if (projectId.isNullOrBlank()) "ai_studio" else "ai_studio?projectId=$projectId"
}

@UnstableApi
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or ViewModels
        configureAppCheck(this, intent)

        // STEP 2: Enable modern edge-to-edge dark cinema chrome
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT)
        )

        val container = NovaCutContainer.get(applicationContext)

        setContent {
            val settings by container.settingsRepository.settingsFlow
                .collectAsStateWithLifecycle(initialValue = UserSettings())
            val localizedStrings = remember(settings.language) {
                LocalizedStrings.forLanguage(settings.language)
            }

            CompositionLocalProvider(LocalNovaCutStrings provides localizedStrings) {
                NovaCutTheme(themeMode = settings.themeMode) {
                    NovaCutAppRoot(container = container, appContext = applicationContext)
                }
            }
        }
    }
}

@UnstableApi
@Composable
private fun NovaCutAppRoot(
    container: NovaCutContainer,
    appContext: android.content.Context
) {
    val navController = rememberNavController()

    val vmFactory = remember(container) {
        object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return when {
                    modelClass.isAssignableFrom(HomeViewModel::class.java) -> HomeViewModel(container) as T
                    modelClass.isAssignableFrom(SettingsViewModel::class.java) -> SettingsViewModel(container) as T
                    modelClass.isAssignableFrom(AiStudioViewModel::class.java) -> AiStudioViewModel(container) as T
                    modelClass.isAssignableFrom(EditorViewModel::class.java) -> EditorViewModel(
                        container = container,
                        previewController = VideoPreviewController(appContext)
                    ) as T
                    else -> throw IllegalArgumentException("Unknown ViewModel class: ${modelClass.name}")
                }
            }
        }
    }

    NavHost(
        navController = navController,
        startDestination = NovaCutRoutes.HOME
    ) {
        composable(NovaCutRoutes.HOME) {
            val homeVm: HomeViewModel = viewModel(factory = vmFactory)
            HomeScreen(
                viewModel = homeVm,
                onOpenProject = { id -> navController.navigate(NovaCutRoutes.editor(id)) },
                onOpenAiStudio = { navController.navigate(NovaCutRoutes.aiStudio()) },
                onOpenTutorials = { navController.navigate(NovaCutRoutes.TUTORIALS) },
                onOpenSettings = { navController.navigate(NovaCutRoutes.SETTINGS) }
            )
        }

        composable(
            route = NovaCutRoutes.EDITOR,
            arguments = listOf(navArgument("projectId") { type = NavType.StringType })
        ) { backStackEntry ->
            val projectId = backStackEntry.arguments?.getString("projectId") ?: return@composable
            val editorVm: EditorViewModel = viewModel(factory = vmFactory)
            EditorScreen(
                projectId = projectId,
                viewModel = editorVm,
                onNavigateBack = { navController.popBackStack() },
                onOpenAiStudio = { id -> navController.navigate(NovaCutRoutes.aiStudio(id)) }
            )
        }

        composable(
            route = NovaCutRoutes.AI_STUDIO,
            arguments = listOf(
                navArgument("projectId") {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                }
            )
        ) { backStackEntry ->
            val projectId = backStackEntry.arguments?.getString("projectId")
            val aiVm: AiStudioViewModel = viewModel(factory = vmFactory)
            AiStudioScreen(
                projectId = projectId,
                viewModel = aiVm,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(NovaCutRoutes.SETTINGS) {
            val settingsVm: SettingsViewModel = viewModel(factory = vmFactory)
            SettingsScreen(
                viewModel = settingsVm,
                onNavigateBack = { navController.popBackStack() }
            )
        }

        composable(NovaCutRoutes.TUTORIALS) {
            TutorialsScreen(
                onNavigateBack = { navController.popBackStack() }
            )
        }
    }
}
