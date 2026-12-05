package com.nine.tools.feature.images

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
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
import com.nine.tools.core.storage.NineToolsStorage
import com.nine.tools.core.storage.SavedOutput
import com.nine.tools.core.ui.components.NineAnimatedSwitch
import com.nine.tools.core.ui.components.ToolCardButton
import com.nine.tools.core.ui.components.ToolPageHeader
import com.nine.tools.core.ui.theme.NinePalette

enum class ImageToolRoute(
    val titleFa: String,
    val titleEn: String,
    val icon: ImageVector,
    val isAi: Boolean = false
) {
    CONVERT("تغییر فرمت", "Format Converter", Icons.Filled.SwapHoriz),
    COMPRESS("کاهش حجم", "Compressor", Icons.Filled.Compress),
    CROP("برش و اندازه", "Crop & Resize", Icons.Filled.Crop),
    DIMENSIONS("تغییر ابعاد", "Dimensions", Icons.Filled.AspectRatio),
    COLLAGE("کلاژ", "Collage", Icons.Filled.DashboardCustomize),
    FILTERS("فیلتر و افکت", "Filters", Icons.Filled.Palette),
    TEXT_ON_IMAGE("متن روی عکس", "Add Text", Icons.Filled.TextFields),
    METADATA("اطلاعات EXIF", "EXIF Editor", Icons.Filled.Info),
    AI_EXPAND("گسترش عکس", "AI Expand", Icons.Filled.OpenWith, true),
    AI_ENHANCE("افزایش کیفیت", "AI Enhance", Icons.Filled.AutoFixHigh, true),
    AI_REMOVE("حذف اشیا", "Object Remover", Icons.Filled.CleaningServices, true),
    AI_PROMPT("استخراج پرامت", "Image Prompt", Icons.Filled.AutoAwesome, true),
    AI_OCR("استخراج متن", "Image OCR", Icons.Filled.DocumentScanner, true)
}

@Composable
fun ImagesFeatureRoot(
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
    val engine = remember(context) { ImageProcessingEngine(context) }
    var activeTool by remember { mutableStateOf<ImageToolRoute?>(null) }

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
        storage.openUriIntent(out.uri.toString(), out.mimeType)?.let {
            runCatching { context.startActivity(it) }
        }
    }
    val shareSaved: (SavedOutput) -> Unit = { out ->
        storage.shareUriIntent(out.uri.toString(), out.mimeType, out.fileName)?.let {
            runCatching { context.startActivity(it) }
        }
    }

    NineAnimatedSwitch(
        targetState = activeTool,
        modifier = modifier.fillMaxSize(),
        label = "imagesToolSwitch"
    ) { currentTool ->
        if (currentTool == null) {
            BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                LazyColumn(
                    modifier = Modifier
                        .widthIn(max = 760.dp)
                        .fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    item {
                        ToolPageHeader(
                            title = tr(lang, "ابزارهای عکس", "Photo Tools")
                        )
                    }
                    item {
                        Text(
                            text = tr(lang, "پردازش تصویر", "Image Studio"),
                            style = MaterialTheme.typography.titleMedium,
                            color = NinePalette.CyanAccent,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                    val coreTools = ImageToolRoute.entries.filter { !it.isAi }
                    items(coreTools.size, key = { coreTools[it].name }) { i ->
                        val tool = coreTools[i]
                        ToolCardButton(
                            title = tr(lang, tool.titleFa, tool.titleEn),
                            icon = tool.icon,
                            accent = NinePalette.CyanAccent,
                            testTag = "image_tool_${tool.name.lowercase()}",
                            modifier = Modifier.animateItem(),
                            onClick = { activeTool = tool }
                        )
                    }
                    item {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = tr(lang, "هوش مصنوعی (Gemini)", "AI Studio (Gemini)"),
                            style = MaterialTheme.typography.titleMedium,
                            color = NinePalette.EmeraldAccent,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp)
                        )
                    }
                    val aiTools = ImageToolRoute.entries.filter { it.isAi }
                    items(aiTools.size, key = { aiTools[it].name }) { i ->
                        val tool = aiTools[i]
                        ToolCardButton(
                            title = tr(lang, tool.titleFa, tool.titleEn),
                            icon = tool.icon,
                            accent = NinePalette.EmeraldAccent,
                            badge = "AI",
                            testTag = "image_tool_${tool.name.lowercase()}",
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
                    ImageToolRoute.CONVERT -> ImageConverterScreen(engine, storage, historyRepository, defaultQuality, openSaved, shareSaved)
                    ImageToolRoute.COMPRESS -> ImageCompressorScreen(engine, storage, historyRepository, defaultQuality, openSaved, shareSaved)
                    ImageToolRoute.CROP -> ImageCropperScreen(engine, storage, historyRepository, defaultQuality, openSaved, shareSaved)
                    ImageToolRoute.DIMENSIONS -> ImageDimensionChangerScreen(engine, storage, historyRepository, defaultQuality, openSaved, shareSaved)
                    ImageToolRoute.COLLAGE -> CollageStudioScreen(engine, storage, historyRepository, defaultQuality, openSaved, shareSaved)
                    ImageToolRoute.FILTERS -> FilterStudioScreen(engine, storage, historyRepository, defaultQuality, openSaved, shareSaved)
                    ImageToolRoute.TEXT_ON_IMAGE -> TextOnImageScreen(engine, storage, historyRepository, defaultQuality, openSaved, shareSaved)
                    ImageToolRoute.METADATA -> ImageMetadataScreen(engine, storage, historyRepository, openSaved, shareSaved)
                    ImageToolRoute.AI_EXPAND -> AiImageExpandScreen(engine, storage, historyRepository, aiServiceManager, onOpenAiGuide, openSaved, shareSaved)
                    ImageToolRoute.AI_ENHANCE -> AiImageEnhanceScreen(engine, storage, historyRepository, aiServiceManager, onOpenAiGuide, openSaved, shareSaved)
                    ImageToolRoute.AI_REMOVE -> AiObjectRemoverScreen(engine, storage, historyRepository, aiServiceManager, onOpenAiGuide, openSaved, shareSaved)
                    ImageToolRoute.AI_PROMPT -> AiImageToPromptScreen(engine, storage, historyRepository, aiServiceManager, onOpenAiGuide, openSaved, shareSaved)
                    ImageToolRoute.AI_OCR -> AiImageOcrScreen(engine, storage, historyRepository, aiServiceManager, onOpenAiGuide, openSaved, shareSaved)
                }
            }
        }
    }
}
