package com.nine.tools.core.media

import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import com.nine.tools.core.common.RamBudget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Lightweight, spec-compliant Matroska (.mkv) EBML muxer that remuxes
 * H.264 (AVC) video and optional AAC audio from a temporary MP4 file into a valid .mkv container.
 */
object MkvEbmlMuxer {

    suspend fun remuxMp4ToMkv(
        mp4Input: File,
        mkvOutput: File,
        onProgress: (Float) -> Unit = {}
    ) = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(mp4Input.absolutePath)

            var videoTrackIdx = -1
            var audioTrackIdx = -1
            var videoFmt: MediaFormat? = null
            var audioFmt: MediaFormat? = null

            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/") && videoTrackIdx < 0) {
                    videoTrackIdx = i
                    videoFmt = fmt
                } else if (mime.startsWith("audio/") && audioTrackIdx < 0) {
                    audioTrackIdx = i
                    audioFmt = fmt
                }
            }

            require(videoTrackIdx >= 0 && videoFmt != null) {
                "No video track available to mux into MKV."
            }

            extractor.selectTrack(videoTrackIdx)
            if (audioTrackIdx >= 0) extractor.selectTrack(audioTrackIdx)

            val durationUs = if (videoFmt.containsKey(MediaFormat.KEY_DURATION)) {
                videoFmt.getLong(MediaFormat.KEY_DURATION)
            } else 0L
            val width = if (videoFmt.containsKey(MediaFormat.KEY_WIDTH)) videoFmt.getInteger(MediaFormat.KEY_WIDTH) else 1280
            val height = if (videoFmt.containsKey(MediaFormat.KEY_HEIGHT)) videoFmt.getInteger(MediaFormat.KEY_HEIGHT) else 720

            val csd0 = readCsd(videoFmt, "csd-0")
            val csd1 = readCsd(videoFmt, "csd-1")
            val avccPrivate = buildAvccCodecPrivate(csd0, csd1)

            val audioCsd = audioFmt?.let { readCsd(it, "csd-0") } ?: ByteArray(0)
            val audioSampleRate = audioFmt?.let {
                if (it.containsKey(MediaFormat.KEY_SAMPLE_RATE)) it.getInteger(MediaFormat.KEY_SAMPLE_RATE) else 44100
            } ?: 44100
            val audioChannels = audioFmt?.let {
                if (it.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) it.getInteger(MediaFormat.KEY_CHANNEL_COUNT) else 2
            } ?: 2

            if (mkvOutput.exists()) mkvOutput.delete()

            RandomAccessFile(mkvOutput, "rw").use { raf ->
                // 1. EBML Header
                val ebmlHeaderBody = ByteArrayOutputStream().apply {
                    writeUintElement(0x4286, 1) // EBMLVersion
                    writeUintElement(0x42F7, 1) // EBMLReadVersion
                    writeUintElement(0x42F2, 4) // EBMLMaxIDLength
                    writeUintElement(0x42F3, 8) // EBMLMaxSizeLength
                    writeStringElement(0x4282, "matroska") // DocType
                    writeUintElement(0x4287, 4) // DocTypeVersion
                    writeUintElement(0x4285, 2) // DocTypeReadVersion
                }.toByteArray()
                raf.write(elementBytes(0x1A45DFA3, ebmlHeaderBody))

                // 2. Segment Header (8-byte VINT placeholder to back-patch exact payload size)
                raf.write(idBytes(0x18538067))
                val segmentSizePos = raf.filePointer
                raf.write(ByteArray(8)) // placeholder
                val segmentPayloadStart = raf.filePointer

                // 3. Segment Info
                val infoBody = ByteArrayOutputStream().apply {
                    writeUintElement(0x2AD7B1, 1_000_000L) // TimestampScale = 1ms
                    writeStringElement(0x4D80, "NineToolsMuxer")
                    writeStringElement(0x5741, "NineTools 1.6")
                    if (durationUs > 0L) {
                        writeFloat64Element(0x4489, durationUs / 1000.0)
                    }
                }.toByteArray()
                raf.write(elementBytes(0x1549A966, infoBody))

                // 4. Tracks
                val tracksBody = ByteArrayOutputStream().apply {
                    // Track 1: Video
                    val videoDetails = ByteArrayOutputStream().apply {
                        writeUintElement(0xB0, width.toLong())
                        writeUintElement(0xBA, height.toLong())
                    }.toByteArray()
                    val vTrack = ByteArrayOutputStream().apply {
                        writeUintElement(0xD7, 1) // TrackNumber
                        writeUintElement(0x73C5, 1) // TrackUID
                        writeUintElement(0x83, 1) // TrackType: Video
                        writeStringElement(0x86, "V_MPEG4/ISO/AVC")
                        if (avccPrivate.isNotEmpty()) {
                            write(elementBytes(0x63A2, avccPrivate))
                        }
                        write(elementBytes(0xE0, videoDetails))
                    }.toByteArray()
                    write(elementBytes(0xAE, vTrack))

                    // Track 2: Audio (if present)
                    if (audioTrackIdx >= 0 && audioFmt != null) {
                        val audioDetails = ByteArrayOutputStream().apply {
                            writeFloat32Element(0xB5, audioSampleRate.toFloat())
                            writeUintElement(0x9F, audioChannels.toLong())
                            writeUintElement(0x6264, 16L)
                        }.toByteArray()
                        val aTrack = ByteArrayOutputStream().apply {
                            writeUintElement(0xD7, 2) // TrackNumber
                            writeUintElement(0x73C5, 2) // TrackUID
                            writeUintElement(0x83, 2) // TrackType: Audio
                            writeStringElement(0x86, "A_AAC")
                            if (audioCsd.isNotEmpty()) {
                                write(elementBytes(0x63A2, audioCsd))
                            }
                            write(elementBytes(0xE1, audioDetails))
                        }.toByteArray()
                        write(elementBytes(0xAE, aTrack))
                    }
                }.toByteArray()
                raf.write(elementBytes(0x1654AE6B, tracksBody))

                // 5. Clusters + SimpleBlocks staged via adaptive RAM buffer to minimize disk syscalls
                val buf = ByteBuffer.allocateDirect(2 * 1024 * 1024)
                val stageThresholdBytes = RamBudget.suggestedClusterStageBytes()
                val stageBuffer = ByteArrayOutputStream(stageThresholdBytes)
                var clusterStream: ByteArrayOutputStream? = null
                var clusterTimeMs = 0L

                fun drainStageToDisk(force: Boolean = false) {
                    if (stageBuffer.size() >= stageThresholdBytes || (force && stageBuffer.size() > 0)) {
                        raf.write(stageBuffer.toByteArray())
                        stageBuffer.reset()
                    }
                }

                fun flushCluster() {
                    val cs = clusterStream ?: return
                    val body = ByteArrayOutputStream(cs.size() + 16).apply {
                        writeUintElement(0xE7, clusterTimeMs)
                        write(cs.toByteArray())
                    }.toByteArray()
                    stageBuffer.write(elementBytes(0x1F43B675, body))
                    drainStageToDisk(force = false)
                    clusterStream = null
                }

                while (true) {
                    val trackIdx = extractor.sampleTrackIndex
                    if (trackIdx < 0) break
                    val sampleSize = extractor.readSampleData(buf, 0)
                    if (sampleSize < 0) break

                    val ptsUs = extractor.sampleTime.coerceAtLeast(0L)
                    val ptsMs = ptsUs / 1000L
                    val isSync = (extractor.sampleFlags and MediaCodec.BUFFER_FLAG_KEY_FRAME) != 0

                    val rawBytes = ByteArray(sampleSize)
                    buf.position(0)
                    buf.get(rawBytes, 0, sampleSize)

                    val isVideo = trackIdx == videoTrackIdx
                    val matroskaTrackNo = if (isVideo) 1 else 2
                    val payload = if (isVideo) annexBToAvccSample(rawBytes) else rawBytes

                    if (clusterStream == null ||
                        (isVideo && isSync && (ptsMs - clusterTimeMs) >= 1000L) ||
                        (ptsMs - clusterTimeMs) > 25_000L ||
                        ptsMs < clusterTimeMs
                    ) {
                        flushCluster()
                        clusterTimeMs = ptsMs
                        clusterStream = ByteArrayOutputStream(64 * 1024)
                    }

                    val relMs = (ptsMs - clusterTimeMs).coerceIn(-32768L, 32767L).toInt()
                    val flagsByte = if (!isVideo || isSync) 0x80 else 0x00
                    val block = ByteArrayOutputStream(4 + payload.size).apply {
                        write(0x80 or matroskaTrackNo)
                        write((relMs shr 8) and 0xFF)
                        write(relMs and 0xFF)
                        write(flagsByte)
                        write(payload)
                    }.toByteArray()
                    clusterStream!!.write(elementBytes(0xA3, block))

                    if (durationUs > 0L) {
                        onProgress((ptsUs.toFloat() / durationUs).coerceIn(0f, 0.99f))
                    }
                    extractor.advance()
                }
                flushCluster()
                drainStageToDisk(force = true)

                // Back-patch exact Segment payload size into 8-byte VINT
                val segmentEnd = raf.filePointer
                val segmentSize = segmentEnd - segmentPayloadStart
                raf.seek(segmentSizePos)
                raf.write(encodeFixed8ByteVint(segmentSize))
                onProgress(1f)
            }
        } finally {
            runCatching { extractor.release() }
        }
    }

    internal fun annexBToAvccSample(input: ByteArray): ByteArray {
        if (input.isEmpty()) return input
        if (!startsWithStartCode(input) && isLengthPrefixedAvcc(input)) {
            return input
        }
        val nalus = splitAnnexBNalus(input)
        if (nalus.isEmpty()) return input
        val out = ByteArrayOutputStream(input.size + nalus.size * 4)
        for (nal in nalus) {
            val len = nal.size
            out.write((len ushr 24) and 0xFF)
            out.write((len ushr 16) and 0xFF)
            out.write((len ushr 8) and 0xFF)
            out.write(len and 0xFF)
            out.write(nal)
        }
        return out.toByteArray()
    }

    internal fun buildAvccCodecPrivate(csd0: ByteArray, csd1: ByteArray): ByteArray {
        if (csd0.isEmpty()) return ByteArray(0)
        // Already AVCC configuration record (version 1, non-AnnexB)
        if (csd0[0] == 1.toByte() && !startsWithStartCode(csd0)) {
            return csd0
        }
        val allNalus = splitAnnexBNalus(csd0) + splitAnnexBNalus(csd1)
        val spsList = allNalus.filter { it.isNotEmpty() && (it[0].toInt() and 0x1F) == 7 }
        val ppsList = allNalus.filter { it.isNotEmpty() && (it[0].toInt() and 0x1F) == 8 }
        val sps = spsList.firstOrNull() ?: return csd0
        val profile = if (sps.size > 1) sps[1].toInt() and 0xFF else 0x64
        val compat = if (sps.size > 2) sps[2].toInt() and 0xFF else 0x00
        val level = if (sps.size > 3) sps[3].toInt() and 0xFF else 0x28

        return ByteArrayOutputStream().apply {
            write(0x01) // configurationVersion
            write(profile)
            write(compat)
            write(level)
            write(0xFF) // lengthSizeMinusOne = 3 (4-byte lengths)
            write(0xE0 or spsList.size.coerceAtMost(31))
            spsList.take(31).forEach { s ->
                write((s.size shr 8) and 0xFF)
                write(s.size and 0xFF)
                write(s)
            }
            write(ppsList.size.coerceAtMost(255))
            ppsList.take(255).forEach { p ->
                write((p.size shr 8) and 0xFF)
                write(p.size and 0xFF)
                write(p)
            }
        }.toByteArray()
    }

    internal fun isLengthPrefixedAvcc(data: ByteArray): Boolean {
        if (data.size < 5) return false
        var pos = 0
        var count = 0
        while (pos + 4 <= data.size) {
            val len = ((data[pos].toInt() and 0xFF) shl 24) or
                ((data[pos + 1].toInt() and 0xFF) shl 16) or
                ((data[pos + 2].toInt() and 0xFF) shl 8) or
                (data[pos + 3].toInt() and 0xFF)
            if (len <= 0 || pos + 4 + len > data.size) return false
            pos += 4 + len
            count++
        }
        return count > 0 && pos == data.size
    }

    internal fun splitAnnexBNalus(data: ByteArray): List<ByteArray> {
        if (data.isEmpty()) return emptyList()
        if (!startsWithStartCode(data)) {
            if (isLengthPrefixedAvcc(data)) {
                val nalus = mutableListOf<ByteArray>()
                var pos = 0
                while (pos + 4 <= data.size) {
                    val len = ((data[pos].toInt() and 0xFF) shl 24) or
                        ((data[pos + 1].toInt() and 0xFF) shl 16) or
                        ((data[pos + 2].toInt() and 0xFF) shl 8) or
                        (data[pos + 3].toInt() and 0xFF)
                    nalus.add(data.copyOfRange(pos + 4, pos + 4 + len))
                    pos += 4 + len
                }
                return nalus
            }
            return listOf(data)
        }
        val nalus = mutableListOf<ByteArray>()
        var i = 0
        var naluStart = -1
        while (i < data.size) {
            val scLen = startCodeLen(data, i)
            if (scLen > 0) {
                if (naluStart >= 0 && i > naluStart) {
                    nalus.add(data.copyOfRange(naluStart, i))
                }
                i += scLen
                naluStart = i
            } else {
                i++
            }
        }
        if (naluStart in 0 until data.size) {
            nalus.add(data.copyOfRange(naluStart, data.size))
        }
        return nalus
    }

    private fun startsWithStartCode(data: ByteArray): Boolean = startCodeLen(data, 0) > 0

    private fun startCodeLen(data: ByteArray, idx: Int): Int {
        if (idx + 3 <= data.size && data[idx] == 0.toByte() && data[idx + 1] == 0.toByte()) {
            if (data[idx + 2] == 1.toByte()) return 3
            if (idx + 4 <= data.size && data[idx + 2] == 0.toByte() && data[idx + 3] == 1.toByte()) return 4
        }
        return 0
    }

    private fun readCsd(fmt: MediaFormat, key: String): ByteArray {
        if (!fmt.containsKey(key)) return ByteArray(0)
        val bb = fmt.getByteBuffer(key) ?: return ByteArray(0)
        val dup = bb.duplicate()
        val arr = ByteArray(dup.remaining())
        dup.get(arr)
        return arr
    }

    internal fun encodeVintSize(size: Long): ByteArray {
        for (len in 1..8) {
            val maxExclusive = (1L shl (7 * len)) - 1L
            if (size < maxExclusive) {
                val out = ByteArray(len)
                var v = size
                for (i in len - 1 downTo 0) {
                    out[i] = (v and 0xFF).toByte()
                    v = v ushr 8
                }
                val marker = 1 shl (8 - len)
                out[0] = (out[0].toInt() or marker).toByte()
                return out
            }
        }
        return encodeFixed8ByteVint(size)
    }

    private fun encodeFixed8ByteVint(size: Long): ByteArray {
        val out = ByteArray(8)
        var v = size
        for (i in 7 downTo 1) {
            out[i] = (v and 0xFF).toByte()
            v = v ushr 8
        }
        out[0] = (0x01 or ((v and 0x7F).toInt())).toByte()
        return out
    }

    private fun idBytes(id: Int): ByteArray {
        return when {
            id <= 0xFF -> byteArrayOf(id.toByte())
            id <= 0xFFFF -> byteArrayOf((id shr 8).toByte(), id.toByte())
            id <= 0xFFFFFF -> byteArrayOf((id shr 16).toByte(), (id shr 8).toByte(), id.toByte())
            else -> byteArrayOf((id ushr 24).toByte(), (id shr 16).toByte(), (id shr 8).toByte(), id.toByte())
        }
    }

    private fun elementBytes(id: Int, body: ByteArray): ByteArray {
        val idB = idBytes(id)
        val szB = encodeVintSize(body.size.toLong())
        return ByteArray(idB.size + szB.size + body.size).apply {
            System.arraycopy(idB, 0, this, 0, idB.size)
            System.arraycopy(szB, 0, this, idB.size, szB.size)
            System.arraycopy(body, 0, this, idB.size + szB.size, body.size)
        }
    }

    private fun ByteArrayOutputStream.writeUintElement(id: Int, value: Long) {
        val bytes = when {
            value == 0L -> byteArrayOf(0)
            value <= 0xFFL -> byteArrayOf(value.toByte())
            value <= 0xFFFFL -> byteArrayOf((value shr 8).toByte(), value.toByte())
            value <= 0xFFFFFFL -> byteArrayOf((value shr 16).toByte(), (value shr 8).toByte(), value.toByte())
            value <= 0xFFFFFFFFL -> byteArrayOf((value ushr 24).toByte(), (value shr 16).toByte(), (value shr 8).toByte(), value.toByte())
            else -> ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putLong(value).array()
        }
        write(elementBytes(id, bytes))
    }

    private fun ByteArrayOutputStream.writeStringElement(id: Int, text: String) {
        write(elementBytes(id, text.toByteArray(Charsets.UTF_8)))
    }

    private fun ByteArrayOutputStream.writeFloat32Element(id: Int, value: Float) {
        val b = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putFloat(value).array()
        write(elementBytes(id, b))
    }

    private fun ByteArrayOutputStream.writeFloat64Element(id: Int, value: Double) {
        val b = ByteBuffer.allocate(8).order(ByteOrder.BIG_ENDIAN).putDouble(value).array()
        write(elementBytes(id, b))
    }
}
