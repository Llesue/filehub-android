package filehub.android.data.transfer

import filehub.android.core.rethrowIfCancellation
import filehub.android.data.api.FileHubApi
import filehub.android.data.api.FileHubApiException
import kotlin.math.min
import kotlinx.coroutines.CancellationException

internal data class UploadSession(
    val uploadId: String,
    val chunkSize: Long,
    val receivedChunks: Set<Int>,
)

internal data class UploadRequest(
    val rootId: Long,
    val path: String,
    val filename: String,
    val totalSize: Long,
    val mtime: Long?,
    val sha256: String? = null,
    val verify: String? = null,
    val existingUploadId: String? = null,
    val expectedSha256: String? = null,
    val preferredChunkSize: Long? = null,
    val readChunk: suspend (offset: Long, length: Long) -> ByteArray,
    val shouldStop: () -> Boolean = { false },
    val onSession: suspend (UploadSession) -> Unit = {},
    val onProgress: suspend (bytesDone: Long) -> Unit = {},
)

internal data class UploadResult(
    val uploadId: String,
    val path: String,
    val chunkSize: Long,
)

/**
 * Upload transport seam. The chunked implementation is the only one enabled
 * until the server's normal (non-federation) streaming upload contract is
 * frozen; capability gating can add a streaming implementation without
 * changing callers.
 */
internal interface UploadTransport {
    suspend fun upload(request: UploadRequest): UploadResult
}

internal object UploadTransportFactory {
    fun create(api: FileHubApi): UploadTransport = ChunkedUploadTransport(api)
}

internal class ChunkedUploadTransport(
    private val api: FileHubApi,
) : UploadTransport {

    override suspend fun upload(request: UploadRequest): UploadResult {
        var uploadId = request.existingUploadId
        var chunkSize = request.preferredChunkSize
            ?.takeIf { it > 0 }
            ?: DEFAULT_CHUNK_BYTES
        var received = emptySet<Int>()

        if (uploadId != null) {
            val status = runCatching { api.uploadStatus(uploadId) }
                .onFailure { it.rethrowIfCancellation() }
                .getOrNull()
            if (status == null) {
                uploadId = null
            } else {
                chunkSize = status.chunkSize.takeIf { it > 0 } ?: chunkSize
                if (request.expectedSha256 != null &&
                    status.sha256Expected != null &&
                    status.sha256Expected != request.expectedSha256
                ) {
                    uploadId = null
                } else {
                    received = status.receivedChunks.toSet()
                }
            }
        }
        if (uploadId == null) {
            val created = create(request, chunkSize)
            uploadId = created.uploadId
            chunkSize = created.chunkSize
            received = emptySet()
        }

        var activeId = uploadId ?: error("upload session missing")
        request.onSession(UploadSession(activeId, chunkSize, received))
        var bytesDone = min(request.totalSize, received.size.toLong() * chunkSize)
        var chunks = chunkCount(request.totalSize, chunkSize)
        var index = 0
        var recreated = false

        while (index < chunks) {
            if (request.shouldStop()) {
                throw CancellationException("upload stopped")
            }
            if (index in received) {
                index++
                continue
            }
            val offset = index * chunkSize
            val length = min(chunkSize, request.totalSize - offset)
            val data = request.readChunk(offset, length)
            try {
                api.uploadChunk(activeId, index, data)
            } catch (error: FileHubApiException) {
                if (error.statusCode != 404 || recreated) throw error
                // The server lost the session (restart or expiry). Start a
                // fresh one and replay from the first chunk so index math
                // stays valid even if the server chooses a different size.
                recreated = true
                val created = create(request, chunkSize)
                activeId = created.uploadId
                chunkSize = created.chunkSize
                chunks = chunkCount(request.totalSize, chunkSize)
                received = emptySet()
                bytesDone = 0
                index = 0
                request.onSession(UploadSession(activeId, chunkSize, emptySet()))
                continue
            }
            received = received + index
            bytesDone = min(request.totalSize, received.size.toLong() * chunkSize)
            request.onProgress(bytesDone)
            index++
        }

        val complete = api.completeUpload(activeId)
        return UploadResult(
            uploadId = activeId,
            path = complete.path,
            chunkSize = chunkSize,
        )
    }

    private fun chunkCount(totalSize: Long, chunkSize: Long): Int =
        if (totalSize == 0L) 0 else ((totalSize + chunkSize - 1) / chunkSize).toInt()

    private suspend fun create(
        request: UploadRequest,
        chunkSize: Long,
    ): filehub.android.data.api.UploadCreatedDto = api.createUpload(
        rootId = request.rootId,
        path = request.path,
        filename = request.filename,
        totalSize = request.totalSize,
        chunkSize = chunkSize,
        mtime = normalizeMtimeSeconds(request.mtime),
        sha256 = request.sha256,
        verify = request.verify,
    )

    companion object {
        const val DEFAULT_CHUNK_BYTES = 4L * 1024 * 1024
    }
}
