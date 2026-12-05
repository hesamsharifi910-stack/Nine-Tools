package com.nine.tools.feature.images

import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.nine.tools.core.common.AppError
import com.nine.tools.core.common.FormatUtils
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
import com.nine.tools.core.ui.theme.JetBrainsMonoFontFamily
import com.nine.tools.core.ui.theme.NinePalette
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun ImageConverterScreen(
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
    var inputName by remember { mutableStateOf("") }
    var inputSize by remember { mutableStateOf(0L) }
    var inputExt by remember { mutableStateOf("") }
    var targetFormat by remember { mutableStateOf(ImageOutputFormat.WEBP) }
    var qualityPreset by remember { mutableStateOf(defaultQuality) }
    var quality by remember { mutableFloatStateOf(defaultQuality.jpegQuality.toFloat()) }
    var jpegBgColor by remember { mutableIntStateOf(AndroidColor.WHITE) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedUri = uri
            val meta = storage.readInputMeta(uri)
            inputName = meta.displayName
            inputSize = meta.sizeBytes
            inputExt = meta.extension.uppercase()
            opState = OperationState.Idle
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.fillMaxWidth().testTag("pick_image_convert")
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(tr(lang, "انتخاب تصویر از گالری", "Select Photo"))
                }
                if (selectedUri != null) {
                    Spacer(Modifier.height(12.dp))
                    AsyncImage(
                        model = selectedUri,
                        contentDescription = inputName,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(200.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black.copy(alpha = 0.25f))
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "$inputName • $inputExt • ${FormatUtils.formatFileSize(inputSize)}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = tr(lang, "فرمت خروجی", "Output Format"),
                    style = MaterialTheme.typography.titleMedium
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ImageOutputFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = targetFormat == fmt,
                            onClick = { targetFormat = fmt },
                            label = { Text(fmt.label) }
                        )
                    }
                }
                if (targetFormat == ImageOutputFormat.JPEG || targetFormat == ImageOutputFormat.WEBP) {
                    Spacer(Modifier.height(10.dp))
                    QualityPresetSelector(
                        selected = qualityPreset,
                        onSelect = {
                            qualityPreset = it
                            quality = it.jpegQuality.toFloat()
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = tr(lang, "کیفیت: ${quality.roundToInt()}٪", "Quality: ${quality.roundToInt()}%"),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Slider(value = quality, onValueChange = { quality = it }, valueRange = 20f..100f)
                }
                if (targetFormat == ImageOutputFormat.JPEG) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = tr(lang, "رنگ پس‌زمینه برای تصاویر شفاف (Alpha):", "Background color for transparent images:"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    val bgChoices = listOf(
                        AndroidColor.WHITE to "White",
                        AndroidColor.BLACK to "Black",
                        AndroidColor.parseColor("#0D1B2A") to "Navy",
                        AndroidColor.parseColor("#E2E8F0") to "Light Gray"
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        bgChoices.forEach { (col, label) ->
                            Box(
                                modifier = Modifier
                                    .size(36.dp)
                                    .clip(CircleShape)
                                    .background(Color(col))
                                    .clickable { jpegBgColor = col }
                                    .padding(2.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                if (jpegBgColor == col) {
                                    Icon(
                                        Icons.Filled.Check,
                                        contentDescription = label,
                                        tint = if (col == AndroidColor.WHITE || col == AndroidColor.parseColor("#E2E8F0")) Color.Black else Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            PrimaryStudioButton(
                text = tr(lang, "تبدیل و ذخیره واقعی", "Convert & Save"),
                icon = Icons.Filled.SwapHoriz,
                enabled = selectedUri != null && opState !is OperationState.Processing,
                testTag = "convert_image_button"
            ) {
                val uri = selectedUri ?: return@PrimaryStudioButton
                scope.launch {
                    val opId = OperationManager.start("تبدیل فرمت عکس", "Converting Image")
                    opState = OperationState.Processing(0.25f, "در حال رمزگشایی...", "Decoding image...")
                    try {
                        val bmp = engine.decodeSampledBitmap(uri, maxEdge = 4096)
                        opState = OperationState.Processing(0.65f, "در حال تبدیل فرمت...", "Encoding ${targetFormat.label}...")
                        val bytes = engine.encodeBitmapToBytes(bmp, targetFormat, quality.roundToInt(), jpegBgColor)
                        bmp.recycle()
                        val tempOut = storage.createTempWorkFile("imgconv_", targetFormat.ext)
                        val saved = try {
                            tempOut.writeBytes(bytes)
                            if (targetFormat == ImageOutputFormat.JPEG) {
                                runCatching { engine.copyExifSafe(uri, tempOut) }
                            }
                            storage.saveFileToNineTools(
                                sourceFile = tempOut,
                                category = StorageCategory.IMAGES,
                                subfolder = "convert",
                                baseName = inputName.substringBeforeLast('.'),
                                extension = targetFormat.ext,
                                mimeType = targetFormat.mime
                            )
                        } finally {
                            tempOut.delete()
                        }
                        historyRepository.recordSuccess(
                            categoryId = ToolCategory.IMAGES.id,
                            operationNameFa = "تغییر فرمت عکس (${targetFormat.ext.uppercase()})",
                            operationNameEn = "Convert Image (${targetFormat.ext.uppercase()})",
                            inputFileName = inputName,
                            outputFileName = saved.fileName,
                            outputPath = saved.displayPath,
                            outputUri = saved.uri.toString(),
                            mimeType = saved.mimeType,
                            outputSizeBytes = saved.sizeBytes,
                            detailMessage = "${FormatUtils.formatFileSize(inputSize)} -> ${FormatUtils.formatFileSize(saved.sizeBytes)}"
                        )
                        opState = OperationState.Success(
                            data = saved,
                            outputPath = saved.displayPath,
                            outputUriString = saved.uri.toString(),
                            messageFa = "تبدیل شد (${FormatUtils.formatFileSize(saved.sizeBytes)})",
                            messageEn = "Converted (${FormatUtils.formatFileSize(saved.sizeBytes)})"
                        )
                    } catch (t: Throwable) {
                        val err = if (t is UnsupportedOperationException) {
                            AppError.UnsupportedFormat(targetFormat.label)
                        } else t.toAppError()
                        historyRepository.recordFailure(ToolCategory.IMAGES.id, "تغییر فرمت عکس", "Convert Image", inputName, err.message(lang))
                        opState = OperationState.Error(err)
                    } finally {
                        OperationManager.finish(opId)
                    }
                }
            }
        }

        item {
            when (val st = opState) {
                is OperationState.Processing -> ProcessingProgressCard(st.progress, st.status(lang))
                is OperationState.Success -> OutputResultCard(
                    message = st.message(lang),
                    outputPath = st.outputPath,
                    onOpen = { onOpenOutput(st.data) },
                    onShare = { onShareOutput(st.data) }
                )
                is OperationState.Error -> ErrorBannerCard(st.error.message(lang)) { opState = OperationState.Idle }
                OperationState.Idle -> Unit
            }
        }
    }
}

@Composable
fun ImageCompressorScreen(
    engine: ImageProcessingEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    defaultQuality: QualityPreset,
    onOpenOutput: (SavedOutput) -> Unit,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var selectedUris by remember { mutableStateOf<List<Uri>>(emptyList()) }
    var qualityPreset by remember { mutableStateOf(defaultQuality) }
    var quality by remember { mutableFloatStateOf(defaultQuality.jpegQuality.coerceAtMost(85).toFloat()) }
    var maxEdge by remember { mutableFloatStateOf(2048f) }
    var keepExif by remember { mutableStateOf(true) }
    var totalOrigBytes by remember { mutableStateOf(0L) }
    var opState by remember { mutableStateOf<OperationState<List<SavedOutput>>>(OperationState.Idle) }

    val multiPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 20)
    ) { uris ->
        if (uris.isNotEmpty()) {
            selectedUris = uris
            totalOrigBytes = uris.sumOf { storage.readInputMeta(it).sizeBytes }
            opState = OperationState.Idle
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        multiPicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    },
                    modifier = Modifier.fillMaxWidth().testTag("pick_images_compress")
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(tr(lang, "انتخاب یک یا چند تصویر (پردازش دسته‌ای)", "Select One or Multiple Photos (Batch)"))
                }
                if (selectedUris.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = tr(
                            lang,
                            "${selectedUris.size} تصویر انتخاب شد • حجم کل اصلی: ${FormatUtils.formatFileSize(totalOrigBytes)}",
                            "${selectedUris.size} photo(s) selected • Total original: ${FormatUtils.formatFileSize(totalOrigBytes)}"
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = NinePalette.CyanAccent
                    )
                    val approxFactor = (quality / 100f) * (maxEdge / 4096f).coerceIn(0.25f, 1f) * 0.65f
                    val estBytes = (totalOrigBytes * approxFactor).toLong().coerceAtLeast(1024L)
                    Text(
                        text = tr(
                            lang,
                            "حجم تقریبی خروجی: ~${FormatUtils.formatFileSize(estBytes)}",
                            "Estimated output size: ~${FormatUtils.formatFileSize(estBytes)}"
                        ),
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                QualityPresetSelector(
                    selected = qualityPreset,
                    onSelect = {
                        qualityPreset = it
                        quality = it.jpegQuality.coerceAtMost(95).toFloat()
                    }
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = tr(lang, "کیفیت خروجی: ${quality.roundToInt()}٪", "Output Quality: ${quality.roundToInt()}%"),
                    style = MaterialTheme.typography.titleMedium
                )
                Slider(value = quality, onValueChange = { quality = it }, valueRange = 10f..95f)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = tr(
                        lang,
                        "حداکثر رزولوشن ضلع بزرگ: ${maxEdge.roundToInt()} px",
                        "Max Long Edge Resolution: ${maxEdge.roundToInt()} px"
                    ),
                    style = MaterialTheme.typography.titleMedium
                )
                Slider(value = maxEdge, onValueChange = { maxEdge = it }, valueRange = 640f..4096f)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = tr(lang, "حفظ اطلاعات دوربین و EXIF", "Keep EXIF Metadata"),
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Switch(checked = keepExif, onCheckedChange = { keepExif = it })
                }
            }
        }

        item {
            PrimaryStudioButton(
                text = tr(lang, "شروع فشرده‌سازی", "Compress & Save"),
                icon = Icons.Filled.Compress,
                enabled = selectedUris.isNotEmpty() && opState !is OperationState.Processing,
                testTag = "compress_images_button"
            ) {
                scope.launch {
                    val opId = OperationManager.start("کاهش حجم عکس", "Compressing Images")
                    val results = mutableListOf<SavedOutput>()
                    try {
                        selectedUris.forEachIndexed { idx, uri ->
                            val meta = storage.readInputMeta(uri)
                            opState = OperationState.Processing(
                                progress = (idx.toFloat() / selectedUris.size),
                                statusFa = "فشرده‌سازی ${idx + 1} از ${selectedUris.size}...",
                                statusEn = "Compressing ${idx + 1} of ${selectedUris.size}..."
                            )
                            val bmp = engine.decodeSampledBitmap(uri, maxEdge = maxEdge.roundToInt())
                            val bytes = engine.encodeBitmapToBytes(bmp, ImageOutputFormat.JPEG, quality.roundToInt())
                            bmp.recycle()
                            val temp = storage.createTempWorkFile("cmp_", "jpg")
                            temp.writeBytes(bytes)
                            if (keepExif) {
                                runCatching { engine.copyExifSafe(uri, temp) }
                            }
                            val saved = storage.saveFileToNineTools(
                                sourceFile = temp,
                                category = StorageCategory.IMAGES,
                                subfolder = "compress",
                                baseName = "${meta.displayName.substringBeforeLast('.')}_cmp",
                                extension = "jpg",
                                mimeType = "image/jpeg"
                            )
                            temp.delete()
                            results.add(saved)
                            historyRepository.recordSuccess(
                                categoryId = ToolCategory.IMAGES.id,
                                operationNameFa = "کاهش حجم عکس",
                                operationNameEn = "Compress Image",
                                inputFileName = meta.displayName,
                                outputFileName = saved.fileName,
                                outputPath = saved.displayPath,
                                outputUri = saved.uri.toString(),
                                mimeType = saved.mimeType,
                                outputSizeBytes = saved.sizeBytes
                            )
                        }
                        val outTotal = results.sumOf { it.sizeBytes }
                        val savedPct = if (totalOrigBytes > 0) (((totalOrigBytes - outTotal) * 100.0) / totalOrigBytes).roundToInt() else 0
                        opState = OperationState.Success(
                            data = results,
                            outputPath = results.lastOrNull()?.displayPath.orEmpty(),
                            outputUriString = results.lastOrNull()?.uri?.toString().orEmpty(),
                            messageFa = "${results.size} تصویر ذخیره شد • کاهش حجم: $savedPct٪ (${FormatUtils.formatFileSize(outTotal)})",
                            messageEn = "${results.size} saved • Reduction: $savedPct% (${FormatUtils.formatFileSize(outTotal)})"
                        )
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
                is OperationState.Success -> {
                    val last = st.data.lastOrNull()
                    OutputResultCard(
                        message = st.message(lang),
                        outputPath = st.outputPath,
                        onOpen = last?.let { { onOpenOutput(it) } },
                        onShare = last?.let { { onShareOutput(it) } }
                    )
                }
                is OperationState.Error -> ErrorBannerCard(st.error.message(lang)) { opState = OperationState.Idle }
                OperationState.Idle -> Unit
            }
        }
    }
}

private enum class CropAspect(val label: String, val ratio: Float?) {
    FREE("Free", null),
    SQUARE("1:1", 1f),
    THREE_FOUR("3:4", 3f / 4f),
    FOUR_THREE("4:3", 4f / 3f),
    THREE_TWO("3:2", 3f / 2f),
    SIXTEEN_NINE("16:9", 16f / 9f)
}

private enum class CropDragHandle {
    NONE,
    TOP_LEFT,
    TOP_RIGHT,
    BOTTOM_LEFT,
    BOTTOM_RIGHT,
    LEFT_EDGE,
    RIGHT_EDGE,
    TOP_EDGE,
    BOTTOM_EDGE,
    MOVE
}

private data class NormCropRect(
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
)

private fun fitCropRectForAspect(targetRatio: Float?, imgAspect: Float): NormCropRect {
    if (targetRatio == null || imgAspect <= 0f) {
        return NormCropRect(0.06f, 0.06f, 0.94f, 0.94f)
    }
    val normRatio = targetRatio / imgAspect
    var w = 0.86f
    var h = w / normRatio
    if (h > 0.86f) {
        h = 0.86f
        w = (h * normRatio).coerceIn(0.14f, 0.86f)
    }
    val left = (0.5f - w / 2f).coerceIn(0f, 1f - w)
    val top = (0.5f - h / 2f).coerceIn(0f, 1f - h)
    return NormCropRect(left, top, left + w, top + h)
}

private fun hitTestCropHandle(
    pos: Offset,
    leftPx: Float,
    topPx: Float,
    rightPx: Float,
    bottomPx: Float,
    cornerHitPx: Float,
    edgeHitPx: Float
): CropDragHandle {
    val corners = listOf(
        CropDragHandle.TOP_LEFT to Offset(leftPx, topPx),
        CropDragHandle.TOP_RIGHT to Offset(rightPx, topPx),
        CropDragHandle.BOTTOM_LEFT to Offset(leftPx, bottomPx),
        CropDragHandle.BOTTOM_RIGHT to Offset(rightPx, bottomPx)
    )
    val nearestCorner = corners.minByOrNull { (_, c) ->
        kotlin.math.hypot(pos.x - c.x, pos.y - c.y)
    }
    if (nearestCorner != null) {
        val dist = kotlin.math.hypot(pos.x - nearestCorner.second.x, pos.y - nearestCorner.second.y)
        if (dist <= cornerHitPx) return nearestCorner.first
    }

    val nearLeft = abs(pos.x - leftPx) <= edgeHitPx && pos.y in (topPx - edgeHitPx)..(bottomPx + edgeHitPx)
    val nearRight = abs(pos.x - rightPx) <= edgeHitPx && pos.y in (topPx - edgeHitPx)..(bottomPx + edgeHitPx)
    val nearTop = abs(pos.y - topPx) <= edgeHitPx && pos.x in (leftPx - edgeHitPx)..(rightPx + edgeHitPx)
    val nearBottom = abs(pos.y - bottomPx) <= edgeHitPx && pos.x in (leftPx - edgeHitPx)..(rightPx + edgeHitPx)

    return when {
        nearLeft && nearTop -> CropDragHandle.TOP_LEFT
        nearRight && nearTop -> CropDragHandle.TOP_RIGHT
        nearLeft && nearBottom -> CropDragHandle.BOTTOM_LEFT
        nearRight && nearBottom -> CropDragHandle.BOTTOM_RIGHT
        nearLeft -> CropDragHandle.LEFT_EDGE
        nearRight -> CropDragHandle.RIGHT_EDGE
        nearTop -> CropDragHandle.TOP_EDGE
        nearBottom -> CropDragHandle.BOTTOM_EDGE
        pos.x in leftPx..rightPx && pos.y in topPx..bottomPx -> CropDragHandle.MOVE
        else -> CropDragHandle.NONE
    }
}

private fun applyCropDrag(
    cur: NormCropRect,
    handle: CropDragHandle,
    dx: Float,
    dy: Float,
    targetRatio: Float?,
    imgAspect: Float
): NormCropRect {
    if (handle == CropDragHandle.NONE) return cur
    val minFrac = 0.12f

    if (handle == CropDragHandle.MOVE) {
        val w = cur.right - cur.left
        val h = cur.bottom - cur.top
        val newL = (cur.left + dx).coerceIn(0f, (1f - w).coerceAtLeast(0f))
        val newT = (cur.top + dy).coerceIn(0f, (1f - h).coerceAtLeast(0f))
        return NormCropRect(newL, newT, newL + w, newT + h)
    }

    if (targetRatio == null || imgAspect <= 0f) {
        var l = cur.left
        var t = cur.top
        var r = cur.right
        var b = cur.bottom
        when (handle) {
            CropDragHandle.LEFT_EDGE -> l = (l + dx).coerceIn(0f, r - minFrac)
            CropDragHandle.RIGHT_EDGE -> r = (r + dx).coerceIn(l + minFrac, 1f)
            CropDragHandle.TOP_EDGE -> t = (t + dy).coerceIn(0f, b - minFrac)
            CropDragHandle.BOTTOM_EDGE -> b = (b + dy).coerceIn(t + minFrac, 1f)
            CropDragHandle.TOP_LEFT -> {
                l = (l + dx).coerceIn(0f, r - minFrac)
                t = (t + dy).coerceIn(0f, b - minFrac)
            }
            CropDragHandle.TOP_RIGHT -> {
                r = (r + dx).coerceIn(l + minFrac, 1f)
                t = (t + dy).coerceIn(0f, b - minFrac)
            }
            CropDragHandle.BOTTOM_LEFT -> {
                l = (l + dx).coerceIn(0f, r - minFrac)
                b = (b + dy).coerceIn(t + minFrac, 1f)
            }
            CropDragHandle.BOTTOM_RIGHT -> {
                r = (r + dx).coerceIn(l + minFrac, 1f)
                b = (b + dy).coerceIn(t + minFrac, 1f)
            }
            else -> Unit
        }
        return NormCropRect(l, t, r, b)
    }

    // Fixed aspect ratio mode (exact 1:1, 3:4, 4:3, 3:2, 16:9 in pixel space)
    val normRatio = (targetRatio / imgAspect).coerceAtLeast(0.05f)
    val minW = if (normRatio >= 1f) (minFrac * normRatio).coerceAtMost(0.42f) else minFrac
    val minH = (minW / normRatio).coerceAtMost(0.42f)

    var l = cur.left
    var t = cur.top
    var r = cur.right
    var b = cur.bottom

    when (handle) {
        CropDragHandle.BOTTOM_RIGHT -> {
            val maxW = min(1f - l, (1f - t) * normRatio)
            val newW = ((r + dx) - l).coerceIn(minW.coerceAtMost(maxW), maxW)
            r = l + newW
            b = t + newW / normRatio
        }
        CropDragHandle.BOTTOM_LEFT -> {
            val maxW = min(r, (1f - t) * normRatio)
            val newW = (r - (l + dx)).coerceIn(minW.coerceAtMost(maxW), maxW)
            l = r - newW
            b = t + newW / normRatio
        }
        CropDragHandle.TOP_RIGHT -> {
            val maxW = min(1f - l, b * normRatio)
            val newW = ((r + dx) - l).coerceIn(minW.coerceAtMost(maxW), maxW)
            r = l + newW
            t = b - newW / normRatio
        }
        CropDragHandle.TOP_LEFT -> {
            val maxW = min(r, b * normRatio)
            val newW = (r - (l + dx)).coerceIn(minW.coerceAtMost(maxW), maxW)
            l = r - newW
            t = b - newW / normRatio
        }
        CropDragHandle.RIGHT_EDGE -> {
            val cy = (t + b) / 2f
            val maxHFromCy = 2f * min(cy, 1f - cy)
            val maxW = min(1f - l, maxHFromCy * normRatio)
            val newW = ((r + dx) - l).coerceIn(minW.coerceAtMost(maxW), maxW)
            val newH = newW / normRatio
            r = l + newW
            t = cy - newH / 2f
            b = cy + newH / 2f
        }
        CropDragHandle.LEFT_EDGE -> {
            val cy = (t + b) / 2f
            val maxHFromCy = 2f * min(cy, 1f - cy)
            val maxW = min(r, maxHFromCy * normRatio)
            val newW = (r - (l + dx)).coerceIn(minW.coerceAtMost(maxW), maxW)
            val newH = newW / normRatio
            l = r - newW
            t = cy - newH / 2f
            b = cy + newH / 2f
        }
        CropDragHandle.BOTTOM_EDGE -> {
            val cx = (l + r) / 2f
            val maxWFromCx = 2f * min(cx, 1f - cx)
            val maxH = min(1f - t, maxWFromCx / normRatio)
            val newH = ((b + dy) - t).coerceIn(minH.coerceAtMost(maxH), maxH)
            val newW = newH * normRatio
            b = t + newH
            l = cx - newW / 2f
            r = cx + newW / 2f
        }
        CropDragHandle.TOP_EDGE -> {
            val cx = (l + r) / 2f
            val maxWFromCx = 2f * min(cx, 1f - cx)
            val maxH = min(b, maxWFromCx / normRatio)
            val newH = (b - (t + dy)).coerceIn(minH.coerceAtMost(maxH), maxH)
            val newW = newH * normRatio
            t = b - newH
            l = cx - newW / 2f
            r = cx + newW / 2f
        }
        else -> Unit
    }
    val safeL = l.coerceIn(0f, 0.92f)
    val safeT = t.coerceIn(0f, 0.92f)
    val safeR = r.coerceIn((safeL + 0.06f).coerceAtMost(1f), 1f)
    val safeB = b.coerceIn((safeT + 0.06f).coerceAtMost(1f), 1f)
    return NormCropRect(
        left = safeL,
        top = safeT,
        right = safeR,
        bottom = safeB
    )
}

@Composable
fun ImageCropperScreen(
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
    var previewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var fullDims by remember { mutableStateOf(0 to 0) }
    var fileName by remember { mutableStateOf("image") }
    var aspect by remember { mutableStateOf(CropAspect.FREE) }
    var rotationDeg by remember { mutableFloatStateOf(0f) }
    var cropRect by remember { mutableStateOf(NormCropRect(0.06f, 0.06f, 0.94f, 0.94f)) }
    var activeHandle by remember { mutableStateOf(CropDragHandle.NONE) }
    var outputFormat by remember { mutableStateOf(ImageOutputFormat.JPEG) }
    var qualityPreset by remember { mutableStateOf(defaultQuality) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedUri = uri
            fileName = storage.readInputMeta(uri).displayName
            fullDims = engine.readImageBounds(uri)
            rotationDeg = 0f
            opState = OperationState.Idle
        }
    }

    LaunchedEffect(selectedUri, rotationDeg) {
        val uri = selectedUri ?: return@LaunchedEffect
        runCatching {
            val base = engine.decodeSampledBitmap(uri, maxEdge = 1200)
            val rotated = if (rotationDeg % 360f != 0f) {
                engine.cropAndRotate(base, 0f, 0f, 1f, 1f, rotationDeg).also { base.recycle() }
            } else base
            previewBmp = rotated
            val rotAspect = rotated.width.toFloat() / rotated.height.coerceAtLeast(1)
            cropRect = fitCropRectForAspect(aspect.ratio, rotAspect)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.weight(1f).testTag("pick_image_crop")
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(tr(lang, "انتخاب عکس", "Pick Photo"))
                }
                OutlinedButton(
                    onClick = { rotationDeg = (rotationDeg + 90f) % 360f },
                    enabled = selectedUri != null,
                    modifier = Modifier.testTag("crop_rotate_button")
                ) {
                    Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null)
                    Spacer(Modifier.width(4.dp))
                    Text("${rotationDeg.toInt()}°")
                }
                if (previewBmp != null) {
                    OutlinedButton(
                        onClick = {
                            val bmp = previewBmp ?: return@OutlinedButton
                            val imgR = bmp.width.toFloat() / bmp.height.coerceAtLeast(1)
                            cropRect = fitCropRectForAspect(aspect.ratio, imgR)
                        },
                        modifier = Modifier.testTag("crop_reset_button")
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = tr(lang, "بازنشانی کادر", "Reset Crop"))
                    }
                }
            }

            if (previewBmp != null) {
                val bmp = previewBmp!!
                val imgAspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1)
                val latestRect by rememberUpdatedState(cropRect)
                val latestAspect by rememberUpdatedState(aspect)
                val latestImgAspect by rememberUpdatedState(imgAspect)

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(265.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.Black),
                    contentAlignment = Alignment.Center
                ) {
                    val containerRatio = maxWidth.value / maxHeight.value.coerceAtLeast(1f)
                    val fitW = if (imgAspect >= containerRatio) maxWidth else maxHeight * imgAspect
                    val fitH = if (imgAspect >= containerRatio) maxWidth / imgAspect else maxHeight

                    Box(modifier = Modifier.size(fitW, fitH)) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize()
                        )
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .testTag("samsung_crop_overlay")
                                .pointerInput(Unit) {
                                    val cornerHitPx = 34.dp.toPx()
                                    val edgeHitPx = 26.dp.toPx()
                                    detectDragGestures(
                                        onDragStart = { startPos ->
                                            val r = latestRect
                                            activeHandle = hitTestCropHandle(
                                                pos = startPos,
                                                leftPx = r.left * size.width,
                                                topPx = r.top * size.height,
                                                rightPx = r.right * size.width,
                                                bottomPx = r.bottom * size.height,
                                                cornerHitPx = cornerHitPx,
                                                edgeHitPx = edgeHitPx
                                            )
                                        },
                                        onDragEnd = { activeHandle = CropDragHandle.NONE },
                                        onDragCancel = { activeHandle = CropDragHandle.NONE },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            val dx = dragAmount.x / size.width.coerceAtLeast(1)
                                            val dy = dragAmount.y / size.height.coerceAtLeast(1)
                                            cropRect = applyCropDrag(
                                                cur = latestRect,
                                                handle = activeHandle,
                                                dx = dx,
                                                dy = dy,
                                                targetRatio = latestAspect.ratio,
                                                imgAspect = latestImgAspect
                                            )
                                        }
                                    )
                                }
                        ) {
                            val left = cropRect.left * size.width
                            val top = cropRect.top * size.height
                            val right = cropRect.right * size.width
                            val bottom = cropRect.bottom * size.height
                            val boxW = (right - left).coerceAtLeast(1f)
                            val boxH = (bottom - top).coerceAtLeast(1f)

                            // Scrim outside crop window
                            val scrim = Color.Black.copy(alpha = 0.56f)
                            drawRect(scrim, size = Size(size.width, top))
                            drawRect(scrim, topLeft = Offset(0f, bottom), size = Size(size.width, (size.height - bottom).coerceAtLeast(0f)))
                            drawRect(scrim, topLeft = Offset(0f, top), size = Size(left, boxH))
                            drawRect(scrim, topLeft = Offset(right, top), size = Size((size.width - right).coerceAtLeast(0f), boxH))

                            // Rule-of-thirds interior lines
                            val gridColor = Color.White.copy(alpha = 0.40f)
                            val gridStroke = 0.9.dp.toPx()
                            drawLine(gridColor, Offset(left + boxW / 3f, top), Offset(left + boxW / 3f, bottom), gridStroke)
                            drawLine(gridColor, Offset(left + boxW * 2f / 3f, top), Offset(left + boxW * 2f / 3f, bottom), gridStroke)
                            drawLine(gridColor, Offset(left, top + boxH / 3f), Offset(right, top + boxH / 3f), gridStroke)
                            drawLine(gridColor, Offset(left, top + boxH * 2f / 3f), Offset(right, top + boxH * 2f / 3f), gridStroke)

                            // Crisp frame border
                            drawRect(
                                color = Color.White.copy(alpha = 0.88f),
                                topLeft = Offset(left, top),
                                size = Size(boxW, boxH),
                                style = Stroke(width = 1.4.dp.toPx())
                            )

                            // Samsung-style 4 centered edge handle bars
                            val barLenH = min(boxW * 0.34f, 28.dp.toPx())
                            val barLenV = min(boxH * 0.34f, 28.dp.toPx())
                            val barThickness = 4.dp.toPx()
                            val edgeColor = NinePalette.CyanAccent

                            drawRoundRect(
                                color = edgeColor,
                                topLeft = Offset((left + right) / 2f - barLenH / 2f, top - barThickness / 2f),
                                size = Size(barLenH, barThickness),
                                cornerRadius = CornerRadius(barThickness / 2f, barThickness / 2f)
                            )
                            drawRoundRect(
                                color = edgeColor,
                                topLeft = Offset((left + right) / 2f - barLenH / 2f, bottom - barThickness / 2f),
                                size = Size(barLenH, barThickness),
                                cornerRadius = CornerRadius(barThickness / 2f, barThickness / 2f)
                            )
                            drawRoundRect(
                                color = edgeColor,
                                topLeft = Offset(left - barThickness / 2f, (top + bottom) / 2f - barLenV / 2f),
                                size = Size(barThickness, barLenV),
                                cornerRadius = CornerRadius(barThickness / 2f, barThickness / 2f)
                            )
                            drawRoundRect(
                                color = edgeColor,
                                topLeft = Offset(right - barThickness / 2f, (top + bottom) / 2f - barLenV / 2f),
                                size = Size(barThickness, barLenV),
                                cornerRadius = CornerRadius(barThickness / 2f, barThickness / 2f)
                            )

                            // Samsung-style 4 L-shaped corner handles
                            val arm = min(min(boxW, boxH) * 0.28f, 20.dp.toPx())
                            val cornerStroke = 3.5.dp.toPx()
                            val cornerColor = Color.White

                            // Top-Left
                            drawLine(cornerColor, Offset(left, top), Offset(left + arm, top), cornerStroke, StrokeCap.Round)
                            drawLine(cornerColor, Offset(left, top), Offset(left, top + arm), cornerStroke, StrokeCap.Round)
                            // Top-Right
                            drawLine(cornerColor, Offset(right, top), Offset(right - arm, top), cornerStroke, StrokeCap.Round)
                            drawLine(cornerColor, Offset(right, top), Offset(right, top + arm), cornerStroke, StrokeCap.Round)
                            // Bottom-Left
                            drawLine(cornerColor, Offset(left, bottom), Offset(left + arm, bottom), cornerStroke, StrokeCap.Round)
                            drawLine(cornerColor, Offset(left, bottom), Offset(left, bottom - arm), cornerStroke, StrokeCap.Round)
                            // Bottom-Right
                            drawLine(cornerColor, Offset(right, bottom), Offset(right - arm, bottom), cornerStroke, StrokeCap.Round)
                            drawLine(cornerColor, Offset(right, bottom), Offset(right, bottom - arm), cornerStroke, StrokeCap.Round)
                        }
                    }
                }

                val rotW = if (rotationDeg.toInt() % 180 != 0) fullDims.second else fullDims.first
                val rotH = if (rotationDeg.toInt() % 180 != 0) fullDims.first else fullDims.second
                val baseW = if (rotW > 0) rotW else bmp.width
                val baseH = if (rotH > 0) rotH else bmp.height
                val outPxW = ((cropRect.right - cropRect.left) * baseW).roundToInt().coerceAtLeast(1)
                val outPxH = ((cropRect.bottom - cropRect.top) * baseH).roundToInt().coerceAtLeast(1)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = tr(lang, "گوشه‌ها یا لبه‌های کادر را بکشید", "Drag any edge or corner handle to crop"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "$outPxW × $outPxH px",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = NinePalette.CyanAccent
                    )
                }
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
                    Text(tr(lang, "نسبت برش", "Aspect Ratio"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CropAspect.entries.forEach { a ->
                            FilterChip(
                                selected = aspect == a,
                                onClick = {
                                    aspect = a
                                    val bmp = previewBmp
                                    if (bmp != null) {
                                        val imgR = bmp.width.toFloat() / bmp.height.coerceAtLeast(1)
                                        cropRect = fitCropRectForAspect(a.ratio, imgR)
                                    }
                                },
                                modifier = Modifier.testTag("crop_aspect_${a.name.lowercase()}"),
                                label = { Text(a.label) }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(tr(lang, "فرمت خروجی", "Output Format"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ImageOutputFormat.entries.forEach { fmt ->
                            FilterChip(
                                selected = outputFormat == fmt,
                                onClick = { outputFormat = fmt },
                                label = { Text(fmt.label) }
                            )
                        }
                    }
                    if (outputFormat != ImageOutputFormat.PNG) {
                        Spacer(Modifier.height(8.dp))
                        QualityPresetSelector(selected = qualityPreset, onSelect = { qualityPreset = it })
                    }
                }
            }

            item {
                PrimaryStudioButton(
                    text = tr(lang, "برش و ذخیره تصویر", "Crop & Save"),
                    icon = Icons.Filled.Crop,
                    enabled = selectedUri != null && opState !is OperationState.Processing,
                    testTag = "crop_save_button"
                ) {
                    val uri = selectedUri ?: return@PrimaryStudioButton
                    scope.launch {
                        val opId = OperationManager.start("برش تصویر", "Cropping Image")
                        opState = OperationState.Processing(0.4f, "در حال برش دقیق...", "Cropping image...")
                        try {
                            val full = engine.decodeSampledBitmap(uri, maxEdge = 4096)
                            val left = cropRect.left.coerceIn(0f, 0.94f)
                            val top = cropRect.top.coerceIn(0f, 0.94f)
                            val right = cropRect.right.coerceIn(left + 0.05f, 1f)
                            val bottom = cropRect.bottom.coerceIn(top + 0.05f, 1f)
                            val cropped = engine.cropAndRotate(full, left, top, right, bottom, rotationDeg)
                            if (cropped !== full) full.recycle()
                            val bytes = engine.encodeBitmapToBytes(cropped, outputFormat, qualityPreset.jpegQuality)
                            cropped.recycle()
                            val saved = storage.saveBytesToNineTools(
                                bytes, StorageCategory.IMAGES, "resize",
                                "${fileName.substringBeforeLast('.')}_crop", outputFormat.ext, outputFormat.mime
                            )
                            historyRepository.recordSuccess(
                                ToolCategory.IMAGES.id, "برش تصویر", "Crop Image",
                                fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes
                            )
                            opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "برش ذخیره شد", "Cropped image saved")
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

@Composable
fun ImageDimensionChangerScreen(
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
    var previewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var origW by remember { mutableIntStateOf(0) }
    var origH by remember { mutableIntStateOf(0) }
    var widthStr by remember { mutableStateOf("1080") }
    var heightStr by remember { mutableStateOf("1080") }
    var lockAspect by remember { mutableStateOf(false) }
    var outputFormat by remember { mutableStateOf(ImageOutputFormat.PNG) }
    var qualityPreset by remember { mutableStateOf(defaultQuality) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedUri = uri
            previewBmp = null
            fileName = storage.readInputMeta(uri).displayName
            val (w, h) = engine.readImageBounds(uri)
            origW = w; origH = h
            widthStr = w.toString(); heightStr = h.toString()
            opState = OperationState.Idle
        }
    }

    LaunchedEffect(selectedUri) {
        val uri = selectedUri ?: return@LaunchedEffect
        runCatching {
            val bmp = engine.decodeSampledBitmap(uri, maxEdge = 900)
            previewBmp = bmp
            if (origW <= 0 || origH <= 0) {
                origW = bmp.width
                origH = bmp.height
                widthStr = bmp.width.toString()
                heightStr = bmp.height.toString()
            }
        }
    }

    val targetW = widthStr.toIntOrNull() ?: origW
    val targetH = heightStr.toIntOrNull() ?: origH
    val aspectDistorted = origW > 0 && origH > 0 && targetW > 0 && targetH > 0 &&
        kotlin.math.abs((origW.toFloat() / origH) - (targetW.toFloat() / targetH)) > 0.03f

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.fillMaxWidth().testTag("pick_image_dimensions")
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(tr(lang, "انتخاب تصویر", "Select Photo"))
                }
                if (previewBmp != null) {
                    Spacer(Modifier.height(12.dp))
                    Image(
                        bitmap = previewBmp!!.asImageBitmap(),
                        contentDescription = tr(lang, "پیش‌نمایش ثابت تصویر", "Static photo preview"),
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black.copy(alpha = 0.20f))
                            .testTag("dimensions_static_preview")
                    )
                }
                if (selectedUri != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = tr(lang, "ابعاد اصلی: $origW × $origH پیکسل", "Original: $origW × $origH px"),
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = NinePalette.CyanAccent
                    )
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(tr(lang, "قفل نسبت تصویر", "Lock Aspect Ratio"), style = MaterialTheme.typography.titleMedium)
                    IconButton(onClick = { lockAspect = !lockAspect }) {
                        Icon(
                            if (lockAspect) Icons.Filled.Link else Icons.Filled.LinkOff,
                            contentDescription = null,
                            tint = if (lockAspect) NinePalette.EmeraldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = widthStr,
                        onValueChange = { v ->
                            widthStr = v.filter { it.isDigit() }
                            if (lockAspect && origW > 0 && origH > 0) {
                                val nw = widthStr.toIntOrNull()
                                if (nw != null && nw > 0) {
                                    heightStr = ((nw.toFloat() * origH) / origW).roundToInt().toString()
                                }
                            }
                        },
                        label = { Text(tr(lang, "عرض (px)", "Width (px)")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = heightStr,
                        onValueChange = { v ->
                            heightStr = v.filter { it.isDigit() }
                            if (lockAspect && origW > 0 && origH > 0) {
                                val nh = heightStr.toIntOrNull()
                                if (nh != null && nh > 0) {
                                    widthStr = ((nh.toFloat() * origW) / origH).roundToInt().toString()
                                }
                            }
                        },
                        label = { Text(tr(lang, "ارتفاع (px)", "Height (px)")) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.weight(1f)
                    )
                }
                if (aspectDistorted && !lockAspect) {
                    Spacer(Modifier.height(10.dp))
                    Surface(
                        color = NinePalette.AmberAccent.copy(alpha = 0.16f),
                        border = BorderStroke(1.dp, NinePalette.AmberAccent.copy(alpha = 0.5f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = NinePalette.AmberAccent)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = tr(
                                    lang,
                                    "هشدار: نسبت عرض به ارتفاع تغییر کرده و تصویر به‌صورت واقعی کشیده یا فشرده (Stretch) خواهد شد.",
                                    "Warning: Aspect ratio differs from original; the image will be stretched/squashed without cropping."
                                ),
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(tr(lang, "فرمت خروجی", "Output Format"), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ImageOutputFormat.entries.forEach { fmt ->
                        FilterChip(
                            selected = outputFormat == fmt,
                            onClick = { outputFormat = fmt },
                            label = { Text(fmt.label) }
                        )
                    }
                }
                if (outputFormat != ImageOutputFormat.PNG) {
                    Spacer(Modifier.height(8.dp))
                    QualityPresetSelector(selected = qualityPreset, onSelect = { qualityPreset = it })
                }
            }
        }

        item {
            PrimaryStudioButton(
                text = tr(lang, "تغییر ابعاد و ذخیره", "Resize & Save"),
                icon = Icons.Filled.Save,
                enabled = selectedUri != null && targetW in 16..8192 && targetH in 16..8192,
                testTag = "resize_dimensions_button"
            ) {
                val uri = selectedUri ?: return@PrimaryStudioButton
                scope.launch {
                    val opId = OperationManager.start("تغییر ابعاد", "Resizing Dimensions")
                    opState = OperationState.Processing(0.4f, "در حال تغییر ابعاد...", "Resizing to ${targetW}x${targetH}...")
                    try {
                        val src = engine.decodeSampledBitmap(uri, maxEdge = 4096)
                        val resized = engine.resizeStretch(src, targetW, targetH)
                        if (resized !== src) src.recycle()
                        val bytes = engine.encodeBitmapToBytes(resized, outputFormat, qualityPreset.jpegQuality)
                        resized.recycle()
                        val saved = storage.saveBytesToNineTools(
                            bytes, StorageCategory.IMAGES, "dimensions",
                            "${fileName.substringBeforeLast('.')}_${targetW}x${targetH}", outputFormat.ext, outputFormat.mime
                        )
                        historyRepository.recordSuccess(
                            ToolCategory.IMAGES.id, "تغییر ابعاد (${targetW}×${targetH})", "Resize (${targetW}×${targetH})",
                            fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes
                        )
                        opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "ابعاد تصویر تغییر یافت", "Image resized successfully")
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

@Composable
fun ImageMetadataScreen(
    engine: ImageProcessingEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    onOpenOutput: (SavedOutput) -> Unit,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("") }
    var formatExt by remember { mutableStateOf("") }
    var fileSize by remember { mutableStateOf(0L) }
    var info by remember { mutableStateOf<ExifMetadataInfo?>(null) }
    var artist by remember { mutableStateOf("") }
    var copyright by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var userComment by remember { mutableStateOf("") }
    var dateTime by remember { mutableStateOf("") }
    var stripGps by remember { mutableStateOf(false) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedUri = uri
            val meta = storage.readInputMeta(uri)
            fileName = meta.displayName
            formatExt = meta.extension.uppercase()
            fileSize = meta.sizeBytes
            opState = OperationState.Idle
            scope.launch {
                val ex = engine.readExifMetadata(uri)
                info = ex
                artist = ex.artist
                copyright = ex.copyright
                description = ex.description
                userComment = ex.userComment
                dateTime = ex.dateTime
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.fillMaxWidth().testTag("pick_image_metadata")
            ) {
                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "انتخاب تصویر برای بررسی EXIF", "Select Photo to Inspect EXIF"))
            }
        }

        if (info != null) {
            val ex = info!!
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(tr(lang, "مشخصات فنی (فقط خواندنی)", "Technical Info (Read-Only)"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    val readonlyRows = listOf(
                        tr(lang, "نام فایل", "File Name") to fileName,
                        tr(lang, "فرمت / حجم", "Format / Size") to "$formatExt • ${FormatUtils.formatFileSize(fileSize)}",
                        tr(lang, "ابعاد", "Dimensions") to "${ex.width} × ${ex.height} px",
                        tr(lang, "دوربین", "Camera") to "${ex.make} ${ex.model}".trim().ifBlank { "—" },
                        tr(lang, "تنظیمات نور", "Exposure") to "${ex.fNumber} • ${ex.exposureTime}s • ISO ${ex.iso}".trim(' ', '•').ifBlank { "—" },
                        tr(lang, "مختصات GPS", "GPS Location") to ex.gpsLatLon.ifBlank { tr(lang, "ندارد", "None") }
                    )
                    readonlyRows.forEach { (k, v) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(k, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(v, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = tr(
                            lang,
                            "توضیح: فیلدهای سخت‌افزاری دوربین و فرمت‌هایی مانند PNG قابلیت ویرایش کامل EXIF را ندارند.",
                            "Note: Hardware camera fields and non-JPEG containers (e.g. PNG) have limited EXIF editing support."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = NinePalette.AmberAccent
                    )
                }
            }

            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(tr(lang, "فیلدهای قابل ویرایش", "Editable EXIF Tags"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = dateTime, onValueChange = { dateTime = it }, label = { Text(tr(lang, "تاریخ ثبت (YYYY:MM:DD HH:MM:SS)", "Date Time")) }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = artist, onValueChange = { artist = it }, label = { Text(tr(lang, "عکاس / نویسنده (Artist)", "Artist")) }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = copyright, onValueChange = { copyright = it }, label = { Text(tr(lang, "کپی‌رایت (Copyright)", "Copyright")) }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = description, onValueChange = { description = it }, label = { Text(tr(lang, "توضیح تصویر", "Image Description")) }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = userComment, onValueChange = { userComment = it }, label = { Text(tr(lang, "یادداشت کاربر", "User Comment")) }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(tr(lang, "حذف موقعیت مکانی (GPS)", "Remove GPS Location"), style = MaterialTheme.typography.bodyMedium)
                        Switch(checked = stripGps, onCheckedChange = { stripGps = it })
                    }
                }
            }

            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = {
                            val uri = selectedUri ?: return@OutlinedButton
                            scope.launch {
                                opState = OperationState.Processing(0.5f, "حذف همه متادیتاها...", "Stripping all EXIF...")
                                try {
                                    val temp = storage.createTempWorkFile("exif_clean_", formatExt.lowercase().ifBlank { "jpg" })
                                    engine.writeEditedExif(uri, temp, ex, stripGps = true, stripAllNonEssential = true)
                                    val saved = storage.saveFileToNineTools(
                                        temp, StorageCategory.IMAGES, "metadata",
                                        "${fileName.substringBeforeLast('.')}_clean",
                                        formatExt.lowercase().ifBlank { "jpg" }, "image/jpeg"
                                    )
                                    temp.delete()
                                    historyRepository.recordSuccess(ToolCategory.IMAGES.id, "پاک‌سازی EXIF", "Strip EXIF", fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes)
                                    opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "همه متادیتاهای غیرضروری حذف شد", "All non-essential metadata removed")
                                } catch (t: Throwable) {
                                    opState = OperationState.Error(t.toAppError())
                                }
                            }
                        },
                        modifier = Modifier.weight(1f).height(52.dp)
                    ) {
                        Icon(Icons.Filled.DeleteSweep, contentDescription = null)
                        Spacer(Modifier.width(6.dp))
                        Text(tr(lang, "حذف کل EXIF", "Strip All"))
                    }
                    Box(modifier = Modifier.weight(1f)) {
                        PrimaryStudioButton(
                            text = tr(lang, "ذخیره EXIF", "Save EXIF"),
                            icon = Icons.Filled.Save,
                            testTag = "save_exif_button"
                        ) {
                            val uri = selectedUri ?: return@PrimaryStudioButton
                            scope.launch {
                                opState = OperationState.Processing(0.5f, "ذخیره متادیتا...", "Saving EXIF...")
                                try {
                                    val updated = ex.copy(
                                        dateTime = dateTime,
                                        artist = artist,
                                        copyright = copyright,
                                        description = description,
                                        userComment = userComment
                                    )
                                    val temp = storage.createTempWorkFile("exif_edit_", formatExt.lowercase().ifBlank { "jpg" })
                                    engine.writeEditedExif(uri, temp, updated, stripGps = stripGps, stripAllNonEssential = false)
                                    val saved = storage.saveFileToNineTools(
                                        temp, StorageCategory.IMAGES, "metadata",
                                        "${fileName.substringBeforeLast('.')}_exif",
                                        formatExt.lowercase().ifBlank { "jpg" }, "image/jpeg"
                                    )
                                    temp.delete()
                                    historyRepository.recordSuccess(ToolCategory.IMAGES.id, "ویرایش EXIF", "Edit EXIF", fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes)
                                    opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "متادیتا ذخیره شد", "Metadata saved")
                                } catch (t: Throwable) {
                                    opState = OperationState.Error(t.toAppError())
                                }
                            }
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
