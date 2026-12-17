package filehub.android.core.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MarkdownTaskTest {
    @Test
    fun togglesByRenderedCheckboxOrderAndPreservesOtherLines() {
        val source = "- [ ] one\n- [x] two\n- [ ] three"
        assertEquals(
            "- [x] one\n- [x] two\n- [ ] three",
            toggleMarkdownTaskItem(source, 0),
        )
        assertEquals(
            "- [ ] one\n- [ ] two\n- [ ] three",
            toggleMarkdownTaskItem(source, 1),
        )
        assertEquals(
            "- [ ] one\n- [x] two\n- [x] three",
            toggleMarkdownTaskItem(source, 2),
        )
    }

    @Test
    fun skipsFencedCodeAndSupportsBlockquotesOrderedListsAndCrlf() {
        val source = "```md\n- [ ] code\n```\n> - [ ] quote\n1. [X] done"
        assertEquals(
            "```md\n- [ ] code\n```\n> - [x] quote\n1. [X] done",
            toggleMarkdownTaskItem(source, 0),
        )
        assertEquals(
            "```md\n- [ ] code\n```\n> - [ ] quote\n1. [ ] done",
            toggleMarkdownTaskItem(source, 1),
        )
        assertEquals(
            "- [x] a\r\n- [ ] b",
            toggleMarkdownTaskItem("- [ ] a\r\n- [ ] b", 0),
        )
    }

    @Test
    fun returnsNullWhenIndexIsMissingOrInvalid() {
        assertNull(toggleMarkdownTaskItem("- [ ] one", 3))
        assertNull(toggleMarkdownTaskItem("plain", 0))
        assertNull(toggleMarkdownTaskItem("- [ ] one", -1))
    }
}
