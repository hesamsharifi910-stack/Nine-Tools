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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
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
    FOUR_THREE("4:3", 4f / 3f),
    THREE_TWO("3:2", 3f / 2f),
    SIXTEEN_NINE("16:9", 16f / 9f)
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
    var fileName by remember { mutableStateOf("image") }
    var aspect by remember { mutableStateOf(CropAspect.FREE) }
    var rotationDeg by remember { mutableFloatStateOf(0f) }
    var cropWidthFrac by remember { mutableFloatStateOf(0.82f) }
    var cropHeightFrac by remember { mutableFloatStateOf(0.82f) }
    var centerXFrac by remember { mutableFloatStateOf(0.5f) }
    var centerYFrac by remember { mutableFloatStateOf(0.5f) }
    var outputFormat by remember { mutableStateOf(ImageOutputFormat.JPEG) }
    var qualityPreset by remember { mutableStateOf(defaultQuality) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedUri = uri
            fileName = storage.readInputMeta(uri).displayName
            opState = OperationState.Idle
        }
    }

    LaunchedEffect(selectedUri, rotationDeg) {
        val uri = selectedUri ?: return@LaunchedEffect
        runCatching {
            val base = engine.decodeSampledBitmap(uri, maxEdge = 1200)
            previewBmp = if (rotationDeg % 360f != 0f) {
                engine.cropAndRotate(base, 0f, 0f, 1f, 1f, rotationDeg).also { base.recycle() }
            } else base
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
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
                    enabled = selectedUri != null
                ) {
                    Icon(Icons.AutoMirrored.Filled.RotateRight, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text("${rotationDeg.toInt()}°")
                }
            }

            if (previewBmp != null) {
                val bmp = previewBmp!!
                val imgAspect = bmp.width.toFloat() / bmp.height.coerceAtLeast(1)
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
                    Box(
                        modifier = Modifier
                            .heightIn(max = 250.dp)
                            .aspectRatio(imgAspect.coerceIn(0.6f, 1.9f))
                            .clip(RoundedCornerShape(14.dp))
                            .background(Color.Black)
                    ) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.FillBounds,
                            modifier = Modifier.fillMaxSize()
                        )
                        Canvas(
                            modifier = Modifier
                                .fillMaxSize()
                                .pointerInput(cropWidthFrac, cropHeightFrac) {
                                    detectDragGestures { change, dragAmount ->
                                        change.consume()
                                        val dx = dragAmount.x / size.width
                                        val dy = dragAmount.y / size.height
                                        centerXFrac = (centerXFrac + dx).coerceIn(cropWidthFrac / 2f, 1f - cropWidthFrac / 2f)
                                        centerYFrac = (centerYFrac + dy).coerceIn(cropHeightFrac / 2f, 1f - cropHeightFrac / 2f)
                                    }
                                }
                        ) {
                            val boxW = size.width * cropWidthFrac
                            val boxH = size.height * cropHeightFrac
                            val left = (centerXFrac * size.width - boxW / 2f).coerceIn(0f, size.width - boxW)
                            val top = (centerYFrac * size.height - boxH / 2f).coerceIn(0f, size.height - boxH)
                            drawRect(Color.Black.copy(alpha = 0.45f), size = Size(size.width, top))
                            drawRect(Color.Black.copy(alpha = 0.45f), topLeft = Offset(0f, top + boxH), size = Size(size.width, size.height - top - boxH))
                            drawRect(Color.Black.copy(alpha = 0.45f), topLeft = Offset(0f, top), size = Size(left, boxH))
                            drawRect(Color.Black.copy(alpha = 0.45f), topLeft = Offset(left + boxW, top), size = Size(size.width - left - boxW, boxH))
                            drawRect(
                                color = NinePalette.CyanAccent,
                                topLeft = Offset(left, top),
                                size = Size(boxW, boxH),
                                style = Stroke(width = 3.dp.toPx())
                            )
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = tr(lang, "کادر را لمس و جابه‌جا کنید", "Drag frame to reposition"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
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
                                    val ratio = a.ratio
                                    val bmp = previewBmp
                                    if (ratio != null && bmp != null) {
                                        val imgR = bmp.width.toFloat() / bmp.height.coerceAtLeast(1)
                                        if (ratio >= imgR) {
                                            cropWidthFrac = 0.85f
                                            cropHeightFrac = (0.85f * imgR / ratio).coerceIn(0.2f, 0.95f)
                                        } else {
                                            cropHeightFrac = 0.85f
                                            cropWidthFrac = (0.85f * ratio / imgR).coerceIn(0.2f, 0.95f)
                                        }
                                        centerXFrac = 0.5f
                                        centerYFrac = 0.5f
                                    }
                                },
                                label = { Text(a.label) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(tr(lang, "بزرگ‌نمایی کادر عرض (${(cropWidthFrac * 100).roundToInt()}٪)", "Crop Width (${(cropWidthFrac * 100).roundToInt()}%)"), style = MaterialTheme.typography.bodySmall)
                    Slider(
                        value = cropWidthFrac,
                        onValueChange = { w ->
                            cropWidthFrac = w
                            val ratio = aspect.ratio
                            val bmp = previewBmp
                            if (ratio != null && bmp != null) {
                                val imgR = bmp.width.toFloat() / bmp.height.coerceAtLeast(1)
                                cropHeightFrac = (w * imgR / ratio).coerceIn(0.15f, 1f)
                            }
                        },
                        valueRange = 0.2f..1f
                    )
                    if (aspect == CropAspect.FREE) {
                        Text(tr(lang, "ارتفاع کادر (${(cropHeightFrac * 100).roundToInt()}٪)", "Crop Height (${(cropHeightFrac * 100).roundToInt()}%)"), style = MaterialTheme.typography.bodySmall)
                        Slider(value = cropHeightFrac, onValueChange = { cropHeightFrac = it }, valueRange = 0.2f..1f)
                    }
                    Spacer(Modifier.height(8.dp))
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
                            val left = (centerXFrac - cropWidthFrac / 2f).coerceIn(0f, 0.9f)
                            val top = (centerYFrac - cropHeightFrac / 2f).coerceIn(0f, 0.9f)
                            val right = (left + cropWidthFrac).coerceIn(left + 0.05f, 1f)
                            val bottom = (top + cropHeightFrac).coerceIn(top + 0.05f, 1f)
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
            fileName = storage.readInputMeta(uri).displayName
            val (w, h) = engine.readImageBounds(uri)
            origW = w; origH = h
            widthStr = w.toString(); heightStr = h.toString()
            opState = OperationState.Idle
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
