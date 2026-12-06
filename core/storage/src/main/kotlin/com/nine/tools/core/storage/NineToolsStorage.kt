package com.nine.tools.core.storage

import android.app.RecoverableSecurityException
import android.content.ContentResolver
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.net.Uri
import android.os.Environment
import android.os.StatFs
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.documentfile.provider.DocumentFile
import com.nine.tools.core.common.AppError
import com.nine.tools.core.common.FormatUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

/**
 * Strictly the 5 requested functional folders under the root Nine Tools directory:
 * "Videos", "APK Files", "PDFs", "Images", and "Music".
 */
enum class StorageCategory(val folderName: String) {
    IMAGES("Images"),
    VIDEOS("Videos"),
    MUSIC("Music"),
    APK("APK Files"),
    PDF("PDFs")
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

enum class FileEntrySource {
    SAF,
    MEDIA_STORE,
    INTERNAL_FILE
}

data class FolderFileEntry(
    val name: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val mimeType: String,
    val extension: String,
    val uriString: String,
    val filePath: String? = null,
    val source: FileEntrySource
)

sealed interface DeleteFileResult {
    data object Deleted : DeleteFileResult
    data class NeedsUserPermission(val intentSender: IntentSender) : DeleteFileResult
    data object Failed : DeleteFileResult
}

class NineToolsStorage(
    private val context: Context,
    private val settingsRepository: SettingsRepository? = null
) {

    fun getAvailableBytes(): Long {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        val stat = StatFs(dir.absolutePath)
        return stat.availableBytes
    }

    fun hasEnoughSpace(estimatedBytes: Long = 10L * 1024 * 1024): Boolean {
        return getAvailableBytes() > estimatedBytes
    }

    fun hasPersistedSafRoot(uriString: String): Boolean {
        if (uriString.isBlank()) return false
        val uri = runCatching { Uri.parse(uriString) }.getOrNull() ?: return false
        val hasPerm = context.contentResolver.persistedUriPermissions.any {
            it.uri == uri && it.isReadPermission && it.isWritePermission
        }
        if (!hasPerm) return false
        val doc = DocumentFile.fromTreeUri(context, uri)
        return doc != null && doc.exists() && doc.isDirectory && doc.canWrite()
    }

    /**
     * Initializes `Nine Tools/` inside the user-selected root tree URI (or uses the picked
     * folder directly if already named `Nine Tools`) and ensures ONLY the 5 category subfolders exist:
     * Videos, APK Files, PDFs, Images, Music.
     */
    suspend fun initializeRootFolder(pickedTreeUri: Uri): String = withContext(Dispatchers.IO) {
        val rootDoc = DocumentFile.fromTreeUri(context, pickedTreeUri)
            ?: throw IllegalStateException("Cannot access selected folder")

        val nineToolsDir = ensureNineToolsRoot(rootDoc)
        StorageCategory.entries.forEach { category ->
            ensureSubdir(nineToolsDir, category.folderName)
        }
        val label = if (rootDoc.name.equals("Nine Tools", ignoreCase = true)) {
            "Nine Tools/"
        } else {
            val base = rootDoc.name?.takeIf { it.isNotBlank() } ?: "Root"
            "$base/Nine Tools/"
        }
        settingsRepository?.setSafRootConfig(pickedTreeUri.toString(), label)
        label
    }

    private fun ensureNineToolsRoot(pickedDoc: DocumentFile): DocumentFile {
        if (pickedDoc.name.equals("Nine Tools", ignoreCase = true) && pickedDoc.isDirectory) {
            return pickedDoc
        }
        return ensureSubdir(pickedDoc, "Nine Tools")
    }

    private fun ensureSubdir(parent: DocumentFile, name: String): DocumentFile {
        val existing = parent.findFile(name)
        if (existing != null && existing.isDirectory) return existing
        return parent.createDirectory(name)
            ?: throw IllegalStateException("Unable to create folder: $name")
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
                    input.copyTo(output, bufferSize = 256 * 1024)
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
        subfolder: String = "",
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

        // 1. Prefer user-configured SAF root `Nine Tools/<Category>/` directly
        val safUriStr = settingsRepository?.currentSafRootUri().orEmpty()
        if (safUriStr.isNotBlank() && hasPersistedSafRoot(safUriStr)) {
            val safOut = trySaveViaSaf(safUriStr, sourceFile, category, finalName, mimeType)
            if (safOut != null) return@withContext safOut
        }

        // 2. Fallback to MediaStore directly inside `Nine Tools/<Category>` (no extra sub-subfolders)
        val mediaUri = trySaveViaMediaStore(
            category = category,
            fileName = finalName,
            mimeType = mimeType,
            writeBlock = { os ->
                FileInputStream(sourceFile).use { it.copyTo(os, 256 * 1024) }
            }
        )
        if (mediaUri != null) {
            val rootFolder = mediaRootFolder(category)
            return@withContext SavedOutput(
                uri = mediaUri,
                displayPath = "$rootFolder/Nine Tools/${category.folderName}/$finalName",
                fileName = finalName,
                sizeBytes = sourceFile.length(),
                mimeType = mimeType
            )
        }

        // 3. Last-resort app-specific directory preserving the exact 5 categories
        val appFolder = File(
            context.getExternalFilesDir(null) ?: context.filesDir,
            "Nine Tools/${category.folderName}"
        ).apply { mkdirs() }
        val destFile = File(appFolder, finalName)
        FileInputStream(sourceFile).use { input ->
            FileOutputStream(destFile).use { output ->
                input.copyTo(output, 256 * 1024)
            }
        }
        val providerUri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", destFile)
        SavedOutput(
            uri = providerUri,
            displayPath = "Nine Tools/${category.folderName}/$finalName",
            fileName = finalName,
            sizeBytes = destFile.length(),
            mimeType = mimeType
        )
    }

    private fun trySaveViaSaf(
        safUriStr: String,
        sourceFile: File,
        category: StorageCategory,
        finalName: String,
        mimeType: String
    ): SavedOutput? = runCatching {
        val treeUri = Uri.parse(safUriStr)
        val rootDoc = DocumentFile.fromTreeUri(context, treeUri) ?: return null
        val nineToolsDir = ensureNineToolsRoot(rootDoc)
        val catDir = ensureSubdir(nineToolsDir, category.folderName)
        // Use octet-stream if provider might alter custom extensions (e.g., .apks, .mkv) unless standard
        val createMime = mimeType.ifBlank { "application/octet-stream" }
        val outDoc = catDir.createFile(createMime, finalName) ?: return null
        context.contentResolver.openOutputStream(outDoc.uri)?.use { os ->
            FileInputStream(sourceFile).use { it.copyTo(os, 256 * 1024) }
        } ?: run {
            runCatching { outDoc.delete() }
            return null
        }
        val actualName = outDoc.name ?: finalName
        SavedOutput(
            uri = outDoc.uri,
            displayPath = "Nine Tools/${category.folderName}/$actualName",
            fileName = actualName,
            sizeBytes = sourceFile.length(),
            mimeType = mimeType
        )
    }.getOrNull()

    suspend fun saveStreamToNineTools(
        category: StorageCategory,
        subfolder: String = "",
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
        subfolder: String = "",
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
            "Nine Tools/${category.folderName}/${bundleName}_${FormatUtils.formatTimestampForFile()}"
        )
        dir.mkdirs()
        return dir
    }

    private fun mediaRootFolder(category: StorageCategory): String = when (category) {
        StorageCategory.IMAGES -> Environment.DIRECTORY_PICTURES
        StorageCategory.VIDEOS -> Environment.DIRECTORY_MOVIES
        StorageCategory.MUSIC -> Environment.DIRECTORY_MUSIC
        StorageCategory.APK, StorageCategory.PDF -> Environment.DIRECTORY_DOCUMENTS
    }

    private fun trySaveViaMediaStore(
        category: StorageCategory,
        fileName: String,
        mimeType: String,
        writeBlock: (OutputStream) -> Unit
    ): Uri? {
        val cr = context.contentResolver
        val relPath = "${mediaRootFolder(category)}/Nine Tools/${category.folderName}"
        val collection = when (category) {
            StorageCategory.IMAGES -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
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

    suspend fun deleteFolderFile(entry: FolderFileEntry): DeleteFileResult = withContext(Dispatchers.IO) {
        val uri = runCatching { Uri.parse(entry.uriString) }.getOrNull()
        when (entry.source) {
            FileEntrySource.INTERNAL_FILE -> {
                val deleted = entry.filePath?.let { path ->
                    runCatching { File(path).delete() }.getOrDefault(false)
                } ?: false
                if (deleted) DeleteFileResult.Deleted else DeleteFileResult.Failed
            }
            FileEntrySource.SAF -> {
                if (uri == null) return@withContext DeleteFileResult.Failed
                val docDeleted = runCatching {
                    DocumentFile.fromSingleUri(context, uri)?.delete() == true
                }.getOrDefault(false)
                if (docDeleted || deleteOutputUri(entry.uriString)) {
                    DeleteFileResult.Deleted
                } else {
                    DeleteFileResult.Failed
                }
            }
            FileEntrySource.MEDIA_STORE -> {
                if (uri == null) return@withContext DeleteFileResult.Failed
                try {
                    val rows = context.contentResolver.delete(uri, null, null)
                    if (rows > 0) DeleteFileResult.Deleted else DeleteFileResult.Failed
                } catch (rse: RecoverableSecurityException) {
                    DeleteFileResult.NeedsUserPermission(rse.userAction.actionIntent.intentSender)
                } catch (_: SecurityException) {
                    val sender = runCatching {
                        MediaStore.createDeleteRequest(context.contentResolver, listOf(uri)).intentSender
                    }.getOrNull()
                    if (sender != null) DeleteFileResult.NeedsUserPermission(sender) else DeleteFileResult.Failed
                } catch (_: Throwable) {
                    DeleteFileResult.Failed
                }
            }
        }
    }

    suspend fun listCategoryFiles(category: StorageCategory): List<FolderFileEntry> = withContext(Dispatchers.IO) {
        val entries = LinkedHashMap<String, FolderFileEntry>()

        // 1. User-selected SAF root `Nine Tools/<Category>`
        val safUriStr = settingsRepository?.currentSafRootUri().orEmpty()
        if (safUriStr.isNotBlank() && hasPersistedSafRoot(safUriStr)) {
            runCatching {
                val rootDoc = DocumentFile.fromTreeUri(context, Uri.parse(safUriStr)) ?: return@runCatching
                val nineToolsDir = if (rootDoc.name.equals("Nine Tools", ignoreCase = true) && rootDoc.isDirectory) {
                    rootDoc
                } else {
                    rootDoc.findFile("Nine Tools")?.takeIf { it.isDirectory }
                }
                val catDir = nineToolsDir?.findFile(category.folderName)?.takeIf { it.isDirectory }
                catDir?.listFiles()?.forEach { doc ->
                    if (doc.isFile) {
                        val name = doc.name?.takeIf { it.isNotBlank() } ?: return@forEach
                        val ext = name.substringAfterLast('.', "").lowercase()
                        val mime = doc.type ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
                        val key = "${name.lowercase()}_${doc.length()}"
                        entries.putIfAbsent(
                            key,
                            FolderFileEntry(
                                name = name,
                                sizeBytes = doc.length().coerceAtLeast(0L),
                                lastModifiedMs = doc.lastModified().coerceAtLeast(0L),
                                mimeType = mime,
                                extension = ext,
                                uriString = doc.uri.toString(),
                                source = FileEntrySource.SAF
                            )
                        )
                    }
                }
            }
        }

        // 2. MediaStore fallback `.../Nine Tools/<Category>`
        runCatching {
            val cr = context.contentResolver
            val collection = when (category) {
                StorageCategory.IMAGES -> MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                StorageCategory.VIDEOS -> MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                StorageCategory.MUSIC -> MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                StorageCategory.APK, StorageCategory.PDF -> MediaStore.Files.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            }
            val projection = arrayOf(
                MediaStore.MediaColumns._ID,
                MediaStore.MediaColumns.DISPLAY_NAME,
                MediaStore.MediaColumns.SIZE,
                MediaStore.MediaColumns.DATE_MODIFIED,
                MediaStore.MediaColumns.MIME_TYPE,
                MediaStore.MediaColumns.RELATIVE_PATH
            )
            val expectedSegment = "Nine Tools/${category.folderName}"
            val selection = "${MediaStore.MediaColumns.RELATIVE_PATH} LIKE ?"
            val args = arrayOf("%$expectedSegment%")
            cr.query(collection, projection, selection, args, "${MediaStore.MediaColumns.DATE_MODIFIED} DESC")?.use { cursor ->
                val idCol = cursor.getColumnIndex(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val dateCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val mimeCol = cursor.getColumnIndex(MediaStore.MediaColumns.MIME_TYPE)
                while (cursor.moveToNext()) {
                    val id = if (idCol >= 0) cursor.getLong(idCol) else -1L
                    val name = if (nameCol >= 0) cursor.getString(nameCol) else null
                    if (id < 0L || name.isNullOrBlank()) continue
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol).coerceAtLeast(0L) else 0L
                    val modifiedSec = if (dateCol >= 0) cursor.getLong(dateCol).coerceAtLeast(0L) else 0L
                    val ext = name.substringAfterLast('.', "").lowercase()
                    val mime = (if (mimeCol >= 0) cursor.getString(mimeCol) else null)
                        ?: MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
                        ?: "application/octet-stream"
                    val itemUri = ContentUris.withAppendedId(collection, id)
                    val key = "${name.lowercase()}_$size"
                    entries.putIfAbsent(
                        key,
                        FolderFileEntry(
                            name = name,
                            sizeBytes = size,
                            lastModifiedMs = modifiedSec * 1000L,
                            mimeType = mime,
                            extension = ext,
                            uriString = itemUri.toString(),
                            source = FileEntrySource.MEDIA_STORE
                        )
                    )
                }
            }
        }

        // 3. App-specific Nine Tools/<Category> folder
        listOfNotNull(
            context.getExternalFilesDir(null),
            context.filesDir
        ).distinctBy { it.absolutePath }.forEach { baseDir ->
            val catFolder = File(baseDir, "Nine Tools/${category.folderName}")
            if (catFolder.exists() && catFolder.isDirectory) {
                catFolder.listFiles()?.forEach { file ->
                    if (file.isFile) {
                        val name = file.name
                        val ext = file.extension.lowercase()
                        val mime = MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "application/octet-stream"
                        val providerUri = runCatching {
                            FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                        }.getOrNull() ?: Uri.fromFile(file)
                        val key = "${name.lowercase()}_${file.length()}"
                        entries.putIfAbsent(
                            key,
                            FolderFileEntry(
                                name = name,
                                sizeBytes = file.length().coerceAtLeast(0L),
                                lastModifiedMs = file.lastModified().coerceAtLeast(0L),
                                mimeType = mime,
                                extension = ext,
                                uriString = providerUri.toString(),
                                filePath = file.absolutePath,
                                source = FileEntrySource.INTERNAL_FILE
                            )
                        )
                    }
                }
            }
        }

        entries.values.sortedByDescending { it.lastModifiedMs }
    }
}

class InsufficientSpaceException : Exception("Insufficient storage space")

fun Throwable.toAppError(): AppError = when (this) {
    is InsufficientSpaceException -> AppError.InsufficientStorage()
    is OutOfMemoryError -> AppError.OutOfMemory()
    is kotlinx.coroutines.CancellationException -> AppError.Cancelled()
    is SecurityException -> AppError.StorageError(localizedMessage ?: "Permission denied")
    else -> AppError.Unknown(localizedMessage ?: javaClass.simpleName)
}
