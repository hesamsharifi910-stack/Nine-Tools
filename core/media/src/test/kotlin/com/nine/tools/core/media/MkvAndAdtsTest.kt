package com.nine.tools.core.media

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MkvAndAdtsTest {

    @Test
    fun `annexBToAvccSample converts 4-byte and 3-byte start codes to 4-byte AVCC lengths`() {
        val annexB = byteArrayOf(
            0x00, 0x00, 0x00, 0x01, 0x65, 0x88.toByte(), 0x84.toByte(),
            0x00, 0x00, 0x01, 0x41, 0x9A.toByte()
        )
        val avcc = MkvEbmlMuxer.annexBToAvccSample(annexB)
        val expected = byteArrayOf(
            0x00, 0x00, 0x00, 0x03, 0x65, 0x88.toByte(), 0x84.toByte(),
            0x00, 0x00, 0x00, 0x02, 0x41, 0x9A.toByte()
        )
        assertArrayEquals(expected, avcc)
    }

    @Test
    fun `annexBToAvccSample preserves already length-prefixed AVCC samples`() {
        val avcc = byteArrayOf(
            0x00, 0x00, 0x00, 0x04, 0x65, 0x01, 0x02, 0x03,
            0x00, 0x00, 0x00, 0x02, 0x41, 0x04
        )
        val result = MkvEbmlMuxer.annexBToAvccSample(avcc)
        assertArrayEquals(avcc, result)
    }

    @Test
    fun `buildAvccCodecPrivate extracts SPS and PPS from Annex-B CSD`() {
        val sps = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x67, 0x64, 0x00, 0x28, 0xAC.toByte())
        val pps = byteArrayOf(0x00, 0x00, 0x00, 0x01, 0x68, 0xEE.toByte(), 0x3C, 0x80.toByte())

        val avccConfig = MkvEbmlMuxer.buildAvccCodecPrivate(sps, pps)
        assertTrue(avccConfig.size > 10)
        assertEquals(0x01, avccConfig[0].toInt() and 0xFF) // configurationVersion
        assertEquals(0x64, avccConfig[1].toInt() and 0xFF) // profile (High)
        assertEquals(0x00, avccConfig[2].toInt() and 0xFF) // profile compatibility
        assertEquals(0x28, avccConfig[3].toInt() and 0xFF) // level (4.0)
        assertEquals(0xFF, avccConfig[4].toInt() and 0xFF) // lengthSizeMinusOne = 3
        assertEquals(0xE1, avccConfig[5].toInt() and 0xFF) // 1 SPS
    }

    @Test
    fun `buildAdtsHeader writes valid ADTS syncword and frame length`() {
        val payloadLen = 250
        val header = AudioPcmEngine.buildAdtsHeader(
            aacPayloadLen = payloadLen,
            sampleRate = 44100,
            channels = 2,
            profile = 2
        )
        assertEquals(7, header.size)
        assertEquals(0xFF, header[0].toInt() and 0xFF)
        assertEquals(0xF1, header[1].toInt() and 0xFF)

        val decodedLen = ((header[3].toInt() and 0x03) shl 11) or
            ((header[4].toInt() and 0xFF) shl 3) or
            ((header[5].toInt() and 0xE0) ushr 5)
        assertEquals(payloadLen + 7, decodedLen)
    }
}
