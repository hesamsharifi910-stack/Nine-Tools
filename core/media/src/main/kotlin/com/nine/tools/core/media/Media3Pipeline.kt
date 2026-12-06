package com.nine.tools.core.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Typeface
import android.media.MediaCodec
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.Effect
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.Metadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.FrameDropEffect
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.OverlaySettings
import androidx.media3.effect.Presentation
import androidx.media3.muxer.Muxer
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import com.google.common.collect.ImmutableList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import java.nio.ByteBuffer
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
        targetBitrateBps: Int? = null,
        onProgress: (Float) -> Unit
    ): ExportResult {
        val hasAudio = withContext(Dispatchers.IO) {
            runCatching { inspectVideo(inputUri).hasAudio }.getOrDefault(true)
        }
        val mediaItem = MediaItem.fromUri(inputUri)
        val videoEffects = mutableListOf<Effect>()
        if (targetHeight != null && targetHeight > 0) {
            videoEffects.add(Presentation.createForHeight(targetHeight))
        }
        if (targetFrameRate != null && targetFrameRate > 0) {
            videoEffects.add(FrameDropEffect.createDefaultFrameDropEffect(targetFrameRate.toFloat()))
        }
        val editedBuilder = EditedMediaItem.Builder(mediaItem)
            .setEffects(Effects(emptyList(), videoEffects))
        if (!hasAudio) {
            editedBuilder.setRemoveAudio(true)
        }

        val isWebm = videoMimeType == MimeTypes.VIDEO_VP9 || videoMimeType == MimeTypes.VIDEO_VP8
        val effectiveAudioMime = when {
            !hasAudio -> null
            isWebm -> MimeTypes.AUDIO_OPUS
            else -> audioMimeType
        }

        return runTransformer(
            videoMimeType = videoMimeType,
            audioMimeType = effectiveAudioMime,
            targetBitrateBps = targetBitrateBps,
            useWebmMuxer = isWebm,
            outputFile = outputFile,
            onProgress = onProgress
        ) { transformer ->
            transformer.start(editedBuilder.build(), outputFile.absolutePath)
        }
    }

    suspend fun transcodeVideoToMkv(
        inputUri: Uri,
        outputFile: File,
        tempMp4File: File,
        targetHeight: Int? = null,
        targetFrameRate: Int? = null,
        targetBitrateBps: Int? = null,
        onProgress: (Float) -> Unit
    ): ExportResult {
        val res = transcodeVideo(
            inputUri = inputUri,
            outputFile = tempMp4File,
            videoMimeType = MimeTypes.VIDEO_H264,
            audioMimeType = MimeTypes.AUDIO_AAC,
            targetHeight = targetHeight,
            targetFrameRate = targetFrameRate,
            targetBitrateBps = targetBitrateBps
        ) { p ->
            onProgress(p * 0.78f)
        }
        MkvEbmlMuxer.remuxMp4ToMkv(tempMp4File, outputFile) { p ->
            onProgress(0.78f + p * 0.22f)
        }
        onProgress(1f)
        return res
    }

    suspend fun trimVideo(
        inputUri: Uri,
        outputFile: File,
        startMs: Long,
        endMs: Long,
        onProgress: (Float) -> Unit
    ): ExportResult {
        val safeStartMs = startMs.coerceAtLeast(0L)
        val safeEndMs = endMs.coerceAtLeast(safeStartMs + 200L)
        val info = withContext(Dispatchers.IO) {
            runCatching { inspectVideo(inputUri) }.getOrNull()
        }
        val hasAudio = info?.hasAudio ?: true
        val mediaItem = MediaItem.Builder()
            .setUri(inputUri)
            .setClippingConfiguration(
                MediaItem.ClippingConfiguration.Builder()
                    .setStartPositionMs(safeStartMs)
                    .setEndPositionMs(safeEndMs)
                    .setStartsAtKeyFrame(false)
                    .build()
            )
            .build()
        val editedBuilder = EditedMediaItem.Builder(mediaItem)
        if (!hasAudio) editedBuilder.setRemoveAudio(true)

        // When trimming the start of a clip, apply an even-aligned presentation or explicit re-encode
        // when dimensions are odd so Media3 Transformer decodes & clips frames cleanly from safeStartMs.
        val w = info?.width ?: 0
        val h = info?.height ?: 0
        if (w > 0 && h > 0 && (w % 2 != 0 || h % 2 != 0)) {
            val evenH = (h / 2) * 2
            if (evenH >= 2) {
                editedBuilder.setEffects(Effects(emptyList(), listOf(Presentation.createForHeight(evenH))))
            }
        }

        return try {
            runTransformer(
                videoMimeType = MimeTypes.VIDEO_H264,
                audioMimeType = if (hasAudio) MimeTypes.AUDIO_AAC else null,
                outputFile = outputFile,
                onProgress = onProgress
            ) { transformer ->
                transformer.start(editedBuilder.build(), outputFile.absolutePath)
            }
        } catch (t: Throwable) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            trimVideoFrameAccurateFallback(inputUri, outputFile, safeStartMs, safeEndMs, onProgress)
        }
    }

    private suspend fun trimVideoFrameAccurateFallback(
        inputUri: Uri,
        outputFile: File,
        startMs: Long,
        endMs: Long,
        onProgress: (Float) -> Unit
    ): ExportResult = withContext(Dispatchers.IO) {
        if (outputFile.exists()) outputFile.delete()
        val startUs = startMs * 1000L
        val endUs = endMs * 1000L
        val spanUs = (endUs - startUs).coerceAtLeast(1L)

        // First try frame-accurate decode->Surface->H.264 encode for video + exact audio packet copy from startUs.
        val accurateSuccess = runCatching {
            trimVideoDecodeEncodeSurface(inputUri, outputFile, startUs, endUs, spanUs, onProgress)
        }.getOrDefault(false)

        if (accurateSuccess && outputFile.exists() && outputFile.length() > 1024L) {
            onProgress(1f)
            return@withContext ExportResult.Builder().setFileSizeBytes(outputFile.length()).build()
        }

        // Last-resort muxing only if codec surface pipeline is unavailable on device: seek to sync at/after startUs when possible.
        if (outputFile.exists()) outputFile.delete()
        val extractor = MediaExtractor()
        extractor.setDataSource(context, inputUri, null)
        val muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
        var muxerStarted = false
        try {
            val trackMap = HashMap<Int, Int>()
            var videoExtractorTrack = -1
            var maxBufSize = 2 * 1024 * 1024
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                    val dstIdx = muxer.addTrack(fmt)
                    trackMap[i] = dstIdx
                    if (mime.startsWith("video/") && videoExtractorTrack < 0) {
                        videoExtractorTrack = i
                    }
                    if (fmt.containsKey(MediaFormat.KEY_MAX_INPUT_SIZE)) {
                        maxBufSize = maxOf(maxBufSize, fmt.getInteger(MediaFormat.KEY_MAX_INPUT_SIZE))
                    }
                }
            }
            if (trackMap.isEmpty()) throw IllegalStateException("No trimmable video/audio tracks found")

            var effectiveStartUs = startUs
            if (videoExtractorTrack >= 0) {
                extractor.selectTrack(videoExtractorTrack)
                extractor.seekTo(startUs, MediaExtractor.SEEK_TO_NEXT_SYNC)
                val nextSync = extractor.sampleTime
                if (nextSync in startUs until endUs) {
                    effectiveStartUs = nextSync
                } else {
                    extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    val prevSync = extractor.sampleTime
                    effectiveStartUs = if (prevSync >= 0L) prevSync else startUs
                }
                extractor.unselectTrack(videoExtractorTrack)
            }
            trackMap.keys.forEach { extractor.selectTrack(it) }
            extractor.seekTo(effectiveStartUs, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            val retriever = MediaMetadataRetriever()
            runCatching {
                retriever.setDataSource(context, inputUri)
                val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()
                if (rot != null) muxer.setOrientationHint(rot)
            }
            runCatching { retriever.release() }

            muxer.start()
            muxerStarted = true

            val buffer = ByteBuffer.allocateDirect(maxBufSize)
            val info = MediaCodec.BufferInfo()
            var baseTimeUs = -1L
            val finishedTracks = HashSet<Int>()

            while (finishedTracks.size < trackMap.size) {
                val sampleTrack = extractor.sampleTrackIndex
                if (sampleTrack < 0) break
                val dstTrack = trackMap[sampleTrack]
                if (dstTrack == null || finishedTracks.contains(sampleTrack)) {
                    extractor.advance()
                    continue
                }
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) {
                    finishedTracks.add(sampleTrack)
                    extractor.unselectTrack(sampleTrack)
                    continue
                }
                val sampleTime = extractor.sampleTime
                if (sampleTime > endUs) {
                    finishedTracks.add(sampleTrack)
                    extractor.unselectTrack(sampleTrack)
                    continue
                }
                if (sampleTrack != videoExtractorTrack && sampleTime < effectiveStartUs) {
                    extractor.advance()
                    continue
                }
                if (baseTimeUs < 0L) baseTimeUs = sampleTime
                info.offset = 0
                info.size = sampleSize
                info.presentationTimeUs = (sampleTime - baseTimeUs).coerceAtLeast(0L)
                @Suppress("DEPRECATION")
                info.flags = extractor.sampleFlags
                muxer.writeSampleData(dstTrack, buffer, info)
                onProgress(((sampleTime - effectiveStartUs).toFloat() / spanUs).coerceIn(0.05f, 0.96f))
                extractor.advance()
            }
            onProgress(1f)
            ExportResult.Builder().setFileSizeBytes(outputFile.length()).build()
        } finally {
            runCatching { extractor.release() }
            if (muxerStarted) runCatching { muxer.stop() }
            runCatching { muxer.release() }
        }
    }

    private fun trimVideoDecodeEncodeSurface(
        inputUri: Uri,
        outputFile: File,
        startUs: Long,
        endUs: Long,
        spanUs: Long,
        onProgress: (Float) -> Unit
    ): Boolean {
        val videoExtractor = MediaExtractor()
        val audioExtractor = MediaExtractor()
        var decoder: MediaCodec? = null
        var encoder: MediaCodec? = null
        var muxer: MediaMuxer? = null
        var muxerStarted = false

        try {
            videoExtractor.setDataSource(context, inputUri, null)
            var vTrack = -1
            var vFormat: MediaFormat? = null
            var aTrack = -1
            var aFormat: MediaFormat? = null
            for (i in 0 until videoExtractor.trackCount) {
                val fmt = videoExtractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/") && vTrack < 0) {
                    vTrack = i
                    vFormat = fmt
                } else if (mime.startsWith("audio/") && aTrack < 0) {
                    aTrack = i
                    aFormat = fmt
                }
            }
            if (vTrack < 0 || vFormat == null) return false

            val vMime = vFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            val rawW = vFormat.getInteger(MediaFormat.KEY_WIDTH)
            val rawH = vFormat.getInteger(MediaFormat.KEY_HEIGHT)
            val width = (rawW / 2) * 2
            val height = (rawH / 2) * 2
            if (width <= 0 || height <= 0) return false
            val fps = if (vFormat.containsKey(MediaFormat.KEY_FRAME_RATE)) {
                runCatching { vFormat.getInteger(MediaFormat.KEY_FRAME_RATE) }.getOrElse { 30 }
            } else 30

            val encFormat = MediaFormat.createVideoFormat(MimeTypes.VIDEO_H264, width, height).apply {
                setInteger(MediaFormat.KEY_COLOR_FORMAT, android.media.MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
                setInteger(MediaFormat.KEY_BIT_RATE, (width * height * 4).coerceIn(1_500_000, 12_000_000))
                setInteger(MediaFormat.KEY_FRAME_RATE, fps.coerceIn(15, 60))
                setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
            }

            encoder = MediaCodec.createEncoderByType(MimeTypes.VIDEO_H264)
            encoder.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            val inputSurface = encoder.createInputSurface()
            encoder.start()

            decoder = MediaCodec.createDecoderByType(vMime)
            decoder.configure(vFormat, inputSurface, null, 0)
            decoder.start()

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val retriever = MediaMetadataRetriever()
            runCatching {
                retriever.setDataSource(context, inputUri)
                val rot = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull()
                if (rot != null) muxer.setOrientationHint(rot)
            }
            runCatching { retriever.release() }

            videoExtractor.selectTrack(vTrack)
            videoExtractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            var muxVideoTrack = -1
            var muxAudioTrack = -1
            if (aTrack >= 0 && aFormat != null) {
                val addedAudio = runCatching {
                    audioExtractor.setDataSource(context, inputUri, null)
                    audioExtractor.selectTrack(aTrack)
                    audioExtractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
                    muxer.addTrack(aFormat)
                }.getOrDefault(-1)
                muxAudioTrack = addedAudio
            }

            val decInfo = MediaCodec.BufferInfo()
            val encInfo = MediaCodec.BufferInfo()
            var inputDone = false
            var decoderDone = false
            var encoderDone = false

            fun drainEncoder(endOfStream: Boolean) {
                if (endOfStream) encoder.signalEndOfInputStream()
                while (true) {
                    val outIdx = encoder.dequeueOutputBuffer(encInfo, if (endOfStream) 2_000L else 0L)
                    when {
                        outIdx == MediaCodec.INFO_TRY_AGAIN_LATER -> {
                            if (!endOfStream) break
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            if (!muxerStarted) {
                                muxVideoTrack = muxer.addTrack(encoder.outputFormat)
                                muxer.start()
                                muxerStarted = true
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = encoder.getOutputBuffer(outIdx)
                            if (encInfo.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG != 0) {
                                encInfo.size = 0
                            }
                            if (encInfo.size > 0 && outBuf != null && muxerStarted) {
                                outBuf.position(encInfo.offset)
                                outBuf.limit(encInfo.offset + encInfo.size)
                                muxer.writeSampleData(muxVideoTrack, outBuf, encInfo)
                                onProgress((encInfo.presentationTimeUs.toFloat() / spanUs).coerceIn(0.05f, 0.85f))
                            }
                            encoder.releaseOutputBuffer(outIdx, false)
                            if (encInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                                encoderDone = true
                                break
                            }
                        }
                    }
                }
            }

            while (!encoderDone) {
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(2_000L)
                    if (inIdx >= 0) {
                        val inBuf = decoder.getInputBuffer(inIdx)!!
                        val sampleSize = videoExtractor.readSampleData(inBuf, 0)
                        val sampleTime = videoExtractor.sampleTime
                        if (sampleSize < 0 || sampleTime > endUs) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, sampleTime, videoExtractor.sampleFlags)
                            videoExtractor.advance()
                        }
                    }
                }

                if (!decoderDone) {
                    val outIdx = decoder.dequeueOutputBuffer(decInfo, 2_000L)
                    if (outIdx >= 0) {
                        val eos = (decInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0
                        val pts = decInfo.presentationTimeUs
                        val inRange = decInfo.size > 0 && pts >= startUs && pts <= endUs
                        if (inRange) {
                            val normalizedNs = (pts - startUs).coerceAtLeast(0L) * 1000L
                            decoder.releaseOutputBuffer(outIdx, normalizedNs)
                        } else {
                            decoder.releaseOutputBuffer(outIdx, false)
                        }
                        if (eos || pts > endUs) {
                            decoderDone = true
                            drainEncoder(true)
                        } else {
                            drainEncoder(false)
                        }
                    } else if (outIdx == MediaCodec.INFO_TRY_AGAIN_LATER) {
                        drainEncoder(false)
                    }
                } else {
                    drainEncoder(true)
                }
            }

            if (muxerStarted && muxAudioTrack >= 0) {
                val aBuf = ByteBuffer.allocateDirect(256 * 1024)
                val aInfo = MediaCodec.BufferInfo()
                while (true) {
                    val size = audioExtractor.readSampleData(aBuf, 0)
                    if (size < 0) break
                    val pts = audioExtractor.sampleTime
                    if (pts > endUs) break
                    if (pts >= startUs) {
                        aInfo.offset = 0
                        aInfo.size = size
                        aInfo.presentationTimeUs = (pts - startUs).coerceAtLeast(0L)
                        @Suppress("DEPRECATION")
                        aInfo.flags = audioExtractor.sampleFlags
                        aBuf.position(0)
                        aBuf.limit(size)
                        muxer.writeSampleData(muxAudioTrack, aBuf, aInfo)
                    }
                    audioExtractor.advance()
                }
            }
            return muxerStarted
        } finally {
            runCatching { decoder?.stop() }
            runCatching { decoder?.release() }
            runCatching { encoder?.stop() }
            runCatching { encoder?.release() }
            runCatching { videoExtractor.release() }
            runCatching { audioExtractor.release() }
            if (muxerStarted) runCatching { muxer?.stop() }
            runCatching { muxer?.release() }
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
        val sequence = EditedMediaItemSequence.Builder(items).build()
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
        bitrateBps: Int? = null,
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
        val safeSpeed = speed.coerceIn(0.2f, 10f)
        val sonic = SonicAudioProcessor().apply {
            setSpeed(safeSpeed)
            setPitch(if (preservePitch) 1.0f else safeSpeed)
        }
        val edited = EditedMediaItem.Builder(itemBuilder.build())
            .setRemoveVideo(true)
            .setEffects(Effects(listOf(sonic), emptyList()))
            .build()
        return runTransformer(
            videoMimeType = null,
            audioMimeType = MimeTypes.AUDIO_AAC,
            targetBitrateBps = bitrateBps,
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
        val hasAudio = withContext(Dispatchers.IO) {
            runCatching { inspectVideo(inputUri).hasAudio }.getOrDefault(true)
        }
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
        val editedBuilder = EditedMediaItem.Builder(MediaItem.fromUri(inputUri))
            .setEffects(Effects(emptyList(), listOf(overlayEffect)))
        if (!hasAudio) editedBuilder.setRemoveAudio(true)
        return runTransformer(
            videoMimeType = MimeTypes.VIDEO_H264,
            audioMimeType = if (hasAudio) MimeTypes.AUDIO_AAC else null,
            outputFile = outputFile,
            onProgress = onProgress
        ) { transformer ->
            transformer.start(editedBuilder.build(), outputFile.absolutePath)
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
        targetBitrateBps: Int? = null,
        useWebmMuxer: Boolean = false,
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
                        handler.postDelayed(this, 120L)
                    }
                }
            }

            val builder = Transformer.Builder(context)
            if (videoMimeType != null) builder.setVideoMimeType(videoMimeType)
            if (audioMimeType != null) builder.setAudioMimeType(audioMimeType)
            val encFactoryBuilder = DefaultEncoderFactory.Builder(context)
                .setEnableFallback(true)
            if (targetBitrateBps != null && targetBitrateBps > 0 && videoMimeType != null) {
                encFactoryBuilder.setRequestedVideoEncoderSettings(
                    VideoEncoderSettings.Builder()
                        .setBitrate(targetBitrateBps)
                        .build()
                )
            }
            builder.setEncoderFactory(encFactoryBuilder.build())
            if (useWebmMuxer) {
                builder.setMuxerFactory(WebmMuxerFactory())
            }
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

    private class WebmMuxerFactory : Muxer.Factory {
        override fun create(path: String): Muxer {
            return try {
                val mm = android.media.MediaMuxer(path, android.media.MediaMuxer.OutputFormat.MUXER_OUTPUT_WEBM)
                WebmMuxer(mm)
            } catch (t: Throwable) {
                throw Muxer.MuxerException("Failed to create WebM MediaMuxer for $path", t)
            }
        }

        override fun getSupportedSampleMimeTypes(trackType: Int): ImmutableList<String> = when (trackType) {
            C.TRACK_TYPE_VIDEO -> ImmutableList.of(MimeTypes.VIDEO_VP9, MimeTypes.VIDEO_VP8)
            C.TRACK_TYPE_AUDIO -> ImmutableList.of(MimeTypes.AUDIO_OPUS, MimeTypes.AUDIO_VORBIS)
            else -> ImmutableList.of()
        }
    }

    private class WebmMuxer(
        private val mediaMuxer: android.media.MediaMuxer
    ) : Muxer {
        private var started = false

        private class Token(val trackIndex: Int) : Muxer.TrackToken

        override fun addTrack(format: Format): Muxer.TrackToken {
            val mime = format.sampleMimeType
                ?: throw Muxer.MuxerException("Missing sampleMimeType", IllegalArgumentException())
            val mediaFormat = if (MimeTypes.isVideo(mime)) {
                android.media.MediaFormat.createVideoFormat(mime, format.width, format.height).also { mf ->
                    MediaFormatUtil.maybeSetColorInfo(mf, format.colorInfo)
                    runCatching { mediaMuxer.setOrientationHint(format.rotationDegrees) }
                }
            } else {
                android.media.MediaFormat.createAudioFormat(mime, format.sampleRate, format.channelCount).also { mf ->
                    MediaFormatUtil.maybeSetString(mf, android.media.MediaFormat.KEY_LANGUAGE, format.language)
                }
            }
            MediaFormatUtil.setCsdBuffers(mediaFormat, format.initializationData)
            return try {
                val idx = mediaMuxer.addTrack(mediaFormat)
                Token(idx)
            } catch (t: Throwable) {
                throw Muxer.MuxerException("Failed to add WebM track $mime", t)
            }
        }

        override fun writeSampleData(
            trackToken: Muxer.TrackToken,
            byteBuffer: ByteBuffer,
            bufferInfo: android.media.MediaCodec.BufferInfo
        ) {
            val token = trackToken as? Token
                ?: throw Muxer.MuxerException("Invalid WebM TrackToken", IllegalArgumentException())
            try {
                if (!started) {
                    mediaMuxer.start()
                    started = true
                }
                mediaMuxer.writeSampleData(token.trackIndex, byteBuffer, bufferInfo)
            } catch (t: Throwable) {
                throw Muxer.MuxerException("Failed to write WebM sample data", t)
            }
        }

        override fun addMetadataEntry(metadataEntry: Metadata.Entry) {
            // Container-level metadata ignored for WebM MediaMuxer
        }

        override fun close() {
            var stopErr: Throwable? = null
            if (started) {
                try {
                    mediaMuxer.stop()
                } catch (t: Throwable) {
                    stopErr = t
                }
            }
            try {
                mediaMuxer.release()
            } catch (t: Throwable) {
                if (stopErr == null) stopErr = t
            }
            if (stopErr != null) {
                throw Muxer.MuxerException("Failed to close WebM MediaMuxer", stopErr)
            }
        }
    }
}
