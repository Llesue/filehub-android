package filehub.android.core.model

/**
 * Mirrors `web/src/lib/markdown.ts::toggleMarkdownTaskItem`.
 *
 * Toggles the `[ ]` / `[x]` marker of the [index]-th task list item in source
 * order. Task-like lines inside fenced code blocks are skipped and CRLF line
 * endings are preserved.
 */
internal fun toggleMarkdownTaskItem(source: String, index: Int): String? {
    if (index < 0) return null
    val lines = source.split('\n').toMutableList()
    var count = 0
    var fence: Char? = null
    for (lineIndex in lines.indices) {
        val rawLine = lines[lineIndex]
        val hasCr = rawLine.endsWith('\r')
        val line = if (hasCr) rawLine.dropLast(1) else rawLine
        val fenceMatch = FENCE.find(line)
        if (fenceMatch != null) {
            val marker = fenceMatch.groupValues[1].first()
            if (fence == null) {
                fence = marker
            } else if (fence == marker) {
                fence = null
            }
            continue
        }
        if (fence != null) continue
        val match = TASK_ITEM.matchEntire(line) ?: continue
        if (count == index) {
            val next = if (match.groupValues[2] == " ") "x" else " "
            val suffix = if (hasCr) "\r" else ""
            lines[lineIndex] = buildString {
                append(match.groupValues[1])
                append(next)
                append(match.groupValues[3])
                append(match.groupValues[4])
                append(suffix)
            }
            return lines.joinToString("\n")
        }
        count += 1
    }
    return null
}

private val FENCE = Regex("^ {0,3}(`{3,}|~{3,})")
private val TASK_ITEM = Regex("^((?:[ \\t]*>[ \\t]?)*[ \\t]*(?:[-+*]|\\d+[.)])[ \\t]+\\[)([ xX])(\\])(.*)$")
