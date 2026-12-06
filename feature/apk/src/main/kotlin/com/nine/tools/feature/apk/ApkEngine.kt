package com.nine.tools.feature.apk

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import com.nine.tools.core.common.RamBudget
import com.reandroid.apk.AndroidManifestBlockSplitSanitizer
import com.reandroid.apk.ApkBundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream

data class ArchiveBundleAnalysis(
    val bundleType: String,
    val baseApkEntries: List<String>,
    val splitApkEntries: List<String>,
    val obbEntries: List<String>,
    val otherEntries: List<String>,
    val packageName: String = "",
    val appName: String = "",
    val versionName: String = "",
    val totalUncompressedBytes: Long = 0L
)

data class SecurityFlag(
    val severity: String, // HIGH, MEDIUM, INFO
    val titleFa: String,
    val titleEn: String,
    val reasonFa: String,
    val reasonEn: String
)

data class ApkSecurityReport(
    val packageName: String,
    val appLabel: String,
    val versionName: String,
    val versionCode: Long,
    val minSdk: Int,
    val targetSdk: Int,
    val fileSizeBytes: Long,
    val sha256: String,
    val permissions: List<String>,
    val dangerousPermissions: List<String>,
    val certSubject: String,
    val certSha256: String,
    val certValidRange: String,
    val signatureValid: Boolean,
    val nativeAbis: List<String>,
    val dexCount: Int,
    val isDebuggable: Boolean,
    val riskLevel: String, // LOW, MEDIUM, HIGH
    val flags: List<SecurityFlag>
)

data class InstalledAppEntry(
    val packageName: String,
    val appName: String,
    val versionName: String,
    val versionCode: Long,
    val baseApkPath: String,
    val splitApkPaths: List<String>,
    val approxSizeBytes: Long,
    val icon: Drawable?
)

class UnmergeableBundleException(
    message: String,
    val reasonCode: String
) : Exception(message)

class UnknownSourcesPermissionRequiredException :
    Exception("Install unknown apps permission is required to install packages.")

class ApkEngine(private val context: Context) {

    suspend fun inspectArchiveBundle(archiveFile: File, isXapk: Boolean): ArchiveBundleAnalysis = withContext(Dispatchers.IO) {
        val baseList = mutableListOf<String>()
        val splitList = mutableListOf<String>()
        val obbList = mutableListOf<String>()
        val otherList = mutableListOf<String>()
        var pkgName = ""
        var appName = ""
        var verName = ""
        var totalSize = 0L

        ZipFile(archiveFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val e = entries.nextElement()
                if (e.isDirectory) continue
                totalSize += e.size.coerceAtLeast(0L)
                val name = e.name
                when {
                    name.equals("manifest.json", ignoreCase = true) && isXapk -> {
                        otherList.add(name)
                        runCatching {
                            val jsonStr = zip.getInputStream(e).bufferedReader().readText()
                            val j = JSONObject(jsonStr)
                            pkgName = j.optString("package_name")
                            appName = j.optString("name")
                            verName = j.optString("version_name")
                        }
                    }
                    name.endsWith(".apk", ignoreCase = true) -> {
                        val simple = name.substringAfterLast('/')
                        if (simple.equals("base.apk", ignoreCase = true) ||
                            (pkgName.isNotBlank() && simple.equals("$pkgName.apk", ignoreCase = true))
                        ) {
                            baseList.add(name)
                        } else {
                            splitList.add(name)
                        }
                    }
                    name.contains("obb", ignoreCase = true) || name.endsWith(".obb", ignoreCase = true) -> {
                        obbList.add(name)
                    }
                    else -> otherList.add(name)
                }
            }
            if (baseList.isEmpty() && splitList.isNotEmpty()) {
                // First non-config APK is typically base in XAPK
                val candidate = splitList.firstOrNull { !it.contains("config.", ignoreCase = true) }
                if (candidate != null) {
                    splitList.remove(candidate)
                    baseList.add(candidate)
                }
            }
        }

        ArchiveBundleAnalysis(
            bundleType = if (isXapk) "XAPK" else "APKS",
            baseApkEntries = baseList,
            splitApkEntries = splitList,
            obbEntries = obbList,
            otherEntries = otherList,
            packageName = pkgName,
            appName = appName,
            versionName = verName,
            totalUncompressedBytes = totalSize
        )
    }

    suspend fun extractZipBundle(
        archiveFile: File,
        destDir: File,
        onProgress: (Float) -> Unit
    ): List<File> = withContext(Dispatchers.IO) {
        destDir.mkdirs()
        val canonicalRoot = destDir.canonicalPath
        val extracted = mutableListOf<File>()
        val ioBuf = RamBudget.DEFAULT_IO_BUFFER_BYTES
        val copyBuf = ByteArray(ioBuf)

        if (RamBudget.fitsInRamBudget(archiveFile.length(), fraction = 0.50, maxBytes = 96L * 1024 * 1024)) {
            val ramZipBytes = BufferedInputStream(FileInputStream(archiveFile), ioBuf).use { it.readBytes() }
            var totalBytesHint = archiveFile.length().coerceAtLeast(1L)
            var processedCompressedOrCount = 0L
            var entryIndex = 0
            ZipInputStream(ByteArrayInputStream(ramZipBytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (!entry.isDirectory) {
                        val outFile = File(destDir, entry.name)
                        if (!outFile.canonicalPath.startsWith(canonicalRoot + File.separator)) {
                            throw SecurityException("Blocked unsafe ZIP path traversal: ${entry.name}")
                        }
                        outFile.parentFile?.mkdirs()
                        BufferedOutputStream(FileOutputStream(outFile), ioBuf).use { output ->
                            var read: Int
                            while (zis.read(copyBuf).also { read = it } > 0) {
                                output.write(copyBuf, 0, read)
                                processedCompressedOrCount += read
                            }
                        }
                        extracted.add(outFile)
                        entryIndex++
                        val approxProgress = (processedCompressedOrCount.toFloat() / (totalBytesHint * 1.4f)).coerceIn(0.05f, 0.96f)
                        onProgress(approxProgress)
                    }
                    zis.closeEntry()
                }
            }
            onProgress(1f)
            return@withContext extracted
        }

        ZipFile(archiveFile).use { zip ->
            val all = zip.entries().toList().filter { !it.isDirectory }
            val total = all.size.coerceAtLeast(1)
            all.forEachIndexed { idx, entry ->
                val outFile = File(destDir, entry.name)
                // Zip Slip protection
                if (!outFile.canonicalPath.startsWith(canonicalRoot + File.separator)) {
                    throw SecurityException("Blocked unsafe ZIP path traversal: ${entry.name}")
                }
                outFile.parentFile?.mkdirs()
                BufferedInputStream(zip.getInputStream(entry), ioBuf).use { input ->
                    BufferedOutputStream(FileOutputStream(outFile), ioBuf).use { output ->
                        input.copyTo(output, ioBuf)
                    }
                }
                extracted.add(outFile)
                onProgress((idx + 1).toFloat() / total)
            }
        }
        extracted
    }

    /**
     * AntiSplit-style merger: extracts .apk splits from .apks / .xapk, merges resources/dex/native
     * libs via ARSCLib ApkBundle + AndroidManifestBlockSplitSanitizer, then signs v1/v2/v3 with apksig.
     * Throws UnmergeableBundleException when the bundle cannot be safely merged (e.g. OBB assets or incompatible splits).
     */
    suspend fun mergeBundleToStandaloneApk(
        bundleFile: File,
        isXapk: Boolean,
        outApkFile: File,
        onProgress: (Float) -> Unit
    ): ArchiveBundleAnalysis = withContext(Dispatchers.IO) {
        onProgress(0.05f)
        val analysis = inspectArchiveBundle(bundleFile, isXapk)
        if (analysis.obbEntries.isNotEmpty()) {
            throw UnmergeableBundleException(
                "Bundle contains OBB data files (${analysis.obbEntries.size}) which cannot be embedded into a single standalone APK.",
                "CONTAINS_OBB"
            )
        }
        val totalApks = analysis.baseApkEntries.size + analysis.splitApkEntries.size
        if (totalApks == 0) {
            throw UnmergeableBundleException("No APK entries found inside archive.", "NO_APKS")
        }

        val workDir = File(context.cacheDir, "nt_antisplit_${System.currentTimeMillis()}").apply { mkdirs() }
        val splitDir = File(workDir, "splits").apply { mkdirs() }
        val unsignedApk = File(workDir, "unsigned_merged.apk")
        try {
            onProgress(0.15f)
            val extractedApks = extractApkSplitsToDir(bundleFile, splitDir)
            if (extractedApks.isEmpty()) {
                throw UnmergeableBundleException("Unable to extract any valid APK splits.", "EXTRACT_EMPTY")
            }

            onProgress(0.38f)
            try {
                ApkBundle().use { bundle ->
                    bundle.loadApkDirectory(splitDir, false)
                    if (bundle.countModules() == 0 || bundle.baseModule == null) {
                        throw UnmergeableBundleException(
                            "Bundle does not contain a mergeable base APK module.",
                            "MISSING_BASE_MODULE"
                        )
                    }
                    onProgress(0.55f)
                    val merged = bundle.mergeModules()
                    try {
                        AndroidManifestBlockSplitSanitizer().sanitize(merged)
                        merged.refreshManifest()
                        merged.refreshTable()
                        merged.setApkSignatureBlock(null)
                        onProgress(0.75f)
                        merged.writeApk(unsignedApk)
                    } finally {
                        merged.close()
                    }
                }
            } catch (e: UnmergeableBundleException) {
                throw e
            } catch (t: Throwable) {
                throw UnmergeableBundleException(
                    t.localizedMessage ?: "Split resources/manifest could not be merged into a standalone APK.",
                    "MERGE_FAILED"
                )
            }

            onProgress(0.85f)
            val (privateKey, cert) = ApkSignerCertHelper.loadOrCreateSigner(context.filesDir)
            outApkFile.parentFile?.mkdirs()
            if (outApkFile.exists()) outApkFile.delete()
            ApkSignerCertHelper.signApk(unsignedApk, outApkFile, privateKey, cert)

            onProgress(0.95f)
            val verified = context.packageManager.getPackageArchiveInfo(
                outApkFile.absolutePath,
                PackageManager.PackageInfoFlags.of(0L)
            )
            if (verified == null) {
                throw UnmergeableBundleException(
                    "Merged APK failed Android package archive verification.",
                    "VERIFY_FAILED"
                )
            }
            onProgress(1f)
            analysis
        } finally {
            workDir.deleteRecursively()
        }
    }

    fun canRequestPackageInstalls(): Boolean {
        return context.packageManager.canRequestPackageInstalls()
    }

    /**
     * Stages and commits all APK entries in an .apks or .xapk archive using Android's native
     * PackageInstaller multi-APK split session. The caller receives status broadcasts on [statusAction].
     */
    suspend fun installApkBundleSession(
        bundleFile: File,
        isXapk: Boolean,
        statusAction: String,
        onProgress: (Float) -> Unit
    ): Int = withContext(Dispatchers.IO) {
        if (!canRequestPackageInstalls()) {
            throw UnknownSourcesPermissionRequiredException()
        }
        val workDir = File(context.cacheDir, "nt_inst_${System.currentTimeMillis()}").apply { mkdirs() }
        try {
            onProgress(0.1f)
            val apkFiles = extractApkSplitsToDir(bundleFile, workDir)
            if (apkFiles.isEmpty()) {
                throw IllegalArgumentException("No installable APK files found inside ${if (isXapk) "XAPK" else "APKS"} archive.")
            }

            // Order base.apk first for cleaner diagnostics
            val orderedApks = apkFiles.sortedBy { f ->
                if (f.name.equals("base.apk", ignoreCase = true) || !f.name.contains("config.", ignoreCase = true)) 0 else 1
            }

            val installer = context.packageManager.packageInstaller
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
                setInstallReason(PackageManager.INSTALL_REASON_USER)
            }
            val sessionId = installer.createSession(params)
            val totalBytes = orderedApks.sumOf { it.length() }.coerceAtLeast(1L)
            var writtenTotal = 0L

            installer.openSession(sessionId).use { session ->
                try {
                    orderedApks.forEachIndexed { idx, apk ->
                        val stageName = "split_${idx}_${apk.name}"
                        session.openWrite(stageName, 0, apk.length()).use { out ->
                            val ioBuf = RamBudget.DEFAULT_IO_BUFFER_BYTES
                            BufferedInputStream(FileInputStream(apk), ioBuf).use { input ->
                                val buf = ByteArray(ioBuf)
                                var read: Int
                                while (input.read(buf).also { read = it } > 0) {
                                    out.write(buf, 0, read)
                                    writtenTotal += read
                                    onProgress((0.15f + 0.75f * (writtenTotal.toFloat() / totalBytes)).coerceIn(0.15f, 0.90f))
                                }
                            }
                            session.fsync(out)
                        }
                    }

                    val callbackIntent = Intent(statusAction).setPackage(context.packageName)
                    val pending = PendingIntent.getBroadcast(
                        context,
                        sessionId,
                        callbackIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
                    )
                    onProgress(0.95f)
                    session.commit(pending.intentSender)
                } catch (t: Throwable) {
                    runCatching { session.abandon() }
                    throw t
                }
            }
            onProgress(1f)
            sessionId
        } finally {
            workDir.deleteRecursively()
        }
    }

    private fun extractApkSplitsToDir(archiveFile: File, destDir: File): List<File> {
        destDir.mkdirs()
        val canonicalRoot = destDir.canonicalPath
        val apks = mutableListOf<File>()
        val usedNames = mutableSetOf<String>()
        val ioBuf = RamBudget.DEFAULT_IO_BUFFER_BYTES

        if (RamBudget.fitsInRamBudget(archiveFile.length(), fraction = 0.50, maxBytes = 96L * 1024 * 1024)) {
            val ramZipBytes = BufferedInputStream(FileInputStream(archiveFile), ioBuf).use { it.readBytes() }
            val copyBuf = ByteArray(ioBuf)
            var index = 0
            ZipInputStream(ByteArrayInputStream(ramZipBytes)).use { zis ->
                while (true) {
                    val entry = zis.nextEntry ?: break
                    if (!entry.isDirectory && entry.name.endsWith(".apk", ignoreCase = true)) {
                        val leafName = entry.name.substringAfterLast('/').ifBlank { "split_$index.apk" }
                        val safeName = if (usedNames.add(leafName)) leafName else "${index}_$leafName"
                        val outFile = File(destDir, safeName)
                        if (!outFile.canonicalPath.startsWith(canonicalRoot + File.separator)) {
                            throw SecurityException("Blocked unsafe ZIP path traversal: ${entry.name}")
                        }
                        BufferedOutputStream(FileOutputStream(outFile), ioBuf).use { output ->
                            var read: Int
                            while (zis.read(copyBuf).also { read = it } > 0) {
                                output.write(copyBuf, 0, read)
                            }
                        }
                        apks.add(outFile)
                        index++
                    }
                    zis.closeEntry()
                }
            }
            return apks
        }

        ZipFile(archiveFile).use { zip ->
            val entries = zip.entries()
            var index = 0
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                if (entry.isDirectory || !entry.name.endsWith(".apk", ignoreCase = true)) continue
                val leafName = entry.name.substringAfterLast('/').ifBlank { "split_$index.apk" }
                val safeName = if (usedNames.add(leafName)) leafName else "${index}_$leafName"
                val outFile = File(destDir, safeName)
                if (!outFile.canonicalPath.startsWith(canonicalRoot + File.separator)) {
                    throw SecurityException("Blocked unsafe ZIP path traversal: ${entry.name}")
                }
                BufferedInputStream(zip.getInputStream(entry), ioBuf).use { input ->
                    BufferedOutputStream(FileOutputStream(outFile), ioBuf).use { output ->
                        input.copyTo(output, ioBuf)
                    }
                }
                apks.add(outFile)
                index++
            }
        }
        return apks
    }

    suspend fun inspectApkSecurity(apkFile: File): ApkSecurityReport = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val flags = PackageManager.PackageInfoFlags.of(
            (PackageManager.GET_PERMISSIONS or
                PackageManager.GET_SIGNING_CERTIFICATES or
                PackageManager.GET_META_DATA).toLong()
        )
        val pkgInfo: PackageInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, flags)
            ?: throw IllegalArgumentException("File is not a valid Android APK package.")

        val appInfo = pkgInfo.applicationInfo?.apply {
            sourceDir = apkFile.absolutePath
            publicSourceDir = apkFile.absolutePath
        }
        val appLabel = appInfo?.loadLabel(pm)?.toString().orEmpty().ifBlank { pkgInfo.packageName }
        val minSdk = appInfo?.minSdkVersion ?: 0
        val targetSdk = appInfo?.targetSdkVersion ?: 0
        val isDebuggable = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

        val perms = pkgInfo.requestedPermissions?.toList().orEmpty()
        val sensitiveList = setOf(
            "android.permission.READ_SMS",
            "android.permission.RECEIVE_SMS",
            "android.permission.SEND_SMS",
            "android.permission.READ_CONTACTS",
            "android.permission.READ_CALL_LOG",
            "android.permission.RECORD_AUDIO",
            "android.permission.CAMERA",
            "android.permission.ACCESS_FINE_LOCATION",
            "android.permission.ACCESS_BACKGROUND_LOCATION",
            "android.permission.REQUEST_INSTALL_PACKAGES",
            "android.permission.SYSTEM_ALERT_WINDOW",
            "android.permission.MANAGE_EXTERNAL_STORAGE",
            "android.permission.READ_PHONE_STATE"
        )
        val dangerous = perms.filter { it in sensitiveList }

        var certSubject = "Not available"
        var certSha256 = "—"
        var certValidRange = "—"
        var sigValid = false

        val signingInfo = pkgInfo.signingInfo
        val sig = signingInfo?.apkContentsSigners?.firstOrNull()
            ?: signingInfo?.signingCertificateHistory?.firstOrNull()
        if (sig != null) {
            sigValid = true
            runCatching {
                val cf = CertificateFactory.getInstance("X.509")
                val x509 = cf.generateCertificate(ByteArrayInputStream(sig.toByteArray())) as X509Certificate
                certSubject = x509.subjectX500Principal.name
                certValidRange = "${x509.notBefore} → ${x509.notAfter}"
                certSha256 = sha256Hex(x509.encoded)
            }
        }

        val abis = mutableSetOf<String>()
        var dexCount = 0
        ZipFile(apkFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                val n = entries.nextElement().name
                if (n.endsWith(".dex")) dexCount++
                if (n.startsWith("lib/") && n.endsWith(".so")) {
                    val parts = n.split('/')
                    if (parts.size >= 3) abis.add(parts[1])
                }
            }
        }

        val sha256 = computeFileSha256(apkFile)

        // Static heuristic checks
        val riskFlags = mutableListOf<SecurityFlag>()
        if (!sigValid) {
            riskFlags.add(SecurityFlag("HIGH", "فاقد امضای معتبر APK", "Missing APK Signature", "بسته فاقد گواهی امضای قابل تایید است.", "No verifiable signing certificate found."))
        }
        if (isDebuggable) {
            riskFlags.add(SecurityFlag("HIGH", "فعال بودن حالت Debuggable", "Debuggable Flag Enabled", "پرچم android:debuggable=true برای نسخه انتشار ناامن است.", "android:debuggable=true weakens runtime tamper protection."))
        }
        if (perms.contains("android.permission.REQUEST_INSTALL_PACKAGES")) {
            riskFlags.add(SecurityFlag("MEDIUM", "دسترسی نصب بسته جدید", "Install Packages Permission", "برنامه می‌تواند درخواست نصب APKهای دیگر بدهد.", "App declares REQUEST_INSTALL_PACKAGES."))
        }
        if (perms.contains("android.permission.SYSTEM_ALERT_WINDOW")) {
            riskFlags.add(SecurityFlag("MEDIUM", "نمایش روی برنامه‌های دیگر", "Draw Over Other Apps", "دسترسی Overlay می‌تواند برای فیشینگ استفاده شود.", "Declares SYSTEM_ALERT_WINDOW overlay capability."))
        }
        if (perms.any { it.contains("SMS") } && perms.contains("android.permission.INTERNET")) {
            riskFlags.add(SecurityFlag("HIGH", "ترکیب دسترسی پیامک و اینترنت", "SMS + Internet Combination", "امکان خواندن/دریافت پیامک همراه با ارسال به شبکه وجود دارد.", "Combines SMS access with INTERNET connectivity."))
        }
        if (perms.contains("android.permission.MANAGE_EXTERNAL_STORAGE")) {
            riskFlags.add(SecurityFlag("MEDIUM", "دسترسی گسترده به کل حافظه", "All Files Access", "درخواست دسترسی کامل به حافظه دستگاه.", "Declares MANAGE_EXTERNAL_STORAGE."))
        }
        if (targetSdk in 1..28) {
            riskFlags.add(SecurityFlag("MEDIUM", "Target SDK قدیمی ($targetSdk)", "Outdated Target SDK ($targetSdk)", "برنامه با سطح امنیتی اندروید قدیمی هدف‌گذاری شده است.", "Targets legacy Android API level ($targetSdk)."))
        }

        val riskLevel = when {
            riskFlags.any { it.severity == "HIGH" } -> "HIGH"
            riskFlags.any { it.severity == "MEDIUM" } -> "MEDIUM"
            else -> "LOW"
        }

        ApkSecurityReport(
            packageName = pkgInfo.packageName,
            appLabel = appLabel,
            versionName = pkgInfo.versionName ?: "—",
            versionCode = pkgInfo.longVersionCode,
            minSdk = minSdk,
            targetSdk = targetSdk,
            fileSizeBytes = apkFile.length(),
            sha256 = sha256,
            permissions = perms,
            dangerousPermissions = dangerous,
            certSubject = certSubject,
            certSha256 = certSha256,
            certValidRange = certValidRange,
            signatureValid = sigValid,
            nativeAbis = abis.toList().sorted(),
            dexCount = dexCount,
            isDebuggable = isDebuggable,
            riskLevel = riskLevel,
            flags = riskFlags
        )
    }

    suspend fun queryAccessibleInstalledApps(): List<InstalledAppEntry> = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        val seen = mutableSetOf<String>()
        val list = mutableListOf<InstalledAppEntry>()

        for (ri in resolved) {
            val pkgName = ri.activityInfo?.packageName ?: continue
            if (!seen.add(pkgName)) continue
            runCatching {
                val pkgInfo = pm.getPackageInfo(pkgName, PackageManager.PackageInfoFlags.of(0L))
                val appInfo = pkgInfo.applicationInfo ?: return@runCatching
                val basePath = appInfo.publicSourceDir ?: appInfo.sourceDir ?: return@runCatching
                val splits = appInfo.splitPublicSourceDirs?.toList().orEmpty()
                val totalBytes = File(basePath).length() + splits.sumOf { File(it).length() }
                list.add(
                    InstalledAppEntry(
                        packageName = pkgName,
                        appName = appInfo.loadLabel(pm).toString(),
                        versionName = pkgInfo.versionName ?: "1.0",
                        versionCode = pkgInfo.longVersionCode,
                        baseApkPath = basePath,
                        splitApkPaths = splits,
                        approxSizeBytes = totalBytes,
                        icon = runCatching { appInfo.loadIcon(pm) }.getOrNull()
                    )
                )
            }
        }
        list.sortedBy { it.appName.lowercase() }
    }

    private fun computeFileSha256(file: File): String {
        val md = MessageDigest.getInstance("SHA-256")
        val ioBuf = RamBudget.DEFAULT_IO_BUFFER_BYTES
        val buf = ByteArray(ioBuf)
        BufferedInputStream(FileInputStream(file), ioBuf).use { fis ->
            var n: Int
            while (fis.read(buf).also { n = it } > 0) {
                md.update(buf, 0, n)
            }
        }
        return md.digest().joinToString("") { "%02x".format(it) }
    }

    private fun sha256Hex(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(":") { "%02X".format(it) }
    }
}
