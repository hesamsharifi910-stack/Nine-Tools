package com.nine.tools.feature.history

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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.unit.dp
import com.nine.tools.core.common.AppLanguage
import com.nine.tools.core.common.FormatUtils
import com.nine.tools.core.common.LocalAppLanguage
import com.nine.tools.core.common.tr
import com.nine.tools.core.database.HistoryEntity
import com.nine.tools.core.database.HistoryRepository
import com.nine.tools.core.storage.NineToolsStorage
import com.nine.tools.core.ui.components.GlassCard
import com.nine.tools.core.ui.components.ToolPageHeader
import com.nine.tools.core.ui.theme.JetBrainsMonoFontFamily
import com.nine.tools.core.ui.theme.NinePalette
import kotlinx.coroutines.launch

@Composable
fun HistoryScreen(
    historyRepository: HistoryRepository,
    storage: NineToolsStorage,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val items by historyRepository.allHistory.collectAsState(initial = emptyList())
    var showClearDialog by remember { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize()) {
        ToolPageHeader(
            title = tr(lang, "تاریخچه پردازش‌ها", "Processing History"),
            subtitle = tr(lang, "لیست فایل‌های پردازش‌شده، اشتراک‌گذاری و مدیریت خروجی", "Processed outputs, status logs, share & file removal"),
            onBack = onBack,
            trailing = if (items.isNotEmpty()) {
                {
                    IconButton(
                        onClick = { showClearDialog = true },
                        modifier = Modifier.testTag("history_clear_all_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.DeleteSweep,
                            contentDescription = tr(lang, "پاک کردن تاریخچه", "Clear History"),
                            tint = NinePalette.RoseError
                        )
                    }
                }
            } else null
        )

        BoxWithConstraints(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            if (items.isEmpty()) {
                GlassCard(
                    modifier = Modifier
                        .widthIn(max = 560.dp)
                        .padding(24.dp)
                        .fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            Icons.Filled.History,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Spacer(Modifier.height(10.dp))
                        Text(
                            text = tr(lang, "هنوز عملیاتی ثبت نشده است", "No operations recorded yet"),
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = tr(
                                lang,
                                "نتایج پردازش عکس، ویدئو، موزیک، APK و PDF اینجا نمایش داده می‌شوند.",
                                "Processed photo, video, audio, APK & PDF outputs will appear here."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.widthIn(max = 760.dp).fillMaxSize(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(items, key = { it.id }) { entry ->
                        HistoryItemCard(
                            entry = entry,
                            lang = lang,
                            onOpen = {
                                storage.openUriIntent(entry.outputUri, entry.mimeType)?.let {
                                    runCatching { context.startActivity(it) }
                                }
                            },
                            onShare = {
                                storage.shareUriIntent(entry.outputUri, entry.mimeType, entry.outputFileName)?.let {
                                    runCatching { context.startActivity(it) }
                                }
                            },
                            onDelete = {
                                scope.launch {
                                    if (entry.outputUri.isNotBlank()) {
                                        storage.deleteOutputUri(entry.outputUri)
                                    }
                                    historyRepository.deleteById(entry.id)
                                }
                            }
                        )
                    }
                    item { Spacer(Modifier.height(14.dp)) }
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(tr(lang, "پاک کردن کل تاریخچه", "Clear All History")) },
            text = {
                Text(
                    tr(
                        lang,
                        "آیا مطمئن هستید که می‌خواهید لیست سوابق پردازش را پاک کنید؟ (فایل‌های ذخیره‌شده در پوشه Nine Tools باقی می‌مانند.)",
                        "Clear all history records from the log? (Saved files in Nine Tools folders will be kept.)"
                    )
                )
            },
            confirmButton = {
                Button(onClick = {
                    scope.launch { historyRepository.clearAll() }
                    showClearDialog = false
                }) { Text(tr(lang, "پاک کردن", "Clear")) }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text(tr(lang, "انصراف", "Cancel")) }
            }
        )
    }
}

@Composable
private fun HistoryItemCard(
    entry: HistoryEntity,
    lang: AppLanguage,
    onOpen: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val accent = if (entry.success) NinePalette.EmeraldAccent else NinePalette.RoseError
    GlassCard(
        modifier = Modifier.fillMaxWidth().testTag("history_item_${entry.id}"),
        borderColor = accent.copy(alpha = 0.45f)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                imageVector = if (entry.success) Icons.Filled.CheckCircle else Icons.Filled.ErrorOutline,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (lang == AppLanguage.FA) entry.operationNameFa else entry.operationNameEn,
                    style = MaterialTheme.typography.titleMedium
                )
                Text(
                    text = "${FormatUtils.formatDateTime(entry.timestampMs)} • ${entry.categoryId.uppercase()}",
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onDelete, modifier = Modifier.testTag("history_delete_${entry.id}")) {
                Icon(
                    imageVector = Icons.Filled.Delete,
                    contentDescription = tr(lang, "حذف خروجی", "Delete output"),
                    tint = NinePalette.RoseError
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = "${tr(lang, "ورودی:", "Input:")} ${entry.inputFileName}",
            style = MaterialTheme.typography.bodySmall
        )
        if (entry.outputFileName.isNotBlank()) {
            Text(
                text = "${tr(lang, "خروجی:", "Output:")} ${entry.outputFileName} (${FormatUtils.formatFileSize(entry.outputSizeBytes)})",
                style = MaterialTheme.typography.bodySmall
            )
        }
        if (entry.outputPath.isNotBlank()) {
            Text(
                text = entry.outputPath,
                fontFamily = JetBrainsMonoFontFamily,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (entry.detailMessage.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(entry.detailMessage, style = MaterialTheme.typography.bodySmall, color = accent)
        }

        if (entry.success && entry.outputUri.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onOpen, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr(lang, "باز کردن", "Open"))
                }
                OutlinedButton(onClick = onShare, modifier = Modifier.weight(1f)) {
                    Icon(Icons.Filled.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(tr(lang, "اشتراک‌گذاری", "Share"))
                }
            }
        }
    }
}
