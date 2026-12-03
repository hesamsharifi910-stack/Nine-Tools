package com.nine.tools.feature.apk

import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.security.MessageDigest
import java.security.cert.CertificateFactory
import java.security.cert.X509Certificate
import java.util.zip.ZipFile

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
                zip.getInputStream(entry).use { input ->
                    FileOutputStream(outFile).use { output ->
                        input.copyTo(output, 32 * 1024)
                    }
                }
                extracted.add(outFile)
                onProgress((idx + 1).toFloat() / total)
            }
        }
        extracted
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
        val buf = ByteArray(16 * 1024)
        FileInputStream(file).use { fis ->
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
