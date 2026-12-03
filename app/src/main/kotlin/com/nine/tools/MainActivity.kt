package com.nine.tools

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.nine.tools.core.common.AppLanguage
import com.nine.tools.core.common.OperationManager
import com.nine.tools.core.common.ThemeMode
import com.nine.tools.core.common.ToolCategory
import com.nine.tools.core.storage.AppSettings
import com.nine.tools.core.ui.components.FixedTopBar
import com.nine.tools.core.ui.components.NineToolsBackground
import com.nine.tools.core.ui.components.NineToolsBottomBar
import com.nine.tools.core.ui.components.ProcessingProgressCard
import com.nine.tools.core.ui.theme.NineToolsTheme
import com.nine.tools.feature.about.AboutScreen
import com.nine.tools.feature.ai.AiGuideScreen
import com.nine.tools.feature.apk.ApkFeatureRoot
import com.nine.tools.feature.home.HomeScreen
import com.nine.tools.feature.history.HistoryScreen
import com.nine.tools.feature.images.ImagesFeatureRoot
import com.nine.tools.feature.music.MusicFeatureRoot
import com.nine.tools.feature.pdf.PdfFeatureRoot
import com.nine.tools.feature.settings.PermissionsScreen
import com.nine.tools.feature.settings.SettingsScreen
import com.nine.tools.feature.videos.VideosFeatureRoot
import kotlinx.coroutines.launch

private enum class AppRoute {
    HOME,
    CATEGORIES,
    PERMISSIONS,
    HISTORY,
    SETTINGS,
    ABOUT,
    AI_GUIDE
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container = (application as NineToolsApplication).container

        setContent {
            NineToolsApp(container)
        }
    }
}

@Composable
private fun NineToolsApp(container: AppContainer) {
    val settings by container.settingsRepository.settingsFlow.collectAsState(initial = AppSettings())
    val activeOp by OperationManager.activeOperation.collectAsState()
    val aiStatus by container.aiServiceManager.status.collectAsState()
    val scope = rememberCoroutineScope()

    val isDark = when (settings.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    var currentRoute by remember(settings.permissionsOnboardingSeen) {
        mutableStateOf(
            if (settings.permissionsOnboardingSeen) AppRoute.HOME else AppRoute.PERMISSIONS
        )
    }
    var previousRoute by remember { mutableStateOf(AppRoute.HOME) }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { ToolCategory.entries.size })

    val navigateTo: (AppRoute) -> Unit = { target ->
        if (target != currentRoute) {
            previousRoute = currentRoute
            currentRoute = target
        }
    }

    NineToolsTheme(
        language = settings.language,
        darkTheme = isDark
    ) {
        NineToolsBackground {
            BackHandler(
                enabled = currentRoute != AppRoute.HOME &&
                    !(currentRoute == AppRoute.PERMISSIONS && !settings.permissionsOnboardingSeen)
            ) {
                currentRoute = previousRoute.takeIf { it != currentRoute } ?: AppRoute.HOME
            }

            Scaffold(
                containerColor = Color.Transparent,
                topBar = {
                    Column {
                        FixedTopBar(
                            language = settings.language,
                            onLanguageChange = { newLang ->
                                scope.launch { container.settingsRepository.setLanguage(newLang) }
                            },
                            onAboutClick = { navigateTo(AppRoute.ABOUT) }
                        )
                        activeOp?.let { op ->
                            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp)) {
                                ProcessingProgressCard(
                                    progress = op.progress,
                                    statusText = if (settings.language == AppLanguage.FA) op.titleFa else op.titleEn,
                                    onCancel = if (op.cancellable) {
                                        { OperationManager.cancelCurrent() }
                                    } else null
                                )
                            }
                        }
                    }
                },
                bottomBar = {
                    // Keep the first-launch permission/privacy walkthrough focused.
                    // The five-category navigation appears after the user continues.
                    if (settings.permissionsOnboardingSeen) {
                        NineToolsBottomBar(
                            selectedIndex = if (currentRoute == AppRoute.CATEGORIES) pagerState.currentPage else -1,
                            onSelectIndex = { idx ->
                                currentRoute = AppRoute.CATEGORIES
                                scope.launch {
                                    withFrameNanos { }
                                    pagerState.animateScrollToPage(idx)
                                }
                            }
                        )
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    when (currentRoute) {
                        AppRoute.HOME -> HomeScreen(
                            aiStatus = aiStatus,
                            onSelectCategory = { category ->
                                val page = ToolCategory.entries.indexOf(category).coerceAtLeast(0)
                                currentRoute = AppRoute.CATEGORIES
                                scope.launch {
                                    withFrameNanos { }
                                    pagerState.animateScrollToPage(page)
                                }
                            },
                            onOpenAiGuide = { navigateTo(AppRoute.AI_GUIDE) },
                            onOpenHistory = { navigateTo(AppRoute.HISTORY) },
                            onOpenSettings = { navigateTo(AppRoute.SETTINGS) },
                            onOpenPermissions = { navigateTo(AppRoute.PERMISSIONS) }
                        )

                        AppRoute.CATEGORIES -> {
                            HorizontalPager(
                                state = pagerState,
                                modifier = Modifier.fillMaxSize(),
                                beyondViewportPageCount = 1
                            ) { page ->
                                when (ToolCategory.entries[page]) {
                                    ToolCategory.IMAGES -> ImagesFeatureRoot(
                                        storage = container.storage,
                                        historyRepository = container.historyRepository,
                                        aiServiceManager = container.aiServiceManager,
                                        defaultQuality = settings.imageQuality,
                                        onOpenAiGuide = { navigateTo(AppRoute.AI_GUIDE) }
                                    )
                                    ToolCategory.VIDEOS -> VideosFeatureRoot(
                                        storage = container.storage,
                                        historyRepository = container.historyRepository,
                                        aiServiceManager = container.aiServiceManager,
                                        defaultQuality = settings.videoQuality,
                                        onOpenAiGuide = { navigateTo(AppRoute.AI_GUIDE) }
                                    )
                                    ToolCategory.MUSIC -> MusicFeatureRoot(
                                        storage = container.storage,
                                        historyRepository = container.historyRepository,
                                        aiServiceManager = container.aiServiceManager,
                                        defaultQuality = settings.audioQuality,
                                        onOpenAiGuide = { navigateTo(AppRoute.AI_GUIDE) }
                                    )
                                    ToolCategory.APK -> ApkFeatureRoot(
                                        storage = container.storage,
                                        historyRepository = container.historyRepository
                                    )
                                    ToolCategory.PDF -> PdfFeatureRoot(
                                        storage = container.storage,
                                        historyRepository = container.historyRepository,
                                        aiServiceManager = container.aiServiceManager
                                    )
                                }
                            }
                        }

                        AppRoute.PERMISSIONS -> PermissionsScreen(
                            isFirstLaunchOnboarding = !settings.permissionsOnboardingSeen,
                            onContinue = {
                                if (!settings.permissionsOnboardingSeen) {
                                    scope.launch {
                                        container.settingsRepository.markPermissionsOnboardingSeen()
                                        currentRoute = AppRoute.HOME
                                    }
                                } else {
                                    currentRoute = previousRoute.takeIf { it != AppRoute.PERMISSIONS }
                                        ?: AppRoute.HOME
                                }
                            }
                        )

                        AppRoute.HISTORY -> HistoryScreen(
                            historyRepository = container.historyRepository,
                            storage = container.storage,
                            onBack = { currentRoute = previousRoute.takeIf { it != AppRoute.HISTORY } ?: AppRoute.HOME }
                        )

                        AppRoute.SETTINGS -> SettingsScreen(
                            settings = settings,
                            settingsRepository = container.settingsRepository,
                            historyRepository = container.historyRepository,
                            aiServiceManager = container.aiServiceManager,
                            storage = container.storage,
                            onBack = { currentRoute = previousRoute.takeIf { it != AppRoute.SETTINGS } ?: AppRoute.HOME },
                            onOpenAiGuide = { navigateTo(AppRoute.AI_GUIDE) },
                            onOpenPermissions = { navigateTo(AppRoute.PERMISSIONS) },
                            onOpenAbout = { navigateTo(AppRoute.ABOUT) }
                        )

                        AppRoute.ABOUT -> AboutScreen(
                            onBack = {
                                currentRoute = previousRoute.takeIf { it != AppRoute.ABOUT }
                                    ?: AppRoute.HOME
                            },
                            onOpenAiGuide = { navigateTo(AppRoute.AI_GUIDE) }
                        )

                        AppRoute.AI_GUIDE -> AiGuideScreen(
                            aiServiceManager = container.aiServiceManager,
                            onBack = { currentRoute = previousRoute.takeIf { it != AppRoute.AI_GUIDE } ?: AppRoute.HOME }
                        )
                    }
                }
            }
        }
    }
}
