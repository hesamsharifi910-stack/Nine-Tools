package com.nine.tools

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.nine.tools.core.ai.AiConnectionStatus
import com.nine.tools.core.common.AppLanguage
import com.nine.tools.core.common.OperationManager
import com.nine.tools.core.common.ThemeMode
import com.nine.tools.core.common.ToolCategory
import com.nine.tools.core.common.tr
import com.nine.tools.core.storage.AppSettings
import com.nine.tools.core.ui.components.FixedTopBar
import com.nine.tools.core.ui.components.GlassCard
import com.nine.tools.core.ui.components.NineAnimatedSwitch
import com.nine.tools.core.ui.components.NineToolsBackground
import com.nine.tools.core.ui.components.NineToolsBottomBar
import com.nine.tools.core.ui.components.ProcessingProgressCard
import com.nine.tools.core.ui.theme.NinePalette
import com.nine.tools.core.ui.theme.NineToolsTheme
import com.nine.tools.feature.about.AboutScreen
import com.nine.tools.feature.ai.AiGuideScreen
import com.nine.tools.feature.apk.ApkFeatureRoot
import com.nine.tools.feature.images.ImagesFeatureRoot
import com.nine.tools.feature.music.MusicFeatureRoot
import com.nine.tools.feature.pdf.PdfFeatureRoot
import com.nine.tools.feature.videos.VideosFeatureRoot
import kotlinx.coroutines.launch

private enum class AppRoute {
    CATEGORIES,
    FOLDER_VIEWER,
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
    val context = LocalContext.current
    val settings by container.settingsRepository.settingsFlow.collectAsState(initial = AppSettings())
    val activeOp by OperationManager.activeOperation.collectAsState()
    val aiStatus by container.aiServiceManager.status.collectAsState()
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        if (container.aiServiceManager.keyStore.loadKey() != null) {
            container.aiServiceManager.testSavedKey()
        }
    }

    val isDark = when (settings.themeMode) {
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    var currentRoute by remember { mutableStateOf(AppRoute.CATEGORIES) }
    var previousRoute by remember { mutableStateOf(AppRoute.CATEGORIES) }
    var safBannerDismissed by remember { mutableStateOf(false) }
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { ToolCategory.entries.size })
    val activeToolsByCategory = remember { mutableStateMapOf<ToolCategory, Boolean>() }
    val isCurrentCategoryInsideTool = activeToolsByCategory[ToolCategory.entries[pagerState.currentPage]] == true

    val hasValidSafFolder = remember(settings.safRootUri) {
        container.storage.hasPersistedSafRoot(settings.safRootUri)
    }

    val safTreePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            scope.launch {
                runCatching { container.storage.initializeRootFolder(uri) }
            }
        }
    }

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
            BackHandler(enabled = currentRoute != AppRoute.CATEGORIES) {
                currentRoute = previousRoute.takeIf { it != currentRoute } ?: AppRoute.CATEGORIES
            }

            Scaffold(
                containerColor = Color.Transparent,
                topBar = {
                    Column {
                        FixedTopBar(
                            language = settings.language,
                            isDarkTheme = isDark,
                            isAiConnected = aiStatus.status == AiConnectionStatus.CONNECTED,
                            onLanguageChange = { newLang ->
                                scope.launch { container.settingsRepository.setLanguage(newLang) }
                            },
                            onThemeToggle = {
                                val nextMode = if (isDark) ThemeMode.LIGHT else ThemeMode.DARK
                                scope.launch { container.settingsRepository.setThemeMode(nextMode) }
                            },
                            onAiClick = { navigateTo(AppRoute.AI_GUIDE) },
                            onFolderClick = { navigateTo(AppRoute.FOLDER_VIEWER) },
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
                    NineToolsBottomBar(
                        selectedIndex = pagerState.currentPage,
                        onSelectIndex = { idx ->
                            currentRoute = AppRoute.CATEGORIES
                            scope.launch { pagerState.animateScrollToPage(idx) }
                        }
                    )
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    NineAnimatedSwitch(
                        targetState = currentRoute,
                        modifier = Modifier.fillMaxSize(),
                        label = "mainRouteAnim"
                    ) { route ->
                        when (route) {
                            AppRoute.CATEGORIES -> {
                                Column(modifier = Modifier.fillMaxSize()) {
                                    AnimatedVisibility(visible = !hasValidSafFolder && !safBannerDismissed) {
                                        GlassCard(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 6.dp)
                                                .testTag("saf_root_banner"),
                                            borderColor = NinePalette.CyanAccent.copy(alpha = 0.48f)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Filled.CreateNewFolder,
                                                    contentDescription = null,
                                                    tint = NinePalette.CyanAccent,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = tr(
                                                            settings.language,
                                                            "پوشه اختصاصی Nine Tools",
                                                            "Dedicated Nine Tools Folder"
                                                        ),
                                                        style = MaterialTheme.typography.titleMedium
                                                    )
                                                    Text(
                                                        text = tr(
                                                            settings.language,
                                                            "پوشه ریشه را یک‌بار انتخاب کنید تا Videos، APK Files، PDFs، Images و Music ساخته شوند.",
                                                            "Pick root storage once to create Videos, APK Files, PDFs, Images, and Music."
                                                        ),
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                                    )
                                                }
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
                                                horizontalArrangement = Arrangement.End
                                            ) {
                                                TextButton(onClick = { safBannerDismissed = true }) {
                                                    Text(tr(settings.language, "بعداً", "Later"))
                                                }
                                                Spacer(Modifier.width(6.dp))
                                                Button(
                                                    onClick = { safTreePicker.launch(null) },
                                                    modifier = Modifier.testTag("saf_pick_root_button")
                                                ) {
                                                    Text(tr(settings.language, "انتخاب پوشه", "Select Folder"))
                                                }
                                            }
                                        }
                                    }

                                    HorizontalPager(
                                        state = pagerState,
                                        userScrollEnabled = !isCurrentCategoryInsideTool,
                                        modifier = Modifier.weight(1f).fillMaxWidth(),
                                        beyondViewportPageCount = 1
                                    ) { page ->
                                        when (ToolCategory.entries[page]) {
                                            ToolCategory.IMAGES -> ImagesFeatureRoot(
                                                storage = container.storage,
                                                historyRepository = container.historyRepository,
                                                aiServiceManager = container.aiServiceManager,
                                                defaultQuality = settings.imageQuality,
                                                onOpenAiGuide = { navigateTo(AppRoute.AI_GUIDE) },
                                                onToolActiveChange = { active -> activeToolsByCategory[ToolCategory.IMAGES] = active }
                                            )
                                            ToolCategory.VIDEOS -> VideosFeatureRoot(
                                                storage = container.storage,
                                                historyRepository = container.historyRepository,
                                                aiServiceManager = container.aiServiceManager,
                                                defaultQuality = settings.videoQuality,
                                                onOpenAiGuide = { navigateTo(AppRoute.AI_GUIDE) },
                                                onToolActiveChange = { active -> activeToolsByCategory[ToolCategory.VIDEOS] = active }
                                            )
                                            ToolCategory.MUSIC -> MusicFeatureRoot(
                                                storage = container.storage,
                                                historyRepository = container.historyRepository,
                                                aiServiceManager = container.aiServiceManager,
                                                defaultQuality = settings.audioQuality,
                                                onOpenAiGuide = { navigateTo(AppRoute.AI_GUIDE) },
                                                onToolActiveChange = { active -> activeToolsByCategory[ToolCategory.MUSIC] = active }
                                            )
                                            ToolCategory.APK -> ApkFeatureRoot(
                                                storage = container.storage,
                                                historyRepository = container.historyRepository,
                                                onToolActiveChange = { active -> activeToolsByCategory[ToolCategory.APK] = active }
                                            )
                                            ToolCategory.PDF -> PdfFeatureRoot(
                                                storage = container.storage,
                                                historyRepository = container.historyRepository,
                                                aiServiceManager = container.aiServiceManager,
                                                onToolActiveChange = { active -> activeToolsByCategory[ToolCategory.PDF] = active }
                                            )
                                        }
                                    }
                                }
                            }

                            AppRoute.FOLDER_VIEWER -> FolderViewerScreen(
                                storage = container.storage,
                                storageFolderLabel = settings.customStoragePathLabel,
                                onBack = { currentRoute = AppRoute.CATEGORIES }
                            )

                            AppRoute.ABOUT -> AboutScreen(
                                onBack = { currentRoute = AppRoute.CATEGORIES },
                                onOpenAiGuide = { navigateTo(AppRoute.AI_GUIDE) },
                                storageFolderLabel = settings.customStoragePathLabel,
                                hasSafFolder = hasValidSafFolder,
                                onPickRootFolder = { safTreePicker.launch(null) }
                            )

                            AppRoute.AI_GUIDE -> AiGuideScreen(
                                aiServiceManager = container.aiServiceManager,
                                onBack = { currentRoute = previousRoute.takeIf { it != AppRoute.AI_GUIDE } ?: AppRoute.CATEGORIES }
                            )
                        }
                    }
                }
            }
        }
    }
}
