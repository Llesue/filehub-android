package filehub.android.data.share

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ShareFileNamesTest {
    @Test
    fun stripsDirectoriesAndTraversal() {
        assertEquals("passwd", ShareFileNames.sanitize("../../etc/passwd"))
        assertEquals("secret.txt", ShareFileNames.sanitize("..\\..\\secret.txt"))
        assertEquals("photo.png", ShareFileNames.sanitize("DCIM/Camera/photo.png"))
    }

    @Test
    fun replacesUnsafeCharacters() {
        val safe = ShareFileNames.sanitize("a\u0000b:c*?.txt")
        assertEquals("a_b_c__.txt", safe)
        assertFalse(safe.any { it.code < 32 || it in "\\/:*?\"<>|" })
    }

    @Test
    fun fallsBackForEmptyOrDotNames() {
        assertEquals("shared-file", ShareFileNames.sanitize(""))
        assertEquals("shared-file", ShareFileNames.sanitize("."))
        assertEquals("shared-file", ShareFileNames.sanitize(".."))
        assertEquals("name", ShareFileNames.sanitize("name."))
        assertEquals(".env", ShareFileNames.sanitize(".env"))
    }

    @Test
    fun longNamesKeepExtensionWithinLimit() {
        val name = ShareFileNames.sanitize("a".repeat(300) + ".txt")
        assertTrue(name.length <= 180)
        assertTrue(name.endsWith(".txt"))
    }

    @Test
    fun duplicateNamesGetStableSuffixes() {
        val names = ShareFileNames.uniqueNames(listOf("a.txt", "a.txt", "A.TXT", "b"))
        assertEquals(listOf("a.txt", "a (1).txt", "A (2).TXT", "b"), names)
    }
}
