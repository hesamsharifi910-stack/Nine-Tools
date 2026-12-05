package com.nine.tools.feature.pdf

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.TextSnippet
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.nine.tools.core.ai.AiServiceManager
import com.nine.tools.core.common.FormatUtils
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
import com.nine.tools.core.ui.components.NineAnimatedSwitch
import com.nine.tools.core.ui.components.OutputResultCard
import com.nine.tools.core.ui.components.PrimaryStudioButton
import com.nine.tools.core.ui.components.ProcessingProgressCard
import com.nine.tools.core.ui.components.ToolCardButton
import com.nine.tools.core.ui.components.ToolPageHeader
import com.nine.tools.core.ui.theme.JetBrainsMonoFontFamily
import com.nine.tools.core.ui.theme.NinePalette
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

enum class PdfToolRoute(
    val titleFa: String,
    val titleEn: String,
    val icon: ImageVector,
    val badgeEn: String? = null
) {
    EDITOR("ویرایشگر PDF", "PDF Editor", Icons.Filled.EditNote),
    PDF_TO_WORD("تبدیل به Word", "To Word", Icons.Filled.Description, "DOCX"),
    IMAGES_TO_PDF("عکس به PDF", "Images to PDF", Icons.Filled.PhotoLibrary),
    PDF_TO_TXT("تبدیل به TXT", "To TXT", Icons.Filled.TextSnippet),
    MERGE("ادغام PDF", "Merge PDFs", Icons.Filled.Merge),
    SPLIT("تقسیم و استخراج", "Split Pages", Icons.Filled.ContentCut),
    COMPRESS("فشرده‌سازی", "Compress PDF", Icons.Filled.Compress),
    LOCK_UNLOCK("قفل و بازگشایی", "Lock / Unlock", Icons.Filled.Lock),
    EXTRACT_IMAGES("استخراج تصویر", "PDF Images", Icons.Filled.Image),
    METADATA("متادیتای PDF", "Metadata", Icons.Filled.Info)
}

private val PdfRoseAccent = Color(0xFFFB7185)

@Composable
fun PdfFeatureRoot(
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    aiServiceManager: AiServiceManager,
    onToolActiveChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current
    val engine = remember(context, aiServiceManager) { PdfEngine(context, storage, aiServiceManager) }
    var activeTool by remember { mutableStateOf<PdfToolRoute?>(null) }

    LaunchedEffect(activeTool) {
        onToolActiveChange(activeTool != null)
    }
    DisposableEffect(Unit) {
        onDispose { onToolActiveChange(false) }
    }

    BackHandler(enabled = activeTool != null) { activeTool = null }

    val openSaved: (SavedOutput) -> Unit = { out ->
        storage.openUriIntent(out.uri.toString(), out.mimeType)?.let { runCatching { context.startActivity(it) } }
    }
    val shareSaved: (SavedOutput) -> Unit = { out ->
        storage.shareUriIntent(out.uri.toString(), out.mimeType, out.fileName)?.let { runCatching { context.startActivity(it) } }
    }

    NineAnimatedSwitch(
        targetState = activeTool,
        modifier = modifier.fillMaxSize(),
        label = "pdfToolSwitch"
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
                            title = tr(lang, "ابزارهای PDF", "PDF Tools")
                        )
                    }
                    items(PdfToolRoute.entries.size, key = { PdfToolRoute.entries[it].name }) { idx ->
                        val tool = PdfToolRoute.entries[idx]
                        ToolCardButton(
                            title = tr(lang, tool.titleFa, tool.titleEn),
                            icon = tool.icon,
                            accent = PdfRoseAccent,
                            badge = tool.badgeEn,
                            testTag = "pdf_tool_${tool.name.lowercase()}",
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
                    PdfToolRoute.EDITOR -> PdfEditorScreen(engine, storage, historyRepository, openSaved, shareSaved)
                    PdfToolRoute.PDF_TO_WORD -> PdfToWordScreen(engine, storage, historyRepository, openSaved, shareSaved)
                    PdfToolRoute.IMAGES_TO_PDF -> ImagesToPdfScreen(engine, storage, historyRepository, openSaved, shareSaved)
                    PdfToolRoute.PDF_TO_TXT -> PdfToTxtScreen(engine, storage, historyRepository, openSaved, shareSaved)
                    PdfToolRoute.MERGE -> PdfMergeScreen(engine, storage, historyRepository, openSaved, shareSaved)
                    PdfToolRoute.SPLIT -> PdfSplitScreen(engine, storage, historyRepository, openSaved, shareSaved)
                    PdfToolRoute.COMPRESS -> PdfCompressScreen(engine, storage, historyRepository, openSaved, shareSaved)
                    PdfToolRoute.LOCK_UNLOCK -> PdfLockUnlockScreen(engine, storage, historyRepository, openSaved, shareSaved)
                    PdfToolRoute.EXTRACT_IMAGES -> PdfExtractImagesScreen(engine, storage, historyRepository, openSaved, shareSaved)
                    PdfToolRoute.METADATA -> PdfMetadataScreen(engine, storage, historyRepository, openSaved, shareSaved)
                }
            }
        }
    }
}

@Composable
private fun PdfToWordScreen(
    engine: PdfEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    onOpenSaved: (SavedOutput) -> Unit,
    onShareSaved: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var tempFile by remember { mutableStateOf<File?>(null) }
    var docInfo by remember { mutableStateOf<PdfDocInfo?>(null) }
    var baseName by remember { mutableStateOf("") }
    var useAiOcr by remember { mutableStateOf(false) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            opState = OperationState.Idle
            scope.launch {
                try {
                    val meta = storage.readInputMeta(uri)
                    baseName = meta.displayName.substringBeforeLast('.')
                    val tmp = storage.copyUriToTempFile(uri, "p2w_", "pdf")
                    docInfo = engine.inspectPdf(tmp)
                    tempFile = tmp
                } catch (t: Throwable) {
                    opState = OperationState.Error(t.toAppError())
                }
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
                onClick = { picker.launch(arrayOf("application/pdf")) },
                modifier = Modifier.fillMaxWidth().testTag("pdf_to_word_pick_button")
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (baseName.isBlank()) tr(lang, "انتخاب فایل PDF", "Select PDF File") else "$baseName.pdf")
            }
        }

        docInfo?.let { info ->
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "${tr(lang, "تعداد صفحات:", "Pages:")} ${info.pageCount} • ${FormatUtils.formatFileSize(info.fileSizeBytes)}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr(lang, "فعال‌سازی OCR هوش مصنوعی (صفحات اسکن‌شده)", "Enable Gemini AI OCR (Scanned PDFs)"))
                            Text(
                                tr(lang, "نیازمند کلید API و اینترنت (حداکثر ۱۲ صفحه اول)", "Requires Gemini API key & internet (up to first 12 pages)"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = useAiOcr, onCheckedChange = { useAiOcr = it })
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = tr(
                            lang,
                            "توضیح شفاف: تبدیل PDF به DOCX متن، پاراگراف‌ها و جدول‌های متنی قابل‌تشخیص را حفظ می‌کند، اما حفظ ۱۰۰٪ چیدمان گرافیکی پیچیده همه PDFها تضمین‌پذیر نیست.",
                            "Notice: PDF to DOCX preserves extractable text, paragraphs & detected tables, though 100% pixel-identical layout on complex PDFs cannot be guaranteed."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = NinePalette.CyanAccent
                    )
                }
            }

            item {
                PrimaryStudioButton(
                    text = tr(lang, "تبدیل و تولید فایل DOCX", "Convert & Save DOCX"),
                    icon = Icons.Filled.Description,
                    enabled = !OperationManager.isBusy(),
                    testTag = "pdf_to_word_convert_button",
                    onClick = {
                        val src = tempFile ?: return@PrimaryStudioButton
                        scope.launch {
                            val opId = OperationManager.start("تبدیل PDF به Word", "PDF to DOCX", coroutineContext[Job])
                            opState = OperationState.Processing(0f, tr(lang, "در حال استخراج و ساخت DOCX...", "Building DOCX document..."))
                            try {
                                val out = engine.exportPdfToDocx(src, baseName, useAiOcr) { p ->
                                    OperationManager.updateProgress(opId, p)
                                    opState = OperationState.Processing(p, tr(lang, "در حال تبدیل صفحات...", "Converting pages..."))
                                }
                                historyRepository.recordSuccess(
                                    ToolCategory.PDF.id, "تبدیل PDF به Word", "PDF to Word",
                                    "$baseName.pdf", out.fileName, out.displayPath, out.uri.toString(), out.mimeType, out.sizeBytes
                                )
                                opState = OperationState.Success(out, out.displayPath)
                            } catch (t: Throwable) {
                                opState = OperationState.Error(t.toAppError())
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
                is OperationState.Processing -> ProcessingProgressCard(st.progress, st.status(lang)) { OperationManager.cancelCurrent() }
                is OperationState.Success -> OutputResultCard(tr(lang, "فایل Word ذخیره شد", "DOCX File Saved"), st.outputPath, { onOpenSaved(st.data) }, { onShareSaved(st.data) })
                is OperationState.Error -> ErrorBannerCard(st.error.message(lang)) { opState = OperationState.Idle }
                else -> Unit
            }
        }
    }
}

@Composable
private fun ImagesToPdfScreen(
    engine: PdfEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    onOpenSaved: (SavedOutput) -> Unit,
    onShareSaved: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    val pickedImages = remember { mutableStateListOf<Pair<Uri, String>>() }
    var pageSize by remember { mutableStateOf(PdfPageSizeOption.A4) }
    var orientation by remember { mutableStateOf(PdfOrientation.PORTRAIT) }
    var marginDp by remember { mutableFloatStateOf(20f) }
    var fitFill by remember { mutableStateOf(false) }
    var quality by remember { mutableIntStateOf(88) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(30)) { uris ->
        uris.forEach { uri ->
            val meta = storage.readInputMeta(uri)
            pickedImages.add(uri to meta.displayName)
        }
        opState = OperationState.Idle
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                modifier = Modifier.fillMaxWidth().testTag("img2pdf_pick_button")
            ) {
                Icon(Icons.Filled.PhotoLibrary, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "افزودن عکس‌ها (چندتایی)", "Add Images (Multi-Select)"))
            }
        }

        if (pickedImages.isNotEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        tr(lang, "ترتیب تصاویر (${pickedImages.size})", "Image Order (${pickedImages.size})"),
                        style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(8.dp))
                    pickedImages.forEachIndexed { idx, (_, name) ->
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${idx + 1}. $name", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = {
                                    if (idx > 0) {
                                        val item = pickedImages.removeAt(idx)
                                        pickedImages.add(idx - 1, item)
                                    }
                                },
                                enabled = idx > 0
                            ) { Icon(Icons.Filled.ArrowUpward, contentDescription = tr(lang, "بالا", "Up"), modifier = Modifier.size(18.dp)) }
                            IconButton(
                                onClick = {
                                    if (idx < pickedImages.lastIndex) {
                                        val item = pickedImages.removeAt(idx)
                                        pickedImages.add(idx + 1, item)
                                    }
                                },
                                enabled = idx < pickedImages.lastIndex
                            ) { Icon(Icons.Filled.ArrowDownward, contentDescription = tr(lang, "پایین", "Down"), modifier = Modifier.size(18.dp)) }
                            IconButton(onClick = { pickedImages.removeAt(idx) }) {
                                Icon(Icons.Filled.Delete, contentDescription = tr(lang, "حذف", "Remove"), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }

            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(tr(lang, "تنظیمات صفحه PDF", "PDF Page Settings"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PdfPageSizeOption.entries.forEach { opt ->
                            FilterChip(
                                selected = pageSize == opt,
                                onClick = { pageSize = opt },
                                label = { Text(tr(lang, opt.labelFa, opt.labelEn)) }
                            )
                        }
                    }
                    if (pageSize != PdfPageSizeOption.FIT_IMAGE) {
                        Spacer(Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilterChip(
                                selected = orientation == PdfOrientation.PORTRAIT,
                                onClick = { orientation = PdfOrientation.PORTRAIT },
                                label = { Text(tr(lang, "عمودی", "Portrait")) }
                            )
                            FilterChip(
                                selected = orientation == PdfOrientation.LANDSCAPE,
                                onClick = { orientation = PdfOrientation.LANDSCAPE },
                                label = { Text(tr(lang, "افقی", "Landscape")) }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("${tr(lang, "حاشیه:", "Margin:")} ${marginDp.roundToInt()} pt")
                    Slider(value = marginDp, onValueChange = { marginDp = it }, valueRange = 0f..56f)
                    Text("${tr(lang, "کیفیت تصویر:", "Image Quality:")} $quality%")
                    Slider(value = quality.toFloat(), onValueChange = { quality = it.roundToInt() }, valueRange = 45f..100f)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(tr(lang, "پر کردن کامل کادر (Fill)", "Fill Page Frame"))
                        Switch(checked = fitFill, onCheckedChange = { fitFill = it })
                    }
                }
            }

            item {
                PrimaryStudioButton(
                    text = tr(lang, "ساخت و ذخیره PDF", "Build & Save PDF"),
                    icon = Icons.Filled.Save,
                    enabled = !OperationManager.isBusy(),
                    testTag = "img2pdf_build_button",
                    onClick = {
                        scope.launch {
                            val opId = OperationManager.start("تبدیل عکس به PDF", "Images to PDF", coroutineContext[Job])
                            opState = OperationState.Processing(0f, tr(lang, "در حال ساخت PDF...", "Generating PDF..."))
                            try {
                                val out = engine.imagesToPdf(
                                    imageUris = pickedImages.map { it.first },
                                    pageSize = pageSize,
                                    orientation = orientation,
                                    marginDp = marginDp,
                                    fitFill = fitFill,
                                    jpegQuality = quality,
                                    baseName = "images_${pickedImages.size}"
                                ) { p ->
                                    OperationManager.updateProgress(opId, p)
                                    opState = OperationState.Processing(p, tr(lang, "در حال افزودن تصاویر...", "Embedding images..."))
                                }
                                historyRepository.recordSuccess(
                                    ToolCategory.PDF.id, "تبدیل عکس به PDF", "Images to PDF",
                                    "${pickedImages.size} images", out.fileName, out.displayPath, out.uri.toString(), out.mimeType, out.sizeBytes
                                )
                                opState = OperationState.Success(out, out.displayPath)
                            } catch (t: Throwable) {
                                opState = OperationState.Error(t.toAppError())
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
                is OperationState.Processing -> ProcessingProgressCard(st.progress, st.status(lang)) { OperationManager.cancelCurrent() }
                is OperationState.Success -> OutputResultCard(tr(lang, "فایل PDF ساخته شد", "PDF Created"), st.outputPath, { onOpenSaved(st.data) }, { onShareSaved(st.data) })
                is OperationState.Error -> ErrorBannerCard(st.error.message(lang)) { opState = OperationState.Idle }
                else -> Unit
            }
        }
    }
}

@Composable
private fun PdfToTxtScreen(
    engine: PdfEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    onOpenSaved: (SavedOutput) -> Unit,
    onShareSaved: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tempFile by remember { mutableStateOf<File?>(null) }
    var baseName by remember { mutableStateOf("") }
    var useAiOcr by remember { mutableStateOf(true) }
    var extractedText by remember { mutableStateOf("") }
    var opState by remember { mutableStateOf<OperationState<SavedOutput?>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            opState = OperationState.Idle
            extractedText = ""
            scope.launch {
                try {
                    baseName = storage.readInputMeta(uri).displayName.substringBeforeLast('.')
                    tempFile = storage.copyUriToTempFile(uri, "p2txt_", "pdf")
                } catch (t: Throwable) {
                    opState = OperationState.Error(t.toAppError())
                }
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
                onClick = { picker.launch(arrayOf("application/pdf")) },
                modifier = Modifier.fillMaxWidth().testTag("pdf_to_txt_pick_button")
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (baseName.isBlank()) tr(lang, "انتخاب فایل PDF", "Select PDF File") else "$baseName.pdf")
            }
        }

        if (tempFile != null) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(tr(lang, "استفاده از OCR هوش مصنوعی برای صفحات بدون متن", "Use Gemini AI OCR for scanned pages"), modifier = Modifier.weight(1f))
                        Switch(checked = useAiOcr, onCheckedChange = { useAiOcr = it })
                    }
                }
            }

            item {
                PrimaryStudioButton(
                    text = tr(lang, "استخراج متن و ذخیره فایل TXT", "Extract Text & Save TXT"),
                    icon = Icons.Filled.TextSnippet,
                    enabled = !OperationManager.isBusy(),
                    testTag = "pdf_to_txt_run_button",
                    onClick = {
                        val src = tempFile ?: return@PrimaryStudioButton
                        scope.launch {
                            val opId = OperationManager.start("تبدیل PDF به TXT", "PDF to TXT", coroutineContext[Job])
                            opState = OperationState.Processing(0f, tr(lang, "در حال استخراج متن صفحات...", "Extracting text..."))
                            try {
                                val (txt, saved) = engine.extractPdfToText(src, baseName, useAiOcr, lang, saveToFile = true) { p ->
                                    OperationManager.updateProgress(opId, p)
                                    opState = OperationState.Processing(p, tr(lang, "در حال خواندن صفحات...", "Reading pages..."))
                                }
                                extractedText = txt
                                if (saved != null) {
                                    historyRepository.recordSuccess(
                                        ToolCategory.PDF.id, "PDF به TXT", "PDF to TXT",
                                        "$baseName.pdf", saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes
                                    )
                                }
                                opState = OperationState.Success(saved, saved?.displayPath.orEmpty())
                            } catch (t: Throwable) {
                                opState = OperationState.Error(t.toAppError())
                            } finally {
                                OperationManager.finish(opId)
                            }
                        }
                    }
                )
            }
        }

        if (extractedText.isNotBlank()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(tr(lang, "متن استخراج‌شده", "Extracted Text"), style = MaterialTheme.typography.titleMedium)
                        OutlinedButton(onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("NineToolsPDFText", extractedText))
                            Toast.makeText(context, tr(lang, "کپی شد", "Copied"), Toast.LENGTH_SHORT).show()
                        }) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr(lang, "کپی", "Copy"))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(extractedText.take(4500), style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        item {
            when (val st = opState) {
                is OperationState.Processing -> ProcessingProgressCard(st.progress, st.status(lang)) { OperationManager.cancelCurrent() }
                is OperationState.Success -> st.data?.let {
                    OutputResultCard(tr(lang, "فایل TXT ذخیره شد", "TXT File Saved"), st.outputPath, { onOpenSaved(it) }, { onShareSaved(it) })
                }
                is OperationState.Error -> ErrorBannerCard(st.error.message(lang)) { opState = OperationState.Idle }
                else -> Unit
            }
        }
    }
}
