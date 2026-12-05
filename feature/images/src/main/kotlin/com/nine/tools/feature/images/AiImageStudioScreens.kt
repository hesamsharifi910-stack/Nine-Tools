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
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.nine.tools.core.ai.AiConnectionStatus
import com.nine.tools.core.ai.AiPromptTemplates
import com.nine.tools.core.ai.AiServiceManager
import com.nine.tools.core.ai.ImagePromptPreset
import com.nine.tools.core.common.AppLanguage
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
import com.nine.tools.core.ui.components.ErrorBannerCard
import com.nine.tools.core.ui.components.GlassCard
import com.nine.tools.core.ui.components.OutputResultCard
import com.nine.tools.core.ui.components.PrimaryStudioButton
import com.nine.tools.core.ui.components.ProcessingProgressCard
import com.nine.tools.core.ui.theme.JetBrainsMonoFontFamily
import com.nine.tools.core.ui.theme.NinePalette
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

@Composable
private fun AiMissingKeyBanner(
    aiServiceManager: AiServiceManager,
    onOpenAiGuide: () -> Unit
) {
    val lang = LocalAppLanguage.current
    val status by aiServiceManager.status.collectAsState()
    val hasKey = aiServiceManager.keyStore.hasKeyFlow.collectAsState().value
    if (!hasKey || status.status == AiConnectionStatus.NOT_CONFIGURED) {
        GlassCard(
            modifier = Modifier.fillMaxWidth(),
            borderColor = NinePalette.AmberAccent.copy(alpha = 0.65f)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = tr(lang, "کلید Gemini API تنظیم نشده است.", "Gemini API key is not configured."),
                    style = MaterialTheme.typography.bodySmall,
                    color = NinePalette.AmberAccent,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                OutlinedButton(onClick = onOpenAiGuide) {
                    Icon(Icons.Filled.VpnKey, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr(lang, "تنظیم AI", "Setup AI"))
                }
            }
        }
    }
}

private enum class ExpandAspectTarget(val labelFa: String, val labelEn: String, val ratio: Float?) {
    CUSTOM("دستی", "Custom", null),
    SQUARE("1:1", "1:1", 1f),
    LANDSCAPE_16_9("16:9", "16:9", 16f / 9f),
    PORTRAIT_9_16("9:16", "9:16", 9f / 16f),
    PORTRAIT_4_5("4:5", "4:5", 4f / 5f),
    CLASSIC_4_3("4:3", "4:3", 4f / 3f)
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
    var srcW by remember { mutableIntStateOf(0) }
    var srcH by remember { mutableIntStateOf(0) }
    var previewBmp by remember { mutableStateOf<Bitmap?>(null) }
    var resultBmp by remember { mutableStateOf<Bitmap?>(null) }

    var aspectTarget by remember { mutableStateOf(ExpandAspectTarget.CUSTOM) }
    var expandTop by remember { mutableStateOf(false) }
    var expandBottom by remember { mutableStateOf(false) }
    var expandLeft by remember { mutableStateOf(true) }
    var expandRight by remember { mutableStateOf(true) }
    var expandScale by remember { mutableFloatStateOf(1.50f) } // 1.15x .. 2.25x
    var customPrompt by remember { mutableStateOf("") }
    var presetStyle by remember { mutableStateOf("Natural Seamless Continuation") }
    var qualityPreset by remember { mutableStateOf(QualityPreset.HIGH) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedUri = uri
            fileName = storage.readInputMeta(uri).displayName
            val (w, h) = engine.readImageBounds(uri)
            srcW = w
            srcH = h
            resultBmp = null
            opState = OperationState.Idle
        }
    }

    LaunchedEffect(selectedUri) {
        val uri = selectedUri ?: return@LaunchedEffect
        runCatching { previewBmp = engine.decodeSampledBitmap(uri, maxEdge = 900) }
    }

    // Compute accurate outpaint paddings and scale multiplier
    val effW = srcW.coerceAtLeast(1)
    val effH = srcH.coerceAtLeast(1)
    val padFrac = ((expandScale - 1f) * 0.5f).coerceIn(0.05f, 0.85f)
    val (padL, padR, padT, padB) = remember(
        effW, effH, aspectTarget, expandTop, expandBottom, expandLeft, expandRight, padFrac
    ) {
        if (aspectTarget.ratio != null) {
            val targetR = aspectTarget.ratio!!
            val srcR = effW.toFloat() / effH
            val basePadX = (effW * (padFrac * 0.4f)).roundToInt()
            val basePadY = (effH * (padFrac * 0.4f)).roundToInt()
            if (targetR >= srcR) {
                val targetW = ((effH + basePadY * 2) * targetR).roundToInt().coerceAtLeast(effW)
                val extraX = (targetW - effW).coerceAtLeast(0)
                val l = if (expandLeft && expandRight) extraX / 2 else if (expandLeft) extraX else if (expandRight) 0 else extraX / 2
                val r = extraX - l
                listOf(l, r, basePadY, basePadY)
            } else {
                val targetH = ((effW + basePadX * 2) / targetR).roundToInt().coerceAtLeast(effH)
                val extraY = (targetH - effH).coerceAtLeast(0)
                val t = if (expandTop && expandBottom) extraY / 2 else if (expandTop) extraY else if (expandBottom) 0 else extraY / 2
                val b = extraY - t
                listOf(basePadX, basePadX, t, b)
            }
        } else {
            val l = if (expandLeft) (effW * padFrac).roundToInt().coerceAtLeast(1) else 0
            val r = if (expandRight) (effW * padFrac).roundToInt().coerceAtLeast(1) else 0
            val t = if (expandTop) (effH * padFrac).roundToInt().coerceAtLeast(1) else 0
            val b = if (expandBottom) (effH * padFrac).roundToInt().coerceAtLeast(1) else 0
            listOf(l, r, t, b)
        }
    }
    val outW = effW + padL + padR
    val outH = effH + padT + padB
    val linearScale = if (srcW > 0 && srcH > 0) sqrt((outW.toFloat() * outH) / (effW.toFloat() * effH)) else expandScale
    val pctAdded = ((linearScale - 1f) * 100f).roundToInt().coerceAtLeast(0)

    Column(modifier = Modifier.fillMaxSize()) {
        // Pinned live preview with Outpainting Scale HUD
        if (selectedUri != null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = NinePalette.CyanAccent.copy(alpha = 0.18f),
                            border = BorderStroke(1.dp, NinePalette.CyanAccent.copy(alpha = 0.55f))
                        ) {
                            Text(
                                text = String.format("%.2fx (+%d%%)", linearScale, pctAdded),
                                fontFamily = JetBrainsMonoFontFamily,
                                fontWeight = FontWeight.Bold,
                                style = MaterialTheme.typography.labelMedium,
                                color = NinePalette.CyanAccent,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        if (srcW > 0 && srcH > 0) {
                            Text(
                                text = "${srcW}×${srcH} → ${outW}×${outH} px",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.labelMedium,
                                color = NinePalette.EmeraldAccent
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    if (resultBmp != null) {
                        Image(
                            bitmap = resultBmp!!.asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF0F172A))
                        )
                    } else {
                        BoxWithConstraints(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(200.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color(0xFF0F172A))
                                .padding(10.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            val boxAspect = maxWidth / maxHeight
                            val outAspect = (outW.toFloat() / outH.coerceAtLeast(1)).coerceIn(0.35f, 2.8f)
                            val frameModifier = if (outAspect >= boxAspect) {
                                Modifier.fillMaxWidth().aspectRatio(outAspect)
                            } else {
                                Modifier.height(180.dp).aspectRatio(outAspect)
                            }
                            Box(
                                modifier = frameModifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF1E293B))
                                    .border(1.5.dp, NinePalette.EmeraldAccent.copy(alpha = 0.7f), RoundedCornerShape(8.dp))
                            ) {
                                val leftFrac = padL.toFloat() / outW.coerceAtLeast(1)
                                val topFrac = padT.toFloat() / outH.coerceAtLeast(1)
                                val wFrac = effW.toFloat() / outW.coerceAtLeast(1)
                                val hFrac = effH.toFloat() / outH.coerceAtLeast(1)

                                Canvas(modifier = Modifier.fillMaxSize()) {
                                    // Subtle AI-fill grid hatch in expanded border
                                    val step = 18.dp.toPx()
                                    var gx = 0f
                                    while (gx < size.width) {
                                        drawLine(Color.White.copy(alpha = 0.06f), Offset(gx, 0f), Offset(gx, size.height))
                                        gx += step
                                    }
                                    var gy = 0f
                                    while (gy < size.height) {
                                        drawLine(Color.White.copy(alpha = 0.06f), Offset(0f, gy), Offset(size.width, gy))
                                        gy += step
                                    }
                                    val ox = leftFrac * size.width
                                    val oy = topFrac * size.height
                                    val ow = wFrac * size.width
                                    val oh = hFrac * size.height
                                    drawRect(
                                        color = NinePalette.CyanAccent,
                                        topLeft = Offset(ox, oy),
                                        size = Size(ow, oh),
                                        style = Stroke(
                                            width = 2.dp.toPx(),
                                            pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 6f))
                                        )
                                    )
                                }
                                previewBmp?.let { bmp ->
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(
                                                start = (leftFrac * 180f * outAspect).coerceAtLeast(0f).dp.takeIf { false } ?: 0.dp
                                            )
                                    )
                                    // Draw inner image positioned proportionally inside BoxWithConstraints
                                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                                        Image(
                                            bitmap = bmp.asImageBitmap(),
                                            contentDescription = null,
                                            contentScale = ContentScale.FillBounds,
                                            modifier = Modifier
                                                .padding(
                                                    start = maxWidth * leftFrac,
                                                    top = maxHeight * topFrac
                                                )
                                                .size(width = maxWidth * wFrac, height = maxHeight * hFrac)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { AiMissingKeyBanner(aiServiceManager, onOpenAiGuide) }
            item {
                OutlinedButton(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.fillMaxWidth().testTag("pick_image_ai_expand")
                ) {
                    Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(tr(lang, "انتخاب تصویر برای گسترش بوم", "Select Image to Expand"))
                }
            }
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(tr(lang, "نسبت قاب هدف", "Target Aspect Frame"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ExpandAspectTarget.entries.forEach { target ->
                            FilterChip(
                                selected = aspectTarget == target,
                                onClick = { aspectTarget = target },
                                label = { Text(tr(lang, target.labelFa, target.labelEn)) }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(tr(lang, "جهت‌های گسترش", "Expansion Directions"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = expandTop, onClick = { expandTop = !expandTop }, label = { Text(tr(lang, "بالا", "Top")) })
                        FilterChip(selected = expandBottom, onClick = { expandBottom = !expandBottom }, label = { Text(tr(lang, "پایین", "Bottom")) })
                        FilterChip(selected = expandLeft, onClick = { expandLeft = !expandLeft }, label = { Text(tr(lang, "چپ", "Left")) })
                        FilterChip(selected = expandRight, onClick = { expandRight = !expandRight }, label = { Text(tr(lang, "راست", "Right")) })
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(tr(lang, "مقیاس گسترش", "Expansion Scale"), style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = String.format("%.2fx (+%d%%)", linearScale, pctAdded),
                            fontFamily = JetBrainsMonoFontFamily,
                            color = NinePalette.CyanAccent,
                            style = MaterialTheme.typography.labelLarge
                        )
                    }
                    Slider(
                        value = expandScale,
                        onValueChange = { expandScale = it },
                        valueRange = 1.15f..2.25f
                    )
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(1.25f to "1.25x", 1.50f to "1.50x", 1.75f to "1.75x", 2.00f to "2.00x").forEach { (sc, lbl) ->
                            FilterChip(
                                selected = kotlin.math.abs(expandScale - sc) < 0.03f,
                                onClick = { expandScale = sc },
                                label = { Text(lbl) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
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
                    Text(tr(lang, "کیفیت ذخیره خروجی", "Output Quality"), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(4.dp))
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QualityPreset.entries.forEach { qp ->
                            FilterChip(selected = qualityPreset == qp, onClick = { qualityPreset = qp }, label = { Text(tr(lang, qp.labelFa, qp.labelEn)) })
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = customPrompt,
                        onValueChange = { customPrompt = it },
                        label = { Text(tr(lang, "دستور دلخواه (اختیاری)", "Custom Detail (Optional)")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            item {
                PrimaryStudioButton(
                    text = tr(lang, "گسترش هوشمند و ذخیره", "Expand with AI & Save"),
                    icon = Icons.Filled.OpenWith,
                    enabled = selectedUri != null && (padL + padR + padT + padB > 0) && opState !is OperationState.Processing,
                    testTag = "run_ai_expand_button"
                ) {
                    val uri = selectedUri ?: return@PrimaryStudioButton
                    scope.launch {
                        val opId = OperationManager.start("گسترش عکس AI", "AI Image Expand")
                        opState = OperationState.Processing(0.35f, "آماده‌سازی بوم و ارسال به Gemini...", "Preparing canvas & calling Gemini...")
                        try {
                            val src = engine.decodeSampledBitmap(uri, maxEdge = 1024)
                            val scaleToPreview = src.width.toFloat() / effW
                            val sPadL = (padL * scaleToPreview).roundToInt().coerceAtLeast(0)
                            val sPadR = (padR * scaleToPreview).roundToInt().coerceAtLeast(0)
                            val sPadT = (padT * scaleToPreview).roundToInt().coerceAtLeast(0)
                            val sPadB = (padB * scaleToPreview).roundToInt().coerceAtLeast(0)
                            val canvasBmp = Bitmap.createBitmap(
                                (src.width + sPadL + sPadR).coerceAtLeast(1),
                                (src.height + sPadT + sPadB).coerceAtLeast(1),
                                Bitmap.Config.ARGB_8888
                            )
                            val c = AndroidCanvas(canvasBmp)
                            c.drawColor(AndroidColor.MAGENTA)
                            c.drawBitmap(src, sPadL.toFloat(), sPadT.toFloat(), null)
                            val bytes = engine.encodeBitmapToBytes(canvasBmp, ImageOutputFormat.PNG, qualityPreset.jpegQuality)
                            src.recycle(); canvasBmp.recycle()

                            val dirs = buildList {
                                if (sPadT > 0) add("top")
                                if (sPadB > 0) add("bottom")
                                if (sPadL > 0) add("left")
                                if (sPadR > 0) add("right")
                            }.joinToString(", ").ifBlank { "all borders" }
                            val prompt = AiPromptTemplates.imageExpandPrompt(
                                stylePreset = presetStyle,
                                directions = dirs,
                                aspectHint = aspectTarget.takeIf { it != ExpandAspectTarget.CUSTOM }?.labelEn,
                                customPrompt = customPrompt
                            )
                            val res = aiServiceManager.generateOrEditImage(prompt, listOf("image/png" to bytes))
                            res.fold(
                                onSuccess = { gen ->
                                    resultBmp = BitmapFactory.decodeByteArray(gen.imageBytes, 0, gen.imageBytes.size)
                                    val saved = storage.saveBytesToNineTools(
                                        gen.imageBytes, StorageCategory.IMAGES, "ai_expand",
                                        "${fileName.substringBeforeLast('.')}_expand", "png", gen.mimeType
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
    var intensity by remember { mutableFloatStateOf(0.75f) }
    var strictPreserve by remember { mutableStateOf(true) }
    var qualityPreset by remember { mutableStateOf(QualityPreset.HIGH) }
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

    Column(modifier = Modifier.fillMaxSize()) {
        if (selectedUri != null) {
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    AsyncImage(
                        model = if (showBefore || resultBmp == null) selectedUri else resultBmp,
                        contentDescription = null,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(215.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.Black.copy(alpha = 0.25f))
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
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { AiMissingKeyBanner(aiServiceManager, onOpenAiGuide) }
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
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(tr(lang, "شدت بهبود کیفیت: ${(intensity * 100).roundToInt()}٪", "Enhancement Strength: ${(intensity * 100).roundToInt()}%"), style = MaterialTheme.typography.titleMedium)
                    Slider(value = intensity, onValueChange = { intensity = it }, valueRange = 0.25f..1f)
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text(tr(lang, "حفظ حداکثری هویت و جزئیات اصلی", "Strict Original Content Preservation"), style = MaterialTheme.typography.bodySmall)
                        Switch(checked = strictPreserve, onCheckedChange = { strictPreserve = it })
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(tr(lang, "کیفیت ارسال و خروجی", "Processing & Output Quality"), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(4.dp))
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        QualityPreset.entries.forEach { qp ->
                            FilterChip(selected = qualityPreset == qp, onClick = { qualityPreset = qp }, label = { Text(tr(lang, qp.labelFa, qp.labelEn)) })
                        }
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
                            val bytes = engine.encodeBitmapToBytes(bmp, ImageOutputFormat.JPEG, qualityPreset.jpegQuality)
                            bmp.recycle()
                            val fullPrompt = AiPromptTemplates.imageEnhancePrompt((intensity * 100).roundToInt(), strictPreserve)
                            val res = aiServiceManager.generateOrEditImage(fullPrompt, listOf("image/jpeg" to bytes))
                            res.fold(
                                onSuccess = { gen ->
                                    resultBmp = BitmapFactory.decodeByteArray(gen.imageBytes, 0, gen.imageBytes.size)
                                    val saved = storage.saveBytesToNineTools(
                                        gen.imageBytes, StorageCategory.IMAGES, "ai_enhance",
                                        "${fileName.substringBeforeLast('.')}_enhanced", "png", gen.mimeType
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

    Column(modifier = Modifier.fillMaxSize()) {
        if (previewBmp != null) {
            val bmp = previewBmp!!
            val ratio = (bmp.width.toFloat() / bmp.height.coerceAtLeast(1)).coerceIn(0.75f, 1.85f)
            Box(modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    if (resultBmp != null) {
                        Image(
                            bitmap = (if (showBefore) bmp else resultBmp!!).asImageBitmap(),
                            contentDescription = null,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(215.dp)
                                .clip(RoundedCornerShape(12.dp))
                        )
                        Spacer(Modifier.height(6.dp))
                        OutlinedButton(onClick = { showBefore = !showBefore }, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Filled.Compare, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (showBefore) tr(lang, "نمایش نتیجه", "Show Result") else tr(lang, "نمایش اصلی", "Show Original"))
                        }
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .aspectRatio(ratio)
                                    .clip(RoundedCornerShape(12.dp))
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
                                            color = if (s.isEraser) Color(0x88000000) else Color(0xAAFB7185),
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
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
        }

        LazyColumn(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { AiMissingKeyBanner(aiServiceManager, onOpenAiGuide) }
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
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "${provider.providerName} • ${if (provider.isConfigured) tr(lang, "آماده", "Ready") else tr(lang, "بدون کلید", "Missing Key")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (provider.isConfigured) NinePalette.EmeraldAccent else NinePalette.AmberAccent
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                            OutlinedButton(
                                onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) },
                                enabled = strokes.isNotEmpty()
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tr(lang, "بازگشت", "Undo"))
                            }
                            OutlinedButton(onClick = { strokes.clear(); resultBmp = null }) {
                                Text(tr(lang, "پاک کردن", "Clear"))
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
                        enabled = provider.isConfigured && strokes.any { !it.isEraser } && opState !is OperationState.Processing,
                        testTag = "run_ai_remove_button"
                    ) {
                        val orig = previewBmp ?: return@PrimaryStudioButton
                        scope.launch {
                            val opId = OperationManager.start("حذف اشیا AI", "AI Object Remover")
                            opState = OperationState.Processing(0.4f, "ارسال تصویر و ماسک به Gemini...", "Sending image and mask...")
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
                                    prompt = AiPromptTemplates.objectRemoverPrompt()
                                )
                                res.fold(
                                    onSuccess = { gen ->
                                        resultBmp = BitmapFactory.decodeByteArray(gen.imageBytes, 0, gen.imageBytes.size)
                                        val saved = storage.saveBytesToNineTools(
                                            gen.imageBytes, StorageCategory.IMAGES, "ai_remove",
                                            "${fileName.substringBeforeLast('.')}_removed", "png", gen.mimeType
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
    var promptPreset by remember { mutableStateOf(ImagePromptPreset.PHOTOGRAPHY) }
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
        item { AiMissingKeyBanner(aiServiceManager, onOpenAiGuide) }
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
                    modifier = Modifier.fillMaxWidth().height(190.dp).clip(RoundedCornerShape(12.dp))
                )
            }
        }
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(tr(lang, "سبک و قالب پرامت", "Prompt Profile"), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ImagePromptPreset.entries.forEach { preset ->
                        FilterChip(
                            selected = promptPreset == preset,
                            onClick = { promptPreset = preset },
                            label = { Text(tr(lang, preset.labelFa, preset.labelEn)) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !detailedMode, onClick = { detailedMode = false }, label = { Text(tr(lang, "کوتاه یکپارچه", "Concise")) })
                    FilterChip(selected = detailedMode, onClick = { detailedMode = true }, label = { Text(tr(lang, "ساختاریافته دقیق", "Structured")) })
                }
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = promptLang == AppLanguage.FA, onClick = { promptLang = AppLanguage.FA }, label = { Text("فارسی (Fa)") })
                    FilterChip(selected = promptLang == AppLanguage.EN, onClick = { promptLang = AppLanguage.EN }, label = { Text("English") })
                }
            }
        }
        item {
            PrimaryStudioButton(
                text = tr(lang, "تولید پرامت", "Generate Prompt"),
                icon = Icons.Filled.AutoAwesome,
                enabled = selectedUri != null && opState !is OperationState.Processing,
                testTag = "run_image_to_prompt_button"
            ) {
                val uri = selectedUri ?: return@PrimaryStudioButton
                scope.launch {
                    val opId = OperationManager.start("استخراج پرامت", "Image to Prompt")
                    opState = OperationState.Processing(0.45f, "در حال تحلیل تصویر...", "Analyzing image...")
                    try {
                        val bmp = engine.decodeSampledBitmap(uri, maxEdge = 1280)
                        val bytes = engine.encodeBitmapToBytes(bmp, ImageOutputFormat.JPEG, 88)
                        bmp.recycle()
                        val instruction = AiPromptTemplates.imageToPromptInstruction(promptPreset, detailedMode, promptLang)
                        val res = aiServiceManager.generateText(instruction, listOf("image/jpeg" to bytes))
                        res.fold(
                            onSuccess = { text ->
                                extractedPrompt = text.trim()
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
                    OutlinedTextField(
                        value = extractedPrompt,
                        onValueChange = { extractedPrompt = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 4
                    )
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
                                        extractedPrompt.toByteArray(), StorageCategory.IMAGES, "prompts",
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
        item { AiMissingKeyBanner(aiServiceManager, onOpenAiGuide) }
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
                        val res = aiServiceManager.generateText(AiPromptTemplates.imageOcrInstruction(), listOf("image/jpeg" to bytes))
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
                                        extractedText.toByteArray(), StorageCategory.IMAGES, "ocr",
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
