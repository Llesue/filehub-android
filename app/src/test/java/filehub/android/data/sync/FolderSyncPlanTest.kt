package filehub.android.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FolderSyncPlanTest {

    @Test
    fun `upload excludes remote-only files without baseline`() {
        val paths = folderSyncCandidatePaths(
            mode = "upload",
            localPaths = setOf("local.txt", "same.txt"),
            remotePaths = setOf("same.txt", "server-only-1.bin", "server-only-2.bin"),
            entryPaths = setOf("baseline-only.txt"),
        )
        assertEquals(listOf("baseline-only.txt", "local.txt", "same.txt"), paths)
        assertFalse(paths.contains("server-only-1.bin"))
    }

    @Test
    fun `download excludes local-only files without baseline`() {
        val paths = folderSyncCandidatePaths(
            mode = "download",
            localPaths = setOf("local-only.txt", "same.txt"),
            remotePaths = setOf("same.txt", "remote-only.txt"),
            entryPaths = setOf("baseline-only.txt"),
        )
        assertEquals(listOf("baseline-only.txt", "remote-only.txt", "same.txt"), paths)
    }

    @Test
    fun `two-way uses the full union`() {
        val paths = folderSyncCandidatePaths(
            mode = "two_way",
            localPaths = setOf("local.txt", "same.txt"),
            remotePaths = setOf("remote.txt", "same.txt"),
            entryPaths = setOf("baseline.txt"),
        )
        assertEquals(listOf("baseline.txt", "local.txt", "remote.txt", "same.txt"), paths)
    }

    @Test
    fun `cursor advances past already processed paths`() {
        val paths = listOf("a.txt", "b.txt", "c.txt", "d.txt")
        assertEquals(listOf("c.txt", "d.txt"), folderSyncRemainingPaths(paths, "b.txt"))
        assertEquals(paths, folderSyncRemainingPaths(paths, null))
        assertEquals(emptyList<String>(), folderSyncRemainingPaths(paths, "d.txt"))
    }

    @Test
    fun `progress plan counts only real work and uses action bytes`() {
        val paths = listOf("upload.bin", "download.bin", "delete.bin", "same.bin", "gone.bin")
        val actions = mapOf(
            "upload.bin" to FolderAction.UPLOAD,
            "download.bin" to FolderAction.DOWNLOAD,
            "delete.bin" to FolderAction.DELETE_REMOTE,
            "same.bin" to FolderAction.IGNORE,
            "gone.bin" to FolderAction.REMOVE,
        )
        val plan = folderSyncProgressPlan(
            paths = paths,
            actions = actions,
            localSizes = mapOf("upload.bin" to 100L, "same.bin" to 50L, "delete.bin" to 0L),
            remoteSizes = mapOf("upload.bin" to 999L, "download.bin" to 70L, "delete.bin" to 30L),
        )
        assertEquals(listOf("upload.bin", "download.bin", "delete.bin"), plan.workPaths)
        assertEquals(3, plan.total)
        assertEquals(100L + 70L + 30L, plan.bytesTotal)
        assertEquals(100L, plan.bytesByPath["upload.bin"])
    }

    @Test
    fun `upload plan stays small when server has many unrelated files`() {
        val local = mapOf("call.aac" to 10L, "note.txt" to 20L)
        val remote = (1..200).associate { "server-$it.bin" to 1_000_000L }
        val paths = folderSyncCandidatePaths(
            mode = "upload",
            localPaths = local.keys,
            remotePaths = remote.keys,
            entryPaths = emptySet(),
        )
        val actions = paths.associateWith {
            if (local.containsKey(it)) FolderAction.UPLOAD else FolderAction.IGNORE
        }
        val plan = folderSyncProgressPlan(paths, actions, local, remote)
        assertEquals(2, plan.total)
        assertEquals(30L, plan.bytesTotal)
    }

    @Test
    fun `conflict counts as work with max side bytes`() {
        assertEquals(
            12L,
            FolderAction.CONFLICT.progressBytes(localSize = 8L, remoteSize = 12L),
        )
        assertFalse(FolderAction.IGNORE.countsAsWork())
        assertFalse(FolderAction.REMOVE.countsAsWork())
        assertTrue(FolderAction.CONFLICT.countsAsWork())
    }

    @Test
    fun `photo batch keys sort by numeric local id and cursor advances`() {
        val keys = listOf(
            photoSyncBatchKey(10, "b|p.jpg|10|100"),
            photoSyncBatchKey(2, "a|p.jpg|20|200"),
            photoSyncBatchKey(3, "c|p.jpg|30|300"),
        ).sorted()
        assertEquals(
            listOf(
                photoSyncBatchKey(2, "a|p.jpg|20|200"),
                photoSyncBatchKey(3, "c|p.jpg|30|300"),
                photoSyncBatchKey(10, "b|p.jpg|10|100"),
            ),
            keys,
        )
        assertEquals(keys.drop(1), remainingAfterCursor(keys, keys.first()))
        assertEquals(emptyList<String>(), remainingAfterCursor(keys, keys.last()))
    }

    @Test
    fun `completed runs always render full progress`() {
        assertEquals(
            1f,
            syncProgressFraction(
                phase = SyncPhase.COMPLETED,
                bytesDone = 1_500_000_000L,
                bytesTotal = 20_000_000_000L,
                processed = 10,
                total = 100,
            ),
        )
        assertEquals(
            0.5f,
            syncProgressFraction(
                phase = SyncPhase.CONTINUING,
                bytesDone = 50L,
                bytesTotal = 100L,
                processed = 1,
                total = 2,
            ),
        )
        assertTrue(SyncPhase.CONTINUING.isActive)
        assertFalse(SyncPhase.CONTINUING.isTerminal)
    }
}
