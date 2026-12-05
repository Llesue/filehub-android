package filehub.android.ui

import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.AbstractVisitor
import org.commonmark.node.CustomNode
import org.commonmark.parser.Parser
import org.junit.Assert.assertEquals
import org.junit.Test

class MarkdownTableAlignmentTest {
    @Test
    fun parsesCenterAndRightAlignmentMarkers() {
        val parser = Parser.builder()
            .extensions(listOf(TablesExtension.create()))
            .build()
        val document = parser.parse(
            """
            | left | center | right |
            |:-----|:------:|------:|
            | a    | b      | c     |
            """.trimIndent(),
        )
        val alignments = mutableListOf<TableCell.Alignment?>()
        document.accept(object : AbstractVisitor() {
            override fun visit(customNode: CustomNode) {
                if (customNode is TableCell && alignments.size < 3) {
                    alignments += customNode.alignment
                }
                super.visit(customNode)
            }
        })

        assertEquals(
            listOf(
                TableCell.Alignment.LEFT,
                TableCell.Alignment.CENTER,
                TableCell.Alignment.RIGHT,
            ),
            alignments,
        )
    }
}
