package filehub.android.ui

import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import filehub.android.R
import filehub.android.core.model.detectKind
import filehub.android.data.SessionState
import filehub.android.data.share.StagedSharedFile

@Composable
internal fun ShareUploadScreen(
    viewModel: ShareUploadViewModel,
    session: SessionState,
    directoryPicker: DirectoryPickerViewModel,
    browserRootId: Long?,
    browserPath: String,
    onRefreshRoots: () -> Unit,
    onUploaded: (Int) -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pickerState by directoryPicker.state.collectAsStateWithLifecycle()
    val batch = state.batch ?: return
    val context = LocalContext.current
    val usableRoots = session.roots.filter { it.online != false && !it.readOnly }
    var rootId by rememberSaveable(batch.id) { mutableStateOf<Long?>(null) }
    var remotePath by rememberSaveable(batch.id) { mutableStateOf("") }
    var targetInitialized by rememberSaveable(batch.id) { mutableStateOf(false) }
    var rootPicker by remember { mutableStateOf(false) }

    LaunchedEffect(batch.id, session.active?.id, session.roots) {
        if (!targetInitialized) {
            if (session.active == null || usableRoots.isEmpty()) return@LaunchedEffect
            val preferred = usableRoots.firstOrNull { it.id == browserRootId }
            rootId = preferred?.id ?: usableRoots.first().id
            remotePath = if (preferred != null) browserPath else ""
            targetInitialized = true
        } else if (rootId != null && usableRoots.none { it.id == rootId }) {
            rootId = usableRoots.firstOrNull()?.id
            remotePath = ""
        }
    }

    val root = usableRoots.firstOrNull { it.id == rootId }
    val readyFiles = batch.files.filter { it.ready }
    val totalBytes = readyFiles.sumOf { it.size }

    BackHandler { viewModel.dismiss() }

    DetailScaffold(
        title = stringResource(R.string.share_upload_screen_title),
        onBack = viewModel::dismiss,
        compact = true,
    ) { padding ->
        Box(
            modifier = Modifier.fillMaxSize().padding(padding),
            contentAlignment = Alignment.TopCenter,
        ) {
            Column(
                modifier = Modifier
                    .widthIn(max = 720.dp)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (batch.preparing) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 24.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.size(12.dp))
                        Text(
                            text = stringResource(R.string.share_upload_preparing),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }
                    return@Column
                }

                if (session.loading) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                    }
                } else if (session.active == null) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = stringResource(R.string.share_upload_login_required_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.share_upload_login_required_body),
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Spacer(Modifier.height(8.dp))
                            Button(onClick = viewModel::dismiss) {
                                Text(stringResource(R.string.share_upload_open_app))
                            }
                        }
                    }
                }

                batch.error?.let { message ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = MaterialTheme.colorScheme.errorContainer,
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        Text(
                            text = message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }

                if (batch.files.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.share_upload_files, batch.files.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (readyFiles.isNotEmpty()) {
                        Text(
                            text = pluralStringResource(
                                R.plurals.share_upload_total,
                                readyFiles.size,
                                readyFiles.size,
                                Formatter.formatShortFileSize(context, totalBytes),
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    batch.files.forEach { file ->
                        SharedFileRow(file)
                    }
                }

                if (session.active != null) {
                    if (session.rootsLoading && usableRoots.isEmpty()) {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
                            horizontalArrangement = Arrangement.Center,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                            )
                            Spacer(Modifier.size(10.dp))
                            Text(
                                text = stringResource(R.string.browse_loading),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    } else if (usableRoots.isEmpty()) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = MaterialTheme.colorScheme.surface,
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Text(
                                    text = stringResource(R.string.share_upload_no_roots),
                                    style = MaterialTheme.typography.bodyMedium,
                                )
                                Spacer(Modifier.height(8.dp))
                                TextButton(onClick = onRefreshRoots) {
                                    Text(stringResource(R.string.common_retry))
                                }
                            }
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.share_upload_target),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        RootField(
                            label = stringResource(R.string.photo_sync_target_root),
                            root = root,
                            enabled = !state.enqueueing && !batch.preparing,
                            onClick = { rootPicker = true },
                        )
                        DirectoryField(
                            label = stringResource(R.string.photo_sync_target_path),
                            rootAlias = root?.alias.orEmpty(),
                            path = remotePath,
                            enabled = root != null && !state.enqueueing && !batch.preparing,
                            onClick = {
                                root?.let { selected ->
                                    directoryPicker.open(
                                        roots = usableRoots,
                                        initialRootId = selected.id,
                                        initialPath = remotePath,
                                        mode = DirectoryPickerMode.Sync,
                                    )
                                }
                            },
                        )
                    }
                }

                state.error?.let { message ->
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }

                if (readyFiles.isNotEmpty() && session.active != null && root != null) {
                    Button(
                        onClick = {
                            val profile = session.active
                            val targetRoot = root
                            viewModel.enqueue(
                                profile = profile,
                                rootId = targetRoot.id,
                                remoteDir = remotePath,
                                onQueued = onUploaded,
                            )
                        },
                        enabled = !state.enqueueing,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        if (state.enqueueing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Text(
                                stringResource(R.string.share_upload_action) +
                                    " (${readyFiles.size})",
                            )
                        }
                    }
                } else if (
                    !batch.preparing &&
                    batch.files.isNotEmpty() &&
                    (readyFiles.isEmpty() || session.active == null || usableRoots.isEmpty())
                ) {
                    OutlinedButton(
                        onClick = viewModel::dismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp),
                    ) {
                        Text(stringResource(R.string.file_close))
                    }
                }
            }
        }
    }

    if (rootPicker) {
        RootPickerDialog(
            roots = usableRoots,
            selectedId = root?.id,
            onDismiss = { rootPicker = false },
            onPick = { picked ->
                rootId = picked.id
                remotePath = ""
                rootPicker = false
            },
        )
    }
    if (pickerState.visible) {
        DirectoryPickerDialog(
            state = pickerState,
            viewModel = directoryPicker,
            onPick = { pickedRootId, selected ->
                rootId = pickedRootId
                remotePath = selected
                directoryPicker.close()
            },
        )
    }
}

@Composable
private fun SharedFileRow(file: StagedSharedFile) {
    val context = LocalContext.current
    val kind = detectKind(file.name, file.mimeType, isDir = false)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(fileIconRes(kind)),
                contentDescription = null,
                tint = fileIconColor(kind),
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.size(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = file.name,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (file.error != null) {
                    Text(
                        text = file.error,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                } else {
                    Text(
                        text = Formatter.formatShortFileSize(context, file.size),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
