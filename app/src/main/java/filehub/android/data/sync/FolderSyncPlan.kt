package filehub.android.data.sync

/**
 * Paths that participate in a folder sync run.
 *
 * One-way modes only look at their source side plus baseline entries:
 * - upload never walks remote-only files (they are not ours to touch);
 * - download never walks local-only files;
 * - two-way needs the full union so deletions and conflicts are detected.
 */
internal fun folderSyncCandidatePaths(
    mode: String,
    localPaths: Set<String>,
    remotePaths: Set<String>,
    entryPaths: Set<String>,
): List<String> {
    val candidates = when (mode) {
        "upload" -> localPaths + entryPaths
        "download" -> remotePaths + entryPaths
        else -> localPaths + remotePaths + entryPaths
    }
    return candidates.sorted()
}

internal fun remainingAfterCursor(
    paths: List<String>,
    cursor: String?,
): List<String> {
    if (cursor.isNullOrEmpty()) return paths
    return paths.filter { it > cursor }
}

internal fun folderSyncRemainingPaths(
    paths: List<String>,
    cursor: String?,
): List<String> = remainingAfterCursor(paths, cursor)

/** Actions that represent real work and belong in the progress total. */
internal fun FolderAction.countsAsWork(): Boolean = when (this) {
    FolderAction.UPLOAD,
    FolderAction.DOWNLOAD,
    FolderAction.DELETE_REMOTE,
    FolderAction.DELETE_LOCAL,
    FolderAction.CONFLICT,
    -> true
    FolderAction.IGNORE,
    FolderAction.REMOVE,
    -> false
}

internal fun FolderAction.progressBytes(localSize: Long?, remoteSize: Long?): Long = when (this) {
    FolderAction.UPLOAD -> localSize ?: 0L
    FolderAction.DOWNLOAD -> remoteSize ?: 0L
    FolderAction.DELETE_REMOTE -> remoteSize ?: 0L
    FolderAction.DELETE_LOCAL -> localSize ?: 0L
    FolderAction.CONFLICT -> maxOf(localSize ?: 0L, remoteSize ?: 0L)
    FolderAction.IGNORE,
    FolderAction.REMOVE,
    -> 0L
}

internal data class FolderSyncProgressPlan(
    val workPaths: List<String>,
    val total: Int,
    val bytesTotal: Long,
    val bytesByPath: Map<String, Long>,
)

internal fun folderSyncProgressPlan(
    paths: List<String>,
    actions: Map<String, FolderAction>,
    localSizes: Map<String, Long>,
    remoteSizes: Map<String, Long>,
): FolderSyncProgressPlan {
    val workPaths = ArrayList<String>()
    val bytesByPath = HashMap<String, Long>()
    var bytesTotal = 0L
    for (path in paths) {
        val action = actions[path] ?: FolderAction.IGNORE
        if (!action.countsAsWork()) continue
        val bytes = action.progressBytes(localSizes[path], remoteSizes[path])
        workPaths += path
        bytesByPath[path] = bytes
        bytesTotal += bytes
    }
    return FolderSyncProgressPlan(
        workPaths = workPaths,
        total = workPaths.size,
        bytesTotal = bytesTotal,
        bytesByPath = bytesByPath,
    )
}

/**
 * Progress shown in UI and notifications. A finished run always renders as
 * complete even if legacy rows still hold an old, larger bytesTotal.
 */
internal fun syncProgressFraction(
    phase: SyncPhase,
    bytesDone: Long,
    bytesTotal: Long,
    processed: Int,
    total: Int,
): Float? = when {
    phase == SyncPhase.COMPLETED ||
        phase == SyncPhase.PARTIAL ||
        phase == SyncPhase.CONFLICTS_PENDING -> 1f
    bytesTotal > 0 -> (bytesDone.toFloat() / bytesTotal.toFloat()).coerceIn(0f, 1f)
    total > 0 -> (processed.toFloat() / total.toFloat()).coerceIn(0f, 1f)
    else -> null
}
