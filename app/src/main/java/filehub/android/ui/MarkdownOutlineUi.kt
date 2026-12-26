package filehub.android.ui

import android.text.Spanned
import android.widget.ScrollView
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import filehub.android.R
import filehub.android.core.model.MarkdownHeading
import io.noties.markwon.core.spans.HeadingSpan

internal class MarkdownOutlineState {
    var activeIndex by mutableIntStateOf(0)
}

internal class MarkdownOutlineController {
    private var scrollView: ScrollView? = null
    private var textView: MarkdownTextView? = null
    private var headingStarts: List<Int> = emptyList()
    private var lastActive = -1
    var onActiveHeading: ((Int) -> Unit)? = null

    fun attach(scroll: ScrollView, view: MarkdownTextView, starts: List<Int>) {
        val changed = starts != headingStarts
        scrollView = scroll
        textView = view
        headingStarts = starts
        if (changed) lastActive = -1
        scroll.setOnScrollChangeListener { _, _, scrollY, _, _ -> report(scrollY) }
        report(scroll.scrollY)
    }

    fun jumpTo(index: Int) {
        val view = textView ?: return
        val scroll = scrollView ?: return
        val offset = headingStarts.getOrNull(index) ?: return
        val layout = view.layout ?: run {
            view.post { jumpTo(index) }
            return
        }
        val line = layout.getLineForOffset(offset.coerceIn(0, view.text.length))
        val y = view.totalPaddingTop + layout.getLineTop(line)
        scroll.smoothScrollTo(0, y.coerceAtLeast(0))
    }

    private fun report(scrollY: Int) {
        if (headingStarts.isEmpty()) return
        val view = textView ?: return
        val layout = view.layout ?: return
        val threshold = view.resources.displayMetrics.density * 24f
        var active = 0
        for (index in headingStarts.indices) {
            val offset = headingStarts[index].coerceIn(0, view.text.length)
            val line = layout.getLineForOffset(offset)
            val y = view.totalPaddingTop + layout.getLineTop(line)
            if (scrollY + threshold >= y) active = index else break
        }
        if (active != lastActive) {
            lastActive = active
            onActiveHeading?.invoke(active)
        }
    }
}

internal fun renderedHeadingStarts(view: MarkdownTextView): List<Int> {
    val sp = view.text as? Spanned ?: return emptyList()
    val spans = sp.getSpans(0, sp.length, HeadingSpan::class.java)
    return spans.map { sp.getSpanStart(it) }
        .filter { it >= 0 }
        .sorted()
}

@Composable
internal fun MarkdownOutlinePane(
    outline: List<MarkdownHeading>,
    state: MarkdownOutlineState,
    onJump: (Int) -> Unit,
    modifier: Modifier = Modifier,
    width: Dp? = null,
) {
    val listState = rememberLazyListState()
    val active = if (outline.isEmpty()) 0 else state.activeIndex.coerceIn(0, outline.lastIndex)
    LaunchedEffect(active, outline.size) {
        if (outline.isNotEmpty() &&
            listState.layoutInfo.visibleItemsInfo.none { it.index == active }
        ) {
            listState.animateScrollToItem(active)
        }
    }
    Column(
        modifier = if (width != null) modifier.width(width) else modifier,
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxWidth(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 4.dp,
                end = 4.dp,
                top = 8.dp,
                bottom = 8.dp,
            ),
        ) {
            itemsIndexed(outline) { index, heading ->
                val selected = index == active
                val indent = (8 + (heading.level - 1).coerceIn(0, 5) * 10).dp
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(
                            if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                        )
                        .clickable { onJump(index) }
                        .padding(start = indent, end = 8.dp, top = 2.dp, bottom = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = heading.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = if (selected) {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
