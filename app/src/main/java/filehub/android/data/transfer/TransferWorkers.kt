package filehub.android.data.transfer

import filehub.android.R
import filehub.android.core.model.FileKind
import filehub.android.core.model.detectKind
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.webkit.MimeTypeMap
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import filehub.android.FileHubApplication
import filehub.android.core.model.ServerProfile
import filehub.android.data.api.FileHubApi
import filehub.android.data.api.FileHubApiException
import filehub.android.data.toUserMessage
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlin.math.min
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import filehub.android.data.local.LocalBrowserFsFactory
import filehub.android.data.share.ShareStorage
import filehub.android.data.sync.LocalFolderAccess
import filehub.android.data.sync.RemoteDirEnsurer
import filehub.android.data.sync.MediaStreams

class UploadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val app = applicationContext as FileHubApplication
        val id = inputData.getString(KEY_ID).orEmpty()
        val item = app.container.transferStore.find(id)
        return if (item != null) {
            TransferNotifications.foregroundInfo(applicationContext, item)
        } else {
            val placeholder = TransferItem(
                id = id, kind = TransferKind.UPLOAD, profileId = "", baseUrl = "", rootId = 0,
                remoteDir = "", remotePath = "", name = "upload", size = 0, mimeType = "",
                localUri = "", mtime = 0,
            )
            TransferNotifications.foregroundInfo(applicationContext, placeholder)
        }
    }

    override suspend fun doWork(): Result {
        val app = applicationContext as FileHubApplication
        val id = inputData.getString(KEY_ID) ?: return Result.failure()
        val store = app.container.transferStore
        var item = store.find(id) ?: return Result.success()
        if (item.status == TransferStatus.CANCELLED || item.status == TransferStatus.COMPLETED) {
            return Result.success()
        }

        store.update(id) { it.copy(status = TransferStatus.RUNNING, error = null, updatedAt = now()) }
        item = item.copy(status = TransferStatus.RUNNING)
        try {
            setForeground(TransferNotifications.foregroundInfo(applicationContext, item))
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // Foreground promotion can be denied on Android 12+. Keep running
            // this batch as a normal worker; state is checkpointed per chunk.
        }

        val (profile, token) = app.container.profileAndToken(item.profileId)
            ?: return fail(
                store,
                id,
                applicationContext.getString(R.string.error_unauthorized),
                retry = false,
                code = "UNAUTHORIZED",
            )
        val api = FileHubApi(profile.baseUrl, token)

        val speedStartedAt = System.currentTimeMillis()
        val speedStartBytes = item.bytesDone
        return try {
            if (item.ensureRemoteDir) {
                RemoteDirEnsurer(api, item.rootId).ensure(item.remoteDir)
            }
            val transport = UploadTransportFactory.create(api)
            val result = transport.upload(
                UploadRequest(
                    rootId = item.rootId,
                    path = item.remoteDir,
                    filename = item.name,
                    totalSize = item.size,
                    mtime = item.mtime.takeIf { it > 0 },
                    existingUploadId = item.uploadId,
                    preferredChunkSize = item.chunkSize.takeIf { it > 0 },
                    readChunk = { offset, length ->
                        readChunk(item.localUri, offset, length)
                    },
                    shouldStop = { isStopped },
                    onSession = { session ->
                        store.update(id) {
                            it.copy(
                                uploadId = session.uploadId,
                                chunkSize = session.chunkSize,
                                updatedAt = now(),
                            )
                        }
                    },
                    onProgress = { bytesDone ->
                        val elapsed = (System.currentTimeMillis() - speedStartedAt).coerceAtLeast(1)
                        val speed = ((bytesDone - speedStartBytes).coerceAtLeast(0) * 1000) / elapsed
                        store.update(id) {
                            it.copy(
                                bytesDone = bytesDone,
                                bytesPerSec = speed,
                                updatedAt = now(),
                            )
                        }
                        TransferNotifications.updateProgress(
                            applicationContext,
                            item.copy(bytesDone = bytesDone),
                        )
                        setProgress(workDataOf("bytesDone" to bytesDone, "size" to item.size))
                    },
                ),
            )
            store.update(id) {
                it.copy(
                    status = TransferStatus.COMPLETED,
                    bytesDone = it.size,
                    remotePath = result.path.ifEmpty { it.remotePath },
                    error = null,
                    errorCode = null,
                    bytesPerSec = 0,
                    updatedAt = now(),
                )
            }
            TransferNotifications.notifyFinished(
                applicationContext,
                item.copy(status = TransferStatus.COMPLETED, bytesDone = item.size),
            )
            if (item.ephemeral) {
                withContext(Dispatchers.IO) {
                    ShareStorage.deleteStagedFile(applicationContext, item.localUri)
                }
            }
            if (item.moveGroupId != null) {
                withContext(Dispatchers.IO) { cleanupMovedSource(app, store, item) }
            }
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (error: FileHubApiException) {
            val retry = error.code == "NETWORK_ERROR" || error.statusCode == 0
            fail(store, id, error.toUserMessage(applicationContext), retry, error.code)
        } catch (error: Exception) {
            fail(store, id, error.toUserMessage(applicationContext), retry = false)
        }
    }

    private suspend fun cleanupMovedSource(
        app: FileHubApplication,
        store: TransferStore,
        item: TransferItem,
    ) {
        val groupId = item.moveGroupId ?: return
        val group = store.all().filter { it.moveGroupId == groupId }
        if (group.isEmpty() || group.any { it.status != TransferStatus.COMPLETED }) return
        val key = item.moveLocalKey ?: return
        val access = item.moveLocalAccess ?: LocalFolderAccess.FILE
        runCatching {
            val fs = if (access == LocalFolderAccess.SAF) {
                LocalBrowserFsFactory.openSaf(
                    app,
                    app.container.settingsStore.localDirectorySafUriValue(),
                )
            } else {
                LocalBrowserFsFactory.openPath()
            }
            if (fs != null && !fs.delete(key)) {
                error("cannot delete moved local source")
            }
        }
    }

    private suspend fun readChunk(uri: String, offset: Long, length: Long): ByteArray =
        withContext(Dispatchers.IO) {
            val input = openInput(applicationContext, uri)
            input.use {
                skipFully(it, offset)
                val buffer = ByteArray(length.toInt())
                var read = 0
                while (read < buffer.size) {
                    val count = it.read(buffer, read, buffer.size - read)
                    if (count <= 0) break
                    read += count
                }
                if (read == buffer.size) buffer else buffer.copyOf(read)
            }
        }

    private fun skipFully(input: InputStream, offset: Long) {
        var remaining = offset
        while (remaining > 0) {
            val skipped = input.skip(remaining)
            if (skipped > 0) {
                remaining -= skipped
            } else if (input.read() < 0) {
                break
            } else {
                remaining -= 1
            }
        }
    }

    private suspend fun fail(
        store: TransferStore,
        id: String,
        message: String,
        retry: Boolean,
        code: String? = null,
    ): Result {
        store.update(id) {
            it.copy(
                status = if (retry) TransferStatus.QUEUED else TransferStatus.FAILED,
                error = message,
                errorCode = code,
                bytesPerSec = 0,
                updatedAt = now(),
            )
        }
        if (!retry) {
            val current = store.find(id)
            if (current != null) TransferNotifications.notifyFinished(applicationContext, current)
        }
        return if (retry) Result.retry() else Result.failure()
    }

    private fun now(): Long = System.currentTimeMillis() / 1000

    companion object {
        const val KEY_ID = "transferId"
    }
}

class DownloadWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {

    override suspend fun getForegroundInfo(): ForegroundInfo {
        val app = applicationContext as FileHubApplication
        val id = inputData.getString(UploadWorker.KEY_ID).orEmpty()
        val item = app.container.transferStore.find(id) ?: TransferItem(
            id = id, kind = TransferKind.DOWNLOAD, profileId = "", baseUrl = "", rootId = 0,
            remoteDir = "", remotePath = "", name = "download", size = 0, mimeType = "",
            localUri = "", mtime = 0,
        )
        return TransferNotifications.foregroundInfo(applicationContext, item)
    }

    override suspend fun doWork(): Result {
        val app = applicationContext as FileHubApplication
        val id = inputData.getString(UploadWorker.KEY_ID) ?: return Result.failure()
        val store = app.container.transferStore
        var item = store.find(id) ?: return Result.success()
        if (item.status == TransferStatus.CANCELLED || item.status == TransferStatus.COMPLETED) {
            return Result.success()
        }
        store.update(id) { it.copy(status = TransferStatus.RUNNING, error = null, updatedAt = now()) }
        item = item.copy(status = TransferStatus.RUNNING)

        try {
            setForeground(TransferNotifications.foregroundInfo(applicationContext, item))
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // See UploadWorker: keep going without foreground promotion.
        }

        val (_, token) = app.container.profileAndToken(item.profileId)
            ?: return fail(
                store,
                id,
                applicationContext.getString(R.string.error_unauthorized),
                retry = false,
                code = "UNAUTHORIZED",
            )
        val base = item.baseUrl.toHttpUrlOrNull()
            ?: return fail(
                store,
                id,
                applicationContext.getString(R.string.error_invalid_url),
                retry = false,
                code = "INVALID_URL",
            )
        val url = base.newBuilder()
            .addPathSegments("api/v1/download")
            .addQueryParameter("root", item.rootId.toString())
            .addQueryParameter("path", item.remotePath)
            .addQueryParameter("inline", "false")
            .build()
        val dir = File(applicationContext.cacheDir, "downloads").apply { mkdirs() }
        val part = File(dir, "${item.id}.part")
        var done = part.length()
        val speedStartedAt = System.currentTimeMillis()
        val speedStartBytes = done
        val client = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(0, TimeUnit.MILLISECONDS)
            .addInterceptor { chain ->
                chain.proceed(
                    chain.request().newBuilder()
                        .header("Authorization", "Bearer $token")
                        .build(),
                )
            }
            .build()

        return try {
            val request = Request.Builder()
                .url(url)
                .apply { if (done > 0) header("Range", "bytes=$done-") }
                .build()
            client.newCall(request).execute().use { response ->
                if (response.code == 416) {
                    part.delete()
                    done = 0
                    return fail(
                        store,
                        id,
                        applicationContext.getString(R.string.transfer_error_resume_expired),
                        retry = true,
                        code = "RANGE_NOT_SATISFIABLE",
                    )
                }
                if (!response.isSuccessful) {
                    return fail(
                        store,
                        id,
                        "HTTP ${response.code}",
                        retry = response.code >= 500,
                        code = "HTTP_${response.code}",
                    )
                }
                val body = response.body
                if (response.code == 200) done = 0
                val total = if (response.code == 206) done + body.contentLength() else body.contentLength()
                val append = done > 0 && response.code == 206
                FileOutputStream(part, append).use { output ->
                    body.byteStream().use { input ->
                        val buffer = ByteArray(64 * 1024)
                        var lastNotify = 0L
                        while (true) {
                            if (isStopped) return Result.success()
                            val read = input.read(buffer)
                            if (read <= 0) break
                            output.write(buffer, 0, read)
                            done += read
                            if (System.currentTimeMillis() - lastNotify > 500) {
                                lastNotify = System.currentTimeMillis()
                                val elapsed = (System.currentTimeMillis() - speedStartedAt)
                                    .coerceAtLeast(1)
                                val speed = ((done - speedStartBytes).coerceAtLeast(0) * 1000) / elapsed
                                val progressItem = item.copy(
                                    bytesDone = done,
                                    size = if (total > 0) total else item.size,
                                    bytesPerSec = speed,
                                )
                                store.update(id) {
                                    it.copy(
                                        bytesDone = done,
                                        size = if (total > 0) total.coerceAtLeast(0) else it.size,
                                        bytesPerSec = speed,
                                    )
                                }
                                TransferNotifications.updateProgress(applicationContext, progressItem)
                                setProgress(workDataOf("bytesDone" to done, "size" to progressItem.size))
                            }
                        }
                    }
                }
                val finalSize = if (total > 0) total else done
                val saved = if (item.localTargetUri != null) {
                    saveToLocalTarget(item, part)
                } else {
                    saveCompleted(item, part)
                }
                store.update(id) {
                    it.copy(
                        status = TransferStatus.COMPLETED,
                        bytesDone = finalSize,
                        size = finalSize,
                        localFile = saved,
                        error = null,
                        errorCode = null,
                        bytesPerSec = 0,
                        updatedAt = now(),
                    )
                }
                TransferNotifications.notifyFinished(
                    applicationContext,
                    item.copy(status = TransferStatus.COMPLETED, bytesDone = finalSize, localFile = saved),
                )
                if (item.moveGroupId != null) {
                    withContext(Dispatchers.IO) { cleanupMovedRemote(store, item) }
                }
                Result.success()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: IOException) {
            fail(
                store,
                id,
                error.message ?: applicationContext.getString(R.string.error_network),
                retry = true,
                code = "NETWORK_ERROR",
            )
        } catch (error: Exception) {
            fail(
                store,
                id,
                error.message ?: applicationContext.getString(R.string.transfer_error_download_failed),
                retry = false,
            )
        }
    }

    private suspend fun saveToLocalTarget(item: TransferItem, part: File): String =
        withContext(Dispatchers.IO) {
            val targetUri = item.localTargetUri ?: error("local target missing")
            val parsed = Uri.parse(targetUri)
            if (parsed.scheme == "file") {
                val target = parsed.path?.let(::File) ?: error("invalid local target")
                val canonical = LocalFolderAccess.resolveWithinRoot(target.path)
                    ?: error("local target is outside shared storage")
                val parent = canonical.parentFile ?: error("invalid local target")
                if (!parent.isDirectory && !parent.mkdirs()) error("cannot create local directory")
                val temp = File(parent, ".filehub-tmp-${System.nanoTime()}-${canonical.name}")
                part.inputStream().use { input ->
                    temp.outputStream().use { output -> input.copyTo(output) }
                }
                if (canonical.exists()) {
                    val backup = File(parent, ".filehub-old-${System.nanoTime()}-${canonical.name}")
                    if (!canonical.renameTo(backup)) {
                        temp.delete()
                        error("cannot replace local file")
                    }
                    if (!temp.renameTo(canonical)) {
                        backup.renameTo(canonical)
                        temp.delete()
                        error("cannot rename local file")
                    }
                    backup.delete()
                } else if (!temp.renameTo(canonical)) {
                    temp.delete()
                    error("cannot rename local file")
                }
                if (item.mtime > 0) canonical.setLastModified(item.mtime * 1000L)
                part.delete()
                canonical.absolutePath
            } else {
                applicationContext.contentResolver
                    .openOutputStream(parsed, "wt")
                    ?.use { output ->
                        part.inputStream().use { input -> input.copyTo(output) }
                    } ?: error("cannot open local target")
                part.delete()
                targetUri
            }
        }

    private suspend fun cleanupMovedRemote(store: TransferStore, item: TransferItem) {
        val groupId = item.moveGroupId ?: return
        val group = store.all().filter { it.moveGroupId == groupId }
        if (group.isEmpty() || group.any { it.status != TransferStatus.COMPLETED }) return
        val remotePath = item.moveRemotePath ?: return
        val app = applicationContext as FileHubApplication
        val (profile, token) = app.container.profileAndToken(item.profileId) ?: return
        runCatching {
            val base = app.container.sessionRepository.workingBaseUrl(profile, token)
                ?: profile.baseUrl
            val api = FileHubApi(base, token)
            val preview = api.deletePreview(item.rootId, listOf(remotePath))
            api.deleteConfirm(
                preview.token,
                if (preview.requiresCode) preview.confirmCode else null,
            )
        }
    }

    private suspend fun saveCompleted(item: TransferItem, part: File): String = withContext(Dispatchers.IO) {
        val kind = detectKind(item.name, item.mimeType, isDir = false)
        val visual = kind == FileKind.Image || kind == FileKind.Video
        val mime = item.mimeType.ifBlank {
            MimeTypeMap.getSingleton()
                .getMimeTypeFromExtension(item.name.substringAfterLast('.', "").lowercase())
                ?: when (kind) {
                    FileKind.Image -> "image/*"
                    FileKind.Video -> "video/*"
                    else -> "application/octet-stream"
                }
        }
        if (Build.VERSION.SDK_INT >= 29) {
            val collection = when (kind) {
                FileKind.Image -> MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                FileKind.Video -> MediaStore.Video.Media.EXTERNAL_CONTENT_URI
                else -> MediaStore.Downloads.EXTERNAL_CONTENT_URI
            }
            val relativePath = when (kind) {
                FileKind.Image -> Environment.DIRECTORY_PICTURES + "/FileHub"
                FileKind.Video -> Environment.DIRECTORY_MOVIES + "/FileHub"
                else -> Environment.DIRECTORY_DOWNLOADS + "/FileHub"
            }
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, item.name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, relativePath)
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
            val resolver = applicationContext.contentResolver
            val uri = resolver.insert(collection, values)
                ?: error("cannot create download entry")
            resolver.openOutputStream(uri)?.use { output ->
                part.inputStream().use { input -> input.copyTo(output) }
            } ?: error("cannot open download entry")
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            resolver.update(uri, values, null, null)
            part.delete()
            uri.toString()
        } else {
            val publicDir = when (kind) {
                FileKind.Image -> Environment.DIRECTORY_PICTURES
                FileKind.Video -> Environment.DIRECTORY_MOVIES
                else -> Environment.DIRECTORY_DOWNLOADS
            }
            val target = runCatching {
                val dir = File(Environment.getExternalStoragePublicDirectory(publicDir), "FileHub")
                    .apply { mkdirs() }
                uniqueFile(dir, item.name).also { file ->
                    part.inputStream().use { input ->
                        file.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }.getOrElse {
                val dir = File(applicationContext.getExternalFilesDir(publicDir), "FileHub")
                    .apply { mkdirs() }
                uniqueFile(dir, item.name).also { file ->
                    part.inputStream().use { input ->
                        file.outputStream().use { output -> input.copyTo(output) }
                    }
                }
            }
            part.delete()
            Uri.fromFile(target).toString()
        }
    }

    /**
     * Android 9 and below writes straight to the public folder. Never replace
     * an existing download: append " (1)", " (2)" and so on instead.
     */
    private fun uniqueFile(dir: File, name: String): File {
        val direct = File(dir, name)
        if (!direct.exists()) return direct
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val extension = if (dot > 0) name.substring(dot) else ""
        var index = 1
        while (true) {
            val candidate = File(dir, "$base ($index)$extension")
            if (!candidate.exists()) return candidate
            index++
        }
    }

    private suspend fun fail(
        store: TransferStore,
        id: String,
        message: String,
        retry: Boolean,
        code: String? = null,
    ): Result {
        store.update(id) {
            it.copy(
                status = if (retry) TransferStatus.QUEUED else TransferStatus.FAILED,
                error = message,
                errorCode = code,
                bytesPerSec = 0,
                updatedAt = now(),
            )
        }
        if (!retry) {
            store.find(id)?.let { TransferNotifications.notifyFinished(applicationContext, it) }
        }
        return if (retry) Result.retry() else Result.failure()
    }

    private fun now(): Long = System.currentTimeMillis() / 1000
}

private fun openInput(context: Context, uri: String): InputStream {
    val parsed = Uri.parse(uri)
    return if (parsed.scheme == "file") {
        FileInputStream(File(parsed.path ?: error("file uri without path")))
    } else {
        MediaStreams.open(context, parsed)
    }
}
