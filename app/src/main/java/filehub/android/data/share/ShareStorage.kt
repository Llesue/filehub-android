package filehub.android.data.share

import android.content.Context
import androidx.core.net.toUri
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Private staging area for files received through Android share intents. It is
 * outside cacheDir so background uploads do not lose their source to cache
 * eviction, and it is never exposed through FileProvider.
 */
internal object ShareStorage {
    private const val ROOT_NAME = "share-uploads"
    private const val ORPHAN_MAX_AGE_MS = 7L * 24 * 60 * 60 * 1000
    private val batchIdPattern = Regex("[A-Za-z0-9-]+")

    fun root(context: Context): File = File(context.filesDir, ROOT_NAME)

    fun batchDir(context: Context, batchId: String): File? {
        if (!batchIdPattern.matches(batchId)) return null
        val root = runCatching { root(context).canonicalFile }.getOrNull() ?: return null
        val dir = runCatching { File(root, batchId).canonicalFile }.getOrNull() ?: return null
        val parent = dir.parentFile ?: return null
        if (parent != root) return null
        return dir
    }

    fun deleteBatch(context: Context, batchId: String) {
        val dir = batchDir(context, batchId) ?: return
        runCatching { dir.deleteRecursively() }
    }

    fun deleteStagedFile(context: Context, uri: String) {
        val parsed = uri.toUri()
        if (parsed.scheme != "file") return
        val path = parsed.path ?: return
        val file = runCatching { File(path).canonicalFile }.getOrNull() ?: return
        val root = runCatching { root(context).canonicalFile }.getOrNull() ?: return
        if (!file.path.startsWith(root.path + File.separator)) return
        runCatching { file.delete() }
        var parent = file.parentFile
        while (parent != null) {
            val canonicalParent = runCatching { parent.canonicalFile }.getOrNull() ?: break
            if (canonicalParent == root) break
            if (!canonicalParent.path.startsWith(root.path + File.separator)) break
            val empty = canonicalParent.list()?.isEmpty() == true
            if (!empty || !canonicalParent.delete()) break
            parent = canonicalParent.parentFile
        }
    }

    suspend fun pruneOrphans(context: Context, referencedPaths: Set<String>) =
        withContext(Dispatchers.IO) {
            val root = runCatching { root(context).canonicalFile }.getOrNull() ?: return@withContext
            if (!root.isDirectory) return@withContext
            val referenced = referencedPaths.mapNotNull { path ->
                runCatching { File(path).canonicalFile.path }.getOrNull()
            }.toSet()
            val cutoff = System.currentTimeMillis() - ORPHAN_MAX_AGE_MS
            val dirs = runCatching { root.listFiles() }.getOrNull() ?: return@withContext
            for (dir in dirs) {
                if (!dir.isDirectory) continue
                val canonicalDir = runCatching { dir.canonicalFile }.getOrNull() ?: continue
                if (canonicalDir.parentFile != root) continue
                val files = runCatching { canonicalDir.listFiles() }.getOrNull().orEmpty()
                var kept = false
                for (file in files) {
                    if (!file.isFile) {
                        kept = true
                        continue
                    }
                    val canonical = runCatching { file.canonicalFile }.getOrNull()
                    if (canonical == null) {
                        kept = true
                        continue
                    }
                    val referenced = canonical.path in referenced
                    val recent = canonical.lastModified() >= cutoff
                    if (referenced || recent) {
                        kept = true
                    } else if (!canonical.delete()) {
                        kept = true
                    }
                }
                if (!kept) {
                    runCatching { canonicalDir.delete() }
                }
            }
        }
}
