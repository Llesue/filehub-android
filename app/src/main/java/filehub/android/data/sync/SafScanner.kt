package filehub.android.data.sync

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.InputStream
import java.io.OutputStream

data class LocalNode(
    val relativePath: String,
    val uri: String,
    val name: String,
    val isDir: Boolean,
    val size: Long,
    val mtime: Long,
)

data class LocalScan(
    val nodes: List<LocalNode>,
    val complete: Boolean,
)

object SafScanner {

    fun scan(context: Context, treeUri: Uri): Result<LocalScan> = runCatching {
        val root = DocumentFile.fromTreeUri(context, treeUri)
            ?: error("cannot open selected folder")
        val result = mutableListOf<LocalNode>()
        val complete = walk(root, "", result, 0)
        LocalScan(result, complete)
    }

    /**
     * Returns false when the tree was truncated or a provider could not list a
     * directory. Callers must not propagate deletes from an incomplete scan.
     */
    private fun walk(
        dir: DocumentFile,
        prefix: String,
        out: MutableList<LocalNode>,
        depth: Int,
    ): Boolean {
        if (depth > MAX_DEPTH || out.size >= MAX_ENTRIES || !dir.canRead()) {
            return false
        }
        val children = runCatching { dir.listFiles() }.getOrElse { return false }
        var complete = true
        for (child in children) {
            if (out.size >= MAX_ENTRIES) {
                complete = false
                break
            }
            val name = child.name
            if (name == null) {
                complete = false
                continue
            }
            if (name.startsWith(".")) continue
            val relative = if (prefix.isEmpty()) name else "$prefix/$name"
            val mtime = child.lastModified().coerceAtLeast(0) / 1000
            out += LocalNode(
                relativePath = relative,
                uri = child.uri.toString(),
                name = name,
                isDir = child.isDirectory,
                size = if (child.isDirectory) 0 else child.length(),
                mtime = mtime,
            )
            if (child.isDirectory && !walk(child, relative, out, depth + 1)) {
                complete = false
            }
        }
        return complete
    }

    private const val MAX_DEPTH = 32
    private const val MAX_ENTRIES = 20_000


    /** Creates a hidden sibling file so a failed download cannot truncate the target. */
    fun createTempFile(
        context: Context,
        treeUri: Uri,
        relativePath: String,
        mimeType: String,
    ): Result<DocumentFile> = runCatching {
        val parentPath = relativePath.substringBeforeLast('/', "")
        val name = relativePath.substringAfterLast('/')
        val parent = findOrCreateDir(context, treeUri, parentPath).getOrThrow()
        val tempName = ".filehub-tmp-${System.nanoTime()}-$name"
        parent.createFile(mimeType.ifBlank { "application/octet-stream" }, tempName)
            ?: error("cannot create temporary file for $name")
    }

    /**
     * Moves a fully downloaded temp file over the target. The old version is
     * renamed aside first and restored when the final rename fails.
     */
    fun replaceFile(
        context: Context,
        treeUri: Uri,
        temp: DocumentFile,
        relativePath: String,
    ): Result<DocumentFile> = runCatching {
        val parentPath = relativePath.substringBeforeLast('/', "")
        val name = relativePath.substringAfterLast('/')
        val parent = findOrCreateDir(context, treeUri, parentPath).getOrThrow()
        val target = parent.findFile(name)
        if (target != null && target.isDirectory) error("$name is a directory")
        if (target == null) {
            if (!temp.renameTo(name)) error("cannot rename $name")
            return@runCatching parent.findFile(name) ?: error("cannot read $name")
        }
        val backupName = ".filehub-old-${System.nanoTime()}-$name"
        if (!target.renameTo(backupName)) error("cannot replace $name")
        if (!temp.renameTo(name)) {
            target.renameTo(name)
            error("cannot rename $name")
        }
        target.delete()
        parent.findFile(name) ?: error("cannot read $name")
    }

    fun findFile(context: Context, treeUri: Uri, relativePath: String): DocumentFile? {
        var current = DocumentFile.fromTreeUri(context, treeUri) ?: return null
        val segments = relativePath.split('/').filter { it.isNotEmpty() }
        segments.forEachIndexed { index, segment ->
            val child = current.findFile(segment) ?: return null
            if (index < segments.lastIndex && !child.isDirectory) return null
            current = child
        }
        return current
    }

    fun findOrCreateDir(context: Context, treeUri: Uri, relativePath: String): Result<DocumentFile> = runCatching {
        var current = DocumentFile.fromTreeUri(context, treeUri) ?: error("cannot open selected folder")
        relativePath.split('/').filter { it.isNotEmpty() }.forEach { segment ->
            val existing = current.findFile(segment)
            current = when {
                existing == null -> current.createDirectory(segment) ?: error("cannot create $segment")
                existing.isDirectory -> existing
                else -> error("$segment is not a directory")
            }
        }
        current
    }

    fun findOrCreateFile(
        context: Context,
        treeUri: Uri,
        relativePath: String,
        mimeType: String,
    ): Result<DocumentFile> = runCatching {
        val parentPath = relativePath.substringBeforeLast('/', "")
        val name = relativePath.substringAfterLast('/')
        val parent = findOrCreateDir(context, treeUri, parentPath).getOrThrow()
        val existing = parent.findFile(name)
        if (existing != null && existing.isFile) {
            existing
        } else {
            parent.createFile(mimeType.ifBlank { "application/octet-stream" }, name)
                ?: error("cannot create $name")
        }
    }

    fun openInput(context: Context, uri: Uri): InputStream =
        context.contentResolver.openInputStream(uri) ?: error("cannot read $uri")

    fun openOutput(context: Context, uri: Uri, append: Boolean = false): OutputStream =
        context.contentResolver.openOutputStream(uri, if (append) "wa" else "wt")
            ?: error("cannot write $uri")

    fun delete(context: Context, uri: String): Boolean =
        DocumentFile.fromSingleUri(context, Uri.parse(uri))?.delete() ?: false
}
