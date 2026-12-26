package filehub.android.ui

import android.content.Context
import filehub.android.R
import filehub.android.data.local.LocalFsErrorKind
import filehub.android.data.local.LocalFsException
import java.io.IOException

internal fun LocalFsErrorKind.messageRes(): Int = when (this) {
    LocalFsErrorKind.InvalidName -> R.string.local_files_error_invalid_name
    LocalFsErrorKind.InvalidPath -> R.string.local_files_error_invalid_path
    LocalFsErrorKind.OutsideRoot -> R.string.local_files_error_outside_root
    LocalFsErrorKind.NotDirectory -> R.string.local_files_error_not_directory
    LocalFsErrorKind.NotFound -> R.string.local_files_error_not_found
    LocalFsErrorKind.AlreadyExists -> R.string.local_files_error_already_exists
    LocalFsErrorKind.CannotOpen -> R.string.local_files_error_cannot_open
    LocalFsErrorKind.CannotCreate -> R.string.local_files_error_cannot_create
    LocalFsErrorKind.CannotRename -> R.string.local_files_error_cannot_rename
    LocalFsErrorKind.CannotDelete -> R.string.local_files_error_cannot_delete
    LocalFsErrorKind.CannotRead -> R.string.local_files_error_cannot_read
    LocalFsErrorKind.CannotWrite -> R.string.local_files_error_cannot_write
    LocalFsErrorKind.TooMany -> R.string.local_files_error_too_many
    LocalFsErrorKind.TooLarge -> R.string.local_files_error_too_large
    LocalFsErrorKind.BadZip -> R.string.local_files_error_bad_zip
}

internal fun Throwable.localErrorMessage(context: Context): String =
    when (this) {
        is LocalFsException -> context.getString(kind.messageRes())
        is IOException -> context.getString(R.string.local_files_error_operation)
        else -> message?.takeIf { it.isNotBlank() }
            ?: context.getString(R.string.local_files_error_operation)
    }
