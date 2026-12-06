package com.nine.tools.core.media

import de.sciss.jump3r.mp3.BitStream
import de.sciss.jump3r.mp3.GainAnalysis
import de.sciss.jump3r.mp3.ID3Tag
import de.sciss.jump3r.mp3.Lame
import de.sciss.jump3r.mp3.LameGlobalFlags
import de.sciss.jump3r.mp3.MPEGMode
import de.sciss.jump3r.mp3.Parse
import de.sciss.jump3r.mp3.Presets
import de.sciss.jump3r.mp3.Quantize
import de.sciss.jump3r.mp3.QuantizePVT
import de.sciss.jump3r.mp3.Reservoir
import de.sciss.jump3r.mp3.Takehiro
import de.sciss.jump3r.mp3.VBRTag
import de.sciss.jump3r.mp3.VbrMode
import de.sciss.jump3r.mp3.Version
import de.sciss.jump3r.mpg.Common
import de.sciss.jump3r.mpg.Interface
import de.sciss.jump3r.mpg.MPGLib
import java.io.Closeable
import java.io.OutputStream

/**
 * Pure-JVM MPEG-1/2 Layer III (MP3) encoder powered by Jump3r's core LAME engine,
 * wired directly without requiring desktop `javax.sound.sampled` classes on Android.
 */
class Mp3LameEncoder(
    sampleRate: Int,
    channels: Int,
    bitrateKbps: Int = 192,
    quality: Int = 5
) : Closeable {

    private val lame = Lame()
    private val gfp: LameGlobalFlags
    private val safeChannels = channels.coerceIn(1, 2)

    private var leftBuf = IntArray(8192)
    private var rightBuf = IntArray(8192)
    private var mp3OutBuf = ByteArray(32_768)
    private var closed = false

    init {
        val ga = GainAnalysis()
        val bs = BitStream()
        val p = Presets()
        val qupvt = QuantizePVT()
        val qu = Quantize()
        val vbr = VBRTag()
        val ver = Version()
        val id3 = ID3Tag()
        val rv = Reservoir()
        val tak = Takehiro()
        val parse = Parse()
        val mpg = MPGLib()
        val intf = Interface()
        val common = Common()

        lame.setModules(ga, bs, p, qupvt, qu, vbr, ver, id3, mpg)
        bs.setModules(ga, mpg, ver, vbr)
        id3.setModules(bs, ver)
        p.setModules(lame)
        qu.setModules(bs, rv, qupvt, tak)
        qupvt.setModules(tak, rv, lame.enc.psy)
        rv.setModules(bs)
        tak.setModules(qupvt)
        vbr.setModules(lame, bs, ver)
        parse.setModules(ver, id3, p)
        mpg.setModules(intf, common)
        intf.setModules(vbr, common)

        val safeRate = normalizeMp3SampleRate(sampleRate)
        val safeBitrate = clampMp3Bitrate(safeRate, bitrateKbps)

        gfp = lame.lame_init().apply {
            num_channels = safeChannels
            in_samplerate = safeRate
            out_samplerate = safeRate
            mode = if (safeChannels == 1) MPEGMode.MONO else MPEGMode.JOINT_STEREO
            VBR = VbrMode.vbr_off
            brate = safeBitrate
            this.quality = quality.coerceIn(0, 9)
            write_id3tag_automatic = false
            findReplayGain = false
        }
        id3.id3tag_init(gfp)

        val rc = lame.lame_init_params(gfp)
        require(rc >= 0) { "Failed to initialize MP3 encoder (code=$rc, rate=$safeRate, ch=$safeChannels, br=$safeBitrate)" }
    }

    /**
     * Encodes 16-bit little-endian signed PCM bytes and writes resulting MP3 frames to [output].
     */
    fun encodePcm16Le(pcmBytes: ByteArray, offset: Int, length: Int, output: OutputStream) {
        if (closed || length <= 0) return
        val bytesPerFrame = safeChannels * 2
        val sampleCount = length / bytesPerFrame
        if (sampleCount <= 0) return

        ensureBuffers(sampleCount)

        if (safeChannels == 2) {
            var pos = offset
            for (i in 0 until sampleCount) {
                val lLo = pcmBytes[pos].toInt() and 0xFF
                val lHi = pcmBytes[pos + 1].toInt()
                val rLo = pcmBytes[pos + 2].toInt() and 0xFF
                val rHi = pcmBytes[pos + 3].toInt()
                leftBuf[i] = (lHi shl 24) or (lLo shl 16)
                rightBuf[i] = (rHi shl 24) or (rLo shl 16)
                pos += 4
            }
        } else {
            var pos = offset
            for (i in 0 until sampleCount) {
                val lo = pcmBytes[pos].toInt() and 0xFF
                val hi = pcmBytes[pos + 1].toInt()
                val sample32 = (hi shl 24) or (lo shl 16)
                leftBuf[i] = sample32
                rightBuf[i] = sample32
                pos += 2
            }
        }

        val written = lame.lame_encode_buffer_int(
            gfp,
            leftBuf,
            rightBuf,
            sampleCount,
            mp3OutBuf,
            0,
            mp3OutBuf.size
        )
        if (written > 0) {
            output.write(mp3OutBuf, 0, written)
        } else if (written < 0) {
            throw IllegalStateException("MP3 encode failed with code $written")
        }
    }

    fun finish(output: OutputStream) {
        if (closed) return
        val flushed = lame.lame_encode_flush(gfp, mp3OutBuf, 0, mp3OutBuf.size)
        if (flushed > 0) {
            output.write(mp3OutBuf, 0, flushed)
        }
        output.flush()
    }

    override fun close() {
        if (!closed) {
            closed = true
            runCatching { lame.lame_close(gfp) }
        }
    }

    private fun ensureBuffers(sampleCount: Int) {
        if (leftBuf.size < sampleCount) {
            leftBuf = IntArray(sampleCount)
            rightBuf = IntArray(sampleCount)
        }
        val neededOut = (1.25 * sampleCount + 7200).toInt().coerceAtLeast(16_384)
        if (mp3OutBuf.size < neededOut) {
            mp3OutBuf = ByteArray(neededOut)
        }
    }

    companion object {
        fun normalizeMp3SampleRate(sampleRate: Int): Int = when {
            sampleRate >= 46000 -> 48000
            sampleRate >= 38000 -> 44100
            sampleRate >= 28000 -> 32000
            sampleRate >= 20000 -> 22050
            else -> 44100
        }

        fun clampMp3Bitrate(sampleRate: Int, bitrateKbps: Int): Int {
            return if (sampleRate < 32000) {
                bitrateKbps.coerceIn(32, 160)
            } else {
                bitrateKbps.coerceIn(64, 320)
            }
        }
    }
}
