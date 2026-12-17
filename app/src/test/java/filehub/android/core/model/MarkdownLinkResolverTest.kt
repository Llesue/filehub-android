package filehub.android.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownLinkResolverTest {
    @Test
    fun resolvesRelativeLinksWithFragmentAndDirectoryHint() {
        val file = resolveMarkdownLink("guide/intro.md#start", 3, "docs/readme.md")
        assertEquals(MarkdownLinkTarget(3, "docs/guide/intro.md", "#start", false), file)

        val dir = resolveMarkdownLink("../assets/", 3, "docs/readme.md")
        assertEquals(MarkdownLinkTarget(3, "assets", "", true), dir)

        val encoded = resolveMarkdownLink("sub%20dir/", 3, "readme.md")
        assertEquals(MarkdownLinkTarget(3, "sub dir", "", true), encoded)
    }

    @Test
    fun clampsParentTraversalAtRoot() {
        val target = resolveMarkdownLink("../../etc/passwd", 3, "docs/readme.md")
        assertEquals("etc/passwd", target?.path)
        assertEquals("a.md", resolveMarkdownLink("../../../a.md", 3, "readme.md")?.path)
        assertNull(resolveMarkdownLink("..", 3, "readme.md"))
    }

    @Test
    fun leavesExternalAndAnchorLinksAlone() {
        assertNull(resolveMarkdownLink("https://example.com/a", 3, "docs/readme.md"))
        assertNull(resolveMarkdownLink("mailto:a@example.com", 3, "docs/readme.md"))
        assertNull(resolveMarkdownLink("/absolute/path", 3, "docs/readme.md"))
        assertNull(resolveMarkdownLink("#section", 3, "docs/readme.md"))
        assertNull(resolveMarkdownLink("//cdn.example.com/a", 3, "docs/readme.md"))
    }

    @Test
    fun decodesPercentEncodingOnce() {
        val target = resolveMarkdownLink("../%E7%9B%AE%E5%BD%95/%E6%96%87%E4%BB%B6%201.md", 3, "docs/readme.md")
        assertEquals("目录/文件 1.md", target?.path)
        assertFalse(target?.directoryHint ?: true)

        val literal = resolveMarkdownLink("100%.md", 3, "readme.md")
        assertEquals("100%.md", literal?.path)
        assertTrue(resolveMarkdownLink("dir\\sub\\", 3, "readme.md")?.directoryHint == true)
    }

    @Test
    fun stripsQueryBeforeResolving() {
        val target = resolveMarkdownLink("guide.md?raw=1#top", 3, "readme.md")
        assertEquals("guide.md", target?.path)
        assertEquals("#top", target?.hash)
    }
}
