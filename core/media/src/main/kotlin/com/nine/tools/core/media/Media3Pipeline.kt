package com.nine.tools.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.media.MediaCodecList
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.annotation.OptIn
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class VideoFileInfo(
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val bitrateBps: Long,
    val mimeType: String,
    val frameRate: Float,
    val title: String,
    val date: String,
    val location: String,
    val hasAudio: Boolean
)

data class SubtitleCue(
    val index: Int,
    val startMs: Long,
    val endMs: Long,
    val text: String
)

data class SubtitleBurnInStyle(
    val fontSizeSp: Float = 28f,
    val textColor: Int = Color.WHITE,
    val outlineColor: Int = Color.BLACK,
    val bottomMarginRatio: Float = 0.12f,
    val bold: Boolean = true
)

@OptIn(UnstableApi::class)
class Media3Pipeline(private val context: Context) {

    fun inspectVideo(uri: Uri): VideoFileInfo {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
            val mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty()
            val fps = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)?.toFloatOrNull() ?: 30f
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty()
            val date = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE).orEmpty()
            val loc = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION).orEmpty()
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"
            VideoFileInfo(duration, width, height, bitrate, mime, fps, title, date, loc, hasAudio)
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun isEncoderSupported(mimeType: String): Boolean {
        val list = MediaCodecList(MediaCodecList.REGULAR_CODECS)
        return list.codecInfos.any { info ->
            info.isEncoder && info.supportedTypes.any { it.equals(mimeType, ignoreCase = true) }
        }
    }

    suspend fun transcodeVideo(
        inputUri: Uri,
        outputFile: File,
        videoMimeType: String = MimeTypes.VIDEO_H264,
        audioMimeType: String = MimeTypes.AUDIO_AAC,
        targetHeight: Int? = null,
        targetFrameRate: Int? = null,
        onProgress: (Float) -> Unit
    ): ExportResult {
        val mediaItem = MediaItem.fromUri(inputUri)
        val videoEffects = mutableListOf<Effect>()
        if (targetHeight != null && targetHeight > 0) {
            videoEffects.add(Presentation.createForHeight(targetHeight))
        }
        val editedBuilder = EditedMediaItem.Builder(mediaItem)
            .setEffects(Effects(emptyList(), videoEffects))
        if (targetFrameRate != null && targetFrameRate > 0) {
            editedBuilder.setFrameRate(targetFrameRate)
        }
        return runTransformer(
            videoMimeType = videoMimeType,
            audioMimeType = audioMimeType,
            outputFile = outputFile,
            onProgress = onProgress
        ) { transformer ->
            transformer.start(editedBuilder.build(), outputFile.absolutePath)
        }
    }

    suspend fun trimVideo(
        inputUri: Uri,
        outputFile: File,
        startMs: Long,
        endMs: Long,
        onProgress: (Float) -> Unit
    ): ExportResult {
        val mediaItem = MediaItem.Builder()
            .setUri(inputUri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs.coerceAtLeast(0L))
                    .setEndPositionMs(endMs.coerceAtLeast(startMs + 100L))
                    .build()
            )
            .build()
        val edited = EditedMediaItem.Builder(mediaItem).build()
        return runTransformer(
            videoMimeType = MimeTypes.VIDEO_H264,
            audioMimeType = MimeTypes.AUDIO_AAC,
            outputFile = outputFile,
            onProgress = onProgress
        ) { transformer ->
            transformer.start(edited, outputFile.absolutePath)
        }
    }

    suspend fun mergeVideos(
        inputUris: List<Uri>,
        outputFile: File,
        targetHeight: Int = 720,
        onProgress: (Float) -> Unit
    ): ExportResult {
        val items = inputUris.map { uri ->
            val effects = Effects(
                emptyList(),
                listOf(Presentation.createForHeight(targetHeight))
            )
            EditedMediaItem.Builder(MediaItem.fromUri(uri))
                .setEffects(effects)
                .build()
        }
        val sequence = EditedMediaItemSequence(items)
        val composition = Composition.Builder(listOf(sequence)).build()
        return runTransformer(
            videoMimeType = MimeTypes.VIDEO_H264,
            audioMimeType = MimeTypes.AUDIO_AAC,
            outputFile = outputFile,
            onProgress = onProgress
        ) { transformer ->
            transformer.start(composition, outputFile.absolutePath)
        }
    }

    suspend fun extractAudioOnly(
        inputUri: Uri,
        outputFile: File,
        onProgress: (Float) -> Unit
    ): ExportResult {
        val edited = EditedMediaItem.Builder(MediaItem.fromUri(inputUri))
            .setRemoveVideo(true)
            .build()
        return runTransformer(
            videoMimeType = null,
            audioMimeType = MimeTypes.AUDIO_AAC,
            outputFile = outputFile,
            onProgress = onProgress
        ) { transformer ->
            transformer.start(edited, outputFile.absolutePath)
        }
    }

    suspend fun exportAudioWithSpeed(
        inputUri: Uri,
        outputFile: File,
        speed: Float,
        preservePitch: Boolean,
        startMs: Long? = null,
        endMs: Long? = null,
        onProgress: (Float) -> Unit
    ): ExportResult {
        val itemBuilder = MediaItem.Builder().setUri(inputUri)
        if (startMs != null && endMs != null && endMs > startMs) {
            itemBuilder.setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(startMs)
                    .setEndPositionMs(endMs)
                    .build()
            )
        }
        val sonic = SonicAudioProcessor().apply {
            setSpeed(speed.coerceIn(0.5f, 20f))
            setPitch(if (preservePitch) 1.0f else speed.coerceIn(0.5f, 20f))
        }
        val edited = EditedMediaItem.Builder(itemBuilder.build())
            .setRemoveVideo(true)
            .setEffects(Effects(listOf(sonic), emptyList()))
            .build()
        return runTransformer(
            videoMimeType = null,
            audioMimeType = MimeTypes.AUDIO_AAC,
            outputFile = outputFile,
            onProgress = onProgress
        ) { transformer ->
            transformer.start(edited, outputFile.absolutePath)
        }
    }

    suspend fun burnSubtitlesIntoVideo(
        inputUri: Uri,
        outputFile: File,
        videoWidth: Int,
        videoHeight: Int,
        cues: List<SubtitleCue>,
        style: SubtitleBurnInStyle,
        onProgress: (Float) -> Unit
    ): ExportResult {
        val w = videoWidth.coerceAtLeast(360)
        val h = videoHeight.coerceAtLeast(360)
        val dynamicOverlay = object : BitmapOverlay() {
            private var lastCueIndex = -1
            private var cachedBitmap: Bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)

            override fun getBitmap(presentationTimeUs: Long): Bitmap {
                val ms = presentationTimeUs / 1000L
                val active = cues.firstOrNull { ms in it.startMs..it.endMs }
                val idx = active?.index ?: -1
                if (idx != lastCueIndex) {
                    lastCueIndex = idx
                    cachedBitmap.eraseColor(Color.TRANSPARENT)
                    if (active != null && active.text.isNotBlank()) {
                        drawSubtitleOnBitmap(cachedBitmap, active.text, style)
                    }
                }
                return cachedBitmap
            }

            override fun getOverlaySettings(presentationTimeUs: Long): OverlaySettings {
                return OverlaySettings.Builder().build()
            }
        }

        val overlayEffect = OverlayEffect(listOf(dynamicOverlay))
        val edited = EditedMediaItem.Builder(MediaItem.fromUri(inputUri))
            .setEffects(Effects(emptyList(), listOf(overlayEffect)))
            .build()
        return runTransformer(
            videoMimeType = MimeTypes.VIDEO_H264,
            audioMimeType = MimeTypes.AUDIO_AAC,
            outputFile = outputFile,
            onProgress = onProgress
        ) { transformer ->
            transformer.start(edited, outputFile.absolutePath)
        }
    }

    private fun drawSubtitleOnBitmap(target: Bitmap, text: String, style: SubtitleBurnInStyle) {
        val canvas = Canvas(target)
        val densityScale = target.width / 720f
        val textSizePx = (style.fontSizeSp * 1.4f * densityScale).coerceAtLeast(18f)
        val maxWidth = (target.width * 0.86f).toInt().coerceAtLeast(100)

        val fillPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            color = style.textColor
            textSize = textSizePx
            typeface = Typeface.create(Typeface.DEFAULT, if (style.bold) Typeface.BOLD else Typeface.NORMAL)
            textAlign = Paint.Align.LEFT
        }
        val strokePaint = TextPaint(fillPaint).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = (textSizePx * 0.14f).coerceAtLeast(3f)
            color = style.outlineColor
            strokeJoin = Paint.Join.ROUND
        }

        val strokeLayout = StaticLayout.Builder.obtain(text, 0, text.length, strokePaint, maxWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .build()
        val fillLayout = StaticLayout.Builder.obtain(text, 0, text.length, fillPaint, maxWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .build()

        val x = (target.width - maxWidth) / 2f
        val y = (target.height * (1f - style.bottomMarginRatio) - fillLayout.height).coerceAtLeast(24f)

        canvas.save()
        canvas.translate(x, y)
        strokeLayout.draw(canvas)
        fillLayout.draw(canvas)
        canvas.restore()
    }

    private suspend fun runTransformer(
        videoMimeType: String?,
        audioMimeType: String?,
        outputFile: File,
        onProgress: (Float) -> Unit,
        starter: (Transformer) -> Unit
    ): ExportResult = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            val handler = Handler(Looper.getMainLooper())
            val progressHolder = ProgressHolder()
            var finished = false
            var transformerRef: Transformer? = null

            val pollRunnable = object : Runnable {
                override fun run() {
                    if (finished) return
                    val t = transformerRef ?: return
                    val state = t.getProgress(progressHolder)
                    if (state == Transformer.PROGRESS_STATE_AVAILABLE) {
                        onProgress(progressHolder.progress / 100f)
                    }
                    if (state != Transformer.PROGRESS_STATE_NOT_STARTED && !finished) {
                        handler.postDelayed(this, 250L)
                    }
                }
            }

            val builder = Transformer.Builder(context)
            if (videoMimeType != null) builder.setVideoMimeType(videoMimeType)
            if (audioMimeType != null) builder.setAudioMimeType(audioMimeType)
            builder.addListener(object : Transformer.Listener {
                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                    finished = true
                    handler.removeCallbacks(pollRunnable)
                    onProgress(1f)
                    if (cont.isActive) cont.resume(exportResult)
                }

                override fun onError(
                    composition: Composition,
                    exportResult: ExportResult,
                    exportException: ExportException
                ) {
                    finished = true
                    handler.removeCallbacks(pollRunnable)
                    runCatching { outputFile.delete() }
                    if (cont.isActive) cont.resumeWithException(exportException)
                }
            })

            val transformer = builder.build()
            transformerRef = transformer

            cont.invokeOnCancellation {
                finished = true
                handler.removeCallbacks(pollRunnable)
                handler.post {
                    runCatching { transformer.cancel() }
                    runCatching { outputFile.delete() }
                }
            }

            try {
                starter(transformer)
                handler.postDelayed(pollRunnable, 200L)
            } catch (t: Throwable) {
                finished = true
                handler.removeCallbacks(pollRunnable)
                runCatching { outputFile.delete() }
                if (cont.isActive) cont.resumeWithException(t)
            }
        }
    }
}
