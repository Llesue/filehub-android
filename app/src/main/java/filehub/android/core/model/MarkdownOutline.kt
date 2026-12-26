package filehub.android.core.model

data class MarkdownHeading(
    val level: Int,
    val text: String,
    val offset: Int,
    val line: Int,
)

/**
 * Extracts headings in source order, skipping fenced code blocks. Supports ATX
 * (including blockquotes) and setext headings, mirroring CommonMark/Markwon.
 */
internal fun extractMarkdownOutline(source: String): List<MarkdownHeading> {
    val headings = mutableListOf<MarkdownHeading>()
    var fence: Char? = null
    var offset = 0
    var pending: Triple<String, Int, Int>? = null
    source.split('\n').forEachIndexed { lineIndex, rawLine ->
        val lineStart = offset
        offset += rawLine.length + 1
        val raw = if (rawLine.endsWith('\r')) rawLine.dropLast(1) else rawLine
        val line = raw.replace(BLOCKQUOTE_PREFIX, "")
        val fenceMatch = FENCE.find(line)
        if (fenceMatch != null) {
            pending = null
            val marker = fenceMatch.groupValues[1].first()
            if (fence == null) {
                fence = marker
            } else if (fence == marker) {
                fence = null
            }
            return@forEachIndexed
        }
        if (fence != null) return@forEachIndexed
        val atx = HEADING.matchEntire(line)
        if (atx != null) {
            pending = null
            val level = atx.groupValues[1].length
            val rawText = atx.groupValues[2].replace(TRAILING_HASHES, "").trim()
            val text = stripInlineMarkdown(rawText)
            if (text.isNotEmpty()) {
                headings += MarkdownHeading(level, text, lineStart, lineIndex)
            }
            return@forEachIndexed
        }
        val setext = SETEXT_UNDERLINE.matchEntire(line)
        if (setext != null) {
            val previous = pending
            pending = null
            if (previous != null) {
                val (rawText, prevStart, prevLine) = previous
                val text = stripInlineMarkdown(rawText.trim())
                if (text.isNotEmpty()) {
                    headings += MarkdownHeading(
                        level = if (setext.groupValues[1].first() == '=') 1 else 2,
                        text = text,
                        offset = prevStart,
                        line = prevLine,
                    )
                }
            }
            return@forEachIndexed
        }
        val trimmed = line.trim()
        pending = if (
            trimmed.isEmpty() ||
            trimmed.startsWith("- ") || trimmed.startsWith("* ") || trimmed.startsWith("+ ") ||
            trimmed[0].isDigit() && trimmed.contains(". ")
        ) {
            null
        } else {
            Triple(line, lineStart, lineIndex)
        }
    }
    return headings
}

private fun stripInlineMarkdown(value: String): String {
    var text = value
    text = IMAGE.replace(text) { it.groupValues[1] }
    text = LINK.replace(text) { it.groupValues[1] }
    text = CODE.replace(text) { it.groupValues[1] }
    text = text.replace(Regex("""(\*\*|__)(.*?)\1"""), "$2")
    text = text.replace(Regex("""(\*|_)(.*?)\1"""), "$2")
    text = text.replace(Regex("""~~(.*?)~~"""), "$1")
    text = text.replace(Regex("""==(.*?)==""", RegexOption.DOT_MATCHES_ALL), "$1")
    text = text.replace(Regex("""\+\+(.*?)\+\+""", RegexOption.DOT_MATCHES_ALL), "$1")
    return text.trim()
}

private val FENCE = Regex("^ {0,3}(`{3,}|~{3,})")
private val SETEXT_UNDERLINE = Regex("^ {0,3}(=+|-+)[ \\t]*$")
private val BLOCKQUOTE_PREFIX = Regex("^\\s*(?:>\\s*)+")
private val HEADING = Regex("^ {0,3}(#{1,6})(?:[ \\t]+(.*?))?[ \\t]*$")
private val TRAILING_HASHES = Regex("[ \\t]+#+[ \\t]*$")
private val IMAGE = Regex("""!\[([^\]]*)]\([^)]*\)""")
private val LINK = Regex("""\[([^\]]+)]\([^)]*\)""")
private val CODE = Regex("""`([^`]*)`""")
