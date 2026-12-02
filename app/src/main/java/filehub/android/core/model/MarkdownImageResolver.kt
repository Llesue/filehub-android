package filehub.android.core.model

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * Mirrors `web/src/lib/markdown.ts::resolveMarkdownImage`.
 *
 * Relative image sources are resolved against the Markdown document's folder
 * and returned as a FileHub download path. Absolute URLs, data URIs, anchors
 * and paths that escape the root return null so the caller keeps the original
 * source untouched.
 */
internal fun resolveMarkdownImage(
    src: String,
    rootId: Long,
    markdownPath: String,
): String? {
    val value = src.trim()
    if (value.isEmpty() || value.startsWith('#') || value.startsWith('/')) return null
    if (SCHEME.containsMatchIn(value) || value.startsWith("//")) return null

    val rawPath = value.substringBefore('?').substringBefore('#')
    if (rawPath.isEmpty()) return null

    // `marked` percent-encodes the destination before the web preview sees
    // it. Decode exactly once so Chinese names and spaces are not encoded
    // twice; a malformed literal percent is kept as-is and encoded below.
    val decodedPath = decodePath(rawPath)
    val base = if (markdownPath.contains('/')) {
        markdownPath.substring(0, markdownPath.lastIndexOf('/'))
    } else {
        ""
    }
    val parts = buildList {
        addAll(base.split('/'))
        addAll(decodedPath.split('/'))
    }
    val resolved = mutableListOf<String>()
    for (part in parts) {
        when (part) {
            "", "." -> Unit
            ".." -> {
                // Clamp at the root, matching web/src/lib/markdown.ts.
                if (resolved.isNotEmpty()) resolved.removeAt(resolved.lastIndex)
            }
            else -> resolved.add(part)
        }
    }
    if (resolved.isEmpty()) return null

    val path = resolved.joinToString("/") { encodePathSegment(it) }
    return "/api/v1/download?root=$rootId&path=$path&inline=true"
}

private val SCHEME = Regex("^[a-z][a-z0-9+.-]*:", RegexOption.IGNORE_CASE)

private fun encodePathSegment(segment: String): String =
    URLEncoder.encode(segment, Charsets.UTF_8.name()).replace("+", "%20")

private fun decodePath(value: String): String = try {
    URLDecoder.decode(value.replace("+", "%2B"), Charsets.UTF_8.name())
} catch (_: IllegalArgumentException) {
    value
}
