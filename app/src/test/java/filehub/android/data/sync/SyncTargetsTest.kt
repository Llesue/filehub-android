package filehub.android.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncTargetsTest {

    @Test
    fun `same path on the same root overlaps`() {
        assertTrue(SyncTargets.overlaps(1, "phone/mi", 1, "phone/mi"))
    }

    @Test
    fun `paths are normalized before comparison`() {
        assertTrue(SyncTargets.overlaps(1, "/phone/mi/", 1, "phone//mi"))
    }

    @Test
    fun `parent and child overlap in both directions`() {
        assertTrue(SyncTargets.overlaps(1, "phone", 1, "phone/mi"))
        assertTrue(SyncTargets.overlaps(1, "phone/mi/Camera", 1, "phone/mi"))
    }

    @Test
    fun `different roots never overlap`() {
        assertFalse(SyncTargets.overlaps(1, "phone/mi", 2, "phone/mi"))
    }

    @Test
    fun `siblings do not overlap`() {
        assertFalse(SyncTargets.overlaps(1, "phone/mi", 1, "phone/documents"))
        assertFalse(SyncTargets.overlaps(1, "phone/mi", 1, "phone/mi2"))
    }

    @Test
    fun `root of a root overlaps everything below it`() {
        assertTrue(SyncTargets.overlaps(1, "", 1, "phone/mi"))
        assertTrue(SyncTargets.overlaps(1, "phone/mi", 1, ""))
    }

    @Test
    fun `local direct paths cannot overlap themselves or contain each other`() {
        assertTrue(
            SyncTargets.localOverlaps(
                LocalFolderAccess.FILE,
                "/storage/emulated/0/DCIM",
                LocalFolderAccess.FILE,
                "/storage/emulated/0/DCIM",
            ),
        )
        assertTrue(
            SyncTargets.localOverlaps(
                LocalFolderAccess.FILE,
                "/storage/emulated/0/DCIM/Camera",
                LocalFolderAccess.FILE,
                "/storage/emulated/0/DCIM/",
            ),
        )
        assertFalse(
            SyncTargets.localOverlaps(
                LocalFolderAccess.FILE,
                "/storage/emulated/0/DCIM",
                LocalFolderAccess.FILE,
                "/storage/emulated/0/DCIM2",
            ),
        )
    }

    @Test
    fun `saf tree uris only overlap when identical`() {
        val tree = "content://com.android.externalstorage.documents/tree/primary%3ADCIM"
        assertTrue(
            SyncTargets.localOverlaps(
                LocalFolderAccess.SAF,
                tree,
                LocalFolderAccess.SAF,
                tree,
            ),
        )
        assertFalse(
            SyncTargets.localOverlaps(
                LocalFolderAccess.SAF,
                tree,
                LocalFolderAccess.SAF,
                "$tree%2FCamera",
            ),
        )
        assertFalse(
            SyncTargets.localOverlaps(
                LocalFolderAccess.SAF,
                tree,
                LocalFolderAccess.FILE,
                "/storage/emulated/0/DCIM",
            ),
        )
        assertFalse(
            SyncTargets.localOverlaps(
                LocalFolderAccess.FILE,
                "",
                LocalFolderAccess.FILE,
                "/storage/emulated/0/DCIM",
            ),
        )
    }

    @Test
    fun `legacy folder task id is deterministic per profile`() {
        assertEquals("legacy-p1", legacyFolderTaskId("p1"))
        assertEquals(legacyFolderTaskId("p1"), legacyFolderTaskId("p1"))
    }
}
