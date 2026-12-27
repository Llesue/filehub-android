package filehub.android.data.local

import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.storage.StorageManager
import android.webkit.MimeTypeMap
import androidx.core.content.FileProvider
import androidx.core.net.toUri
import androidx.documentfile.provider.DocumentFile
import filehub.android.BuildConfig
import filehub.android.R
import filehub.android.data.sync.LocalFolderAccess
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream

internal const val LOCAL_STORAGE_ROOT_ID = -1L

internal fun isLocalStorageRootId(rootId: Long): Boolean = rootId < 0

data class LocalStorageVolume(
    val rootId: Long,
    val label: String,
    val rootPath: String,
    val isPrimary: Boolean,
)

data class LocalEntry(
    val key: String,
    val uri: String,
    val name: String,
    val isDir: Boolean,
    val size: Long,
    val modified: Long,
    val mimeType: String,
    val writable: Boolean = true,
) {
    val hidden: Boolean get() = name.startsWith(".")
}

internal enum class LocalFsErrorKind {
    InvalidName,
    InvalidPath,
    OutsideRoot,
    NotDirectory,
    NotFound,
    AlreadyExists,
    CannotOpen,
    CannotCreate,
    CannotRename,
    CannotDelete,
    CannotRead,
    CannotWrite,
    TooMany,
    TooLarge,
    BadZip,
}

internal class LocalFsException(val kind: LocalFsErrorKind) : Exception(kind.name)

private fun localFsError(kind: LocalFsErrorKind): Nothing = throw LocalFsException(kind)

internal fun localFileNameValid(name: String): Boolean =
    name.isNotBlank() && name != "." && name != ".." &&
        !name.contains('/') && !name.contains('\u0000') && !name.contains('\\')

internal fun localMimeOf(name: String): String {
    val ext = name.substringAfterLast('.', "").lowercase()
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext)
        ?: if (ext == "md") "text/markdown" else "application/octet-stream"
}

internal interface LocalBrowserFs {
    val access: String
    val rootKey: String
    val rootLabel: String

    fun list(dirKey: String, showHidden: Boolean): List<LocalEntry>
    fun parentKey(key: String): String?
    fun pathLabel(key: String): String
    fun childKey(parentKey: String, name: String): String
    fun keyForRelative(relative: String): String {
        val clean = relative.trim('/')
        if (clean.isEmpty()) return rootKey
        if (rootKey.isEmpty()) return clean
        return rootKey.trimEnd('/') + "/" + clean
    }
    fun entry(key: String): LocalEntry?
    fun findChild(parentKey: String, name: String): LocalEntry?
    fun ensureDir(parentKey: String, name: String): LocalEntry
    fun createDir(parentKey: String, name: String): LocalEntry
    fun createFile(parentKey: String, name: String): LocalEntry
    fun rename(entry: LocalEntry, newName: String): LocalEntry
    fun delete(key: String): Boolean
    fun openInput(key: String): InputStream
    fun openOutput(key: String, append: Boolean = false): OutputStream
    fun uriFor(entry: LocalEntry): Uri
    fun openWithUri(context: Context, entry: LocalEntry): Uri
    fun localFile(key: String): File? = null
    fun setLastModified(key: String, mtimeSeconds: Long): Boolean = false
}

internal object LocalBrowserFsFactory {
    fun openPath(
        root: File = LocalFolderAccess.storageRoot(),
        label: String = "",
    ): LocalBrowserFs? {
        val canonical = runCatching { root.canonicalFile }.getOrNull() ?: return null
        if (!canonical.exists() || !canonical.isDirectory) return null
        return PathLocalFs(canonical, label)
    }

    fun openSaf(context: Context, treeUri: String): LocalBrowserFs? {
        if (treeUri.isBlank()) return null
        return runCatching { SafLocalFs(context.applicationContext, treeUri.toUri()) }.getOrNull()
    }

    fun openSaved(context: Context, access: String, safTreeUri: String): LocalBrowserFs? =
        if (LocalFolderAccess.normalize(access) == LocalFolderAccess.SAF) {
            openSaf(context, safTreeUri)
        } else {
            openPath()
        }

    fun hasPersistedPermission(context: Context, uriString: String): Boolean {
        val uri = runCatching { uriString.toUri() }.getOrNull() ?: return false
        return context.contentResolver.persistedUriPermissions.any { permission ->
            permission.uri == uri && permission.isReadPermission && permission.isWritePermission
        }
    }

    /**
     * Lists the primary shared storage and any mounted removable volumes that
     * the current access mode can reach. Additional volumes are only exposed
     * when direct file access is available; SAF trees stay on their chosen
     * folder.
     */
    fun storageVolumes(context: Context): List<LocalStorageVolume> {
        val primary = runCatching { LocalFolderAccess.storageRoot().canonicalFile }
            .getOrNull() ?: return emptyList()
        val volumes = mutableListOf(
            LocalStorageVolume(
                rootId = LOCAL_STORAGE_ROOT_ID,
                label = context.getString(R.string.local_storage_root),
                rootPath = primary.path,
                isPrimary = true,
            ),
        )
        if (!LocalFolderAccess.canUseFileAccess()) return volumes
        val seen = mutableSetOf(primary.path)
        val candidates = mutableListOf<Pair<File, String>>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val manager = context.getSystemService(StorageManager::class.java)
            manager?.storageVolumes.orEmpty().forEach { volume ->
                val directory = runCatching { volume.directory }.getOrNull() ?: return@forEach
                val canonical = runCatching { directory.canonicalFile }.getOrNull() ?: return@forEach
                if (canonical.path in seen) return@forEach
                val label = runCatching { volume.getDescription(context) }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: context.getString(R.string.local_storage_removable)
                candidates += canonical to label
            }
        } else {
            val fallbackLabel = context.getString(R.string.local_storage_removable)
            context.getExternalFilesDirs(null).forEach { dir ->
                val path = dir?.absolutePath ?: return@forEach
                val root = path.substringBefore("/Android/", missingDelimiterValue = "")
                if (root.isBlank()) return@forEach
                val canonical = runCatching { File(root).canonicalFile }.getOrNull()
                    ?: return@forEach
                candidates += canonical to fallbackLabel
            }
        }
        var extraIndex = 0
        candidates.forEach { (directory, label) ->
            if (directory.path in seen) return@forEach
            if (!directory.exists() || !directory.isDirectory || !directory.canRead()) {
                return@forEach
            }
            seen += directory.path
            extraIndex += 1
            volumes += LocalStorageVolume(
                rootId = LOCAL_STORAGE_ROOT_ID - extraIndex,
                label = label,
                rootPath = directory.path,
                isPrimary = false,
            )
        }
        return volumes
    }

    suspend fun openConfigured(
        context: Context,
        settingsStore: SettingsStore,
    ): LocalBrowserFs? {
        val safUri = settingsStore.localDirectorySafUriValue()
        return if (!LocalFolderAccess.canUseFileAccess()) {
            if (safUri.isBlank() || !hasPersistedPermission(context, safUri)) {
                null
            } else {
                openSaf(context, safUri)
            }
        } else if (LocalFolderAccess.hasFileAccess(context)) {
            openPath(
                root = LocalFolderAccess.storageRoot(),
                label = context.getString(R.string.local_storage_root),
            )
        } else {
            null
        }
    }

    suspend fun openLocalRoot(
        context: Context,
        settingsStore: SettingsStore,
        rootId: Long,
    ): LocalBrowserFs? {
        if (rootId == LOCAL_STORAGE_ROOT_ID) return openConfigured(context, settingsStore)
        if (!isLocalStorageRootId(rootId)) return null
        if (!LocalFolderAccess.canUseFileAccess() || !LocalFolderAccess.hasFileAccess(context)) {
            return null
        }
        val volume = storageVolumes(context).firstOrNull { it.rootId == rootId } ?: return null
        return openPath(File(volume.rootPath), volume.label)
    }
}

internal class PathLocalFs(
    private val root: File,
    override val rootLabel: String = "",
) : LocalBrowserFs {
    private val rootCanonical: File = root.canonicalFile
    override val access: String = LocalFolderAccess.FILE
    override val rootKey: String = rootCanonical.path

    private fun resolve(key: String): File {
        val file = runCatching { File(key).canonicalFile }.getOrNull()
            ?: localFsError(LocalFsErrorKind.InvalidPath)
        if (!LocalFolderAccess.isWithin(file.path, rootCanonical.path)) {
            localFsError(LocalFsErrorKind.OutsideRoot)
        }
        return file
    }

    private fun entryFor(file: File): LocalEntry = LocalEntry(
        key = file.path,
        uri = Uri.fromFile(file).toString(),
        name = file.name,
        isDir = file.isDirectory,
        size = if (file.isDirectory) 0 else file.length(),
        modified = (file.lastModified() / 1000).coerceAtLeast(0),
        mimeType = if (file.isDirectory) "" else localMimeOf(file.name),
        writable = file.canWrite(),
    )

    override fun list(dirKey: String, showHidden: Boolean): List<LocalEntry> {
        val dir = resolve(dirKey)
        if (!dir.isDirectory) localFsError(LocalFsErrorKind.NotDirectory)
        if (!dir.canRead()) localFsError(LocalFsErrorKind.CannotRead)
        val children = runCatching { dir.listFiles() }.getOrNull().orEmpty()
        return children
            .filter { showHidden || !it.name.startsWith(".") }
            .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
            .map(::entryFor)
    }

    override fun parentKey(key: String): String? {
        val file = resolve(key)
        if (file == rootCanonical) return null
        val parent = file.parentFile?.canonicalFile ?: return null
        if (!LocalFolderAccess.isWithin(parent.path, rootCanonical.path)) return null
        return parent.path
    }

    override fun pathLabel(key: String): String {
        val file = resolve(key)
        if (file == rootCanonical) return "/"
        val relative = runCatching { file.relativeTo(rootCanonical).path }.getOrDefault("")
        return "/" + relative.replace(File.separatorChar, '/')
    }

    override fun childKey(parentKey: String, name: String): String {
        if (!localFileNameValid(name)) localFsError(LocalFsErrorKind.InvalidName)
        val parent = resolve(parentKey)
        val child = File(parent, name).canonicalFile
        if (!LocalFolderAccess.isWithin(child.path, rootCanonical.path)) {
            localFsError(LocalFsErrorKind.OutsideRoot)
        }
        return child.path
    }

    override fun entry(key: String): LocalEntry? {
        val file = resolve(key)
        return if (file.exists()) entryFor(file) else null
    }

    override fun findChild(parentKey: String, name: String): LocalEntry? {
        if (!localFileNameValid(name)) return null
        val child = File(resolve(parentKey), name)
        return if (child.exists()) entryFor(child) else null
    }

    override fun ensureDir(parentKey: String, name: String): LocalEntry {
        val key = childKey(parentKey, name)
        val file = File(key)
        if (file.exists()) {
            if (!file.isDirectory) localFsError(LocalFsErrorKind.NotDirectory)
            return entryFor(file)
        }
        if (!file.mkdirs() && !file.isDirectory) localFsError(LocalFsErrorKind.CannotCreate)
        return entryFor(file)
    }

    override fun createDir(parentKey: String, name: String): LocalEntry {
        val key = childKey(parentKey, name)
        val file = File(key)
        if (file.exists()) localFsError(LocalFsErrorKind.AlreadyExists)
        if (!file.mkdirs()) localFsError(LocalFsErrorKind.CannotCreate)
        return entryFor(file)
    }

    override fun createFile(parentKey: String, name: String): LocalEntry {
        val key = childKey(parentKey, name)
        val file = File(key)
        if (file.exists()) localFsError(LocalFsErrorKind.AlreadyExists)
        val parent = file.parentFile ?: localFsError(LocalFsErrorKind.InvalidPath)
        if (!parent.isDirectory && !parent.mkdirs()) localFsError(LocalFsErrorKind.CannotCreate)
        if (!file.createNewFile()) localFsError(LocalFsErrorKind.CannotCreate)
        return entryFor(file)
    }

    override fun rename(entry: LocalEntry, newName: String): LocalEntry {
        if (!localFileNameValid(newName)) localFsError(LocalFsErrorKind.InvalidName)
        val source = resolve(entry.key)
        if (source == rootCanonical) localFsError(LocalFsErrorKind.CannotRename)
        val parent = source.parentFile?.canonicalFile ?: localFsError(LocalFsErrorKind.InvalidPath)
        val target = File(parent, newName).canonicalFile
        if (!LocalFolderAccess.isWithin(target.path, rootCanonical.path)) {
            localFsError(LocalFsErrorKind.OutsideRoot)
        }
        if (target.exists()) localFsError(LocalFsErrorKind.AlreadyExists)
        if (!source.renameTo(target)) localFsError(LocalFsErrorKind.CannotRename)
        return entryFor(target)
    }

    override fun delete(key: String): Boolean {
        val file = resolve(key)
        if (file == rootCanonical) return false
        return file.deleteRecursively()
    }

    override fun openInput(key: String): InputStream =
        runCatching { FileInputStream(resolve(key)) }
            .getOrElse { localFsError(LocalFsErrorKind.CannotRead) }

    override fun openOutput(key: String, append: Boolean): OutputStream =
        runCatching { FileOutputStream(resolve(key), append) }
            .getOrElse { localFsError(LocalFsErrorKind.CannotWrite) }

    override fun uriFor(entry: LocalEntry): Uri = Uri.fromFile(File(entry.key))

    override fun openWithUri(context: Context, entry: LocalEntry): Uri =
        FileProvider.getUriForFile(
            context,
            "${BuildConfig.APPLICATION_ID}.files",
            resolve(entry.key),
        )

    override fun localFile(key: String): File? = resolve(key).takeIf { it.isFile }

    override fun setLastModified(key: String, mtimeSeconds: Long): Boolean =
        mtimeSeconds > 0 && resolve(key).setLastModified(mtimeSeconds * 1000L)
}

internal class SafLocalFs(
    private val context: Context,
    private val treeUri: Uri,
) : LocalBrowserFs {
    override val access: String = LocalFolderAccess.SAF
    override val rootKey: String = ""
    override val rootLabel: String =
        DocumentFile.fromTreeUri(context, treeUri)?.name ?: treeUri.lastPathSegment.orEmpty()

    private val treeDoc: DocumentFile =
        DocumentFile.fromTreeUri(context, treeUri) ?: localFsError(LocalFsErrorKind.CannotOpen)

    private fun docForKey(key: String): DocumentFile {
        if (key.isEmpty()) return treeDoc
        val segments = LocalFolderAccess.safeRelativeSegments(key)
            ?: localFsError(LocalFsErrorKind.InvalidPath)
        var current = treeDoc
        for (segment in segments) {
            current = current.findFile(segment) ?: localFsError(LocalFsErrorKind.NotFound)
        }
        return current
    }

    private fun entryFor(key: String, doc: DocumentFile): LocalEntry {
        val uri = doc.uri.toString()
        val name = doc.name ?: key.substringAfterLast('/')
        return LocalEntry(
            key = key,
            uri = uri,
            name = name,
            isDir = doc.isDirectory,
            size = if (doc.isDirectory) 0 else doc.length(),
            modified = (doc.lastModified() / 1000).coerceAtLeast(0),
            mimeType = if (doc.isDirectory) "" else {
                context.contentResolver.getType(doc.uri) ?: localMimeOf(name)
            },
            writable = doc.canWrite(),
        )
    }

    override fun list(dirKey: String, showHidden: Boolean): List<LocalEntry> {
        val dir = docForKey(dirKey)
        if (!dir.isDirectory) localFsError(LocalFsErrorKind.NotDirectory)
        if (!dir.canRead()) localFsError(LocalFsErrorKind.CannotRead)
        return runCatching { dir.listFiles() }.getOrNull().orEmpty()
            .filter { showHidden || !(it.name ?: "").startsWith(".") }
            .sortedWith(compareByDescending<DocumentFile> { it.isDirectory }.thenBy { it.name })
            .mapNotNull { doc ->
                val name = doc.name ?: return@mapNotNull null
                entryFor(childKey(dirKey, name), doc)
            }
    }

    override fun parentKey(key: String): String? {
        if (key.isEmpty()) return null
        val parent = key.substringBeforeLast('/', "")
        return parent
    }

    override fun pathLabel(key: String): String = if (key.isEmpty()) "/" else "/$key"

    override fun childKey(parentKey: String, name: String): String {
        if (!localFileNameValid(name)) localFsError(LocalFsErrorKind.InvalidName)
        return if (parentKey.isEmpty()) name else "$parentKey/$name"
    }

    override fun entry(key: String): LocalEntry? {
        val doc = runCatching { docForKey(key) }.getOrNull() ?: return null
        if (!doc.exists()) return null
        return entryFor(key, doc)
    }

    override fun findChild(parentKey: String, name: String): LocalEntry? {
        if (!localFileNameValid(name)) return null
        val parent = runCatching { docForKey(parentKey) }.getOrNull() ?: return null
        val child = parent.findFile(name) ?: return null
        return entryFor(childKey(parentKey, name), child)
    }

    override fun ensureDir(parentKey: String, name: String): LocalEntry {
        val parent = docForKey(parentKey)
        val existing = parent.findFile(name)
        if (existing != null) {
            if (!existing.isDirectory) localFsError(LocalFsErrorKind.NotDirectory)
            return entryFor(childKey(parentKey, name), existing)
        }
        val created = parent.createDirectory(name)
            ?: localFsError(LocalFsErrorKind.CannotCreate)
        return entryFor(childKey(parentKey, name), created)
    }

    override fun createDir(parentKey: String, name: String): LocalEntry {
        val parent = docForKey(parentKey)
        if (!localFileNameValid(name)) localFsError(LocalFsErrorKind.InvalidName)
        if (parent.findFile(name) != null) localFsError(LocalFsErrorKind.AlreadyExists)
        val created = parent.createDirectory(name)
            ?: localFsError(LocalFsErrorKind.CannotCreate)
        return entryFor(childKey(parentKey, name), created)
    }

    override fun createFile(parentKey: String, name: String): LocalEntry {
        val parent = docForKey(parentKey)
        if (!localFileNameValid(name)) localFsError(LocalFsErrorKind.InvalidName)
        if (parent.findFile(name) != null) localFsError(LocalFsErrorKind.AlreadyExists)
        val created = parent.createFile(localMimeOf(name), name)
            ?: localFsError(LocalFsErrorKind.CannotCreate)
        return entryFor(childKey(parentKey, name), created)
    }

    override fun rename(entry: LocalEntry, newName: String): LocalEntry {
        if (!localFileNameValid(newName)) localFsError(LocalFsErrorKind.InvalidName)
        val doc = docForKey(entry.key)
        if (!doc.renameTo(newName)) localFsError(LocalFsErrorKind.CannotRename)
        val newKey = childKey(parentKey(entry.key).orEmpty(), newName)
        val renamed = docForKey(newKey)
        return entryFor(newKey, renamed)
    }

    override fun delete(key: String): Boolean {
        if (key.isEmpty()) return false
        val doc = docForKey(key)
        if (doc.isDirectory) {
            runCatching { doc.listFiles() }.getOrNull().orEmpty().forEach { child ->
                val childName = child.name ?: return@forEach
                val childKey = childKey(key, childName)
                if (!delete(childKey)) return false
            }
        }
        return doc.delete()
    }

    override fun openInput(key: String): InputStream =
        context.contentResolver.openInputStream(docForKey(key).uri)
            ?: localFsError(LocalFsErrorKind.CannotRead)

    override fun openOutput(key: String, append: Boolean): OutputStream =
        context.contentResolver.openOutputStream(
            docForKey(key).uri,
            if (append) "wa" else "wt",
        ) ?: localFsError(LocalFsErrorKind.CannotWrite)

    override fun uriFor(entry: LocalEntry): Uri = entry.uri.toUri()

    override fun openWithUri(context: Context, entry: LocalEntry): Uri = entry.uri.toUri()
}
