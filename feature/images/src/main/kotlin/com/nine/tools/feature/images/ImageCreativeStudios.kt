package com.nine.tools.feature.images

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FontDownload
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import com.nine.tools.core.common.LocalAppLanguage
import com.nine.tools.core.common.OperationManager
import com.nine.tools.core.common.OperationState
import com.nine.tools.core.common.QualityPreset
import com.nine.tools.core.common.ToolCategory
import com.nine.tools.core.common.tr
import com.nine.tools.core.database.HistoryRepository
import com.nine.tools.core.storage.NineToolsStorage
import com.nine.tools.core.storage.SavedOutput
import com.nine.tools.core.storage.StorageCategory
import com.nine.tools.core.storage.toAppError
import com.nine.tools.core.ui.components.ErrorBannerCard
import com.nine.tools.core.ui.components.GlassCard
import com.nine.tools.core.ui.components.OutputResultCard
import com.nine.tools.core.ui.components.PrimaryStudioButton
import com.nine.tools.core.ui.components.ProcessingProgressCard
import com.nine.tools.core.ui.components.QualityPresetSelector
import com.nine.tools.core.ui.theme.NinePalette
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
fun CollageStudioScreen(
    engine: ImageProcessingEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    defaultQuality: QualityPreset,
    onOpenOutput: (SavedOutput) -> Unit,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    val slots = remember { mutableStateListOf<CollageSlotConfig>() }
    var selectedSlotIndex by remember { mutableIntStateOf(0) }
    var swapFirstIndex by remember { mutableIntStateOf(-1) }
    var layoutMode by remember { mutableStateOf(CollageLayoutMode.GRID_4) }
    var shape by remember { mutableStateOf(CollageShape.ROUNDED) }
    var spacing by remember { mutableFloatStateOf(16f) }
    var borderWidth by remember { mutableFloatStateOf(4f) }
    var cornerRadius by remember { mutableFloatStateOf(24f) }
    var borderColor by remember { mutableIntStateOf(AndroidColor.WHITE) }
    var bgColor by remember { mutableIntStateOf(AndroidColor.parseColor("#0D1B2A")) }
    var overlayText by remember { mutableStateOf("") }
    var qualityPreset by remember { mutableStateOf(defaultQuality) }
    var previewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 8)
    ) { uris ->
        if (uris.isNotEmpty()) {
            slots.clear()
            uris.forEach { slots.add(CollageSlotConfig(it)) }
            layoutMode = when (uris.size) {
                2 -> CollageLayoutMode.GRID_2_H
                3 -> CollageLayoutMode.GRID_3_MIX
                4 -> CollageLayoutMode.GRID_4
                5, 6 -> CollageLayoutMode.GRID_6
                else -> CollageLayoutMode.GRID_8
            }
            selectedSlotIndex = 0
            opState = OperationState.Idle
        }
    }

    LaunchedEffect(
        slots.toList(), layoutMode, shape, spacing, borderWidth, cornerRadius, borderColor, bgColor, overlayText
    ) {
        if (slots.isNotEmpty()) {
            runCatching {
                val bmp = engine.renderCollage(
                    slots = slots.toList(),
                    layoutMode = layoutMode,
                    shape = shape,
                    canvasWidth = 720,
                    canvasHeight = 720,
                    spacingPx = spacing,
                    borderPx = borderWidth,
                    borderColor = borderColor,
                    backgroundColor = bgColor,
                    cornerRadiusPx = cornerRadius,
                    overlayText = overlayText
                )
                previewBmp = bmp
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.fillMaxWidth().testTag("pick_collage_images")
            ) {
                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "انتخاب ۲ تا ۸ تصویر برای کلاژ", "Select 2 to 8 Photos for Collage"))
            }

            if (previewBmp != null) {
                Image(
                    bitmap = previewBmp!!.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .heightIn(max = 250.dp)
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color.Black.copy(alpha = 0.2f))
                )
            }
        }
        if (previewBmp != null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (slots.isNotEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(tr(lang, "قالب چیدمان", "Layout Template"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CollageLayoutMode.entries.forEach { m ->
                            FilterChip(
                                selected = layoutMode == m,
                                onClick = { layoutMode = m },
                                label = { Text(tr(lang, m.labelFa, m.labelEn)) }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(tr(lang, "شکل قاب‌ها", "Frame Shape"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CollageShape.entries.forEach { s ->
                            FilterChip(
                                selected = shape == s,
                                onClick = { shape = s },
                                label = { Text(tr(lang, s.labelFa, s.labelEn)) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(tr(lang, "فاصله بین تصاویر: ${spacing.roundToInt()}", "Spacing: ${spacing.roundToInt()} px"), style = MaterialTheme.typography.bodySmall)
                    Slider(value = spacing, onValueChange = { spacing = it }, valueRange = 0f..48f)
                    Text(tr(lang, "ضخامت حاشیه: ${borderWidth.roundToInt()}", "Border Thickness: ${borderWidth.roundToInt()} px"), style = MaterialTheme.typography.bodySmall)
                    Slider(value = borderWidth, onValueChange = { borderWidth = it }, valueRange = 0f..20f)
                    if (shape == CollageShape.ROUNDED) {
                        Text(tr(lang, "گردی گوشه‌ها: ${cornerRadius.roundToInt()}", "Corner Radius: ${cornerRadius.roundToInt()} px"), style = MaterialTheme.typography.bodySmall)
                        Slider(value = cornerRadius, onValueChange = { cornerRadius = it }, valueRange = 0f..80f)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(tr(lang, "پس‌زمینه کلاژ", "Collage Background"), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(6.dp))
                    val bgs = listOf(
                        AndroidColor.parseColor("#0D1B2A"),
                        AndroidColor.BLACK,
                        AndroidColor.WHITE,
                        AndroidColor.parseColor("#064E3B"),
                        AndroidColor.parseColor("#312E81")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        bgs.forEach { c ->
                            Box(
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(Color(c))
                                    .border(
                                        width = if (bgColor == c) 2.5.dp else 1.dp,
                                        color = if (bgColor == c) NinePalette.CyanAccent else Color.Gray,
                                        shape = CircleShape
                                    )
                                    .clickable { bgColor = c }
                            )
                        }
                    }
                }
            }

            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = tr(lang, "تنظیم موقعیت، بزرگ‌نمایی و جابه‌جایی خانه‌ها", "Slot Zoom, Pan & Swap"),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        slots.forEachIndexed { idx, _ ->
                            FilterChip(
                                selected = selectedSlotIndex == idx,
                                onClick = {
                                    if (swapFirstIndex >= 0 && swapFirstIndex != idx) {
                                        val tmp = slots[swapFirstIndex]
                                        slots[swapFirstIndex] = slots[idx]
                                        slots[idx] = tmp
                                        swapFirstIndex = -1
                                    }
                                    selectedSlotIndex = idx
                                },
                                label = { Text("#${idx + 1}") }
                            )
                        }
                        OutlinedButton(
                            onClick = { swapFirstIndex = if (swapFirstIndex < 0) selectedSlotIndex else -1 }
                        ) {
                            Icon(Icons.Filled.SwapHoriz, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(
                                if (swapFirstIndex >= 0) tr(lang, "خانه دوم را بزنید", "Tap target #")
                                else tr(lang, "جابه‌جایی خانه", "Swap Slot")
                            )
                        }
                    }
                    val active = slots.getOrNull(selectedSlotIndex)
                    if (active != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(tr(lang, "بزرگ‌نمایی عکس #${selectedSlotIndex + 1}", "Zoom #${selectedSlotIndex + 1}"), style = MaterialTheme.typography.bodySmall)
                        Slider(
                            value = active.zoom,
                            onValueChange = { z -> slots[selectedSlotIndex] = active.copy(zoom = z) },
                            valueRange = 0.8f..2.6f
                        )
                        Text(tr(lang, "جابه‌جایی افقی", "Horizontal Pan"), style = MaterialTheme.typography.bodySmall)
                        Slider(
                            value = active.panX,
                            onValueChange = { px -> slots[selectedSlotIndex] = active.copy(panX = px) },
                            valueRange = -1f..1f
                        )
                        Text(tr(lang, "جابه‌جایی عمودی", "Vertical Pan"), style = MaterialTheme.typography.bodySmall)
                        Slider(
                            value = active.panY,
                            onValueChange = { py -> slots[selectedSlotIndex] = active.copy(panY = py) },
                            valueRange = -1f..1f
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(
                        value = overlayText,
                        onValueChange = { overlayText = it },
                        label = { Text(tr(lang, "متن اختیاری روی کلاژ", "Optional Collage Caption")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    QualityPresetSelector(selected = qualityPreset, onSelect = { qualityPreset = it })
                }
            }

            item {
                PrimaryStudioButton(
                    text = tr(lang, "ساخت و ذخیره کلاژ با کیفیت بالا", "Export High-Res Collage"),
                    icon = Icons.Filled.Save,
                    enabled = opState !is OperationState.Processing,
                    testTag = "export_collage_button"
                ) {
                    scope.launch {
                        val opId = OperationManager.start("ساخت کلاژ", "Rendering Collage")
                        opState = OperationState.Processing(0.45f, "در حال رندر کلاژ...", "Rendering collage...")
                        try {
                            val hiRes = engine.renderCollage(
                                slots = slots.toList(),
                                layoutMode = layoutMode,
                                shape = shape,
                                canvasWidth = 1800,
                                canvasHeight = 1800,
                                spacingPx = spacing * 2.5f,
                                borderPx = borderWidth * 2.5f,
                                borderColor = borderColor,
                                backgroundColor = bgColor,
                                cornerRadiusPx = cornerRadius * 2.5f,
                                overlayText = overlayText
                            )
                            val bytes = engine.encodeBitmapToBytes(hiRes, ImageOutputFormat.JPEG, qualityPreset.jpegQuality)
                            hiRes.recycle()
                            val saved = storage.saveBytesToNineTools(
                                bytes, StorageCategory.IMAGES, "collage",
                                "collage_${slots.size}", "jpg", "image/jpeg"
                            )
                            historyRepository.recordSuccess(
                                ToolCategory.IMAGES.id, "استودیوی کلاژ", "Collage Studio",
                                "${slots.size} photos", saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes
                            )
                            opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "کلاژ ذخیره شد", "Collage exported")
                        } catch (t: Throwable) {
                            opState = OperationState.Error(t.toAppError())
                        } finally {
                            OperationManager.finish(opId)
                        }
                    }
                }
            }
        }

        item {
            when (val st = opState) {
                is OperationState.Processing -> ProcessingProgressCard(st.progress, st.status(lang))
                is OperationState.Success -> OutputResultCard(st.message(lang), st.outputPath, { onOpenOutput(st.data) }, { onShareOutput(st.data) })
                is OperationState.Error -> ErrorBannerCard(st.error.message(lang)) { opState = OperationState.Idle }
                OperationState.Idle -> Unit
            }
        }
        }
    }
}

@Composable
fun FilterStudioScreen(
    engine: ImageProcessingEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    defaultQuality: QualityPreset,
    onOpenOutput: (SavedOutput) -> Unit,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("image") }
    var basePreview by remember { mutableStateOf<Bitmap?>(null) }
    var filteredPreview by remember { mutableStateOf<Bitmap?>(null) }
    var showOriginalCompare by remember { mutableStateOf(false) }

    var adj by remember { mutableStateOf(FilterAdjustments()) }
    var qualityPreset by remember { mutableStateOf(defaultQuality) }
    val undoStack = remember { mutableStateListOf<FilterAdjustments>() }
    val redoStack = remember { mutableStateListOf<FilterAdjustments>() }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    var undoBaseline by remember { mutableStateOf<FilterAdjustments?>(null) }

    fun pushChange(next: FilterAdjustments) {
        if (next != adj) {
            undoStack.add(adj)
            if (undoStack.size > 25) undoStack.removeAt(0)
            redoStack.clear()
            adj = next
        }
    }

    fun beginSliderDrag() {
        if (undoBaseline == null) {
            undoBaseline = adj
        }
    }

    fun commitSliderDrag() {
        val base = undoBaseline
        undoBaseline = null
        if (base != null && base != adj) {
            undoStack.add(base)
            if (undoStack.size > 25) undoStack.removeAt(0)
            redoStack.clear()
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedUri = uri
            fileName = storage.readInputMeta(uri).displayName
            basePreview = null
            filteredPreview = null
            adj = FilterAdjustments()
            undoBaseline = null
            undoStack.clear(); redoStack.clear()
            opState = OperationState.Idle
        }
    }

    LaunchedEffect(selectedUri) {
        val uri = selectedUri ?: return@LaunchedEffect
        runCatching {
            val decoded = engine.decodeSampledBitmap(uri, maxEdge = 840)
            basePreview = decoded
            filteredPreview = engine.applyFilters(decoded, adj)
        }.onFailure { err ->
            opState = OperationState.Error(err.toAppError())
        }
    }

    LaunchedEffect(basePreview, adj) {
        val base = basePreview ?: return@LaunchedEffect
        kotlinx.coroutines.delay(32L)
        runCatching {
            filteredPreview = engine.applyFilters(base, adj)
        }.onFailure { err ->
            if (err !is kotlinx.coroutines.CancellationException) {
                opState = OperationState.Error(err.toAppError())
            }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedButton(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.weight(1f).testTag("pick_image_filter")
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(tr(lang, "انتخاب عکس", "Pick Photo"))
                }
                IconButton(
                    onClick = {
                        if (undoStack.isNotEmpty()) {
                            redoStack.add(adj)
                            adj = undoStack.removeAt(undoStack.lastIndex)
                        }
                    },
                    enabled = undoStack.isNotEmpty()
                ) { Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = tr(lang, "بازگشت", "Undo")) }
                IconButton(
                    onClick = {
                        if (redoStack.isNotEmpty()) {
                            undoStack.add(adj)
                            adj = redoStack.removeAt(redoStack.lastIndex)
                        }
                    },
                    enabled = redoStack.isNotEmpty()
                ) { Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = tr(lang, "تکرار", "Redo")) }
                IconButton(
                    onClick = { pushChange(FilterAdjustments()) },
                    enabled = adj != FilterAdjustments()
                ) { Icon(Icons.Filled.Refresh, contentDescription = tr(lang, "بازنشانی", "Reset")) }
            }

            if (basePreview != null) {
                val bmpToShow = if (showOriginalCompare) basePreview else (filteredPreview ?: basePreview)
                if (bmpToShow != null) {
                    Image(
                        bitmap = bmpToShow.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(235.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black.copy(alpha = 0.28f))
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (showOriginalCompare) tr(lang, "نمایش: تصویر اصلی (قبل)", "Showing: Original (Before)")
                        else tr(lang, "نمایش: فیلترشده (بعد)", "Showing: Filtered (After)"),
                        style = MaterialTheme.typography.bodySmall,
                        color = NinePalette.CyanAccent
                    )
                    OutlinedButton(onClick = { showOriginalCompare = !showOriginalCompare }) {
                        Icon(Icons.Filled.Compare, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(tr(lang, "مقایسه قبل/بعد", "Before / After"))
                    }
                }
            }
        }
        if (basePreview != null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (basePreview != null) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(tr(lang, "فیلترهای آماده", "Filter Presets"), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterPreset.entries.forEach { preset ->
                                FilterChip(
                                    selected = adj.preset == preset,
                                    onClick = { pushChange(adj.copy(preset = preset)) },
                                    label = { Text(tr(lang, preset.labelFa, preset.labelEn)) }
                                )
                            }
                        }
                        if (adj.preset != FilterPreset.NONE) {
                            Spacer(Modifier.height(6.dp))
                            Text(tr(lang, "شدت فیلتر: ${(adj.presetIntensity * 100).roundToInt()}٪", "Preset Intensity: ${(adj.presetIntensity * 100).roundToInt()}%"), style = MaterialTheme.typography.bodySmall)
                            Slider(
                                value = adj.presetIntensity,
                                onValueChange = {
                                    beginSliderDrag()
                                    adj = adj.copy(presetIntensity = it)
                                },
                                onValueChangeFinished = { commitSliderDrag() },
                                valueRange = 0f..1f
                            )
                        }
                    }
                }

                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(tr(lang, "تنظیمات دقیق دستی (۱۲ پارامتر)", "Manual Adjustments (12 Controls)"), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        FilterSliderRow(tr(lang, "روشنایی (Brightness)", "Brightness"), adj.brightness, -100f..100f, { beginSliderDrag(); adj = adj.copy(brightness = it) }, { commitSliderDrag() })
                        FilterSliderRow(tr(lang, "کنتراست (Contrast)", "Contrast"), adj.contrast, -100f..100f, { beginSliderDrag(); adj = adj.copy(contrast = it) }, { commitSliderDrag() })
                        FilterSliderRow(tr(lang, "اشباع رنگ (Saturation)", "Saturation"), adj.saturation, -100f..100f, { beginSliderDrag(); adj = adj.copy(saturation = it) }, { commitSliderDrag() })
                        FilterSliderRow(tr(lang, "نوردهی (Exposure)", "Exposure"), adj.exposure, -100f..100f, { beginSliderDrag(); adj = adj.copy(exposure = it) }, { commitSliderDrag() })
                        FilterSliderRow(tr(lang, "دمای رنگ (Temperature)", "Temperature"), adj.temperature, -100f..100f, { beginSliderDrag(); adj = adj.copy(temperature = it) }, { commitSliderDrag() })
                        FilterSliderRow(tr(lang, "ته‌رنگ (Tint)", "Tint"), adj.tint, -100f..100f, { beginSliderDrag(); adj = adj.copy(tint = it) }, { commitSliderDrag() })
                        FilterSliderRow(tr(lang, "هایلایت‌ها (Highlights)", "Highlights"), adj.highlights, -100f..100f, { beginSliderDrag(); adj = adj.copy(highlights = it) }, { commitSliderDrag() })
                        FilterSliderRow(tr(lang, "سایه‌ها (Shadows)", "Shadows"), adj.shadows, -100f..100f, { beginSliderDrag(); adj = adj.copy(shadows = it) }, { commitSliderDrag() })
                        FilterSliderRow(tr(lang, "وضوح (Sharpness)", "Sharpness"), adj.sharpness, 0f..100f, { beginSliderDrag(); adj = adj.copy(sharpness = it) }, { commitSliderDrag() })
                        FilterSliderRow(tr(lang, "تاری (Blur)", "Blur"), adj.blur, 0f..25f, { beginSliderDrag(); adj = adj.copy(blur = it) }, { commitSliderDrag() })
                        FilterSliderRow(tr(lang, "وینیِت (Vignette)", "Vignette"), adj.vignette, 0f..100f, { beginSliderDrag(); adj = adj.copy(vignette = it) }, { commitSliderDrag() })
                        FilterSliderRow(tr(lang, "نویز فیلم (Grain)", "Grain"), adj.grain, 0f..100f, { beginSliderDrag(); adj = adj.copy(grain = it) }, { commitSliderDrag() })
                    }
                }

                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        QualityPresetSelector(selected = qualityPreset, onSelect = { qualityPreset = it })
                    }
                }

                item {
                    PrimaryStudioButton(
                        text = tr(lang, "اعمال با کیفیت کامل و ذخیره", "Render Full-Res & Save"),
                        icon = Icons.Filled.Save,
                        enabled = opState !is OperationState.Processing,
                        testTag = "save_filtered_image_button"
                    ) {
                        val uri = selectedUri ?: return@PrimaryStudioButton
                        scope.launch {
                            val opId = OperationManager.start("فیلتر عکس", "Applying Filters")
                            opState = OperationState.Processing(0.25f, "در حال اعمال فیلترها...", "Applying filters...")
                            try {
                                val bytes = try {
                                    val full = engine.decodeSampledBitmap(uri, maxEdge = 2560)
                                    val result = engine.applyFilters(full, adj)
                                    if (result !== full && !full.isRecycled) full.recycle()
                                    val encoded = engine.encodeBitmapToBytes(result, ImageOutputFormat.JPEG, qualityPreset.jpegQuality)
                                    if (!result.isRecycled) result.recycle()
                                    encoded
                                } catch (_: OutOfMemoryError) {
                                    val fallbackBmp = engine.decodeSampledBitmap(uri, maxEdge = 1600)
                                    val result = engine.applyFilters(fallbackBmp, adj)
                                    if (result !== fallbackBmp && !fallbackBmp.isRecycled) fallbackBmp.recycle()
                                    val encoded = engine.encodeBitmapToBytes(result, ImageOutputFormat.JPEG, qualityPreset.jpegQuality)
                                    if (!result.isRecycled) result.recycle()
                                    encoded
                                }
                                opState = OperationState.Processing(0.85f, "در حال ذخیره خروجی...", "Saving filtered photo...")
                                val saved = storage.saveBytesToNineTools(
                                    bytes, StorageCategory.IMAGES, "filters",
                                    "${fileName.substringBeforeLast('.')}_filter", "jpg", "image/jpeg"
                                )
                                historyRepository.recordSuccess(
                                    ToolCategory.IMAGES.id, "فیلتر و افکت", "Filter Studio",
                                    fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes
                                )
                                opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "تصویر فیلترشده ذخیره شد", "Filtered photo saved")
                            } catch (t: Throwable) {
                                opState = OperationState.Error(t.toAppError())
                            } finally {
                                OperationManager.finish(opId)
                            }
                        }
                    }
                }
            }

            item {
                when (val st = opState) {
                    is OperationState.Processing -> ProcessingProgressCard(st.progress, st.status(lang))
                    is OperationState.Success -> OutputResultCard(st.message(lang), st.outputPath, { onOpenOutput(st.data) }, { onShareOutput(st.data) })
                    is OperationState.Error -> ErrorBannerCard(st.error.message(lang)) { opState = OperationState.Idle }
                    OperationState.Idle -> Unit
                }
            }
        }
    }
}

@Composable
private fun FilterSliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    onValueChangeFinished: () -> Unit = {}
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text("${value.roundToInt()}", style = MaterialTheme.typography.bodySmall, color = NinePalette.CyanAccent)
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            onValueChangeFinished = onValueChangeFinished,
            valueRange = range
        )
    }
}

@Composable
fun TextOnImageScreen(
    engine: ImageProcessingEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    defaultQuality: QualityPreset,
    onOpenOutput: (SavedOutput) -> Unit,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val fontManager = remember(context) { CustomFontManager(context) }
    var customFonts by remember { mutableStateOf(fontManager.listFonts()) }
    var fontImportError by remember { mutableStateOf<String?>(null) }
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("image") }
    var baseBmp by remember { mutableStateOf<Bitmap?>(null) }
    var previewBmp by remember { mutableStateOf<Bitmap?>(null) }

    val layers = remember {
        mutableStateListOf(
            TextOverlayLayer(id = 1L, text = "Nine Tools", colorInt = AndroidColor.WHITE, sizeSp = 36f)
        )
    }
    var selectedLayerId by remember { mutableStateOf(1L) }
    var qualityPreset by remember { mutableStateOf(defaultQuality) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedUri = uri
            fileName = storage.readInputMeta(uri).displayName
            opState = OperationState.Idle
        }
    }

    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val res = fontManager.importFont(uri)
            res.onSuccess { entry ->
                fontImportError = null
                customFonts = fontManager.listFonts()
                val idx = layers.indexOfFirst { it.id == selectedLayerId }
                if (idx >= 0) {
                    layers[idx] = layers[idx].copy(customFontPath = entry.file.absolutePath)
                }
            }.onFailure { err ->
                fontImportError = err.localizedMessage ?: tr(
                    lang,
                    "فایل فونت معتبر نیست (فقط TTF / OTF پشتیبانی می‌شود)",
                    "Invalid font file (only .ttf and .otf are supported)"
                )
            }
        }
    }

    LaunchedEffect(selectedUri) {
        val uri = selectedUri ?: return@LaunchedEffect
        runCatching { baseBmp = engine.decodeSampledBitmap(uri, maxEdge = 1080) }
    }

    LaunchedEffect(baseBmp, layers.toList()) {
        val base = baseBmp ?: return@LaunchedEffect
        runCatching { previewBmp = engine.renderTextLayers(base, layers.toList()) }
    }

    val activeIdx = layers.indexOfFirst { it.id == selectedLayerId }.coerceAtLeast(0)
    val activeLayer = layers.getOrNull(activeIdx)

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.fillMaxWidth().testTag("pick_image_text")
            ) {
                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "انتخاب عکس", "Pick Photo"))
            }

            if (previewBmp != null) {
                val bmp = previewBmp!!
                val imgAspect = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1)).coerceIn(0.6f, 1.9f)
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = null,
                    contentScale = ContentScale.FillBounds,
                    modifier = Modifier
                        .heightIn(max = 250.dp)
                        .aspectRatio(imgAspect)
                        .clip(RoundedCornerShape(14.dp))
                        .pointerInput(activeIdx) {
                            detectDragGestures { change, drag ->
                                change.consume()
                                val cur = layers.getOrNull(activeIdx) ?: return@detectDragGestures
                                layers[activeIdx] = cur.copy(
                                    xRatio = (cur.xRatio + drag.x / size.width).coerceIn(0.05f, 0.95f),
                                    yRatio = (cur.yRatio + drag.y / size.height).coerceIn(0.05f, 0.95f)
                                )
                            }
                        }
                )
                Text(
                    text = tr(lang, "برای جابه‌جایی لایه فعال، روی عکس بکشید", "Drag on image to move active text layer"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (previewBmp != null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(tr(lang, "لایه‌های متن (${layers.size})", "Text Layers (${layers.size})"), style = MaterialTheme.typography.titleMedium)
                    Row {
                        IconButton(onClick = {
                            val newId = System.currentTimeMillis()
                            layers.add(TextOverlayLayer(id = newId, text = tr(lang, "متن جدید", "New Text"), yRatio = 0.3f))
                            selectedLayerId = newId
                        }) { Icon(Icons.Filled.Add, contentDescription = tr(lang, "افزودن لایه", "Add Layer")) }
                        if (layers.size > 1) {
                            IconButton(onClick = {
                                layers.removeAt(activeIdx)
                                selectedLayerId = layers.first().id
                            }) { Icon(Icons.Filled.Delete, contentDescription = tr(lang, "حذف لایه", "Delete Layer")) }
                        }
                    }
                }
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    layers.forEachIndexed { idx, l ->
                        FilterChip(
                            selected = l.id == selectedLayerId,
                            onClick = { selectedLayerId = l.id },
                            label = { Text("#${idx + 1}: ${l.text.take(10)}") }
                        )
                    }
                }

                if (activeLayer != null) {
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = activeLayer.text,
                        onValueChange = { layers[activeIdx] = activeLayer.copy(text = it) },
                        label = { Text(tr(lang, "متن (فارسی / انگلیسی)", "Text Content (FA / EN)")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        listOf("Sans" to 0, "Serif" to 1, "Mono" to 2).forEach { (lbl, fIdx) ->
                            FilterChip(
                                selected = activeLayer.customFontPath == null && activeLayer.fontIndex == fIdx,
                                onClick = { layers[activeIdx] = activeLayer.copy(fontIndex = fIdx, customFontPath = null) },
                                label = { Text(lbl) }
                            )
                        }
                        FilterChip(
                            selected = activeLayer.bold,
                            onClick = { layers[activeIdx] = activeLayer.copy(bold = !activeLayer.bold) },
                            label = { Text("B") }
                        )
                        FilterChip(
                            selected = activeLayer.italic,
                            onClick = { layers[activeIdx] = activeLayer.copy(italic = !activeLayer.italic) },
                            label = { Text("I") }
                        )
                        OutlinedButton(
                            onClick = {
                                fontPicker.launch(
                                    arrayOf(
                                        "font/ttf",
                                        "font/otf",
                                        "application/x-font-ttf",
                                        "application/x-font-opentype",
                                        "application/font-sfnt",
                                        "application/octet-stream"
                                    )
                                )
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                            modifier = Modifier.testTag("import_custom_font_button")
                        ) {
                            Icon(Icons.Filled.FontDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr(lang, "فونت دلخواه (TTF/OTF)", "Import Font"))
                        }
                    }

                    if (fontImportError != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = fontImportError!!,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    if (customFonts.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = tr(lang, "فونت‌های ذخیره‌شده من", "Saved Custom Fonts"),
                            style = MaterialTheme.typography.labelMedium,
                            color = NinePalette.CyanAccent
                        )
                        Spacer(Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            customFonts.forEach { fontEntry ->
                                val fontPath = fontEntry.file.absolutePath
                                val isSelected = activeLayer.customFontPath == fontPath
                                val chipFamily = remember(fontPath) {
                                    fontManager.loadTypeface(fontPath)?.let { FontFamily(it) }
                                }
                                FilterChip(
                                    selected = isSelected,
                                    onClick = { layers[activeIdx] = activeLayer.copy(customFontPath = fontPath) },
                                    modifier = Modifier.testTag("custom_font_chip_${fontEntry.id}"),
                                    label = {
                                        Text(
                                            text = fontEntry.displayName,
                                            fontFamily = chipFamily,
                                            maxLines = 1
                                        )
                                    },
                                    trailingIcon = {
                                        IconButton(
                                            onClick = {
                                                fontManager.deleteFont(fontEntry)
                                                customFonts = fontManager.listFonts()
                                                for (i in layers.indices) {
                                                    if (layers[i].customFontPath == fontPath) {
                                                        layers[i] = layers[i].copy(customFontPath = null)
                                                    }
                                                }
                                            },
                                            modifier = Modifier
                                                .size(22.dp)
                                                .testTag("delete_custom_font_${fontEntry.id}")
                                        ) {
                                            Icon(
                                                imageVector = Icons.Filled.Close,
                                                contentDescription = tr(lang, "حذف فونت ${fontEntry.displayName}", "Delete font ${fontEntry.displayName}"),
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(tr(lang, "اندازه متن: ${activeLayer.sizeSp.roundToInt()}", "Font Size: ${activeLayer.sizeSp.roundToInt()}"), style = MaterialTheme.typography.bodySmall)
                    Slider(value = activeLayer.sizeSp, onValueChange = { layers[activeIdx] = activeLayer.copy(sizeSp = it) }, valueRange = 14f..90f)
                    Text(tr(lang, "چرخش: ${activeLayer.rotationDeg.roundToInt()}°", "Rotation: ${activeLayer.rotationDeg.roundToInt()}°"), style = MaterialTheme.typography.bodySmall)
                    Slider(value = activeLayer.rotationDeg, onValueChange = { layers[activeIdx] = activeLayer.copy(rotationDeg = it) }, valueRange = -180f..180f)
                    Text(tr(lang, "شفافیت: ${(activeLayer.alpha * 100).roundToInt()}٪", "Opacity: ${(activeLayer.alpha * 100).roundToInt()}%"), style = MaterialTheme.typography.bodySmall)
                    Slider(value = activeLayer.alpha, onValueChange = { layers[activeIdx] = activeLayer.copy(alpha = it) }, valueRange = 0.1f..1f)
                    Text(tr(lang, "فاصله حروف: ${String.format("%.2f", activeLayer.letterSpacing)}", "Letter Spacing: ${String.format("%.2f", activeLayer.letterSpacing)}"), style = MaterialTheme.typography.bodySmall)
                    Slider(value = activeLayer.letterSpacing, onValueChange = { layers[activeIdx] = activeLayer.copy(letterSpacing = it) }, valueRange = -0.05f..0.4f)
                    Text(tr(lang, "حاشیه دور متن: ${activeLayer.strokeWidth.roundToInt()}", "Outline Stroke: ${activeLayer.strokeWidth.roundToInt()}"), style = MaterialTheme.typography.bodySmall)
                    Slider(value = activeLayer.strokeWidth, onValueChange = { layers[activeIdx] = activeLayer.copy(strokeWidth = it) }, valueRange = 0f..12f)

                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(tr(lang, "سایه متن", "Drop Shadow"), style = MaterialTheme.typography.bodySmall)
                        Switch(checked = activeLayer.hasShadow, onCheckedChange = { layers[activeIdx] = activeLayer.copy(hasShadow = it) })
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(tr(lang, "متن گرادیانت (Cyan-Emerald)", "Gradient Text"), style = MaterialTheme.typography.bodySmall)
                        Switch(
                            checked = activeLayer.gradientColorInt != null,
                            onCheckedChange = { on ->
                                layers[activeIdx] = activeLayer.copy(
                                    gradientColorInt = if (on) AndroidColor.parseColor("#10B981") else null
                                )
                            }
                        )
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(tr(lang, "پس‌زمینه کادردار برای متن", "Text Pill Background"), style = MaterialTheme.typography.bodySmall)
                        Switch(
                            checked = activeLayer.bgColorInt != null,
                            onCheckedChange = { on ->
                                layers[activeIdx] = activeLayer.copy(
                                    bgColorInt = if (on) AndroidColor.argb(170, 10, 20, 35) else null
                                )
                            }
                        )
                    }

                    Spacer(Modifier.height(6.dp))
                    Text(tr(lang, "رنگ متن", "Text Color"), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(6.dp))
                    val palette = listOf(
                        AndroidColor.WHITE, AndroidColor.BLACK, AndroidColor.parseColor("#22D3EE"),
                        AndroidColor.parseColor("#10B981"), AndroidColor.parseColor("#F59E0B"), AndroidColor.parseColor("#FB7185")
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        palette.forEach { c ->
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(Color(c))
                                    .border(
                                        width = if (activeLayer.colorInt == c) 2.5.dp else 1.dp,
                                        color = if (activeLayer.colorInt == c) NinePalette.CyanAccent else Color.Gray,
                                        shape = CircleShape
                                    )
                                    .clickable { layers[activeIdx] = activeLayer.copy(colorInt = c) }
                            )
                        }
                    }
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                QualityPresetSelector(selected = qualityPreset, onSelect = { qualityPreset = it })
            }
        }

        item {
            PrimaryStudioButton(
                text = tr(lang, "رندر نهایی و ذخیره عکس", "Render & Save Image"),
                icon = Icons.Filled.Save,
                enabled = selectedUri != null && opState !is OperationState.Processing,
                testTag = "save_text_image_button"
            ) {
                val uri = selectedUri ?: return@PrimaryStudioButton
                scope.launch {
                    val opId = OperationManager.start("افزودن متن", "Rendering Text")
                    opState = OperationState.Processing(0.45f, "در حال اعمال متن‌ها...", "Rendering text layers...")
                    try {
                        val full = engine.decodeSampledBitmap(uri, maxEdge = 3072)
                        val rendered = engine.renderTextLayers(full, layers.toList())
                        full.recycle()
                        val bytes = engine.encodeBitmapToBytes(rendered, ImageOutputFormat.JPEG, qualityPreset.jpegQuality)
                        rendered.recycle()
                        val saved = storage.saveBytesToNineTools(
                            bytes, StorageCategory.IMAGES, "text",
                            "${fileName.substringBeforeLast('.')}_text", "jpg", "image/jpeg"
                        )
                        historyRepository.recordSuccess(
                            ToolCategory.IMAGES.id, "افزودن متن به عکس", "Text on Image",
                            fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes
                        )
                        opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "تصویر با متن ذخیره شد", "Image with text saved")
                    } catch (t: Throwable) {
                        opState = OperationState.Error(t.toAppError())
                    } finally {
                        OperationManager.finish(opId)
                    }
                }
            }
        }

        item {
            when (val st = opState) {
                is OperationState.Processing -> ProcessingProgressCard(st.progress, st.status(lang))
                is OperationState.Success -> OutputResultCard(st.message(lang), st.outputPath, { onOpenOutput(st.data) }, { onShareOutput(st.data) })
                is OperationState.Error -> ErrorBannerCard(st.error.message(lang)) { opState = OperationState.Idle }
                OperationState.Idle -> Unit
            }
        }
        }
    }
}
