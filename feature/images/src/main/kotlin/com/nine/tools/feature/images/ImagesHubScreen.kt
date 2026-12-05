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
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DashboardCustomize
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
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
    val icon: ImageVector
) {
    CONVERT("تغییر فرمت", "Format Converter", Icons.Filled.SwapHoriz),
    COMPRESS("کاهش حجم", "Compressor", Icons.Filled.Compress),
    CROP("برش و اندازه", "Crop & Resize", Icons.Filled.Crop),
    DIMENSIONS("تغییر ابعاد", "Dimensions", Icons.Filled.AspectRatio),
    COLLAGE("کلاژ", "Collage", Icons.Filled.DashboardCustomize),
    FILTERS("فیلتر و افکت", "Filters", Icons.Filled.Palette),
    TEXT_ON_IMAGE("متن روی عکس", "Add Text", Icons.Filled.TextFields),
    METADATA("اطلاعات EXIF", "EXIF Editor", Icons.Filled.Info)
}

@Composable
fun ImagesFeatureRoot(
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    defaultQuality: QualityPreset,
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
                    items(ImageToolRoute.entries.size, key = { ImageToolRoute.entries[it].name }) { i ->
                        val tool = ImageToolRoute.entries[i]
                        ToolCardButton(
                            title = tr(lang, tool.titleFa, tool.titleEn),
                            icon = tool.icon,
                            accent = NinePalette.CyanAccent,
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
                }
            }
        }
    }
}
