package filehub.android.data.share

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.StatFs
import android.provider.DocumentsContract
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.webkit.MimeTypeMap
import androidx.documentfile.provider.DocumentFile
import filehub.android.R
import filehub.android.data.transfer.normalizeMtimeSeconds
import java.io.File
import java.io.FileInputStream
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/**
 * Copies URI content into private app storage while the temporary share grant
 * is still valid, so WorkManager can upload after the source Activity is gone.
 */
internal class ShareStager(private val context: Context) {

    suspend fun stage(intent: Intent, batchId: String): SharedUploadBatch =
        withContext(Dispatchers.IO) {
            val allUris = ShareIntentReader.extractUris(intent)
            if (allUris.isEmpty()) {
                return@withContext SharedUploadBatch(
                    id = batchId,
                    error = context.getString(R.string.share_upload_no_files),
                )
            }
            val truncated = allUris.size > ShareFileNames.MAX_FILES
            val uris = allUris.take(ShareFileNames.MAX_FILES)
            val metas = uris.mapIndexed { index, uri ->
                resolveMeta(uri, intent.type, index)
            }
            val names = ShareFileNames.uniqueNames(metas.map { it.name })
            val batchDir = ShareStorage.batchDir(context, batchId)
                ?: return@withContext SharedUploadBatch(
                    id = batchId,
                    error = context.getString(R.string.share_upload_stage_failed),
                )
            if (!batchDir.mkdirs() && !batchDir.isDirectory) {
                return@withContext SharedUploadBatch(
                    id = batchId,
                    error = context.getString(R.string.share_upload_stage_failed),
                )
            }
            val staged = mutableListOf<StagedSharedFile>()
            for ((index, meta) in metas.withIndex()) {
                val name = names[index]
                val id = "$batchId-$index"
                val target = File(batchDir, "$index-$name")
                try {
                    val available = runCatching {
                        StatFs(batchDir.path).availableBytes
                    }.getOrNull()
                    if (available != null && meta.size > 0) {
                        val reserve = minOf(RESERVE_BYTES, available / 10)
                        if (meta.size > available - reserve) {
                            error(context.getString(R.string.share_upload_not_enough_space))
                        }
                    }
                    val maxBytes = available?.let { available - minOf(RESERVE_BYTES, available / 10) }
                    val copied = copyUri(meta.uri, target, maxBytes)
                    if (meta.mtime > 0) {
                        target.setLastModified(meta.mtime * 1000L)
                    }
                    staged += StagedSharedFile(
                        id = id,
                        name = name,
                        size = copied,
                        mimeType = meta.mimeType,
                        mtime = meta.mtime,
                        path = target.absolutePath,
                    )
                } catch (error: CancellationException) {
                    target.delete()
                    throw error
                } catch (error: Exception) {
                    target.delete()
                    val message = (error as? IllegalStateException)?.message
                        ?: context.getString(R.string.share_upload_stage_failed)
                    staged += StagedSharedFile(
                        id = id,
                        name = name,
                        size = meta.size.coerceAtLeast(0),
                        mimeType = meta.mimeType,
                        mtime = meta.mtime,
                        error = message,
                    )
                }
            }
            if (staged.none { it.ready }) {
                ShareStorage.deleteBatch(context, batchId)
            }
            SharedUploadBatch(
                id = batchId,
                files = staged,
                error = if (truncated) {
                    context.getString(R.string.share_upload_too_many, ShareFileNames.MAX_FILES)
                } else {
                    null
                },
            )
        }

    private suspend fun copyUri(uri: Uri, target: File, maxBytes: Long?): Long {
        var total = 0L
        openInput(uri).use { input ->
            target.outputStream().use { output ->
                val buffer = ByteArray(COPY_BUFFER)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read <= 0) break
                    total += read
                    if (maxBytes != null && total > maxBytes) {
                        error(context.getString(R.string.share_upload_not_enough_space))
                    }
                    output.write(buffer, 0, read)
                }
            }
        }
        return total
    }

    private fun resolveMeta(uri: Uri, fallbackType: String?, index: Int): Meta {
        var name = uri.lastPathSegment
            ?.substringAfterLast('/')
            ?.takeIf { it.isNotBlank() }
            ?: "shared-file-$index"
        var size = -1L
        var mtime: Long? = null
        if (uri.scheme == "file") {
            val file = uri.path?.let(::File)
            if (file != null) {
                name = file.name
                size = if (file.isFile) file.length() else -1
                mtime = normalizeMtimeSeconds(file.lastModified())
            }
        } else if (uri.scheme == "content") {
            runCatching {
                context.contentResolver.query(
                    uri,
                    arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                    null,
                    null,
                    null,
                )?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                        if (nameIndex >= 0) {
                            cursor.getString(nameIndex)
                                ?.takeIf { it.isNotBlank() }
                                ?.let { name = it }
                        }
                        if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) {
                            size = cursor.getLong(sizeIndex)
                        }
                    }
                }
            }
            mtime = queryContentMtime(uri)
        }
        val safeName = ShareFileNames.sanitize(name)
        val mimeType = context.contentResolver.getType(uri)
            ?.takeIf { it.isNotBlank() && it != "*/*" }
            ?: fallbackType?.takeIf { it.isNotBlank() && it != "*/*" }
            ?: MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(safeName.substringAfterLast('.', "").lowercase())
            ?: "application/octet-stream"
        return Meta(
            uri = uri,
            name = safeName,
            size = size,
            mimeType = mimeType,
            mtime = normalizeMtimeSeconds(mtime)
                ?: (System.currentTimeMillis() / 1000).coerceAtLeast(1),
        )
    }

    private fun queryContentMtime(uri: Uri): Long? {
        queryLong(uri, MediaStore.MediaColumns.DATE_MODIFIED)?.let { raw ->
            normalizeMtimeSeconds(raw)?.let { return it }
        }
        queryLong(uri, MediaStore.MediaColumns.DATE_TAKEN)?.let { raw ->
            normalizeMtimeSeconds(raw)?.let { return it }
        }
        queryLong(uri, DocumentsContract.Document.COLUMN_LAST_MODIFIED)?.let { raw ->
            normalizeMtimeSeconds(raw)?.let { return it }
        }
        return runCatching {
            DocumentFile.fromSingleUri(context, uri)?.lastModified()
        }.getOrNull()?.let(::normalizeMtimeSeconds)
    }

    private fun queryLong(uri: Uri, column: String): Long? = runCatching {
        context.contentResolver.query(uri, arrayOf(column), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else null
        }
    }.getOrNull()

    private fun openInput(uri: Uri): InputStream = when (uri.scheme) {
        "file" -> FileInputStream(File(uri.path ?: error("file uri without path")))
        else -> context.contentResolver.openInputStream(uri)
            ?: error(context.getString(R.string.share_upload_stage_failed))
    }

    private data class Meta(
        val uri: Uri,
        val name: String,
        val size: Long,
        val mimeType: String,
        val mtime: Long,
    )

    private companion object {
        const val COPY_BUFFER = 128 * 1024
        const val RESERVE_BYTES = 32L * 1024 * 1024
    }
}
