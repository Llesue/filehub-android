package filehub.android.data.transfer

/**
 * Upload mtimes are Unix seconds everywhere on the wire. MediaStore and
 * document providers sometimes hand back milliseconds; values above this
 * threshold (year 5138 as seconds) are treated as milliseconds so old queued
 * transfers and odd providers cannot write a year-2446 mtime on the server.
 */
internal fun normalizeMtimeSeconds(raw: Long?): Long? {
    if (raw == null || raw <= 0) return null
    var value = raw
    while (value >= MILLIS_THRESHOLD) {
        value /= 1000
    }
    return value.takeIf { it > 0 }
}

private const val MILLIS_THRESHOLD = 100_000_000_000L
