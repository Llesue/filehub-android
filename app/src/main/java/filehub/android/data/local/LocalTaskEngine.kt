package filehub.android.data.local

import filehub.android.R
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.serialization.Serializable

internal object LocalTaskLimits {
    const val MAX_TRANSFER_DEPTH = 32
    const val MAX_TRANSFER_FILES = 5000
    const val MAX_ZIP_ENTRIES = 20000
    const val MAX_EXTRACT_ENTRIES = 5000
    const val MAX_EXTRACT_BYTES = 4L * 1024 * 1024 * 1024
}

internal const val LOCAL_TASK_TRANSFER = "transfer"
internal const val LOCAL_TASK_ZIP = "zip"
internal const val LOCAL_TASK_EXTRACT = "extract"

@Serializable
internal data class LocalTaskSpec(
    val type: String,
    val sourceRootId: Long,
    val sourceDirPath: String = "",
    val sourceEntries: List<String> = emptyList(),
    val targetRootId: Long = LOCAL_STORAGE_ROOT_ID,
    val targetPath: String = "",
    val move: Boolean = false,
    val overwrite: Boolean = false,
    val uniqueZipName: Boolean = false,
    val zipName: String = "",
    val extractEntryPath: String = "",
    val extractTargetName: String? = null,
)

internal class LocalTransferCounter(
    val totalFiles: Int,
    val totalBytes: Long,
) {
    var doneFiles: Int = 0
    var doneBytes: Long = 0

    fun fraction(): Float = when {
        totalBytes > 0 -> (doneBytes.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f)
        totalFiles > 0 -> (doneFiles.toFloat() / totalFiles.toFloat()).coerceIn(0f, 1f)
        else -> 0f
    }
}

internal fun uniqueLocalName(
    current: LocalBrowserFs,
    parentKey: String,
    base: String,
    isDir: Boolean,
): String {
    if (current.findChild(parentKey, base) == null) return base
    var name: String
    var index = 1
    val dot = base.lastIndexOf('.')
    val stem = if (!isDir && dot > 0) base.substring(0, dot) else base
    val extension = if (!isDir && dot > 0) base.substring(dot) else ""
    do {
        name = "$stem ($index)$extension"
        index += 1
    } while (current.findChild(parentKey, name) != null)
    return name
}

internal fun uniqueLocalFolder(
    current: LocalBrowserFs,
    parentKey: String,
    base: String,
): LocalEntry {
    var name = base
    var index = 1
    while (current.findChild(parentKey, name) != null) {
        name = "$base ($index)"
        index += 1
    }
    return current.createDir(parentKey, name)
}

internal fun uniqueTempName(
    target: LocalBrowserFs,
    parentKey: String,
    prefix: String = ".filehub-tmp-",
): String {
    var name = "$prefix${UUID.randomUUID()}"
    while (target.findChild(parentKey, name) != null) {
        name = "$prefix${UUID.randomUUID()}"
    }
    return name
}

internal fun swapLocalEntry(
    target: LocalBrowserFs,
    parentKey: String,
    tempEntry: LocalEntry,
    existing: LocalEntry,
    finalName: String,
) {
    val backupName = uniqueTempName(target, parentKey, ".filehub-backup-")
    val backup = target.rename(existing, backupName)
    try {
        target.rename(tempEntry, finalName)
    } catch (error: Exception) {
        runCatching { target.rename(backup, finalName) }
        throw error
    }
    runCatching { target.delete(backup.key) }
}

internal fun replaceLocalEntryBytes(
    current: LocalBrowserFs,
    entry: LocalEntry,
    bytes: ByteArray,
) {
    val parentKey = current.parentKey(entry.key)
        ?: throw LocalFsException(LocalFsErrorKind.InvalidPath)
    val tempName = uniqueTempName(current, parentKey)
    val temp = current.createFile(parentKey, tempName)
    try {
        current.openOutput(temp.key).use { it.write(bytes) }
        swapLocalEntry(current, parentKey, temp, entry, entry.name)
    } catch (error: Exception) {
        runCatching { current.delete(temp.key) }
        throw error
    }
}

internal suspend fun measureLocalEntries(
    source: LocalBrowserFs,
    entries: List<LocalEntry>,
): Pair<Int, Long> {
    var files = 0
    var bytes = 0L

    suspend fun walk(entry: LocalEntry, depth: Int) {
        currentCoroutineContext().ensureActive()
        if (depth > LocalTaskLimits.MAX_TRANSFER_DEPTH ||
            files > LocalTaskLimits.MAX_TRANSFER_FILES
        ) {
            throw LocalFsException(LocalFsErrorKind.TooMany)
        }
        if (entry.isDir) {
            source.list(entry.key, showHidden = true).forEach { child ->
                walk(child, depth + 1)
            }
        } else {
            files += 1
            bytes += entry.size.coerceAtLeast(0)
        }
    }
    entries.forEach { walk(it, 0) }
    return files to bytes
}

internal suspend fun executeLocalTransfer(
    source: LocalBrowserFs,
    target: LocalBrowserFs,
    entries: List<LocalEntry>,
    targetKey: String,
    move: Boolean,
    overwrite: Boolean,
    onProgress: suspend (Float, String) -> Unit,
) {
    val (totalFiles, totalBytes) = measureLocalEntries(source, entries)
    val counter = LocalTransferCounter(totalFiles, totalBytes)
    for (entry in entries) {
        currentCoroutineContext().ensureActive()
        val existing = target.findChild(targetKey, entry.name)
        val finalName = if (!overwrite) {
            uniqueLocalName(target, targetKey, entry.name, entry.isDir)
        } else {
            entry.name
        }
        if (overwrite && existing != null) {
            val tempName = uniqueTempName(target, targetKey)
            try {
                copyLocalRecursive(
                    source = source,
                    target = target,
                    entry = entry,
                    targetParentKey = targetKey,
                    targetName = tempName,
                    counter = counter,
                    onProgress = onProgress,
                )
                currentCoroutineContext().ensureActive()
                val tempEntry = target.findChild(targetKey, tempName)
                    ?: throw LocalFsException(LocalFsErrorKind.NotFound)
                swapLocalEntry(target, targetKey, tempEntry, existing, finalName)
            } catch (error: Exception) {
                runCatching {
                    target.findChild(targetKey, tempName)?.let { temp ->
                        target.delete(temp.key)
                    }
                }
                throw error
            }
        } else {
            try {
                copyLocalRecursive(
                    source = source,
                    target = target,
                    entry = entry,
                    targetParentKey = targetKey,
                    targetName = finalName,
                    counter = counter,
                    onProgress = onProgress,
                )
            } catch (error: Exception) {
                runCatching {
                    target.findChild(targetKey, finalName)?.let { partial ->
                        target.delete(partial.key)
                    }
                }
                throw error
            }
        }
        if (move) {
            currentCoroutineContext().ensureActive()
            if (!source.delete(entry.key)) {
                throw LocalFsException(LocalFsErrorKind.CannotDelete)
            }
        }
    }
}

private suspend fun copyLocalRecursive(
    source: LocalBrowserFs,
    target: LocalBrowserFs,
    entry: LocalEntry,
    targetParentKey: String,
    targetName: String,
    counter: LocalTransferCounter,
    onProgress: suspend (Float, String) -> Unit,
) {
    currentCoroutineContext().ensureActive()
    if (entry.isDir) {
        val dir = target.createDir(targetParentKey, targetName)
        source.list(entry.key, showHidden = true).forEach { child ->
            copyLocalRecursive(
                source = source,
                target = target,
                entry = child,
                targetParentKey = dir.key,
                targetName = child.name,
                counter = counter,
                onProgress = onProgress,
            )
        }
        target.setLastModified(dir.key, entry.modified)
    } else {
        val created = target.createFile(targetParentKey, targetName)
        onProgress(counter.fraction(), entry.name)
        source.openInput(entry.key).use { input ->
            var lastReported = counter.doneBytes
            target.openOutput(created.key).use { output ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read <= 0) break
                    output.write(buffer, 0, read)
                    counter.doneBytes += read
                    if (counter.doneBytes - lastReported >= 256L * 1024) {
                        lastReported = counter.doneBytes
                        onProgress(counter.fraction(), entry.name)
                    }
                }
            }
        }
        counter.doneFiles += 1
        target.setLastModified(created.key, entry.modified)
        onProgress(counter.fraction(), entry.name)
    }
}

internal suspend fun createLocalZip(
    current: LocalBrowserFs,
    dirKey: String,
    entries: List<LocalEntry>,
    zipName: String,
    overwrite: Boolean,
    onProgress: suspend (Float, String) -> Unit,
): String {
    val actualName = if (overwrite) {
        zipName
    } else {
        uniqueLocalName(current, dirKey, zipName, isDir = false)
    }
    val targetName = if (overwrite) {
        uniqueTempName(current, dirKey, ".filehub-tmp-zip-")
    } else {
        actualName
    }
    val zipEntry = current.createFile(dirKey, targetName)
    try {
        val items = mutableListOf<Pair<LocalEntry, String>>()
        entries.forEach { collectZipItems(current, it, it.name, items) }
        if (items.size > LocalTaskLimits.MAX_ZIP_ENTRIES) {
            throw LocalFsException(LocalFsErrorKind.TooMany)
        }
        val totalBytes = items
            .filter { !it.first.isDir }
            .sumOf { it.first.size }
            .coerceAtLeast(1L)
        var written = 0L
        var lastReported = -1f
        ZipOutputStream(BufferedOutputStream(current.openOutput(zipEntry.key))).use { zip ->
            for ((entry, archivePath) in items) {
                currentCoroutineContext().ensureActive()
                val normalized = normalizeZipPath(archivePath) ?: continue
                if (normalized.isEmpty()) continue
                if (entry.isDir) {
                    zip.putNextEntry(ZipEntry("$normalized/"))
                    zip.closeEntry()
                    continue
                }
                zip.putNextEntry(ZipEntry(normalized))
                current.openInput(entry.key).use { input ->
                    val buffer = ByteArray(64 * 1024)
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read <= 0) break
                        zip.write(buffer, 0, read)
                        written += read
                        val progress = (written.toFloat() / totalBytes).coerceIn(0f, 1f)
                        if (progress - lastReported >= 0.01f || progress >= 1f) {
                            lastReported = progress
                            onProgress(progress, normalized)
                        }
                    }
                }
                zip.closeEntry()
            }
        }
        if (overwrite) {
            currentCoroutineContext().ensureActive()
            val tempEntry = current.findChild(dirKey, targetName)
                ?: throw LocalFsException(LocalFsErrorKind.NotFound)
            val existing = current.findChild(dirKey, zipName)
            if (existing != null) {
                swapLocalEntry(current, dirKey, tempEntry, existing, zipName)
            } else {
                current.rename(tempEntry, zipName)
            }
        }
        return actualName
    } catch (error: Exception) {
        runCatching {
            current.findChild(dirKey, targetName)?.let { partial ->
                current.delete(partial.key)
            }
        }
        throw error
    }
}

private fun collectZipItems(
    current: LocalBrowserFs,
    entry: LocalEntry,
    archivePath: String,
    out: MutableList<Pair<LocalEntry, String>>,
) {
    if (out.size > LocalTaskLimits.MAX_ZIP_ENTRIES) return
    if (entry.isDir) {
        out += entry to archivePath
        if (out.size > LocalTaskLimits.MAX_ZIP_ENTRIES) return
        current.list(entry.key, showHidden = true).forEach { child ->
            collectZipItems(current, child, "$archivePath/${child.name}", out)
        }
    } else {
        out += entry to archivePath
    }
}

internal suspend fun extractLocalZip(
    current: LocalBrowserFs,
    dirKey: String,
    entry: LocalEntry,
    targetName: String?,
    onProgress: suspend (Float, String) -> Unit,
): String {
    if (entry.isDir || !entry.name.endsWith(".zip", ignoreCase = true)) {
        throw LocalFsException(LocalFsErrorKind.InvalidName)
    }
    val baseName = targetName?.trim()?.takeIf { it.isNotBlank() }
        ?: entry.name.dropLast(4).ifBlank { "archive" }
    if (!localFileNameValid(baseName)) {
        throw LocalFsException(LocalFsErrorKind.InvalidName)
    }
    val folder = uniqueLocalFolder(current, dirKey, baseName)
    var count = 0
    var total = 0L
    val zipBytes = entry.size.coerceAtLeast(1L)
    val raw = BufferedInputStream(current.openInput(entry.key))
    val counting = object : java.io.FilterInputStream(raw) {
        var bytesRead = 0L
            private set

        override fun read(): Int {
            val value = super.read()
            if (value >= 0) bytesRead += 1
            return value
        }

        override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
            val read = super.read(buffer, offset, length)
            if (read > 0) bytesRead += read
            return read
        }
    }
    try {
        ZipInputStream(counting).use { zip ->
            var item = zip.nextEntry
            while (item != null) {
                currentCoroutineContext().ensureActive()
                count += 1
                if (count > LocalTaskLimits.MAX_EXTRACT_ENTRIES) {
                    throw LocalFsException(LocalFsErrorKind.TooMany)
                }
                val progress = (counting.bytesRead.toFloat() / zipBytes).coerceIn(0f, 1f)
                onProgress(progress, item.name)
                val normalized = item.name.replace('\\', '/').trimStart('/')
                val segments = normalized.split('/').filter { it.isNotEmpty() }
                if (segments.isEmpty() || segments.any { it == "." || it == ".." }) {
                    throw LocalFsException(LocalFsErrorKind.BadZip)
                }
                var parent = folder.key
                segments.dropLast(1).forEach { segment ->
                    parent = current.ensureDir(parent, segment).key
                }
                val leaf = segments.last()
                if (item.isDirectory) {
                    current.ensureDir(parent, leaf)
                } else {
                    val file = current.createFile(parent, leaf)
                    current.openOutput(file.key).use { output ->
                        val buffer = ByteArray(64 * 1024)
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val read = zip.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > LocalTaskLimits.MAX_EXTRACT_BYTES) {
                                throw LocalFsException(LocalFsErrorKind.TooLarge)
                            }
                            output.write(buffer, 0, read)
                            onProgress(
                                (counting.bytesRead.toFloat() / zipBytes).coerceIn(0f, 1f),
                                item.name,
                            )
                        }
                    }
                }
                zip.closeEntry()
                item = zip.nextEntry
            }
        }
    } catch (error: Throwable) {
        runCatching { current.delete(folder.key) }
        if (error is CancellationException) throw error
        throw error
    } finally {
        runCatching { counting.close() }
    }
    return folder.name
}

internal fun normalizeZipPath(path: String): String? {
    val segments = path.replace('\\', '/').trimStart('/')
        .split('/')
        .filter { it.isNotEmpty() }
    if (segments.any { it == "." || it == ".." }) return null
    return segments.joinToString("/")
}

internal fun localTaskUserErrorKind(error: Throwable): String? =
    (error as? LocalFsException)?.kind?.name

internal fun localTaskErrorRes(kind: String?): Int? = when (kind) {
    LocalFsErrorKind.InvalidName.name -> R.string.local_files_error_invalid_name
    LocalFsErrorKind.InvalidPath.name -> R.string.local_files_error_invalid_path
    LocalFsErrorKind.OutsideRoot.name -> R.string.local_files_error_outside_root
    LocalFsErrorKind.NotDirectory.name -> R.string.local_files_error_not_directory
    LocalFsErrorKind.NotFound.name -> R.string.local_files_error_not_found
    LocalFsErrorKind.AlreadyExists.name -> R.string.local_files_error_already_exists
    LocalFsErrorKind.CannotOpen.name -> R.string.local_files_error_cannot_open
    LocalFsErrorKind.CannotCreate.name -> R.string.local_files_error_cannot_create
    LocalFsErrorKind.CannotRename.name -> R.string.local_files_error_cannot_rename
    LocalFsErrorKind.CannotDelete.name -> R.string.local_files_error_cannot_delete
    LocalFsErrorKind.CannotRead.name -> R.string.local_files_error_cannot_read
    LocalFsErrorKind.CannotWrite.name -> R.string.local_files_error_cannot_write
    LocalFsErrorKind.TooMany.name -> R.string.local_files_error_too_many
    LocalFsErrorKind.TooLarge.name -> R.string.local_files_error_too_large
    LocalFsErrorKind.BadZip.name -> R.string.local_files_error_bad_zip
    else -> null
}
