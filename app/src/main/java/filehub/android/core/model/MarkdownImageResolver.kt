package filehub.android.core.model

import java.net.URLDecoder
import java.net.URLEncoder

/**
 * A relative Markdown link resolved against the document's folder.
 *
 * [path] is decoded and normalized with `/`; [hash] keeps the leading `#`;
 * [directoryHint] is true when the source ends with `/` or `\`.
 */
data class MarkdownLinkTarget(
    val rootId: Long,
    val path: String,
    val hash: String,
    val directoryHint: Boolean,
)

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
    val target = resolveMarkdownLink(src, rootId, markdownPath) ?: return null
    val path = target.path.split('/').joinToString("/") { encodePathSegment(it) }
    return "/api/v1/download?root=$rootId&path=$path&inline=true"
}

/**
 * Mirrors `web/src/lib/markdown.ts::resolveMarkdownTarget`.
 *
 * Absolute URLs, protocol-relative URLs, anchors and paths that resolve to the
 * root itself return null. Extra `..` segments at the root are clamped instead
 * of rejecting the whole link.
 */
internal fun resolveMarkdownLink(
    src: String,
    rootId: Long,
    markdownPath: String,
): MarkdownLinkTarget? {
    val value = src.trim()
    if (value.isEmpty() || value.startsWith('#') || value.startsWith('/')) return null
    if (SCHEME.containsMatchIn(value) || value.startsWith("//")) return null

    val hashIndex = value.indexOf('#')
    val beforeHash = if (hashIndex >= 0) value.substring(0, hashIndex) else value
    val hash = if (hashIndex >= 0) value.substring(hashIndex) else ""
    val rawPath = beforeHash.substringBefore('?')
    if (rawPath.isEmpty()) return null

    val directoryHint = rawPath.endsWith('/') || rawPath.endsWith('\\')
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

    return MarkdownLinkTarget(
        rootId = rootId,
        path = resolved.joinToString("/"),
        hash = hash,
        directoryHint = directoryHint,
    )
}

private val SCHEME = Regex("^[a-z][a-z0-9+.-]*:", RegexOption.IGNORE_CASE)

private fun encodePathSegment(segment: String): String =
    URLEncoder.encode(segment, Charsets.UTF_8.name()).replace("+", "%20")

private fun decodePath(value: String): String = try {
    URLDecoder.decode(value.replace("+", "%2B"), Charsets.UTF_8.name())
} catch (_: IllegalArgumentException) {
    value
}
