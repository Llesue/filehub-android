package filehub.android.data.sync

internal enum class FolderAction {
    UPLOAD,
    DOWNLOAD,
    DELETE_REMOTE,
    DELETE_LOCAL,
    CONFLICT,
    IGNORE,
    REMOVE,
}

internal data class SyncSide(val size: Long, val mtime: Long)

internal data class SyncBase(
    val localSize: Long,
    val localMtime: Long,
    val remoteSize: Long,
    val remoteMtime: Long,
    val hasBase: Boolean,
    val status: String?,
)

/**
 * Three-way decision used by folder sync. Delete propagation is explicitly
 * gated by [allowDeletes] so callers can stop it when a scan was truncated.
 */
internal fun decideFolderAction(
    mode: String,
    deleteSync: Boolean,
    allowDeletes: Boolean,
    local: SyncSide?,
    remote: SyncSide?,
    base: SyncBase?,
    contentEqual: Boolean = false,
    contentVerified: Boolean = false,
    verifyContent: Boolean = false,
): FolderAction {
    val hasBase = base?.hasBase == true
    if (base?.status == "conflict") {
        return if (local == null && remote == null) FolderAction.REMOVE else FolderAction.CONFLICT
    }
    val localChanged = local != null && (
        base == null || !base.hasBase ||
            local.size != base.localSize || local.mtime != base.localMtime
        )
    val remoteChanged = remote != null && (
        base == null || !base.hasBase ||
            remote.size != base.remoteSize || remote.mtime != base.remoteMtime
        )

    if (local == null && remote == null) return FolderAction.REMOVE
    if (local != null && remote != null) {
        if (contentEqual) return FolderAction.IGNORE
        if (verifyContent && contentVerified &&
            local.size == remote.size && local.mtime == remote.mtime
        ) {
            return FolderAction.CONFLICT
        }
        if (local.size == remote.size && local.mtime == remote.mtime) {
            return FolderAction.IGNORE
        }
        return when (mode) {
            "upload" -> when {
                !hasBase -> FolderAction.CONFLICT
                localChanged && !remoteChanged -> FolderAction.UPLOAD
                else -> FolderAction.CONFLICT
            }
            "download" -> when {
                !hasBase -> FolderAction.CONFLICT
                !localChanged && remoteChanged -> FolderAction.DOWNLOAD
                else -> FolderAction.CONFLICT
            }
            else -> when {
                localChanged && !remoteChanged -> FolderAction.UPLOAD
                !localChanged && remoteChanged -> FolderAction.DOWNLOAD
                else -> FolderAction.CONFLICT
            }
        }
    }
    if (local != null) {
        if (hasBase) {
            if (localChanged) return FolderAction.CONFLICT
            return if (allowDeletes && deleteSync && mode != "download") {
                FolderAction.DELETE_LOCAL
            } else {
                FolderAction.IGNORE
            }
        }
        return if (mode == "download") FolderAction.IGNORE else FolderAction.UPLOAD
    }
    if (hasBase) {
        if (remoteChanged) return FolderAction.CONFLICT
        return if (allowDeletes && deleteSync && mode != "upload") {
            FolderAction.DELETE_REMOTE
        } else {
            FolderAction.IGNORE
        }
    }
    return if (mode == "upload") FolderAction.IGNORE else FolderAction.DOWNLOAD
}
