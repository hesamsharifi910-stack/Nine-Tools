package com.nine.tools.feature.home

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.nine.tools.core.ai.AiConnectionStatus
import com.nine.tools.core.ai.AiStatusSnapshot
import com.nine.tools.core.common.AppLanguage
import com.nine.tools.core.common.LocalAppLanguage
import com.nine.tools.core.common.ToolCategory
import com.nine.tools.core.common.tr
import com.nine.tools.core.ui.components.GlassCard
import com.nine.tools.core.ui.components.ToolCardButton
import com.nine.tools.core.ui.theme.NinePalette

private data class HomeTileData(
    val category: ToolCategory,
    val icon: ImageVector,
    val countLabelFa: String,
    val countLabelEn: String,
    val accent: Color
)

@Composable
fun HomeScreen(
    aiStatus: AiStatusSnapshot,
    onSelectCategory: (ToolCategory) -> Unit,
    onOpenAiGuide: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenPermissions: () -> Unit,
    modifier: Modifier = Modifier
) {
    val lang = LocalAppLanguage.current
    val tiles = listOf(
        HomeTileData(ToolCategory.IMAGES, Icons.Filled.Image, "۱۳ ابزار", "13 Tools", NinePalette.CyanAccent),
        HomeTileData(ToolCategory.VIDEOS, Icons.Filled.VideoFile, "۶ ابزار", "6 Tools", Color(0xFF60A5FA)),
        HomeTileData(ToolCategory.MUSIC, Icons.Filled.AudioFile, "۷ ابزار", "7 Tools", NinePalette.EmeraldAccent),
        HomeTileData(ToolCategory.APK, Icons.Filled.InstallMobile, "۴ ابزار", "4 Tools", NinePalette.AmberAccent),
        HomeTileData(ToolCategory.PDF, Icons.Filled.PictureAsPdf, "۵+ ابزار", "5+ Tools", Color(0xFFFB7185))
    )

    BoxWithConstraints(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.TopCenter
    ) {
        val columns = if (maxWidth > 680.dp) 3 else 2
        LazyColumn(
            modifier = Modifier
                .widthIn(max = 760.dp)
                .fillMaxSize(),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item {
                Column(modifier = Modifier.padding(horizontal = 4.dp)) {
                    Text(
                        text = tr(lang, "استودیوی ابزارهای حرفه‌ای", "All-in-One Media & File Studio"),
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = tr(
                            lang,
                            "پردازش واقعی عکس، ویدئو، موزیک، APK و PDF با ذخیره خودکار در پوشه Nine Tools",
                            "Real on-device & Gemini AI processing for Photos, Videos, Music, APK and PDF"
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            // 5 Main Square Tiles in 2-column (or 3-column on tablet) grid
            val rows = tiles.chunked(columns)
            items(rows.size) { rowIndex ->
                val rowItems = rows[rowIndex]
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    rowItems.forEach { item ->
                        SquareHomeTile(
                            data = item,
                            lang = lang,
                            onClick = { onSelectCategory(item.category) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    repeat(columns - rowItems.size) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }

            item {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = tr(lang, "امکانات و مدیریت", "Utilities & Management"),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(horizontal = 4.dp)
                )
            }

            item {
                val aiConnected = aiStatus.status == AiConnectionStatus.CONNECTED
                ToolCardButton(
                    title = tr(lang, "هوش مصنوعی Gemini و کلید API", "Gemini AI & API Key"),
                    subtitle = aiStatus.message(lang),
                    icon = Icons.Filled.AutoAwesome,
                    accent = if (aiConnected) NinePalette.EmeraldAccent else NinePalette.CyanAccent,
                    badge = if (aiConnected) tr(lang, "متصل", "Connected") else tr(lang, "تنظیم", "Setup"),
                    testTag = "home_ai_guide_card",
                    onClick = onOpenAiGuide
                )
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    CompactUtilityCard(
                        title = tr(lang, "تاریخچه", "History"),
                        icon = Icons.Filled.History,
                        accent = NinePalette.CyanAccent,
                        testTag = "home_history_card",
                        onClick = onOpenHistory,
                        modifier = Modifier.weight(1f)
                    )
                    CompactUtilityCard(
                        title = tr(lang, "تنظیمات", "Settings"),
                        icon = Icons.Filled.Settings,
                        accent = NinePalette.EmeraldAccent,
                        testTag = "home_settings_card",
                        onClick = onOpenSettings,
                        modifier = Modifier.weight(1f)
                    )
                    CompactUtilityCard(
                        title = tr(lang, "مجوزها", "Permissions"),
                        icon = Icons.Filled.Security,
                        accent = NinePalette.AmberAccent,
                        testTag = "home_permissions_card",
                        onClick = onOpenPermissions,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item { Spacer(Modifier.height(12.dp)) }
        }
    }
}

@Composable
private fun SquareHomeTile(
    data: HomeTileData,
    lang: AppLanguage,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier
            .aspectRatio(1.06f)
            .testTag("home_tile_${data.category.id}"),
        onClick = onClick,
        borderColor = data.accent.copy(alpha = 0.42f)
    ) {
        Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(58.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(
                            Brush.linearGradient(
                                listOf(
                                    data.accent.copy(alpha = 0.28f),
                                    data.accent.copy(alpha = 0.10f)
                                )
                            )
                        )
                        .border(1.dp, data.accent.copy(alpha = 0.45f), RoundedCornerShape(18.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = data.icon,
                        contentDescription = if (lang == AppLanguage.FA) data.category.titleFa else data.category.titleEn,
                        tint = data.accent,
                        modifier = Modifier.size(30.dp)
                    )
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    text = if (lang == AppLanguage.FA) data.category.titleFa else data.category.titleEn,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(4.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = data.accent.copy(alpha = 0.15f),
                    border = BorderStroke(0.5.dp, data.accent.copy(alpha = 0.35f))
                ) {
                    Text(
                        text = if (lang == AppLanguage.FA) data.countLabelFa else data.countLabelEn,
                        style = MaterialTheme.typography.labelMedium,
                        color = data.accent,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 2.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CompactUtilityCard(
    title: String,
    icon: ImageVector,
    accent: Color,
    testTag: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassCard(
        modifier = modifier.testTag(testTag),
        onClick = onClick
    ) {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(accent.copy(alpha = 0.16f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = title, tint = accent, modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
                maxLines = 1
            )
        }
    }
}
