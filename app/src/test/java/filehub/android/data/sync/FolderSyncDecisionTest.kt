package filehub.android.data.sync

import org.junit.Assert.assertEquals
import org.junit.Test

class FolderSyncDecisionTest {
    private fun base() = SyncBase(
        localSize = 10,
        localMtime = 100,
        remoteSize = 10,
        remoteMtime = 100,
        hasBase = true,
        status = "synced",
    )

    @Test
    fun conflictIsStickyEvenWhenOnlyOneSideChanges() {
        val action = decideFolderAction(
            mode = "both",
            deleteSync = false,
            allowDeletes = true,
            local = SyncSide(10, 200),
            remote = SyncSide(10, 100),
            base = base().copy(status = "conflict"),
        )
        assertEquals(FolderAction.CONFLICT, action)
    }

    @Test
    fun truncatedScanBlocksDeleteLocal() {
        val action = decideFolderAction(
            mode = "both",
            deleteSync = true,
            allowDeletes = false,
            local = null,
            remote = SyncSide(10, 100),
            base = base(),
        )
        assertEquals(FolderAction.IGNORE, action)
    }

    @Test
    fun completeScanCanDeleteRemoteWhenLocalMissing() {
        val action = decideFolderAction(
            mode = "both",
            deleteSync = true,
            allowDeletes = true,
            local = null,
            remote = SyncSide(10, 100),
            base = base(),
        )
        assertEquals(FolderAction.DELETE_REMOTE, action)
    }

    @Test
    fun truncatedScanBlocksDeleteRemote() {
        val action = decideFolderAction(
            mode = "both",
            deleteSync = true,
            allowDeletes = false,
            local = SyncSide(10, 100),
            remote = null,
            base = base(),
        )
        assertEquals(FolderAction.IGNORE, action)
    }

    @Test
    fun bothSidesChangedIsConflict() {
        val action = decideFolderAction(
            mode = "both",
            deleteSync = false,
            allowDeletes = true,
            local = SyncSide(11, 101),
            remote = SyncSide(12, 102),
            base = base(),
        )
        assertEquals(FolderAction.CONFLICT, action)
    }

    @Test
    fun identicalFilesAreIgnored() {
        val action = decideFolderAction(
            mode = "both",
            deleteSync = false,
            allowDeletes = true,
            local = SyncSide(10, 100),
            remote = SyncSide(10, 100),
            base = null,
        )
        assertEquals(FolderAction.IGNORE, action)
    }

    @Test
    fun firstUploadKeepsRemoteOnlyFile() {
        val action = decideFolderAction(
            mode = "upload",
            deleteSync = false,
            allowDeletes = true,
            local = null,
            remote = SyncSide(10, 100),
            base = null,
        )
        assertEquals(FolderAction.IGNORE, action)
    }

    @Test
    fun uploadModePropagatesLocalDeleteToRemote() {
        val action = decideFolderAction(
            mode = "upload",
            deleteSync = true,
            allowDeletes = true,
            local = null,
            remote = SyncSide(10, 100),
            base = base(),
        )
        assertEquals(FolderAction.DELETE_REMOTE, action)
    }

    @Test
    fun uploadModeDoesNotDeleteLocalWhenRemoteMissing() {
        val action = decideFolderAction(
            mode = "upload",
            deleteSync = true,
            allowDeletes = true,
            local = SyncSide(10, 100),
            remote = null,
            base = base(),
        )
        assertEquals(FolderAction.IGNORE, action)
    }

    @Test
    fun downloadModePropagatesRemoteDeleteToLocal() {
        val action = decideFolderAction(
            mode = "download",
            deleteSync = true,
            allowDeletes = true,
            local = SyncSide(10, 100),
            remote = null,
            base = base(),
        )
        assertEquals(FolderAction.DELETE_LOCAL, action)
    }

    @Test
    fun downloadModeDoesNotDeleteRemoteWhenLocalMissing() {
        val action = decideFolderAction(
            mode = "download",
            deleteSync = true,
            allowDeletes = true,
            local = null,
            remote = SyncSide(10, 100),
            base = base(),
        )
        assertEquals(FolderAction.IGNORE, action)
    }

    @Test
    fun oneWayDeletePropagationRequiresDeleteSwitch() {
        val upload = decideFolderAction(
            mode = "upload",
            deleteSync = false,
            allowDeletes = true,
            local = null,
            remote = SyncSide(10, 100),
            base = base(),
        )
        val download = decideFolderAction(
            mode = "download",
            deleteSync = false,
            allowDeletes = true,
            local = SyncSide(10, 100),
            remote = null,
            base = base(),
        )
        assertEquals(FolderAction.IGNORE, upload)
        assertEquals(FolderAction.IGNORE, download)
    }
}
