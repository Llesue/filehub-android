package filehub.android.ui

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.text.Layout
import android.text.SpannableString
import android.text.Spanned
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ClickableSpan
import android.text.style.ReplacementSpan
import android.widget.TextView
import androidx.core.graphics.withClip
import androidx.core.graphics.withTranslation
import filehub.android.R
import io.noties.markwon.AbstractMarkwonPlugin
import kotlin.math.ceil
import io.noties.markwon.MarkwonVisitor
import org.commonmark.ext.gfm.tables.TableBlock
import org.commonmark.ext.gfm.tables.TableBody
import org.commonmark.ext.gfm.tables.TableCell
import org.commonmark.ext.gfm.tables.TableHead
import org.commonmark.ext.gfm.tables.TableRow
import org.commonmark.ext.gfm.tables.TablesExtension
import org.commonmark.node.Node
import org.commonmark.parser.Parser

internal data class MarkdownTableStyle(
    val textColor: Int,
    val headerBackgroundColor: Int,
    val oddRowBackgroundColor: Int,
    val evenRowBackgroundColor: Int,
    val borderColor: Int,
    val borderWidthPx: Int,
    val cellPaddingPx: Float,
    val minColumnWidthPx: Float,
    val maxColumnWidthPx: Float,
    val scrollbarColor: Int,
    val scrollbarTrackColor: Int,
    val scrollbarHeightPx: Float,
)

internal data class TableCellData(
    val alignment: Layout.Alignment,
    val text: CharSequence,
)

internal class MarkdownTablePlugin(
    private val style: MarkdownTableStyle,
    private val fallbackWidthPx: Int,
) : AbstractMarkwonPlugin() {
    private var currentTable: ScrollableTableState? = null
    private var pendingCells: MutableList<TableCellData>? = null
    private var rowIsHeader = false

    override fun configureParser(builder: Parser.Builder) {
        builder.extensions(setOf(TablesExtension.create()))
    }

    override fun beforeRender(node: Node) {
        currentTable = null
        pendingCells = null
        rowIsHeader = false
    }

    override fun configureVisitor(builder: MarkwonVisitor.Builder) {
        builder.on(TableBlock::class.java) { visitor, node ->
            val state = ScrollableTableState(style, fallbackWidthPx)
            val previous = currentTable
            currentTable = state
            visitor.blockStart(node)
            val start = visitor.length()
            visitor.visitChildren(node)
            state.rowCount = state.rows.size
            visitor.setSpans(start, TableMarkerSpan())
            visitor.blockEnd(node)
            currentTable = previous
        }
        builder.on(TableBody::class.java) { visitor, node ->
            visitor.visitChildren(node)
        }
        builder.on(TableHead::class.java) { visitor, node ->
            visitRow(visitor, node)
        }
        builder.on(TableRow::class.java) { visitor, node ->
            visitRow(visitor, node)
        }
        builder.on(TableCell::class.java) { visitor, node ->
            val start = visitor.length()
            visitor.visitChildren(node)
            val text = visitor.builder().removeFromEnd(start)
            if (pendingCells == null) pendingCells = ArrayList(2)
            pendingCells?.add(
                TableCellData(
                    alignment = when (node.alignment) {
                        TableCell.Alignment.CENTER -> Layout.Alignment.ALIGN_CENTER
                        TableCell.Alignment.RIGHT -> Layout.Alignment.ALIGN_OPPOSITE
                        else -> Layout.Alignment.ALIGN_NORMAL
                    },
                    text = text,
                ),
            )
            rowIsHeader = node.isHeader
        }
    }

    private fun visitRow(visitor: MarkwonVisitor, node: Node) {
        val start = visitor.length()
        pendingCells = null
        rowIsHeader = false
        visitor.visitChildren(node)
        val cells = pendingCells
        val state = currentTable
        if (cells != null && state != null) {
            val builder = visitor.builder()
            val builderLength = builder.length
            val needsLine = builderLength > 0 && builder[builderLength - 1] != '\n'
            if (needsLine) visitor.forceNewLine()
            builder.append('\u00A0')
            val nonHeaderCount = state.rows.count { !it.isHeader }
            val span = ScrollableTableRowSpan(
                state = state,
                cells = cells,
                isHeader = rowIsHeader,
                isOdd = !rowIsHeader && nonHeaderCount % 2 == 1,
                rowIndex = state.rows.size,
            )
            state.rows += span
            val spanStart = if (needsLine) start + 1 else start
            visitor.setSpans(spanStart, span)
        }
        pendingCells = null
    }
}

private class TableMarkerSpan

internal class ScrollableTableState(
    val style: MarkdownTableStyle,
    initialViewportWidth: Int,
) {
    var viewportWidthPx: Int = initialViewportWidth.coerceAtLeast(1)
        private set
    var rowCount: Int = 0
    var tableWidthPx: Int = viewportWidthPx
        private set
    var scrollX: Float = 0f
        private set
    internal val rows = mutableListOf<ScrollableTableRowSpan>()

    private var columnWidths: IntArray = IntArray(0)
    private var columnsKey: String = ""

    fun setViewportWidth(width: Int): Boolean {
        val clamped = width.coerceAtLeast(1)
        if (clamped == viewportWidthPx) return false
        viewportWidthPx = clamped
        scrollX = scrollX.coerceIn(0f, maxScrollX())
        return true
    }

    fun scrollBy(dx: Float): Boolean {
        val next = (scrollX - dx).coerceIn(0f, maxScrollX())
        if (next == scrollX) return false
        scrollX = next
        return true
    }

    fun maxScrollX(): Float = (tableWidthPx - viewportWidthPx).coerceAtLeast(0).toFloat()

    fun ensureColumns(paint: TextPaint) {
        val maxCells = rows.maxOfOrNull { it.cells.size } ?: 0
        if (maxCells == 0) return
        val key = "${viewportWidthPx}:${paint.textSize}:${paint.textScaleX}:$maxCells"
        if (key == columnsKey && columnWidths.size == maxCells) return
        columnsKey = key
        val padding = style.cellPaddingPx
        val desired = FloatArray(maxCells) { style.minColumnWidthPx }
        rows.forEach { row ->
            val measurePaint = TextPaint(paint).apply {
                isFakeBoldText = row.isHeader
            }
            row.cells.forEachIndexed { index, cell ->
                if (index >= maxCells) return@forEachIndexed
                val contentWidth = Layout.getDesiredWidth(cell.text, measurePaint)
                val wanted = ceil(contentWidth + padding * 2f + 1f)
                    .coerceAtLeast(style.minColumnWidthPx)
                    .coerceAtMost(style.maxColumnWidthPx)
                if (wanted > desired[index]) desired[index] = wanted
            }
        }
        val widths = IntArray(maxCells) { desired[it].toInt().coerceAtLeast(1) }
        var total = widths.sum()
        if (total < viewportWidthPx) {
            val extra = viewportWidthPx - total
            var remaining = extra
            for (i in widths.indices) {
                val add = if (total > 0) extra * widths[i] / total else 0
                widths[i] += add
                remaining -= add
            }
            widths[0] += remaining
            total = viewportWidthPx
        }
        columnWidths = widths
        tableWidthPx = total
        scrollX = scrollX.coerceIn(0f, maxScrollX())
    }

    fun columnWidths(): IntArray = columnWidths
}

internal class ScrollableTableRowSpan(
    val state: ScrollableTableState,
    val cells: List<TableCellData>,
    val isHeader: Boolean,
    val isOdd: Boolean,
    val rowIndex: Int,
) : ReplacementSpan() {
    private var layouts: List<Layout> = emptyList()
    private var rowHeight: Int = 0
    private var cacheKey: String = ""

    override fun getSize(
        paint: Paint,
        text: CharSequence,
        start: Int,
        end: Int,
        fm: Paint.FontMetricsInt?,
    ): Int {
        val textPaint = toTextPaint(paint)
        ensureLayouts(textPaint)
        if (fm != null) {
            fm.ascent = -rowHeight
            fm.top = fm.ascent
            fm.descent = 0
            fm.bottom = 0
        }
        return state.viewportWidthPx
    }

    override fun draw(
        canvas: Canvas,
        text: CharSequence,
        start: Int,
        end: Int,
        x: Float,
        top: Int,
        y: Int,
        bottom: Int,
        paint: Paint,
    ) {
        val textPaint = toTextPaint(paint)
        ensureLayouts(textPaint)
        val style = state.style
        val viewportWidth = state.viewportWidthPx
        val tableWidth = state.tableWidthPx
        val offset = state.scrollX
        val totalHeight = (bottom - top).coerceAtLeast(rowHeight)
        canvas.withClip(
            RectF(x, top.toFloat(), x + viewportWidth, (top + totalHeight).toFloat()),
        ) {
        withTranslation(x - offset, top.toFloat()) {

        val background = when {
            isHeader -> style.headerBackgroundColor
            isOdd -> style.oddRowBackgroundColor
            else -> style.evenRowBackgroundColor
        }
        if (background != 0) {
            canvas.drawRect(0f, 0f, tableWidth.toFloat(), totalHeight.toFloat(), rowPaint(background))
        }

        val borderPaint = rowPaint(style.borderColor)
        val border = style.borderWidthPx.coerceAtLeast(1)
        canvas.drawRect(0f, 0f, tableWidth.toFloat(), border.toFloat(), borderPaint)
        if (rowIndex == state.rowCount - 1) {
            canvas.drawRect(
                0f,
                (totalHeight - border).toFloat(),
                tableWidth.toFloat(),
                totalHeight.toFloat(),
                borderPaint,
            )
        }
        canvas.drawRect(0f, 0f, border.toFloat(), totalHeight.toFloat(), borderPaint)
        canvas.drawRect(
            (tableWidth - border).toFloat(),
            0f,
            tableWidth.toFloat(),
            totalHeight.toFloat(),
            borderPaint,
        )
        var cursor = 0
        val widths = state.columnWidths()
        widths.forEachIndexed { index, width ->
            cursor += width
            if (index < widths.lastIndex) {
                canvas.drawRect(
                    (cursor - border / 2f).coerceAtLeast(0f),
                    0f,
                    (cursor + border * 0.5f).coerceAtLeast(0f),
                    totalHeight.toFloat(),
                    borderPaint,
                )
            }
        }
        if (widths.size == cells.size) {
            cursor = 0
            widths.forEachIndexed { index, width ->
                val layout = layouts.getOrNull(index)
                if (layout != null) {
                    canvas.withTranslation(cursor + style.cellPaddingPx, style.cellPaddingPx) {
                        layout.draw(this)
                    }
                }
                cursor += width
            }
        }
        }
        }

        if ((rowIndex == 0 || rowIndex == state.rowCount - 1) && tableWidth > viewportWidth) {
            drawScrollbar(canvas, x, top, totalHeight, viewportWidth)
        }
    }

    private fun drawScrollbar(
        canvas: Canvas,
        x: Float,
        top: Int,
        rowHeight: Int,
        viewportWidth: Int,
    ) {
        val style = state.style
        val barHeight = style.scrollbarHeightPx.coerceAtLeast(1f)
        val margin = style.cellPaddingPx
        val trackLeft = x + margin
        val trackRight = x + viewportWidth - margin
        val trackWidth = (trackRight - trackLeft).coerceAtLeast(1f)
        val trackTop = top + rowHeight - barHeight - margin / 2f
        val radius = barHeight / 2f
        val rect = RectF(trackLeft, trackTop, trackRight, trackTop + barHeight)
        canvas.drawRoundRect(rect, radius, radius, rowPaint(style.scrollbarTrackColor))
        val ratio = viewportWidth.toFloat() / state.tableWidthPx.toFloat()
        val thumbWidth = (trackWidth * ratio).coerceIn(barHeight * 4f, trackWidth)
        val maxScroll = state.maxScrollX()
        val progress = if (maxScroll > 0f) state.scrollX / maxScroll else 0f
        val thumbLeft = trackLeft + (trackWidth - thumbWidth) * progress
        rect.set(thumbLeft, trackTop, thumbLeft + thumbWidth, trackTop + barHeight)
        canvas.drawRoundRect(rect, radius, radius, rowPaint(style.scrollbarColor))
    }

    private fun ensureLayouts(paint: TextPaint) {
        state.ensureColumns(paint)
        val key = "${state.viewportWidthPx}:${state.tableWidthPx}:${paint.textSize}:${paint.textScaleX}:${state.style.textColor}:${state.columnWidths().contentHashCode()}"
        if (key == cacheKey && layouts.isNotEmpty()) return
        cacheKey = key
        val widths = state.columnWidths()
        val style = state.style
        val cellPaint = TextPaint(paint).apply {
            color = style.textColor
            isFakeBoldText = isHeader
        }
        val newLayouts = ArrayList<Layout>(widths.size)
        var maxHeight = 0
        widths.forEachIndexed { index, width ->
            val cell = cells.getOrNull(index)
            val text = cell?.text ?: SpannableString("")
            val contentWidth = (width - style.cellPaddingPx * 2f).toInt().coerceAtLeast(1)
            val alignment = cell?.alignment ?: Layout.Alignment.ALIGN_NORMAL
            val layout = StaticLayout.Builder
                .obtain(text, 0, text.length, cellPaint, contentWidth)
                .setAlignment(alignment)
                .setIncludePad(false)
                .build()
            if (layout.height > maxHeight) maxHeight = layout.height
            newLayouts += layout
        }
        layouts = newLayouts
        rowHeight = maxHeight + (style.cellPaddingPx * 2f).toInt().coerceAtLeast(1)
    }

    fun clickLink(view: TextView, tableX: Float, rowY: Float): Boolean {
        val widths = state.columnWidths()
        if (widths.isEmpty()) return false
        var cursor = 0
        val style = state.style
        for (index in widths.indices) {
            val width = widths[index]
            val cellLeft = cursor.toFloat()
            val cellRight = cellLeft + width
            if (tableX >= cellLeft && tableX <= cellRight) {
                val layout = layouts.getOrNull(index) ?: return false
                val localX = tableX - cellLeft - style.cellPaddingPx
                val localY = rowY - style.cellPaddingPx
                if (localY < 0f || localY > layout.height) return false
                val line = layout.getLineForVertical(localY.toInt().coerceAtLeast(0))
                val offset = layout.getOffsetForHorizontal(line, localX.coerceAtLeast(0f))
                val content = cells.getOrNull(index)?.text as? Spanned ?: return false
                val start = offset.coerceIn(0, (content.length - 1).coerceAtLeast(0))
                val end = (start + 1).coerceAtMost(content.length)
                val clickable = content.getSpans(start, end, ClickableSpan::class.java)
                    .firstOrNull()
                if (clickable != null) {
                    clickable.onClick(view)
                    return true
                }
                return false
            }
            cursor += width
        }
        return false
    }

    private fun toTextPaint(paint: Paint): TextPaint =
        if (paint is TextPaint) TextPaint(paint) else TextPaint(paint)

    private fun rowPaint(color: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = color
    }
}

/**
 * Returns the table row span under a touch point in the TextView.
 */
internal fun findMarkdownTableAt(view: TextView, x: Float, y: Float): ScrollableTableRowSpan? {
    val layout = view.layout ?: return null
    val text = view.text as? Spanned ?: return null
    if (text.isEmpty()) return null
    val adjustedY = y - view.totalPaddingTop
    if (adjustedY < 0f) return null
    val line = layout.getLineForVertical(adjustedY.toInt())
    if (line < 0 || line >= layout.lineCount) return null
    val lineStart = layout.getLineStart(line).coerceIn(0, text.length - 1)
    val lineEnd = layout.getLineEnd(line).coerceIn(lineStart + 1, text.length)
    val spans = text.getSpans(lineStart, lineEnd, ScrollableTableRowSpan::class.java)
    val span = spans.firstOrNull { candidate ->
        val start = text.getSpanStart(candidate)
        val end = text.getSpanEnd(candidate)
        lineStart >= start && lineStart < end
    } ?: return null
    val rowLine = layout.getLineForOffset(text.getSpanStart(span))
    val rowTop = layout.getLineTop(rowLine)
    return span.takeIf { adjustedY >= rowTop && adjustedY <= layout.getLineBottom(rowLine) }
}

internal fun tableRowTop(view: TextView, span: ScrollableTableRowSpan): Int {
    val layout = view.layout ?: return 0
    val text = view.text as? Spanned ?: return 0
    val offset = text.getSpanStart(span).coerceAtLeast(0)
    val line = layout.getLineForOffset(offset)
    return layout.getLineTop(line) + view.totalPaddingTop
}
