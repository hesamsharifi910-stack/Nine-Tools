package com.nine.tools.feature.videos

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nine.tools.core.ai.AiServiceManager
import com.nine.tools.core.common.LocalAppLanguage
import com.nine.tools.core.common.QualityPreset
import com.nine.tools.core.common.tr
import com.nine.tools.core.database.HistoryRepository
import com.nine.tools.core.media.AudioPcmEngine
import com.nine.tools.core.media.Media3Pipeline
import com.nine.tools.core.storage.NineToolsStorage
import com.nine.tools.core.storage.SavedOutput
import com.nine.tools.core.ui.components.NineAnimatedSwitch
import com.nine.tools.core.ui.components.ToolCardButton
import com.nine.tools.core.ui.components.ToolPageHeader
import com.nine.tools.core.ui.theme.NinePalette

enum class VideoToolRoute(
    val titleFa: String,
    val titleEn: String,
    val icon: ImageVector,
    val isAi: Boolean = false
) {
    CONVERT("تغییر فرمت", "Converter", Icons.Filled.SwapHoriz),
    EXTRACT_AUDIO("ویدئو به صوت", "To Audio", Icons.Filled.AudioFile),
    TRIM("برش ویدئو", "Trimmer", Icons.Filled.ContentCut),
    METADATA("اطلاعات ویدئو", "Metadata", Icons.Filled.Info),
    MERGE("ادغام ویدئو", "Merger", Icons.Filled.MergeType),
    AI_SUBTITLE("زیرنویس هوشمند", "AI Subtitles", Icons.Filled.ClosedCaption, true)
}

@Composable
fun VideosFeatureRoot(
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    aiServiceManager: AiServiceManager,
    defaultQuality: QualityPreset,
    onOpenAiGuide: () -> Unit,
    onToolActiveChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current
    val media3 = remember(context) { Media3Pipeline(context) }
    val pcmEngine = remember(context) { AudioPcmEngine(context) }
    var activeTool by remember { mutableStateOf<VideoToolRoute?>(null) }

    LaunchedEffect(activeTool) {
        onToolActiveChange(activeTool != null)
    }
    DisposableEffect(Unit) {
        onDispose { onToolActiveChange(false) }
    }

    BackHandler(enabled = activeTool != null) {
        activeTool = null
    }

    val openSaved: (SavedOutput) -> Unit = { out ->
        storage.openUriIntent(out.uri.toString(), out.mimeType)?.let { runCatching { context.startActivity(it) } }
    }
    val shareSaved: (SavedOutput) -> Unit = { out ->
        storage.shareUriIntent(out.uri.toString(), out.mimeType, out.fileName)?.let { runCatching { context.startActivity(it) } }
    }

    NineAnimatedSwitch(
        targetState = activeTool,
        modifier = modifier.fillMaxSize(),
        label = "videosToolSwitch"
    ) { currentTool ->
        if (currentTool == null) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                LazyColumn(
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        ToolPageHeader(
                            title = tr(lang, "ابزارهای ویدئو", "Video Tools")
                        )
                    }
                    items(VideoToolRoute.entries.size, key = { VideoToolRoute.entries[it].name }) { idx ->
                        val tool = VideoToolRoute.entries[idx]
                        ToolCardButton(
                            title = tr(lang, tool.titleFa, tool.titleEn),
                            icon = tool.icon,
                            accent = if (tool.isAi) NinePalette.EmeraldAccent else Color(0xFF60A5FA),
                            badge = if (tool.isAi) "AI ≤60s" else null,
                            testTag = "video_tool_${tool.name.lowercase()}",
                            modifier = Modifier.animateItem(),
                            onClick = { activeTool = tool }
                        )
                    }
                    item { Spacer(Modifier.height(14.dp)) }
                }
            }
        } else {
            Column(modifier = Modifier.fillMaxSize()) {
                ToolPageHeader(
                    title = tr(lang, currentTool.titleFa, currentTool.titleEn),
                    onBack = { activeTool = null }
                )
                when (currentTool) {
                    VideoToolRoute.CONVERT -> VideoConverterScreen(media3, storage, historyRepository, defaultQuality, openSaved, shareSaved)
                    VideoToolRoute.EXTRACT_AUDIO -> VideoToAudioScreen(media3, pcmEngine, storage, historyRepository, openSaved, shareSaved)
                    VideoToolRoute.TRIM -> VideoTrimmerScreen(media3, storage, historyRepository, openSaved, shareSaved)
                    VideoToolRoute.METADATA -> VideoMetadataScreen(media3, storage, historyRepository, openSaved, shareSaved)
                    VideoToolRoute.MERGE -> VideoMergerScreen(media3, storage, historyRepository, openSaved, shareSaved)
                    VideoToolRoute.AI_SUBTITLE -> AiVideoSubtitleScreen(media3, storage, historyRepository, aiServiceManager, onOpenAiGuide, openSaved, shareSaved)
                }
            }
        }
    }
}
