package com.nine.tools.core.storage

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import com.nine.tools.core.common.AppError
import com.nine.tools.core.common.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

enum class StorageCategory(val folderName: String) {
    PICTURES("pictures"),
    VIDEOS("videos"),
    MUSIC("music"),
    APK("apk"),
    PDF("pdf")
}

data class SavedOutput(
    val uri: Uri,
    val displayPath: String,
    val fileName: String,
    val sizeBytes: Long,
    val mimeType: String
)

data class InputFileMeta(
    val uri: Uri,
    val displayName: String,
    val sizeBytes: Long,
    val mimeType: String,
    val extension: String
)

class NineToolsStorage(private val context: Context) {

    fun getAvailableBytes(): Long {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        val stat = StatFs(dir.absolutePath)
        return stat.availableBytes
    }

    fun hasEnoughSpace(estimatedBytes: Long = 10L * 1024 * 1024): Boolean {
        return getAvailableBytes() > estimatedBytes
    }

    fun readInputMeta(uri: Uri): InputFileMeta {
        val cr = context.contentResolver
        var name = "file_${System.currentTimeMillis()}"
        var size = -1L
        if (uri.scheme == ContentResolver.SCHEME_FILE) {
            val f = File(uri.path ?: "")
            name = f.name.ifBlank { name }
            size = if (f.exists()) f.length() else -1L
        } else {
            runCatching {
                cr.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                    ?.use { cursor ->
                        if (cursor.moveToFirst()) {
                            val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                            val sizeIdx = cursor.getColumnIndex(OpenableColumns.SIZE)
                            if (nameIdx >= 0) name = cursor.getString(nameIdx) ?: name
                            if (sizeIdx >= 0 && !cursor.isNull(sizeIdx)) size = cursor.getLong(sizeIdx)
                        }
                    }
            }
        }
        val mime = cr.getType(uri)
            ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())
            ?: "application/octet-stream"
        val ext = name.substringAfterLast('.', "").lowercase().ifBlank {
            MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"
        }
        return InputFileMeta(uri, name, size.coerceAtLeast(0L), mime, ext)
    }

    suspend fun copyUriToTempFile(uri: Uri, prefix: String = "nt_in_", extension: String = "tmp"): File =
        withContext(Dispatchers.IO) {
            val safeExt = extension.trimStart('.').ifBlank { "tmp" }
            val tempDir = File(context.cacheDir, "nt_work").apply { mkdirs() }
            val outFile = File(tempDir, "${prefix}${System.currentTimeMillis()}_${(1000..9999).random()}.$safeExt")
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output, bufferSize = 32 * 1024)
                }
            } ?: throw IllegalStateException("Cannot open input URI: $uri")
            outFile
        }

    fun createTempWorkFile(prefix: String = "nt_tmp_", extension: String = "tmp"): File {
        val tempDir = File(context.cacheDir, "nt_work").apply { mkdirs() }
        val safeExt = extension.trimStart('.').ifBlank { "tmp" }
        return File(tempDir, "${prefix}${System.currentTimeMillis()}_${(1000..9999).random()}.$safeExt")
    }

    fun cleanTempFiles() {
        runCatching {
            File(context.cacheDir, "nt_work").deleteRecursively()
        }
    }

    suspend fun saveFileToNineTools(
        sourceFile: File,
        category: StorageCategory,
        subfolder: String,
        baseName: String,
        extension: String,
        mimeType: String
    ): SavedOutput = withContext(Dispatchers.IO) {
        if (!hasEnoughSpace(sourceFile.length() + 1024L * 1024L)) {
            throw InsufficientSpaceException()
        }
        val cleanBase = baseName.replace(Regex("[^a-zA-Z0-9_\\-\\u0600-\\u06FF ]"), "_").trim().ifBlank { "output" }
        val cleanExt = extension.trimStart('.').lowercase()
        val timestamp = FormatUtils.formatTimestampForFile()
        val finalName = "${cleanBase}_$timestamp.$cleanExt"

        val mediaUri = trySaveViaMediaStore(
            category = category,
            subfolder = subfolder,
            fileName = finalName,
            mimeType = mimeType,
            writeBlock = { os ->
                FileInputStream(sourceFile).use { it.copyTo(os, 32 * 1024) }
            }
        )
        if (mediaUri != null) {
            val rootFolder = mediaRootFolder(category)
            return@withContext SavedOutput(
                uri = mediaUri,
                displayPath = "$rootFolder/Nine Tools/${category.folderName}/$subfolder/$finalName",
                fileName = finalName,
                sizeBytes = sourceFile.length(),
                mimeType = mimeType
            )
        }

        val appFolder = File(
            context.getExternalFilesDir(null) ?: context.filesDir,
            "Nine Tools/${category.folderName}/$subfolder"
        ).apply { mkdirs() }
        val destFile = File(appFolder, finalName)
        FileInputStream(sourceFile).use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output, 32 * 1024)
            }
        }
        val providerUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", destFile)
        SavedOutput(
            uri = providerUri,
            displayPath = destFile.absolutePath,
            fileName = finalName,
            sizeBytes = destFile.length(),
            mimeType = mimeType
        )
    }

    suspend fun saveStreamToNineTools(
        category: StorageCategory,
        subfolder: String,
        baseName: String,
        extension: String,
        mimeType: String,
        writer: suspend (OutputStream) -> Unit
    ): SavedOutput = withContext(Dispatchers.IO) {
        val temp = createTempWorkFile("stage_", extension)
        try {
            FileOutputStream(temp).use { fos ->
                writer(fos)
            }
            saveFileToNineTools(temp, category, subfolder, baseName, extension, mimeType)
        } finally {
            temp.delete()
        }
    }

    suspend fun saveBytesToNineTools(
        bytes: ByteArray,
        category: StorageCategory,
        subfolder: String,
        baseName: String,
        extension: String,
        mimeType: String
    ): SavedOutput = withContext(Dispatchers.IO) {
        val temp = createTempWorkFile("bytes_", extension)
        try {
            temp.writeBytes(bytes)
            saveFileToNineTools(temp, category, subfolder, baseName, extension, mimeType)
        } finally {
            temp.delete()
        }
    }

    fun createAppOutputDirectory(category: StorageCategory, subfolder: String, bundleName: String): File {
        val dir = File(
            context.getExternalFilesDir(Environment.DIRECTORY_DOCUMENTS) ?: context.filesDir,
            "Nine Tools/${category.folderName}/$subfolder/${bundleName}_${FormatUtils.formatTimestampForFile()}"
        )
        dir.mkdirs()
        return dir
    }

    private fun mediaRootFolder(category: StorageCategory): String = when (category) {
        StorageCategory.PICTURES -> Environment.DIRECTORY_PICTURES
        StorageCategory.VIDEOS -> Environment.DIRECTORY_MOVIES
        StorageCategory.MUSIC -> Environment.DIRECTORY_MUSIC
        StorageCategory.APK, StorageCategory.PDF -> Environment.DIRECTORY_DOCUMENTS
    }

    private fun trySaveViaMediaStore(
        category: StorageCategory,
        subfolder: String,
        fileName: String,
        mimeType: String,
        writeBlock: (OutputStream) -> Unit
    ): Uri? {
        val cr = context.contentResolver
        val relPath = "${mediaRootFolder(category)}/Nine Tools/${category.folderName}/$subfolder"
        val collection = when (category) {
            StorageCategory.PICTURES -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            StorageCategory.VIDEOS -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            StorageCategory.MUSIC -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            StorageCategory.APK, StorageCategory.PDF -> MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
        }
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
            put(MediaStore.MediaColumns.MIME_TYPE, mimeType)
            put(MediaStore.MediaColumns.RELATIVE_PATH, relPath)
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        return runCatching {
            val uri = cr.insert(collection, values) ?: return null
            try {
                cr.openOutputStream(uri)?.use { os -> writeBlock(os) }
                    ?: throw IllegalStateException("Null output stream")
                values.clear()
                values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                cr.update(uri, values, null, null)
                uri
            } catch (e: Throwable) {
                runCatching { cr.delete(uri, null, null) }
                null
            }
        }.getOrNull()
    }

    fun openUriIntent(uriString: String, mimeType: String): Intent? {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        return Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun shareUriIntent(uriString: String, mimeType: String, title: String): Intent? {
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return null
        val send = Intent(Intent.ACTION_SEND).apply {
            type = mimeType.ifBlank { "*/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return Intent.createChooser(send, title).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
    }

    fun deleteOutputUri(uriString: String): Boolean {
        if (uriString.isBlank()) return false
        return runCatching {
            val uri = Uri.parse(uriString)
            if (uri.scheme == ContentResolver.SCHEME_FILE) {
                File(uri.path ?: "").delete()
            } else {
                context.contentResolver.delete(uri, null, null) > 0
            }
        }.getOrDefault(false)
    }

    fun openInputStream(uri: Uri): InputStream? = runCatching {
        context.contentResolver.openInputStream(uri)
    }.getOrNull()
}

class InsufficientSpaceException : Exception("Insufficient storage space")

fun Throwable.toAppError(): AppError = when (this) {
    is InsufficientSpaceException -> AppError.InsufficientStorage()
    is OutOfMemoryError -> AppError.OutOfMemory()
    is kotlinx.coroutines.CancellationException -> AppError.Cancelled()
    is SecurityException -> AppError.StorageError(localizedMessage ?: "Permission denied")
    else -> AppError.Unknown(localizedMessage ?: javaClass.simpleName)
}
