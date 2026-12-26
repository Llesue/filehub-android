package filehub.android.data.sync

/**
 * Stable ordering key for photo batch checkpoints. The padded local id keeps
 * older pending items before newer additions, so a continuation processes
 * everything after the cursor even when MediaStore returns a different order.
 */
internal fun photoSyncBatchKey(localId: Long, signature: String): String =
    "${localId.toString().padStart(20, '0')}|$signature"
