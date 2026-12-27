package filehub.android.ui

import filehub.android.core.model.BrowserViewMode
import filehub.android.core.model.FileSort
import filehub.android.data.BrowserState
import java.nio.charset.Charset
import filehub.android.core.model.SortOrder
import filehub.android.data.local.LocalEntry
import filehub.android.data.local.LocalStorageVolume
import filehub.android.data.local.normalizeZipPath
import filehub.android.data.local.isLocalStorageRootId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalFilesLogicTest {
    private fun entry(
        name: String,
        dir: Boolean = false,
        size: Long = 0,
        modified: Long = 0,
        mime: String = "",
    ) = LocalEntry(
        key = "/local/$name",
        uri = "file:///local/$name",
        name = name,
        isDir = dir,
        size = size,
        modified = modified,
        mimeType = mime,
    )

    @Test
    fun hiddenEntriesAreDerivedFromLeadingDot() {
        assertTrue(entry(".CMRcs", dir = true).hidden)
        assertTrue(entry(".nomedia").hidden)
        assertFalse(entry("Download", dir = true).hidden)
    }

    @Test
    fun sortsFoldersFirstAndFlipsFileOrder() {
        val folder = entry("z-folder", dir = true)
        val small = entry("b.txt", size = 10, modified = 200)
        val large = entry("a.txt", size = 50, modified = 100)
        val items = listOf(small, folder, large)

        assertEquals(
            listOf("z-folder", "a.txt", "b.txt"),
            sortLocalEntries(items, FileSort.Name, SortOrder.Asc).map { it.name },
        )
        assertEquals(
            listOf("z-folder", "b.txt", "a.txt"),
            sortLocalEntries(items, FileSort.Name, SortOrder.Desc).map { it.name },
        )
        assertEquals(
            listOf("z-folder", "b.txt", "a.txt"),
            sortLocalEntries(items, FileSort.Size, SortOrder.Asc).map { it.name },
        )
        assertEquals(
            listOf("z-folder", "a.txt", "b.txt"),
            sortLocalEntries(items, FileSort.Modified, SortOrder.Asc).map { it.name },
        )
    }

    @Test
    fun previewSupportsImagesVideosAudioPdfAndText() {
        assertTrue(isLocalPreviewable(entry("photo.jpg", mime = "image/jpeg")))
        assertTrue(isLocalPreviewable(entry("clip.mp4", mime = "video/mp4")))
        assertTrue(isLocalPreviewable(entry("song.mp3", mime = "audio/mpeg")))
        assertTrue(isLocalPreviewable(entry("doc.pdf", mime = "application/pdf")))
        assertTrue(isLocalPreviewable(entry("readme.md", mime = "text/markdown")))
        assertTrue(isLocalPreviewable(entry("notes.txt", mime = "text/plain")))
        assertTrue(isLocalPreviewable(entry("main.kt", mime = "text/x-kotlin")))
        assertFalse(isLocalPreviewable(entry("archive.zip", mime = "application/zip")))
        assertFalse(isLocalPreviewable(entry("folder", dir = true)))
    }

    @Test
    fun previewSiblingsStayWithinTheSameMediaKind() {
        val photo = entry("a.jpg", mime = "image/jpeg")
        val clip = entry("clip.mp4", mime = "video/mp4")
        val otherPhoto = entry("b.png", mime = "image/png")
        val text = entry("a.txt", mime = "text/plain")
        val entries = listOf(photo, clip, text, otherPhoto)

        assertEquals(
            listOf("a.jpg", "b.png"),
            localPreviewSiblings(entries, photo).map { it.name },
        )
        assertEquals(listOf("clip.mp4"), localPreviewSiblings(entries, clip).map { it.name })
        assertEquals(listOf("a.txt"), localPreviewSiblings(entries, text).map { it.name })
    }

    @Test
    fun localStorageRootIdsAreNegativeAndOrdered() {
        val primary = LocalStorageVolume(-1L, "Internal", "/storage/emulated/0", true)
        val sd = LocalStorageVolume(-2L, "SD card", "/storage/1234-5678", false)
        assertTrue(isLocalStorageRootId(primary.rootId))
        assertTrue(isLocalStorageRootId(sd.rootId))
        assertFalse(isLocalStorageRootId(1L))
        assertFalse(isLocalStorageRootId(0L))
        assertTrue(primary.isPrimary)
        assertFalse(sd.isPrimary)
    }

    @Test
    fun localStateScopeSeparatesAccessModesAndVolumes() {
        val filePrimary = localStateScopeFor("file", "/storage/emulated/0")
        val fileSame = localStateScopeFor("file", "/storage/emulated/0")
        val fileSd = localStateScopeFor("file", "/storage/1234-5678")
        val saf = localStateScopeFor("saf", "/storage/emulated/0")
        assertEquals(filePrimary, fileSame)
        assertTrue(filePrimary != fileSd)
        assertTrue(filePrimary != saf)
        assertTrue(filePrimary.startsWith(LOCAL_STATE_NAMESPACE))
    }

    @Test
    fun relativePathAndZipPathsDropRootAndRejectTraversal() {
        assertEquals("", localRelativePathLabel("/"))
        assertEquals("Download", localRelativePathLabel("/Download/"))
        assertEquals("a/b.txt", normalizeZipPath("/a/b.txt"))
        assertEquals("a/b", normalizeZipPath("a\\b"))
        assertEquals(null, normalizeZipPath("../secret"))
        assertEquals(null, normalizeZipPath("a/./b"))
        assertEquals("", normalizeZipPath("/"))
    }

    @Test
    fun textDecodingHandlesBomAndLegacyEncodings() {
        val utf8Bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "你好".toByteArray()
        val utf8 = decodeLocalText(utf8Bom, null)
        assertEquals("你好", utf8.text)
        assertEquals("utf-8", utf8.encoding)
        assertTrue(utf8.bom)

        val utf16 = byteArrayOf(0xFF.toByte(), 0xFE.toByte()) +
            "hello".toByteArray(Charsets.UTF_16LE)
        val utf16Doc = decodeLocalText(utf16, null)
        assertEquals("hello", utf16Doc.text)
        assertEquals("utf-16le", utf16Doc.encoding)
        assertTrue(utf16Doc.bom)

        val gb = "中文测试".toByteArray(Charset.forName("GB18030"))
        val auto = decodeLocalText(gb, null)
        assertEquals("中文测试", auto.text)
        assertEquals("gb18030", auto.encoding)

        val explicit = decodeLocalText(gb, "gb18030")
        assertEquals("中文测试", explicit.text)
        assertEquals("gb18030", explicit.encoding)

        val encoded = encodeLocalText("hello", "utf-8", bom = true)
        assertEquals("hello", decodeLocalText(encoded, "utf-8").text)
        assertTrue(decodeLocalText(encoded, "utf-8").bom)
    }

    @Test
    fun forceTextPreviewKeepsOnlyTheSelectedEntry() {
        val photo = entry("photo.jpg", mime = "image/jpeg")
        val bin = entry("data.bin", mime = "application/octet-stream")
        assertEquals(listOf("data.bin"), localPreviewSiblings(listOf(photo, bin), bin, forceText = true).map { it.name })
    }
}
