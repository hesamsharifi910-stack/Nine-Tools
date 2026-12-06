package com.nine.tools.feature.images

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import com.nine.tools.core.common.RamBudget
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream

data class CustomFontEntry(
    val id: String,
    val displayName: String,
    val extension: String,
    val file: File
)

class CustomFontManager(private val context: Context) {

    private val fontsDir: File
        get() = File(context.filesDir, "custom_fonts").apply {
            if (!exists()) mkdirs()
        }

    fun listFonts(): List<CustomFontEntry> {
        val dir = fontsDir
        val files = dir.listFiles() ?: return emptyList()
        return files
            .filter { it.isFile && (it.extension.equals("ttf", true) || it.extension.equals("otf", true)) }
            .sortedByDescending { it.lastModified() }
            .map { file ->
                CustomFontEntry(
                    id = file.name,
                    displayName = cleanDisplayName(file.nameWithoutExtension),
                    extension = file.extension.uppercase(),
                    file = file
                )
            }
    }

    fun importFont(uri: Uri): Result<CustomFontEntry> = runCatching {
        val rawName = queryDisplayName(uri) ?: "custom_font_${System.currentTimeMillis()}"
        var ext = rawName.substringAfterLast('.', "").lowercase()
        val tempFile = File(fontsDir, ".staging_${System.currentTimeMillis()}.tmp")
        try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val ioBuf = RamBudget.DEFAULT_IO_BUFFER_BYTES
                BufferedOutputStream(FileOutputStream(tempFile), ioBuf).use { output ->
                    input.copyTo(output, bufferSize = ioBuf)
                }
            } ?: throw IllegalStateException("Cannot open font file")

            if (tempFile.length() < 64L) {
                throw IllegalArgumentException("Invalid or empty font file")
            }
            if (ext != "ttf" && ext != "otf") {
                ext = sniffFontExtension(tempFile)
                    ?: throw IllegalArgumentException("Only .ttf and .otf font files are supported")
            }

            // Verify Android Skia can parse the font before keeping it permanently
            val parsed = runCatching { Typeface.createFromFile(tempFile) }.getOrNull()
            if (parsed == null || parsed === Typeface.DEFAULT) {
                // Check strict magic header if Typeface.createFromFile silently fell back
                if (sniffFontExtension(tempFile) == null) {
                    throw IllegalArgumentException("Corrupted or unsupported font file")
                }
            }

            val base = rawName.substringBeforeLast('.')
                .replace(Regex("[^a-zA-Z0-9_\\-\\u0600-\\u06FF ]"), "_")
                .trim()
                .ifBlank { "font_${System.currentTimeMillis()}" }
            var target = File(fontsDir, "$base.$ext")
            var suffix = 1
            while (target.exists()) {
                target = File(fontsDir, "${base}_$suffix.$ext")
                suffix++
            }
            if (!tempFile.renameTo(target)) {
                tempFile.copyTo(target, overwrite = true)
                tempFile.delete()
            }
            CustomFontEntry(
                id = target.name,
                displayName = cleanDisplayName(target.nameWithoutExtension),
                extension = ext.uppercase(),
                file = target
            )
        } finally {
            if (tempFile.exists()) runCatching { tempFile.delete() }
        }
    }

    fun deleteFont(entry: CustomFontEntry): Boolean {
        return runCatching { entry.file.delete() }.getOrDefault(false)
    }

    fun loadTypeface(path: String?): Typeface? {
        if (path.isNullOrBlank()) return null
        val file = File(path)
        if (!file.exists()) return null
        return runCatching { Typeface.createFromFile(file) }.getOrNull()
    }

    private fun queryDisplayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0) c.getString(idx) else null
            } else null
        }
    }.getOrNull()

    private fun sniffFontExtension(file: File): String? {
        val header = ByteArray(4)
        val read = runCatching { file.inputStream().use { it.read(header) } }.getOrDefault(0)
        if (read < 4) return null
        // OTF: "OTTO"
        if (header[0] == 'O'.code.toByte() && header[1] == 'T'.code.toByte() &&
            header[2] == 'T'.code.toByte() && header[3] == 'O'.code.toByte()
        ) {
            return "otf"
        }
        // TTF: 0x00010000 or "true" or "ttcf"
        if ((header[0].toInt() == 0 && header[1].toInt() == 1 && header[2].toInt() == 0 && header[3].toInt() == 0) ||
            (header[0] == 't'.code.toByte() && header[1] == 'r'.code.toByte() && header[2] == 'u'.code.toByte() && header[3] == 'e'.code.toByte()) ||
            (header[0] == 't'.code.toByte() && header[1] == 't'.code.toByte() && header[2] == 'c'.code.toByte() && header[3] == 'f'.code.toByte())
        ) {
            return "ttf"
        }
        return null
    }

    private fun cleanDisplayName(raw: String): String {
        return raw.replace('_', ' ').trim().ifBlank { "Custom Font" }
    }
}
