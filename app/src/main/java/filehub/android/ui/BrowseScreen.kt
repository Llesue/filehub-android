package filehub.android.ui

import filehub.android.data.playback.AudioPlayerController
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyColumn
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import filehub.android.R
import filehub.android.core.model.FileKind
import filehub.android.core.model.FileRoot
import filehub.android.data.SessionState
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import coil3.compose.SubcomposeAsyncImage

@Composable
fun BrowseScreen(
    state: SessionState,
    filesViewModel: FilesViewModel,
    onAddServer: () -> Unit,
    onReauth: (String) -> Unit = {},
    onRetry: () -> Unit,
    onSearch: (Long?) -> Unit,
    onPauseAudio: () -> Unit,
    onResumeAudio: () -> Unit,
    directoryPicker: DirectoryPickerViewModel,
    shell: ShellMode = ShellMode.Compact,
    onOpenDrawer: (() -> Unit)? = null,
    onOpenMy: (() -> Unit)? = null,
    onOpenServerPicker: (() -> Unit)? = null,
    onShares: () -> Unit = {},
    usage: UsageUiState = UsageUiState(),
    serverVersion: filehub.android.data.api.VersionDto? = null,
    clientUpdate: ClientUpdateUiState? = null,
    theme: String = "system",
    onToggleTheme: () -> Unit = {},
    imageLoader: coil3.ImageLoader? = null,
    localDirectoryEnabled: Boolean = false,
    onOpenLocalDirectory: (() -> Unit)? = null,
    localFilesViewModel: LocalFilesViewModel,
    localRootActive: Boolean = false,
    onLocalRootActiveChange: (Boolean) -> Unit = {},
    audioController: AudioPlayerController,
) {
    val active = state.active
    val files by filesViewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(active?.id) {
        val currentProfile = filesViewModel.state.value.profile
        if (currentProfile != null && (active == null || currentProfile.id != active.id)) {
            filesViewModel.release()
        }
    }

    LaunchedEffect(active?.id, active?.baseUrl) {
        val currentProfile = filesViewModel.state.value.profile
        if (active != null && currentProfile?.id == active.id) {
            filesViewModel.updateProfile(active)
            if (filesViewModel.state.value.error != null) {
                filesViewModel.retry()
            }
        }
    }

    if (shell == ShellMode.Wide) {
        TabletBrowseScreen(
            session = state,
            filesViewModel = filesViewModel,
            usage = usage,
            serverVersion = serverVersion,
            clientUpdate = clientUpdate,
            theme = theme,
            onToggleTheme = onToggleTheme,
            imageLoader = imageLoader,
            onSearch = onSearch,
            onRetry = onRetry,
            onAddServer = onAddServer,
            onReauth = onReauth,
            onPauseAudio = onPauseAudio,
            onResumeAudio = onResumeAudio,
            directoryPicker = directoryPicker,
            onOpenMy = { onOpenMy?.invoke() },
            onOpenServerPicker = { onOpenServerPicker?.invoke() },
            onShares = onShares,
            localDirectoryEnabled = localDirectoryEnabled,
            onOpenLocalDirectory = onOpenLocalDirectory,
            localFilesViewModel = localFilesViewModel,
            localRootActive = localRootActive,
            onLocalRootActiveChange = onLocalRootActiveChange,
            audioController = audioController,
        )
        return
    }

    if (shell == ShellMode.Landscape) {
        ColumnBrowserScreen(
            session = state,
            filesViewModel = filesViewModel,
            shell = shell,
            onRetryRoots = onRetry,
            onAddServer = onAddServer,
            onReauth = onReauth,
            onSearch = onSearch,
            onPauseAudio = onPauseAudio,
            onResumeAudio = onResumeAudio,
            directoryPicker = directoryPicker,
            onOpenMy = onOpenMy,
            onOpenServerPicker = onOpenServerPicker,
            onShares = onShares,
            usage = usage,
            serverVersion = serverVersion,
            clientUpdate = clientUpdate,
            imageLoader = imageLoader,
            localDirectoryEnabled = localDirectoryEnabled,
            onOpenLocalDirectory = onOpenLocalDirectory,
            localFilesViewModel = localFilesViewModel,
            localRootActive = localRootActive,
            onLocalRootActiveChange = onLocalRootActiveChange,
            audioController = audioController,
        )
        return
    }

    if (active == null) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (state.loading) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = stringResource(R.string.browse_no_server_title),
                        style = MaterialTheme.typography.titleLarge,
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = stringResource(R.string.browse_no_server_body),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Spacer(Modifier.height(24.dp))
                    Button(onClick = onAddServer) {
                        Icon(Icons.Filled.Add, contentDescription = null)
                        Spacer(Modifier.size(8.dp))
                        Text(stringResource(R.string.servers_add))
                    }
                }
            }
            onOpenDrawer?.let { open ->
                IconButton(
                    onClick = open,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp),
                ) {
                    Icon(
                        Icons.Filled.Menu,
                        contentDescription = stringResource(R.string.nav_menu),
                    )
                }
            }
        }
        return
    }

    val root = files.root
    if (root != null) {
        FileBrowserScreen(
            viewModel = filesViewModel,
            roots = state.roots,
            onSearch = onSearch,
            onPauseAudio = onPauseAudio,
            onResumeAudio = onResumeAudio,
            directoryPicker = directoryPicker,
            shell = shell,
            onOpenMy = onOpenMy,
            onOpenLocalDirectory = onOpenLocalDirectory,
            onBack = {
                if (files.path.isEmpty()) {
                    filesViewModel.clear()
                } else {
                    filesViewModel.goUp()
                }
            },
        )
        return
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
    Column(
        modifier = Modifier
            .widthIn(max = 1320.dp)
            .fillMaxSize(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 12.dp, top = 20.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            onOpenDrawer?.let { open ->
                IconButton(onClick = open) {
                    Icon(
                        Icons.Filled.Menu,
                        contentDescription = stringResource(R.string.nav_menu),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.browse_locations),
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = active.displayName,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(onClick = { onSearch(null) }) {
                Icon(Icons.Filled.Search, contentDescription = null)
            }
            IconButton(onClick = onRetry) {
                Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.common_refresh))
            }
            if (shell == ShellMode.Wide) {
                onOpenMy?.let { open ->
                    IconButton(onClick = open) {
                        Icon(
                            Icons.Filled.Person,
                            contentDescription = stringResource(R.string.tab_my),
                        )
                    }
                }
            }
        }

        if (state.rootsLoading) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        when {
            state.needsLogin -> CenteredMessage(
                title = stringResource(R.string.servers_needs_login),
                action = {
                    Button(
                        onClick = {
                            val id = state.active?.id
                            if (id != null) onReauth(id) else onAddServer()
                        },
                    ) {
                        Text(stringResource(R.string.servers_reauth_title))
                    }
                },
            )
            state.error != null -> CenteredMessage(
                title = state.error.orEmpty(),
                action = {
                    Button(onClick = onRetry) {
                        Text(stringResource(R.string.browse_retry))
                    }
                },
            )
            state.rootsLoading && state.roots.isEmpty() -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator()
            }
            state.roots.isEmpty() && !localDirectoryEnabled -> CenteredMessage(
                title = stringResource(R.string.browse_no_roots),
                action = {
                    Button(onClick = onRetry) {
                        Text(stringResource(R.string.common_refresh))
                    }
                },
            )
            else -> RootGrid(
                roots = state.roots,
                baseUrl = active?.baseUrl,
                imageLoader = imageLoader,
                localDirectoryEnabled = localDirectoryEnabled,
                onOpenLocalDirectory = onOpenLocalDirectory,
                onOpen = { item -> filesViewModel.open(profile = active, root = item) },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
        }
    }
    }
}

@Composable
internal fun RootGrid(
    roots: List<FileRoot>,
    modifier: Modifier = Modifier,
    baseUrl: String? = null,
    imageLoader: ImageLoader? = null,
    localDirectoryEnabled: Boolean = false,
    onOpenLocalDirectory: (() -> Unit)? = null,
    onOpen: (FileRoot) -> Unit,
) {
    val context = LocalContext.current
    val offlineHint = stringResource(R.string.browse_root_offline_toast)
    var offlineExpanded by remember { mutableStateOf(false) }
    val groups = rootGroups(roots)
    val online = groups.online
    val offline = groups.offline
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(bottom = 24.dp),
    ) {
        if (localDirectoryEnabled && onOpenLocalDirectory != null) {
            item(key = "local-directory") {
                LocalDirectoryRow(onClick = onOpenLocalDirectory)
            }
        }
        items(online, key = { "root-${it.id}" }) { item ->
            RootListRow(
                root = item,
                avatarUrl = remoteAvatarUrl(baseUrl, item),
                imageLoader = imageLoader,
                onClick = { onOpen(item) },
            )
        }
        if (offline.isNotEmpty()) {
            item(key = "offline-header") {
                OfflineGroupHeader(
                    count = offline.size,
                    expanded = offlineExpanded,
                    onToggle = { offlineExpanded = !offlineExpanded },
                )
            }
            if (offlineExpanded) {
                items(offline, key = { "offline-${it.id}" }) { item ->
                    RootListRow(
                        root = item,
                        dimmed = true,
                        avatarUrl = remoteAvatarUrl(baseUrl, item),
                        imageLoader = imageLoader,
                        onClick = { Toast.makeText(context, offlineHint, Toast.LENGTH_SHORT).show() },
                    )
                }
            }
        }
    }
}

@Composable
private fun LocalDirectoryRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_storage),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(36.dp),
        )
        Spacer(Modifier.size(12.dp))
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = stringResource(R.string.local_storage_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            Badge(stringResource(R.string.local_storage_badge))
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun RootListRow(
    root: FileRoot,
    onClick: () -> Unit,
    dimmed: Boolean = false,
    avatarUrl: String? = null,
    imageLoader: ImageLoader? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (dimmed) 0.45f else 1f)
            .heightIn(min = 56.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RootAvatar(root = root, avatarUrl = avatarUrl, imageLoader = imageLoader)
        Spacer(Modifier.size(12.dp))
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = root.alias,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            if (root.readOnly) Badge(stringResource(R.string.browse_root_read_only))
            if (root.isRemote) Badge(stringResource(R.string.browse_root_remote))
            if (root.isRemote) {
                when (root.online) {
                    true -> Unit
                    false -> StatusBadge(
                        text = stringResource(R.string.browse_root_offline),
                        color = MaterialTheme.colorScheme.error,
                    )
                    null -> Badge(stringResource(R.string.browse_root_unknown))
                }
            }
        }
        Icon(
            Icons.AutoMirrored.Filled.KeyboardArrowRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun OfflineGroupHeader(
    count: Int,
    expanded: Boolean,
    onToggle: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            if (expanded) Icons.Filled.KeyboardArrowUp else Icons.Filled.KeyboardArrowDown,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = stringResource(R.string.browse_offline_group, count),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun RootCard(
    root: FileRoot,
    onClick: () -> Unit,
    borderless: Boolean = false,
    dimmed: Boolean = false,
    avatarUrl: String? = null,
    imageLoader: ImageLoader? = null,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .alpha(if (dimmed) 0.45f else 1f)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = if (borderless) Color.Transparent else MaterialTheme.colorScheme.surface,
        border = if (borderless) null else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
        },
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RootAvatar(root = root, avatarUrl = avatarUrl, imageLoader = imageLoader)
            Spacer(Modifier.size(12.dp))
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(
                    text = root.alias,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false),
                )
                if (root.readOnly) Badge(stringResource(R.string.browse_root_read_only))
                if (root.isRemote) Badge(stringResource(R.string.browse_root_remote))
                if (root.isRemote) {
                    when (root.online) {
                        // Online roots are the normal case and are not announced;
                        // offline roots are grouped separately.
                        true -> Unit
                        false -> StatusBadge(
                            text = stringResource(R.string.browse_root_offline),
                            color = MaterialTheme.colorScheme.error,
                        )
                        null -> Badge(stringResource(R.string.browse_root_unknown))
                    }
                }
            }
            Text(text = "›", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun Badge(text: String) {
    StatusBadge(text = text, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun StatusBadge(text: String, color: Color) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(6.dp),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = color,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun CenteredMessage(
    title: String,
    action: (@Composable () -> Unit)?,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (action != null) {
            Spacer(Modifier.height(16.dp))
            action()
        }
    }
}
