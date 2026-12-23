package filehub.android.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.Spanned
import android.text.style.BackgroundColorSpan
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StrikethroughSpan
import android.text.style.StyleSpan
import android.text.style.SubscriptSpan
import android.text.style.SuperscriptSpan
import android.text.style.UnderlineSpan
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.HapticFeedbackConstants
import android.widget.TextView
import androidx.appcompat.widget.AppCompatTextView
import kotlin.math.abs
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.MarkwonConfiguration
import io.noties.markwon.MarkwonSpansFactory
import io.noties.markwon.MarkwonVisitor
import io.noties.markwon.Prop
import io.noties.markwon.RenderProps
import io.noties.markwon.SpanFactory
import io.noties.markwon.SpannableBuilder
import io.noties.markwon.core.spans.CodeBlockSpan
import io.noties.markwon.utils.LeadingMarginUtils
import io.noties.markwon.utils.ParserUtils
import org.commonmark.node.AbstractVisitor
import org.commonmark.node.BlockQuote
import org.commonmark.node.CustomBlock
import org.commonmark.node.CustomNode
import org.commonmark.node.ListItem
import org.commonmark.node.Node
import org.commonmark.node.Paragraph
import org.commonmark.node.SoftLineBreak
import org.commonmark.node.Text as MdText
import org.commonmark.parser.Parser
import org.commonmark.parser.PostProcessor
import org.commonmark.parser.delimiter.DelimiterProcessor
import org.commonmark.parser.delimiter.DelimiterRun

internal data class MarkdownStyle(
    val primaryColor: Int,
    val onPrimaryColor: Int,
    val onSurfaceVariantColor: Int,
    val errorColor: Int,
    val highlightColor: Int,
    val insertColor: Int,
    val taskBoxSizePx: Float,
    val taskLeadingMarginPx: Float,
    val taskStrokePx: Float,
    val taskRadiusPx: Float,
)

private val TASK_INDEX: Prop<Int> = Prop.of("filehub-task-index")
private val TASK_DONE: Prop<Boolean> = Prop.of("filehub-task-done")

private class MarkdownTaskItem(val done: Boolean, val index: Int) : CustomBlock()

private class HighlightNode : CustomNode()
private class InsertNode : CustomNode()
private class SuperscriptNode : CustomNode()
private class SubscriptNode : CustomNode()
private class StrikeNode : CustomNode()

private enum class CalloutKind(val label: String) {
    NOTE("NOTE"),
    TIP("TIP"),
    IMPORTANT("IMPORTANT"),
    WARNING("WARNING"),
    CAUTION("CAUTION"),
    DANGER("DANGER");

    companion object {
        fun from(value: String): CalloutKind? = entries.firstOrNull {
            it.name.equals(value, ignoreCase = true)
        }
    }
}

private class CalloutTitleNode(val kind: CalloutKind, val text: String) : CustomNode()

internal class MarkdownEnhancementsPlugin(
    private val style: MarkdownStyle,
) : AbstractMarkwonPlugin() {

    override fun configureParser(builder: Parser.Builder) {
        builder.postProcessor(TaskListPostProcessor())
        builder.postProcessor(CalloutPostProcessor())
        builder.customDelimiterProcessor(
            InlineDelimiterProcessor(
                character = '=',
                minLength = 2,
                createNode = { HighlightNode() },
            ),
        )
        builder.customDelimiterProcessor(
            InlineDelimiterProcessor(
                character = '+',
                minLength = 2,
                createNode = { InsertNode() },
            ),
        )
        builder.customDelimiterProcessor(
            InlineDelimiterProcessor(
                character = '^',
                minLength = 1,
                createNode = { SuperscriptNode() },
            ),
        )
        builder.customDelimiterProcessor(TildeDelimiterProcessor())
    }

    override fun configureSpansFactory(builder: MarkwonSpansFactory.Builder) {
        builder.setFactory(
            MarkdownTaskItem::class.java,
            SpanFactory { _, props: RenderProps ->
                MarkdownTaskSpan(
                    index = TASK_INDEX.require(props),
                    done = TASK_DONE.require(props),
                    markdownStyle = style,
                )
            },
        )
        builder.setFactory(
            HighlightNode::class.java,
            SpanFactory { _, _ -> BackgroundColorSpan(style.highlightColor) },
        )
        builder.setFactory(
            InsertNode::class.java,
            SpanFactory { _, _ ->
                arrayOf<Any>(
                    UnderlineSpan(),
                    ForegroundColorSpan(style.insertColor),
                )
            },
        )
        builder.setFactory(
            SuperscriptNode::class.java,
            SpanFactory { _, _ -> SuperscriptSpan() },
        )
        builder.setFactory(
            SubscriptNode::class.java,
            SpanFactory { _, _ -> SubscriptSpan() },
        )
        builder.setFactory(
            StrikeNode::class.java,
            SpanFactory { _, _ -> StrikethroughSpan() },
        )
    }

    override fun configureVisitor(builder: MarkwonVisitor.Builder) {
        builder.on(MarkdownTaskItem::class.java) { visitor, node ->
            val start = visitor.length()
            visitor.visitChildren(node)
            TASK_INDEX.set(visitor.renderProps(), node.index)
            TASK_DONE.set(visitor.renderProps(), node.done)
            visitor.setSpansForNode(node, start)
            if (visitor.hasNext(node)) visitor.ensureNewLine()
        }
        builder.on(HighlightNode::class.java) { visitor, node -> visitInline(visitor, node) }
        builder.on(InsertNode::class.java) { visitor, node -> visitInline(visitor, node) }
        builder.on(SuperscriptNode::class.java) { visitor, node -> visitInline(visitor, node) }
        builder.on(SubscriptNode::class.java) { visitor, node -> visitInline(visitor, node) }
        builder.on(StrikeNode::class.java) { visitor, node -> visitInline(visitor, node) }
        builder.on(CalloutTitleNode::class.java) { visitor, node ->
            val start = visitor.length()
            visitor.builder().append(node.text)
            val end = visitor.length()
            val color = when (node.kind) {
                CalloutKind.WARNING,
                CalloutKind.CAUTION,
                CalloutKind.DANGER,
                -> style.errorColor
                else -> style.primaryColor
            }
            SpannableBuilder.setSpans(
                visitor.builder(),
                StyleSpan(Typeface.BOLD),
                start,
                end,
            )
            SpannableBuilder.setSpans(
                visitor.builder(),
                ForegroundColorSpan(color),
                start,
                end,
            )
            SpannableBuilder.setSpans(
                visitor.builder(),
                RelativeSizeSpan(0.92f),
                start,
                end,
            )
        }
    }

    private fun visitInline(visitor: MarkwonVisitor, node: CustomNode) {
        val start = visitor.length()
        visitor.visitChildren(node)
        visitor.setSpansForNodeOptional(node, start)
    }
}

private class TaskListPostProcessor : PostProcessor {
    override fun process(node: Node): Node {
        node.accept(
            object : AbstractVisitor() {
                private var count = 0

                override fun visit(listItem: ListItem) {
                    val paragraph = listItem.firstChild as? Paragraph
                    val text = paragraph?.firstChild as? MdText
                    val match = if (text != null) TASK_ITEM.matchEntire(text.literal) else null
                    if (match != null && paragraph != null && text != null) {
                        val done = match.groupValues[1].equals("x", ignoreCase = true)
                        val item = MarkdownTaskItem(done = done, index = count)
                        count += 1
                        val body = Paragraph()
                        val rest = match.groupValues[2]
                        if (rest.isNotEmpty()) body.appendChild(MdText(rest))
                        ParserUtils.moveChildren(text, body)
                        item.appendChild(body)
                        ParserUtils.moveChildren(paragraph, item)
                        listItem.insertBefore(item)
                        listItem.unlink()
                        visitChildren(item)
                    } else {
                        visitChildren(listItem)
                    }
                }
            },
        )
        return node
    }
}

private class CalloutPostProcessor : PostProcessor {
    override fun process(node: Node): Node {
        node.accept(
            object : AbstractVisitor() {
                override fun visit(blockQuote: BlockQuote) {
                    convert(blockQuote)
                    visitChildren(blockQuote)
                }
            },
        )
        return node
    }

    private fun convert(blockQuote: BlockQuote) {
        val paragraph = blockQuote.firstChild as? Paragraph ?: return
        val first = paragraph.firstChild as? MdText ?: return
        val match = CALLOUT.matchEntire(first.literal) ?: return
        val kind = CalloutKind.from(match.groupValues[1]) ?: return
        val title = match.groupValues[2].trim()
        val label = if (title.isEmpty()) kind.label else "${kind.label}  $title"
        val titleNode = CalloutTitleNode(kind, label)
        val next = first.next
        first.insertBefore(titleNode)
        first.unlink()
        if (next is SoftLineBreak) {
            next.unlink()
        }
        if (titleNode.next != null) {
            titleNode.insertAfter(org.commonmark.node.HardLineBreak())
        }
    }
}

private class InlineDelimiterProcessor(
    private val character: Char,
    private val minLength: Int,
    private val createNode: () -> CustomNode,
) : DelimiterProcessor {
    override fun getOpeningCharacter(): Char = character
    override fun getClosingCharacter(): Char = character
    override fun getMinLength(): Int = minLength

    override fun getDelimiterUse(opening: DelimiterRun, closing: DelimiterRun): Int {
        if (opening.length() < minLength || closing.length() < minLength) return 0
        return minLength
    }

    override fun process(openingText: MdText, closingText: MdText, delimiterUse: Int) {
        val node = createNode()
        var current = openingText.next
        while (current != null && current !== closingText) {
            val next = current.next
            node.appendChild(current)
            current = next
        }
        openingText.insertAfter(node)
    }
}

private class TildeDelimiterProcessor : DelimiterProcessor {
    override fun getOpeningCharacter(): Char = '~'
    override fun getClosingCharacter(): Char = '~'
    override fun getMinLength(): Int = 1

    override fun getDelimiterUse(opening: DelimiterRun, closing: DelimiterRun): Int {
        if (opening.length() >= 2 && closing.length() >= 2) return 2
        if (opening.length() == 1 && closing.length() == 1) return 1
        return 0
    }

    override fun process(openingText: MdText, closingText: MdText, delimiterUse: Int) {
        val node: CustomNode = if (delimiterUse == 2) StrikeNode() else SubscriptNode()
        var current = openingText.next
        while (current != null && current !== closingText) {
            val next = current.next
            node.appendChild(current)
            current = next
        }
        openingText.insertAfter(node)
    }
}

internal class MarkdownTaskSpan(
    val index: Int,
    val done: Boolean,
    private val markdownStyle: MarkdownStyle,
) : android.text.style.LeadingMarginSpan {
    private val boxFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = markdownStyle.primaryColor
    }
    private val boxStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = markdownStyle.taskStrokePx
        color = markdownStyle.onSurfaceVariantColor
    }
    private val checkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = markdownStyle.taskStrokePx
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        color = markdownStyle.onPrimaryColor
    }
    private val rect = RectF()
    private val path = Path()

    override fun getLeadingMargin(first: Boolean): Int =
        markdownStyle.taskLeadingMarginPx.toInt()

    override fun drawLeadingMargin(
        canvas: Canvas,
        paint: Paint,
        x: Int,
        dir: Int,
        top: Int,
        baseline: Int,
        bottom: Int,
        text: CharSequence,
        start: Int,
        end: Int,
        first: Boolean,
        layout: Layout,
    ) {
        if (!first || !LeadingMarginUtils.selfStart(start, text, this)) return
        val box = markdownStyle.taskBoxSizePx
        val leading = markdownStyle.taskLeadingMarginPx
        val boxLeft = if (dir > 0) {
            x + (leading - box) / 2f
        } else {
            x - (leading - box) / 2f - box
        }
        val boxTop = (top + bottom - box) / 2f
        rect.set(boxLeft, boxTop, boxLeft + box, boxTop + box)
        if (done) {
            canvas.drawRoundRect(rect, markdownStyle.taskRadiusPx, markdownStyle.taskRadiusPx, boxFillPaint)
            val left = rect.left
            val topY = rect.top
            path.reset()
            path.moveTo(left + box * 0.25f, topY + box * 0.53f)
            path.lineTo(left + box * 0.43f, topY + box * 0.71f)
            path.lineTo(left + box * 0.77f, topY + box * 0.31f)
            canvas.drawPath(path, checkPaint)
        } else {
            canvas.drawRoundRect(rect, markdownStyle.taskRadiusPx, markdownStyle.taskRadiusPx, boxStrokePaint)
        }
    }
}

private val TASK_ITEM = Regex("^\\[([xX\\s])]\\s*(.*)$")
private val CALLOUT = Regex(
    "^\\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION|DANGER)][ \\t]*(.*)$",
    RegexOption.IGNORE_CASE,
)

/**
 * Returns the task checkbox under a touch point, if any. The hit area covers
 * the leading margin plus a small horizontal expansion so the 20dp box is not
 * a tiny touch target.
 */
internal fun findMarkdownTaskAt(view: TextView, x: Float, y: Float): MarkdownTaskSpan? {
    val layout = view.layout ?: return null
    val text = view.text as? Spanned ?: return null
    if (text.isEmpty()) return null
    val adjustedX = x - view.totalPaddingLeft
    val adjustedY = y - view.totalPaddingTop
    if (adjustedX < 0f || adjustedY < 0f) return null
    val line = layout.getLineForVertical(adjustedY.toInt())
    if (line < 0 || line >= layout.lineCount) return null
    val lineStart = layout.getLineStart(line)
    val lineEnd = layout.getLineEnd(line)
    val spans = text.getSpans(lineStart, lineEnd, MarkdownTaskSpan::class.java)
    val span = spans.firstOrNull { candidate ->
        lineStart >= text.getSpanStart(candidate) && lineStart < text.getSpanEnd(candidate)
    } ?: return null
    val density = view.resources.displayMetrics.density
    val hitRight = span.leadingMarginPx() + 12f * density
    if (adjustedX > hitRight) return null
    val lineTop = layout.getLineTop(line).toFloat()
    val lineBottom = layout.getLineBottom(line).toFloat()
    if (adjustedY < lineTop - 4f * density || adjustedY > lineBottom + 4f * density) return null
    return span
}

/** Returns the source text of the code block at a touch point, if any. */
internal fun findMarkdownCodeBlockAt(view: TextView, x: Float, y: Float): String? {
    val layout = view.layout ?: return null
    val text = view.text as? Spanned ?: return null
    if (text.isEmpty()) return null
    val adjustedX = x - view.totalPaddingLeft
    val adjustedY = y - view.totalPaddingTop
    if (adjustedY < 0f) return null
    val line = layout.getLineForVertical(adjustedY.toInt())
    if (line < 0 || line >= layout.lineCount) return null
    val offset = layout.getOffsetForHorizontal(line, adjustedX.coerceAtLeast(0f))
        .coerceIn(0, text.length - 1)
    val spans = text.getSpans(
        offset,
        (offset + 1).coerceAtMost(text.length),
        CodeBlockSpan::class.java,
    )
    val span = spans.firstOrNull() ?: return null
    val start = text.getSpanStart(span)
    val end = text.getSpanEnd(span)
    if (start < 0 || end <= start) return null
    return text.subSequence(start, end).toString().trimEnd('\n')
}

private fun MarkdownTaskSpan.leadingMarginPx(): Float =
    getLeadingMargin(true).toFloat()

/**
 * TextView that turns taps on Markdown task boxes into toggles and long presses
 * on fenced code blocks into copy actions, while keeping Markwon's link clicks.
 */
internal class MarkdownTextView(context: Context) : AppCompatTextView(context) {
    var onTaskToggle: ((MarkdownTaskSpan) -> Unit)? = null
    var onCodeCopy: ((String) -> Unit)? = null

    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var downTask: MarkdownTaskSpan? = null
    private var downTable: ScrollableTableRowSpan? = null
    private var downCode: String? = null
    private var longPressed = false

    private var tableDragMode = TableDragMode.NONE
    private var lastTableX = 0f

    private enum class TableDragMode { NONE, HORIZONTAL, VERTICAL }

    private val longPressRunnable = Runnable {
        val code = downCode ?: return@Runnable
        longPressed = true
        performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
        onCodeCopy?.invoke(code)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        refreshTableWidths(w)
    }

    fun refreshTableWidths(width: Int = this.width) {
        if (width <= 0) return
        val sp = text as? Spanned ?: return
        val spans = sp.getSpans(0, sp.length, ScrollableTableRowSpan::class.java)
        if (spans.isEmpty()) return
        val available = (width - totalPaddingLeft - totalPaddingRight).coerceAtLeast(1)
        val seen = mutableSetOf<ScrollableTableState>()
        var changed = false
        spans.forEach { span ->
            if (seen.add(span.state) && span.state.setViewportWidth(available)) {
                changed = true
            }
        }
        if (changed) {
            post {
                requestLayout()
                invalidate()
            }
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = event.x
                downY = event.y
                longPressed = false
                tableDragMode = TableDragMode.NONE
                removeCallbacks(longPressRunnable)
                val task = findMarkdownTaskAt(this, event.x, event.y)
                downTask = task
                downTable = null
                downCode = null
                if (task != null) {
                    return true
                }
                val table = findMarkdownTableAt(this, event.x, event.y)
                downTable = table
                val code = if (table == null) {
                    findMarkdownCodeBlockAt(this, event.x, event.y)
                } else {
                    null
                }
                downCode = code
                if (code != null) {
                    postDelayed(longPressRunnable, ViewConfiguration.getLongPressTimeout().toLong())
                }
                val superHandled = super.onTouchEvent(event)
                return if (table != null) true else superHandled
            }
            MotionEvent.ACTION_MOVE -> {
                val task = downTask
                if (task != null) {
                    if (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop) {
                        downTask = null
                    } else {
                        return true
                    }
                }
                val table = downTable
                if (table != null) {
                    when (tableDragMode) {
                        TableDragMode.NONE -> {
                            val dx = event.x - downX
                            val dy = event.y - downY
                            if (abs(dx) > touchSlop || abs(dy) > touchSlop) {
                                downCode = null
                                removeCallbacks(longPressRunnable)
                                if (abs(dx) > abs(dy)) {
                                    tableDragMode = TableDragMode.HORIZONTAL
                                    parent?.requestDisallowInterceptTouchEvent(true)
                                    cancelSuperTouch(event)
                                    lastTableX = event.x
                                    if (table.state.scrollBy(dx)) invalidate()
                                } else {
                                    tableDragMode = TableDragMode.VERTICAL
                                        downTable = null
                                    return super.onTouchEvent(event)
                                }
                            }
                            return true
                        }
                        TableDragMode.HORIZONTAL -> {
                            val dx = event.x - lastTableX
                            lastTableX = event.x
                            if (table.state.scrollBy(dx)) invalidate()
                            return true
                        }
                        TableDragMode.VERTICAL -> return super.onTouchEvent(event)
                    }
                }
                if (abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop) {
                    downCode = null
                    removeCallbacks(longPressRunnable)
                }
                return super.onTouchEvent(event)
            }
            MotionEvent.ACTION_UP -> {
                removeCallbacks(longPressRunnable)
                val task = downTask
                downTask = null
                val moved = abs(event.x - downX) > touchSlop || abs(event.y - downY) > touchSlop
                if (task != null) {
                    if (!moved) {
                        performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                        performClick()
                        onTaskToggle?.invoke(task)
                    }
                    return true
                }
                val table = downTable
                val dragMode = tableDragMode
                downTable = null
                tableDragMode = TableDragMode.NONE
                if (dragMode == TableDragMode.HORIZONTAL) {
                    return true
                }
                if (table != null && !moved) {
                    val rowTop = tableRowTop(this, table)
                    val tableX = event.x - totalPaddingLeft + table.state.scrollX
                    if (table.clickLink(this, tableX, event.y - rowTop)) {
                        return true
                    }
                }
                if (longPressed) {
                    longPressed = false
                    downCode = null
                    return true
                }
                downCode = null
                return super.onTouchEvent(event)
            }
            MotionEvent.ACTION_CANCEL -> {
                removeCallbacks(longPressRunnable)
                downTask = null
                downTable = null
                downCode = null
                longPressed = false
                tableDragMode = TableDragMode.NONE
                return super.onTouchEvent(event)
            }
        }
        return super.onTouchEvent(event)
    }

    private fun cancelSuperTouch(event: MotionEvent) {
        val cancel = MotionEvent.obtain(event)
        cancel.action = MotionEvent.ACTION_CANCEL
        super.onTouchEvent(cancel)
        cancel.recycle()
    }
}
