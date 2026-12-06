package com.nine.tools.feature.music

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.nine.tools.core.common.AppError
import com.nine.tools.core.common.FormatUtils
import com.nine.tools.core.common.LocalAppLanguage
import com.nine.tools.core.common.OperationManager
import com.nine.tools.core.common.OperationState
import com.nine.tools.core.common.QualityPreset
import com.nine.tools.core.common.ToolCategory
import com.nine.tools.core.common.tr
import com.nine.tools.core.database.HistoryRepository
import com.nine.tools.core.media.AudioMetadata
import com.nine.tools.core.media.AudioOutputFormat
import com.nine.tools.core.media.AudioPcmEngine
import com.nine.tools.core.media.AudioStreamInfo
import com.nine.tools.core.media.AudioTagEditor
import com.nine.tools.core.storage.NineToolsStorage
import com.nine.tools.core.storage.SavedOutput
import com.nine.tools.core.storage.StorageCategory
import com.nine.tools.core.storage.toAppError
import com.nine.tools.core.ui.components.ErrorBannerCard
import com.nine.tools.core.ui.components.GlassCard
import com.nine.tools.core.ui.components.OutputResultCard
import com.nine.tools.core.ui.components.PrimaryStudioButton
import com.nine.tools.core.ui.components.ProcessingProgressCard
import com.nine.tools.core.ui.theme.JetBrainsMonoFontFamily
import com.nine.tools.core.ui.theme.NinePalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.ByteArrayOutputStream
import kotlin.math.min
import kotlin.math.roundToInt

@Composable
fun AudioConverterScreen(
    pcmEngine: AudioPcmEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    defaultQuality: QualityPreset,
    onOpenOutput: (SavedOutput) -> Unit,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("") }
    var fileSize by remember { mutableStateOf(0L) }
    var streamInfo by remember { mutableStateOf<AudioStreamInfo?>(null) }
    var targetFormat by remember { mutableStateOf(AudioOutputFormat.MP3) }
    var qualityPreset by remember { mutableStateOf(defaultQuality) }
    var bitrateKbps by remember {
        mutableFloatStateOf(
            when (defaultQuality) {
                QualityPreset.LOW -> 96f
                QualityPreset.MEDIUM -> 160f
                QualityPreset.HIGH -> 256f
                QualityPreset.ORIGINAL -> 320f
            }
        )
    }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val supportedFormats = remember {
        AudioOutputFormat.entries.filter { pcmEngine.hasHardwareOrPlatformEncoder(it.mimeType) }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selectedUri = uri
            val meta = storage.readInputMeta(uri)
            fileName = meta.displayName
            fileSize = meta.sizeBytes
            opState = OperationState.Idle
            scope.launch(Dispatchers.IO) {
                streamInfo = runCatching { pcmEngine.inspectAudio(uri) }.getOrNull()
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { picker.launch(arrayOf("audio/*")) },
                    modifier = Modifier.fillMaxWidth().testTag("pick_audio_convert")
                ) {
                    Icon(Icons.Filled.AudioFile, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(tr(lang, "انتخاب فایل صوتی", "Select Audio File"))
                }
                streamInfo?.let { info ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "$fileName • ${FormatUtils.formatFileSize(fileSize)}\n${info.mimeType} • ${info.sampleRate} Hz • ${info.channels}ch • ${FormatUtils.formatDurationMs(info.durationMs)}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = NinePalette.EmeraldAccent
                    )
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(tr(lang, "فرمت خروجی", "Output Format"), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    supportedFormats.forEach { fmt ->
                        FilterChip(
                            selected = targetFormat == fmt,
                            onClick = { targetFormat = fmt },
                            label = { Text(fmt.label) }
                        )
                    }
                }
                if (targetFormat != AudioOutputFormat.WAV && targetFormat != AudioOutputFormat.FLAC) {
                    Spacer(Modifier.height(10.dp))
                    com.nine.tools.core.ui.components.QualityPresetSelector(
                        selected = qualityPreset,
                        onSelect = { preset ->
                            qualityPreset = preset
                            bitrateKbps = when (preset) {
                                QualityPreset.LOW -> 96f
                                QualityPreset.MEDIUM -> 160f
                                QualityPreset.HIGH -> 256f
                                QualityPreset.ORIGINAL -> 320f
                            }
                        }
                    )
                    Spacer(Modifier.height(8.dp))
                    Text("Bitrate: ${bitrateKbps.roundToInt()} kbps", style = MaterialTheme.typography.bodySmall)
                    Slider(value = bitrateKbps, onValueChange = { bitrateKbps = it }, valueRange = 64f..320f)
                }
            }
        }

        item {
            PrimaryStudioButton(
                text = tr(lang, "تبدیل واقعی و ذخیره صوت", "Convert & Save Audio"),
                icon = Icons.Filled.SwapHoriz,
                enabled = selectedUri != null && opState !is OperationState.Processing,
                testTag = "run_audio_convert_button"
            ) {
                val uri = selectedUri ?: return@PrimaryStudioButton
                if (!pcmEngine.hasHardwareOrPlatformEncoder(targetFormat.mimeType)) {
                    opState = OperationState.Error(AppError.UnsupportedFormat(targetFormat.label))
                    return@PrimaryStudioButton
                }
                scope.launch {
                    val opId = OperationManager.start("تبدیل فرمت صوت", "Converting Audio")
                    val tempOut = storage.createTempWorkFile("aconv_out_", targetFormat.ext)
                    opState = OperationState.Processing(0.08f, "در حال پردازش سریع در رم...", "Processing in RAM...")
                    try {
                        pcmEngine.transcodeUriToFile(
                            uri = uri,
                            outFile = tempOut,
                            outputFormat = targetFormat,
                            bitrateBps = bitrateKbps.roundToInt() * 1000
                        ) { p ->
                            val msgFa = if (p < 0.55f) "رمزگشایی سریع..." else "ساخت ${targetFormat.ext.uppercase()}..."
                            val msgEn = if (p < 0.55f) "Decoding ${(p * 100).roundToInt()}%..." else "Encoding ${(p * 100).roundToInt()}%..."
                            opState = OperationState.Processing(p, msgFa, msgEn)
                        }
                        val saved = storage.saveFileToNineTools(
                            tempOut, StorageCategory.MUSIC, "convert",
                            "${fileName.substringBeforeLast('.')}_conv", targetFormat.ext, targetFormat.mimeType
                        )
                        historyRepository.recordSuccess(
                            ToolCategory.MUSIC.id, "تبدیل فرمت موسیقی (${targetFormat.ext.uppercase()})", "Audio Converter (${targetFormat.ext.uppercase()})",
                            fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes,
                            "${FormatUtils.formatFileSize(fileSize)} -> ${FormatUtils.formatFileSize(saved.sizeBytes)}"
                        )
                        opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "تبدیل شد (${FormatUtils.formatFileSize(saved.sizeBytes)})", "Converted (${FormatUtils.formatFileSize(saved.sizeBytes)})")
                    } catch (t: Throwable) {
                        opState = OperationState.Error(t.toAppError())
                    } finally {
                        tempOut.delete()
                        OperationManager.finish(opId)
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
fun AudioMetadataScreen(
    tagEditor: AudioTagEditor,
    pcmEngine: AudioPcmEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    onOpenOutput: (SavedOutput) -> Unit,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("") }
    var ext by remember { mutableStateOf("") }
    var meta by remember { mutableStateOf(AudioMetadata()) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selectedUri = uri
            val info = storage.readInputMeta(uri)
            fileName = info.displayName
            ext = info.extension.lowercase()
            opState = OperationState.Idle
            scope.launch { meta = tagEditor.readMetadata(uri, ext) }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedButton(
                onClick = { picker.launch(arrayOf("audio/*")) },
                modifier = Modifier.fillMaxWidth().testTag("pick_audio_metadata")
            ) {
                Icon(Icons.Filled.AudioFile, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "انتخاب فایل صوتی", "Select Audio File"))
            }
        }

        if (selectedUri != null) {
            if (meta.requiresMp3Conversion) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth(), borderColor = NinePalette.CyanAccent.copy(alpha = 0.55f)) {
                        Text(
                            text = tr(
                                lang,
                                "فایل ${ext.uppercase()} انتخاب شده هنگام ذخیره به‌صورت خودکار و سریع در رم به MP3 تبدیل و تگ‌گذاری می‌شود.",
                                "${ext.uppercase()} audio will be automatically converted to MP3 in RAM with updated tags on save."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = NinePalette.CyanAccent
                        )
                    }
                }
            }
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(value = meta.title, onValueChange = { meta = meta.copy(title = it) }, label = { Text("Title") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = meta.artist, onValueChange = { meta = meta.copy(artist = it) }, label = { Text("Artist") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = meta.album, onValueChange = { meta = meta.copy(album = it) }, label = { Text("Album") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = meta.albumArtist, onValueChange = { meta = meta.copy(albumArtist = it) }, label = { Text("Album Artist") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = meta.genre, onValueChange = { meta = meta.copy(genre = it) }, label = { Text("Genre") }, modifier = Modifier.weight(1f))
                        OutlinedTextField(value = meta.year, onValueChange = { meta = meta.copy(year = it) }, label = { Text("Year") }, modifier = Modifier.weight(0.6f))
                    }
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(value = meta.trackNumber, onValueChange = { meta = meta.copy(trackNumber = it) }, label = { Text("Track #") }, modifier = Modifier.weight(0.6f))
                        OutlinedTextField(value = meta.composer, onValueChange = { meta = meta.copy(composer = it) }, label = { Text("Composer") }, modifier = Modifier.weight(1f))
                    }
                    Spacer(Modifier.height(6.dp))
                    OutlinedTextField(value = meta.comment, onValueChange = { meta = meta.copy(comment = it) }, label = { Text("Comment") }, modifier = Modifier.fillMaxWidth())
                }
            }

            item {
                PrimaryStudioButton(
                    text = tr(lang, "ذخیره تگ‌ها و خروجی MP3", "Save Tags (MP3)"),
                    icon = Icons.Filled.Save,
                    enabled = opState !is OperationState.Processing,
                    testTag = "save_audio_metadata_button"
                ) {
                    val uri = selectedUri ?: return@PrimaryStudioButton
                    scope.launch {
                        opState = OperationState.Processing(0.15f, "در حال آماده‌سازی تگ‌ها...", "Preparing audio tags...")
                        val srcTemp = storage.createTempWorkFile("id3_in_", "mp3")
                        val outTemp = storage.createTempWorkFile("id3_out_", "mp3")
                        try {
                            if (meta.requiresMp3Conversion) {
                                pcmEngine.transcodeUriToFile(
                                    uri = uri,
                                    outFile = srcTemp,
                                    outputFormat = AudioOutputFormat.MP3,
                                    bitrateBps = 256_000
                                ) { p ->
                                    opState = OperationState.Processing(p * 0.8f, "تبدیل سریع به MP3...", "Converting ${(p * 100).roundToInt()}%...")
                                }
                            } else {
                                val copied = storage.copyUriToTempFile(uri, "id3_raw_", "mp3")
                                copied.copyTo(srcTemp, overwrite = true)
                                copied.delete()
                            }
                            opState = OperationState.Processing(0.88f, "در حال نوشتن تگ‌های ID3v2...", "Writing ID3v2 tags...")
                            tagEditor.writeMp3MetadataAndCover(srcTemp, outTemp, meta, meta.coverArtBytes, removeCover = false)
                            val saved = storage.saveFileToNineTools(
                                outTemp, StorageCategory.MUSIC, "metadata",
                                "${fileName.substringBeforeLast('.')}_tagged", "mp3", "audio/mpeg"
                            )
                            historyRepository.recordSuccess(ToolCategory.MUSIC.id, "ویرایش تگ موسیقی", "Audio Metadata", fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes)
                            opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "تگ‌های فایل ذخیره شدند", "Tags written & saved")
                        } catch (t: Throwable) {
                            opState = OperationState.Error(t.toAppError())
                        } finally {
                            srcTemp.delete(); outTemp.delete()
                        }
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
fun AlbumArtChangerScreen(
    tagEditor: AudioTagEditor,
    pcmEngine: AudioPcmEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    onOpenOutput: (SavedOutput) -> Unit,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var audioUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("") }
    var ext by remember { mutableStateOf("") }
    var meta by remember { mutableStateOf(AudioMetadata()) }
    var previewCover by remember { mutableStateOf<Bitmap?>(null) }
    var newCoverBytes by remember { mutableStateOf<ByteArray?>(null) }
    var removeCover by remember { mutableStateOf(false) }
    var coverSizePx by remember { mutableFloatStateOf(600f) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            audioUri = uri
            val info = storage.readInputMeta(uri)
            fileName = info.displayName
            ext = info.extension.lowercase()
            removeCover = false
            newCoverBytes = null
            opState = OperationState.Idle
            scope.launch {
                val m = tagEditor.readMetadata(uri, ext)
                meta = m
                previewCover = m.coverArtBytes?.let { BitmapFactory.decodeByteArray(it, 0, it.size) }
            }
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val bmp = context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) } ?: return@runCatching
                    val side = min(bmp.width, bmp.height)
                    val x = (bmp.width - side) / 2
                    val y = (bmp.height - side) / 2
                    val sq = Bitmap.createBitmap(bmp, x, y, side, side)
                    val target = coverSizePx.roundToInt().coerceIn(300, 1024)
                    val scaled = Bitmap.createScaledBitmap(sq, target, target, true)
                    val baos = ByteArrayOutputStream()
                    scaled.compress(Bitmap.CompressFormat.JPEG, 92, baos)
                    newCoverBytes = baos.toByteArray()
                    previewCover = scaled
                    removeCover = false
                    if (sq !== bmp) sq.recycle()
                    bmp.recycle()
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
                onClick = { audioPicker.launch(arrayOf("audio/*")) },
                modifier = Modifier.fillMaxWidth().testTag("pick_audio_cover")
            ) {
                Icon(Icons.Filled.AudioFile, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "انتخاب فایل موسیقی", "Select Music File"))
            }
        }

        if (audioUri != null) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    if (previewCover != null && !removeCover) {
                        Image(
                            bitmap = previewCover!!.asImageBitmap(),
                            contentDescription = "Album Art",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(180.dp)
                                .clip(RoundedCornerShape(16.dp))
                        )
                    } else {
                        Text(
                            text = tr(lang, "کاور وجود ندارد / حذف می‌شود", "No cover art / Will be removed"),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(tr(lang, "اندازه برش مربعی کاور: ${coverSizePx.roundToInt()}×${coverSizePx.roundToInt()}", "Square Cover Size: ${coverSizePx.roundToInt()}×${coverSizePx.roundToInt()}"), style = MaterialTheme.typography.bodySmall)
                    Slider(value = coverSizePx, onValueChange = { coverSizePx = it }, valueRange = 300f..1000f)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { imagePicker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(tr(lang, "انتخاب تصویر کاور", "Pick Cover"))
                        }
                        OutlinedButton(
                            onClick = { removeCover = true; newCoverBytes = null; previewCover = null },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Delete, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(tr(lang, "حذف کاور", "Remove"))
                        }
                    }
                }
            }

            if (meta.requiresMp3Conversion) {
                item {
                    GlassCard(modifier = Modifier.fillMaxWidth(), borderColor = NinePalette.CyanAccent.copy(alpha = 0.55f)) {
                        Text(
                            text = tr(
                                lang,
                                "فایل ${ext.uppercase()} انتخاب شده هنگام ذخیره کاور به‌صورت خودکار به MP3 تبدیل می‌شود.",
                                "${ext.uppercase()} audio will be converted to MP3 automatically with the new cover art."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = NinePalette.CyanAccent
                        )
                    }
                }
            }

            item {
                PrimaryStudioButton(
                    text = tr(lang, "ذخیره فایل با کاور جدید", "Save Audio with Updated Cover"),
                    icon = Icons.Filled.Save,
                    enabled = opState !is OperationState.Processing,
                    testTag = "save_album_art_button"
                ) {
                    val uri = audioUri ?: return@PrimaryStudioButton
                    scope.launch {
                        opState = OperationState.Processing(0.15f, "در حال آماده‌سازی کاور...", "Preparing album art...")
                        val srcTemp = storage.createTempWorkFile("art_in_", "mp3")
                        val outTemp = storage.createTempWorkFile("art_out_", "mp3")
                        try {
                            if (meta.requiresMp3Conversion) {
                                pcmEngine.transcodeUriToFile(
                                    uri = uri,
                                    outFile = srcTemp,
                                    outputFormat = AudioOutputFormat.MP3,
                                    bitrateBps = 256_000
                                ) { p ->
                                    opState = OperationState.Processing(p * 0.8f, "تبدیل سریع به MP3...", "Converting ${(p * 100).roundToInt()}%...")
                                }
                            } else {
                                val copied = storage.copyUriToTempFile(uri, "art_raw_", "mp3")
                                copied.copyTo(srcTemp, overwrite = true)
                                copied.delete()
                            }
                            opState = OperationState.Processing(0.88f, "در حال جایگذاری کاور...", "Embedding album art...")
                            tagEditor.writeMp3MetadataAndCover(
                                srcTemp, outTemp, meta,
                                coverArtBytes = newCoverBytes ?: meta.coverArtBytes,
                                removeCover = removeCover
                            )
                            val saved = storage.saveFileToNineTools(
                                outTemp, StorageCategory.MUSIC, "cover",
                                "${fileName.substringBeforeLast('.')}_cover", "mp3", "audio/mpeg"
                            )
                            historyRepository.recordSuccess(ToolCategory.MUSIC.id, "تغییر کاور موسیقی", "Album Art Changer", fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes)
                            opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "کاور موسیقی با موفقیت ذخیره شد", "Cover art updated & saved")
                        } catch (t: Throwable) {
                            opState = OperationState.Error(t.toAppError())
                        } finally {
                            srcTemp.delete(); outTemp.delete()
                        }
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
