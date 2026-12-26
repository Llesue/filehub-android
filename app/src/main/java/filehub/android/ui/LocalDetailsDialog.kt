package filehub.android.ui

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import filehub.android.R
import filehub.android.core.model.detectKind
import filehub.android.data.local.LocalEntry

@Composable
internal fun LocalDetailsDialog(
    viewModel: LocalFilesViewModel,
    entry: LocalEntry,
    path: String,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val extra by produceState<List<String>?>(null, entry.key, entry.size, entry.modified) {
        value = viewModel.extraInfo(entry)
    }
    BrowserDetailsDialog(
        name = entry.name,
        onDismiss = onDismiss,
    ) {
        BrowserDetailRow(stringResource(R.string.file_path), path)
        BrowserDetailRow(
            stringResource(R.string.file_type),
            fileKindLabel(detectKind(entry.name, entry.mimeType, entry.isDir)),
        )
        if (!entry.isDir) {
            BrowserDetailRow(
                stringResource(R.string.file_size),
                Formatter.formatShortFileSize(context, entry.size),
            )
        }
        extra?.forEach { line ->
            Text(
                line,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        BrowserDetailRow(
            stringResource(R.string.file_modified),
            absoluteTimeText(entry.modified),
        )
    }
}
