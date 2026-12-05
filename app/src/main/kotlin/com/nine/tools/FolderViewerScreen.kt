package com.nine.tools

import android.app.Activity
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FolderOff
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nine.tools.core.common.AppLanguage
import com.nine.tools.core.common.FormatUtils
import com.nine.tools.core.common.LocalAppLanguage
import com.nine.tools.core.common.tr
import com.nine.tools.core.storage.DeleteFileResult
import com.nine.tools.core.storage.FolderFileEntry
import com.nine.tools.core.storage.NineToolsStorage
import com.nine.tools.core.storage.StorageCategory
import com.nine.tools.core.ui.components.GlassCard
import com.nine.tools.core.ui.components.ToolPageHeader
import com.nine.tools.core.ui.theme.JetBrainsMonoFontFamily
import com.nine.tools.core.ui.theme.NinePalette
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun FolderViewerScreen(
    storage: NineToolsStorage,
    storageFolderLabel: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val categories = StorageCategory.entries
    var selectedTabIndex by remember { mutableIntStateOf(0) }
    var isLoading by remember { mutableStateOf(false) }
    var files by remember { mutableStateOf<List<FolderFileEntry>>(emptyList()) }
    var refreshSignal by remember { mutableIntStateOf(0) }
    var pendingDeleteEntry by remember { mutableStateOf<FolderFileEntry?>(null) }

    val selectedCategory = categories[selectedTabIndex]

    val deletePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            refreshSignal++
            Toast.makeText(
                context,
                tr(lang, "فایل حذف شد", "File deleted"),
                Toast.LENGTH_SHORT
            ).show()
        }
    }

    LaunchedEffect(selectedCategory, refreshSignal) {
        isLoading = true
        files = runCatching { storage.listCategoryFiles(selectedCategory) }.getOrDefault(emptyList())
        isLoading = false
    }

    pendingDeleteEntry?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteEntry = null },
            title = { Text(tr(lang, "حذف فایل؟", "Delete File?")) },
            text = {
                Text(
                    tr(
                        lang,
                        "آیا مطمئن هستید که می‌خواهید «${target.name}» را به‌صورت دائمی حذف کنید؟",
                        "Are you sure you want to permanently delete \"${target.name}\"?"
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val toDelete = target
                        pendingDeleteEntry = null
                        scope.launch {
                            when (val res = storage.deleteFolderFile(toDelete)) {
                                is DeleteFileResult.Deleted -> {
                                    refreshSignal++
                                    Toast.makeText(
                                        context,
                                        tr(lang, "فایل حذف شد", "File deleted"),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                                is DeleteFileResult.NeedsUserPermission -> {
                                    deletePermissionLauncher.launch(
                                        IntentSenderRequest.Builder(res.intentSender).build()
                                    )
                                }
                                is DeleteFileResult.Failed -> {
                                    Toast.makeText(
                                        context,
                                        tr(lang, "امکان حذف این فایل وجود نداشت", "Unable to delete this file"),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = NinePalette.RoseError)
                ) {
                    Text(tr(lang, "حذف", "Delete"), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteEntry = null }) {
                    Text(tr(lang, "انصراف", "Cancel"))
                }
            }
        )
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize()
        ) {
            ToolPageHeader(
                title = tr(lang, "پوشه برنامه", "App Folder"),
                onBack = onBack
            )

            // Folder path + file count + refresh button
            GlassCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                borderColor = categoryAccent(selectedCategory).copy(alpha = 0.36f)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FolderOpen,
                            contentDescription = null,
                            tint = categoryAccent(selectedCategory),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "${storageFolderLabel.ifBlank { "Nine Tools/" }}${selectedCategory.folderName}/",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${files.size}",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.labelMedium,
                            color = categoryAccent(selectedCategory)
                        )
                        IconButton(
                            onClick = { refreshSignal++ },
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("folder_viewer_refresh_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = tr(lang, "بروزرسانی لیست", "Refresh List"),
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(8.dp))

            // 5 Category Tabs (Images, Videos, Music, APK Files, PDFs)
            ScrollableTabRow(
                selectedTabIndex = selectedTabIndex,
                edgePadding = 12.dp,
                containerColor = Color.Transparent,
                contentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("folder_viewer_tabs")
            ) {
                categories.forEachIndexed { index, cat ->
                    val selected = index == selectedTabIndex
                    Tab(
                        selected = selected,
                        onClick = { selectedTabIndex = index },
                        modifier = Modifier.testTag("folder_tab_${cat.name.lowercase()}"),
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Icon(
                                    imageVector = categoryIcon(cat),
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                    tint = if (selected) categoryAccent(cat) else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = categoryTabLabel(cat, lang),
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                )
                            }
                        }
                    )
                }
            }

            if (isLoading) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(32.dp))
                }
            } else if (files.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.FolderOff,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = tr(
                                lang,
                                "هنوز فایلی در پوشه ${selectedCategory.folderName} ذخیره نشده است",
                                "No files stored in ${selectedCategory.folderName} yet"
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    itemsIndexed(files, key = { _, it -> "${it.uriString}_${it.name}_${it.sizeBytes}" }) { idx, item ->
                        FolderFileRow(
                            category = selectedCategory,
                            entry = item,
                            index = idx,
                            lang = lang,
                            onOpen = {
                                val intent = storage.openUriIntent(item.uriString, item.mimeType)
                                val launched = intent?.let {
                                    runCatching { context.startActivity(it) }.isSuccess
                                } ?: false
                                if (!launched) {
                                    Toast.makeText(
                                        context,
                                        tr(lang, "برنامه‌ای برای باز کردن این فایل یافت نشد", "No app found to open this file"),
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            onDelete = { pendingDeleteEntry = item }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun FolderFileRow(
    category: StorageCategory,
    entry: FolderFileEntry,
    index: Int,
    lang: AppLanguage,
    onOpen: () -> Unit,
    onDelete: () -> Unit
) {
    val accent = categoryAccent(category)
    val dateStr = remember(entry.lastModifiedMs) {
        if (entry.lastModifiedMs > 0L) {
            SimpleDateFormat("yyyy/MM/dd  HH:mm", Locale.US).format(Date(entry.lastModifiedMs))
        } else {
            "—"
        }
    }
    GlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("folder_file_item"),
        onClick = onOpen,
        borderColor = accent.copy(alpha = 0.30f)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = accent.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.38f)),
                modifier = Modifier.size(42.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = categoryIcon(category),
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = FormatUtils.formatFileSize(entry.sizeBytes),
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = accent
                    )
                    Text(
                        text = "•",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = dateStr,
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
            }

            if (entry.extension.isNotBlank()) {
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = accent.copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, accent.copy(alpha = 0.32f))
                ) {
                    Text(
                        text = entry.extension.uppercase(),
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.labelMedium,
                        color = accent,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }

            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .testTag("folder_file_delete_$index")
            ) {
                Icon(
                    imageVector = Icons.Outlined.Delete,
                    contentDescription = tr(lang, "حذف فایل", "Delete File"),
                    tint = NinePalette.RoseError
                )
            }
        }
    }
}

private fun categoryIcon(category: StorageCategory): ImageVector = when (category) {
    StorageCategory.IMAGES -> Icons.Filled.Image
    StorageCategory.VIDEOS -> Icons.Filled.VideoFile
    StorageCategory.MUSIC -> Icons.Filled.AudioFile
    StorageCategory.APK -> Icons.Filled.Android
    StorageCategory.PDF -> Icons.Filled.PictureAsPdf
}

private fun categoryAccent(category: StorageCategory): Color = when (category) {
    StorageCategory.IMAGES -> NinePalette.CyanAccent
    StorageCategory.VIDEOS -> NinePalette.CyanAccent
    StorageCategory.MUSIC -> NinePalette.EmeraldAccent
    StorageCategory.APK -> NinePalette.AmberAccent
    StorageCategory.PDF -> NinePalette.RoseError
}

private fun categoryTabLabel(category: StorageCategory, lang: AppLanguage): String = when (category) {
    StorageCategory.IMAGES -> tr(lang, "تصاویر", "Images")
    StorageCategory.VIDEOS -> tr(lang, "ویدئوها", "Videos")
    StorageCategory.MUSIC -> tr(lang, "موسیقی", "Music")
    StorageCategory.APK -> tr(lang, "APK", "APK Files")
    StorageCategory.PDF -> tr(lang, "PDF", "PDFs")
}
