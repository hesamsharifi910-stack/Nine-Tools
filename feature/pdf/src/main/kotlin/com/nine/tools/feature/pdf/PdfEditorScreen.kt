package com.nine.tools.feature.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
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
import androidx.compose.foundation.gestures.detectTapGestures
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.CropSquare
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Highlight
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.RotateRight
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material.icons.filled.ZoomIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.nine.tools.core.common.LocalAppLanguage
import com.nine.tools.core.common.OperationManager
import com.nine.tools.core.common.OperationState
import com.nine.tools.core.common.ToolCategory
import com.nine.tools.core.common.tr
import com.nine.tools.core.database.HistoryRepository
import com.nine.tools.core.storage.NineToolsStorage
import com.nine.tools.core.storage.SavedOutput
import com.nine.tools.core.storage.toAppError
import com.nine.tools.core.ui.components.ErrorBannerCard
import com.nine.tools.core.ui.components.GlassCard
import com.nine.tools.core.ui.components.OutputResultCard
import com.nine.tools.core.ui.components.PrimaryStudioButton
import com.nine.tools.core.ui.components.ProcessingProgressCard
import com.nine.tools.core.ui.theme.NinePalette
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.math.max
import kotlin.math.min

private enum class EditorToolMode(
    val labelFa: String,
    val labelEn: String,
    val icon: ImageVector
) {
    PAN_ZOOM("مشاهده و زوم", "View & Zoom", Icons.Filled.ZoomIn),
    TEXT("افزودن متن", "Text", Icons.Filled.TextFields),
    HIGHLIGHT("هایلایت", "Highlight", Icons.Filled.Highlight),
    INK("خط / طراحی", "Ink Draw", Icons.Filled.Brush),
    SHAPE("اشکال", "Shapes", Icons.Filled.CropSquare),
    NOTE("یادداشت", "Sticky Note", Icons.Filled.NoteAdd),
    IMAGE("تصویر", "Image", Icons.Filled.Image),
    SIGNATURE("امضا", "Signature", Icons.Filled.Draw)
}

@Composable
fun PdfEditorScreen(
    engine: PdfEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    onOpenSaved: (SavedOutput) -> Unit,
    onShareSaved: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()

    var sourceFile by remember { mutableStateOf<File?>(null) }
    var docName by remember { mutableStateOf("") }
    var docInfo by remember { mutableStateOf<PdfDocInfo?>(null) }

    val pageOrder = remember { mutableStateListOf<Int>() }
    val pageRotations = remember { mutableStateMapOf<Int, Int>() }
    val annotations = remember { mutableStateListOf<PdfAnnotationItem>() }
    var currentPosIndex by remember { mutableIntStateOf(0) }
    var previewBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var zoomScale by remember { mutableFloatStateOf(1f) }
    var toolMode by remember { mutableStateOf(EditorToolMode.PAN_ZOOM) }
    var selectedShapeKind by remember { mutableStateOf(PdfShapeKind.RECT) }
    var selectedColorInt by remember { mutableIntStateOf(android.graphics.Color.rgb(14, 165, 233)) }

    var watermarkText by remember { mutableStateOf("") }
    var addPageNumbers by remember { mutableStateOf(false) }

    var showTextPromptAt by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var showNotePromptAt by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var pendingTextValue by remember { mutableStateOf("") }
    var showSignatureDialog by remember { mutableStateOf(false) }

    var dragStart by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    var dragEnd by remember { mutableStateOf<Pair<Float, Float>?>(null) }
    val activeInk = remember { mutableStateListOf<Pair<Float, Float>>() }

    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val pdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            opState = OperationState.Idle
            scope.launch {
                try {
                    val meta = storage.readInputMeta(uri)
                    docName = meta.displayName.substringBeforeLast('.')
                    val tmp = storage.copyUriToTempFile(uri, "pdf_src_", "pdf")
                    val info = engine.inspectPdf(tmp)
                    sourceFile = tmp
                    docInfo = info
                    pageOrder.clear()
                    pageOrder.addAll(0 until info.pageCount)
                    pageRotations.clear()
                    annotations.clear()
                    currentPosIndex = 0
                    zoomScale = 1f
                } catch (t: Throwable) {
                    opState = OperationState.Error(t.toAppError())
                }
            }
        }
    }

    val currentOriginalPage = pageOrder.getOrNull(currentPosIndex)

    val overlayImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val origPage = currentOriginalPage ?: return@rememberLauncherForActivityResult
        if (uri != null) {
            scope.launch {
                val bytes = storage.openInputStream(uri)?.use { it.readBytes() }
                if (bytes != null) {
                    annotations.add(
                        PdfAnnotationItem.ImageOverlay(
                            pageIndex = origPage,
                            pngOrJpegBytes = bytes,
                            normLeft = 0.25f,
                            normTop = 0.30f,
                            normRight = 0.72f,
                            normBottom = 0.62f,
                            label = "Image"
                        )
                    )
                }
            }
        }
    }

    LaunchedEffect(sourceFile, currentOriginalPage) {
        val f = sourceFile
        val p = currentOriginalPage
        if (f != null && p != null) {
            previewBitmap = engine.renderPageBitmap(f, p, 1100)
        } else {
            previewBitmap = null
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            OutlinedButton(
                onClick = { pdfPicker.launch(arrayOf("application/pdf")) },
                modifier = Modifier.fillMaxWidth().testTag("pdf_editor_pick_button")
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (docName.isBlank()) tr(lang, "انتخاب فایل PDF برای ویرایش", "Select PDF File to Edit")
                    else "${tr(lang, "فایل:", "File:")} $docName (${pageOrder.size} ${tr(lang, "صفحه", "pages")})"
                )
            }

            if (sourceFile != null && currentOriginalPage != null) {
                // Compact Page Selector & Zoom Strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = { if (currentPosIndex > 0) currentPosIndex-- },
                        enabled = currentPosIndex > 0,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = tr(lang, "صفحه قبل", "Previous Page"))
                    }
                    Text(
                        text = "${tr(lang, "صفحه", "Page")} ${currentPosIndex + 1} / ${pageOrder.size}",
                        style = MaterialTheme.typography.titleSmall
                    )
                    IconButton(
                        onClick = { if (currentPosIndex < pageOrder.size - 1) currentPosIndex++ },
                        enabled = currentPosIndex < pageOrder.size - 1,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = tr(lang, "صفحه بعد", "Next Page"))
                    }
                    Spacer(Modifier.width(6.dp))
                    Text("${String.format("%.1f", zoomScale)}x", style = MaterialTheme.typography.labelMedium)
                    Slider(
                        value = zoomScale,
                        onValueChange = { zoomScale = it },
                        valueRange = 1f..2.6f,
                        modifier = Modifier.weight(1f).padding(start = 6.dp)
                    )
                }

                val bmp = previewBitmap
                val aspect = if (bmp != null && bmp.height > 0) bmp.width.toFloat() / bmp.height else 0.707f
                val rotDeg = pageRotations[currentOriginalPage] ?: 0

                BoxWithConstraints(
                    modifier = Modifier
                        .heightIn(max = 260.dp)
                        .aspectRatio(aspect.coerceIn(0.45f, 1.8f))
                        .clip(RoundedCornerShape(14.dp))
                        .background(Color.White)
                        .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
                ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    scaleX = zoomScale
                                    scaleY = zoomScale
                                    rotationZ = rotDeg.toFloat()
                                }
                                .pointerInput(toolMode, currentOriginalPage, selectedShapeKind, selectedColorInt) {
                                    if (toolMode == EditorToolMode.TEXT || toolMode == EditorToolMode.NOTE) {
                                        detectTapGestures { offset ->
                                            val nx = (offset.x / size.width).coerceIn(0.02f, 0.92f)
                                            val ny = (offset.y / size.height).coerceIn(0.02f, 0.92f)
                                            pendingTextValue = ""
                                            if (toolMode == EditorToolMode.TEXT) showTextPromptAt = nx to ny
                                            else showNotePromptAt = nx to ny
                                        }
                                    } else if (toolMode == EditorToolMode.INK || toolMode == EditorToolMode.HIGHLIGHT || toolMode == EditorToolMode.SHAPE) {
                                        detectDragGestures(
                                            onDragStart = { offset ->
                                                val p = (offset.x / size.width).coerceIn(0f, 1f) to (offset.y / size.height).coerceIn(0f, 1f)
                                                if (toolMode == EditorToolMode.INK) {
                                                    activeInk.clear()
                                                    activeInk.add(p)
                                                } else {
                                                    dragStart = p
                                                    dragEnd = p
                                                }
                                            },
                                            onDrag = { change, _ ->
                                                change.consume()
                                                val p = (change.position.x / size.width).coerceIn(0f, 1f) to
                                                    (change.position.y / size.height).coerceIn(0f, 1f)
                                                if (toolMode == EditorToolMode.INK) {
                                                    activeInk.add(p)
                                                } else {
                                                    dragEnd = p
                                                }
                                            },
                                            onDragEnd = {
                                                if (toolMode == EditorToolMode.INK && activeInk.size >= 2) {
                                                    annotations.add(
                                                        PdfAnnotationItem.InkStroke(
                                                            pageIndex = currentOriginalPage,
                                                            points = activeInk.toList(),
                                                            colorInt = selectedColorInt
                                                        )
                                                    )
                                                    activeInk.clear()
                                                } else if (toolMode == EditorToolMode.HIGHLIGHT && dragStart != null && dragEnd != null) {
                                                    annotations.add(
                                                        PdfAnnotationItem.HighlightBox(
                                                            pageIndex = currentOriginalPage,
                                                            normLeft = dragStart!!.first,
                                                            normTop = dragStart!!.second,
                                                            normRight = dragEnd!!.first,
                                                            normBottom = dragEnd!!.second,
                                                            colorInt = selectedColorInt
                                                        )
                                                    )
                                                } else if (toolMode == EditorToolMode.SHAPE && dragStart != null && dragEnd != null) {
                                                    annotations.add(
                                                        PdfAnnotationItem.ShapeAnnotation(
                                                            pageIndex = currentOriginalPage,
                                                            kind = selectedShapeKind,
                                                            normLeft = dragStart!!.first,
                                                            normTop = dragStart!!.second,
                                                            normRight = dragEnd!!.first,
                                                            normBottom = dragEnd!!.second,
                                                            colorInt = selectedColorInt
                                                        )
                                                    )
                                                }
                                                dragStart = null
                                                dragEnd = null
                                            }
                                        )
                                    }
                                }
                        ) {
                            if (bmp != null) {
                                Image(
                                    bitmap = bmp.asImageBitmap(),
                                    contentDescription = tr(lang, "پیش‌نمایش صفحه PDF", "PDF Page Preview"),
                                    contentScale = ContentScale.FillBounds,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            // Live Annotation Overlay Preview
                            Canvas(modifier = Modifier.fillMaxSize()) {
                                annotations.filter { it.pageIndex == currentOriginalPage }.forEach { ann ->
                                    when (ann) {
                                        is PdfAnnotationItem.HighlightBox -> {
                                            val l = min(ann.normLeft, ann.normRight) * size.width
                                            val t = min(ann.normTop, ann.normBottom) * size.height
                                            val r = max(ann.normLeft, ann.normRight) * size.width
                                            val b = max(ann.normTop, ann.normBottom) * size.height
                                            drawRect(
                                                color = Color(ann.colorInt).copy(alpha = 0.38f),
                                                topLeft = Offset(l, t),
                                                size = Size((r - l).coerceAtLeast(4f), (b - t).coerceAtLeast(4f))
                                            )
                                        }
                                        is PdfAnnotationItem.InkStroke -> {
                                            if (ann.points.size >= 2) {
                                                val path = Path().apply {
                                                    moveTo(ann.points[0].first * size.width, ann.points[0].second * size.height)
                                                    for (i in 1 until ann.points.size) {
                                                        lineTo(ann.points[i].first * size.width, ann.points[i].second * size.height)
                                                    }
                                                }
                                                drawPath(path, Color(ann.colorInt), style = Stroke(width = 6f))
                                            }
                                        }
                                        is PdfAnnotationItem.ShapeAnnotation -> {
                                            val l = min(ann.normLeft, ann.normRight) * size.width
                                            val t = min(ann.normTop, ann.normBottom) * size.height
                                            val r = max(ann.normLeft, ann.normRight) * size.width
                                            val b = max(ann.normTop, ann.normBottom) * size.height
                                            when (ann.kind) {
                                                PdfShapeKind.RECT -> drawRect(
                                                    color = Color(ann.colorInt),
                                                    topLeft = Offset(l, t),
                                                    size = Size((r - l).coerceAtLeast(4f), (b - t).coerceAtLeast(4f)),
                                                    style = Stroke(width = 5f)
                                                )
                                                PdfShapeKind.CIRCLE -> drawOval(
                                                    color = Color(ann.colorInt),
                                                    topLeft = Offset(l, t),
                                                    size = Size((r - l).coerceAtLeast(4f), (b - t).coerceAtLeast(4f)),
                                                    style = Stroke(width = 5f)
                                                )
                                                PdfShapeKind.LINE -> drawLine(
                                                    color = Color(ann.colorInt),
                                                    start = Offset(ann.normLeft * size.width, ann.normTop * size.height),
                                                    end = Offset(ann.normRight * size.width, ann.normBottom * size.height),
                                                    strokeWidth = 5f
                                                )
                                            }
                                        }
                                        is PdfAnnotationItem.TextAnnotation -> {
                                            drawCircle(
                                                color = Color(ann.colorInt),
                                                radius = 8f,
                                                center = Offset(ann.normX * size.width, ann.normY * size.height)
                                            )
                                        }
                                        is PdfAnnotationItem.StickyNote -> {
                                            drawRect(
                                                color = Color(0xFFFACC15),
                                                topLeft = Offset(ann.normX * size.width, ann.normY * size.height),
                                                size = Size(54f, 44f)
                                            )
                                        }
                                        is PdfAnnotationItem.ImageOverlay -> {
                                            drawRect(
                                                color = NinePalette.EmeraldAccent,
                                                topLeft = Offset(ann.normLeft * size.width, ann.normTop * size.height),
                                                size = Size(
                                                    (ann.normRight - ann.normLeft) * size.width,
                                                    (ann.normBottom - ann.normTop) * size.height
                                                ),
                                                style = Stroke(width = 4f)
                                            )
                                        }
                                    }
                                }

                                // Live drag preview
                                if (activeInk.size >= 2) {
                                    val path = Path().apply {
                                        moveTo(activeInk[0].first * size.width, activeInk[0].second * size.height)
                                        for (i in 1 until activeInk.size) {
                                            lineTo(activeInk[i].first * size.width, activeInk[i].second * size.height)
                                        }
                                    }
                                    drawPath(path, Color(selectedColorInt), style = Stroke(width = 6f))
                                }
                                if (dragStart != null && dragEnd != null) {
                                    val l = min(dragStart!!.first, dragEnd!!.first) * size.width
                                    val t = min(dragStart!!.second, dragEnd!!.second) * size.height
                                    val r = max(dragStart!!.first, dragEnd!!.first) * size.width
                                    val b = max(dragStart!!.second, dragEnd!!.second) * size.height
                                    drawRect(
                                        color = Color(selectedColorInt).copy(alpha = 0.45f),
                                        topLeft = Offset(l, t),
                                        size = Size((r - l).coerceAtLeast(4f), (b - t).coerceAtLeast(4f)),
                                        style = Stroke(width = 4f)
                                    )
                                }
                            }
                    }
                }
            }
        }
        if (sourceFile != null && currentOriginalPage != null) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f))
        }

        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (sourceFile != null && currentOriginalPage != null) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = tr(lang, "ابزارهای صفحه", "Page Tools"),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            EditorToolMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = toolMode == mode,
                                    onClick = {
                                        when (mode) {
                                            EditorToolMode.IMAGE -> overlayImagePicker.launch(
                                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                            )
                                            EditorToolMode.SIGNATURE -> showSignatureDialog = true
                                            else -> toolMode = mode
                                        }
                                    },
                                    label = { Text(tr(lang, mode.labelFa, mode.labelEn)) },
                                    leadingIcon = { Icon(mode.icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                                    modifier = Modifier.testTag("pdf_mode_${mode.name.lowercase()}")
                                )
                            }
                        }

                        if (toolMode == EditorToolMode.SHAPE) {
                            Spacer(Modifier.height(6.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                PdfShapeKind.entries.forEach { k ->
                                    FilterChip(
                                        selected = selectedShapeKind == k,
                                        onClick = { selectedShapeKind = k },
                                        label = { Text(k.name) }
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(
                                    android.graphics.Color.rgb(14, 165, 233),
                                    android.graphics.Color.rgb(239, 68, 68),
                                    android.graphics.Color.rgb(16, 185, 129),
                                    android.graphics.Color.rgb(250, 204, 21),
                                    android.graphics.Color.BLACK
                                ).forEach { col ->
                                    Surface(
                                        onClick = { selectedColorInt = col },
                                        shape = RoundedCornerShape(50),
                                        color = Color(col),
                                        border = BorderStroke(
                                            width = if (selectedColorInt == col) 3.dp else 1.dp,
                                            color = if (selectedColorInt == col) Color.White else Color.Gray
                                        ),
                                        modifier = Modifier.size(28.dp)
                                    ) {}
                                }
                            }
                            TextButton(
                                onClick = {
                                    val lastIdx = annotations.indexOfLast { it.pageIndex == currentOriginalPage }
                                    if (lastIdx >= 0) annotations.removeAt(lastIdx)
                                }
                            ) {
                                Icon(Icons.AutoMirrored.Filled.Undo, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tr(lang, "بازگردانی", "Undo"))
                            }
                        }
                    }
                }

                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(tr(lang, "عملیات صفحه", "Page Actions"), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        Row(
                            modifier = Modifier.horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(onClick = {
                                val prev = pageRotations[currentOriginalPage] ?: 0
                                pageRotations[currentOriginalPage] = (prev + 90) % 360
                            }) {
                                Icon(Icons.Filled.RotateRight, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tr(lang, "چرخش ۹۰°", "Rotate 90°"))
                            }
                            OutlinedButton(
                                onClick = {
                                    if (currentPosIndex > 0) {
                                        val moved = pageOrder.removeAt(currentPosIndex)
                                        pageOrder.add(currentPosIndex - 1, moved)
                                        currentPosIndex--
                                    }
                                },
                                enabled = currentPosIndex > 0
                            ) {
                                Icon(Icons.Filled.SwapVert, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tr(lang, "جلوتر", "Move Earlier"))
                            }
                            OutlinedButton(
                                onClick = {
                                    if (pageOrder.size > 1) {
                                        pageOrder.removeAt(currentPosIndex)
                                        if (currentPosIndex >= pageOrder.size) currentPosIndex = pageOrder.lastIndex
                                    }
                                },
                                enabled = pageOrder.size > 1
                            ) {
                                Icon(Icons.Filled.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text(tr(lang, "حذف صفحه", "Delete Page"))
                            }
                            OutlinedButton(onClick = {
                                val src = sourceFile ?: return@OutlinedButton
                                scope.launch {
                                    val opId = OperationManager.start("استخراج صفحه", "Extract Page")
                                    opState = OperationState.Processing(0.3f, tr(lang, "در حال استخراج صفحه...", "Extracting page..."))
                                    try {
                                        val out = engine.splitPdf(src, listOf(currentOriginalPage), "${docName}_p${currentPosIndex + 1}")
                                        opState = OperationState.Success(out, out.displayPath)
                                    } catch (t: Throwable) {
                                        opState = OperationState.Error(t.toAppError())
                                    } finally {
                                        OperationManager.finish(opId)
                                    }
                                }
                            }) {
                                Text(tr(lang, "استخراج همین صفحه", "Extract This Page"))
                            }
                        }
                    }
                }

            // Global watermark + page numbers + annotations list
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = watermarkText,
                        onValueChange = { watermarkText = it },
                        label = { Text(tr(lang, "واترمارک متنی (اختیاری)", "Text Watermark (optional)")) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(tr(lang, "افزودن شماره صفحه (1 / N)", "Add Page Numbers (1 / N)"))
                        Switch(checked = addPageNumbers, onCheckedChange = { addPageNumbers = it })
                    }
                    val countOnPage = annotations.count { it.pageIndex == currentOriginalPage }
                    if (countOnPage > 0) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = tr(lang, "$countOnPage مورد روی این صفحه اضافه شده است", "$countOnPage annotation(s) placed on this page"),
                            style = MaterialTheme.typography.bodySmall,
                            color = NinePalette.CyanAccent
                        )
                    }
                }
            }

            item {
                PrimaryStudioButton(
                    text = tr(lang, "ذخیره PDF ویرایش‌شده", "Save Edited PDF"),
                    icon = Icons.Filled.Save,
                    enabled = !OperationManager.isBusy(),
                    testTag = "pdf_editor_save_button",
                    onClick = {
                        val src = sourceFile ?: return@PrimaryStudioButton
                        scope.launch {
                            val opId = OperationManager.start("ویرایش PDF", "PDF Editor", coroutineContext[kotlinx.coroutines.Job])
                            opState = OperationState.Processing(0f, tr(lang, "در حال اعمال تغییرات روی PDF...", "Applying PDF edits..."))
                            try {
                                val out = engine.applyEditsAndSave(
                                    sourceFile = src,
                                    baseName = docName,
                                    spec = PdfEditSpec(
                                        pageOrder = pageOrder.toList(),
                                        extraRotations = pageRotations.toMap(),
                                        annotations = annotations.toList(),
                                        watermarkText = watermarkText.trim(),
                                        addPageNumbers = addPageNumbers
                                    )
                                ) { p ->
                                    OperationManager.updateProgress(opId, p)
                                    opState = OperationState.Processing(p, tr(lang, "در حال ذخیره صفحات...", "Saving pages..."))
                                }
                                historyRepository.recordSuccess(
                                    categoryId = ToolCategory.PDF.id,
                                    operationNameFa = "ویرایشگر PDF",
                                    operationNameEn = "PDF Editor",
                                    inputFileName = "$docName.pdf",
                                    outputFileName = out.fileName,
                                    outputPath = out.displayPath,
                                    outputUri = out.uri.toString(),
                                    mimeType = out.mimeType,
                                    outputSizeBytes = out.sizeBytes
                                )
                                opState = OperationState.Success(out, out.displayPath)
                            } catch (t: Throwable) {
                                val err = t.toAppError()
                                historyRepository.recordFailure(ToolCategory.PDF.id, "ویرایشگر PDF", "PDF Editor", "$docName.pdf", err.message(lang))
                                opState = OperationState.Error(err)
                            } finally {
                                OperationManager.finish(opId)
                            }
                        }
                    }
                )
            }
        }

        item {
            when (val st = opState) {
                is OperationState.Processing -> ProcessingProgressCard(st.progress, st.status(lang)) {
                    OperationManager.cancelCurrent()
                }
                is OperationState.Success -> OutputResultCard(
                    message = tr(lang, "PDF ویرایش‌شده ذخیره شد", "Edited PDF Saved"),
                    outputPath = st.outputPath,
                    onOpen = { onOpenSaved(st.data) },
                    onShare = { onShareSaved(st.data) }
                )
                is OperationState.Error -> ErrorBannerCard(st.error.message(lang)) { opState = OperationState.Idle }
                else -> Unit
            }
        }
        item { Spacer(Modifier.height(14.dp)) }
        }
    }

    // Text or Sticky Note prompt dialog
    val promptCoords = showTextPromptAt ?: showNotePromptAt
    val isNotePrompt = showNotePromptAt != null
    if (promptCoords != null && currentOriginalPage != null) {
        AlertDialog(
            onDismissRequest = {
                showTextPromptAt = null
                showNotePromptAt = null
            },
            title = {
                Text(if (isNotePrompt) tr(lang, "متن یادداشت", "Sticky Note Text") else tr(lang, "متن جدید روی صفحه", "Add Text on Page"))
            },
            text = {
                OutlinedTextField(
                    value = pendingTextValue,
                    onValueChange = { pendingTextValue = it },
                    label = { Text(tr(lang, "متن را بنویسید", "Enter text")) },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(onClick = {
                    val txt = pendingTextValue.trim()
                    if (txt.isNotEmpty()) {
                        if (isNotePrompt) {
                            annotations.add(PdfAnnotationItem.StickyNote(currentOriginalPage, promptCoords.first, promptCoords.second, txt))
                        } else {
                            annotations.add(
                                PdfAnnotationItem.TextAnnotation(
                                    pageIndex = currentOriginalPage,
                                    normX = promptCoords.first,
                                    normY = promptCoords.second,
                                    text = txt,
                                    colorInt = selectedColorInt
                                )
                            )
                        }
                    }
                    showTextPromptAt = null
                    showNotePromptAt = null
                }) {
                    Text(tr(lang, "افزودن", "Add"))
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showTextPromptAt = null
                    showNotePromptAt = null
                }) {
                    Text(tr(lang, "انصراف", "Cancel"))
                }
            }
        )
    }

    // Handwritten Signature Pad Dialog
    if (showSignatureDialog && currentOriginalPage != null) {
        SignaturePadDialog(
            onDismiss = { showSignatureDialog = false },
            onConfirm = { pngBytes ->
                annotations.add(
                    PdfAnnotationItem.ImageOverlay(
                        pageIndex = currentOriginalPage,
                        pngOrJpegBytes = pngBytes,
                        normLeft = 0.52f,
                        normTop = 0.72f,
                        normRight = 0.90f,
                        normBottom = 0.90f,
                        label = "Signature"
                    )
                )
                showSignatureDialog = false
            }
        )
    }
}

@Composable
private fun SignaturePadDialog(
    onDismiss: () -> Unit,
    onConfirm: (ByteArray) -> Unit
) {
    val lang = LocalAppLanguage.current
    val strokes = remember { mutableStateListOf<List<Pair<Float, Float>>>() }
    val currentStroke = remember { mutableStateListOf<Pair<Float, Float>>() }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr(lang, "امضای دستی", "Handwritten Signature")) },
        text = {
            Column {
                Text(
                    text = tr(lang, "امضای خود را داخل کادر زیر بکشید", "Draw your signature inside the box"),
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color.White)
                        .border(1.dp, Color.Gray, RoundedCornerShape(12.dp))
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDragStart = { offset ->
                                    currentStroke.clear()
                                    currentStroke.add(
                                        (offset.x / size.width).coerceIn(0f, 1f) to
                                            (offset.y / size.height).coerceIn(0f, 1f)
                                    )
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    currentStroke.add(
                                        (change.position.x / size.width).coerceIn(0f, 1f) to
                                            (change.position.y / size.height).coerceIn(0f, 1f)
                                    )
                                },
                                onDragEnd = {
                                    if (currentStroke.size >= 2) strokes.add(currentStroke.toList())
                                    currentStroke.clear()
                                }
                            )
                        }
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        (strokes + listOf(currentStroke.toList())).forEach { pts ->
                            if (pts.size >= 2) {
                                val path = Path().apply {
                                    moveTo(pts[0].first * size.width, pts[0].second * size.height)
                                    for (i in 1 until pts.size) {
                                        lineTo(pts[i].first * size.width, pts[i].second * size.height)
                                    }
                                }
                                drawPath(path, Color(0xFF0F172A), style = Stroke(width = 7f))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = strokes.isNotEmpty(),
                onClick = {
                    val bmp = Bitmap.createBitmap(640, 260, Bitmap.Config.ARGB_8888)
                    val c = Canvas(bmp)
                    val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        color = android.graphics.Color.rgb(15, 23, 42)
                        strokeWidth = 7f
                        style = Paint.Style.STROKE
                        strokeCap = Paint.Cap.ROUND
                        strokeJoin = Paint.Join.ROUND
                    }
                    strokes.forEach { pts ->
                        for (i in 1 until pts.size) {
                            c.drawLine(
                                pts[i - 1].first * 640f,
                                pts[i - 1].second * 260f,
                                pts[i].first * 640f,
                                pts[i].second * 260f,
                                p
                            )
                        }
                    }
                    val bytes = ByteArrayOutputStream().use {
                        bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
                        it.toByteArray()
                    }
                    bmp.recycle()
                    onConfirm(bytes)
                }
            ) {
                Text(tr(lang, "درج در صفحه", "Place on Page"))
            }
        },
        dismissButton = {
            Row {
                TextButton(onClick = { strokes.clear() }) { Text(tr(lang, "پاک کردن", "Clear")) }
                TextButton(onClick = onDismiss) { Text(tr(lang, "انصراف", "Cancel")) }
            }
        }
    )
}
