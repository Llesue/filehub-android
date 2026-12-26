package filehub.android.data.share

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat

internal object ShareIntentReader {

    fun isShareIntent(intent: Intent): Boolean = when (intent.action) {
        Intent.ACTION_SEND, Intent.ACTION_SEND_MULTIPLE -> true
        Intent.ACTION_VIEW -> isFileUri(intent.data)
        else -> false
    }

    fun extractUris(intent: Intent): List<Uri> {
        val uris = LinkedHashSet<Uri>()
        fun add(uri: Uri?) {
            if (isFileUri(uri) && uri != null) uris += uri
        }
        when (intent.action) {
            Intent.ACTION_SEND -> {
                add(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
                add(intent.data)
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                IntentCompat.getParcelableArrayListExtra(
                    intent,
                    Intent.EXTRA_STREAM,
                    Uri::class.java,
                )?.forEach(::add)
                add(intent.data)
            }
            Intent.ACTION_VIEW -> add(intent.data)
            else -> Unit
        }
        intent.clipData?.let { clip ->
            for (index in 0 until clip.itemCount) {
                add(clip.getItemAt(index).uri)
            }
        }
        return uris.toList()
    }

    private fun isFileUri(uri: Uri?): Boolean {
        val scheme = uri?.scheme ?: return false
        return scheme == "content" || scheme == "file"
    }
}
