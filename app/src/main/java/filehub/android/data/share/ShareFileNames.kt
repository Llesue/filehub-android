package filehub.android.data.share

internal object ShareFileNames {
    const val MAX_FILES = 50
    private const val MAX_NAME_LENGTH = 180
    private const val MAX_EXTENSION_LENGTH = 24

    /** Produces a single safe filename; never returns a path or dot segment. */
    fun sanitize(raw: String): String {
        val leaf = raw.substringAfterLast('/').substringAfterLast('\\')
        val cleaned = buildString {
            leaf.forEach { ch ->
                val replacement = ch.code < 32 || ch.code == 127 ||
                    ch in "\\/:*?\"<>|" || ch == '\u0000'
                append(if (replacement) '_' else ch)
            }
        }.trim().trimEnd('.')
        val base = if (cleaned.isEmpty() || cleaned == "." || cleaned == "..") {
            "shared-file"
        } else {
            cleaned
        }
        if (base.length <= MAX_NAME_LENGTH) return base
        val dot = base.lastIndexOf('.')
        val extension = if (dot > 0 && base.length - dot <= MAX_EXTENSION_LENGTH) {
            base.substring(dot)
        } else {
            ""
        }
        val head = base.take(MAX_NAME_LENGTH - extension.length).trimEnd('.', ' ')
        return (head.ifEmpty { "shared-file" }) + extension
    }

    /** Appends " (1)", " (2)" and so on when a batch contains duplicate names. */
    fun uniqueNames(names: List<String>): List<String> {
        val used = mutableSetOf<String>()
        return names.map { name ->
            var candidate = name
            var index = 1
            while (!used.add(candidate.lowercase())) {
                candidate = numbered(name, index)
                index += 1
            }
            candidate
        }
    }

    private fun numbered(name: String, index: Int): String {
        val dot = name.lastIndexOf('.')
        return if (dot > 0) {
            "${name.substring(0, dot)} ($index)${name.substring(dot)}"
        } else {
            "$name ($index)"
        }
    }
}
