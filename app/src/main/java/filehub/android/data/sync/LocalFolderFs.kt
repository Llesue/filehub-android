package filehub.android.data.sync

import android.content.Context
import android.net.Uri
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

internal data class LocalStoredFile(
    val uri: String,
    val size: Long,
    val mtime: Long,
)

/**
 * Local storage operations shared by SAF tree URIs and direct file paths.
 * Temp files use the same hidden-sibling naming convention in both modes.
 */
internal interface LocalFolderFs {
    fun scan(): Result<LocalScan>
    fun createTempFile(relativePath: String, mimeType: String): Result<String>
    fun openOutput(uri: String, append: Boolean = false): OutputStream
    fun replaceFile(
        tempUri: String,
        relativePath: String,
        mtimeSeconds: Long = 0,
    ): Result<LocalStoredFile>
    fun delete(uri: String): Boolean

    companion object {
        fun open(context: Context, config: FolderSyncConfigEntity): LocalFolderFs =
            if (LocalFolderAccess.normalize(config.localAccess) == LocalFolderAccess.FILE) {
                val root = LocalFolderAccess.resolveWithinRoot(config.localTreeUri)
                    ?: error("sync folder is outside shared storage")
                FileLocalFolderFs(root)
            } else {
                SafFolderFs(context, config.localTreeUri.toUri())
            }

        /** Deletes a local sync entry created by either SAF or direct path mode. */
        fun deleteUri(context: Context, uri: String): Boolean {
            val parsed = uri.toUri()
            if (parsed.scheme == "file") {
                val path = parsed.path ?: return false
                val file = LocalFolderAccess.resolveWithinRoot(path) ?: return false
                return file.isFile && file.delete()
            }
            return SafScanner.delete(context, uri)
        }

        /** Deletes a staged download temp file during error cleanup. */
        fun deleteTemp(context: Context, uri: String): Boolean = deleteUri(context, uri)
    }
}

internal class SafFolderFs(
    private val context: Context,
    private val treeUri: Uri,
) : LocalFolderFs {
    override fun scan(): Result<LocalScan> = SafScanner.scan(context, treeUri)

    override fun createTempFile(relativePath: String, mimeType: String): Result<String> =
        SafScanner.createTempFile(context, treeUri, relativePath, mimeType)
            .map { it.uri.toString() }

    override fun openOutput(uri: String, append: Boolean): OutputStream =
        SafScanner.openOutput(context, uri.toUri(), append)

    override fun replaceFile(
        tempUri: String,
        relativePath: String,
        mtimeSeconds: Long,
    ): Result<LocalStoredFile> = runCatching {
        val temp = DocumentFile.fromSingleUri(context, tempUri.toUri())
            ?: error("cannot open temporary file")
        val file = SafScanner.replaceFile(context, treeUri, temp, relativePath).getOrThrow()
        LocalStoredFile(
            uri = file.uri.toString(),
            size = file.length(),
            mtime = (file.lastModified() / 1000).coerceAtLeast(0),
        )
    }

    override fun delete(uri: String): Boolean = SafScanner.delete(context, uri)
}

internal class FileLocalFolderFs(
    private val root: File,
) : LocalFolderFs {
    private val rootCanonical: File = root.canonicalFile

    override fun scan(): Result<LocalScan> = runCatching {
        val result = mutableListOf<LocalNode>()
        val complete = walk(rootCanonical, "", result, 0)
        LocalScan(result, complete)
    }

    private fun walk(
        dir: File,
        prefix: String,
        out: MutableList<LocalNode>,
        depth: Int,
    ): Boolean {
        if (depth > MAX_DEPTH || out.size >= MAX_ENTRIES || !dir.canRead()) return false
        if (!isInsideRoot(dir)) return false
        val children = runCatching { dir.listFiles() }.getOrNull() ?: return false
        var complete = true
        for (child in children.sortedBy { it.name }) {
            if (out.size >= MAX_ENTRIES) {
                complete = false
                break
            }
            val name = child.name
            if (name.isEmpty() || name.startsWith(".")) continue
            if (!isInsideRoot(child)) {
                complete = false
                continue
            }
            val relative = if (prefix.isEmpty()) name else "$prefix/$name"
            val isDir = child.isDirectory
            out += LocalNode(
                relativePath = relative,
                uri = Uri.fromFile(child).toString(),
                name = name,
                isDir = isDir,
                size = if (isDir) 0 else child.length(),
                mtime = (child.lastModified() / 1000).coerceAtLeast(0),
            )
            if (isDir && !walk(child, relative, out, depth + 1)) {
                complete = false
            }
        }
        return complete
    }

    override fun createTempFile(relativePath: String, mimeType: String): Result<String> =
        runCatching {
            val target = resolveRelative(relativePath)
            val parent = ensureParent(target)
            val temp = File(parent, ".filehub-tmp-${System.nanoTime()}-${target.name}")
            if (!temp.createNewFile()) error("cannot create temporary file for ${target.name}")
            Uri.fromFile(temp).toString()
        }

    override fun openOutput(uri: String, append: Boolean): OutputStream {
        val file = fileFromUri(uri)
        return FileOutputStream(file, append)
    }

    override fun replaceFile(
        tempUri: String,
        relativePath: String,
        mtimeSeconds: Long,
    ): Result<LocalStoredFile> = runCatching {
        val temp = fileFromUri(tempUri)
        if (!temp.isFile) error("temporary file is missing")
        val target = resolveRelative(relativePath)
        val parent = ensureParent(target)
        if (target.isDirectory) error("${target.name} is a directory")
        if (target.exists()) {
            val backup = File(parent, ".filehub-old-${System.nanoTime()}-${target.name}")
            if (!target.renameTo(backup)) error("cannot replace ${target.name}")
            if (!temp.renameTo(target)) {
                backup.renameTo(target)
                error("cannot rename ${target.name}")
            }
            backup.delete()
        } else if (!temp.renameTo(target)) {
            error("cannot rename ${target.name}")
        }
        if (mtimeSeconds > 0) {
            target.setLastModified(mtimeSeconds * 1000L)
        }
        LocalStoredFile(
            uri = Uri.fromFile(target).toString(),
            size = target.length(),
            mtime = (target.lastModified() / 1000).coerceAtLeast(0),
        )
    }

    override fun delete(uri: String): Boolean {
        val file = runCatching { fileFromUri(uri) }.getOrNull() ?: return false
        return !file.isDirectory && file.delete()
    }

    private fun fileFromUri(uri: String): File {
        val parsed = uri.toUri()
        if (parsed.scheme != "file") error("not a file uri")
        val path = parsed.path ?: error("file uri without path")
        val file = File(path).canonicalFile
        if (!isInsideRoot(file)) error("file is outside sync folder")
        return file
    }

    private fun resolveRelative(relativePath: String): File {
        val segments = LocalFolderAccess.safeRelativeSegments(relativePath)
            ?: error("invalid relative path")
        val target = File(rootCanonical, segments.joinToString(File.separator)).canonicalFile
        if (!isInsideRoot(target) || target == rootCanonical) {
            error("path escapes sync folder")
        }
        return target
    }

    private fun ensureParent(target: File): File {
        val parent = target.parentFile ?: error("path has no parent")
        if (!isInsideRoot(parent)) error("path escapes sync folder")
        if (!parent.isDirectory && !parent.mkdirs() && !parent.isDirectory) {
            error("cannot create directory")
        }
        val canonicalParent = parent.canonicalFile
        if (!isInsideRoot(canonicalParent)) error("path escapes sync folder")
        return canonicalParent
    }

    private fun isInsideRoot(file: File): Boolean = runCatching {
        val canonical = file.canonicalFile
        canonical != rootCanonical && LocalFolderAccess.isWithin(
            canonical.path,
            rootCanonical.path,
        ) || canonical == rootCanonical
    }.getOrDefault(false)

    private companion object {
        const val MAX_DEPTH = 32
        const val MAX_ENTRIES = 20_000
    }
}
