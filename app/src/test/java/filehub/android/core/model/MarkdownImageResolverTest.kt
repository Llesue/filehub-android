package filehub.android.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MarkdownImageResolverTest {
    @Test
    fun resolvesRelativePathNextToMarkdownFile() {
        assertEquals(
            "/api/v1/download?root=3&path=docs/pic/screen.png&inline=true",
            resolveMarkdownImage("pic/screen.png", 3, "docs/readme.md"),
        )
    }

    @Test
    fun resolvesSiblingAndParentPaths() {
        assertEquals(
            "/api/v1/download?root=3&path=docs/shot.png&inline=true",
            resolveMarkdownImage("./shot.png", 3, "docs/readme.md"),
        )
        assertEquals(
            "/api/v1/download?root=3&path=assets/shot.png&inline=true",
            resolveMarkdownImage("../assets/shot.png", 3, "docs/readme.md"),
        )
    }

    @Test
    fun encodesSpacesAndChineseNames() {
        assertEquals(
            "/api/v1/download?root=3&path=%E6%88%AA%E5%9B%BE%201.png&inline=true",
            resolveMarkdownImage("截图 1.png", 3, "readme.md"),
        )
    }

    @Test
    fun leavesAbsoluteUrlsAndDataUrisAlone() {
        assertNull(resolveMarkdownImage("https://example.com/a.png", 3, "readme.md"))
        assertNull(resolveMarkdownImage("data:image/png;base64,abc", 3, "readme.md"))
        assertNull(
            resolveMarkdownImage(
                "/api/v1/download?root=3&path=a.png",
                3,
                "readme.md",
            ),
        )
        assertNull(resolveMarkdownImage("#anchor", 3, "readme.md"))
        assertNull(resolveMarkdownImage("//cdn.example.com/a.png", 3, "readme.md"))
    }

    @Test
    fun clampsParentTraversalAtTheRoot() {
        assertEquals(
            "/api/v1/download?root=3&path=etc/passwd&inline=true",
            resolveMarkdownImage("../../etc/passwd", 3, "docs/readme.md"),
        )
        assertEquals(
            "/api/v1/download?root=3&path=a.png&inline=true",
            resolveMarkdownImage("../../../a.png", 3, "readme.md"),
        )
        assertNull(resolveMarkdownImage("..", 3, "readme.md"))
        assertNull(resolveMarkdownImage("../../", 3, "docs/readme.md"))
        assertNull(resolveMarkdownImage("", 3, "readme.md"))
    }

    @Test
    fun decodesMarkedPercentEncodingOnce() {
        assertEquals(
            "/api/v1/download?root=3&path=%E7%9B%AE%E5%BD%95/%E5%9B%BE%E7%89%87%201.png&inline=true",
            resolveMarkdownImage(
                "../%E7%9B%AE%E5%BD%95/%E5%9B%BE%E7%89%87%201.png",
                3,
                "readme.md",
            ),
        )
        assertEquals(
            "/api/v1/download?root=3&path=100%25.png&inline=true",
            resolveMarkdownImage("100%.png", 3, "readme.md"),
        )
    }

    @Test
    fun stripsQueryAndFragmentBeforeResolving() {
        assertEquals(
            "/api/v1/download?root=3&path=docs/pic.png&inline=true",
            resolveMarkdownImage("pic.png?raw=1#top", 3, "docs/readme.md"),
        )
    }
}
