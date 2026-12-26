package filehub.android.data.share

internal data class StagedSharedFile(
    val id: String,
    val name: String,
    val size: Long,
    val mimeType: String,
    val mtime: Long,
    val path: String? = null,
    val error: String? = null,
) {
    val ready: Boolean get() = path != null && error == null
}

internal data class SharedUploadBatch(
    val id: String,
    val files: List<StagedSharedFile> = emptyList(),
    val preparing: Boolean = false,
    val error: String? = null,
)

internal data class ShareUploadUiState(
    val batch: SharedUploadBatch? = null,
    val enqueueing: Boolean = false,
    val error: String? = null,
)
