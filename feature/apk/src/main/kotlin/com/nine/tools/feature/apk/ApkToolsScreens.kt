package com.nine.tools.feature.apk

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.net.Uri
import android.provider.Settings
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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.FolderZip
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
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
import androidx.core.content.ContextCompat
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
import com.nine.tools.core.ui.components.NineAnimatedSwitch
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
    CONVERT_APKS("تبدیل APKS به APK", "APKS to APK", Icons.Filled.FolderZip),
    CONVERT_XAPK("تبدیل XAPK به APK", "XAPK to APK", Icons.Filled.Archive),
    INSTALL_APKS("نصب APKS", "Install APKS", Icons.Filled.DownloadDone),
    INSTALL_XAPK("نصب XAPK", "Install XAPK", Icons.Filled.InstallMobile),
    SECURITY("بررسی امنیت", "Security Scan", Icons.Filled.Security),
    INSTALLED("استخراج برنامه", "App Extractor", Icons.Filled.Android)
}

@Composable
fun ApkFeatureRoot(
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    onToolActiveChange: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current
    val engine = remember(context) { ApkEngine(context) }
    var activeTool by remember { mutableStateOf<ApkToolRoute?>(null) }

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
        storage.openUriIntent(out.uri.toString(), out.mimeType)?.let { runCatching { context.startActivity(it) } }
    }
    val shareSaved: (SavedOutput) -> Unit = { out ->
        storage.shareUriIntent(out.uri.toString(), out.mimeType, out.fileName)?.let { runCatching { context.startActivity(it) } }
    }

    NineAnimatedSwitch(
        targetState = activeTool,
        modifier = modifier.fillMaxSize(),
        label = "apkToolSwitch"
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
                            title = tr(lang, "ابزارهای APK", "APK Tools")
                        )
                    }
                    items(ApkToolRoute.entries.size, key = { ApkToolRoute.entries[it].name }) { idx ->
                        val tool = ApkToolRoute.entries[idx]
                        ToolCardButton(
                            title = tr(lang, tool.titleFa, tool.titleEn),
                            icon = tool.icon,
                            accent = NinePalette.AmberAccent,
                            testTag = "apk_tool_${tool.name.lowercase()}",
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
                    ApkToolRoute.CONVERT_APKS -> BundleConverterScreen(false, engine, storage, historyRepository, openSaved, shareSaved)
                    ApkToolRoute.CONVERT_XAPK -> BundleConverterScreen(true, engine, storage, historyRepository, openSaved, shareSaved)
                    ApkToolRoute.INSTALL_APKS -> BundleInstallerScreen(false, engine, storage, historyRepository)
                    ApkToolRoute.INSTALL_XAPK -> BundleInstallerScreen(true, engine, storage, historyRepository)
                    ApkToolRoute.SECURITY -> ApkSecurityInspectorScreen(engine, storage, historyRepository, openSaved, shareSaved)
                    ApkToolRoute.INSTALLED -> InstalledAppsExtractorScreen(engine, storage, historyRepository, shareSaved)
                }
            }
        }
    }
}

@Composable
private fun rememberPackageInstallerStatusObserver(
    statusAction: String,
    onResult: (success: Boolean, message: String) -> Unit
) {
    val context = LocalContext.current
    val lang = LocalAppLanguage.current
    DisposableEffect(context, statusAction, lang) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)
                when (status) {
                    PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                        val confirmIntent = intent.getParcelableExtra(Intent.EXTRA_INTENT, Intent::class.java)
                        if (confirmIntent != null) {
                            confirmIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            runCatching { ctx.startActivity(confirmIntent) }
                        }
                    }
                    PackageInstaller.STATUS_SUCCESS -> {
                        onResult(true, tr(lang, "نصب برنامه با موفقیت تکمیل شد.", "App installed successfully."))
                    }
                    PackageInstaller.STATUS_FAILURE_ABORTED -> {
                        onResult(false, tr(lang, "نصب توسط کاربر لغو شد.", "Installation was cancelled."))
                    }
                    else -> {
                        val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE).orEmpty()
                        onResult(
                            false,
                            msg.ifBlank { tr(lang, "نصب بسته با خطا متوقف شد (کد $status).", "Installation failed (status $status).") }
                        )
                    }
                }
            }
        }
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(statusAction),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        onDispose {
            runCatching { context.unregisterReceiver(receiver) }
        }
    }
}

@Composable
private fun BundleConverterScreen(
    isXapk: Boolean,
    engine: ApkEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    onOpenOutput: (SavedOutput) -> Unit,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var fileName by remember { mutableStateOf("") }
    var tempFile by remember { mutableStateOf<File?>(null) }
    var analysis by remember { mutableStateOf<ArchiveBundleAnalysis?>(null) }
    var unmergeableReason by remember { mutableStateOf<String?>(null) }
    var needsInstallPermission by remember { mutableStateOf(false) }
    var installStatusMsg by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val statusAction = remember(context, isXapk) {
        "${context.packageName}.ACTION_APK_CONVERT_INSTALL_${if (isXapk) "XAPK" else "APKS"}"
    }
    rememberPackageInstallerStatusObserver(statusAction) { ok, msg ->
        installStatusMsg = ok to msg
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val meta = storage.readInputMeta(uri)
            fileName = meta.displayName
            opState = OperationState.Idle
            unmergeableReason = null
            needsInstallPermission = false
            installStatusMsg = null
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

    fun launchDirectInstallFallback() {
        val file = tempFile ?: return
        installStatusMsg = null
        needsInstallPermission = false
        if (!engine.canRequestPackageInstalls()) {
            needsInstallPermission = true
            return
        }
        scope.launch {
            val opId = OperationManager.start("نصب مستقیم بسته", "Installing Bundle")
            opState = OperationState.Processing(0.15f, "آماده‌سازی نصب...", "Staging split APKs...")
            try {
                engine.installApkBundleSession(file, isXapk, statusAction) { p ->
                    opState = OperationState.Processing(p, "آماده‌سازی ${(p * 100).roundToInt()}%...", "Preparing ${(p * 100).roundToInt()}%...")
                }
                opState = OperationState.Idle
            } catch (_: UnknownSourcesPermissionRequiredException) {
                needsInstallPermission = true
                opState = OperationState.Idle
            } catch (t: Throwable) {
                opState = OperationState.Error(t.toAppError())
            } finally {
                OperationManager.finish(opId)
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
                            append("Total Size: ${FormatUtils.formatFileSize(info.totalUncompressedBytes)}")
                        },
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            item {
                PrimaryStudioButton(
                    text = tr(lang, "تبدیل به فایل APK استاندارد", "Convert to Standard APK"),
                    icon = Icons.Filled.Download,
                    enabled = tempFile != null && opState !is OperationState.Processing,
                    testTag = "convert_bundle_apk_button"
                ) {
                    val file = tempFile ?: return@PrimaryStudioButton
                    unmergeableReason = null
                    installStatusMsg = null
                    scope.launch {
                        val opId = OperationManager.start("تبدیل به APK", "Converting to APK")
                        val outTemp = storage.createTempWorkFile("merged_", "apk")
                        opState = OperationState.Processing(0.1f, "ادغام Split APKها با AntiSplit...", "Merging split APKs (AntiSplit)...")
                        try {
                            engine.mergeBundleToStandaloneApk(file, isXapk, outTemp) { p ->
                                opState = OperationState.Processing(
                                    p,
                                    if (p < 0.8f) "ادغام و یکپارچه‌سازی ${(p * 100).roundToInt()}%..." else "امضای دیجیتال APK ${(p * 100).roundToInt()}%...",
                                    if (p < 0.8f) "Merging splits ${(p * 100).roundToInt()}%..." else "Signing APK ${(p * 100).roundToInt()}%..."
                                )
                            }
                            val saved = storage.saveFileToNineTools(
                                sourceFile = outTemp,
                                category = StorageCategory.APK,
                                subfolder = "",
                                baseName = fileName.substringBeforeLast('.'),
                                extension = "apk",
                                mimeType = "application/vnd.android.package-archive"
                            )
                            historyRepository.recordSuccess(
                                ToolCategory.APK.id,
                                if (isXapk) "تبدیل XAPK به APK" else "تبدیل APKS به APK",
                                if (isXapk) "XAPK to APK" else "APKS to APK",
                                fileName,
                                saved.fileName,
                                saved.displayPath,
                                saved.uri.toString(),
                                saved.mimeType,
                                saved.sizeBytes,
                                "Signed standalone APK"
                            )
                            opState = OperationState.Success(
                                data = saved,
                                outputPath = saved.displayPath,
                                outputUriString = saved.uri.toString(),
                                messageFa = "APK استاندارد ساخته و در پوشه APK Files ذخیره شد",
                                messageEn = "Standalone APK saved to Nine Tools/APK Files"
                            )
                        } catch (u: UnmergeableBundleException) {
                            opState = OperationState.Idle
                            unmergeableReason = u.message ?: tr(lang, "این بسته قابل تبدیل به تک‌فایل APK نیست.", "Bundle cannot be merged into a standalone APK.")
                        } catch (t: Throwable) {
                            opState = OperationState.Error(t.toAppError())
                        } finally {
                            outTemp.delete()
                            OperationManager.finish(opId)
                        }
                    }
                }
            }
        }

        if (unmergeableReason != null) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth(), borderColor = NinePalette.AmberAccent.copy(alpha = 0.7f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Filled.WarningAmber, contentDescription = null, tint = NinePalette.AmberAccent)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = tr(lang, "تبدیل تک‌فایل ممکن نبود — نصب مستقیم پیشنهاد می‌شود", "Cannot Merge to Single APK — Install Instead"),
                            style = MaterialTheme.typography.titleMedium
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = unmergeableReason!!,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    Button(
                        onClick = { launchDirectInstallFallback() },
                        modifier = Modifier.fillMaxWidth().testTag("install_instead_button")
                    ) {
                        Icon(Icons.Filled.InstallMobile, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(tr(lang, "نصب مستقیم به‌جای تبدیل", "Install Instead"))
                    }
                }
            }
        }

        if (needsInstallPermission) {
            item {
                UnknownSourcesPermissionCard(
                    onOpenSettings = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${context.packageName}")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(intent) }
                        needsInstallPermission = false
                    }
                )
            }
        }

        installStatusMsg?.let { (ok, msg) ->
            item {
                InstallStatusCard(ok = ok, message = msg)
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
private fun BundleInstallerScreen(
    isXapk: Boolean,
    engine: ApkEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var fileName by remember { mutableStateOf("") }
    var tempFile by remember { mutableStateOf<File?>(null) }
    var analysis by remember { mutableStateOf<ArchiveBundleAnalysis?>(null) }
    var needsInstallPermission by remember { mutableStateOf(!engine.canRequestPackageInstalls()) }
    var installStatusMsg by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var opState by remember { mutableStateOf<OperationState<String>>(OperationState.Idle) }

    val statusAction = remember(context, isXapk) {
        "${context.packageName}.ACTION_APK_DIRECT_INSTALL_${if (isXapk) "XAPK" else "APKS"}"
    }
    rememberPackageInstallerStatusObserver(statusAction) { ok, msg ->
        installStatusMsg = ok to msg
        if (ok) {
            scope.launch {
                historyRepository.recordSuccess(
                    ToolCategory.APK.id,
                    if (isXapk) "نصب XAPK" else "نصب APKS",
                    if (isXapk) "Install XAPK" else "Install APKS",
                    fileName, fileName, "PackageInstaller", "", "application/vnd.android.package-archive", 0L
                )
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val meta = storage.readInputMeta(uri)
            fileName = meta.displayName
            opState = OperationState.Idle
            installStatusMsg = null
            needsInstallPermission = !engine.canRequestPackageInstalls()
            scope.launch {
                try {
                    val tmp = storage.copyUriToTempFile(uri, "inst_", if (isXapk) "xapk" else "apks")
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
        if (needsInstallPermission) {
            item {
                UnknownSourcesPermissionCard(
                    onOpenSettings = {
                        val intent = Intent(
                            Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                            Uri.parse("package:${context.packageName}")
                        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        runCatching { context.startActivity(intent) }
                        needsInstallPermission = false
                    }
                )
            }
        }

        item {
            OutlinedButton(
                onClick = { picker.launch(arrayOf("*/*")) },
                modifier = Modifier.fillMaxWidth().testTag("pick_install_${if (isXapk) "xapk" else "apks"}")
            ) {
                Icon(Icons.Filled.InstallMobile, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (isXapk) tr(lang, "انتخاب فایل XAPK برای نصب", "Select XAPK to Install") else tr(lang, "انتخاب فایل APKS برای نصب", "Select APKS to Install"))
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
                            append("APKs ready to stage: ${info.baseApkEntries.size + info.splitApkEntries.size}\n")
                            append("Total uncompressed: ${FormatUtils.formatFileSize(info.totalUncompressedBytes)}")
                            if (info.obbEntries.isNotEmpty()) {
                                append("\nOBB files (${info.obbEntries.size}): ${info.obbEntries.joinToString()}")
                            }
                        },
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            item {
                PrimaryStudioButton(
                    text = if (isXapk) tr(lang, "نصب XAPK روی دستگاه", "Install XAPK") else tr(lang, "نصب APKS روی دستگاه", "Install APKS"),
                    icon = Icons.Filled.DownloadDone,
                    enabled = tempFile != null && opState !is OperationState.Processing,
                    testTag = "run_install_bundle_button"
                ) {
                    val file = tempFile ?: return@PrimaryStudioButton
                    installStatusMsg = null
                    if (!engine.canRequestPackageInstalls()) {
                        needsInstallPermission = true
                        return@PrimaryStudioButton
                    }
                    scope.launch {
                        val opId = OperationManager.start("نصب بسته", "Installing Bundle")
                        opState = OperationState.Processing(0.15f, "در حال آماده‌سازی فایل‌های نصب...", "Staging APK splits...")
                        try {
                            engine.installApkBundleSession(file, isXapk, statusAction) { p ->
                                opState = OperationState.Processing(p, "ارسال به نصب‌کننده ${(p * 100).roundToInt()}%...", "Sending to installer ${(p * 100).roundToInt()}%...")
                            }
                            opState = OperationState.Idle
                        } catch (_: UnknownSourcesPermissionRequiredException) {
                            needsInstallPermission = true
                            opState = OperationState.Idle
                        } catch (t: Throwable) {
                            opState = OperationState.Error(t.toAppError())
                        } finally {
                            OperationManager.finish(opId)
                        }
                    }
                }
            }
        }

        installStatusMsg?.let { (ok, msg) ->
            item {
                InstallStatusCard(ok = ok, message = msg)
            }
        }

        item {
            when (val st = opState) {
                is OperationState.Processing -> ProcessingProgressCard(st.progress, st.status(lang))
                is OperationState.Error -> ErrorBannerCard(st.error.message(lang)) { opState = OperationState.Idle }
                else -> Unit
            }
        }
    }
}

@Composable
private fun UnknownSourcesPermissionCard(onOpenSettings: () -> Unit) {
    val lang = LocalAppLanguage.current
    GlassCard(modifier = Modifier.fillMaxWidth(), borderColor = NinePalette.AmberAccent.copy(alpha = 0.7f)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Settings, contentDescription = null, tint = NinePalette.AmberAccent)
            Spacer(Modifier.width(8.dp))
            Text(
                text = tr(lang, "نیاز به اجازه نصب برنامه", "Install Unknown Apps Permission Required"),
                style = MaterialTheme.typography.titleMedium
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = tr(
                lang,
                "برای نصب فایل‌های APKS و XAPK، دسترسی نصب از این برنامه را در تنظیمات اندروید فعال کنید.",
                "Enable 'Allow from this source' in Android settings to install APKS/XAPK packages."
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))
        Button(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
            Text(tr(lang, "باز کردن تنظیمات مجوز نصب", "Open Install Permission Settings"))
        }
    }
}

@Composable
private fun InstallStatusCard(ok: Boolean, message: String) {
    GlassCard(
        modifier = Modifier.fillMaxWidth(),
        borderColor = (if (ok) NinePalette.EmeraldAccent else NinePalette.RoseError).copy(alpha = 0.7f)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (ok) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber,
                contentDescription = null,
                tint = if (ok) NinePalette.EmeraldAccent else NinePalette.RoseError
            )
            Spacer(Modifier.width(10.dp))
            Text(text = message, style = MaterialTheme.typography.bodyMedium)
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
