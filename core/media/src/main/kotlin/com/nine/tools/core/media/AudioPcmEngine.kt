package com.nine.tools.core.media

import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaCodecList
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import com.nine.tools.core.common.RamBudget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayInputStream
import java.io.Closeable
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.SequenceInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Collections
import kotlin.coroutines.coroutineContext
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

enum class AudioOutputFormat(
    val ext: String,
    val mimeType: String,
    val label: String
) {
    MP3("mp3", "audio/mpeg", "MP3"),
    M4A("m4a", "audio/mp4a-latm", "M4A (AAC)"),
    WAV("wav", "audio/wav", "WAV (PCM)"),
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

/**
 * Adaptive RAM + temp-file spillover store for PCM16 audio buffers.
 * Keeps up to ~35% of available JVM heap (capped at 64 MB) purely in RAM chunks
 * to avoid flash I/O stalls, and seamlessly spills to disk for huge tracks.
 */
class PcmDataStore(
    private val spillDir: File,
    private val maxRamBytes: Long = defaultRamBudgetBytes()
) : Closeable {
    private val ramChunks = ArrayList<ByteArray>()
    private var currentChunk = ByteArray(RAM_CHUNK_BYTES)
    private var currentChunkUsed = 0
    private var ramBytesUsed = 0L

    private var overflowFile: File? = null
    private var overflowStream: BufferedOutputStream? = null

    var totalBytes: Long = 0L
        private set

    fun write(data: ByteArray, offset: Int = 0, length: Int = data.size - offset) {
        if (length <= 0) return
        if (overflowStream != null) {
            overflowStream!!.write(data, offset, length)
            totalBytes += length
            return
        }
        if (ramBytesUsed + length > maxRamBytes) {
            spillToDisk()
            overflowStream!!.write(data, offset, length)
            totalBytes += length
            return
        }

        var srcPos = offset
        var remaining = length
        while (remaining > 0) {
            val space = currentChunk.size - currentChunkUsed
            if (space == 0) {
                ramChunks.add(currentChunk)
                currentChunk = ByteArray(RAM_CHUNK_BYTES)
                currentChunkUsed = 0
            }
            val toCopy = minOf(remaining, currentChunk.size - currentChunkUsed)
            System.arraycopy(data, srcPos, currentChunk, currentChunkUsed, toCopy)
            currentChunkUsed += toCopy
            ramBytesUsed += toCopy
            srcPos += toCopy
            remaining -= toCopy
        }
        totalBytes += length
    }

    fun writeByteBuffer(buffer: ByteBuffer, byteCount: Int, scratch: ByteArray): ByteArray {
        val buf = if (scratch.size < byteCount) ByteArray(maxOf(byteCount, scratch.size * 2)) else scratch
        buffer.get(buf, 0, byteCount)
        write(buf, 0, byteCount)
        return buf
    }

    private fun spillToDisk() {
        spillDir.mkdirs()
        val f = File(spillDir, "pcm_spill_${System.nanoTime()}.pcm")
        val bos = BufferedOutputStream(FileOutputStream(f), IO_BUFFER_BYTES)
        for (chunk in ramChunks) {
            bos.write(chunk)
        }
        if (currentChunkUsed > 0) {
            bos.write(currentChunk, 0, currentChunkUsed)
        }
        ramChunks.clear()
        currentChunkUsed = 0
        ramBytesUsed = 0L
        overflowFile = f
        overflowStream = bos
    }

    fun finishWrites() {
        overflowStream?.flush()
        overflowStream?.close()
        overflowStream = null
    }

    fun openInputStream(): InputStream {
        finishWrites()
        val f = overflowFile
        if (f != null && f.exists()) {
            return BufferedInputStream(FileInputStream(f), IO_BUFFER_BYTES)
        }
        val streams = ArrayList<InputStream>(ramChunks.size + 1)
        for (chunk in ramChunks) {
            streams.add(ByteArrayInputStream(chunk))
        }
        if (currentChunkUsed > 0) {
            streams.add(ByteArrayInputStream(currentChunk, 0, currentChunkUsed))
        }
        if (streams.isEmpty()) {
            return ByteArrayInputStream(ByteArray(0))
        }
        return SequenceInputStream(Collections.enumeration(streams))
    }

    fun forEachChunk(consumer: (buffer: ByteArray, length: Int) -> Unit) {
        finishWrites()
        val f = overflowFile
        if (f != null && f.exists()) {
            val readBuf = ByteArray(IO_BUFFER_BYTES)
            BufferedInputStream(FileInputStream(f), IO_BUFFER_BYTES).use { bis ->
                while (true) {
                    val n = bis.read(readBuf)
                    if (n <= 0) break
                    consumer(readBuf, n)
                }
            }
            return
        }
        for (chunk in ramChunks) {
            consumer(chunk, chunk.size)
        }
        if (currentChunkUsed > 0) {
            consumer(currentChunk, currentChunkUsed)
        }
    }

    internal fun getOverflowFileForRead(): File? = overflowFile

    override fun close() {
        runCatching { overflowStream?.close() }
        overflowStream = null
        overflowFile?.delete()
        overflowFile = null
        ramChunks.clear()
        currentChunk = ByteArray(0)
        currentChunkUsed = 0
    }

    companion object {
        private const val RAM_CHUNK_BYTES = RamBudget.DEFAULT_IO_BUFFER_BYTES
        private const val IO_BUFFER_BYTES = RamBudget.DEFAULT_IO_BUFFER_BYTES

        fun defaultRamBudgetBytes(): Long =
            RamBudget.adaptiveHeapBudgetBytes(
                fraction = RamBudget.DEFAULT_HEAP_FRACTION,
                minBytes = 16L * 1024 * 1024,
                maxBytes = 128L * 1024 * 1024
            )
    }
}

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
        if (mime == "audio/wav" || mime == "audio/mpeg") return true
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
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            val stepUs = if (durationUs > 0L) (durationUs / targetBars).coerceAtLeast(10_000L) else 0L
            var sampleCursor = 0

            while (!outputDone && coroutineContext.isActive) {
                if (!inputDone) {
                    val inIdx = decoder.dequeueInputBuffer(2_000)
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
                var outIdx = decoder.dequeueOutputBuffer(info, 2_000)
                while (outIdx >= 0) {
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
                    }
                    decoder.releaseOutputBuffer(outIdx, false)
                    if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                        outputDone = true
                        break
                    }
                    outIdx = decoder.dequeueOutputBuffer(info, 0)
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

    /**
     * Decodes [uri] into [PcmDataStore] (in-RAM by default, auto-spilling only if oversized).
     * Uses pre-allocated scratch buffers, zero-copy passthrough when sample rate/channels/gain match,
     * and tight MediaCodec drain loops for high throughput.
     */
    suspend fun decodeToPcmStore(
        uri: Uri,
        store: PcmDataStore,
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

            val resampler = ReusablePcmConverter()
            var rawScratch = ByteArray(32 * 1024)
            var lastReportedPct = -1

            while (!outputDone && coroutineContext.isActive) {
                if (!inputDone) {
                    var feedCount = 0
                    while (feedCount < 4) {
                        val inIdx = decoder.dequeueInputBuffer(if (feedCount == 0) 1_500L else 0L)
                        if (inIdx < 0) break
                        val buf = decoder.getInputBuffer(inIdx)!!
                        val sampleSize = extractor.readSampleData(buf, 0)
                        val pts = extractor.sampleTime
                        if (sampleSize < 0 || pts > endUs) {
                            decoder.queueInputBuffer(inIdx, 0, 0, 0L, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                            break
                        } else {
                            decoder.queueInputBuffer(inIdx, 0, sampleSize, pts, 0)
                            extractor.advance()
                        }
                        feedCount++
                    }
                }

                var outIdx = decoder.dequeueOutputBuffer(info, 1_500L)
                while (true) {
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
                                outBuf.position(info.offset)
                                outBuf.limit(info.offset + info.size)
                                if (srcSr == targetSampleRate && srcCh == targetChannels && abs(volumeGain - 1.0f) < 0.001f) {
                                    rawScratch = store.writeByteBuffer(outBuf, info.size, rawScratch)
                                } else {
                                    if (rawScratch.size < info.size) {
                                        rawScratch = ByteArray(maxOf(info.size, rawScratch.size * 2))
                                    }
                                    outBuf.get(rawScratch, 0, info.size)
                                    val writtenLen = resampler.convert(
                                        input = rawScratch,
                                        inputLen = info.size,
                                        srcRate = srcSr,
                                        srcChannels = srcCh,
                                        dstRate = targetSampleRate,
                                        dstChannels = targetChannels,
                                        gain = volumeGain
                                    )
                                    if (writtenLen > 0) {
                                        store.write(resampler.outBytes, 0, writtenLen)
                                    }
                                }
                                if (durationUs > 0L) {
                                    val effectiveEnd = minOf(durationUs, endUs)
                                    val span = (effectiveEnd - startUs).coerceAtLeast(1L)
                                    val p = ((info.presentationTimeUs - startUs).toFloat() / span).coerceIn(0f, 1f)
                                    val pct = (p * 100).toInt()
                                    if (pct != lastReportedPct) {
                                        lastReportedPct = pct
                                        onProgress(p)
                                    }
                                }
                            }
                            decoder.releaseOutputBuffer(outIdx, false)
                            if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                outputDone = true
                                break
                            }
                        }
                        else -> break
                    }
                    outIdx = decoder.dequeueOutputBuffer(info, 0L)
                }
            }
            store.finishWrites()
            val bytesPerSec = targetSampleRate * targetChannels * 2L
            AudioStreamInfo(
                durationMs = if (bytesPerSec > 0) (store.totalBytes * 1000L) / bytesPerSec else 0L,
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
        PcmDataStore(pcmOutFile.parentFile ?: context.cacheDir).use { store ->
            val info = decodeToPcmStore(
                uri = uri,
                store = store,
                startMs = startMs,
                endMs = endMs,
                targetSampleRate = targetSampleRate,
                targetChannels = targetChannels,
                volumeGain = volumeGain,
                onProgress = onProgress
            )
            BufferedOutputStream(FileOutputStream(pcmOutFile), 256 * 1024).use { bos ->
                store.forEachChunk { buf, len -> bos.write(buf, 0, len) }
            }
            info
        }
    }

    suspend fun writeWavFromStore(
        store: PcmDataStore,
        wavOutFile: File,
        sampleRate: Int = 44100,
        channels: Int = 2
    ) = withContext(Dispatchers.IO) {
        val pcmLen = store.totalBytes
        val header = buildWavHeader(pcmLen, sampleRate, channels)
        BufferedOutputStream(FileOutputStream(wavOutFile), 256 * 1024).use { bos ->
            bos.write(header)
            store.forEachChunk { buf, len -> bos.write(buf, 0, len) }
        }
    }

    suspend fun writeWavFromPcm(
        pcmFile: File,
        wavOutFile: File,
        sampleRate: Int = 44100,
        channels: Int = 2
    ) = withContext(Dispatchers.IO) {
        val pcmLen = pcmFile.length()
        val header = buildWavHeader(pcmLen, sampleRate, channels)
        BufferedOutputStream(FileOutputStream(wavOutFile), 256 * 1024).use { bos ->
            bos.write(header)
            BufferedInputStream(FileInputStream(pcmFile), 256 * 1024).use { fis ->
                fis.copyTo(bos, 256 * 1024)
            }
        }
    }

    private fun buildWavHeader(pcmLen: Long, sampleRate: Int, channels: Int): ByteArray {
        return ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt((36 + pcmLen).toInt())
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16)
            putShort(1)
            putShort(channels.toShort())
            putInt(sampleRate)
            putInt(sampleRate * channels * 2)
            putShort((channels * 2).toShort())
            putShort(16)
            put("data".toByteArray())
            putInt(pcmLen.toInt())
        }.array()
    }

    suspend fun encodeStoreToFormat(
        store: PcmDataStore,
        outFile: File,
        outputFormat: AudioOutputFormat,
        sampleRate: Int = 44100,
        channels: Int = 2,
        bitrateBps: Int = 192_000,
        onProgress: (Float) -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        if (outputFormat == AudioOutputFormat.WAV) {
            writeWavFromStore(store, outFile, sampleRate, channels)
            onProgress(1f)
            return@withContext
        }

        val totalBytes = store.totalBytes.coerceAtLeast(1L)

        if (outputFormat == AudioOutputFormat.MP3) {
            val bitrateKbps = (bitrateBps / 1000).coerceIn(64, 320)
            BufferedOutputStream(FileOutputStream(outFile), 256 * 1024).use { bos ->
                Mp3LameEncoder(
                    sampleRate = sampleRate,
                    channels = channels,
                    bitrateKbps = bitrateKbps,
                    quality = 5
                ).use { mp3Encoder ->
                    var processed = 0L
                    var lastPct = -1
                    val frameBytes = channels.coerceIn(1, 2) * 2
                    val stepBytes = (64 * 1024) - ((64 * 1024) % frameBytes)
                    store.forEachChunk { buf, len ->
                        var offset = 0
                        while (offset < len && coroutineContext.isActive) {
                            val slice = minOf(stepBytes, len - offset)
                            val aligned = (slice / frameBytes) * frameBytes
                            if (aligned > 0) {
                                mp3Encoder.encodePcm16Le(buf, offset, aligned, bos)
                                offset += aligned
                                processed += aligned
                                val p = (processed.toFloat() / totalBytes).coerceIn(0f, 0.98f)
                                val pct = (p * 100).toInt()
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(p)
                                }
                            } else {
                                break
                            }
                        }
                    }
                    mp3Encoder.finish(bos)
                }
            }
            onProgress(1f)
            return@withContext
        }

        store.openInputStream().use { inputStream ->
            encodeInputStreamWithMediaCodec(
                pcmInput = inputStream,
                totalBytes = totalBytes,
                outFile = outFile,
                outputFormat = outputFormat,
                sampleRate = sampleRate,
                channels = channels,
                bitrateBps = bitrateBps,
                onProgress = onProgress
            )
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
        val totalBytes = pcmFile.length().coerceAtLeast(1L)
        if (outputFormat == AudioOutputFormat.MP3) {
            val bitrateKbps = (bitrateBps / 1000).coerceIn(64, 320)
            BufferedOutputStream(FileOutputStream(outFile), 256 * 1024).use { bos ->
                Mp3LameEncoder(sampleRate, channels, bitrateKbps, quality = 5).use { mp3Encoder ->
                    val frameBytes = channels.coerceIn(1, 2) * 2
                    val buf = ByteArray((64 * 1024) - ((64 * 1024) % frameBytes))
                    var processed = 0L
                    BufferedInputStream(FileInputStream(pcmFile), 256 * 1024).use { bis ->
                        while (coroutineContext.isActive) {
                            val n = bis.read(buf)
                            if (n <= 0) break
                            val aligned = (n / frameBytes) * frameBytes
                            if (aligned > 0) {
                                mp3Encoder.encodePcm16Le(buf, 0, aligned, bos)
                                processed += aligned
                                onProgress((processed.toFloat() / totalBytes).coerceIn(0f, 0.98f))
                            }
                        }
                    }
                    mp3Encoder.finish(bos)
                }
            }
            onProgress(1f)
            return@withContext
        }
        BufferedInputStream(FileInputStream(pcmFile), 256 * 1024).use { bis ->
            encodeInputStreamWithMediaCodec(
                pcmInput = bis,
                totalBytes = totalBytes,
                outFile = outFile,
                outputFormat = outputFormat,
                sampleRate = sampleRate,
                channels = channels,
                bitrateBps = bitrateBps,
                onProgress = onProgress
            )
        }
    }

    private suspend fun encodeInputStreamWithMediaCodec(
        pcmInput: InputStream,
        totalBytes: Long,
        outFile: File,
        outputFormat: AudioOutputFormat,
        sampleRate: Int,
        channels: Int,
        bitrateBps: Int,
        onProgress: (Float) -> Unit
    ) {
        val mime = when (outputFormat) {
            AudioOutputFormat.M4A, AudioOutputFormat.AAC -> MediaFormat.MIMETYPE_AUDIO_AAC
            AudioOutputFormat.OGG -> MediaFormat.MIMETYPE_AUDIO_OPUS
            AudioOutputFormat.FLAC -> MediaFormat.MIMETYPE_AUDIO_FLAC
            AudioOutputFormat.MP3 -> "audio/mpeg"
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
            setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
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
                rawStream = BufferedOutputStream(FileOutputStream(outFile), 256 * 1024)
            } else {
                muxer = MediaMuxer(outFile.absolutePath, muxerFormat)
            }

            var bytesReadTotal = 0L
            var ptsUs = 0L
            val frameBytes = 2 * effectiveChannels
            val chunk = ByteArray(16_384 - (16_384 % frameBytes))
            var frameScratch = ByteArray(16_384)
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var lastPct = -1

            while (!outputDone && coroutineContext.isActive) {
                if (!inputDone) {
                    var feedCount = 0
                    while (feedCount < 4) {
                        val inIdx = encoder.dequeueInputBuffer(if (feedCount == 0) 1_500L else 0L)
                        if (inIdx < 0) break
                        val buf = encoder.getInputBuffer(inIdx)!!
                        val rawMax = minOf(chunk.size, buf.remaining())
                        val alignedMax = (rawMax / frameBytes) * frameBytes
                        val n = if (alignedMax > 0) pcmInput.read(chunk, 0, alignedMax) else -1
                        if (n <= 0) {
                            encoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                            break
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
                                val p = (bytesReadTotal.toFloat() / totalBytes).coerceIn(0f, 0.99f)
                                val pct = (p * 100).toInt()
                                if (pct != lastPct) {
                                    lastPct = pct
                                    onProgress(p)
                                }
                            } else {
                                encoder.queueInputBuffer(inIdx, 0, 0, ptsUs, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                                inputDone = true
                                break
                            }
                        }
                        feedCount++
                    }
                }

                var outIdx = encoder.dequeueOutputBuffer(info, 1_500L)
                while (true) {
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
                                    if (frameScratch.size < info.size) {
                                        frameScratch = ByteArray(maxOf(info.size, frameScratch.size * 2))
                                    }
                                    outBuf.get(frameScratch, 0, info.size)
                                    if (isConfig) {
                                        if (outputFormat == AudioOutputFormat.FLAC && !flacHeaderWritten) {
                                            writeFlacStreamHeaderIfNeeded(rawStream!!, frameScratch.copyOf(info.size))
                                            flacHeaderWritten = true
                                        }
                                    } else {
                                        when (outputFormat) {
                                            AudioOutputFormat.AAC -> {
                                                val adts = buildAdtsHeader(
                                                    aacPayloadLen = info.size,
                                                    sampleRate = aacRate,
                                                    channels = aacChannels,
                                                    profile = aacProfile
                                                )
                                                rawStream!!.write(adts)
                                                rawStream.write(frameScratch, 0, info.size)
                                            }
                                            AudioOutputFormat.FLAC -> {
                                                rawStream!!.write(frameScratch, 0, info.size)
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
                                break
                            }
                        }
                        else -> break
                    }
                    outIdx = encoder.dequeueOutputBuffer(info, 0L)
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

    /**
     * Fast single-session RAM-buffered conversion or trim to any [AudioOutputFormat] including MP3.
     */
    suspend fun transcodeUriToFile(
        uri: Uri,
        outFile: File,
        outputFormat: AudioOutputFormat,
        startMs: Long = 0L,
        endMs: Long = -1L,
        bitrateBps: Int = 192_000,
        spillDir: File = File(context.cacheDir, "nt_work"),
        onProgress: (Float) -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        val targetRate = if (outputFormat == AudioOutputFormat.OGG) 48000 else 44100
        PcmDataStore(spillDir).use { store ->
            decodeToPcmStore(
                uri = uri,
                store = store,
                startMs = startMs,
                endMs = endMs,
                targetSampleRate = targetRate,
                targetChannels = 2
            ) { p -> onProgress(p * 0.55f) }
            encodeStoreToFormat(
                store = store,
                outFile = outFile,
                outputFormat = outputFormat,
                sampleRate = targetRate,
                channels = 2,
                bitrateBps = bitrateBps
            ) { p -> onProgress(0.55f + p * 0.45f) }
        }
    }

    /**
     * Applies playback speed (`0.2x..10.0x`) via Sonic directly in RAM and encodes to any [AudioOutputFormat] including MP3.
     */
    suspend fun applySpeedUriToFile(
        uri: Uri,
        outFile: File,
        speed: Float,
        preservePitch: Boolean,
        outputFormat: AudioOutputFormat,
        bitrateBps: Int = 192_000,
        spillDir: File = File(context.cacheDir, "nt_work"),
        onProgress: (Float) -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        val targetRate = if (outputFormat == AudioOutputFormat.OGG) 48000 else 44100
        val channels = 2
        val safeSpeed = speed.coerceIn(0.2f, 10.0f)

        PcmDataStore(spillDir).use { decodedStore ->
            decodeToPcmStore(
                uri = uri,
                store = decodedStore,
                targetSampleRate = targetRate,
                targetChannels = channels
            ) { p -> onProgress(p * 0.40f) }

            PcmDataStore(spillDir).use { speedStore ->
                val sonic = SonicAudioProcessor().apply {
                    setSpeed(safeSpeed)
                    setPitch(if (preservePitch) 1.0f else safeSpeed)
                }
                sonic.configure(AudioProcessor.AudioFormat(targetRate, channels, C.ENCODING_PCM_16BIT))
                sonic.flush()

                var sonicScratch = ByteArray(64 * 1024)
                val totalIn = decodedStore.totalBytes.coerceAtLeast(1L)
                var processedIn = 0L

                fun drainSonic() {
                    while (true) {
                        val outBuf = sonic.output
                        val rem = outBuf.remaining()
                        if (rem <= 0) break
                        sonicScratch = speedStore.writeByteBuffer(outBuf, rem, sonicScratch)
                    }
                }

                decodedStore.forEachChunk { buf, len ->
                    val inBb = ByteBuffer.wrap(buf, 0, len).order(ByteOrder.LITTLE_ENDIAN)
                    while (inBb.hasRemaining() && coroutineContext.isActive) {
                        sonic.queueInput(inBb)
                        drainSonic()
                    }
                    processedIn += len
                    onProgress(0.40f + (processedIn.toFloat() / totalIn) * 0.25f)
                }
                sonic.queueEndOfStream()
                drainSonic()
                sonic.reset()
                speedStore.finishWrites()

                encodeStoreToFormat(
                    store = speedStore,
                    outFile = outFile,
                    outputFormat = outputFormat,
                    sampleRate = targetRate,
                    channels = channels,
                    bitrateBps = bitrateBps
                ) { p -> onProgress(0.65f + p * 0.35f) }
            }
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
        PcmDataStore(tempWorkDir).use { masterStore ->
            val totalSteps = clips.sumOf { it.repeatCount.coerceAtLeast(1) }.coerceAtLeast(1)
            var stepIdx = 0
            val silenceChunk = ByteArray(64 * 1024)
            for (clip in clips) {
                PcmDataStore(tempWorkDir, maxRamBytes = 24L * 1024 * 1024).use { clipStore ->
                    decodeToPcmStore(
                        uri = clip.uri,
                        store = clipStore,
                        targetSampleRate = sampleRate,
                        targetChannels = channels,
                        volumeGain = clip.volumeGain
                    )
                    val repeats = clip.repeatCount.coerceAtLeast(1)
                    val gapBytes = ((clip.gapAfterMs.coerceAtLeast(0L) * sampleRate * channels * 2L) / 1000L).toInt()
                    repeat(repeats) { repIndex ->
                        clipStore.forEachChunk { buf, len ->
                            masterStore.write(buf, 0, len)
                        }
                        if (gapBytes > 0 && (repIndex < repeats - 1 || clip != clips.last())) {
                            var rem = gapBytes
                            while (rem > 0) {
                                val w = minOf(rem, silenceChunk.size)
                                masterStore.write(silenceChunk, 0, w)
                                rem -= w
                            }
                        }
                        stepIdx++
                        onProgress((stepIdx.toFloat() / totalSteps) * 0.65f)
                    }
                }
            }
            masterStore.finishWrites()
            encodeStoreToFormat(
                store = masterStore,
                outFile = outFile,
                outputFormat = outputFormat,
                sampleRate = sampleRate,
                channels = channels,
                bitrateBps = bitrateBps
            ) { encP ->
                onProgress(0.65f + encP * 0.35f)
            }
        }
    }

    private class ReusablePcmConverter {
        private var srcSamples = ShortArray(8192)
        var outBytes = ByteArray(32768)
            private set

        fun convert(
            input: ByteArray,
            inputLen: Int,
            srcRate: Int,
            srcChannels: Int,
            dstRate: Int,
            dstChannels: Int,
            gain: Float
        ): Int {
            val chIn = srcChannels.coerceAtLeast(1)
            val sampleCount = inputLen / (2 * chIn)
            if (sampleCount <= 0) return 0

            val neededSrc = sampleCount * chIn
            if (srcSamples.size < neededSrc) {
                srcSamples = ShortArray(maxOf(neededSrc, srcSamples.size * 2))
            }
            var p = 0
            for (i in 0 until neededSrc) {
                val lo = input[p].toInt() and 0xFF
                val hi = input[p + 1].toInt()
                srcSamples[i] = ((hi shl 8) or lo).toShort()
                p += 2
            }

            val outCount = if (srcRate == dstRate) sampleCount else {
                ((sampleCount.toDouble() * dstRate) / srcRate).roundToInt().coerceAtLeast(1)
            }
            val totalOutBytes = outCount * dstChannels * 2
            if (outBytes.size < totalOutBytes) {
                outBytes = ByteArray(maxOf(totalOutBytes, outBytes.size * 2))
            }

            var outPos = 0
            if (srcRate == dstRate) {
                for (i in 0 until outCount) {
                    val base = i * chIn
                    for (ch in 0 until dstChannels) {
                        val mappedCh = if (chIn == 1) 0 else minOf(ch, chIn - 1)
                        val v = (srcSamples[base + mappedCh] * gain)
                            .roundToInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        outBytes[outPos++] = (v and 0xFF).toByte()
                        outBytes[outPos++] = ((v ushr 8) and 0xFF).toByte()
                    }
                }
            } else {
                val step = srcRate.toDouble() / dstRate
                var srcPos = 0.0
                for (i in 0 until outCount) {
                    val idx0 = srcPos.toInt().coerceIn(0, sampleCount - 1)
                    val idx1 = if (idx0 + 1 < sampleCount) idx0 + 1 else idx0
                    val frac = (srcPos - idx0).toFloat()
                    val base0 = idx0 * chIn
                    val base1 = idx1 * chIn
                    for (ch in 0 until dstChannels) {
                        val mappedCh = if (chIn == 1) 0 else minOf(ch, chIn - 1)
                        val s0 = srcSamples[base0 + mappedCh].toFloat()
                        val s1 = srcSamples[base1 + mappedCh].toFloat()
                        val interp = (s0 + (s1 - s0) * frac) * gain
                        val v = interp.roundToInt().coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        outBytes[outPos++] = (v and 0xFF).toByte()
                        outBytes[outPos++] = ((v ushr 8) and 0xFF).toByte()
                    }
                    srcPos += step
                }
            }
            return totalOutBytes
        }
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
}
