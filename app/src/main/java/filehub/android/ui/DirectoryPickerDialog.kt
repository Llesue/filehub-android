package filehub.android.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import filehub.android.R
import filehub.android.core.model.FileEntry
import filehub.android.core.model.FileKind
import filehub.android.core.model.FileRoot

@Composable
fun DirectoryPickerDialog(
    state: DirectoryPickerState,
    viewModel: DirectoryPickerViewModel,
    localStorageAction: (() -> Unit)? = null,
    onPick: (rootId: Long, path: String) -> Unit,
) {
    var rootMenu by remember { mutableStateOf(false) }
    var newFolder by remember { mutableStateOf(false) }

    val pickedRoot = state.pickedRootId
    val pickedPath = state.pickedPath
    LaunchedEffect(pickedRoot, pickedPath) {
        if (pickedRoot != null && pickedPath != null) {
            onPick(pickedRoot, pickedPath)
        }
    }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = viewModel::close,
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
        ),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(12.dp),
            contentAlignment = Alignment.Center,
        ) {
            val dialogMaxHeight = (maxHeight - 8.dp).coerceAtLeast(240.dp)
            Surface(
                modifier = Modifier
                    .widthIn(max = 560.dp)
                    .fillMaxWidth()
                    .heightIn(max = dialogMaxHeight),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surface,
                tonalElevation = 3.dp,
            ) {
                DirectoryPickerContent(
                    state = state,
                    viewModel = viewModel,
                    rootMenu = rootMenu,
                    onRootMenu = { rootMenu = it },
                    onNewFolder = { newFolder = true },
                    localStorageAction = localStorageAction,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (newFolder) {
        TextInputDialog(
            title = stringResource(R.string.directory_picker_new),
            confirmLabel = stringResource(R.string.dialog_create),
            onDismiss = { newFolder = false },
            onConfirm = { name ->
                newFolder = false
                viewModel.createFolder(name)
            },
        )
    }

    state.missingPath?.let { missing ->
        AlertDialog(
            onDismissRequest = viewModel::dismissMissing,
            title = { Text(stringResource(R.string.directory_picker_missing_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(stringResource(R.string.directory_picker_missing_body))
                    Text(
                        text = "${state.rootAlias}:/$missing",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = viewModel::createMissingAndPick,
                    enabled = !state.creating,
                ) {
                    Text(stringResource(R.string.directory_picker_create_and_select))
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissMissing) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@Composable
private fun DirectoryPickerContent(
    state: DirectoryPickerState,
    viewModel: DirectoryPickerViewModel,
    rootMenu: Boolean,
    onRootMenu: (Boolean) -> Unit,
    onNewFolder: () -> Unit,
    localStorageAction: (() -> Unit)?,
    modifier: Modifier = Modifier,
) {
    val root = state.roots.firstOrNull { it.id == state.rootId }
    Column(
        modifier = modifier
            .padding(horizontal = 20.dp)
            .padding(top = 20.dp, bottom = 12.dp),
    ) {
        Text(
            text = stringResource(R.string.directory_picker_title),
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
        )

        Spacer(Modifier.height(4.dp))

        RootSelector(
            root = root,
            state = state,
            expanded = rootMenu,
            onExpanded = onRootMenu,
            onSelect = viewModel::switchRoot,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(6.dp))

        BreadcrumbBar(
            state = state,
            viewModel = viewModel,
            modifier = Modifier.fillMaxWidth(),
        )

        Spacer(Modifier.height(10.dp))

        FolderList(
            state = state,
            viewModel = viewModel,
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f, fill = false)
                .heightIn(min = 96.dp, max = 320.dp),
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (!state.rootReadOnly) {
                TextButton(
                    onClick = onNewFolder,
                    enabled = !state.loading,
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.size(4.dp))
                    Text(stringResource(R.string.directory_picker_new))
                }
            }
            Spacer(Modifier.weight(1f))
            if (localStorageAction != null) {
                TextButton(
                    onClick = {
                        viewModel.close()
                        localStorageAction()
                    },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.local_files_action_authorize))
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.rootReadOnly) {
                Text(
                    text = stringResource(R.string.directory_picker_read_only),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier.weight(1f),
                )
            } else {
                Spacer(Modifier.weight(1f))
            }
            TextButton(
                onClick = viewModel::close,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.common_cancel))
            }
            Spacer(Modifier.size(8.dp))
            Button(
                onClick = { viewModel.confirm(state.path) },
                enabled = !state.loading && !state.checking && !state.creating &&
                    !state.rootReadOnly,
                modifier = Modifier.height(48.dp),
            ) {
                if (state.checking || state.creating) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(18.dp),
                        strokeWidth = 2.dp,
                    )
                } else {
                    Text(stringResource(R.string.directory_picker_select))
                }
            }
        }
    }
}

@Composable
private fun RootSelector(
    root: FileRoot?,
    state: DirectoryPickerState,
    expanded: Boolean,
    onExpanded: (Boolean) -> Unit,
    onSelect: (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(8.dp))
                .clickable { onExpanded(true) }
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (root != null) {
                RootAvatar(
                    root = root,
                    avatarUrl = null,
                    imageLoader = null,
                    size = 22.dp,
                )
            }
            Spacer(Modifier.size(8.dp))
            Text(
                text = state.rootAlias,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.size(2.dp))
            Icon(
                Icons.Filled.KeyboardArrowDown,
                contentDescription = stringResource(R.string.directory_picker_title),
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp),
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { onExpanded(false) }) {
            state.roots.filter { it.online != false }.forEach { item ->
                CompactDropdownMenuItem(
                    text = { Text(item.alias) },
                    onClick = {
                        onExpanded(false)
                        onSelect(item.id)
                    },
                    leadingIcon = {
                        RootAvatar(
                            root = item,
                            avatarUrl = null,
                            imageLoader = null,
                            size = 20.dp,
                        )
                    },
                    trailingIcon = if (item.id == state.rootId) {
                        {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    } else {
                        null
                    },
                )
            }
        }
    }
}

@Composable
private fun BreadcrumbBar(
    state: DirectoryPickerState,
    viewModel: DirectoryPickerViewModel,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            BreadcrumbSegment(
                label = state.rootAlias,
                current = state.path.isEmpty(),
                onClick = { viewModel.navigate("") },
            )
            val segments = state.path.split('/').filter { it.isNotEmpty() }
            segments.forEachIndexed { index, segment ->
                Text(
                    text = "/",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                BreadcrumbSegment(
                    label = segment,
                    current = index == segments.lastIndex,
                    onClick = {
                        viewModel.navigate(segments.take(index + 1).joinToString("/"))
                    },
                )
            }
            if (segments.isNotEmpty()) {
                Text(
                    text = "/",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun BreadcrumbSegment(
    label: String,
    current: Boolean,
    onClick: () -> Unit,
) {
    Text(
        text = label,
        style = MaterialTheme.typography.bodySmall,
        color = if (current) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.primary
        },
        maxLines = 1,
        modifier = Modifier
            .clickable(onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(horizontal = 4.dp, vertical = 12.dp),
    )
}

@Composable
private fun FolderList(
    state: DirectoryPickerState,
    viewModel: DirectoryPickerViewModel,
    modifier: Modifier = Modifier,
) {
    when {
        state.loading -> Box(
            modifier = modifier.heightIn(min = 96.dp),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator(modifier = Modifier.size(26.dp))
        }
        state.error != null -> Column(
            modifier = modifier
                .heightIn(min = 120.dp)
                .padding(16.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = state.error,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
            TextButton(
                onClick = viewModel::refresh,
                modifier = Modifier.heightIn(min = 48.dp),
            ) {
                Text(stringResource(R.string.common_retry))
            }
        }
        state.directories.isEmpty() -> Column(modifier = modifier) {
            if (state.path.isNotEmpty()) {
                ParentRow(onClick = viewModel::up)
            }
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 96.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = stringResource(R.string.directory_picker_empty),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }
        else -> Column(
            modifier = modifier.verticalScroll(rememberScrollState()),
        ) {
            if (state.path.isNotEmpty()) {
                ParentRow(onClick = viewModel::up)
            }
            state.directories.forEach { directory ->
                DirectoryRow(
                    entry = directory,
                    onClick = {
                        val path = if (state.path.isEmpty()) {
                            directory.name
                        } else {
                            "${state.path}/${directory.name}"
                        }
                        viewModel.navigate(path)
                    },
                )
            }
            if (state.nextCursor != null) {
                TextButton(
                    onClick = viewModel::loadMore,
                    enabled = !state.loadingMore,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp),
                ) {
                    if (state.loadingMore) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Text(stringResource(R.string.directory_picker_load_more))
                    }
                }
            }
        }
    }
}

@Composable
private fun ParentRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_file_folder),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.size(10.dp))
        Text(
            text = stringResource(R.string.directory_picker_parent),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun DirectoryRow(entry: FileEntry, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_file_folder),
            contentDescription = null,
            tint = fileIconColor(FileKind.Folder),
            modifier = Modifier.size(22.dp),
        )
        Spacer(Modifier.size(10.dp))
        Text(
            text = entry.name,
            style = MaterialTheme.typography.bodyMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
fun DirectoryField(
    label: String,
    rootAlias: String,
    path: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    OutlinedTextField(
        value = if (path.isEmpty()) "/" else "/$path",
        onValueChange = {},
        readOnly = true,
        enabled = enabled,
        label = { Text(label) },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
        trailingIcon = {
            IconButton(onClick = onClick, enabled = enabled) {
                Icon(
                    painter = painterResource(R.drawable.ic_file_folder),
                    contentDescription = stringResource(R.string.directory_picker_title),
                )
            }
        },
        supportingText = if (rootAlias.isNotEmpty()) {
            { Text(rootAlias) }
        } else {
            null
        },
    )
}
