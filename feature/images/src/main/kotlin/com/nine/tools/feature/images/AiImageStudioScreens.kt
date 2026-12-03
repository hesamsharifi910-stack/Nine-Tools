package com.nine.tools.feature.images

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.Color as AndroidColor
import android.graphics.Paint as AndroidPaint
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CleaningServices
import androidx.compose.material.icons.filled.Compare
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.OpenWith
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.nine.tools.core.ai.AiConnectionStatus
import com.nine.tools.core.ai.AiServiceManager
import com.nine.tools.core.common.AppLanguage
import com.nine.tools.core.common.LocalAppLanguage
import com.nine.tools.core.common.OperationManager
import com.nine.tools.core.common.OperationState
import com.nine.tools.core.common.ToolCategory
import com.nine.tools.core.common.tr
import com.nine.tools.core.database.HistoryRepository
import com.nine.tools.core.storage.NineToolsStorage
import com.nine.tools.core.storage.SavedOutput
import com.nine.tools.core.storage.StorageCategory
import com.nine.tools.core.ui.components.ErrorBannerCard
import com.nine.tools.core.ui.components.GlassCard
import com.nine.tools.core.ui.components.OutputResultCard
import com.nine.tools.core.ui.components.PrimaryStudioButton
import com.nine.tools.core.ui.components.ProcessingProgressCard
import com.nine.tools.core.ui.theme.NinePalette
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

@Composable
private fun AiConsentAndKeyBanner(
    aiServiceManager: AiServiceManager,
    onOpenAiGuide: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val status by aiServiceManager.status.collectAsState()
    val hasKey = aiServiceManager.keyStore.hasKeyFlow.collectAsState().value
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = if (hasKey) NinePalette.EmeraldAccent.copy(alpha = 0.5f) else NinePalette.AmberAccent.copy(alpha = 0.6f)
    ) {
        Text(
            text = tr(
                lang,
                "حریم خصوصی: با اجرای عملیات هوش مصنوعی، تصویر انتخاب‌شده از طریق اتصال رمزگذاری‌شده HTTPS به Google Gemini API ارسال می‌شود.",
                "Privacy Notice: Running this AI tool uploads your selected image over HTTPS to Google Gemini API using your personal key."
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (!hasKey || status.status == AiConnectionStatus.NOT_CONFIGURED) {
            Spacer(Modifier.height(8.dp))
            OutlinedButton(onClick = onOpenAiGuide, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.VpnKey, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "تنظیم کلید Gemini API", "Configure Gemini API Key"))
            }
        }
    }
}

@Composable
fun AiImageExpandScreen(
    engine: ImageProcessingEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    aiServiceManager: AiServiceManager,
    onOpenAiGuide: () -> Unit,
    onOpenOutput: (SavedOutput) -> Unit,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("image") }
    var expandTop by remember { mutableStateOf(false) }
    var expandBottom by remember { mutableStateOf(false) }
    var expandLeft by remember { mutableStateOf(true) }
    var expandRight by remember { mutableStateOf(true) }
    var padRatio by remember { mutableFloatStateOf(0.25f) }
    var customPrompt by remember { mutableStateOf("") }
    var presetStyle by remember { mutableStateOf("Natural Seamless Continuation") }
    var resultBmp by remember { mutableStateOf<Bitmap?>(null) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedUri = uri
            fileName = storage.readInputMeta(uri).displayName
            resultBmp = null
            opState = OperationState.Idle
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { AiConsentAndKeyBanner(aiServiceManager, onOpenAiGuide) }
        item {
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.fillMaxWidth().testTag("pick_image_ai_expand")
            ) {
                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "انتخاب تصویر برای گسترش بوم", "Select Image for Outpainting"))
            }
        }
        if (selectedUri != null) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    AsyncImage(
                        model = resultBmp ?: selectedUri,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(12.dp))
                    )
                }
            }
        }
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(tr(lang, "جهت‌های گسترش بوم", "Expansion Directions"), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = expandTop, onClick = { expandTop = !expandTop }, label = { Text(tr(lang, "بالا", "Top")) })
                    FilterChip(selected = expandBottom, onClick = { expandBottom = !expandBottom }, label = { Text(tr(lang, "پایین", "Bottom")) })
                    FilterChip(selected = expandLeft, onClick = { expandLeft = !expandLeft }, label = { Text(tr(lang, "چپ", "Left")) })
                    FilterChip(selected = expandRight, onClick = { expandRight = !expandRight }, label = { Text(tr(lang, "راست", "Right")) })
                }
                Spacer(Modifier.height(8.dp))
                Text(tr(lang, "نسبت فضای جدید: ${(padRatio * 100).roundToInt()}٪", "Expansion Margin: ${(padRatio * 100).roundToInt()}%"), style = MaterialTheme.typography.bodySmall)
                Slider(value = padRatio, onValueChange = { padRatio = it }, valueRange = 0.1f..0.6f)
                Spacer(Modifier.height(6.dp))
                val presets = listOf(
                    "Natural Seamless Continuation",
                    "Scenic Landscape Wide Angle",
                    "Clean Studio Backdrop",
                    "Architectural Interior Extension"
                )
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    presets.forEach { p ->
                        FilterChip(selected = presetStyle == p, onClick = { presetStyle = p }, label = { Text(p) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = customPrompt,
                    onValueChange = { customPrompt = it },
                    label = { Text(tr(lang, "دستور متنی دلخواه (اختیاری)", "Custom Outpainting Prompt (Optional)")) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        item {
            PrimaryStudioButton(
                text = tr(lang, "گسترش هوشمند و ذخیره", "Expand with AI & Save"),
                icon = Icons.Filled.OpenWith,
                enabled = selectedUri != null && (expandTop || expandBottom || expandLeft || expandRight) && opState !is OperationState.Processing,
                testTag = "run_ai_expand_button"
            ) {
                val uri = selectedUri ?: return@PrimaryStudioButton
                scope.launch {
                    val opId = OperationManager.start("گسترش عکس AI", "AI Image Expand")
                    opState = OperationState.Processing(0.35f, "آماده‌سازی بوم و ارسال به Gemini...", "Preparing canvas & calling Gemini...")
                    try {
                        val src = engine.decodeSampledBitmap(uri, maxEdge = 1024)
                        val padL = if (expandLeft) (src.width * padRatio).roundToInt() else 0
                        val padR = if (expandRight) (src.width * padRatio).roundToInt() else 0
                        val padT = if (expandTop) (src.height * padRatio).roundToInt() else 0
                        val padB = if (expandBottom) (src.height * padRatio).roundToInt() else 0
                        val canvasBmp = Bitmap.createBitmap(src.width + padL + padR, src.height + padT + padB, Bitmap.Config.ARGB_8888)
                        val c = AndroidCanvas(canvasBmp)
                        c.drawColor(AndroidColor.MAGENTA) // distinct outpaint mask region
                        c.drawBitmap(src, padL.toFloat(), padT.toFloat(), null)
                        val bytes = engine.encodeBitmapToBytes(canvasBmp, ImageOutputFormat.PNG, 95)
                        src.recycle(); canvasBmp.recycle()

                        val prompt = buildString {
                            append("Outpaint and seamlessly fill the solid magenta border areas around the original image. ")
                            append("Keep the original central image pixels intact and match lighting, colors, perspective, and textures seamlessly. ")
                            append("Style guidance: $presetStyle. ")
                            if (customPrompt.isNotBlank()) append("User instructions: $customPrompt")
                        }
                        val res = aiServiceManager.generateOrEditImage(prompt, listOf("image/png" to bytes))
                        res.fold(
                            onSuccess = { gen ->
                                resultBmp = BitmapFactory.decodeByteArray(gen.imageBytes, 0, gen.imageBytes.size)
                                val saved = storage.saveBytesToNineTools(
                                    gen.imageBytes, StorageCategory.PICTURES, "ai_expand",
                                    "${fileName.substringBeforeLast('.')}_expand", imageExtensionForMimeType(gen.mimeType), gen.mimeType
                                )
                                historyRepository.recordSuccess(ToolCategory.IMAGES.id, "گسترش عکس AI", "AI Expand", fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes)
                                opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "گسترش عکس انجام شد", "Outpainting completed")
                            },
                            onFailure = { t ->
                                opState = OperationState.Error(aiServiceManager.toAppError(t))
                            }
                        )
                    } catch (t: Throwable) {
                        opState = OperationState.Error(aiServiceManager.toAppError(t))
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
fun AiImageEnhanceScreen(
    engine: ImageProcessingEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    aiServiceManager: AiServiceManager,
    onOpenAiGuide: () -> Unit,
    onOpenOutput: (SavedOutput) -> Unit,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("image") }
    var intensity by remember { mutableFloatStateOf(0.7f) }
    var strictPreserve by remember { mutableStateOf(true) }
    var resultBmp by remember { mutableStateOf<Bitmap?>(null) }
    var showBefore by remember { mutableStateOf(false) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedUri = uri
            fileName = storage.readInputMeta(uri).displayName
            resultBmp = null
            opState = OperationState.Idle
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { AiConsentAndKeyBanner(aiServiceManager, onOpenAiGuide) }
        item {
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.fillMaxWidth().testTag("pick_image_ai_enhance")
            ) {
                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "انتخاب عکس برای افزایش کیفیت", "Select Image to Enhance"))
            }
        }
        if (selectedUri != null) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    AsyncImage(
                        model = if (showBefore || resultBmp == null) selectedUri else resultBmp,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().height(230.dp).clip(RoundedCornerShape(12.dp))
                    )
                    if (resultBmp != null) {
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { showBefore = !showBefore }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Filled.Compare, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (showBefore) tr(lang, "مشاهده نتیجه (بعد)", "Show Enhanced (After)") else tr(lang, "مشاهده اصلی (قبل)", "Show Original (Before)"))
                        }
                    }
                }
            }
        }
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(tr(lang, "شدت بهبود کیفیت: ${(intensity * 100).roundToInt()}٪", "Enhancement Strength: ${(intensity * 100).roundToInt()}%"), style = MaterialTheme.typography.titleMedium)
                Slider(value = intensity, onValueChange = { intensity = it }, valueRange = 0.25f..1f)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(lang, "حفظ حداکثری هویت و جزئیات اصلی", "Strict Original Content Preservation"), style = MaterialTheme.typography.bodySmall)
                    Switch(checked = strictPreserve, onCheckedChange = { strictPreserve = it })
                }
            }
        }
        item {
            PrimaryStudioButton(
                text = tr(lang, "افزایش کیفیت با هوش مصنوعی", "Enhance Image"),
                icon = Icons.Filled.AutoFixHigh,
                enabled = selectedUri != null && opState !is OperationState.Processing,
                testTag = "run_ai_enhance_button"
            ) {
                val uri = selectedUri ?: return@PrimaryStudioButton
                scope.launch {
                    val opId = OperationManager.start("افزایش کیفیت AI", "AI Image Enhance")
                    opState = OperationState.Processing(0.4f, "ارسال به Gemini...", "Enhancing via Gemini...")
                    try {
                        val bmp = engine.decodeSampledBitmap(uri, maxEdge = 1536)
                        val bytes = engine.encodeBitmapToBytes(bmp, ImageOutputFormat.JPEG, 92)
                        bmp.recycle()
                        val basePrompt = "Enhance the uploaded image while strictly preserving the original content, composition, object identities, facial features, geometry, colors, and camera perspective. Improve clarity, noise, fine details, resolution, and overall visual quality only. Do not add, remove, replace, redraw, or reinterpret any object. Do not change the original scene."
                        val fullPrompt = "$basePrompt Enhancement intensity: ${(intensity * 100).roundToInt()}%. Strict preservation mode: $strictPreserve."
                        val res = aiServiceManager.generateOrEditImage(fullPrompt, listOf("image/jpeg" to bytes))
                        res.fold(
                            onSuccess = { gen ->
                                resultBmp = BitmapFactory.decodeByteArray(gen.imageBytes, 0, gen.imageBytes.size)
                                val saved = storage.saveBytesToNineTools(
                                    gen.imageBytes, StorageCategory.PICTURES, "ai_enhance",
                                    "${fileName.substringBeforeLast('.')}_enhanced", imageExtensionForMimeType(gen.mimeType), gen.mimeType
                                )
                                historyRepository.recordSuccess(ToolCategory.IMAGES.id, "افزایش کیفیت AI", "AI Enhance", fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes)
                                opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "کیفیت تصویر بهبود یافت", "Enhanced image saved")
                            },
                            onFailure = { t -> opState = OperationState.Error(aiServiceManager.toAppError(t)) }
                        )
                    } catch (t: Throwable) {
                        opState = OperationState.Error(aiServiceManager.toAppError(t))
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

private data class BrushStroke(val points: List<Offset>, val radiusNorm: Float, val isEraser: Boolean)

@Composable
fun AiObjectRemoverScreen(
    engine: ImageProcessingEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    aiServiceManager: AiServiceManager,
    onOpenAiGuide: () -> Unit,
    onOpenOutput: (SavedOutput) -> Unit,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("image") }
    var previewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var resultBmp by remember { mutableStateOf<Bitmap?>(null) }
    var brushSize by remember { mutableFloatStateOf(0.05f) }
    var eraserMode by remember { mutableStateOf(false) }
    var showBefore by remember { mutableStateOf(false) }
    val strokes = remember { mutableStateListOf<BrushStroke>() }
    var activePoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val provider = remember(aiServiceManager) { aiServiceManager.createGeminiInpaintingProvider() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedUri = uri
            fileName = storage.readInputMeta(uri).displayName
            strokes.clear()
            resultBmp = null
            opState = OperationState.Idle
        }
    }

    LaunchedEffect(selectedUri) {
        val uri = selectedUri ?: return@LaunchedEffect
        runCatching { previewBmp = engine.decodeSampledBitmap(uri, maxEdge = 1024) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { AiConsentAndKeyBanner(aiServiceManager, onOpenAiGuide) }
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = tr(
                        lang,
                        "ارائه‌دهنده Inpainting: ${provider.providerName} (${if (provider.isConfigured) "آماده" else "نیازمند تنظیم سرویس"})",
                        "Inpainting Provider: ${provider.providerName} (${if (provider.isConfigured) "Ready" else "Service Setup Required"})"
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (provider.isConfigured) NinePalette.EmeraldAccent else NinePalette.AmberAccent
                )
            }
        }
        item {
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.fillMaxWidth().testTag("pick_image_ai_remove")
            ) {
                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "انتخاب تصویر", "Select Image"))
            }
        }
        if (previewBmp != null) {
            item {
                val bmp = previewBmp!!
                val ratio = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1)).coerceIn(0.6f, 1.8f)
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    if (resultBmp != null) {
                        Image(
                            bitmap = (if (showBefore) bmp else resultBmp!!).asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier.fillMaxWidth().aspectRatio(ratio).clip(RoundedCornerShape(14.dp))
                        )
                        Spacer(Modifier.height(8.dp))
                        OutlinedButton(onClick = { showBefore = !showBefore }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Filled.Compare, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (showBefore) tr(lang, "نمایش نتیجه", "Show Result") else tr(lang, "نمایش اصلی", "Show Original"))
                        }
                    } else {
                        Text(
                            text = tr(lang, "شیء مورد نظر را با قلم رنگ بزنید", "Paint over the object you want to remove"),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(ratio)
                                .clip(RoundedCornerShape(14.dp))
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
                                    .pointerInput(brushSize, eraserMode) {
                                        detectDragGestures(
                                            onDragStart = { start ->
                                                activePoints = listOf(Offset(start.x / size.width, start.y / size.height))
                                            },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                activePoints = activePoints + Offset(
                                                    (change.position.x / size.width).coerceIn(0f, 1f),
                                                    (change.position.y / size.height).coerceIn(0f, 1f)
                                                )
                                            },
                                            onDragEnd = {
                                                if (activePoints.isNotEmpty()) {
                                                    strokes.add(BrushStroke(activePoints, brushSize, eraserMode))
                                                    activePoints = emptyList()
                                                }
                                            }
                                        )
                                    }
                            ) {
                                val allStrokes = strokes + if (activePoints.isNotEmpty()) listOf(BrushStroke(activePoints, brushSize, eraserMode)) else emptyList()
                                for (s in allStrokes) {
                                    if (s.points.size < 2) continue
                                    val path = Path().apply {
                                        moveTo(s.points.first().x * size.width, s.points.first().y * size.height)
                                        s.points.drop(1).forEach { pt -> lineTo(pt.x * size.width, pt.y * size.height) }
                                    }
                                    drawPath(
                                        path = path,
                                        color = if (s.isEraser) Color.Transparent else Color(0xAAFB7185),
                                        style = Stroke(
                                            width = s.radiusNorm * size.minDimension,
                                            cap = StrokeCap.Round,
                                            join = StrokeJoin.Round
                                        )
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !eraserMode,
                            onClick = { eraserMode = false },
                            label = { Text(tr(lang, "قلم انتخاب", "Brush")) },
                            leadingIcon = { Icon(Icons.Filled.Brush, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                        FilterChip(
                            selected = eraserMode,
                            onClick = { eraserMode = true },
                            label = { Text(tr(lang, "پاک‌کن", "Eraser")) },
                            leadingIcon = { Icon(Icons.Filled.CleaningServices, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                        OutlinedButton(onClick = { strokes.clear(); resultBmp = null }) {
                            Text(tr(lang, "پاک کردن ماسک", "Clear Mask"))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(tr(lang, "اندازه قلم", "Brush Size"), style = MaterialTheme.typography.bodySmall)
                    Slider(value = brushSize, onValueChange = { brushSize = it }, valueRange = 0.02f..0.15f)
                }
            }

            item {
                PrimaryStudioButton(
                    text = tr(lang, "حذف شیء و بازسازی تصویر", "Remove Object (Inpaint)"),
                    icon = Icons.Filled.CleaningServices,
                    enabled = provider.isConfigured && strokes.isNotEmpty() && opState !is OperationState.Processing,
                    testTag = "run_ai_remove_button"
                ) {
                    val orig = previewBmp ?: return@PrimaryStudioButton
                    scope.launch {
                        val opId = OperationManager.start("حذف اشیا AI", "AI Object Remover")
                        opState = OperationState.Processing(0.4f, "ارسال تصویر و ماسک به سرویس...", "Sending image and mask...")
                        try {
                            val maskBmp = Bitmap.createBitmap(orig.width, orig.height, Bitmap.Config.ARGB_8888)
                            val mc = AndroidCanvas(maskBmp)
                            mc.drawColor(AndroidColor.BLACK)
                            val paint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                                style = AndroidPaint.Style.STROKE
                                strokeCap = AndroidPaint.Cap.ROUND
                                strokeJoin = AndroidPaint.Join.ROUND
                            }
                            for (s in strokes) {
                                paint.color = if (s.isEraser) AndroidColor.BLACK else AndroidColor.WHITE
                                paint.strokeWidth = s.radiusNorm * kotlin.math.min(orig.width, orig.height)
                                val p = android.graphics.Path()
                                if (s.points.isNotEmpty()) {
                                    p.moveTo(s.points.first().x * orig.width, s.points.first().y * orig.height)
                                    s.points.drop(1).forEach { pt -> p.lineTo(pt.x * orig.width, pt.y * orig.height) }
                                    mc.drawPath(p, paint)
                                }
                            }
                            val origBytes = engine.encodeBitmapToBytes(orig, ImageOutputFormat.PNG, 95)
                            val maskBytes = engine.encodeBitmapToBytes(maskBmp, ImageOutputFormat.PNG, 95)
                            maskBmp.recycle()

                            val res = provider.inpaint(
                                originalImageBytes = origBytes,
                                maskImageBytes = maskBytes,
                                mimeType = "image/png",
                                prompt = "Remove the objects highlighted in white in the attached mask image from the original photo, and seamlessly reconstruct the background with matching lighting, textures, and perspective. Keep all unmasked areas completely unchanged."
                            )
                            res.fold(
                                onSuccess = { gen ->
                                    resultBmp = BitmapFactory.decodeByteArray(gen.imageBytes, 0, gen.imageBytes.size)
                                    val saved = storage.saveBytesToNineTools(
                                        gen.imageBytes, StorageCategory.PICTURES, "ai_remove",
                                        "${fileName.substringBeforeLast('.')}_removed", imageExtensionForMimeType(gen.mimeType), gen.mimeType
                                    )
                                    historyRepository.recordSuccess(ToolCategory.IMAGES.id, "حذف اشیا AI", "AI Object Remover", fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes)
                                    opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "شیء حذف و بازسازی شد", "Object removed & inpainted")
                                },
                                onFailure = { t -> opState = OperationState.Error(aiServiceManager.toAppError(t)) }
                            )
                        } catch (t: Throwable) {
                            opState = OperationState.Error(aiServiceManager.toAppError(t))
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

@Composable
fun AiImageToPromptScreen(
    engine: ImageProcessingEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    aiServiceManager: AiServiceManager,
    onOpenAiGuide: () -> Unit,
    onOpenOutput: (SavedOutput) -> Unit,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("image") }
    var detailedMode by remember { mutableStateOf(true) }
    var promptLang by remember { mutableStateOf(lang) }
    var extractedPrompt by remember { mutableStateOf("") }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedUri = uri
            fileName = storage.readInputMeta(uri).displayName
            extractedPrompt = ""
            opState = OperationState.Idle
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { AiConsentAndKeyBanner(aiServiceManager, onOpenAiGuide) }
        item {
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.fillMaxWidth().testTag("pick_image_prompt")
            ) {
                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "انتخاب تصویر برای استخراج پرامت", "Select Image for Prompt Extraction"))
            }
        }
        if (selectedUri != null) {
            item {
                AsyncImage(
                    model = selectedUri,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(180.dp).clip(RoundedCornerShape(12.dp))
                )
            }
        }
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !detailedMode, onClick = { detailedMode = false }, label = { Text(tr(lang, "پرامت کوتاه", "Short Prompt")) })
                    FilterChip(selected = detailedMode, onClick = { detailedMode = true }, label = { Text(tr(lang, "پرامت حرفه‌ای ۱۰ بُعدی", "Pro Detailed")) })
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = promptLang == AppLanguage.FA, onClick = { promptLang = AppLanguage.FA }, label = { Text("خروجی فارسی") })
                    FilterChip(selected = promptLang == AppLanguage.EN, onClick = { promptLang = AppLanguage.EN }, label = { Text("English Output") })
                }
            }
        }
        item {
            PrimaryStudioButton(
                text = tr(lang, "تحلیل و استخراج پرامت", "Analyze & Extract Prompt"),
                icon = Icons.Filled.AutoAwesome,
                enabled = selectedUri != null && opState !is OperationState.Processing,
                testTag = "run_image_to_prompt_button"
            ) {
                val uri = selectedUri ?: return@PrimaryStudioButton
                scope.launch {
                    val opId = OperationManager.start("استخراج پرامت", "Image to Prompt")
                    opState = OperationState.Processing(0.45f, "در حال تحلیل تصویر...", "Analyzing visual attributes...")
                    try {
                        val bmp = engine.decodeSampledBitmap(uri, maxEdge = 1280)
                        val bytes = engine.encodeBitmapToBytes(bmp, ImageOutputFormat.JPEG, 88)
                        bmp.recycle()
                        val targetLangStr = if (promptLang == AppLanguage.FA) "Persian (فارسی)" else "English"
                        val instruction = if (detailedMode) {
                            "Analyze this image and produce a detailed, production-ready AI image-generation prompt in $targetLangStr covering these 10 aspects clearly: 1) Main Subject, 2) Environment, 3) Artistic Style, 4) Composition, 5) Camera Angle, 6) Lighting, 7) Color Palette, 8) Material & Texture, 9) Fine Visual Details, 10) Render Quality & Style. Also provide a single combined prompt paragraph at the end. IMPORTANT: Do NOT guess personal identities or names of any people in the image."
                        } else {
                            "Analyze this image and produce a concise, accurate single-paragraph AI image-generation prompt in $targetLangStr. Do NOT guess personal identities of any people."
                        }
                        val res = aiServiceManager.generateText(instruction, listOf("image/jpeg" to bytes))
                        res.fold(
                            onSuccess = { text ->
                                extractedPrompt = text
                                opState = OperationState.Idle
                            },
                            onFailure = { t -> opState = OperationState.Error(aiServiceManager.toAppError(t)) }
                        )
                    } catch (t: Throwable) {
                        opState = OperationState.Error(aiServiceManager.toAppError(t))
                    } finally {
                        OperationManager.finish(opId)
                    }
                }
            }
        }

        if (extractedPrompt.isNotBlank()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(extractedPrompt, style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Prompt", extractedPrompt))
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr(lang, "کپی متن", "Copy"))
                        }
                        Button(
                            onClick = {
                                scope.launch {
                                    val saved = storage.saveBytesToNineTools(
                                        extractedPrompt.toByteArray(), StorageCategory.PICTURES, "ocr",
                                        "${fileName.substringBeforeLast('.')}_prompt", "txt", "text/plain"
                                    )
                                    historyRepository.recordSuccess(ToolCategory.IMAGES.id, "استخراج پرامت", "Image to Prompt", fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes)
                                    opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "پرامت در فایل TXT ذخیره شد", "Prompt saved as TXT")
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(tr(lang, "ذخیره TXT", "Save TXT"))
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

@Composable
fun AiImageOcrScreen(
    engine: ImageProcessingEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    aiServiceManager: AiServiceManager,
    onOpenAiGuide: () -> Unit,
    onOpenOutput: (SavedOutput) -> Unit,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("image") }
    var extractedText by remember { mutableStateOf("") }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedUri = uri
            fileName = storage.readInputMeta(uri).displayName
            extractedText = ""
            opState = OperationState.Idle
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { AiConsentAndKeyBanner(aiServiceManager, onOpenAiGuide) }
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = tr(
                        lang,
                        "برای تشخیص دقیق خط فارسی و متون چندپاراگرافی با حفظ ترتیب خطوط، از سرویس OCR مبتنی بر Gemini استفاده می‌شود.",
                        "Gemini Vision OCR is used for accurate Persian & English multi-paragraph extraction preserving line order."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = NinePalette.CyanAccent
                )
            }
        }
        item {
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.fillMaxWidth().testTag("pick_image_ocr")
            ) {
                Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "انتخاب تصویر حاوی متن", "Select Image with Text"))
            }
        }
        if (selectedUri != null) {
            item {
                AsyncImage(
                    model = selectedUri,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(12.dp))
                )
            }
        }
        item {
            PrimaryStudioButton(
                text = tr(lang, "استخراج متن (OCR)", "Extract Text (OCR)"),
                icon = Icons.Filled.DocumentScanner,
                enabled = selectedUri != null && opState !is OperationState.Processing,
                testTag = "run_ocr_button"
            ) {
                val uri = selectedUri ?: return@PrimaryStudioButton
                scope.launch {
                    val opId = OperationManager.start("استخراج متن OCR", "OCR Extraction")
                    opState = OperationState.Processing(0.45f, "در حال خواندن متن تصویر...", "Extracting text...")
                    try {
                        val bmp = engine.decodeSampledBitmap(uri, maxEdge = 1600)
                        val bytes = engine.encodeBitmapToBytes(bmp, ImageOutputFormat.JPEG, 92)
                        bmp.recycle()
                        val prompt = "Perform high-accuracy OCR on this image. Extract all visible text (Persian, Arabic, English, or other languages) faithfully across all paragraphs, preserving original line breaks and paragraph ordering. Output the detected language label on the first line as [Language: ...], followed by the exact extracted text with no extra commentary."
                        val res = aiServiceManager.generateText(prompt, listOf("image/jpeg" to bytes))
                        res.fold(
                            onSuccess = { text ->
                                extractedText = text
                                opState = OperationState.Idle
                            },
                            onFailure = { t -> opState = OperationState.Error(aiServiceManager.toAppError(t)) }
                        )
                    } catch (t: Throwable) {
                        opState = OperationState.Error(aiServiceManager.toAppError(t))
                    } finally {
                        OperationManager.finish(opId)
                    }
                }
            }
        }

        if (extractedText.isNotBlank()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = extractedText,
                        onValueChange = { extractedText = it },
                        label = { Text(tr(lang, "متن استخراج‌شده", "Extracted Text")) },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 5
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("OCR", extractedText))
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr(lang, "کپی", "Copy"))
                        }
                        Button(
                            onClick = {
                                scope.launch {
                                    val saved = storage.saveBytesToNineTools(
                                        extractedText.toByteArray(), StorageCategory.PICTURES, "ocr",
                                        "${fileName.substringBeforeLast('.')}_ocr", "txt", "text/plain"
                                    )
                                    historyRepository.recordSuccess(ToolCategory.IMAGES.id, "استخراج متن OCR", "Image OCR", fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes)
                                    opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "متن در TXT ذخیره شد", "Text saved as TXT")
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr(lang, "ذخیره TXT", "Save TXT"))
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


private fun imageExtensionForMimeType(mimeType: String): String = when (mimeType.substringBefore(';').trim().lowercase()) {
    "image/jpeg", "image/jpg" -> "jpg"
    "image/webp" -> "webp"
    else -> "png"
}
