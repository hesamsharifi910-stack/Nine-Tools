package com.nine.tools.core.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import kotlin.math.PI
import kotlin.math.sin

class Mp3AndRamStoreTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun `Mp3LameEncoder encodes stereo 44100Hz PCM into valid MPEG Layer III frames`() {
        val sampleRate = 44100
        val channels = 2
        val totalFrames = sampleRate / 2 // 0.5 seconds
        val pcm = ByteArray(totalFrames * channels * 2)
        for (i in 0 until totalFrames) {
            val sample = (sin(2.0 * PI * 440.0 * i / sampleRate) * 16000.0).toInt().toShort()
            val lo = (sample.toInt() and 0xFF).toByte()
            val hi = ((sample.toInt() shr 8) and 0xFF).toByte()
            val pos = i * 4
            pcm[pos] = lo
            pcm[pos + 1] = hi
            pcm[pos + 2] = lo
            pcm[pos + 3] = hi
        }

        val out = ByteArrayOutputStream()
        Mp3LameEncoder(sampleRate = sampleRate, channels = channels, bitrateKbps = 192).use { encoder ->
            encoder.encodePcm16Le(pcm, 0, pcm.size, out)
            encoder.finish(out)
        }

        val mp3Bytes = out.toByteArray()
        assertTrue("Expected encoded MP3 data > 2KB, got ${mp3Bytes.size}", mp3Bytes.size > 2048)
        assertTrue("Expected valid MPEG sync header", containsMpegLayer3Sync(mp3Bytes))
    }

    @Test
    fun `Mp3LameEncoder encodes mono 44100Hz PCM without desktop sound dependencies`() {
        val sampleRate = 44100
        val totalFrames = sampleRate / 4
        val pcm = ByteArray(totalFrames * 2)
        for (i in 0 until totalFrames) {
            val sample = (sin(2.0 * PI * 880.0 * i / sampleRate) * 12000.0).toInt().toShort()
            pcm[i * 2] = (sample.toInt() and 0xFF).toByte()
            pcm[i * 2 + 1] = ((sample.toInt() shr 8) and 0xFF).toByte()
        }

        val out = ByteArrayOutputStream()
        Mp3LameEncoder(sampleRate = sampleRate, channels = 1, bitrateKbps = 128).use { encoder ->
            encoder.encodePcm16Le(pcm, 0, pcm.size, out)
            encoder.finish(out)
        }

        val mp3Bytes = out.toByteArray()
        assertTrue("Expected encoded mono MP3 data > 1KB, got ${mp3Bytes.size}", mp3Bytes.size > 1024)
        assertTrue("Expected valid MPEG sync header for mono MP3", containsMpegLayer3Sync(mp3Bytes))
    }

    @Test
    fun `PcmDataStore keeps data purely in RAM below budget and reads back identically`() {
        val spillDir = tempFolder.newFolder("ram_only")
        val payload = ByteArray(512 * 1024) { idx -> ((idx * 31) and 0xFF).toByte() }

        PcmDataStore(spillDir = spillDir, maxRamBytes = 2L * 1024 * 1024).use { store ->
            store.write(payload, 0, payload.size)
            assertEquals(payload.size.toLong(), store.totalBytes)
            assertNull("Expected no spill file when within RAM budget", store.getOverflowFileForRead())

            val collected = ByteArrayOutputStream()
            store.forEachChunk { buf, len -> collected.write(buf, 0, len) }
            assertArrayEquals(payload, collected.toByteArray())

            val viaStream = store.openInputStream().readBytes()
            assertArrayEquals(payload, viaStream)
        }
        assertEquals(0, spillDir.listFiles()?.size ?: 0)
    }

    @Test
    fun `PcmDataStore spills cleanly to disk when exceeding budget and cleans up on close`() {
        val spillDir = tempFolder.newFolder("spill")
        val payload = ByteArray(150 * 1024) { idx -> ((idx * 17 + 5) and 0xFF).toByte() }

        val spillFile = PcmDataStore(spillDir = spillDir, maxRamBytes = 64L * 1024).use { store ->
            store.write(payload, 0, 50 * 1024)
            store.write(payload, 50 * 1024, payload.size - 50 * 1024)
            assertEquals(payload.size.toLong(), store.totalBytes)

            val collected = ByteArrayOutputStream()
            store.forEachChunk { buf, len -> collected.write(buf, 0, len) }
            assertArrayEquals(payload, collected.toByteArray())

            val viaStream = store.openInputStream().readBytes()
            assertArrayEquals(payload, viaStream)

            store.getOverflowFileForRead()
        }

        assertTrue("Expected spill file to be created", spillFile != null)
        assertTrue("Expected spill file to be deleted on close", !spillFile!!.exists())
    }

    @Test
    fun `AudioOutputFormat includes MP3 as primary mpeg format`() {
        assertEquals("mp3", AudioOutputFormat.MP3.ext)
        assertEquals("audio/mpeg", AudioOutputFormat.MP3.mimeType)
        assertTrue(AudioOutputFormat.entries.first() == AudioOutputFormat.MP3)
    }

    private fun containsMpegLayer3Sync(bytes: ByteArray): Boolean {
        for (i in 0 until bytes.size - 2) {
            val b0 = bytes[i].toInt() and 0xFF
            val b1 = bytes[i + 1].toInt() and 0xFF
            // Frame sync (11 bits = 1) + Layer III bits (01 in bits 1..2 of b1)
            if (b0 == 0xFF && (b1 and 0xE0) == 0xE0 && (b1 and 0x06) == 0x02) {
                return true
            }
        }
        return false
    }
}
