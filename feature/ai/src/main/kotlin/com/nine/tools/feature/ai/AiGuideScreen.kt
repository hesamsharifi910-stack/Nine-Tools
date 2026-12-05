package com.nine.tools.feature.ai

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.nine.tools.core.ai.AiConnectionStatus
import com.nine.tools.core.ai.AiServiceManager
import com.nine.tools.core.ai.GeminiModelCatalogFilter
import com.nine.tools.core.common.LocalAppLanguage
import com.nine.tools.core.common.tr
import com.nine.tools.core.ui.components.GlassCard
import com.nine.tools.core.ui.components.PrimaryStudioButton
import com.nine.tools.core.ui.components.ToolPageHeader
import com.nine.tools.core.ui.theme.JetBrainsMonoFontFamily
import com.nine.tools.core.ui.theme.NinePalette
import kotlinx.coroutines.launch

@Composable
fun AiGuideScreen(
    aiServiceManager: AiServiceManager,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val status by aiServiceManager.status.collectAsState()

    var keyInput by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    var hasStoredKey by remember { mutableStateOf(aiServiceManager.keyStore.loadKey() != null) }
    var textModelMenuOpen by remember { mutableStateOf(false) }
    var imageModelMenuOpen by remember { mutableStateOf(false) }

    LaunchedEffect(hasStoredKey) {
        if (hasStoredKey && status.config.availableModels.isEmpty() && status.status != AiConnectionStatus.TESTING) {
            aiServiceManager.testSavedKey()
        }
    }

    Column(modifier = modifier.fillMaxSize()) {
        ToolPageHeader(
            title = tr(lang, "هوش مصنوعی و کلید API", "AI Service Manager"),
            subtitle = tr(lang, "مدیریت امن کلید Google Gemini API در Android Keystore", "Manage your personal Gemini API key securely via Android Keystore"),
            onBack = onBack
        )

        BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Status Card
                item {
                    val badgeColor = when (status.status) {
                        AiConnectionStatus.CONNECTED -> NinePalette.EmeraldAccent
                        AiConnectionStatus.TESTING -> NinePalette.CyanAccent
                        AiConnectionStatus.ERROR -> NinePalette.RoseError
                        AiConnectionStatus.NOT_CONFIGURED -> NinePalette.AmberAccent
                    }
                    GlassCard(
                        modifier = Modifier.fillMaxWidth(),
                        borderColor = badgeColor.copy(alpha = 0.55f)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            when (status.status) {
                                AiConnectionStatus.CONNECTED -> Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = badgeColor)
                                AiConnectionStatus.TESTING -> CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.4.dp)
                                AiConnectionStatus.ERROR -> Icon(Icons.Filled.ErrorOutline, contentDescription = null, tint = badgeColor)
                                AiConnectionStatus.NOT_CONFIGURED -> Icon(Icons.Filled.Key, contentDescription = null, tint = badgeColor)
                            }
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = when (status.status) {
                                        AiConnectionStatus.CONNECTED -> tr(lang, "متصل (Connected)", "Connected")
                                        AiConnectionStatus.TESTING -> tr(lang, "در حال آزمایش...", "Testing...")
                                        AiConnectionStatus.ERROR -> tr(lang, "خطا در اتصال", "Connection Error")
                                        AiConnectionStatus.NOT_CONFIGURED -> tr(lang, "کلید تنظیم نشده", "Not Configured")
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = badgeColor
                                )
                                Text(
                                    text = status.message(lang),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (hasStoredKey) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "${tr(lang, "کلید ذخیره‌شده:", "Stored Key:")} ${aiServiceManager.keyStore.getMaskedPreview()}",
                                fontFamily = JetBrainsMonoFontFamily,
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                // Key Input & Controls
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(tr(lang, "کلید اختصاصی Google Gemini API", "Personal Google Gemini API Key"), style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        OutlinedTextField(
                            value = keyInput,
                            onValueChange = { keyInput = it },
                            label = {
                                Text(
                                    if (hasStoredKey) tr(lang, "کلید جدید برای جایگزینی وارد کنید", "Enter new API key to replace")
                                    else tr(lang, "کلید API را اینجا وارد کنید", "Paste your Gemini API key here")
                                )
                            },
                            singleLine = true,
                            visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                            trailingIcon = {
                                IconButton(onClick = { showKey = !showKey }, modifier = Modifier.testTag("ai_key_visibility_toggle")) {
                                    Icon(
                                        imageVector = if (showKey) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                        contentDescription = tr(lang, "نمایش یا مخفی کردن کلید", "Show or hide API key")
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("ai_key_input")
                        )
                        Spacer(Modifier.height(10.dp))
                        PrimaryStudioButton(
                            text = if (hasStoredKey) tr(lang, "جایگزینی و آزمایش کلید", "Replace & Test Key")
                            else tr(lang, "ذخیره و آزمایش اتصال", "Save & Test Connection"),
                            icon = Icons.Filled.AutoAwesome,
                            enabled = keyInput.isNotBlank() && status.status != AiConnectionStatus.TESTING,
                            testTag = "ai_save_test_button",
                            onClick = {
                                scope.launch {
                                    aiServiceManager.saveAndTestKey(keyInput)
                                    hasStoredKey = aiServiceManager.keyStore.loadKey() != null
                                    if (hasStoredKey) keyInput = ""
                                }
                            }
                        )

                        if (hasStoredKey) {
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                OutlinedButton(
                                    onClick = { scope.launch { aiServiceManager.testSavedKey() } },
                                    enabled = status.status != AiConnectionStatus.TESTING,
                                    modifier = Modifier.weight(1f).testTag("ai_retest_button")
                                ) {
                                    Icon(Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(tr(lang, "تست مجدد کلید", "Test Key"))
                                }
                                OutlinedButton(
                                    onClick = {
                                        aiServiceManager.deleteKey()
                                        hasStoredKey = false
                                        keyInput = ""
                                    },
                                    modifier = Modifier.weight(1f).testTag("ai_delete_key_button")
                                ) {
                                    Icon(Icons.Filled.Delete, contentDescription = null, tint = NinePalette.RoseError, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text(tr(lang, "حذف کلید", "Delete Key"), color = NinePalette.RoseError)
                                }
                            }
                        }
                    }
                }

                // Dynamic Model Configuration
                if (status.config.availableModels.isNotEmpty() || hasStoredKey) {
                    item {
                        GlassCard(modifier = Modifier.fillMaxWidth()) {
                            Text(tr(lang, "تنظیمات مدل‌های Gemini", "Gemini Model Selection"), style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            val available = status.config.availableModels
                            val textChoices = remember(available) {
                                GeminiModelCatalogFilter.textVisionCandidates(available).ifEmpty { available }
                            }
                            val imageChoices = remember(available) {
                                GeminiModelCatalogFilter.imageEditCandidates(available).ifEmpty { available }
                            }
                            Text(tr(lang, "مدل متن / بینایی / OCR / زیرنویس / صوت:", "Text / Vision / OCR / Audio Model:"), style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(4.dp))
                            Box {
                                OutlinedButton(
                                    onClick = { textModelMenuOpen = true },
                                    enabled = textChoices.isNotEmpty(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(status.config.textVisionModel, fontFamily = JetBrainsMonoFontFamily)
                                }
                                DropdownMenu(expanded = textModelMenuOpen, onDismissRequest = { textModelMenuOpen = false }) {
                                    textChoices.forEach { m ->
                                        DropdownMenuItem(
                                            text = { Text(m, fontFamily = JetBrainsMonoFontFamily) },
                                            onClick = {
                                                aiServiceManager.setSelectedModels(m, status.config.imageEditModel)
                                                textModelMenuOpen = false
                                            }
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(tr(lang, "مدل ویرایش و بازسازی تصویر:", "Image Edit & Inpainting Model:"), style = MaterialTheme.typography.bodySmall)
                            Spacer(Modifier.height(4.dp))
                            Box {
                                OutlinedButton(
                                    onClick = { imageModelMenuOpen = true },
                                    enabled = imageChoices.isNotEmpty(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(status.config.imageEditModel, fontFamily = JetBrainsMonoFontFamily)
                                }
                                DropdownMenu(expanded = imageModelMenuOpen, onDismissRequest = { imageModelMenuOpen = false }) {
                                    imageChoices.forEach { m ->
                                        DropdownMenuItem(
                                            text = { Text(m, fontFamily = JetBrainsMonoFontFamily) },
                                            onClick = {
                                                aiServiceManager.setSelectedModels(status.config.textVisionModel, m)
                                                imageModelMenuOpen = false
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Step-by-step Guide + Official Link
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth()) {
                        Text(tr(lang, "راهنمای دریافت و فعال‌سازی API Key", "How to Get & Activate Your API Key"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = tr(
                                lang,
                                """برای فعال کردن سرویس‌های هوش مصنوعی، ابتدا باید به اینترنت و حسابی که مجاز به استفاده از Google AI Studio است دسترسی داشته باشید.

۱. وارد صفحه Google AI Studio شوید.
۲. از بخش API Key یک کلید جدید ایجاد کنید.
۳. کلید را کپی کنید.
۴. وارد برنامه Nine Tools شوید.
۵. در کادر مخصوص، کلید خود را وارد کنید.
۶. دکمه ذخیره را بزنید.
۷. برنامه به‌صورت خودکار کلید را آزمایش می‌کند.

در صورت موفق بودن آزمایش، سرویس‌های هوش مصنوعی قابل استفاده خواهند بود.
کلید شما فقط به‌صورت محلی با Android Keystore (AES/GCM) رمزگذاری می‌شود و از طریق هدر امن HTTPS ارسال می‌گردد.""",
                                """To enable AI features, ensure you have internet access and an eligible Google AI Studio account:

1. Open Google AI Studio API Keys page.
2. Create a new API Key.
3. Copy the generated key.
4. Open Nine Tools -> AI Service Manager.
5. Paste your key into the field above.
6. Tap Save & Test Connection.
7. Nine Tools tests your key against Gemini API and unlocks AI features.

Your key is encrypted locally via Android Keystore (AES/GCM) and sent only via HTTPS headers."""
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                runCatching {
                                    context.startActivity(
                                        Intent(Intent.ACTION_VIEW, Uri.parse("https://aistudio.google.com/app/apikey"))
                                    )
                                }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("ai_open_aistudio_link")
                        ) {
                            Icon(Icons.AutoMirrored.Filled.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("https://aistudio.google.com/app/apikey")
                        }
                    }
                }

                item { Spacer(Modifier.height(14.dp)) }
            }
        }
    }
}
