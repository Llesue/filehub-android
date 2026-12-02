package filehub.android.core

import kotlinx.coroutines.CancellationException

/**
 * Coroutine cancellation is not a user-facing failure. Any code that catches
 * [Throwable] and turns it into UI state must rethrow it so the caller's
 * structured concurrency keeps working and no "Job was canceled" message leaks
 * into a snackbar or an error banner.
 */
internal fun Throwable.rethrowIfCancellation() {
    if (this is CancellationException) throw this
}
