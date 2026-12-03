package com.nine.tools.feature.apk

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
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
import com.nine.tools.core.storage.StorageCategory
import com.nine.tools.core.storage.toAppError
import com.nine.tools.core.ui.components.ErrorBannerCard
import com.nine.tools.core.ui.components.GlassCard
import com.nine.tools.core.ui.components.OutputResultCard
import com.nine.tools.core.ui.components.PrimaryStudioButton
import com.nine.tools.core.ui.components.ProcessingProgressCard
import com.nine.tools.core.ui.components.ToolCardButton
import com.nine.tools.core.ui.components.ToolPageHeader
import com.nine.tools.core.ui.theme.JetBrainsMonoFontFamily
import com.nine.tools.core.ui.theme.NinePalette
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

enum class ApkToolRoute(
    val titleFa: String,
    val titleEn: String,
    val icon: ImageVector
) {
    EXTRACT_APKS("استخراج APKS", "Extract APKS", Icons.Filled.FolderZip),
    EXTRACT_XAPK("استخراج XAPK", "Extract XAPK", Icons.Filled.Archive),
    SECURITY("بررسی امنیت", "Security Scan", Icons.Filled.Security),
    INSTALLED("استخراج برنامه", "App Extractor", Icons.Filled.Android)
}

@Composable
fun ApkFeatureRoot(
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current
    val engine = remember(context) { ApkEngine(context) }
    var activeTool by remember { mutableStateOf<ApkToolRoute?>(null) }

    BackHandler(enabled = activeTool != null) {
        activeTool = null
    }

    val openSaved: (SavedOutput) -> Unit = { out ->
        storage.openUriIntent(out.uri.toString(), out.mimeType)?.let { runCatching { context.startActivity(it) } }
    }
    val shareSaved: (SavedOutput) -> Unit = { out ->
        storage.shareUriIntent(out.uri.toString(), out.mimeType, out.fileName)?.let { runCatching { context.startActivity(it) } }
    }

    if (activeTool == null) {
        BoxWithConstraints(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                item {
                    ToolPageHeader(
                        title = tr(lang, "ابزارهای APK", "APK Tools")
                    )
                }
                items(ApkToolRoute.entries.size) { idx ->
                    val tool = ApkToolRoute.entries[idx]
                    ToolCardButton(
                        title = tr(lang, tool.titleFa, tool.titleEn),
                        icon = tool.icon,
                        accent = NinePalette.AmberAccent,
                        testTag = "apk_tool_${tool.name.lowercase()}",
                        onClick = { activeTool = tool }
                    )
                }
                item { Spacer(Modifier.height(14.dp)) }
            }
        }
    } else {
        Column(modifier = modifier.fillMaxSize()) {
            ToolPageHeader(
                title = tr(lang, activeTool!!.titleFa, activeTool!!.titleEn),
                onBack = { activeTool = null }
            )
            when (activeTool!!) {
                ApkToolRoute.EXTRACT_APKS -> BundleExtractorScreen(false, engine, storage, historyRepository)
                ApkToolRoute.EXTRACT_XAPK -> BundleExtractorScreen(true, engine, storage, historyRepository)
                ApkToolRoute.SECURITY -> ApkSecurityInspectorScreen(engine, storage, historyRepository, openSaved, shareSaved)
                ApkToolRoute.INSTALLED -> InstalledAppsExtractorScreen(engine, storage, historyRepository, shareSaved)
            }
        }
    }
}

@Composable
private fun BundleExtractorScreen(
    isXapk: Boolean,
    engine: ApkEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository
) {
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("") }
    var tempFile by remember { mutableStateOf<File?>(null) }
    var analysis by remember { mutableStateOf<ArchiveBundleAnalysis?>(null) }
    var opState by remember { mutableStateOf<OperationState<String>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selectedUri = uri
            val meta = storage.readInputMeta(uri)
            fileName = meta.displayName
            opState = OperationState.Idle
            scope.launch {
                try {
                    val tmp = storage.copyUriToTempFile(uri, "bundle_", if (isXapk) "xapk" else "apks")
                    tempFile = tmp
                    analysis = engine.inspectArchiveBundle(tmp, isXapk)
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
                onClick = { picker.launch(arrayOf("*/*")) },
                modifier = Modifier.fillMaxWidth().testTag("pick_bundle_${if (isXapk) "xapk" else "apks"}")
            ) {
                Icon(Icons.Filled.FolderZip, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (isXapk) tr(lang, "انتخاب فایل XAPK", "Select XAPK File") else tr(lang, "انتخاب فایل APKS", "Select APKS File"))
            }
        }

        analysis?.let { info ->
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "${info.bundleType} • $fileName",
                        style = MaterialTheme.typography.titleMedium,
                        color = NinePalette.AmberAccent
                    )
                    if (info.packageName.isNotBlank()) {
                        Text("${info.appName} (${info.packageName}) v${info.versionName}", style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = buildString {
                            append("Base APK (${info.baseApkEntries.size}): ${info.baseApkEntries.joinToString().ifBlank { "—" }}\n")
                            append("Split APKs (${info.splitApkEntries.size}): ${info.splitApkEntries.take(6).joinToString().ifBlank { "—" }}\n")
                            if (isXapk) append("OBB / Data (${info.obbEntries.size}): ${info.obbEntries.joinToString().ifBlank { "—" }}\n")
                            append("Other files: ${info.otherEntries.size} • Total: ${FormatUtils.formatFileSize(info.totalUncompressedBytes)}")
                        },
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (info.splitApkEntries.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = tr(
                                lang,
                                "توجه فنی: بسته‌های شامل چند Split APK به‌صورت مجموعه چندقسمتی استخراج می‌شوند و تبدیل همه آن‌ها به یک APK مستقل Universal همیشه ممکن نیست.",
                                "Technical note: Split APK bundles are extracted preserving multi-APK/OBB structure; merging arbitrary splits into a single universal APK is not guaranteed."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = NinePalette.CyanAccent
                        )
                    }
                }
            }

            item {
                PrimaryStudioButton(
                    text = tr(lang, "استخراج کامل محتویات در پوشه Nine Tools", "Extract Bundle Contents"),
                    icon = Icons.Filled.Download,
                    enabled = tempFile != null && opState !is OperationState.Processing,
                    testTag = "extract_bundle_button"
                ) {
                    val file = tempFile ?: return@PrimaryStudioButton
                    scope.launch {
                        val opId = OperationManager.start("استخراج بسته", "Extracting Bundle")
                        opState = OperationState.Processing(0.1f, "در حال استخراج فایل‌ها...", "Extracting entries...")
                        try {
                            val subfolder = if (isXapk) "xapk_extracted" else "apks_extracted"
                            val outDir = storage.createAppOutputDirectory(
                                StorageCategory.APK, subfolder, fileName.substringBeforeLast('.')
                            )
                            val files = engine.extractZipBundle(file, outDir) { p ->
                                opState = OperationState.Processing(p, "استخراج ${(p * 100).roundToInt()}%...", "Extracting ${(p * 100).roundToInt()}%...")
                            }
                            historyRepository.recordSuccess(
                                ToolCategory.APK.id,
                                if (isXapk) "استخراج XAPK" else "استخراج APKS",
                                if (isXapk) "XAPK Extractor" else "APKS Extractor",
                                fileName, outDir.name, outDir.absolutePath, "", "inode/directory",
                                files.sumOf { it.length() },
                                "${files.size} extracted files"
                            )
                            opState = OperationState.Success(
                                data = outDir.absolutePath,
                                outputPath = outDir.absolutePath,
                                messageFa = "${files.size} فایل با حفظ ساختار استخراج شد",
                                messageEn = "${files.size} files extracted preserving structure"
                            )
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
                is OperationState.Success -> OutputResultCard(st.message(lang), st.outputPath)
                is OperationState.Error -> ErrorBannerCard(st.error.message(lang)) { opState = OperationState.Idle }
                OperationState.Idle -> Unit
            }
        }
    }
}

@Composable
private fun ApkSecurityInspectorScreen(
    engine: ApkEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    onOpenOutput: (SavedOutput) -> Unit,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var fileName by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<ApkSecurityReport?>(null) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            fileName = storage.readInputMeta(uri).displayName
            opState = OperationState.Processing(0.3f, "در حال تحلیل استاتیک APK...", "Running static APK inspection...")
            scope.launch {
                val temp = storage.copyUriToTempFile(uri, "sec_", "apk")
                try {
                    report = engine.inspectApkSecurity(temp)
                    opState = OperationState.Idle
                } catch (t: Throwable) {
                    opState = OperationState.Error(t.toAppError())
                } finally {
                    temp.delete()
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
                onClick = { picker.launch(arrayOf("application/vnd.android.package-archive", "*/*")) },
                modifier = Modifier.fillMaxWidth().testTag("pick_apk_security")
            ) {
                Icon(Icons.Filled.Security, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "انتخاب فایل APK برای بررسی امنیت", "Select APK File to Inspect"))
            }
        }

        report?.let { r ->
            val riskColor = when (r.riskLevel) {
                "HIGH" -> NinePalette.RoseError
                "MEDIUM" -> NinePalette.AmberAccent
                else -> NinePalette.EmeraldAccent
            }
            item {
                GlassCard(modifier = Modifier.fillMaxWidth(), borderColor = riskColor.copy(alpha = 0.65f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(r.appLabel, style = MaterialTheme.typography.titleLarge)
                            Text("${r.packageName} • v${r.versionName} (${r.versionCode})", fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.bodySmall)
                        }
                        Surface(shape = RoundedCornerShape(50), color = riskColor.copy(alpha = 0.2f), border = BorderStroke(1.dp, riskColor)) {
                            Text(
                                text = "RISK: ${r.riskLevel}",
                                style = MaterialTheme.typography.labelLarge,
                                color = riskColor,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Min SDK: ${r.minSdk} | Target SDK: ${r.targetSdk} | Size: ${FormatUtils.formatFileSize(r.fileSizeBytes)}\nDEX files: ${r.dexCount} | ABIs: ${r.nativeAbis.joinToString().ifBlank { "Pure Java/Kotlin" }}\nDebuggable: ${r.isDebuggable} | Signed: ${r.signatureValid}\nFile SHA-256:\n${r.sha256}\nCert Subject: ${r.certSubject}\nCert SHA-256: ${r.certSha256}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (r.flags.isNotEmpty()) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(tr(lang, "یافته‌ها و دلایل هشدار", "Heuristic Security Flags"), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(6.dp))
                        r.flags.forEach { f ->
                            Row(modifier = Modifier.padding(vertical = 4.dp), verticalAlignment = Alignment.Top) {
                                Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = if (f.severity == "HIGH") NinePalette.RoseError else NinePalette.AmberAccent, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Column {
                                    Text("[${f.severity}] ${tr(lang, f.titleFa, f.titleEn)}", style = MaterialTheme.typography.titleMedium)
                                    Text(tr(lang, f.reasonFa, f.reasonEn), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }

            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(tr(lang, "دسترسی‌های درخواستی (${r.permissions.size}) — حساس: ${r.dangerousPermissions.size}", "Requested Permissions (${r.permissions.size}) — Sensitive: ${r.dangerousPermissions.size}"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = r.permissions.joinToString("\n").ifBlank { tr(lang, "بدون دسترسی", "None") },
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = tr(
                            lang,
                            "توضیح مهم: این بررسی بر پایه تحلیل استاتیک محلی انجام می‌شود و نمی‌تواند تمام بدافزارها یا رفتارهای پویا را به‌صورت قطعی تشخیص دهد.",
                            "Disclaimer: Static local analysis inspects Manifest, permissions, and certificates only and cannot guarantee detection of all malware."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = NinePalette.CyanAccent
                    )
                }
            }

            item {
                PrimaryStudioButton(
                    text = tr(lang, "ذخیره گزارش امنیتی (TXT)", "Save Security Report (TXT)"),
                    icon = Icons.Filled.Save,
                    testTag = "save_apk_report_button"
                ) {
                    scope.launch {
                        val textReport = buildString {
                            appendLine("=== Nine Tools APK Security Report ===")
                            appendLine("File: $fileName")
                            appendLine("App: ${r.appLabel} (${r.packageName})")
                            appendLine("Version: ${r.versionName} (${r.versionCode})")
                            appendLine("SDK: min=${r.minSdk}, target=${r.targetSdk}")
                            appendLine("Size: ${FormatUtils.formatFileSize(r.fileSizeBytes)}")
                            appendLine("SHA-256: ${r.sha256}")
                            appendLine("Signed: ${r.signatureValid} | Cert: ${r.certSubject}")
                            appendLine("Cert SHA-256: ${r.certSha256}")
                            appendLine("Risk Level: ${r.riskLevel}")
                            appendLine("\nFlags:")
                            r.flags.forEach { appendLine("- [${it.severity}] ${it.titleEn}: ${it.reasonEn}") }
                            appendLine("\nPermissions (${r.permissions.size}):")
                            r.permissions.forEach { appendLine("- $it") }
                        }
                        val saved = storage.saveBytesToNineTools(
                            textReport.toByteArray(), StorageCategory.APK, "security_reports",
                            "${r.packageName}_report", "txt", "text/plain"
                        )
                        historyRepository.recordSuccess(ToolCategory.APK.id, "گزارش امنیت APK", "APK Security Report", fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes)
                        opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "گزارش ذخیره شد", "Report saved")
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
private fun InstalledAppsExtractorScreen(
    engine: ApkEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var apps by remember { mutableStateOf<List<InstalledAppEntry>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }
    var loadingApps by remember { mutableStateOf(true) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    LaunchedEffect(Unit) {
        apps = engine.queryAccessibleInstalledApps()
        loadingApps = false
    }

    val filtered = remember(apps, searchQuery) {
        if (searchQuery.isBlank()) apps else {
            apps.filter {
                it.appName.contains(searchQuery, ignoreCase = true) ||
                    it.packageName.contains(searchQuery, ignoreCase = true)
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                label = { Text(tr(lang, "جستجوی نام برنامه یا پکیج...", "Search app or package...")) },
                modifier = Modifier.fillMaxWidth().testTag("search_installed_apps")
            )
        }

        if (loadingApps) {
            item { ProcessingProgressCard(0.5f, tr(lang, "در حال بارگذاری برنامه‌های قابل دسترس...", "Loading accessible apps...")) }
        }

        when (val st = opState) {
            is OperationState.Processing -> item { ProcessingProgressCard(st.progress, st.status(lang)) }
            is OperationState.Success -> item {
                OutputResultCard(st.message(lang), st.outputPath, onShare = { onShareOutput(st.data) })
            }
            is OperationState.Error -> item { ErrorBannerCard(st.error.message(lang)) { opState = OperationState.Idle } }
            OperationState.Idle -> Unit
        }

        items(filtered, key = { it.packageName }) { app ->
            val iconBmp = remember(app.packageName) { app.icon?.toBitmap(96) }
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (iconBmp != null) {
                        Image(
                            bitmap = iconBmp.asImageBitmap(),
                            contentDescription = app.appName,
                            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(12.dp))
                        )
                    } else {
                        Icon(Icons.Filled.Android, contentDescription = null, modifier = Modifier.size(46.dp), tint = NinePalette.EmeraldAccent)
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(app.appName, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(app.packageName, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = "v${app.versionName} • ${FormatUtils.formatFileSize(app.approxSizeBytes)}${if (app.splitApkPaths.isNotEmpty()) " • +${app.splitApkPaths.size} splits" else ""}",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.bodySmall,
                            color = NinePalette.AmberAccent
                        )
                    }
                    Button(
                        onClick = {
                            scope.launch {
                                val opId = OperationManager.start("استخراج APK", "Extracting APK")
                                opState = OperationState.Processing(0.4f, "در حال استخراج ${app.appName}...", "Extracting ${app.appName}...")
                                try {
                                    val baseFile = File(app.baseApkPath)
                                    val savedBase = storage.saveFileToNineTools(
                                        baseFile, StorageCategory.APK, "extracted_apps",
                                        "${app.appName}_${app.versionName}", "apk", "application/vnd.android.package-archive"
                                    )
                                    var splitsCount = 0
                                    if (app.splitApkPaths.isNotEmpty()) {
                                        val splitDir = storage.createAppOutputDirectory(
                                            StorageCategory.APK, "extracted_apps", "${app.packageName}_splits"
                                        )
                                        app.splitApkPaths.forEach { sp ->
                                            val sf = File(sp)
                                            if (sf.exists()) {
                                                sf.copyTo(File(splitDir, sf.name), overwrite = true)
                                                splitsCount++
                                            }
                                        }
                                    }
                                    historyRepository.recordSuccess(
                                        ToolCategory.APK.id, "استخراج APK برنامه", "Extract App APK",
                                        app.packageName, savedBase.fileName, savedBase.displayPath, savedBase.uri.toString(), savedBase.mimeType, savedBase.sizeBytes
                                    )
                                    opState = OperationState.Success(
                                        savedBase,
                                        savedBase.displayPath,
                                        savedBase.uri.toString(),
                                        "استخراج شد (base.apk${if (splitsCount > 0) " + $splitsCount split" else ""})",
                                        "Extracted base.apk${if (splitsCount > 0) " + $splitsCount splits" else ""}"
                                    )
                                } catch (t: Throwable) {
                                    opState = OperationState.Error(t.toAppError())
                                } finally {
                                    OperationManager.finish(opId)
                                }
                            }
                        }
                    ) {
                        Icon(Icons.Filled.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(tr(lang, "استخراج", "Extract"))
                    }
                }
            }
        }
    }
}

private fun Drawable.toBitmap(sizePx: Int): Bitmap {
    val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
    val c = Canvas(bmp)
    setBounds(0, 0, c.width, c.height)
    draw(c)
    return bmp
}
