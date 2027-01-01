package com.glassedit.app.data.repository

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.MediaStore
import com.glassedit.domain.usecase.OutputPathProvider
import com.glassedit.domain.usecase.SaveResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Unified Android output provider.
 * - Default: MediaStore.Downloads at Download/GlassEdit (IS_PENDING 1 -> 0).
 * - Custom folder: Persisted SAF tree URI picked by the user in Settings.
 */
class AndroidOutputPathProvider(
    context: Context,
) : OutputPathProvider {

    private val appContext: Context = context.applicationContext
    private val resolver: ContentResolver = appContext.contentResolver
    private val prefs by lazy { appContext.getSharedPreferences("glassedit_prefs", Context.MODE_PRIVATE) }

    val customTreeUriString: String?
        get() = prefs.getString(KEY_CUSTOM_TREE_URI, null)

    override val displayPath: String
        get() {
            val custom = customTreeUriString ?: return DEFAULT_RELATIVE_PATH
            return friendlyTreeName(Uri.parse(custom))
        }

    fun setCustomFolderUri(uri: Uri?) {
        if (uri == null) {
            prefs.edit().remove(KEY_CUSTOM_TREE_URI).apply()
        } else {
            prefs.edit().putString(KEY_CUSTOM_TREE_URI, uri.toString()).apply()
        }
    }

    override suspend fun writeBytes(
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        overwrite: Boolean,
    ): SaveResult = withContext(Dispatchers.IO) {
        val custom = customTreeUriString
        if (!custom.isNullOrBlank()) {
            val safResult = writeToSafTree(Uri.parse(custom), fileName, mimeType, bytes, overwrite)
            if (safResult is SaveResult.Success) return@withContext safResult
            // Fall through to Download/GlassEdit only if user revoked permission
        }
        writeToMediaStoreDownloads(fileName, mimeType, bytes, overwrite)
    }

    private fun writeToSafTree(
        treeUri: Uri,
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        overwrite: Boolean,
    ): SaveResult = try {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val parentDocUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
        val existingMap = listSafNameMap(treeUri, docId)
        val cleaned = sanitizeFileName(fileName)
        val safeName = if (overwrite) cleaned else makeUnique(cleaned, existingMap.keys)
        val oldDocIdToReplace = if (overwrite) existingMap[safeName] else null
        val newUri = DocumentsContract.createDocument(resolver, parentDocUri, mimeType, safeName)
            ?: return SaveResult.Failure("Could not create document in selected folder")

        try {
            val stream = resolver.openOutputStream(newUri)
            if (stream == null) {
                runCatching { DocumentsContract.deleteDocument(resolver, newUri) }
                return SaveResult.Failure("Could not open output stream for $safeName")
            }
            stream.use { out ->
                out.write(bytes)
                out.flush()
            }
        } catch (ce: CancellationException) {
            runCatching { DocumentsContract.deleteDocument(resolver, newUri) }
            throw ce
        } catch (writeErr: Exception) {
            runCatching { DocumentsContract.deleteDocument(resolver, newUri) }
            return SaveResult.Failure("Failed writing $safeName: ${writeErr.message}", writeErr)
        }

        // Safe-replace: delete prior file ONLY after the new document wrote & flushed cleanly
        if (oldDocIdToReplace != null) {
            val newDocId = runCatching { DocumentsContract.getDocumentId(newUri) }.getOrNull()
            if (newDocId != oldDocIdToReplace) {
                runCatching {
                    val oldUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, oldDocIdToReplace)
                    DocumentsContract.deleteDocument(resolver, oldUri)
                }
            }
        }
        SaveResult.Success(location = newUri.toString(), finalFileName = safeName)
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: Exception) {
        SaveResult.Failure(e.message ?: "Custom folder write failed", e)
    }

    private fun listSafNameMap(treeUri: Uri, parentDocId: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocId)
        resolver.query(
            childrenUri,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            ),
            null,
            null,
            null,
        )?.use { cursor ->
            val idIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
            val nameIdx = cursor.getColumnIndex(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
            while (cursor.moveToNext()) {
                val id = if (idIdx >= 0) cursor.getString(idIdx) else null
                val name = if (nameIdx >= 0) cursor.getString(nameIdx) else null
                if (!id.isNullOrBlank() && !name.isNullOrBlank()) map[name] = id
            }
        }
        return map
    }

    private fun writeToMediaStoreDownloads(
        fileName: String,
        mimeType: String,
        bytes: ByteArray,
        overwrite: Boolean,
    ): SaveResult = try {
        val cleaned = sanitizeFileName(fileName)
        val safeName = if (overwrite) cleaned else makeUnique(cleaned, listExistingNames())
        val shouldReplaceExisting = overwrite
        val values = ContentValues().apply {
            put(MediaStore.Downloads.DISPLAY_NAME, safeName)
            put(MediaStore.Downloads.MIME_TYPE, mimeType)
            put(MediaStore.Downloads.RELATIVE_PATH, DEFAULT_RELATIVE_PATH)
            put(MediaStore.Downloads.IS_PENDING, 1)
        }
        val uri: Uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
            ?: return SaveResult.Failure("MediaStore insert returned null")

        try {
            val stream = resolver.openOutputStream(uri)
            if (stream == null) {
                runCatching { resolver.delete(uri, null, null) }
                return SaveResult.Failure("Cannot open output stream for $safeName")
            }
            stream.use { out ->
                out.write(bytes)
                out.flush()
            }

            val publishValues = ContentValues().apply {
                put(MediaStore.Downloads.IS_PENDING, 0)
            }
            resolver.update(uri, publishValues, null, null)
            if (shouldReplaceExisting) {
                deleteExistingMediaStoreByName(safeName, excludeUri = uri)
            }
            SaveResult.Success(location = uri.toString(), finalFileName = safeName)
        } catch (ce: CancellationException) {
            runCatching { resolver.delete(uri, null, null) }
            throw ce
        } catch (writeError: Exception) {
            runCatching { resolver.delete(uri, null, null) }
            SaveResult.Failure("Failed writing bytes to $safeName", writeError)
        }
    } catch (ce: CancellationException) {
        throw ce
    } catch (e: Exception) {
        SaveResult.Failure(e.message ?: "Unknown MediaStore write error", e)
    }

    fun listExistingNames(): Set<String> = runCatching {
        val names = mutableSetOf<String>()
        val projection = arrayOf(MediaStore.Downloads.DISPLAY_NAME)
        val selection = "${MediaStore.Downloads.RELATIVE_PATH} = ? OR ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?"
        val args = arrayOf(DEFAULT_RELATIVE_PATH, "$DEFAULT_RELATIVE_PATH/%")
        resolver.query(
            MediaStore.Downloads.EXTERNAL_CONTENT_URI,
            projection,
            selection,
            args,
            null,
        )?.use { cursor ->
            val nameIdx = cursor.getColumnIndex(MediaStore.Downloads.DISPLAY_NAME)
            while (cursor.moveToNext()) {
                if (nameIdx >= 0) cursor.getString(nameIdx)?.let(names::add)
            }
        }
        names
    }.getOrDefault(emptySet())

    private fun deleteExistingMediaStoreByName(displayName: String, excludeUri: Uri? = null) {
        runCatching {
            val excludeId = excludeUri?.lastPathSegment?.toLongOrNull()
            val selection = if (excludeId != null) {
                "${MediaStore.Downloads._ID} != ? AND ${MediaStore.Downloads.DISPLAY_NAME} = ? AND (${MediaStore.Downloads.RELATIVE_PATH} = ? OR ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?)"
            } else {
                "${MediaStore.Downloads.DISPLAY_NAME} = ? AND (${MediaStore.Downloads.RELATIVE_PATH} = ? OR ${MediaStore.Downloads.RELATIVE_PATH} LIKE ?)"
            }
            val args = if (excludeId != null) {
                arrayOf(excludeId.toString(), displayName, DEFAULT_RELATIVE_PATH, "$DEFAULT_RELATIVE_PATH/%")
            } else {
                arrayOf(displayName, DEFAULT_RELATIVE_PATH, "$DEFAULT_RELATIVE_PATH/%")
            }
            resolver.delete(MediaStore.Downloads.EXTERNAL_CONTENT_URI, selection, args)
        }
    }

    suspend fun renameInPlace(uri: Uri, newDisplayName: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val safeName = sanitizeFileName(newDisplayName)
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, safeName)
            }
            resolver.update(uri, values, null, null) > 0
        }.getOrDefault(false)
    }

    private fun sanitizeFileName(raw: String): String {
        val noPath = raw
            .replace("\\", "_")
            .replace("/", "_")
            .replace("..", "_")
            .replace(Regex("[\u0000-\u001F\u007F:*?\"<>|]"), "_")
            .trim()
            .trimStart('.')
            .trimEnd('.')
        return (if (noPath.isBlank()) "croply_output" else noPath).take(120)
    }

    private fun makeUnique(desired: String, existing: Set<String>): String {
        if (!existing.contains(desired)) return desired
        val dot = desired.lastIndexOf('.')
        val base = if (dot > 0) desired.substring(0, dot) else desired
        val ext = if (dot > 0) desired.substring(dot) else ""
        var counter = 1
        while (counter <= 9999 && existing.contains("${base}_$counter$ext")) {
            counter++
        }
        return if (counter <= 9999) "${base}_$counter$ext" else "${base}_${System.currentTimeMillis()}$ext"
    }

    private fun friendlyTreeName(uri: Uri): String {
        val raw = runCatching { DocumentsContract.getTreeDocumentId(uri) }.getOrNull() ?: uri.lastPathSegment ?: "Custom folder"
        return raw.replace("primary:", "Internal Storage/")
    }

    companion object {
        const val DEFAULT_RELATIVE_PATH = "Download/GlassEdit"
        private const val KEY_CUSTOM_TREE_URI = "custom_save_tree_uri"
    }
}
