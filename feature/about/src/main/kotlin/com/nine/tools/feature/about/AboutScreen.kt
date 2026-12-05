package com.nine.tools.feature.about

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material.icons.filled.Email
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nine.tools.core.common.LocalAppLanguage
import com.nine.tools.core.common.tr
import com.nine.tools.core.ui.components.GlassCard
import com.nine.tools.core.ui.components.ToolPageHeader
import com.nine.tools.core.ui.theme.JetBrainsMonoFontFamily
import com.nine.tools.core.ui.theme.NinePalette

@Composable
fun AboutScreen(
    onBack: () -> Unit,
    storageFolderLabel: String = "Nine Tools/",
    hasSafFolder: Boolean = false,
    onPickRootFolder: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current

    Column(modifier = modifier.fillMaxSize()) {
        ToolPageHeader(
            title = tr(lang, "درباره Nine Tools", "About Nine Tools"),
            subtitle = "Nine Tools v1.5.1 • NINE",
            onBack = onBack
        )

        BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            LazyColumn(
                modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Section 1: About Nine Tools (exact copy preserving Nine Tools & NINE)
                item {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth().testTag("about_section_intro"),
                        borderColor = NinePalette.CyanAccent.copy(alpha = 0.45f)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Info, contentDescription = null, tint = NinePalette.CyanAccent)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = tr(lang, "درباره Nine Tools", "About Nine Tools"),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = tr(
                                lang,
                                "برنامه Nine Tools ساخته شده با ❤️ برای شما دوستان!\n\nنسخه برنامه: v1.5.1\n\nNine Tools یکی از پروژه‌های NINE است.",
                                "Nine Tools is made with ❤️ for you!\n\nApp Version: v1.5.1\n\nNine Tools is one of the projects by NINE."
                            ),
                            style = MaterialTheme.typography.bodyLarge
                        )
                    }
                }

                // Section 2: Feedback
                item {
                    GlassCard(
                        modifier = Modifier.fillMaxWidth().testTag("about_section_feedback"),
                        borderColor = NinePalette.AmberAccent.copy(alpha = 0.45f)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Email, contentDescription = null, tint = NinePalette.AmberAccent)
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = tr(lang, "بازخورد و نظرات", "Feedback & Support"),
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = tr(
                                lang,
                                "لطفاً نظرات، پیشنهادها و بازخوردهای خود را از طریق نشانی ایمیل زیر با ما درمیان بگذارید و ما را از وجود مشکلات آگاه سازید.\n\nبا تشکر\nتیم Nine",
                                "Please share your comments, suggestions, and feedback via the email address below and let us know about any issues.\n\nThank you,\nNine Team"
                            ),
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = {
                                val intent = Intent(Intent.ACTION_SENDTO).apply {
                                    data = Uri.parse("mailto:hesammeli26@gmail.com")
                                    putExtra(Intent.EXTRA_SUBJECT, "Nine Tools v1.5.1 Feedback")
                                }
                                runCatching { context.startActivity(intent) }
                            },
                            modifier = Modifier.fillMaxWidth().testTag("about_feedback_email_button")
                        ) {
                            Icon(Icons.Filled.Email, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text("hesammeli26@gmail.com", fontFamily = JetBrainsMonoFontFamily)
                        }
                    }
                }

                if (onPickRootFolder != null) {
                    item {
                        GlassCard(
                            modifier = Modifier.fillMaxWidth().testTag("about_storage_folder_card"),
                            borderColor = NinePalette.CyanAccent.copy(alpha = 0.35f)
                        ) {
                            Text(
                                text = tr(lang, "پوشه ذخیره‌سازی Nine Tools", "Nine Tools Storage Folder"),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                text = if (hasSafFolder) storageFolderLabel else tr(
                                    lang,
                                    "هنوز پوشه ریشه انتخاب نشده است. با انتخاب پوشه، زیرپوشه‌های Videos، APK Files، PDFs، Images و Music ساخته می‌شوند.",
                                    "Root folder not selected yet. Selecting it creates Videos, APK Files, PDFs, Images, and Music inside Nine Tools."
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(10.dp))
                            OutlinedButton(
                                onClick = onPickRootFolder,
                                modifier = Modifier.fillMaxWidth().testTag("about_change_folder_button")
                            ) {
                                Text(
                                    if (hasSafFolder) tr(lang, "تغییر پوشه ریشه", "Change Root Folder")
                                    else tr(lang, "انتخاب پوشه ریشه", "Select Root Folder")
                                )
                            }
                        }
                    }
                }

                item { Spacer(Modifier.height(14.dp)) }
            }
        }
    }
}
