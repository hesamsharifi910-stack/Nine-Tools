package com.nine.tools.core.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

enum class AudioOutputFormat(
    val ext: String,
    val mimeType: String,
    val label: String
) {
    WAV("wav", "audio/wav", "WAV (PCM)"),
    M4A("m4a", "audio/mp4a-latm", "M4A (AAC)"),
    AAC("aac", "audio/aac", "AAC"),
    OGG("ogg", "audio/opus", "OGG (Opus)"),
    FLAC("flac", "audio/flac", "FLAC")
}

data class AudioStreamInfo(
    val durationMs: Long,
    val sampleRate: Int,
    val channels: Int,
    val bitrateBps: Int,
    val mimeType: String
)

data class AudioMixClip(
    val uri: Uri,
    val displayName: String,
    val repeatCount: Int = 1,
    val gapAfterMs: Long = 0L,
    val volumeGain: Float = 1.0f
)

class AudioPcmEngine(private val context: Context) {

    fun inspectAudio(uri: Uri): AudioStreamInfo {
        val extractor = MediaExtractor()
        return try {
            extractor.setDataSource(context, uri, null)
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    val durationUs = if (fmt.containsKey(MediaFormat.KEY_DURATION)) fmt.getLong(MediaFormat.KEY_DURATION) else 0L
                    val sr = if (fmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) fmt.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
                    val ch = if (fmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) fmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
                    val br = if (fmt.containsKey(MediaFormat.KEY_BIT_RATE)) fmt.getInteger(MediaFormat.KEY_BIT_RATE) else 128_000
                    return AudioStreamInfo(durationUs / 1000L, sr, ch, br, mime)
                }
            }
            AudioStreamInfo(0L, 44100, 2, 128_000, "unknown")
        } finally {
            runCatching { extractor.release() }
        }
    }

    fun hasHardwareOrPlatformEncoder(mime: String): Boolean {
        if (mime == "audio/wav") return true
        val codecs = MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
        return codecs.any { info ->
            info.isEncoder && info.supportedTypes.any { it.equals(mime, ignoreCase = true) }
        }
    }

    suspend fun extractWaveformBars(uri: Uri, targetBars: Int = 64): List<Float> = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val trackIndex = (0 until extractor.trackCount).firstOrNull { idx ->
                extractor.getTrackFormat(idx).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: return@withContext List(targetBars) { 0.25f }

            val format = extractor.getTrackFormat(trackIndex)
            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME) ?: return@withContext List(targetBars) { 0.25f }
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L

            decoder = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }

            val buckets = FloatArray(targetBars)
            val counts = IntArray(targetBars)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val stepUs = if (durationUs > 0L) (durationUs / targetBars).coerceAtLeast(10_000L) else 0L
            var sampleCursor = 0

            while (!outputDone && coroutineContext.isActive) {
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(5000)
                    if (inIdx >= 0) {
                        val buf = decoder.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(buf, 0)
                        if (sampleSize < 0) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            val pts = extractor.sampleTime
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                            if (stepUs > 0 && pts >= 0) {
                                // Seek sparsely on long files for fast responsive waveform generation
                                if (durationUs > 15_000_000L) {
                                    val nextBucketTime = ((pts / stepUs) + 1) * stepUs
                                    extractor.seekTo(nextBucketTime, MediaExtractor.SEEK_TO_CLOSEST_SYNC)
                                } else {
                                    extractor.advance()
                                }
                            } else {
                                extractor.advance()
                            }
                        }
                    }
                }
                val outIdx = decoder.dequeueOutputBuffer(info, 5000)
                if (outIdx >= 0) {
                    val outBuf = decoder.getOutputBuffer(outIdx)
                    if (outBuf != null && info.size > 0) {
                        outBuf.order(ByteOrder.LITTLE_ENDIAN)
                        val shorts = outBuf.asShortBuffer()
                        var peak = 0
                        var i = 0
                        while (i < shorts.remaining()) {
                            val v = abs(shorts.get(i).toInt())
                            if (v > peak) peak = v
                            i += 4
                        }
                        val barIdx = if (durationUs > 0L) {
                            ((info.presentationTimeUs.toDouble() / durationUs) * targetBars)
                                .toInt().coerceIn(0, targetBars - 1)
                        } else {
                            (sampleCursor++) % targetBars
                        }
                        buckets[barIdx] = max(buckets[barIdx], peak / 32768f)
                        counts[barIdx]++
                    }
                    decoder.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                    }
                }
            }

            val maxVal = buckets.maxOrNull()?.coerceAtLeast(0.05f) ?: 1f
            buckets.map { (it / maxVal).coerceIn(0.08f, 1.0f) }
        } catch (_: Throwable) {
            List(targetBars) { 0.3f }
        } finally {
            runCatching { decoder?.stop(); decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    suspend fun decodeToPcmFile(
        uri: Uri,
        pcmOutFile: File,
        startMs: Long = 0L,
        endMs: Long = -1L,
        targetSampleRate: Int = 44100,
        targetChannels: Int = 2,
        volumeGain: Float = 1.0f,
        onProgress: (Float) -> Unit = {}
    ): AudioStreamInfo = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            extractor.setDataSource(context, uri, null)
            val trackIndex = (0 until extractor.trackCount).firstOrNull { idx ->
                extractor.getTrackFormat(idx).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            } ?: throw IllegalStateException("No audio track found in file")

            val format = extractor.getTrackFormat(trackIndex)
            extractor.selectTrack(trackIndex)
            val mime = format.getString(MediaFormat.KEY_MIME)
                ?: throw IllegalStateException("Unknown audio mime type")
            val durationUs = if (format.containsKey(MediaFormat.KEY_DURATION)) format.getLong(MediaFormat.KEY_DURATION) else 0L
            var srcSr = if (format.containsKey(MediaFormat.KEY_SAMPLE_RATE)) format.getInteger(MediaFormat.KEY_SAMPLE_RATE) else targetSampleRate
            var srcCh = if (format.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) format.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else targetChannels

            if (startMs > 0L) {
                extractor.seekTo(startMs * 1000L, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            }

            decoder = MediaCodec.createDecoderByType(mime).apply {
                configure(format, null, null, 0)
                start()
            }

            val startUs = startMs * 1000L
            val endUs = if (endMs > 0L) endMs * 1000L else Long.MAX_VALUE
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            BufferedOutputStream(FileOutputStream(pcmOutFile), 64 * 1024).use { bos ->
                while (!outputDone && coroutineContext.isActive) {
                    if (!inputDone) {
                        val inIdx = decoder.dequeueInputBuffer(10_000)
                        if (inIdx >= 0) {
                            val buf = decoder.getInputBuffer(inIdx)!!
                            val sampleSize = extractor.readSampleData(buf, 0)
                            val pts = extractor.sampleTime
                            if (sampleSize < 0 || pts > endUs) {
                                decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                decoder.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                                extractor.advance()
                            }
                        }
                    }

                    val outIdx = decoder.dequeueOutputBuffer(info, 10_000)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFmt = decoder.outputFormat
                            if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                srcSr = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            }
                            if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                srcCh = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = decoder.getOutputBuffer(outIdx)
                            if (outBuf != null && info.size > 0 && info.presentationTimeUs >= startUs) {
                                val bytes = ByteArray(info.size)
                                outBuf.position(info.offset)
                                outBuf.get(bytes)
                                val resampled = convertPcm(
                                    input = bytes,
                                    srcRate = srcSr,
                                    srcChannels = srcCh,
                                    dstRate = targetSampleRate,
                                    dstChannels = targetChannels,
                                    gain = volumeGain
                                )
                                bos.write(resampled)
                                if (durationUs > 0L) {
                                    val effectiveEnd = minOf(durationUs, endUs)
                                    val span = (effectiveEnd - startUs).coerceAtLeast(1L)
                                    onProgress(((info.presentationTimeUs - startUs).toFloat() / span).coerceIn(0f, 1f))
                                }
                            }
                            decoder.releaseOutputBuffer(outIdx, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                        }
                    }
                }
            }
            AudioStreamInfo(
                durationMs = (pcmOutFile.length() / (targetSampleRate * targetChannels * 2L)) * 1000L,
                sampleRate = targetSampleRate,
                channels = targetChannels,
                bitrateBps = 0,
                mimeType = "audio/raw"
            )
        } finally {
            runCatching { decoder?.stop(); decoder?.release() }
            runCatching { extractor.release() }
        }
    }

    suspend fun writeWavFromPcm(
        pcmFile: File,
        wavOutFile: File,
        sampleRate: Int = 44100,
        channels: Int = 2
    ) = withContext(Dispatchers.IO) {
        val pcmLen = pcmFile.length()
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt((36 + pcmLen).toInt())
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16) // PCM chunk size
            putShort(1) // PCM format
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(sampleRate * channels * 2)
            putShort((channels * 2).toShort())
            putShort(16) // bits per sample
            put("data".toByteArray())
            putInt(pcmLen.toInt())
        }.array()

        FileOutputStream(wavOutFile).use { fos ->
            fos.write(header)
            FileInputStream(pcmFile).use { fis ->
                fis.copyTo(fos, 32 * 1024)
            }
        }
    }

    suspend fun encodePcmToFormat(
        pcmFile: File,
        outFile: File,
        outputFormat: AudioOutputFormat,
        sampleRate: Int = 44100,
        channels: Int = 2,
        bitrateBps: Int = 192_000,
        onProgress: (Float) -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        if (outputFormat == AudioOutputFormat.WAV) {
            writeWavFromPcm(pcmFile, outFile, sampleRate, channels)
            onProgress(1f)
            return@withContext
        }

        val mime = when (outputFormat) {
            AudioOutputFormat.M4A, AudioOutputFormat.AAC -> MediaFormat.MIMETYPE_AUDIO_AAC
            AudioOutputFormat.OGG -> MediaFormat.MIMETYPE_AUDIO_OPUS
            AudioOutputFormat.FLAC -> MediaFormat.MIMETYPE_AUDIO_FLAC
            AudioOutputFormat.WAV -> "audio/wav"
        }

        val effectiveRate = if (outputFormat == AudioOutputFormat.OGG) 48000 else sampleRate
        val effectiveChannels = channels.coerceIn(1, 2)
        val safeBitrate = when (outputFormat) {
            AudioOutputFormat.OGG -> bitrateBps.coerceIn(32_000, 256_000)
            else -> bitrateBps.coerceIn(48_000, 320_000)
        }

        if (!hasHardwareOrPlatformEncoder(mime)) {
            throw IllegalStateException("Encoder for ${outputFormat.label} is not available on this device.")
        }

        val mediaFormat = MediaFormat.createAudioFormat(mime, effectiveRate, effectiveChannels).apply {
            if (outputFormat == AudioOutputFormat.FLAC) {
                setInteger(MediaFormat.KEY_FLAC_COMPRESSION_LEVEL, 5)
            } else {
                setInteger(MediaFormat.KEY_BIT_RATE, safeBitrate)
            }
            if (mime == MediaFormat.MIMETYPE_AUDIO_AAC) {
                setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            }
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 32 * 1024)
        }

        val useRawStream = outputFormat == AudioOutputFormat.AAC || outputFormat == AudioOutputFormat.FLAC
        val muxerFormat = if (outputFormat == AudioOutputFormat.OGG) {
            MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG
        } else {
            MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
        }

        val encoder = MediaCodec.createEncoderByType(mime)
        var muxer: MediaMuxer? = null
        var muxerStarted = false
        var trackIndex = -1
        var rawStream: BufferedOutputStream? = null
        var flacHeaderWritten = false
        var aacProfile = 2
        var aacRate = effectiveRate
        var aacChannels = effectiveChannels

        try {
            encoder.configure(mediaFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            encoder.start()
            if (useRawStream) {
                rawStream = BufferedOutputStream(FileOutputStream(outFile), 64 * 1024)
            } else {
                muxer = MediaMuxer(outFile.absolutePath, muxerFormat)
            }

            val totalBytes = pcmFile.length().coerceAtLeast(1L)
            var bytesReadTotal = 0L
            var ptsUs = 0L
            val frameBytes = 2 * effectiveChannels
            val chunk = ByteArray(4096 - (4096 % frameBytes))
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false

            FileInputStream(pcmFile).use { fis ->
                while (!outputDone && coroutineContext.isActive) {
                    if (!inputDone) {
                        val inIdx = encoder.dequeueInputBuffer(10_000)
                        if (inIdx >= 0) {
                            val buf = encoder.getInputBuffer(inIdx)!!
                            val rawMax = minOf(chunk.size, buf.remaining())
                            val alignedMax = (rawMax / frameBytes) * frameBytes
                            val n = if (alignedMax > 0) fis.read(chunk, 0, alignedMax) else -1
                            if (n < 0) {
                                encoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                            } else {
                                val alignedRead = (n / frameBytes) * frameBytes
                                if (alignedRead > 0) {
                                    buf.clear()
                                    buf.put(chunk, 0, alignedRead)
                                    val samples = alignedRead / frameBytes
                                    val frameUs = (samples * 1_000_000L) / effectiveRate
                                    encoder.queueInputBuffer(inIdx, 0, alignedRead, ptsUs, 0)
                                    ptsUs += frameUs
                                    bytesReadTotal += alignedRead
                                    onProgress((bytesReadTotal.toFloat() / totalBytes).coerceIn(0f, 0.99f))
                                } else {
                                    encoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                    inputDone = true
                                }
                            }
                        }
                    }

                    val outIdx = encoder.dequeueOutputBuffer(info, 10_000)
                    when {
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFmt = encoder.outputFormat
                            if (useRawStream) {
                                if (outputFormat == AudioOutputFormat.AAC && outFmt.containsKey("csd-0")) {
                                    val csd = outFmt.getByteBuffer("csd-0")?.duplicate()
                                    if (csd != null && csd.remaining() >= 2) {
                                        val b0 = csd.get().toInt() and 0xFF
                                        val b1 = csd.get().toInt() and 0xFF
                                        val parsedProfile = (b0 ushr 3) and 0x1F
                                        val parsedFreqIdx = ((b0 and 0x07) shl 1) or ((b1 ushr 7) and 0x01)
                                        val parsedChan = (b1 ushr 3) and 0x0F
                                        if (parsedProfile in 1..4) aacProfile = parsedProfile
                                        if (parsedFreqIdx in ADTS_SAMPLE_RATES.indices) aacRate = ADTS_SAMPLE_RATES[parsedFreqIdx]
                                        if (parsedChan in 1..7) aacChannels = parsedChan
                                    }
                                } else if (outputFormat == AudioOutputFormat.FLAC && !flacHeaderWritten && outFmt.containsKey("csd-0")) {
                                    val csd = outFmt.getByteBuffer("csd-0")?.duplicate()
                                    if (csd != null && csd.remaining() > 0) {
                                        val csdBytes = ByteArray(csd.remaining())
                                        csd.get(csdBytes)
                                        writeFlacStreamHeaderIfNeeded(rawStream!!, csdBytes)
                                        flacHeaderWritten = true
                                    }
                                }
                            } else {
                                trackIndex = muxer!!.addTrack(outFmt)
                                muxer.start()
                                muxerStarted = true
                            }
                        }
                        outIdx >= 0 -> {
                            val outBuf = encoder.getOutputBuffer(outIdx)
                            val isConfig = (info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG) != 0
                            if (outBuf != null && info.size > 0) {
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                if (useRawStream) {
                                    val frame = ByteArray(info.size)
                                    outBuf.get(frame)
                                    if (isConfig) {
                                        if (outputFormat == AudioOutputFormat.FLAC && !flacHeaderWritten) {
                                            writeFlacStreamHeaderIfNeeded(rawStream!!, frame)
                                            flacHeaderWritten = true
                                        }
                                    } else {
                                        when (outputFormat) {
                                            AudioOutputFormat.AAC -> {
                                                val adts = buildAdtsHeader(
                                                    aacPayloadLen = frame.size,
                                                    sampleRate = aacRate,
                                                    channels = aacChannels,
                                                    profile = aacProfile
                                                )
                                                rawStream!!.write(adts)
                                                rawStream.write(frame)
                                            }
                                            AudioOutputFormat.FLAC -> {
                                                rawStream!!.write(frame)
                                            }
                                            else -> Unit
                                        }
                                    }
                                } else if (!isConfig && muxerStarted) {
                                    muxer!!.writeSampleData(trackIndex, outBuf, info)
                                }
                            }
                            encoder.releaseOutputBuffer(outIdx, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                            }
                        }
                    }
                }
            }
            rawStream?.flush()
            onProgress(1f)
        } finally {
            runCatching { rawStream?.close() }
            runCatching { encoder.stop(); encoder.release() }
            runCatching { if (muxerStarted) muxer?.stop(); muxer?.release() }
        }
    }

    private fun writeFlacStreamHeaderIfNeeded(out: BufferedOutputStream, csd: ByteArray) {
        val hasMagic = csd.size >= 4 &&
            csd[0] == 'f'.code.toByte() &&
            csd[1] == 'L'.code.toByte() &&
            csd[2] == 'a'.code.toByte() &&
            csd[3] == 'C'.code.toByte()
        if (!hasMagic) {
            out.write(byteArrayOf('f'.code.toByte(), 'L'.code.toByte(), 'a'.code.toByte(), 'C'.code.toByte()))
        }
        out.write(csd)
    }

    companion object {
        internal val ADTS_SAMPLE_RATES = intArrayOf(
            96000, 88200, 64000, 48000, 44100, 32000,
            24000, 22050, 16000, 12000, 11025, 8000, 7350
        )

        internal fun buildAdtsHeader(
            aacPayloadLen: Int,
            sampleRate: Int,
            channels: Int,
            profile: Int = 2
        ): ByteArray {
            val packetLen = aacPayloadLen + 7
            val freqIdx = ADTS_SAMPLE_RATES.indexOf(sampleRate).let { if (it >= 0) it else 4 }
            val chanCfg = channels.coerceIn(1, 7)
            val adtsProfile = (profile - 1).coerceIn(0, 3)

            return byteArrayOf(
                0xFF.toByte(),
                0xF1.toByte(),
                ((adtsProfile shl 6) or (freqIdx shl 2) or (chanCfg ushr 2)).toByte(),
                (((chanCfg and 0x03) shl 6) or (packetLen ushr 11)).toByte(),
                ((packetLen ushr 3) and 0xFF).toByte(),
                (((packetLen and 0x07) shl 5) or 0x1F).toByte(),
                0xFC.toByte()
            )
        }
    }

    suspend fun mergeAndMixClipsToFile(
        clips: List<AudioMixClip>,
        outFile: File,
        outputFormat: AudioOutputFormat,
        bitrateBps: Int = 192_000,
        tempWorkDir: File,
        onProgress: (Float) -> Unit
    ) = withContext(Dispatchers.IO) {
        val sampleRate = if (outputFormat == AudioOutputFormat.OGG) 48000 else 44100
        val channels = 2
        val masterPcm = File(tempWorkDir, "master_mix_${System.currentTimeMillis()}.pcm")
        try {
            FileOutputStream(masterPcm).use { masterOut ->
                val totalSteps = clips.sumOf { it.repeatCount.coerceAtLeast(1) }.coerceAtLeast(1)
                var stepIdx = 0
                for (clip in clips) {
                    val clipPcm = File(tempWorkDir, "clip_${System.currentTimeMillis()}_${clip.hashCode()}.pcm")
                    try {
                        decodeToPcmFile(
                            uri = clip.uri,
                            pcmOutFile = clipPcm,
                            targetSampleRate = sampleRate,
                            targetChannels = channels,
                            volumeGain = clip.volumeGain
                        )
                        val repeats = clip.repeatCount.coerceAtLeast(1)
                        val gapBytes = ((clip.gapAfterMs.coerceAtLeast(0L) * sampleRate * channels * 2L) / 1000L).toInt()
                        val silenceChunk = ByteArray(minOf(gapBytes, 32 * 1024))
                        repeat(repeats) { repIndex ->
                            FileInputStream(clipPcm).use { it.copyTo(masterOut, 32 * 1024) }
                            if (gapBytes > 0 && (repIndex < repeats - 1 || clip != clips.last())) {
                                var rem = gapBytes
                                while (rem > 0) {
                                    val w = minOf(rem, silenceChunk.size)
                                    masterOut.write(silenceChunk, 0, w)
                                    rem -= w
                                }
                            }
                            stepIdx++
                            onProgress((stepIdx.toFloat() / totalSteps) * 0.65f)
                        }
                    } finally {
                        clipPcm.delete()
                    }
                }
            }
            encodePcmToFormat(
                pcmFile = masterPcm,
                outFile = outFile,
                outputFormat = outputFormat,
                sampleRate = sampleRate,
                channels = channels,
                bitrateBps = bitrateBps
            ) { encP ->
                onProgress(0.65f + encP * 0.35f)
            }
        } finally {
            masterPcm.delete()
        }
    }

    private fun convertPcm(
        input: ByteArray,
        srcRate: Int,
        srcChannels: Int,
        dstRate: Int,
        dstChannels: Int,
        gain: Float
    ): ByteArray {
        val sampleCount = input.size / (2 * srcChannels.coerceAtLeast(1))
        if (sampleCount <= 0) return ByteArray(0)
        val inBuf = ByteBuffer.wrap(input).order(ByteOrder.LITTLE_ENDIAN)
        val srcSamples = ShortArray(sampleCount * srcChannels)
        for (i in srcSamples.indices) {
            srcSamples[i] = if (inBuf.remaining() >= 2) inBuf.short else 0
        }

        val outCount = if (srcRate == dstRate) sampleCount else {
            ((sampleCount.toDouble() * dstRate) / srcRate).roundToInt().coerceAtLeast(1)
        }
        val outBuf = ByteBuffer.allocate(outCount * dstChannels * 2).order(ByteOrder.LITTLE_ENDIAN)

        for (i in 0 until outCount) {
            val srcPos = if (srcRate == dstRate) i.toDouble() else (i.toDouble() * srcRate) / dstRate
            val idx0 = srcPos.toInt().coerceIn(0, sampleCount - 1)
            val idx1 = (idx0 + 1).coerceIn(0, sampleCount - 1)
            val frac = (srcPos - idx0).toFloat()

            for (ch in 0 until dstChannels) {
                val mappedCh = if (srcChannels == 1) 0 else ch.coerceAtMost(srcChannels - 1)
                val s0 = srcSamples[idx0 * srcChannels + mappedCh].toFloat()
                val s1 = srcSamples[idx1 * srcChannels + mappedCh].toFloat()
                val interp = (s0 + (s1 - s0) * frac) * gain
                val clamped = interp.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
                outBuf.putShort(clamped)
            }
        }
        return outBuf.array()
    }
}
