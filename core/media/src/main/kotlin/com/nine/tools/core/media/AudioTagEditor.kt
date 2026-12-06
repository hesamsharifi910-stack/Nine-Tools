package com.nine.tools.core.media

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import com.nine.tools.core.common.RamBudget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

data class AudioMetadata(
    val title: String = "",
    val artist: String = "",
    val album: String = "",
    val albumArtist: String = "",
    val genre: String = "",
    val year: String = "",
    val trackNumber: String = "",
    val composer: String = "",
    val comment: String = "",
    val formatLabel: String = "",
    val coverArtBytes: ByteArray? = null,
    val editable: Boolean = true,
    val requiresMp3Conversion: Boolean = false
)

class AudioTagEditor(private val context: Context) {

    suspend fun readMetadata(uri: Uri, extension: String): AudioMetadata = withContext(Dispatchers.IO) {
        val retriever = MediaMetadataRetriever()
        var title = ""
        var artist = ""
        var album = ""
        var albumArtist = ""
        var genre = ""
        var year = ""
        var track = ""
        var composer = ""
        var cover: ByteArray? = null

        try {
            retriever.setDataSource(context, uri)
            title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE).orEmpty()
            artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST).orEmpty()
            album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM).orEmpty()
            albumArtist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST).orEmpty()
            genre = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_GENRE).orEmpty()
            year = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_YEAR).orEmpty()
            track = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CD_TRACK_NUMBER).orEmpty()
            composer = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_COMPOSER).orEmpty()
            cover = retriever.embeddedPicture
        } finally {
            runCatching { retriever.release() }
        }

        val ext = extension.lowercase()
        var comment = ""
        if (ext == "mp3") {
            readId3v2Frames(uri)?.let { frames ->
                title = frames["TIT2"] ?: title
                artist = frames["TPE1"] ?: artist
                album = frames["TALB"] ?: album
                albumArtist = frames["TPE2"] ?: albumArtist
                genre = frames["TCON"] ?: genre
                year = frames["TYER"] ?: frames["TDRC"] ?: year
                track = frames["TRCK"] ?: track
                composer = frames["TCOM"] ?: composer
                comment = frames["COMM"] ?: ""
            }
        }
        val isMp3 = ext == "mp3"
        AudioMetadata(
            title = title,
            artist = artist,
            album = album,
            albumArtist = albumArtist,
            genre = genre,
            year = year,
            trackNumber = track,
            composer = composer,
            comment = comment,
            formatLabel = ext.uppercase(),
            coverArtBytes = cover,
            editable = true,
            requiresMp3Conversion = !isMp3
        )
    }

    suspend fun writeMp3MetadataAndCover(
        sourceFile: File,
        destFile: File,
        metadata: AudioMetadata,
        coverArtBytes: ByteArray?,
        removeCover: Boolean
    ) = withContext(Dispatchers.IO) {
        val headerProbe = ByteArray(10)
        val probeRead = BufferedInputStream(FileInputStream(sourceFile), 1024).use { it.read(headerProbe) }
        val audioOffset = if (probeRead == 10) findId3v2EndOffset(headerProbe).toLong().coerceAtMost(sourceFile.length()) else 0L

        val framesOut = ByteArrayOutputStream(8192)
        fun addTextFrame(id: String, value: String) {
            if (value.isBlank()) return
            val strBytes = value.toByteArray(Charsets.UTF_8)
            val payload = ByteArray(1 + strBytes.size)
            payload[0] = 0x03 // UTF-8
            System.arraycopy(strBytes, 0, payload, 1, strBytes.size)
            writeId3v23Frame(framesOut, id, payload)
        }

        addTextFrame("TIT2", metadata.title)
        addTextFrame("TPE1", metadata.artist)
        addTextFrame("TALB", metadata.album)
        addTextFrame("TPE2", metadata.albumArtist)
        addTextFrame("TCON", metadata.genre)
        addTextFrame("TYER", metadata.year)
        addTextFrame("TRCK", metadata.trackNumber)
        addTextFrame("TCOM", metadata.composer)

        if (metadata.comment.isNotBlank()) {
            val commentBytes = metadata.comment.toByteArray(Charsets.UTF_8)
            val commPayload = ByteArray(1 + 3 + 1 + commentBytes.size)
            commPayload[0] = 0x03 // UTF-8
            commPayload[1] = 'e'.code.toByte()
            commPayload[2] = 'n'.code.toByte()
            commPayload[3] = 'g'.code.toByte()
            commPayload[4] = 0x00 // empty short description
            System.arraycopy(commentBytes, 0, commPayload, 5, commentBytes.size)
            writeId3v23Frame(framesOut, "COMM", commPayload)
        }

        val finalCover = if (removeCover) null else coverArtBytes
        if (finalCover != null && finalCover.isNotEmpty()) {
            val mime = "image/jpeg".toByteArray(Charsets.ISO_8859_1)
            val apic = ByteArrayOutputStream()
            apic.write(0x00) // ISO-8859-1
            apic.write(mime)
            apic.write(0x00) // null terminator
            apic.write(0x03) // Cover (front)
            apic.write(0x00) // empty description
            apic.write(finalCover)
            writeId3v23Frame(framesOut, "APIC", apic.toByteArray())
        }

        val framesBytes = framesOut.toByteArray()
        val tagHeader = ByteArray(10)
        tagHeader[0] = 'I'.code.toByte()
        tagHeader[1] = 'D'.code.toByte()
        tagHeader[2] = '3'.code.toByte()
        tagHeader[3] = 3 // ID3v2.3
        tagHeader[4] = 0
        tagHeader[5] = 0
        val synchsafe = encodeSynchsafe(framesBytes.size)
        System.arraycopy(synchsafe, 0, tagHeader, 6, 4)

        val ioBuf = RamBudget.DEFAULT_IO_BUFFER_BYTES
        BufferedOutputStream(FileOutputStream(destFile), ioBuf).use { bos ->
            bos.write(tagHeader)
            bos.write(framesBytes)
            BufferedInputStream(FileInputStream(sourceFile), ioBuf).use { bis ->
                var toSkip = audioOffset
                while (toSkip > 0L) {
                    val skipped = bis.skip(toSkip)
                    if (skipped <= 0L) {
                        if (bis.read() == -1) break
                        toSkip--
                    } else {
                        toSkip -= skipped
                    }
                }
                bis.copyTo(bos, ioBuf)
            }
            bos.flush()
        }
    }

    private fun writeId3v23Frame(out: ByteArrayOutputStream, id: String, payload: ByteArray) {
        out.write(id.toByteArray(Charsets.ISO_8859_1))
        val sizeBytes = ByteBuffer.allocate(4).order(ByteOrder.BIG_ENDIAN).putInt(payload.size).array()
        out.write(sizeBytes)
        out.write(0) // flags 1
        out.write(0) // flags 2
        out.write(payload)
    }

    private fun findId3v2EndOffset(data: ByteArray): Int {
        if (data.size < 10) return 0
        if (data[0] == 'I'.code.toByte() && data[1] == 'D'.code.toByte() && data[2] == '3'.code.toByte()) {
            val size = decodeSynchsafe(data, 6)
            return (10 + size).coerceAtMost(data.size)
        }
        return 0
    }

    private fun readId3v2Frames(uri: Uri): Map<String, String>? = runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            val header = ByteArray(10)
            if (stream.read(header) != 10) return@use null
            if (header[0] != 'I'.code.toByte() || header[1] != 'D'.code.toByte() || header[2] != '3'.code.toByte()) {
                return@use null
            }
            val major = header[3].toInt() and 0xFF
            val tagSize = decodeSynchsafe(header, 6).coerceAtMost(2 * 1024 * 1024)
            val body = ByteArray(tagSize)
            var read = 0
            while (read < tagSize) {
                val n = stream.read(body, read, tagSize - read)
                if (n <= 0) break
                read += n
            }
            val map = mutableMapOf<String, String>()
            var pos = 0
            while (pos + 10 <= read) {
                val frameId = String(body, pos, 4, Charsets.ISO_8859_1)
                if (frameId.all { it == '\u0000' }) break
                val frameSize = if (major >= 4) decodeSynchsafe(body, pos + 4) else {
                    ByteBuffer.wrap(body, pos + 4, 4).order(ByteOrder.BIG_ENDIAN).int
                }
                pos += 10
                if (frameSize <= 0 || pos + frameSize > read) break
                if (frameId.startsWith("T") || frameId == "COMM") {
                    val text = decodeId3String(body, pos, frameSize, frameId == "COMM")
                    if (text.isNotBlank()) map[frameId] = text
                }
                pos += frameSize
            }
            map
        }
    }.getOrNull()

    private fun decodeId3String(buf: ByteArray, offset: Int, len: Int, isComment: Boolean): String {
        if (len <= 1) return ""
        val enc = buf[offset].toInt() and 0xFF
        var start = offset + 1
        if (isComment && len > 4) {
            start += 3 // skip lang
            while (start < offset + len && buf[start] != 0.toByte()) start++
            if (start < offset + len) start++
            if (enc == 1 && start < offset + len && buf[start] == 0.toByte()) start++
        }
        val count = (offset + len - start).coerceAtLeast(0)
        val charset = when (enc) {
            1 -> Charsets.UTF_16
            2 -> Charsets.UTF_16BE
            3 -> Charsets.UTF_8
            else -> Charsets.ISO_8859_1
        }
        return String(buf, start, count, charset).trim('\u0000', ' ')
    }

    private fun encodeSynchsafe(value: Int): ByteArray = byteArrayOf(
        ((value shr 21) and 0x7F).toByte(),
        ((value shr 14) and 0x7F).toByte(),
        ((value shr 7) and 0x7F).toByte(),
        (value and 0x7F).toByte()
    )

    private fun decodeSynchsafe(data: ByteArray, offset: Int): Int {
        return ((data[offset].toInt() and 0x7F) shl 21) or
            ((data[offset + 1].toInt() and 0x7F) shl 14) or
            ((data[offset + 2].toInt() and 0x7F) shl 7) or
            (data[offset + 3].toInt() and 0x7F)
    }
}
