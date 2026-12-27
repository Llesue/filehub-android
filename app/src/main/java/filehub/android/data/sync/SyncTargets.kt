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

    private fun containsPath(ancestor: String, descendant: String): Boolean {
        val a = normalize(ancestor)
        val b = normalize(descendant)
        if (a.isEmpty()) return true
        return b == a || b.startsWith("$a/")
    }

    /**
     * Whether folder sync can read, write, or delete files managed by photo
     * sync. Album subfolders make photo sync write to subdirectories below its
     * configured root, so a sibling folder like Downloads is safe unless a
     * photo album directory actually falls inside it.
     */
    fun folderOverlapsPhoto(
        folderRootId: Long,
        folderPath: String,
        photo: PhotoSyncConfigEntity?,
        photoEntryPaths: Iterable<String>,
    ): Boolean {
        if (photo == null || !photo.enabled || folderRootId != photo.rootId) return false
        val folder = normalize(folderPath)
        val photoBase = normalize(photo.remotePath)
        if (containsPath(folder, photoBase)) return true
        if (!photo.albumSubfolders) return false
        return photoEntryPaths.any { rawPath ->
            val filePath = normalize(rawPath)
            if (filePath.isEmpty()) return@any false
            val directory = filePath.substringBeforeLast('/', "")
            directory.isNotEmpty() && containsPath(folder, directory)
        }
    }

    fun activePhotoEntryPaths(
        photo: PhotoSyncConfigEntity,
        rows: List<PhotoRemotePathRow>,
    ): List<String> {
        val selected = decodePhotoAlbums(photo.albumsJson)
        return rows
            .filter { selected == null || it.bucketId in selected }
            .map { it.remotePath }
    }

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
    private suspend fun activePhotoPaths(photo: PhotoSyncConfigEntity): List<String> =
        SyncTargets.activePhotoEntryPaths(photo, photoDao.remotePathRows(photo.profileId))

    suspend fun photoConflicts(config: PhotoSyncConfigEntity): Boolean {
        if (!config.enabled) return false
        val paths = activePhotoPaths(config)
        val folders = folderDao.tasks(config.profileId)
        return folders.any { folder ->
            folder.enabled && folder.localTreeUri.isNotBlank() &&
                SyncTargets.folderOverlapsPhoto(
                    folder.rootId,
                    folder.remotePath,
                    config,
                    paths,
                )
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
            SyncTargets.folderOverlapsPhoto(
                rootId,
                remotePath,
                photo,
                activePhotoPaths(photo),
            )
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
