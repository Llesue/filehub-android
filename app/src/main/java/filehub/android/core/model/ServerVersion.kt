package filehub.android.core.model

internal data class ServerVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
) : Comparable<ServerVersion> {
    override fun compareTo(other: ServerVersion): Int =
        compareValuesBy(this, other, { it.major }, { it.minor }, { it.patch })
}

private val SERVER_VERSION = Regex("""(\d+)\.(\d+)\.(\d+)""")

internal fun parseServerVersion(value: String?): ServerVersion? {
    if (value.isNullOrBlank()) return null
    val match = SERVER_VERSION.find(value) ?: return null
    return ServerVersion(
        major = match.groupValues[1].toIntOrNull() ?: return null,
        minor = match.groupValues[2].toIntOrNull() ?: return null,
        patch = match.groupValues[3].toIntOrNull() ?: return null,
    )
}

internal fun supportsServerVersion(value: String?, minimum: String): Boolean {
    val current = parseServerVersion(value) ?: return false
    val required = parseServerVersion(minimum) ?: return false
    return current >= required
}
