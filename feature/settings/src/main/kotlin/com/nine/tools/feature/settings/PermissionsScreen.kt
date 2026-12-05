package com.nine.tools.feature.settings

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.nine.tools.core.common.LocalAppLanguage
import com.nine.tools.core.common.tr
import com.nine.tools.core.ui.components.GlassCard
import com.nine.tools.core.ui.components.PrimaryStudioButton
import com.nine.tools.core.ui.components.ToolPageHeader
import com.nine.tools.core.ui.theme.NinePalette

private data class PermissionEntryInfo(
    val titleFa: String,
    val titleEn: String,
    val reasonFa: String,
    val reasonEn: String,
    val statusFa: String,
    val statusEn: String,
    val granted: Boolean,
    val icon: ImageVector,
    val actionLabelFa: String? = null,
    val actionLabelEn: String? = null,
    val onRequest: (() -> Unit)? = null
)

@Composable
fun PermissionsScreen(
    isFirstLaunchOnboarding: Boolean,
    onContinue: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    fun checkNotificationPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun checkInternetDeclared(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.INTERNET) == PackageManager.PERMISSION_GRANTED

    var notifGranted by remember { mutableStateOf(checkNotificationPermission()) }
    var internetGranted by remember { mutableStateOf(checkInternetDeclared()) }
    var deniedNotice by remember { mutableStateOf(false) }

    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        notifGranted = ok
        if (!ok) deniedNotice = true
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notifGranted = checkNotificationPermission()
                internetGranted = checkInternetDeclared()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val entries = listOf(
        PermissionEntryInfo(
            titleFa = "انتخابگر امن تصاویر (Photo Picker)",
            titleEn = "Photo Picker (Images)",
            reasonFa = "برای انتخاب عکس‌ها بدون نیاز به دسترسی گسترده به کل گالری استفاده می‌شود.",
            reasonEn = "Used to select photos safely without requesting broad gallery permissions.",
            statusFa = "آماده و بدون نیاز به مجوز دائمی",
            statusEn = "Ready (Zero-permission system picker)",
            granted = true,
            icon = Icons.Filled.Image
        ),
        PermissionEntryInfo(
            titleFa = "انتخابگر امن ویدئوها (Photo Picker)",
            titleEn = "Photo Picker (Videos)",
            reasonFa = "برای انتخاب ویدئوهای دلخواه کاربر با حفظ کامل حریم خصوصی.",
            reasonEn = "Used to pick videos privately per user action.",
            statusFa = "آماده و بدون نیاز به مجوز دائمی",
            statusEn = "Ready (Zero-permission system picker)",
            granted = true,
            icon = Icons.Filled.VideoFile
        ),
        PermissionEntryInfo(
            titleFa = "انتخاب فایل‌های صوتی (SAF)",
            titleEn = "Audio Document Picker (SAF)",
            reasonFa = "برای باز کردن فایل‌های MP3، WAV، FLAC و ذخیره خروجی در پوشه Nine Tools.",
            reasonEn = "Used to open audio files and save outputs into Nine Tools/music/.",
            statusFa = "آماده از طریق Storage Access Framework",
            statusEn = "Ready via Storage Access Framework",
            granted = true,
            icon = Icons.Filled.AudioFile
        ),
        PermissionEntryInfo(
            titleFa = "انتخاب و ذخیره اسناد (PDF / APK)",
            titleEn = "Documents Picker & MediaStore (PDF / APK)",
            reasonFa = "برای باز کردن PDF، بسته‌های APKS/XAPK و ذخیره خروجی‌ها در Nine Tools.",
            reasonEn = "Used for PDF, APKS/XAPK selection and saving outputs cleanly.",
            statusFa = "آماده از طریق SAF و MediaStore",
            statusEn = "Ready via SAF & MediaStore",
            granted = true,
            icon = Icons.Filled.Description
        ),
        PermissionEntryInfo(
            titleFa = "دسترسی اینترنت",
            titleEn = "Internet Access",
            reasonFa = "فقط در صورت استفاده از ابزارهای اختیاری هوش مصنوعی Gemini و پس از تایید کاربر.",
            reasonEn = "Used exclusively when you invoke optional Gemini AI features with your key.",
            statusFa = if (internetGranted) "مجاز (Install-time)" else "غیرفعال",
            statusEn = if (internetGranted) "Granted (Install-time)" else "Unavailable",
            granted = internetGranted,
            icon = Icons.Filled.Public
        ),
        PermissionEntryInfo(
            titleFa = "اعلان‌ها (Notifications)",
            titleEn = "Notifications (POST_NOTIFICATIONS)",
            reasonFa = "برای نمایش وضعیت پردازش‌های طولانی ویدئو، صوت یا PDF هنگام اجرا.",
            reasonEn = "Optional alerts when long video, audio, or PDF exports complete.",
            statusFa = if (notifGranted) "تأیید شده" else "در انتظار درخواست (اختیاری)",
            statusEn = if (notifGranted) "Granted" else "Not granted yet (Optional)",
            granted = notifGranted,
            icon = Icons.Filled.Notifications,
            actionLabelFa = "درخواست مجوز اعلان",
            actionLabelEn = "Request Notification Permission",
            onRequest = { notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        )
    )

    Column(modifier = modifier.fillMaxSize()) {
        ToolPageHeader(
            title = tr(lang, "مدیریت مجوزها و حریم خصوصی", "Permissions & Privacy"),
            subtitle = tr(
                lang,
                "برنامه فقط هنگام استفاده از هر قابلیت مجوز مرتبط را استفاده می‌کند",
                "Least-privilege access: zero broad storage permissions requested on startup"
            ),
            onBack = if (!isFirstLaunchOnboarding) onContinue else null
        )

        BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(entries.size) { idx ->
                    val item = entries[idx]
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = if (item.granted) NinePalette.EmeraldAccent.copy(alpha = 0.45f)
                        else NinePalette.AmberAccent.copy(alpha = 0.45f)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(item.icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tr(lang, item.titleFa, item.titleEn), style = MaterialTheme.typography.titleMedium)
                                Text(
                                    tr(lang, item.statusFa, item.statusEn),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (item.granted) NinePalette.EmeraldAccent else NinePalette.AmberAccent
                                )
                            }
                            if (item.granted) {
                                Icon(
                                    Icons.Filled.CheckCircle,
                                    contentDescription = tr(lang, "مجاز", "Granted"),
                                    tint = NinePalette.EmeraldAccent,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            tr(lang, item.reasonFa, item.reasonEn),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (!item.granted && item.onRequest != null) {
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = item.onRequest,
                                modifier = Modifier.testTag("request_notification_permission_button")
                            ) {
                                Text(tr(lang, item.actionLabelFa ?: "درخواست", item.actionLabelEn ?: "Request"))
                            }
                        }
                    }
                }

                if (deniedNotice) {
                    item {
                        GlassCard(modifier = Modifier.fillMaxWidth(), borderColor = NinePalette.AmberAccent) {
                            Text(
                                text = tr(
                                    lang,
                                    "دسترسی اعلان رد شد؛ برنامه بدون هیچ مشکلی کار می‌کند و در صورت نیاز از تنظیمات سیستم می‌توانید آن را فعال کنید.",
                                    "Notification permission was denied. All tools remain usable; you can enable it anytime in Android Settings."
                                ),
                                style = MaterialTheme.typography.bodySmall
                            )
                            Spacer(Modifier.height(6.dp))
                            OutlinedButton(onClick = {
                                val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    data = Uri.fromParts("package", context.packageName, null)
                                }
                                runCatching { context.startActivity(intent) }
                            }) {
                                Text(tr(lang, "باز کردن تنظیمات برنامه", "Open App Settings"))
                            }
                        }
                    }
                }

                item {
                    Spacer(Modifier.height(4.dp))
                    PrimaryStudioButton(
                        text = if (isFirstLaunchOnboarding) tr(lang, "ورود به Nine Tools", "Continue to Nine Tools")
                        else tr(lang, "تأیید و بازگشت", "Done"),
                        icon = Icons.Filled.CheckCircle,
                        testTag = "permissions_continue_button",
                        onClick = onContinue
                    )
                }

                item { Spacer(Modifier.height(14.dp)) }
            }
        }
    }
}
