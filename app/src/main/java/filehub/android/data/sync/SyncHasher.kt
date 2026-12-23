package filehub.android.data.sync

import android.content.Context
import androidx.core.net.toUri
import java.io.InputStream
import java.security.MessageDigest
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal data class SyncHash(
    val sha256: String,
    val bytesRead: Long,
)

/** Streaming SHA-256 over media or SAF content, with no whole-file buffering. */
internal object SyncHasher {

    suspend fun hash(context: Context, uri: String): SyncHash? = withContext(Dispatchers.IO) {
        val input = runCatching {
            MediaStreams.open(context, uri.toUri())
        }.getOrNull() ?: return@withContext null
        input.use { digestWithSize(it) }
    }

    suspend fun hashSaf(context: Context, uri: String): SyncHash? = withContext(Dispatchers.IO) {
        val input = MediaStreams.open(context, uri.toUri())
        input.use { digestWithSize(it) }
    }

    suspend fun sha256(context: Context, uri: String): String? = hash(context, uri)?.sha256

    suspend fun sha256Saf(context: Context, uri: String): String? = hashSaf(context, uri)?.sha256

    internal suspend fun digest(input: InputStream): String = digestWithSize(input).sha256

    internal suspend fun digestWithSize(input: InputStream): SyncHash {
        val md = MessageDigest.getInstance("SHA-256")
        val buffer = ByteArray(1024 * 1024)
        var total = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            val read = input.read(buffer)
            if (read <= 0) break
            md.update(buffer, 0, read)
            total += read
        }
        val sha = md.digest().joinToString("") { byte -> "%02x".format(byte) }
        return SyncHash(sha, total)
    }
}
