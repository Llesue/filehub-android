package filehub.android.core.model

import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownOutlineTest {
    @Test
    fun extractsHeadingLevelsTextAndOffsets() {
        val source = "# Title\n\ntext\n## Second *bold*\n### Third"
        val outline = extractMarkdownOutline(source)
        assertEquals(3, outline.size)
        assertEquals(MarkdownHeading(1, "Title", 0, 0), outline[0])
        assertEquals(2, outline[1].level)
        assertEquals("Second bold", outline[1].text)
        assertEquals(3, outline[2].level)
    }

    @Test
    fun skipsFencedCodeAndHandlesCrlf() {
        val source = "# A\r\n```md\r\n# not heading\r\n```\r\n## B ##\r\n"
        val outline = extractMarkdownOutline(source)
        assertEquals(listOf("A", "B"), outline.map { it.text })
    }

    @Test
    fun stripsLinksCodeAndFormatting() {
        val outline = extractMarkdownOutline("## [Link](x.md) `code` ==hi== ++in++")
        assertEquals("Link code hi in", outline.single().text)
    }

    @Test
    fun supportsSetextAndBlockquoteHeadings() {
        val source = "# A\nQuote\n=====\n\n> ## Quoted\n\nSub\n---\n"
        val outline = extractMarkdownOutline(source)
        assertEquals("A", outline[0].text)
        assertEquals(1, outline[0].level)
        assertEquals("Quote", outline[1].text)
        assertEquals(1, outline[1].level)
        assertEquals("Quoted", outline[2].text)
        assertEquals(2, outline[2].level)
        assertEquals("Sub", outline[3].text)
        assertEquals(2, outline[3].level)
    }
}
