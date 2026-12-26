package filehub.android.data.sync

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Environment
import androidx.core.content.ContextCompat
import java.io.File

/**
 * Chooses between SAF tree access and direct shared-storage paths. Direct
 * access is only used when the user explicitly picks it and grants the
 * platform storage permission; no background-wide scan is implied.
 */
internal object LocalFolderAccess {
    const val SAF = "saf"
    const val FILE = "file"

    fun normalize(value: String?): String = if (value == FILE) FILE else SAF

    fun canUseFileAccess(): Boolean = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> true
        Build.VERSION.SDK_INT == Build.VERSION_CODES.Q -> Environment.isExternalStorageLegacy()
        else -> Build.VERSION.SDK_INT <= Build.VERSION_CODES.P
    }

    fun needsRuntimeStoragePermission(): Boolean = when {
        Build.VERSION.SDK_INT == Build.VERSION_CODES.Q -> Environment.isExternalStorageLegacy()
        else -> Build.VERSION.SDK_INT <= Build.VERSION_CODES.P
    }

    /** Some car ROMs replace ACTION_OPEN_DOCUMENT_TREE with a stub activity. */
    fun hasSystemTreePicker(context: Context): Boolean {
        val resolved = runCatching {
            context.packageManager.resolveActivity(
                Intent(Intent.ACTION_OPEN_DOCUMENT_TREE),
                PackageManager.MATCH_DEFAULT_ONLY,
            )
        }.getOrNull() ?: return false
        val info = resolved.activityInfo ?: return false
        if (info.packageName == context.packageName) return false
        return !info.name.contains("Unsupport", ignoreCase = true)
    }

    fun hasFileAccess(context: Context): Boolean = when {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.R -> Environment.isExternalStorageManager()
        Build.VERSION.SDK_INT == Build.VERSION_CODES.Q ->
            Environment.isExternalStorageLegacy() && hasLegacyStoragePermission(context)
        Build.VERSION.SDK_INT <= Build.VERSION_CODES.P -> hasLegacyStoragePermission(context)
        else -> false
    }

    fun hasLegacyStoragePermission(context: Context): Boolean =
        ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.READ_EXTERNAL_STORAGE,
        ) == PackageManager.PERMISSION_GRANTED &&
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
            ) == PackageManager.PERMISSION_GRANTED

    fun storageRoot(): File = Environment.getExternalStorageDirectory()

    /**
     * Splits a local sync relative path into safe segments. Absolute paths and
     * any "." / ".." / backslash segments are rejected before touching files.
     */
    fun safeRelativeSegments(relativePath: String): List<String>? {
        if (relativePath.isEmpty() || relativePath.startsWith('/')) return null
        val segments = relativePath.split('/')
        if (segments.any { it.isEmpty() || it == "." || it == ".." || it.contains('\\') }) {
            return null
        }
        return segments
    }

    /** Returns [candidate] only when it is inside the shared storage root. */
    fun resolveWithinRoot(
        candidate: String,
        root: File = storageRoot(),
    ): File? {
        val rootCanonical = runCatching { root.canonicalFile }.getOrNull() ?: return null
        val resolved = runCatching { File(candidate).canonicalFile }.getOrNull() ?: return null
        return resolved.takeIf { isWithin(it.path, rootCanonical.path) }
    }

    internal fun isWithin(candidatePath: String, rootPath: String): Boolean {
        val root = rootPath.trimEnd(File.separatorChar)
        return candidatePath == root || candidatePath.startsWith(root + File.separator)
    }
}
