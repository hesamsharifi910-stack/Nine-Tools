package com.nine.tools.feature.pdf

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.Compress
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Merge
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Save
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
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
import com.nine.tools.core.ui.components.OutputResultCard
import com.nine.tools.core.ui.components.PrimaryStudioButton
import com.nine.tools.core.ui.components.ProcessingProgressCard
import com.nine.tools.core.ui.theme.JetBrainsMonoFontFamily
import com.nine.tools.core.ui.theme.NinePalette
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

@Composable
fun PdfMergeScreen(
    engine: PdfEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    onOpenSaved: (SavedOutput) -> Unit,
    onShareSaved: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    val files = remember { mutableStateListOf<Pair<File, String>>() }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        scope.launch {
            uris.forEach { uri ->
                val meta = storage.readInputMeta(uri)
                val tmp = storage.copyUriToTempFile(uri, "merge_", "pdf")
                files.add(tmp to meta.displayName)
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
                modifier = Modifier.fillMaxWidth().testTag("pdf_merge_pick_button")
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "انتخاب چند فایل PDF", "Add PDF Files"))
            }
        }

        if (files.isNotEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(tr(lang, "لیست فایل‌ها (${files.size})", "PDF List (${files.size})"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    files.forEachIndexed { idx, (_, name) ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Text("${idx + 1}. $name", style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            IconButton(
                                onClick = { if (idx > 0) { val x = files.removeAt(idx); files.add(idx - 1, x) } },
                                enabled = idx > 0
                            ) { Icon(Icons.Filled.ArrowUpward, contentDescription = tr(lang, "بالا", "Up"), modifier = Modifier.size(18.dp)) }
                            IconButton(
                                onClick = { if (idx < files.lastIndex) { val x = files.removeAt(idx); files.add(idx + 1, x) } },
                                enabled = idx < files.lastIndex
                            ) { Icon(Icons.Filled.ArrowDownward, contentDescription = tr(lang, "پایین", "Down"), modifier = Modifier.size(18.dp)) }
                            IconButton(onClick = { files.removeAt(idx) }) {
                                Icon(Icons.Filled.Delete, contentDescription = tr(lang, "حذف", "Delete"), modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            item {
                PrimaryStudioButton(
                    text = tr(lang, "ادغام فایل‌های PDF", "Merge PDFs"),
                    icon = Icons.Filled.Merge,
                    enabled = files.size >= 2 && !OperationManager.isBusy(),
                    testTag = "pdf_merge_run_button",
                    onClick = {
                        scope.launch {
                            val opId = OperationManager.start("ادغام PDF", "Merge PDFs", coroutineContext[Job])
                            opState = OperationState.Processing(0f, tr(lang, "در حال ادغام...", "Merging PDFs..."))
                            try {
                                val out = engine.mergePdfs(files.map { it.first }, "merged_${files.size}") { p ->
                                    OperationManager.updateProgress(opId, p)
                                    opState = OperationState.Processing(p, tr(lang, "در حال ادغام...", "Merging..."))
                                }
                                historyRepository.recordSuccess(
                                    ToolCategory.PDF.id, "ادغام PDF", "Merge PDFs",
                                    "${files.size} PDFs", out.fileName, out.displayPath, out.uri.toString(), out.mimeType, out.sizeBytes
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
                is OperationState.Success -> OutputResultCard(tr(lang, "فایل ادغام‌شده ذخیره شد", "Merged PDF Saved"), st.outputPath, { onOpenSaved(st.data) }, { onShareSaved(st.data) })
                is OperationState.Error -> ErrorBannerCard(st.error.message(lang)) { opState = OperationState.Idle }
                else -> Unit
            }
        }
    }
}

@Composable
fun PdfSplitScreen(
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
    var rangeInput by remember { mutableStateOf("1-1") }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    baseName = storage.readInputMeta(uri).displayName.substringBeforeLast('.')
                    val tmp = storage.copyUriToTempFile(uri, "split_", "pdf")
                    val info = engine.inspectPdf(tmp)
                    tempFile = tmp
                    docInfo = info
                    rangeInput = "1-${info.pageCount}"
                    opState = OperationState.Idle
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
                modifier = Modifier.fillMaxWidth().testTag("pdf_split_pick_button")
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (baseName.isBlank()) tr(lang, "انتخاب فایل PDF", "Select PDF File") else "$baseName.pdf")
            }
        }

        docInfo?.let { info ->
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("${tr(lang, "کل صفحات:", "Total pages:")} ${info.pageCount}", style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = rangeInput,
                        onValueChange = { rangeInput = it },
                        label = { Text(tr(lang, "صفحات (مثلاً 1-3, 5, 7)", "Pages (e.g. 1-3, 5, 7)")) },
                        modifier = Modifier.fillMaxWidth().testTag("pdf_split_range_input")
                    )
                }
            }
            item {
                PrimaryStudioButton(
                    text = tr(lang, "استخراج و ذخیره صفحات", "Extract Selected Pages"),
                    icon = Icons.Filled.ContentCut,
                    enabled = !OperationManager.isBusy(),
                    testTag = "pdf_split_run_button",
                    onClick = {
                        val src = tempFile ?: return@PrimaryStudioButton
                        val indices = parsePageRanges(rangeInput, info.pageCount)
                        if (indices.isEmpty()) return@PrimaryStudioButton
                        scope.launch {
                            val opId = OperationManager.start("تقسیم PDF", "Split PDF", coroutineContext[Job])
                            opState = OperationState.Processing(0f, tr(lang, "در حال استخراج صفحات...", "Extracting pages..."))
                            try {
                                val out = engine.splitPdf(src, indices, "${baseName}_split") { p ->
                                    OperationManager.updateProgress(opId, p)
                                    opState = OperationState.Processing(p, tr(lang, "در حال ذخیره...", "Saving..."))
                                }
                                historyRepository.recordSuccess(
                                    ToolCategory.PDF.id, "تقسیم PDF", "Split PDF",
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
                is OperationState.Success -> OutputResultCard(tr(lang, "صفحات استخراج شدند", "Pages Extracted"), st.outputPath, { onOpenSaved(st.data) }, { onShareSaved(st.data) })
                is OperationState.Error -> ErrorBannerCard(st.error.message(lang)) { opState = OperationState.Idle }
                else -> Unit
            }
        }
    }
}

@Composable
fun PdfCompressScreen(
    engine: PdfEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    onOpenSaved: (SavedOutput) -> Unit,
    onShareSaved: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var tempFile by remember { mutableStateOf<File?>(null) }
    var baseName by remember { mutableStateOf("") }
    var origSize by remember { mutableStateOf(0L) }
    var quality by remember { mutableIntStateOf(65) }
    var rasterizeAll by remember { mutableStateOf(false) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val meta = storage.readInputMeta(uri)
                baseName = meta.displayName.substringBeforeLast('.')
                val tmp = storage.copyUriToTempFile(uri, "comp_", "pdf")
                tempFile = tmp
                origSize = tmp.length()
                opState = OperationState.Idle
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
                modifier = Modifier.fillMaxWidth().testTag("pdf_compress_pick_button")
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (baseName.isBlank()) tr(lang, "انتخاب فایل PDF", "Select PDF File") else "$baseName.pdf (${FormatUtils.formatFileSize(origSize)})")
            }
        }

        if (tempFile != null) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text("${tr(lang, "کیفیت فشرده‌سازی:", "Compression Quality:")} $quality%")
                    Slider(value = quality.toFloat(), onValueChange = { quality = it.roundToInt() }, valueRange = 30f..90f)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(tr(lang, "حالت فشرده‌سازی حداکثری (Raster)", "Strong Compression Mode (Rasterize Pages)"))
                            Text(
                                tr(lang, "برای PDFهای اسکن‌شده بسیار سنگین؛ متن قابل انتخاب به تصویر تبدیل می‌شود.", "Best for heavy scanned PDFs; converts selectable text to compressed pages."),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = rasterizeAll, onCheckedChange = { rasterizeAll = it })
                    }
                }
            }
            item {
                PrimaryStudioButton(
                    text = tr(lang, "فشرده‌سازی و ذخیره PDF", "Compress & Save PDF"),
                    icon = Icons.Filled.Compress,
                    enabled = !OperationManager.isBusy(),
                    testTag = "pdf_compress_run_button",
                    onClick = {
                        val src = tempFile ?: return@PrimaryStudioButton
                        scope.launch {
                            val opId = OperationManager.start("فشرده‌سازی PDF", "Compress PDF", coroutineContext[Job])
                            opState = OperationState.Processing(0f, tr(lang, "در حال فشرده‌سازی...", "Compressing PDF..."))
                            try {
                                val out = engine.compressPdf(src, quality, rasterizeAll, baseName) { p ->
                                    OperationManager.updateProgress(opId, p)
                                    opState = OperationState.Processing(p, tr(lang, "در حال بهینه‌سازی...", "Optimizing..."))
                                }
                                historyRepository.recordSuccess(
                                    ToolCategory.PDF.id, "فشرده‌سازی PDF", "Compress PDF",
                                    "$baseName.pdf", out.fileName, out.displayPath, out.uri.toString(), out.mimeType, out.sizeBytes,
                                    detailMessage = "${FormatUtils.formatFileSize(origSize)} -> ${FormatUtils.formatFileSize(out.sizeBytes)}"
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
                is OperationState.Success -> OutputResultCard(
                    "${tr(lang, "فشرده شد:", "Compressed:")} ${FormatUtils.formatFileSize(origSize)} -> ${FormatUtils.formatFileSize(st.data.sizeBytes)}",
                    st.outputPath,
                    { onOpenSaved(st.data) },
                    { onShareSaved(st.data) }
                )
                is OperationState.Error -> ErrorBannerCard(st.error.message(lang)) { opState = OperationState.Idle }
                else -> Unit
            }
        }
    }
}

@Composable
fun PdfLockUnlockScreen(
    engine: PdfEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    onOpenSaved: (SavedOutput) -> Unit,
    onShareSaved: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var tempFile by remember { mutableStateOf<File?>(null) }
    var baseName by remember { mutableStateOf("") }
    var lockMode by remember { mutableStateOf(true) }
    var password by remember { mutableStateOf("") }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                baseName = storage.readInputMeta(uri).displayName.substringBeforeLast('.')
                tempFile = storage.copyUriToTempFile(uri, "sec_", "pdf")
                opState = OperationState.Idle
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = lockMode,
                    onClick = { lockMode = true },
                    label = { Text(tr(lang, "قفل کردن (رمزگذاری)", "Lock PDF")) },
                    leadingIcon = { Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
                FilterChip(
                    selected = !lockMode,
                    onClick = { lockMode = false },
                    label = { Text(tr(lang, "بازگشایی با رمز کاربر", "Unlock PDF")) },
                    leadingIcon = { Icon(Icons.Filled.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp)) }
                )
            }
        }
        item {
            OutlinedButton(
                onClick = { picker.launch(arrayOf("application/pdf")) },
                modifier = Modifier.fillMaxWidth().testTag("pdf_lock_pick_button")
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (baseName.isBlank()) tr(lang, "انتخاب فایل PDF", "Select PDF File") else "$baseName.pdf")
            }
        }

        if (tempFile != null) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        label = { Text(tr(lang, "رمز عبور", "Password")) },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("pdf_password_input")
                    )
                    if (!lockMode) {
                        Spacer(Modifier.height(6.dp))
                        Text(
                            tr(lang, "بازگشایی فقط با وارد کردن رمز صحیح فایل و در صورت مجاز بودن امکان‌پذیر است.", "Unlocking requires the valid PDF password provided by the owner."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            item {
                PrimaryStudioButton(
                    text = if (lockMode) tr(lang, "رمزگذاری و ذخیره PDF", "Encrypt & Save PDF") else tr(lang, "حذف رمز و ذخیره PDF", "Unlock & Save PDF"),
                    icon = if (lockMode) Icons.Filled.Lock else Icons.Filled.LockOpen,
                    enabled = password.isNotBlank() && !OperationManager.isBusy(),
                    testTag = "pdf_lock_run_button",
                    onClick = {
                        val src = tempFile ?: return@PrimaryStudioButton
                        scope.launch {
                            val opId = OperationManager.start("امنیت PDF", "PDF Security", coroutineContext[Job])
                            opState = OperationState.Processing(0.4f, tr(lang, "در حال پردازش امنیتی...", "Applying security..."))
                            try {
                                val out = if (lockMode) engine.lockPdfWithPassword(src, password, password, baseName)
                                else engine.unlockPdfWithPassword(src, password, baseName)
                                historyRepository.recordSuccess(
                                    ToolCategory.PDF.id,
                                    if (lockMode) "قفل PDF" else "بازگشایی PDF",
                                    if (lockMode) "Lock PDF" else "Unlock PDF",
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
                is OperationState.Success -> OutputResultCard(tr(lang, "عملیات انجام شد", "Completed"), st.outputPath, { onOpenSaved(st.data) }, { onShareSaved(st.data) })
                is OperationState.Error -> ErrorBannerCard(st.error.message(lang)) { opState = OperationState.Idle }
                else -> Unit
            }
        }
    }
}

@Composable
fun PdfExtractImagesScreen(
    engine: PdfEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    onOpenSaved: (SavedOutput) -> Unit,
    onShareSaved: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var tempFile by remember { mutableStateOf<File?>(null) }
    var baseName by remember { mutableStateOf("") }
    var renderPagesMode by remember { mutableStateOf(true) }
    var asPng by remember { mutableStateOf(false) }
    var opState by remember { mutableStateOf<OperationState<List<SavedOutput>>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                baseName = storage.readInputMeta(uri).displayName.substringBeforeLast('.')
                tempFile = storage.copyUriToTempFile(uri, "pimg_", "pdf")
                opState = OperationState.Idle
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
                modifier = Modifier.fillMaxWidth().testTag("pdf_img_pick_button")
            ) {
                Icon(Icons.Filled.PictureAsPdf, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (baseName.isBlank()) tr(lang, "انتخاب فایل PDF", "Select PDF File") else "$baseName.pdf")
            }
        }

        if (tempFile != null) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = renderPagesMode,
                            onClick = { renderPagesMode = true },
                            label = { Text(tr(lang, "تبدیل صفحات به عکس", "Render Pages")) }
                        )
                        FilterChip(
                            selected = !renderPagesMode,
                            onClick = { renderPagesMode = false },
                            label = { Text(tr(lang, "استخراج تصاویر داخل PDF", "Extract Embedded Images")) }
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = !asPng, onClick = { asPng = false }, label = { Text("JPG") })
                        FilterChip(selected = asPng, onClick = { asPng = true }, label = { Text("PNG") })
                    }
                }
            }
            item {
                PrimaryStudioButton(
                    text = tr(lang, "اجرا و ذخیره در پوشه خروجی", "Export Images"),
                    icon = Icons.Filled.Image,
                    enabled = !OperationManager.isBusy(),
                    testTag = "pdf_img_run_button",
                    onClick = {
                        val src = tempFile ?: return@PrimaryStudioButton
                        scope.launch {
                            val opId = OperationManager.start("استخراج تصویر PDF", "PDF Images", coroutineContext[Job])
                            opState = OperationState.Processing(0f, tr(lang, "در حال استخراج...", "Exporting images..."))
                            try {
                                val list = if (renderPagesMode) {
                                    engine.renderPdfPagesToImages(src, asPng, baseName) { p ->
                                        OperationManager.updateProgress(opId, p)
                                        opState = OperationState.Processing(p, tr(lang, "در حال تبدیل صفحات...", "Rendering pages..."))
                                    }
                                } else {
                                    engine.extractEmbeddedImages(src, asPng, baseName) { p ->
                                        OperationManager.updateProgress(opId, p)
                                        opState = OperationState.Processing(p, tr(lang, "در حال استخراج تصاویر...", "Extracting images..."))
                                    }
                                }
                                list.firstOrNull()?.let { first ->
                                    historyRepository.recordSuccess(
                                        ToolCategory.PDF.id, "تصاویر PDF", "PDF Images",
                                        "$baseName.pdf", "${list.size} files", first.displayPath, first.uri.toString(), first.mimeType,
                                        list.sumOf { it.sizeBytes }
                                    )
                                }
                                opState = OperationState.Success(list, list.firstOrNull()?.displayPath ?: "No embedded images found")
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
                is OperationState.Success -> {
                    val first = st.data.firstOrNull()
                    OutputResultCard(
                        tr(lang, "${st.data.size} تصویر ذخیره شد", "${st.data.size} image(s) saved"),
                        st.outputPath,
                        first?.let { { onOpenSaved(it) } },
                        first?.let { { onShareSaved(it) } }
                    )
                }
                is OperationState.Error -> ErrorBannerCard(st.error.message(lang)) { opState = OperationState.Idle }
                else -> Unit
            }
        }
    }
}

@Composable
fun PdfMetadataScreen(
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
    var title by remember { mutableStateOf("") }
    var author by remember { mutableStateOf("") }
    var subject by remember { mutableStateOf("") }
    var keywords by remember { mutableStateOf("") }
    var creator by remember { mutableStateOf("") }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                try {
                    baseName = storage.readInputMeta(uri).displayName.substringBeforeLast('.')
                    val tmp = storage.copyUriToTempFile(uri, "meta_", "pdf")
                    val info = engine.inspectPdf(tmp)
                    tempFile = tmp
                    docInfo = info
                    title = info.title
                    author = info.author
                    subject = info.subject
                    keywords = info.keywords
                    creator = info.creator
                    opState = OperationState.Idle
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
                modifier = Modifier.fillMaxWidth().testTag("pdf_meta_pick_button")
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
                        "${tr(lang, "صفحات:", "Pages:")} ${info.pageCount} • ${FormatUtils.formatFileSize(info.fileSizeBytes)} • ${if (info.isEncrypted) "Encrypted" else "Open"}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = NinePalette.CyanAccent
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = author, onValueChange = { author = it }, label = { Text("Author") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("Subject") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = keywords, onValueChange = { keywords = it }, label = { Text("Keywords") }, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = creator, onValueChange = { creator = it }, label = { Text("Creator") }, modifier = Modifier.fillMaxWidth())
                }
            }
            item {
                PrimaryStudioButton(
                    text = tr(lang, "ذخیره متادیتا در PDF جدید", "Save Updated Metadata PDF"),
                    icon = Icons.Filled.Save,
                    enabled = !OperationManager.isBusy(),
                    testTag = "pdf_meta_save_button",
                    onClick = {
                        val src = tempFile ?: return@PrimaryStudioButton
                        scope.launch {
                            val opId = OperationManager.start("متادیتای PDF", "PDF Metadata", coroutineContext[Job])
                            opState = OperationState.Processing(0.5f, tr(lang, "در حال ذخیره متادیتا...", "Saving metadata..."))
                            try {
                                val out = engine.updatePdfMetadata(src, title, author, subject, keywords, creator, baseName)
                                historyRepository.recordSuccess(
                                    ToolCategory.PDF.id, "متادیتای PDF", "PDF Metadata",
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
                is OperationState.Success -> OutputResultCard(tr(lang, "متادیتای PDF ذخیره شد", "Metadata Saved"), st.outputPath, { onOpenSaved(st.data) }, { onShareSaved(st.data) })
                is OperationState.Error -> ErrorBannerCard(st.error.message(lang)) { opState = OperationState.Idle }
                else -> Unit
            }
        }
    }
}

private fun parsePageRanges(spec: String, maxPages: Int): List<Int> {
    val result = mutableListOf<Int>()
    spec.split(',', '،', ' ').map { it.trim() }.filter { it.isNotEmpty() }.forEach { token ->
        if (token.contains('-')) {
            val parts = token.split('-')
            val start = parts.getOrNull(0)?.toIntOrNull()
            val end = parts.getOrNull(1)?.toIntOrNull()
            if (start != null && end != null) {
                val lo = minOf(start, end).coerceIn(1, maxPages)
                val hi = maxOf(start, end).coerceIn(1, maxPages)
                for (p in lo..hi) result.add(p - 1)
            }
        } else {
            token.toIntOrNull()?.takeIf { it in 1..maxPages }?.let { result.add(it - 1) }
        }
    }
    return result.distinct()
}
