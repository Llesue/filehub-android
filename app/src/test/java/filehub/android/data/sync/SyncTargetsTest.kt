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

    private fun photoConfig(
        remotePath: String = "landing/phone/mi",
        enabled: Boolean = true,
        albumSubfolders: Boolean = true,
        rootId: Long = 1,
    ) = PhotoSyncConfigEntity(
        profileId = "p1",
        enabled = enabled,
        rootId = rootId,
        remotePath = remotePath,
        albumSubfolders = albumSubfolders,
    )

    @Test
    fun `folder under photo root is safe when albums live elsewhere`() {
        val photo = photoConfig()
        assertFalse(
            SyncTargets.folderOverlapsPhoto(
                1,
                "landing/phone/mi/Download",
                photo,
                listOf("landing/phone/mi/DCIM/Camera/IMG_1.jpg"),
            ),
        )
    }

    @Test
    fun `folder containing an actual album directory overlaps photo sync`() {
        val photo = photoConfig()
        val entries = listOf("landing/phone/mi/DCIM/Camera/IMG_1.jpg")
        assertTrue(
            SyncTargets.folderOverlapsPhoto(1, "landing/phone/mi/DCIM", photo, entries),
        )
        assertTrue(
            SyncTargets.folderOverlapsPhoto(1, "landing/phone/mi/DCIM/Camera", photo, entries),
        )
    }

    @Test
    fun `folder overlapping a photo album named Download is blocked`() {
        val photo = photoConfig()
        assertTrue(
            SyncTargets.folderOverlapsPhoto(
                1,
                "landing/phone/mi/Download",
                photo,
                listOf("landing/phone/mi/Download/photo.jpg"),
            ),
        )
    }

    @Test
    fun `folder containing photo root still overlaps`() {
        val photo = photoConfig()
        assertTrue(
            SyncTargets.folderOverlapsPhoto(1, "landing/phone", photo, emptyList()),
        )
        assertTrue(
            SyncTargets.folderOverlapsPhoto(1, "landing/phone/mi", photo, emptyList()),
        )
    }

    @Test
    fun `disabled photo sync does not block folder sync`() {
        val photo = photoConfig(enabled = false)
        assertFalse(
            SyncTargets.folderOverlapsPhoto(1, "landing/phone/mi", photo, emptyList()),
        )
    }

    @Test
    fun `photo sync without album subfolders only blocks folders containing its root`() {
        val photo = photoConfig(albumSubfolders = false)
        assertFalse(
            SyncTargets.folderOverlapsPhoto(
                1,
                "landing/phone/mi/Download",
                photo,
                listOf("landing/phone/mi/photo.jpg"),
            ),
        )
        assertTrue(
            SyncTargets.folderOverlapsPhoto(1, "landing/phone/mi", photo, emptyList()),
        )
    }

    @Test
    fun `photo overlap requires the same root`() {
        val photo = photoConfig()
        assertFalse(
            SyncTargets.folderOverlapsPhoto(2, "landing/phone/mi", photo, emptyList()),
        )
    }

    @Test
    fun `deselected album entries no longer block overlapping folder`() {
        val photo = photoConfig().copy(albumsJson = "[1]")
        val rows = listOf(
            PhotoRemotePathRow(1, "landing/phone/mi/DCIM/Camera/IMG_1.jpg"),
            PhotoRemotePathRow(2, "landing/phone/mi/Download/old.jpg"),
        )
        val active = SyncTargets.activePhotoEntryPaths(photo, rows)
        assertEquals(listOf("landing/phone/mi/DCIM/Camera/IMG_1.jpg"), active)
        assertFalse(
            SyncTargets.folderOverlapsPhoto(
                1,
                "landing/phone/mi/Download",
                photo,
                active,
            ),
        )
    }
}
