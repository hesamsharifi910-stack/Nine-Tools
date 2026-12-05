package com.nine.tools.feature.videos

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Color as AndroidColor
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.view.ViewGroup
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.ClosedCaption
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MergeType
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material.icons.filled.VideoLibrary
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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.nine.tools.core.ai.AiPromptTemplates
import com.nine.tools.core.ai.AiServiceManager
import com.nine.tools.core.common.AppError
import com.nine.tools.core.common.FormatUtils
import com.nine.tools.core.common.LocalAppLanguage
import com.nine.tools.core.common.OperationManager
import com.nine.tools.core.common.OperationState
import com.nine.tools.core.common.QualityPreset
import com.nine.tools.core.common.ToolCategory
import com.nine.tools.core.common.tr
import com.nine.tools.core.database.HistoryRepository
import com.nine.tools.core.media.AudioOutputFormat
import com.nine.tools.core.media.AudioPcmEngine
import com.nine.tools.core.media.Media3Pipeline
import com.nine.tools.core.media.SubtitleBurnInStyle
import com.nine.tools.core.media.SubtitleCue
import com.nine.tools.core.media.VideoFileInfo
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.nio.ByteBuffer
import kotlin.math.roundToInt

private enum class VideoFormatOption(val label: String, val videoMime: String, val audioMime: String, val ext: String, val fileMime: String) {
    MP4_H264("MP4 (H.264/AAC)", MimeTypes.VIDEO_H264, MimeTypes.AUDIO_AAC, "mp4", "video/mp4"),
    MKV_H264("MKV (H.264/AAC)", MimeTypes.VIDEO_H264, MimeTypes.AUDIO_AAC, "mkv", "video/x-matroska"),
    MP4_HEVC("MP4 (H.265/HEVC)", MimeTypes.VIDEO_H265, MimeTypes.AUDIO_AAC, "mp4", "video/mp4"),
    WEBM_VP9("WebM (VP9/Opus)", MimeTypes.VIDEO_VP9, MimeTypes.AUDIO_OPUS, "webm", "video/webm")
}

private fun QualityPreset.videoBitrateBps(): Int = when (this) {
    QualityPreset.LOW -> 2_200_000
    QualityPreset.MEDIUM -> 5_000_000
    QualityPreset.HIGH -> 10_000_000
    QualityPreset.ORIGINAL -> 18_000_000
}

private fun QualityPreset.audioBitrateKbps(): Float = when (this) {
    QualityPreset.LOW -> 96f
    QualityPreset.MEDIUM -> 160f
    QualityPreset.HIGH -> 256f
    QualityPreset.ORIGINAL -> 320f
}

@Composable
fun VideoConverterScreen(
    media3: Media3Pipeline,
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
    var videoInfo by remember { mutableStateOf<VideoFileInfo?>(null) }
    var selectedFmt by remember { mutableStateOf(VideoFormatOption.MP4_H264) }
    var qualityPreset by remember { mutableStateOf(defaultQuality) }
    var targetHeight by remember { mutableStateOf<Int?>(null) }
    var targetFps by remember { mutableStateOf<Int?>(null) }
    var activeJob by remember { mutableStateOf<Job?>(null) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedUri = uri
            val meta = storage.readInputMeta(uri)
            fileName = meta.displayName
            fileSize = meta.sizeBytes
            opState = OperationState.Idle
            scope.launch(Dispatchers.IO) {
                videoInfo = runCatching { media3.inspectVideo(uri) }.getOrNull()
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
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                    modifier = Modifier.fillMaxWidth().testTag("pick_video_convert")
                ) {
                    Icon(Icons.Filled.VideoLibrary, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(tr(lang, "انتخاب ویدئو", "Select Video"))
                }
                videoInfo?.let { info ->
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "$fileName • ${FormatUtils.formatFileSize(fileSize)}\n${info.width}×${info.height} • ${FormatUtils.formatDurationMs(info.durationMs)} • ${info.mimeType}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = NinePalette.CyanAccent
                    )
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(tr(lang, "فرمت و کدک خروجی", "Output Format & Codec"), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    VideoFormatOption.entries.forEach { fmt ->
                        val supported = media3.isEncoderSupported(fmt.videoMime) &&
                            (fmt != VideoFormatOption.WEBM_VP9 || media3.isEncoderSupported(MimeTypes.AUDIO_OPUS))
                        if (supported) {
                            FilterChip(
                                selected = selectedFmt == fmt,
                                onClick = { selectedFmt = fmt },
                                label = { Text(fmt.label) }
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                QualityPresetSelector(
                    selected = qualityPreset,
                    onSelect = { qualityPreset = it }
                )
                Spacer(Modifier.height(10.dp))
                Text(tr(lang, "رزولوشن خروجی", "Output Resolution"), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(null to tr(lang, "اصلی", "Original"), 1080 to "1080p", 720 to "720p", 480 to "480p").forEach { (h, lbl) ->
                        FilterChip(selected = targetHeight == h, onClick = { targetHeight = h }, label = { Text(lbl) })
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(tr(lang, "نرخ فریم (FPS)", "Frame Rate (FPS)"), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(null to tr(lang, "اصلی", "Original"), 24 to "24 fps", 30 to "30 fps", 60 to "60 fps").forEach { (fps, lbl) ->
                        FilterChip(selected = targetFps == fps, onClick = { targetFps = fps }, label = { Text(lbl) })
                    }
                }
            }
        }

        item {
            PrimaryStudioButton(
                text = tr(lang, "تبدیل و ذخیره ویدئو", "Convert & Save Video"),
                icon = Icons.Filled.SwapHoriz,
                enabled = selectedUri != null && opState !is OperationState.Processing,
                testTag = "run_video_convert_button"
            ) {
                val uri = selectedUri ?: return@PrimaryStudioButton
                if (!media3.isEncoderSupported(selectedFmt.videoMime)) {
                    opState = OperationState.Error(AppError.UnsupportedFormat(selectedFmt.label))
                    return@PrimaryStudioButton
                }
                activeJob = scope.launch {
                    val opId = OperationManager.start("تبدیل فرمت ویدئو", "Converting Video", coroutineContext[Job])
                    val tempOut = storage.createTempWorkFile("vid_conv_", selectedFmt.ext)
                    val tempMp4 = if (selectedFmt == VideoFormatOption.MKV_H264) storage.createTempWorkFile("vid_mkv_tmp_", "mp4") else null
                    opState = OperationState.Processing(0.05f, "شروع تبدیل ویدئو...", "Transcoding video...")
                    try {
                        val bitrateBps = qualityPreset.videoBitrateBps()
                        if (selectedFmt == VideoFormatOption.MKV_H264 && tempMp4 != null) {
                            media3.transcodeVideoToMkv(
                                inputUri = uri,
                                outputFile = tempOut,
                                tempMp4File = tempMp4,
                                targetHeight = targetHeight,
                                targetFrameRate = targetFps,
                                targetBitrateBps = bitrateBps
                            ) { p ->
                                OperationManager.updateProgress(opId, p)
                                opState = OperationState.Processing(p, "ساخت فایل MKV...", "Building MKV ${(p * 100).roundToInt()}%...")
                            }
                        } else {
                            media3.transcodeVideo(
                                inputUri = uri,
                                outputFile = tempOut,
                                videoMimeType = selectedFmt.videoMime,
                                audioMimeType = selectedFmt.audioMime,
                                targetHeight = targetHeight,
                                targetFrameRate = targetFps,
                                targetBitrateBps = bitrateBps
                            ) { p ->
                                OperationManager.updateProgress(opId, p)
                                opState = OperationState.Processing(p, "در حال پردازش ویدئو...", "Transcoding ${(p * 100).roundToInt()}%...")
                            }
                        }
                        val saved = storage.saveFileToNineTools(
                            tempOut, StorageCategory.VIDEOS, "convert",
                            "${fileName.substringBeforeLast('.')}_conv", selectedFmt.ext, selectedFmt.fileMime
                        )
                        historyRepository.recordSuccess(
                            ToolCategory.VIDEOS.id, "تبدیل فرمت ویدئو", "Video Converter",
                            fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes
                        )
                        opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "ویدئو تبدیل و ذخیره شد", "Video converted & saved")
                    } catch (t: Throwable) {
                        opState = OperationState.Error(t.toAppError())
                    } finally {
                        tempOut.delete()
                        tempMp4?.delete()
                        OperationManager.finish(opId)
                    }
                }
            }
        }

        item {
            when (val st = opState) {
                is OperationState.Processing -> ProcessingProgressCard(st.progress, st.status(lang)) {
                    activeJob?.cancel()
                }
                is OperationState.Success -> OutputResultCard(st.message(lang), st.outputPath, { onOpenOutput(st.data) }, { onShareOutput(st.data) })
                is OperationState.Error -> ErrorBannerCard(st.error.message(lang)) { opState = OperationState.Idle }
                OperationState.Idle -> Unit
            }
        }
    }
}

@Composable
fun VideoToAudioScreen(
    media3: Media3Pipeline,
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
    var info by remember { mutableStateOf<VideoFileInfo?>(null) }
    var audioFormat by remember { mutableStateOf(AudioOutputFormat.M4A) }
    var qualityPreset by remember { mutableStateOf(QualityPreset.HIGH) }
    var bitrateKbps by remember { mutableFloatStateOf(qualityPreset.audioBitrateKbps()) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedUri = uri
            fileName = storage.readInputMeta(uri).displayName
            opState = OperationState.Idle
            scope.launch(Dispatchers.IO) { info = runCatching { media3.inspectVideo(uri) }.getOrNull() }
        }
    }

    val supportedAudioFormats = remember {
        AudioOutputFormat.entries.filter { pcmEngine.hasHardwareOrPlatformEncoder(it.mimeType) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                    modifier = Modifier.fillMaxWidth().testTag("pick_video_to_audio")
                ) {
                    Icon(Icons.Filled.VideoLibrary, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(tr(lang, "انتخاب ویدئو", "Select Video"))
                }
                info?.let {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "$fileName • ${FormatUtils.formatDurationMs(it.durationMs)} • Audio: ${if (it.hasAudio) "Yes" else "No"}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = NinePalette.CyanAccent
                    )
                }
            }
        }
        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(tr(lang, "فرمت صوتی خروجی", "Output Audio Format"), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    supportedAudioFormats.forEach { fmt ->
                        FilterChip(selected = audioFormat == fmt, onClick = { audioFormat = fmt }, label = { Text(fmt.label) })
                    }
                }
                if (audioFormat != AudioOutputFormat.WAV && audioFormat != AudioOutputFormat.FLAC) {
                    Spacer(Modifier.height(10.dp))
                    QualityPresetSelector(
                        selected = qualityPreset,
                        onSelect = {
                            qualityPreset = it
                            bitrateKbps = it.audioBitrateKbps()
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
                text = tr(lang, "استخراج صوت و ذخیره", "Extract Audio"),
                icon = Icons.Filled.AudioFile,
                enabled = selectedUri != null && info?.hasAudio != false && opState !is OperationState.Processing,
                testTag = "run_video_to_audio_button"
            ) {
                val uri = selectedUri ?: return@PrimaryStudioButton
                scope.launch {
                    val opId = OperationManager.start("استخراج صوت ویدئو", "Extracting Video Audio")
                    val tempAudio = storage.createTempWorkFile("v2a_", audioFormat.ext)
                    val tempPcm = storage.createTempWorkFile("v2a_pcm_", "pcm")
                    opState = OperationState.Processing(0.1f, "در حال استخراج ترک صوتی...", "Extracting audio track...")
                    try {
                        if (audioFormat == AudioOutputFormat.M4A) {
                            media3.extractAudioOnly(uri, tempAudio) { p ->
                                opState = OperationState.Processing(p, "در حال استخراج M4A...", "Extracting ${(p * 100).roundToInt()}%...")
                            }
                        } else {
                            val targetRate = if (audioFormat == AudioOutputFormat.OGG) 48000 else 44100
                            pcmEngine.decodeToPcmFile(uri, tempPcm, targetSampleRate = targetRate) { p ->
                                opState = OperationState.Processing(p * 0.6f, "رمزگشایی صدا...", "Decoding audio...")
                            }
                            pcmEngine.encodePcmToFormat(
                                pcmFile = tempPcm,
                                outFile = tempAudio,
                                outputFormat = audioFormat,
                                sampleRate = targetRate,
                                bitrateBps = bitrateKbps.roundToInt() * 1000
                            ) { p ->
                                opState = OperationState.Processing(0.6f + p * 0.4f, "ساخت فایل ${audioFormat.ext.uppercase()}...", "Encoding ${audioFormat.ext.uppercase()}...")
                            }
                        }
                        val saved = storage.saveFileToNineTools(
                            tempAudio, StorageCategory.VIDEOS, "extract_audio",
                            "${fileName.substringBeforeLast('.')}_audio", audioFormat.ext, audioFormat.mimeType
                        )
                        historyRepository.recordSuccess(
                            ToolCategory.VIDEOS.id, "ویدئو به صوت (${audioFormat.ext.uppercase()})", "Video to Audio (${audioFormat.ext.uppercase()})",
                            fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes
                        )
                        opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "فایل صوتی استخراج شد (${FormatUtils.formatFileSize(saved.sizeBytes)})", "Audio extracted (${FormatUtils.formatFileSize(saved.sizeBytes)})")
                    } catch (t: Throwable) {
                        opState = OperationState.Error(t.toAppError())
                    } finally {
                        tempAudio.delete(); tempPcm.delete()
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
fun VideoTrimmerScreen(
    media3: Media3Pipeline,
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
    var durationMs by remember { mutableLongStateOf(0L) }
    var startMs by remember { mutableLongStateOf(0L) }
    var endMs by remember { mutableLongStateOf(0L) }
    var startText by remember { mutableStateOf("0") }
    var endText by remember { mutableStateOf("0") }
    var isPlaying by remember { mutableStateOf(false) }
    var isRangePreviewActive by remember { mutableStateOf(false) }
    var playbackPosMs by remember { mutableLongStateOf(0L) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val exoPlayer = remember { ExoPlayer.Builder(context).build() }
    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
                if (!playing) isRangePreviewActive = false
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    val pDur = exoPlayer.duration
                    if (pDur != C.TIME_UNSET && pDur > 0L && durationMs <= 1000L) {
                        durationMs = pDur
                        if (endMs <= 1000L || endMs > pDur) {
                            endMs = pDur
                            endText = pDur.toString()
                        }
                    }
                } else if (playbackState == Player.STATE_ENDED) {
                    isRangePreviewActive = false
                    exoPlayer.pause()
                    exoPlayer.seekTo(startMs)
                    playbackPosMs = startMs
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            exoPlayer.release()
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedUri = uri
            fileName = storage.readInputMeta(uri).displayName
            opState = OperationState.Idle
            isRangePreviewActive = false
            exoPlayer.stop()
            exoPlayer.setMediaItem(MediaItem.fromUri(uri))
            exoPlayer.prepare()
            scope.launch(Dispatchers.IO) {
                val info = runCatching { media3.inspectVideo(uri) }.getOrNull()
                val dur = info?.durationMs?.takeIf { it > 0L } ?: 1000L
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    durationMs = dur
                    startMs = 0L
                    endMs = dur
                    playbackPosMs = 0L
                    startText = "0"
                    endText = dur.toString()
                }
            }
        }
    }

    // Enforce selected [startMs, endMs] range whenever previewing or playing
    LaunchedEffect(isPlaying, isRangePreviewActive, startMs, endMs) {
        while (isPlaying) {
            val pos = exoPlayer.currentPosition
            playbackPosMs = pos
            if (isRangePreviewActive && pos >= endMs) {
                isRangePreviewActive = false
                exoPlayer.pause()
                exoPlayer.seekTo(startMs)
                playbackPosMs = startMs
                break
            } else if (!isRangePreviewActive && pos >= endMs) {
                exoPlayer.pause()
                break
            }
            delay(45L)
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                modifier = Modifier.fillMaxWidth().testTag("pick_video_trim")
            ) {
                Icon(Icons.Filled.VideoLibrary, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "انتخاب ویدئو برای برش", "Select Video to Trim"))
            }
        }

        if (selectedUri != null) {
            val safeDuration = durationMs.coerceAtLeast(1000L)
            val safeStart = startMs.coerceIn(0L, (safeDuration - 200L).coerceAtLeast(0L))
            val safeEnd = endMs.coerceIn((safeStart + 200L).coerceAtMost(safeDuration), safeDuration)
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                player = exoPlayer
                                layoutParams = ViewGroup.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(210.dp).clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${FormatUtils.formatDurationMs(safeStart)}  —  ${FormatUtils.formatDurationMs(safeEnd)}",
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.titleMedium,
                            color = NinePalette.CyanAccent
                        )
                        Text(
                            text = FormatUtils.formatDurationMs(playbackPosMs.coerceIn(0L, safeDuration)),
                            fontFamily = JetBrainsMonoFontFamily,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    RangeSlider(
                        value = safeStart.toFloat()..safeEnd.toFloat(),
                        onValueChange = { r ->
                            val s = r.start.toLong().coerceIn(0L, (safeDuration - 200L).coerceAtLeast(0L))
                            val e = r.endInclusive.toLong().coerceIn((s + 200L).coerceAtMost(safeDuration), safeDuration)
                            startMs = s; endMs = e
                            startText = s.toString(); endText = e.toString()
                            if (!isPlaying) {
                                exoPlayer.seekTo(s)
                                playbackPosMs = s
                            }
                        },
                        valueRange = 0f..safeDuration.toFloat()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedTextField(
                            value = startText,
                            onValueChange = { t ->
                                startText = t.filter { it.isDigit() }
                                val v = startText.toLongOrNull()
                                if (v != null && v in 0L until (endMs - 200L)) {
                                    startMs = v
                                }
                            },
                            label = { Text(tr(lang, "شروع (ms)", "Start (ms)")) },
                            modifier = Modifier.weight(1f)
                        )
                        OutlinedTextField(
                            value = endText,
                            onValueChange = { t ->
                                endText = t.filter { it.isDigit() }
                                val v = endText.toLongOrNull()
                                if (v != null && v in (startMs + 200L)..safeDuration) {
                                    endMs = v
                                }
                            },
                            label = { Text(tr(lang, "پایان (ms)", "End (ms)")) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = {
                            if (isPlaying && isRangePreviewActive) {
                                isRangePreviewActive = false
                                exoPlayer.pause()
                            } else {
                                isRangePreviewActive = true
                                exoPlayer.seekTo(safeStart)
                                playbackPosMs = safeStart
                                exoPlayer.playWhenReady = true
                                exoPlayer.play()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().testTag("video_trim_preview_range_button")
                    ) {
                        Icon(
                            imageVector = if (isPlaying && isRangePreviewActive) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                            contentDescription = null
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            if (isPlaying && isRangePreviewActive) {
                                tr(lang, "توقف پیش‌نمایش محدوده", "Stop Range Preview")
                            } else {
                                tr(lang, "پخش محدوده انتخابی", "Preview Selected Range")
                            }
                        )
                    }
                }
            }

            item {
                PrimaryStudioButton(
                    text = tr(lang, "برش واقعی و ذخیره ویدئو", "Trim & Save Video"),
                    icon = Icons.Filled.ContentCut,
                    enabled = safeEnd > safeStart + 200L && opState !is OperationState.Processing,
                    testTag = "run_video_trim_button"
                ) {
                    val uri = selectedUri ?: return@PrimaryStudioButton
                    isRangePreviewActive = false
                    exoPlayer.pause()
                    scope.launch {
                        val opId = OperationManager.start("برش ویدئو", "Trimming Video")
                        val tempOut = storage.createTempWorkFile("vtrim_", "mp4")
                        opState = OperationState.Processing(0.1f, "در حال برش دقیق ویدئو...", "Trimming video...")
                        try {
                            media3.trimVideo(uri, tempOut, safeStart, safeEnd) { p ->
                                opState = OperationState.Processing(p, "در حال برش ${(p * 100).roundToInt()}%...", "Trimming ${(p * 100).roundToInt()}%...")
                            }
                            val saved = storage.saveFileToNineTools(
                                tempOut, StorageCategory.VIDEOS, "trim",
                                "${fileName.substringBeforeLast('.')}_trim", "mp4", "video/mp4"
                            )
                            historyRepository.recordSuccess(ToolCategory.VIDEOS.id, "برش ویدئو", "Video Trimmer", fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes)
                            opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "ویدئوی برش‌خورده ذخیره شد", "Trimmed video saved")
                        } catch (t: Throwable) {
                            opState = OperationState.Error(t.toAppError())
                        } finally {
                            tempOut.delete()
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
fun VideoMetadataScreen(
    media3: Media3Pipeline,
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
    var fileSize by remember { mutableStateOf(0L) }
    var info by remember { mutableStateOf<VideoFileInfo?>(null) }
    var locationEdit by remember { mutableStateOf("") }
    var stripLocation by remember { mutableStateOf(false) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedUri = uri
            val meta = storage.readInputMeta(uri)
            fileName = meta.displayName
            fileSize = meta.sizeBytes
            opState = OperationState.Idle
            scope.launch(Dispatchers.IO) {
                val i = runCatching { media3.inspectVideo(uri) }.getOrNull()
                info = i
                locationEdit = i?.location.orEmpty()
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
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                modifier = Modifier.fillMaxWidth().testTag("pick_video_metadata")
            ) {
                Icon(Icons.Filled.VideoLibrary, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "انتخاب ویدئو برای بررسی اطلاعات", "Select Video to Inspect"))
            }
        }

        info?.let { v ->
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    val rows = listOf(
                        tr(lang, "نام", "Name") to fileName,
                        tr(lang, "فرمت", "Format") to v.mimeType.ifBlank { "—" },
                        tr(lang, "حجم", "Size") to FormatUtils.formatFileSize(fileSize),
                        tr(lang, "مدت", "Duration") to FormatUtils.formatDurationMs(v.durationMs),
                        tr(lang, "ابعاد", "Resolution") to "${v.width} × ${v.height}",
                        tr(lang, "نرخ فریم", "Frame Rate") to "${v.frameRate} fps",
                        tr(lang, "بیت‌ریت", "Bitrate") to "${v.bitrateBps / 1000} kbps",
                        tr(lang, "تاریخ", "Date") to v.date.ifBlank { "—" },
                        tr(lang, "مختصات مکانی", "Location") to v.location.ifBlank { "—" }
                    )
                    rows.forEach { (k, valStr) ->
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(k, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(valStr, fontFamily = JetBrainsMonoFontFamily, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = tr(
                            lang,
                            "توضیح: در کانتینر MP4 از طریق MediaMuxer، امکان تنظیم یا حذف مختصات جغرافیایی (Location) بدون افت کیفیت تصویر وجود دارد؛ سایر فیلدهای اختصاصی کانتینر در برخی فرمت‌ها قابل تغییر نیستند.",
                            "Note: Android MediaMuxer supports lossless remuxing to update or strip MP4 GPS Location tags; other container-locked tags are read-only."
                        ),
                        style = MaterialTheme.typography.bodySmall,
                        color = NinePalette.AmberAccent
                    )
                }
            }

            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    OutlinedTextField(
                        value = locationEdit,
                        onValueChange = { locationEdit = it },
                        label = { Text(tr(lang, "مختصات ISO-6709 (مثال: +35.6892+051.3890/)", "Location ISO-6709 (e.g. +35.6892+051.3890/)")) },
                        enabled = !stripLocation,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    OutlinedButton(onClick = { stripLocation = !stripLocation }, modifier = Modifier.fillMaxWidth()) {
                        Text(if (stripLocation) tr(lang, "حذف موقعیت مکانی فعال است", "Strip GPS Location: ON") else tr(lang, "حذف موقعیت مکانی هنگام ذخیره", "Strip GPS Location on Save"))
                    }
                }
            }

            item {
                PrimaryStudioButton(
                    text = tr(lang, "بازنویسی بدون افت کیفیت (Remux) و ذخیره", "Remux Metadata & Save"),
                    icon = Icons.Filled.Save,
                    enabled = selectedUri != null,
                    testTag = "save_video_metadata_button"
                ) {
                    val uri = selectedUri ?: return@PrimaryStudioButton
                    scope.launch {
                        opState = OperationState.Processing(0.4f, "در حال بازنویسی متادیتا...", "Remuxing MP4 metadata...")
                        val temp = storage.createTempWorkFile("vmeta_", "mp4")
                        try {
                            withContext(Dispatchers.IO) {
                                val extractor = MediaExtractor()
                                extractor.setDataSource(context, uri, null)
                                val muxer = MediaMuxer(temp.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                                if (!stripLocation && locationEdit.isNotBlank()) {
                                    val match = Regex("([+-]\\d+\\.\\d+)([+-]\\d+\\.\\d+)").find(locationEdit)
                                    if (match != null) {
                                        muxer.setLocation(match.groupValues[1].toFloat(), match.groupValues[2].toFloat())
                                    }
                                }
                                val trackMap = mutableMapOf<Int, Int>()
                                var maxBufSize = 256 * 1024
                                for (i in 0 until extractor.trackCount) {
                                    val fmt = extractor.getTrackFormat(i)
                                    val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                                    if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                                        extractor.selectTrack(i)
                                        trackMap[i] = muxer.addTrack(fmt)
                                        if (fmt.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                                            maxBufSize = maxOf(maxBufSize, fmt.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                                        }
                                    }
                                }
                                muxer.start()
                                val buf = ByteBuffer.allocate(maxBufSize)
                                val infoBuf = android.media.MediaCodec.BufferInfo()
                                while (true) {
                                    val trackIdx = extractor.sampleTrackIndex
                                    if (trackIdx < 0) break
                                    val sz = extractor.readSampleData(buf, 0)
                                    if (sz < 0) break
                                    infoBuf.offset = 0
                                    infoBuf.size = sz
                                    infoBuf.presentationTimeUs = extractor.sampleTime
                                    infoBuf.flags = extractor.sampleFlags
                                    trackMap[trackIdx]?.let { muxer.writeSampleData(it, buf, infoBuf) }
                                    extractor.advance()
                                }
                                muxer.stop(); muxer.release()
                                extractor.release()
                            }
                            val saved = storage.saveFileToNineTools(
                                temp, StorageCategory.VIDEOS, "metadata",
                                "${fileName.substringBeforeLast('.')}_meta", "mp4", "video/mp4"
                            )
                            historyRepository.recordSuccess(ToolCategory.VIDEOS.id, "متادیتای ویدئو", "Video Metadata", fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes)
                            opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "فایل با متادیتای جدید ذخیره شد", "Saved with updated metadata")
                        } catch (t: Throwable) {
                            opState = OperationState.Error(t.toAppError())
                        } finally {
                            temp.delete()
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
fun VideoMergerScreen(
    media3: Media3Pipeline,
    storage: NineToolsStorage,
    historyRepository: HistoryRepository,
    onOpenOutput: (SavedOutput) -> Unit,
    onShareOutput: (SavedOutput) -> Unit
) {
    val lang = LocalAppLanguage.current
    val scope = rememberCoroutineScope()
    val clips = remember { mutableStateListOf<Pair<Uri, String>>() }
    var targetHeight by remember { mutableIntStateOf(720) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.PickMultipleVisualMedia(maxItems = 10)
    ) { uris ->
        uris.forEach { uri ->
            clips.add(uri to storage.readInputMeta(uri).displayName)
        }
        opState = OperationState.Idle
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                modifier = Modifier.fillMaxWidth().testTag("pick_videos_merge")
            ) {
                Icon(Icons.Filled.VideoLibrary, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "افزودن کلیپ‌های ویدئو", "Add Video Clips"))
            }
        }

        items(clips.size) { idx ->
            val (_, name) = clips[idx]
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("#${idx + 1}  $name", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = {
                        if (idx > 0) {
                            val tmp = clips[idx - 1]; clips[idx - 1] = clips[idx]; clips[idx] = tmp
                        }
                    }, enabled = idx > 0) { Icon(Icons.Filled.ArrowUpward, contentDescription = "Move up") }
                    IconButton(onClick = {
                        if (idx < clips.lastIndex) {
                            val tmp = clips[idx + 1]; clips[idx + 1] = clips[idx]; clips[idx] = tmp
                        }
                    }, enabled = idx < clips.lastIndex) { Icon(Icons.Filled.ArrowDownward, contentDescription = "Move down") }
                    IconButton(onClick = { clips.removeAt(idx) }) { Icon(Icons.Filled.Delete, contentDescription = "Remove") }
                }
            }
        }

        item {
            GlassCard(modifier = Modifier.fillMaxWidth()) {
                Text(tr(lang, "یکسان‌سازی وضوح خروجی", "Unified Output Resolution"), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(480, 720, 1080).forEach { h ->
                        FilterChip(selected = targetHeight == h, onClick = { targetHeight = h }, label = { Text("${h}p") })
                    }
                }
            }
        }

        item {
            PrimaryStudioButton(
                text = tr(lang, "ادغام ویدئوها (${clips.size} کلیپ)", "Merge Videos (${clips.size} clips)"),
                icon = Icons.Filled.MergeType,
                enabled = clips.size >= 2 && opState !is OperationState.Processing,
                testTag = "run_video_merge_button"
            ) {
                scope.launch {
                    val opId = OperationManager.start("ادغام ویدئوها", "Merging Videos")
                    val tempOut = storage.createTempWorkFile("vmerge_", "mp4")
                    opState = OperationState.Processing(0.1f, "در حال ادغام کلیپ‌ها...", "Merging clips...")
                    try {
                        media3.mergeVideos(clips.map { it.first }, tempOut, targetHeight) { p ->
                            opState = OperationState.Processing(p, "در حال ادغام ${(p * 100).roundToInt()}%...", "Merging ${(p * 100).roundToInt()}%...")
                        }
                        val saved = storage.saveFileToNineTools(
                            tempOut, StorageCategory.VIDEOS, "merge",
                            "merged_${clips.size}_clips", "mp4", "video/mp4"
                        )
                        historyRepository.recordSuccess(ToolCategory.VIDEOS.id, "ادغام ویدئوها", "Video Merger", "${clips.size} clips", saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes)
                        opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "ویدئوها با موفقیت ادغام شدند", "Videos merged successfully")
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
fun AiVideoSubtitleScreen(
    media3: Media3Pipeline,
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
    var videoInfo by remember { mutableStateOf<VideoFileInfo?>(null) }
    var targetSubLang by remember { mutableStateOf("Persian (فارسی)") }
    val cues = remember { mutableStateListOf<SubtitleCue>() }
    var fontSizeSp by remember { mutableFloatStateOf(26f) }
    var subTextColor by remember { mutableIntStateOf(AndroidColor.WHITE) }
    var bottomMargin by remember { mutableFloatStateOf(0.12f) }
    var opState by remember { mutableStateOf<OperationState<SavedOutput>>(OperationState.Idle) }
    val hasKey = aiServiceManager.keyStore.hasKeyFlow.collectAsState().value

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null) {
            selectedUri = uri
            fileName = storage.readInputMeta(uri).displayName
            cues.clear()
            opState = OperationState.Idle
            scope.launch(Dispatchers.IO) {
                val info = runCatching { media3.inspectVideo(uri) }.getOrNull()
                videoInfo = info
                if (info != null && info.durationMs > 60_000L) {
                    opState = OperationState.Error(AppError.DurationLimitExceeded(60))
                }
            }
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
                            text = tr(lang, "برای تولید زیرنویس هوشمند کلید Gemini را وارد کنید.", "Enter your Gemini API key to generate AI subtitles."),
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
            OutlinedButton(
                onClick = { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)) },
                modifier = Modifier.fillMaxWidth().testTag("pick_video_subtitle")
            ) {
                Icon(Icons.Filled.VideoLibrary, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(tr(lang, "انتخاب ویدئو (حداکثر ۶۰ ثانیه)", "Select Video (Max 60s)"))
            }
        }

        videoInfo?.let { info ->
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "$fileName • ${FormatUtils.formatDurationMs(info.durationMs)} • ${info.width}×${info.height}",
                        fontFamily = JetBrainsMonoFontFamily,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (info.durationMs <= 60_000L) NinePalette.EmeraldAccent else NinePalette.RoseError
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("Persian (فارسی)", "English", "Same as Spoken Language").forEach { l ->
                            FilterChip(selected = targetSubLang == l, onClick = { targetSubLang = l }, label = { Text(l) })
                        }
                    }
                }
            }

            if (info.durationMs <= 60_000L) {
                item {
                    PrimaryStudioButton(
                        text = tr(lang, "تولید زیرنویس زمان‌بندی‌شده با AI", "Generate AI Subtitles"),
                        icon = Icons.Filled.ClosedCaption,
                        enabled = hasKey && opState !is OperationState.Processing,
                        testTag = "generate_subtitles_button"
                    ) {
                        val uri = selectedUri ?: return@PrimaryStudioButton
                        scope.launch {
                            val opId = OperationManager.start("تولید زیرنویس هوشمند", "Generating AI Subtitles")
                            val tempAudio = storage.createTempWorkFile("sub_aud_", "m4a")
                            opState = OperationState.Processing(0.25f, "استخراج صدای ویدئو...", "Extracting video audio...")
                            try {
                                media3.extractAudioOnly(uri, tempAudio) {}
                                val audioBytes = tempAudio.readBytes()
                                opState = OperationState.Processing(0.6f, "تولید زیرنویس با Gemini...", "Transcribing & timing cues...")
                                val prompt = AiPromptTemplates.videoSubtitleInstruction(targetSubLang)
                                val res = aiServiceManager.generateText(prompt, listOf("audio/mp4" to audioBytes))
                                res.fold(
                                    onSuccess = { srtRaw ->
                                        val parsed = parseSrtToCues(srtRaw)
                                        cues.clear()
                                        cues.addAll(parsed)
                                        opState = OperationState.Idle
                                    },
                                    onFailure = { t -> opState = OperationState.Error(aiServiceManager.toAppError(t)) }
                                )
                            } catch (t: Throwable) {
                                opState = OperationState.Error(t.toAppError())
                            } finally {
                                tempAudio.delete()
                                OperationManager.finish(opId)
                            }
                        }
                    }
                }
            }
        }

        if (cues.isNotEmpty()) {
            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(tr(lang, "ویرایش متن زیرنویس‌ها (${cues.size})", "Edit Subtitle Cues (${cues.size})"), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(6.dp))
                    cues.forEachIndexed { idx, cue ->
                        OutlinedTextField(
                            value = cue.text,
                            onValueChange = { txt -> cues[idx] = cue.copy(text = txt) },
                            label = { Text("${FormatUtils.formatDurationMs(cue.startMs)} → ${FormatUtils.formatDurationMs(cue.endMs)}") },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
                        )
                    }
                }
            }

            item {
                GlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(tr(lang, "سبک بصری برای Burn-in", "Burn-In Subtitle Style"), style = MaterialTheme.typography.titleMedium)
                    Text(tr(lang, "اندازه فونت: ${fontSizeSp.roundToInt()} sp", "Font Size: ${fontSizeSp.roundToInt()} sp"), style = MaterialTheme.typography.bodySmall)
                    Slider(value = fontSizeSp, onValueChange = { fontSizeSp = it }, valueRange = 16f..48f)
                    Text(tr(lang, "فاصله از پایین: ${(bottomMargin * 100).roundToInt()}٪", "Bottom Position: ${(bottomMargin * 100).roundToInt()}%"), style = MaterialTheme.typography.bodySmall)
                    Slider(value = bottomMargin, onValueChange = { bottomMargin = it }, valueRange = 0.05f..0.45f)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(AndroidColor.WHITE to "White", AndroidColor.YELLOW to "Yellow", AndroidColor.CYAN to "Cyan").forEach { (c, lbl) ->
                            FilterChip(selected = subTextColor == c, onClick = { subTextColor = c }, label = { Text(lbl) })
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val srt = buildSrtString(cues)
                                    val saved = storage.saveBytesToNineTools(srt.toByteArray(), StorageCategory.VIDEOS, "subtitles", "${fileName.substringBeforeLast('.')}_sub", "srt", "application/x-subrip")
                                    historyRepository.recordSuccess(ToolCategory.VIDEOS.id, "خروجی SRT", "Export SRT", fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes)
                                    opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "فایل SRT ذخیره شد", "SRT saved")
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("SRT") }
                        OutlinedButton(
                            onClick = {
                                scope.launch {
                                    val vtt = buildVttString(cues)
                                    val saved = storage.saveBytesToNineTools(vtt.toByteArray(), StorageCategory.VIDEOS, "subtitles", "${fileName.substringBeforeLast('.')}_sub", "vtt", "text/vtt")
                                    historyRepository.recordSuccess(ToolCategory.VIDEOS.id, "خروجی VTT", "Export VTT", fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes)
                                    opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "فایل VTT ذخیره شد", "VTT saved")
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("VTT") }
                    }
                    Spacer(Modifier.height(8.dp))
                    PrimaryStudioButton(
                        text = tr(lang, "درج دائمی زیرنویس روی ویدئو (Burn-in)", "Burn Subtitles into Video"),
                        icon = Icons.Filled.Save,
                        enabled = opState !is OperationState.Processing,
                        testTag = "burn_subtitles_button"
                    ) {
                        val uri = selectedUri ?: return@PrimaryStudioButton
                        val info = videoInfo ?: return@PrimaryStudioButton
                        scope.launch {
                            val opId = OperationManager.start("درج زیرنویس", "Burning Subtitles")
                            val tempOut = storage.createTempWorkFile("vsub_", "mp4")
                            opState = OperationState.Processing(0.1f, "در حال درج دائمی زیرنویس...", "Burning subtitles...")
                            try {
                                media3.burnSubtitlesIntoVideo(
                                    inputUri = uri,
                                    outputFile = tempOut,
                                    videoWidth = info.width,
                                    videoHeight = info.height,
                                    cues = cues.toList(),
                                    style = SubtitleBurnInStyle(
                                        fontSizeSp = fontSizeSp,
                                        textColor = subTextColor,
                                        bottomMarginRatio = bottomMargin
                                    )
                                ) { p ->
                                    opState = OperationState.Processing(p, "درج زیرنویس ${(p * 100).roundToInt()}%...", "Burning ${(p * 100).roundToInt()}%...")
                                }
                                val saved = storage.saveFileToNineTools(
                                    tempOut, StorageCategory.VIDEOS, "subtitles",
                                    "${fileName.substringBeforeLast('.')}_subtitled", "mp4", "video/mp4"
                                )
                                historyRepository.recordSuccess(ToolCategory.VIDEOS.id, "درج دائمی زیرنویس", "Burn-in Subtitles", fileName, saved.fileName, saved.displayPath, saved.uri.toString(), saved.mimeType, saved.sizeBytes)
                                opState = OperationState.Success(saved, saved.displayPath, saved.uri.toString(), "ویدئو با زیرنویس دائمی ذخیره شد", "Subtitled video saved")
                            } catch (t: Throwable) {
                                opState = OperationState.Error(t.toAppError())
                            } finally {
                                tempOut.delete()
                                OperationManager.finish(opId)
                            }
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

private fun parseSrtToCues(raw: String): List<SubtitleCue> {
    val clean = raw.replace("```srt", "").replace("```", "").trim()
    val blocks = clean.split(Regex("\\r?\\n\\r?\\n"))
    val result = mutableListOf<SubtitleCue>()
    val timeRegex = Regex("(\\d{2}):(\\d{2}):(\\d{2})[,.](\\d{3})\\s*-->\\s*(\\d{2}):(\\d{2}):(\\d{2})[,.](\\d{3})")
    blocks.forEachIndexed { idx, block ->
        val lines = block.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val timeLineIdx = lines.indexOfFirst { timeRegex.containsMatchIn(it) }
        if (timeLineIdx >= 0) {
            val m = timeRegex.find(lines[timeLineIdx])!!
            val sMs = (m.groupValues[1].toLong() * 3600 + m.groupValues[2].toLong() * 60 + m.groupValues[3].toLong()) * 1000 + m.groupValues[4].toLong()
            val eMs = (m.groupValues[5].toLong() * 3600 + m.groupValues[6].toLong() * 60 + m.groupValues[7].toLong()) * 1000 + m.groupValues[8].toLong()
            val text = lines.drop(timeLineIdx + 1).joinToString("\n")
            if (text.isNotBlank()) {
                result.add(SubtitleCue(idx + 1, sMs, eMs, text))
            }
        }
    }
    return result
}

private fun buildSrtString(cues: List<SubtitleCue>): String = buildString {
    cues.forEachIndexed { idx, c ->
        append(idx + 1).append('\n')
        append(formatSrtTime(c.startMs)).append(" --> ").append(formatSrtTime(c.endMs)).append('\n')
        append(c.text).append("\n\n")
    }
}

private fun buildVttString(cues: List<SubtitleCue>): String = buildString {
    append("WEBVTT\n\n")
    cues.forEachIndexed { idx, c ->
        append(idx + 1).append('\n')
        append(formatSrtTime(c.startMs).replace(',', '.')).append(" --> ").append(formatSrtTime(c.endMs).replace(',', '.')).append('\n')
        append(c.text).append("\n\n")
    }
}

private fun formatSrtTime(ms: Long): String {
    val totalMs = ms.coerceAtLeast(0L)
    val remMs = totalMs % 1000
    val totalSec = totalMs / 1000
    val sec = totalSec % 60
    val min = (totalSec / 60) % 60
    val hr = totalSec / 3600
    return String.format("%02d:%02d:%02d,%03d", hr, min, sec, remMs)
}
