package com.nine.tools.feature.music

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDownward
import androidx.compose.material.icons.filled.ArrowUpward
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.VpnKey
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackParameters
import androidx.media3.exoplayer.ExoPlayer
import com.nine.tools.core.ai.AiPromptTemplates
import com.nine.tools.core.ai.AiServiceManager
import com.nine.tools.core.common.FormatUtils
import com.nine.tools.core.common.LocalAppLanguage
import com.nine.tools.core.common.OperationManager
import com.nine.tools.core.common.OperationState
import com.nine.tools.core.common.QualityPreset
import com.nine.tools.core.common.ToolCategory
import com.nine.tools.core.common.tr
import com.nine.tools.core.database.HistoryRepository
import com.nine.tools.core.media.AudioMixClip
import com.nine.tools.core.media.AudioOutputFormat
import com.nine.tools.core.media.AudioPcmEngine
import com.nine.tools.core.media.Media3Pipeline
import com.nine.tools.core.storage.NineToolsStorage
import com.nine.tools.core.storage.SavedOutput
import com.nine.tools.core.storage.StorageCategory
import com.nine.tools.core.storage.toAppError
import com.nine.tools.core.ui.components.ErrorBannerCard
import com.nine.tools.core.ui.components.GlassCard
import com.nine.tools.core.ui.components.OutputResultCard
import com.nine.tools.core.ui.components.PrimaryStudioButton
import com.nine.tools.core.ui.components.ProcessingProgressCard
import com.nine.tools.core.ui.components.QualityPresetSelector
import com.nine.tools.core.ui.theme.JetBrainsMonoFontFamily
import com.nine.tools.core.ui.theme.NinePalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.io.File
import kotlin.math.roundToInt

@Composable
fun AudioTrimmerScreen(
    pcmEngine: AudioPcmEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    onOpenOutput: (SavedOutput) -> Unit,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("") }
    var durationMs by remember { mutableStateOf(0L) }
    var startMs by remember { mutableStateOf(0L) }
    var endMs by remember { mutableStateOf(0L) }
    var startText by remember { mutableStateOf("0") }
    var endText by remember { mutableStateOf("0") }
    var waveform by remember { mutableStateOf<List<Float>>(emptyList()) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val exoPlayer = remember { ExoPlayer.Builder(context).build() }
    DisposableEffect(Unit) { onDispose { exoPlayer.release() } }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selectedUri = uri
            fileName = storage.readInputMeta(uri).displayName
            opState = OperationState.Idle
            exoPlayer.setMediaItem(MediaItem.fromUri(uri))
            exoPlayer.prepare()
            scope.launch(Dispatchers.IO) {
                val info = runCatching { pcmEngine.inspectAudio(uri) }.getOrNull()
                val dur = info?.durationMs?.coerceAtLeast(1000L) ?: 1000L
                durationMs = dur
                startMs = 0L; endMs = dur
                startText = "0"; endText = dur.toString()
                waveform = pcmEngine.extractWaveformBars(uri, 56)
            }
        }
    }

    LaunchedEffect(exoPlayer.isPlaying, endMs) {
        while (exoPlayer.isPlaying) {
            if (exoPlayer.currentPosition >= endMs) exoPlayer.pause()
            delay(120L)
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
                modifier = Modifier.fillMaxWidth().testTag("pick_audio_trim")
            ) {
                Icon(Icons.Filled.AudioFile, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "انتخاب فایل صوتی برای برش", "Select Audio to Trim"))
            }
        }

        if (selectedUri != null) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    if (waveform.isNotEmpty()) {
                        Canvas(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(86.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Color.Black.copy(alpha = 0.25f))
                                .padding(horizontal = 6.dp, vertical = 8.dp)
                        ) {
                            val barW = size.width / (waveform.size * 1.6f)
                            val gap = barW * 0.6f
                            val startFrac = startMs.toFloat() / durationMs.coerceAtLeast(1L)
                            val endFrac = endMs.toFloat() / durationMs.coerceAtLeast(1L)
                            waveform.forEachIndexed { idx, amp ->
                                val x = idx * (barW + gap)
                                val frac = idx.toFloat() / waveform.size
                                val active = frac in startFrac..endFrac
                                val barH = (amp * size.height).coerceAtLeast(6f)
                                drawRoundRect(
                                    color = if (active) NinePalette.EmeraldAccent else Color.Gray.copy(alpha = 0.45f),
                                    topLeft = Offset(x, (size.height - barH) / 2f),
                                    size = Size(barW, barH),
                                    cornerRadius = CornerRadius(4f, 4f)
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                    }
                    Text(
                        text = "${FormatUtils.formatDurationMs(startMs)}  —  ${FormatUtils.formatDurationMs(endMs)}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.titleMedium,
                        color = NinePalette.CyanAccent
                    )
                    RangeSlider(
                        value = startMs.toFloat()..endMs.toFloat().coerceAtLeast(startMs.toFloat() + 100f),
                        onValueChange = { r ->
                            val s = r.start.toLong().coerceIn(0L, durationMs - 200L)
                            val e = r.endInclusive.toLong().coerceIn(s + 200L, durationMs)
                            startMs = s; endMs = e
                            startText = s.toString(); endText = e.toString()
                        },
                        valueRange = 0f..durationMs.toFloat().coerceAtLeast(1000f)
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = startText,
                            onValueChange = { t ->
                                startText = t.filter { it.isDigit() }
                                val v = startText.toLongOrNull()
                                if (v != null && v in 0L until (endMs - 200L)) startMs = v
                            },
                            label = { Text(tr(lang, "شروع (ms)", "Start (ms)")) },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = endText,
                            onValueChange = { t ->
                                endText = t.filter { it.isDigit() }
                                val v = endText.toLongOrNull()
                                if (v != null && v in (startMs + 200L)..durationMs) endMs = v
                            },
                            label = { Text(tr(lang, "پایان (ms)", "End (ms)")) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { exoPlayer.seekTo(startMs); exoPlayer.play() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(tr(lang, "پخش محدوده", "Play Range"))
                        }
                        OutlinedButton(
                            onClick = { exoPlayer.pause() },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Stop, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(tr(lang, "توقف", "Stop"))
                        }
                    }
                }
            }

            item {
                PrimaryStudioButton(
                    text = tr(lang, "برش دقیق و ذخیره صوت (M4A)", "Trim & Save Audio (M4A)"),
                    icon = Icons.Filled.ContentCut,
                    enabled = endMs > startMs + 200L && opState !is OperationState.Processing,
                    testTag = "run_audio_trim_button"
                ) {
                    val uri = selectedUri ?: return@PrimaryStudioButton
                    scope.launch {
                        val opId = OperationManager.start("برش موسیقی", "Trimming Audio")
                        val tempPcm = storage.createTempWorkFile("atrim_", "pcm")
                        val tempOut = storage.createTempWorkFile("atrim_out_", "m4a")
                        opState = OperationState.Processing(0.2f, "در حال برش صوت...", "Trimming audio...")
                        try {
                            pcmEngine.decodeToPcmFile(uri, tempPcm, startMs, endMs) { p ->
                                opState = OperationState.Processing(p * 0.6f, "استخراج محدوده...", "Slicing ${(p * 100).roundToInt()}%...")
                            }
                            pcmEngine.encodePcmToFormat(tempPcm, tempOut, AudioOutputFormat.M4A) { p ->
                                opState = OperationState.Processing(0.6f + p * 0.4f, "ذخیره فایل...", "Encoding ${(p * 100).roundToInt()}%...")
                            }
                            val saved = storage.saveFileToNineTools(
                                tempOut, StorageCategory.MUSIC, "trim",
                                "${fileName.substringBeforeLast('.')}_trim", "m4a", "audio/mp4"
                            )
                            historyRepository.recordSuccess(ToolCategory.MUSIC.id, "برش موسیقی", "Audio Trimmer", fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes)
                            opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "فایل برش‌خورده ذخیره شد", "Trimmed audio saved")
                        } catch (t: Throwable) {
                            opState = OperationState.Error(t.toAppError())
                        } finally {
                            tempPcm.delete(); tempOut.delete()
                            OperationManager.finish(opId)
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
fun AudioMixerScreen(
    pcmEngine: AudioPcmEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    onOpenOutput: (SavedOutput) -> Unit,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clips = remember { mutableStateListOf<AudioMixClip>() }
    var outputFormat by remember { mutableStateOf(AudioOutputFormat.M4A) }
    var qualityPreset by remember { mutableStateOf(QualityPreset.HIGH) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }
    val supportedFormats = remember {
        AudioOutputFormat.entries.filter { pcmEngine.hasHardwareOrPlatformEncoder(it.mimeType) }
    }

    val exoPlayer = remember { ExoPlayer.Builder(context).build() }
    DisposableEffect(Unit) { onDispose { exoPlayer.release() } }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        uris.forEach { uri ->
            clips.add(AudioMixClip(uri, storage.readInputMeta(uri).displayName))
        }
        opState = OperationState.Idle
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { picker.launch(arrayOf("audio/*")) },
                    modifier = Modifier.weight(1f).testTag("pick_audio_mix")
                ) {
                    Icon(Icons.Filled.LibraryMusic, contentDescription = null)
                    Spacer(Modifier.width(6.dp))
                    Text(tr(lang, "افزودن آهنگ‌ها", "Add Audio Tracks"))
                }
                OutlinedButton(
                    onClick = {
                        if (clips.isNotEmpty()) {
                            exoPlayer.setMediaItems(clips.map { MediaItem.fromUri(it.uri) })
                            exoPlayer.prepare()
                            exoPlayer.play()
                        }
                    },
                    enabled = clips.isNotEmpty()
                ) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = "Preview")
                }
            }
        }

        items(clips.size) { idx ->
            val clip = clips[idx]
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("#${idx + 1}  ${clip.displayName}", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = {
                        if (idx > 0) { val t = clips[idx - 1]; clips[idx - 1] = clips[idx]; clips[idx] = t }
                    }, enabled = idx > 0) { Icon(Icons.Filled.ArrowUpward, contentDescription = "Up") }
                    IconButton(onClick = {
                        if (idx < clips.lastIndex) { val t = clips[idx + 1]; clips[idx + 1] = clips[idx]; clips[idx] = t }
                    }, enabled = idx < clips.lastIndex) { Icon(Icons.Filled.ArrowDownward, contentDescription = "Down") }
                    IconButton(onClick = { clips.removeAt(idx) }) { Icon(Icons.Filled.Delete, contentDescription = "Delete") }
                }
                Text(tr(lang, "تکرار: ${clip.repeatCount} بار", "Repeat: ${clip.repeatCount}x"), style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = clip.repeatCount.toFloat(),
                    onValueChange = { clips[idx] = clip.copy(repeatCount = it.roundToInt().coerceIn(1, 5)) },
                    valueRange = 1f..5f,
                    steps = 3
                )
                Text(
                    text = if (clip.gapAfterMs == 0L) tr(lang, "فاصله بعدی: بدون فاصله (Gapless)", "Gap After: Gapless (0s)")
                    else tr(lang, "فاصله بعدی: ${clip.gapAfterMs / 1000f} ثانیه", "Gap After: ${clip.gapAfterMs / 1000f}s"),
                    style = MaterialTheme.typography.bodySmall
                )
                Slider(
                    value = clip.gapAfterMs.toFloat(),
                    onValueChange = { clips[idx] = clip.copy(gapAfterMs = (it / 500f).roundToInt() * 500L) },
                    valueRange = 0f..5000f
                )
                Text(tr(lang, "ولوم صدا: ${(clip.volumeGain * 100).roundToInt()}٪", "Volume Gain: ${(clip.volumeGain * 100).roundToInt()}%"), style = MaterialTheme.typography.bodySmall)
                Slider(
                    value = clip.volumeGain,
                    onValueChange = { clips[idx] = clip.copy(volumeGain = it) },
                    valueRange = 0.2f..2.0f
                )
            }
        }

        if (clips.isNotEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(tr(lang, "فرمت خروجی", "Output Format"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        supportedFormats.forEach { fmt ->
                            FilterChip(selected = outputFormat == fmt, onClick = { outputFormat = fmt }, label = { Text(fmt.label) })
                        }
                    }
                    if (outputFormat != AudioOutputFormat.WAV && outputFormat != AudioOutputFormat.FLAC) {
                        Spacer(Modifier.height(10.dp))
                        QualityPresetSelector(selected = qualityPreset, onSelect = { qualityPreset = it })
                    }
                }
            }
            item {
                PrimaryStudioButton(
                    text = tr(lang, "ادغام و ساخت ریمیکس نهایی", "Merge & Export Remix"),
                    icon = Icons.Filled.Save,
                    enabled = opState !is OperationState.Processing,
                    testTag = "run_audio_mix_button"
                ) {
                    scope.launch {
                        val opId = OperationManager.start("ادغام و ریمیکس", "Mixing Audio")
                        val workDir = File(context.cacheDir, "nt_mix_${System.currentTimeMillis()}").apply { mkdirs() }
                        val outTemp = storage.createTempWorkFile("amix_", outputFormat.ext)
                        val bitrateBps = when (qualityPreset) {
                            QualityPreset.LOW -> 96_000
                            QualityPreset.MEDIUM -> 160_000
                            QualityPreset.HIGH -> 256_000
                            QualityPreset.ORIGINAL -> 320_000
                        }
                        opState = OperationState.Processing(0.05f, "در حال پردازش ترک‌ها...", "Mixing audio tracks...")
                        try {
                            pcmEngine.mergeAndMixClipsToFile(
                                clips = clips.toList(),
                                outFile = outTemp,
                                outputFormat = outputFormat,
                                bitrateBps = bitrateBps,
                                tempWorkDir = workDir
                            ) { p ->
                                opState = OperationState.Processing(p, "ادغام ${(p * 100).roundToInt()}%...", "Mixing ${(p * 100).roundToInt()}%...")
                            }
                            val saved = storage.saveFileToNineTools(
                                outTemp, StorageCategory.MUSIC, "remix",
                                "remix_${clips.size}_tracks", outputFormat.ext, outputFormat.mimeType
                            )
                            historyRepository.recordSuccess(ToolCategory.MUSIC.id, "ریمیکس و ادغام صوت", "Audio Mixer", "${clips.size} clips", saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes)
                            opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "ریمیکس نهایی ذخیره شد", "Remix exported")
                        } catch (t: Throwable) {
                            opState = OperationState.Error(t.toAppError())
                        } finally {
                            outTemp.delete(); workDir.deleteRecursively()
                            OperationManager.finish(opId)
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
fun AudioSpeedScreen(
    media3: Media3Pipeline,
    pcmEngine: AudioPcmEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    onOpenOutput: (SavedOutput) -> Unit,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("") }
    var origDurationMs by remember { mutableStateOf(0L) }
    var speed by remember { mutableFloatStateOf(1.25f) }
    var preservePitch by remember { mutableStateOf(true) }
    var qualityPreset by remember { mutableStateOf(QualityPreset.HIGH) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val exoPlayer = remember { ExoPlayer.Builder(context).build() }
    DisposableEffect(Unit) { onDispose { exoPlayer.release() } }

    LaunchedEffect(speed, preservePitch) {
        exoPlayer.playbackParameters = PlaybackParameters(speed, if (preservePitch) 1f else speed)
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selectedUri = uri
            fileName = storage.readInputMeta(uri).displayName
            opState = OperationState.Idle
            exoPlayer.setMediaItem(MediaItem.fromUri(uri))
            exoPlayer.prepare()
            scope.launch(Dispatchers.IO) {
                origDurationMs = runCatching { pcmEngine.inspectAudio(uri).durationMs }.getOrDefault(0L)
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
                onClick = { picker.launch(arrayOf("audio/*")) },
                modifier = Modifier.fillMaxWidth().testTag("pick_audio_speed")
            ) {
                Icon(Icons.Filled.AudioFile, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "انتخاب فایل صوتی", "Select Audio File"))
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = tr(lang, "سرعت پخش: ${String.format("%.2fx", speed)}", "Playback Speed: ${String.format("%.2fx", speed)}"),
                    fontFamily = JetBrainsMonoFontFamily,
                    style = MaterialTheme.typography.titleLarge,
                    color = NinePalette.CyanAccent
                )
                Slider(value = speed, onValueChange = { speed = it }, valueRange = 0.5f..20.0f)
                if (origDurationMs > 0L) {
                    val estMs = (origDurationMs / speed).toLong()
                    Text(
                        text = tr(
                            lang,
                            "مدت اصلی: ${FormatUtils.formatDurationMs(origDurationMs)}  →  تخمین خروجی: ${FormatUtils.formatDurationMs(estMs)}",
                            "Original: ${FormatUtils.formatDurationMs(origDurationMs)}  →  Est. Output: ${FormatUtils.formatDurationMs(estMs)}"
                        ),
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                Spacer(Modifier.height(8.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(tr(lang, "حفظ گام صدا (Preserve Pitch)", "Preserve Pitch (Sonic)"), style = MaterialTheme.typography.bodyMedium)
                    Switch(checked = preservePitch, onCheckedChange = { preservePitch = it })
                }
                if (speed > 4.0f) {
                    Text(
                        text = tr(
                            lang,
                            "نکته: در سرعت‌های بالای 4x، ممکن است کیفیت و وضوح گفتار یا موسیقی طبق محدودیت پردازشگر Sonic کاهش یابد.",
                            "Note: Above 4x speed, speech/music clarity naturally degrades due to extreme time-compression."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = NinePalette.AmberAccent
                    )
                }
                if (selectedUri != null) {
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(onClick = { exoPlayer.play() }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(tr(lang, "پیش‌نمایش", "Preview"))
                        }
                        OutlinedButton(onClick = { exoPlayer.pause() }, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Filled.Stop, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text(tr(lang, "توقف", "Stop"))
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                QualityPresetSelector(selected = qualityPreset, onSelect = { qualityPreset = it })
            }
        }

        item {
            PrimaryStudioButton(
                text = tr(lang, "تغییر سرعت و ذخیره فایل (M4A)", "Apply Speed & Save (M4A)"),
                icon = Icons.Filled.Speed,
                enabled = selectedUri != null && opState !is OperationState.Processing,
                testTag = "run_audio_speed_button"
            ) {
                val uri = selectedUri ?: return@PrimaryStudioButton
                scope.launch {
                    val opId = OperationManager.start("تغییر سرعت صوت", "Changing Audio Speed")
                    val tempOut = storage.createTempWorkFile("aspeed_", "m4a")
                    val bitrateBps = when (qualityPreset) {
                        QualityPreset.LOW -> 96_000
                        QualityPreset.MEDIUM -> 160_000
                        QualityPreset.HIGH -> 256_000
                        QualityPreset.ORIGINAL -> 320_000
                    }
                    opState = OperationState.Processing(0.15f, "در حال تغییر سرعت با Sonic...", "Processing speed ${String.format("%.2fx", speed)}...")
                    try {
                        media3.exportAudioWithSpeed(uri, tempOut, speed, preservePitch, bitrateBps = bitrateBps) { p ->
                            opState = OperationState.Processing(p, "در حال پردازش ${(p * 100).roundToInt()}%...", "Exporting ${(p * 100).roundToInt()}%...")
                        }
                        val saved = storage.saveFileToNineTools(
                            tempOut, StorageCategory.MUSIC, "speed",
                            "${fileName.substringBeforeLast('.')}_${String.format("%.1fx", speed)}", "m4a", "audio/mp4"
                        )
                        historyRepository.recordSuccess(ToolCategory.MUSIC.id, "تغییر سرعت صوت (${String.format("%.2fx", speed)})", "Audio Speed (${String.format("%.2fx", speed)})", fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes)
                        opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "فایل با سرعت جدید ذخیره شد", "Speed-adjusted audio saved")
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
fun AiAudioToTextScreen(
    pcmEngine: AudioPcmEngine,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    aiServiceManager: AiServiceManager,
    onOpenAiGuide: () -> Unit,
    onOpenOutput: (SavedOutput) -> Unit,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var selectedUri by remember { mutableStateOf<Uri?>(null) }
    var fileName by remember { mutableStateOf("") }
    var songTitleHint by remember { mutableStateOf("") }
    var userOwnedSpeechMode by remember { mutableStateOf(true) }
    var resultText by remember { mutableStateOf("") }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }
    val hasKey = aiServiceManager.keyStore.hasKeyFlow.collectAsState().value

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            selectedUri = uri
            fileName = storage.readInputMeta(uri).displayName
            resultText = ""
            opState = OperationState.Idle
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        if (!hasKey) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth(), borderColor = NinePalette.AmberAccent.copy(alpha = 0.6f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.VpnKey, contentDescription = null, tint = NinePalette.AmberAccent, modifier = Modifier.size(18.dp))
                        Text(
                            text = tr(lang, "برای تبدیل صوت به متن کلید Gemini API را تنظیم کنید.", "Configure your Gemini API key to transcribe audio."),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = onOpenAiGuide, modifier = Modifier.fillMaxWidth()) {
                        Text(tr(lang, "تنظیم کلید Gemini API", "Configure Gemini API Key"))
                    }
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = userOwnedSpeechMode,
                        onClick = { userOwnedSpeechMode = true },
                        label = { Text(tr(lang, "صوت شخصی / گفتار", "Speech Transcribe")) }
                    )
                    FilterChip(
                        selected = !userOwnedSpeechMode,
                        onClick = { userOwnedSpeechMode = false },
                        label = { Text(tr(lang, "تحلیل و خلاصه آهنگ", "Music Analysis")) }
                    )
                }
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { picker.launch(arrayOf("audio/*")) },
                    modifier = Modifier.fillMaxWidth().testTag("pick_audio_ai_text")
                ) {
                    Icon(Icons.Filled.AudioFile, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(if (fileName.isBlank()) tr(lang, "انتخاب فایل صوتی", "Select Audio File") else fileName)
                }
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = songTitleHint,
                    onValueChange = { songTitleHint = it },
                    label = { Text(tr(lang, "نام آهنگ یا موضوع (اختیاری)", "Song Title or Topic (Optional)")) },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        item {
            PrimaryStudioButton(
                text = tr(lang, "تحلیل و تبدیل صوت به متن", "Process Audio with AI"),
                icon = Icons.Filled.GraphicEq,
                enabled = hasKey && (selectedUri != null || songTitleHint.isNotBlank()) && opState !is OperationState.Processing,
                testTag = "run_ai_audio_text_button"
            ) {
                scope.launch {
                    val opId = OperationManager.start("صوت به متن AI", "AI Audio to Text")
                    opState = OperationState.Processing(0.30f, "آماده‌سازی صوت...", "Preparing audio for Gemini...")
                    try {
                        val parts = if (selectedUri != null) {
                            val uri = selectedUri!!
                            val meta = storage.readInputMeta(uri)
                            val temp = storage.copyUriToTempFile(uri, "ai_aud_", meta.extension)
                            try {
                                val rawSize = temp.length()
                                if (rawSize > 15L * 1024L * 1024L) {
                                    // Compress large audio cleanly to speech-optimized 16 kHz mono M4A so Gemini inline payload succeeds
                                    opState = OperationState.Processing(0.35f, "فشرده‌سازی صوت حجیم...", "Compressing large audio...")
                                    val tempPcm = storage.createTempWorkFile("ai_pcm_", "pcm")
                                    val tempM4a = storage.createTempWorkFile("ai_opt_", "m4a")
                                    try {
                                        pcmEngine.decodeToPcmFile(uri, tempPcm, targetSampleRate = 16000, targetChannels = 1)
                                        pcmEngine.encodePcmToFormat(
                                            pcmFile = tempPcm,
                                            outFile = tempM4a,
                                            outputFormat = AudioOutputFormat.M4A,
                                            sampleRate = 16000,
                                            channels = 1,
                                            bitrateBps = 48_000
                                        )
                                        listOf("audio/mp4" to tempM4a.readBytes())
                                    } finally {
                                        tempPcm.delete()
                                        tempM4a.delete()
                                    }
                                } else {
                                    listOf((meta.mimeType.ifBlank { "audio/mpeg" }) to temp.readBytes())
                                }
                            } finally {
                                temp.delete()
                            }
                        } else emptyList()

                        opState = OperationState.Processing(0.65f, "ارسال و تحلیل با Gemini...", "Analyzing with Gemini...")
                        val prompt = AiPromptTemplates.audioToTextInstruction(userOwnedSpeechMode, songTitleHint)
                        val res = aiServiceManager.generateText(prompt, parts)
                        res.fold(
                            onSuccess = { txt ->
                                resultText = txt
                                opState = OperationState.Idle
                            },
                            onFailure = { t -> opState = OperationState.Error(aiServiceManager.toAppError(t)) }
                        )
                    } catch (t: Throwable) {
                        opState = OperationState.Error(aiServiceManager.toAppError(t))
                    } finally {
                        OperationManager.finish(opId)
                    }
                }
            }
        }

        if (resultText.isNotBlank()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = resultText,
                        onValueChange = { resultText = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 5
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                cm.setPrimaryClip(ClipData.newPlainText("Transcript", resultText))
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr(lang, "کپی", "Copy"))
                        }
                        Button(
                            onClick = {
                                scope.launch {
                                    val base = fileName.substringBeforeLast('.').ifBlank { "audio_text" }
                                    val saved = storage.saveBytesToNineTools(
                                        resultText.toByteArray(), StorageCategory.MUSIC, "transcription",
                                        "${base}_transcript", "txt", "text/plain"
                                    )
                                    historyRepository.recordSuccess(ToolCategory.MUSIC.id, "صوت به متن AI", "AI Audio to Text", fileName.ifBlank { songTitleHint }, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes)
                                    opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "متن در پوشه transcription ذخیره شد", "Transcript saved")
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Filled.Save, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(tr(lang, "ذخیره TXT", "Save TXT"))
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
