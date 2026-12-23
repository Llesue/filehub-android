package filehub.android.core.model

data class MarkdownHeading(
    val level: Int,
    val text: String,
    val offset: Int,
    val line: Int,
)

/**
 * Extracts ATX headings in source order, skipping fenced code blocks. Mirrors
 * the web outline parser: trailing closing hashes and inline markdown markers
 * are stripped from the displayed title.
 */
internal fun extractMarkdownOutline(source: String): List<MarkdownHeading> {
    val headings = mutableListOf<MarkdownHeading>()
    var fence: Char? = null
    var offset = 0
    source.split('\n').forEachIndexed { lineIndex, rawLine ->
        val lineStart = offset
        offset += rawLine.length + 1
        val line = if (rawLine.endsWith('\r')) rawLine.dropLast(1) else rawLine
        val fenceMatch = FENCE.find(line)
        if (fenceMatch != null) {
            val marker = fenceMatch.groupValues[1].first()
            if (fence == null) {
                fence = marker
            } else if (fence == marker) {
                fence = null
            }
            return@forEachIndexed
        }
        if (fence != null) return@forEachIndexed
        val match = HEADING.matchEntire(line) ?: return@forEachIndexed
        val level = match.groupValues[1].length
        val rawText = match.groupValues[2].replace(TRAILING_HASHES, "").trim()
        val text = stripInlineMarkdown(rawText)
        if (text.isNotEmpty()) {
            headings += MarkdownHeading(level, text, lineStart, lineIndex)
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
private val HEADING = Regex("^ {0,3}(#{1,6})(?:[ \\t]+(.*?))?[ \\t]*$")
private val TRAILING_HASHES = Regex("[ \\t]+#+[ \\t]*$")
private val IMAGE = Regex("""!\[([^\]]*)]\([^)]*\)""")
private val LINK = Regex("""\[([^\]]+)]\([^)]*\)""")
private val CODE = Regex("""`([^`]*)`""")
