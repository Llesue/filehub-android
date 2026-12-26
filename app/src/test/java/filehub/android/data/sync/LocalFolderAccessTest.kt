package filehub.android.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalFolderAccessTest {
    @Test
    fun normalizesUnknownModesToSaf() {
        assertEquals(LocalFolderAccess.SAF, LocalFolderAccess.normalize(null))
        assertEquals(LocalFolderAccess.SAF, LocalFolderAccess.normalize(""))
        assertEquals(LocalFolderAccess.SAF, LocalFolderAccess.normalize("other"))
        assertEquals(LocalFolderAccess.FILE, LocalFolderAccess.normalize(LocalFolderAccess.FILE))
    }

    @Test
    fun pathContainmentDoesNotMatchPrefixSiblings() {
        val root = "/storage/emulated/0"
        assertTrue(LocalFolderAccess.isWithin(root, root))
        assertTrue(LocalFolderAccess.isWithin("/storage/emulated/0/Download", root))
        assertFalse(LocalFolderAccess.isWithin("/storage/emulated/01/Download", root))
        assertFalse(LocalFolderAccess.isWithin("/storage/emulated/0evil", root))
    }

    @Test
    fun rejectsUnsafeRelativePaths() {
        assertEquals(listOf("DCIM", "photo.jpg"), LocalFolderAccess.safeRelativeSegments("DCIM/photo.jpg"))
        assertNull(LocalFolderAccess.safeRelativeSegments(""))
        assertNull(LocalFolderAccess.safeRelativeSegments("/DCIM/photo.jpg"))
        assertNull(LocalFolderAccess.safeRelativeSegments("DCIM/../secret"))
        assertNull(LocalFolderAccess.safeRelativeSegments("DCIM/./photo.jpg"))
        assertNull(LocalFolderAccess.safeRelativeSegments("DCIM//photo.jpg"))
        assertNull(LocalFolderAccess.safeRelativeSegments("DCIM\\photo.jpg"))
    }
}
