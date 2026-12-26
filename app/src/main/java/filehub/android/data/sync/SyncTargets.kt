package filehub.android.data.sync

/** Thrown when a new sync target overlaps the other sync kind on the same root. */
class SyncTargetOverlapException : Exception("sync target overlaps another sync")

internal object SyncTargets {
    fun normalize(path: String): String =
        path.trim().trim('/').replace(Regex("/{2,}"), "/")

    fun overlaps(rootIdA: Long, pathA: String, rootIdB: Long, pathB: String): Boolean {
        if (rootIdA != rootIdB) return false
        val a = normalize(pathA)
        val b = normalize(pathB)
        if (a.isEmpty() || b.isEmpty()) return true
        return a == b || a.startsWith("$b/") || b.startsWith("$a/")
    }

    /**
     * Target used by the photo sync; album subfolders make it the parent of the
     * directories it actually writes, which is what folder sync may collide with.
     */
    fun photoPath(config: PhotoSyncConfigEntity): String = normalize(config.remotePath)

    fun folderPath(config: FolderSyncConfigEntity): String = normalize(config.remotePath)

    /**
     * Two folder tasks on the same local folder would fight over the same files.
     * SAF tree URIs are compared exactly; direct paths also check containment.
     */
    fun localOverlaps(
        accessA: String,
        refA: String,
        accessB: String,
        refB: String,
    ): Boolean {
        if (refA.isBlank() || refB.isBlank()) return false
        val modeA = LocalFolderAccess.normalize(accessA)
        val modeB = LocalFolderAccess.normalize(accessB)
        if (modeA != modeB) return false
        if (modeA == LocalFolderAccess.FILE) {
            val a = refA.trimEnd('/')
            val b = refB.trimEnd('/')
            if (a.isEmpty() || b.isEmpty()) return false
            return a == b || a.startsWith("$b/") || b.startsWith("$a/")
        }
        return refA == refB
    }
}

/** Checks other sync targets before a task is persisted. */
class SyncTargetGuard(
    private val photoDao: PhotoSyncDao,
    private val folderDao: FolderSyncDao,
) {
    suspend fun photoConflicts(profileId: String, rootId: Long, remotePath: String): Boolean {
        val folders = folderDao.tasks(profileId)
        return folders.any { folder ->
            folder.enabled && folder.localTreeUri.isNotBlank() &&
                SyncTargets.overlaps(rootId, remotePath, folder.rootId, folder.remotePath)
        }
    }

    suspend fun folderConflicts(
        profileId: String,
        taskId: String,
        rootId: Long,
        remotePath: String,
        localAccess: String,
        localTreeUri: String,
    ): Boolean {
        val photo = photoDao.config(profileId)
        if (photo != null && photo.enabled &&
            SyncTargets.overlaps(rootId, remotePath, photo.rootId, photo.remotePath)
        ) {
            return true
        }
        val folders = folderDao.tasks(profileId)
        return folders.any { folder ->
            folder.enabled && folder.id != taskId && folder.localTreeUri.isNotBlank() && (
                SyncTargets.overlaps(rootId, remotePath, folder.rootId, folder.remotePath) ||
                    SyncTargets.localOverlaps(
                        localAccess,
                        localTreeUri,
                        folder.localAccess,
                        folder.localTreeUri,
                    )
                )
        }
    }
}
