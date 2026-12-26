package filehub.android.ui

import filehub.android.core.model.FileSort
import filehub.android.data.playback.AudioPlayerController
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import filehub.android.R
import filehub.android.core.model.BrowserViewMode
import filehub.android.core.model.FileKind
import filehub.android.core.model.FileRoot
import filehub.android.core.model.SortOrder
import filehub.android.data.SessionState
import filehub.android.data.api.VersionDto

@Composable
fun TabletBrowseScreen(
    session: SessionState,
    filesViewModel: FilesViewModel,
    usage: UsageUiState,
    serverVersion: VersionDto?,
    clientUpdate: ClientUpdateUiState?,
    theme: String,
    onToggleTheme: () -> Unit,
    imageLoader: coil3.ImageLoader? = null,
    onSearch: (Long?) -> Unit,
    onRetry: () -> Unit = {},
    onAddServer: () -> Unit = {},
    onReauth: (String) -> Unit = {},
    onPauseAudio: () -> Unit,
    onResumeAudio: () -> Unit,
    directoryPicker: DirectoryPickerViewModel,
    onOpenMy: () -> Unit,
    onOpenServerPicker: () -> Unit,
    onShares: () -> Unit,
    localDirectoryEnabled: Boolean = false,
    onOpenLocalDirectory: (() -> Unit)? = null,
    localFilesViewModel: LocalFilesViewModel,
    localRootActive: Boolean = false,
    onLocalRootActiveChange: (Boolean) -> Unit = {},
    audioController: AudioPlayerController,
) {
    val files by filesViewModel.state.collectAsStateWithLifecycle()
    val localState by localFilesViewModel.state.collectAsStateWithLifecycle()
    val active = session.active
    var createRequest by remember { mutableIntStateOf(0) }
    var localCreateRequest by remember { mutableIntStateOf(0) }
    var localPreviewOpen by remember { mutableStateOf(false) }
    val localSelecting = localRootActive && localState.selected.isNotEmpty()
    val selectionLocked = localSelecting || (!localRootActive && files.selectionMode)
    val textDocumentOpen = (localRootActive && localPreviewOpen) ||
        (!localRootActive && files.previewEntry?.let { entry ->
        !entry.isDir && (
            entry.kind == FileKind.Text ||
                entry.kind == FileKind.Code ||
                entry.kind == FileKind.Config ||
                entry.isMarkdown ||
                files.previewAsText
            )
    } == true)

    LaunchedEffect(active?.id, session.roots.map { it.id }, files.profile?.id, files.root?.id) {
        val profile = session.active ?: return@LaunchedEffect
        val current = filesViewModel.state.value
        val rootStillExists = session.roots.any { it.id == current.root?.id }
        if (current.profile?.id == profile.id && current.root != null && rootStillExists) {
            return@LaunchedEffect
        }
        val first = session.roots.firstOrNull { it.online != false }
            ?: session.roots.firstOrNull()
            ?: run {
                if (current.root != null) filesViewModel.clear()
                return@LaunchedEffect
            }
        filesViewModel.open(profile, first, "")
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val sidebarWidth = tabletSidebarWidth(maxWidth.value)
        val compactHeader = maxWidth < 900.dp
        Column(modifier = Modifier.fillMaxSize()) {
            TabletTopBar(
                session = session,
                files = files,
                onOpenServerPicker = onOpenServerPicker,
                onSearch = {
                    onSearch(if (files.root?.isRemote == true) null else files.root?.id)
                },
                onRefresh = {
                    if (localRootActive) {
                        localFilesViewModel.refresh()
                    } else if (files.root != null) {
                        filesViewModel.refresh()
                    } else {
                        onRetry()
                    }
                },
                selectionLocked = selectionLocked,
                documentOpen = textDocumentOpen,
                onViewChange = filesViewModel::setView,
                onSortChange = filesViewModel::setSort,
                theme = theme,
                onToggleTheme = onToggleTheme,
                imageLoader = imageLoader,
                onUpload = { createRequest++ },
                onOpenMy = onOpenMy,
                sidebarWidth = sidebarWidth,
                compact = compactHeader,
                localActive = localRootActive,
                localState = localState,
                onLocalSearch = localFilesViewModel::requestSearch,
                onLocalViewChange = localFilesViewModel::setView,
                onLocalSortChange = localFilesViewModel::setSort,
                onLocalUpload = { localCreateRequest++ },
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)),
            )
            Row(modifier = Modifier.weight(1f)) {
                TabletSidebar(
                    session = session,
                    selectedRootId = if (localRootActive) null else files.root?.id,
                    usage = usage,
                    serverVersion = serverVersion,
                    clientUpdate = clientUpdate,
                    imageLoader = imageLoader,
                    onOpenRoot = { root ->
                        localFilesViewModel.clearSelection()
                        filesViewModel.clearSelection()
                        onLocalRootActiveChange(false)
                        session.active?.let { profile -> filesViewModel.open(profile, root, "") }
                    },
                    selectionLocked = selectionLocked,
                    onShares = onShares,
                    width = sidebarWidth,
                    localDirectoryEnabled = localDirectoryEnabled,
                    localRootSelected = localRootActive,
                    onOpenLocalDirectory = onOpenLocalDirectory,
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    if (localRootActive) {
                        LocalFilesScreen(
                            viewModel = localFilesViewModel,
                            session = session,
                            directoryPicker = directoryPicker,
                            audioController = audioController,
                            embedded = true,
                            tabletMode = true,
                            createRequest = localCreateRequest,
                            onCreateRequestConsumed = { localCreateRequest = 0 },
                            onPauseAudio = onPauseAudio,
                            onResumeAudio = onResumeAudio,
                            onPreviewChange = { localPreviewOpen = it },
                            onRequestLocalPermission = onOpenLocalDirectory ?: {},
                            onBack = { onLocalRootActiveChange(false) },
                        )
                    } else when {
                        active == null && (session.loading || session.rootsLoading) -> TabletLoading()
                        active == null && session.error != null -> TabletEmpty(
                            title = session.error.orEmpty(),
                            body = stringResource(R.string.browse_no_server_body),
                            actionLabel = stringResource(R.string.browse_retry),
                            onAction = onRetry,
                        )
                        active == null -> TabletEmpty(
                            title = stringResource(R.string.browse_no_server_title),
                            body = stringResource(R.string.browse_no_server_body),
                            actionLabel = stringResource(R.string.servers_add),
                            onAction = onAddServer,
                        )
                        files.root == null && session.needsLogin -> TabletEmpty(
                            title = stringResource(R.string.servers_needs_login),
                            body = active.displayName,
                            actionLabel = stringResource(R.string.servers_reauth_title),
                            onAction = { onReauth(active.id) },
                        )
                        files.root == null && session.error != null -> TabletEmpty(
                            title = session.error.orEmpty(),
                            body = stringResource(R.string.column_empty_body),
                            actionLabel = stringResource(R.string.browse_retry),
                            onAction = onRetry,
                        )
                        files.root == null && session.rootsLoading -> TabletLoading()
                        files.root == null && session.roots.isEmpty() -> TabletEmpty(
                            title = stringResource(R.string.browse_no_roots),
                            body = stringResource(R.string.column_empty_body),
                            actionLabel = stringResource(R.string.common_refresh),
                            onAction = onRetry,
                        )
                        files.root == null -> TabletEmpty(
                            title = stringResource(R.string.column_empty_title),
                            body = stringResource(R.string.column_empty_body),
                            actionLabel = stringResource(R.string.servers_add),
                            onAction = onAddServer,
                        )
                        else -> FileBrowserScreen(
                            viewModel = filesViewModel,
                            roots = session.roots,
                            onSearch = onSearch,
                            onPauseAudio = onPauseAudio,
                            onResumeAudio = onResumeAudio,
                            directoryPicker = directoryPicker,
                            shell = ShellMode.Wide,
                            onOpenMy = onOpenMy,
                            onOpenLocalDirectory = onOpenLocalDirectory,
                            tabletMode = true,
                            tabletCreateRequest = createRequest,
                            onTabletCreateRequestConsumed = { createRequest = 0 },
                            onBack = {
                                if (files.path.isNotEmpty()) filesViewModel.goUp()
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TabletTopBar(
    session: SessionState,
    files: FileBrowserState,
    onOpenServerPicker: () -> Unit,
    onSearch: () -> Unit,
    onRefresh: () -> Unit = {},
    selectionLocked: Boolean = false,
    documentOpen: Boolean = false,
    onViewChange: (BrowserViewMode) -> Unit,
    onSortChange: (filehub.android.core.model.FileSort) -> Unit,
    theme: String,
    onToggleTheme: () -> Unit,
    imageLoader: coil3.ImageLoader? = null,
    onUpload: () -> Unit,
    onOpenMy: () -> Unit,
    sidebarWidth: Dp,
    compact: Boolean,
    localActive: Boolean = false,
    localState: LocalFilesUiState? = null,
    onLocalSearch: () -> Unit = {},
    onLocalViewChange: (BrowserViewMode) -> Unit = {},
    onLocalSortChange: (FileSort) -> Unit = {},
    onLocalUpload: () -> Unit = {},
) {
    val active = session.active
    val context = LocalContext.current
    val currentView = if (localActive) localState?.view ?: BrowserViewMode.List else files.view
    val currentSort = if (localActive) localState?.sort ?: FileSort.Name else files.sort
    val currentOrder = if (localActive) localState?.order ?: SortOrder.Asc else files.order
    val canSearch = !selectionLocked && !documentOpen && if (localActive) {
        localState?.ready == true
    } else {
        active != null
    }
    val canUpload = !selectionLocked && !documentOpen && if (localActive) {
        localState?.ready == true && localState.busy != true
    } else {
        files.root != null && !files.readOnly
    }
    val canRefresh = !selectionLocked && if (localActive) {
        localState?.ready == true && localState.busy != true
    } else {
        active != null
    }
    val searchAction = if (localActive) onLocalSearch else onSearch
    val viewAction = if (localActive) onLocalViewChange else onViewChange
    val sortAction = if (localActive) onLocalSortChange else onSortChange
    val uploadAction = if (localActive) onLocalUpload else onUpload
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .height(62.dp)
                .padding(end = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                modifier = Modifier
                    .width(sidebarWidth)
                    .clickable(enabled = !selectionLocked, onClick = onOpenServerPicker)
                    .padding(start = 16.dp, end = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                ServerIcon(
                    profile = active,
                    size = 28.dp,
                    corner = 8.dp,
                    imageLoader = imageLoader,
                )
                Spacer(Modifier.width(9.dp))
                Text(
                    text = active?.displayName ?: stringResource(
                        if (session.loading) R.string.server_loading else R.string.servers_empty_title,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                Icon(
                    Icons.Filled.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.server_picker_title),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }

            Row(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .widthIn(max = 560.dp)
                        .height(38.dp)
                        .clickable(enabled = canSearch, onClick = searchAction),
                    shape = RoundedCornerShape(50),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            Icons.Filled.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = stringResource(
                                if (localActive) R.string.local_files_search_hint else R.string.search_hint,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                ) {
                    Row {
                        ViewButton(
                            icon = R.drawable.ic_view_list,
                            selected = currentView == BrowserViewMode.List,
                            enabled = !selectionLocked && !documentOpen,
                            contentDescription = stringResource(R.string.file_view_list),
                            onClick = { viewAction(BrowserViewMode.List) },
                        )
                        ViewButton(
                            icon = R.drawable.ic_view_grid,
                            selected = currentView == BrowserViewMode.Grid,
                            enabled = !selectionLocked && !documentOpen,
                            contentDescription = stringResource(R.string.file_view_grid),
                            onClick = { viewAction(BrowserViewMode.Grid) },
                        )
                    }
                }
                SortChip(
                    sort = currentSort,
                    order = currentOrder,
                    remote = !localActive && files.root?.isRemote == true,
                    onSort = sortAction,
                    enabled = !selectionLocked && !documentOpen,
                )
                IconButton(onClick = onRefresh, enabled = canRefresh) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.common_refresh),
                    )
                }
                IconButton(onClick = onToggleTheme) {
                    Icon(
                        painter = painterResource(R.drawable.ic_theme),
                        contentDescription = stringResource(
                            if (theme == "dark") R.string.theme_light else R.string.theme_dark,
                        ),
                    )
                }
                if (compact) {
                    Button(
                        onClick = uploadAction,
                        enabled = canUpload,
                        modifier = Modifier.size(38.dp),
                        contentPadding = PaddingValues(0.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                        ),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_upload),
                            contentDescription = stringResource(R.string.transfer_upload_action),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else {
                    Button(
                        onClick = uploadAction,
                        enabled = canUpload,
                        modifier = Modifier.height(38.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                        ),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_upload),
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(R.string.transfer_upload_action))
                    }
                }
                val avatarUrl = active?.let(::profileAvatarUrl)
                Surface(
                    modifier = Modifier
                        .size(32.dp)
                        .clickable(onClick = onOpenMy),
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = active?.username?.take(1)?.uppercase().orEmpty(),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.Bold,
                        )
                        if (avatarUrl != null && imageLoader != null) {
                            coil3.compose.AsyncImage(
                                model = active?.let {
                                    avatarImageRequest(context, it, avatarUrl)
                                } ?: avatarUrl,
                                imageLoader = imageLoader,
                                contentDescription = null,
                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(CircleShape),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ViewButton(
    icon: Int,
    selected: Boolean,
    enabled: Boolean = true,
    contentDescription: String? = null,
    onClick: () -> Unit,
) {
    IconButton(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier
            .size(38.dp)
            .then(
                if (selected) {
                    Modifier.background(
                        MaterialTheme.colorScheme.primaryContainer,
                        RoundedCornerShape(8.dp),
                    )
                } else {
                    Modifier
                },
            ),
    ) {
        Icon(
            painter = painterResource(icon),
            contentDescription = contentDescription,
            tint = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.size(20.dp),
        )
    }
}

@Composable
private fun TabletSidebar(
    session: SessionState,
    selectedRootId: Long?,
    usage: UsageUiState,
    serverVersion: VersionDto?,
    clientUpdate: ClientUpdateUiState?,
    imageLoader: coil3.ImageLoader?,
    onOpenRoot: (FileRoot) -> Unit,
    onShares: () -> Unit,
    width: Dp,
    localDirectoryEnabled: Boolean = false,
    localRootSelected: Boolean = false,
    selectionLocked: Boolean = false,
    onOpenLocalDirectory: (() -> Unit)? = null,
) {
    Surface(
        modifier = Modifier
            .width(width)
            .fillMaxHeight(),
        color = MaterialTheme.colorScheme.background,
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            Box(modifier = Modifier.weight(1f)) {
                if (session.loading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    RootColumn(
                        roots = session.roots,
                        selectedRootId = selectedRootId,
                        enabled = !selectionLocked,
                        baseUrl = session.active?.baseUrl,
                        imageLoader = imageLoader,
                        onSelect = onOpenRoot,
                        localDirectoryEnabled = localDirectoryEnabled,
                        localRootSelected = localRootSelected,
                        onOpenLocalDirectory = onOpenLocalDirectory,
                    )
                }
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onShares)
                    .padding(horizontal = 22.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(
                    Icons.Filled.Share,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.sidebar_shares),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
            SidebarFooter(
                usage = usage,
                serverVersion = serverVersion,
                clientUpdate = clientUpdate,
            )
        }
    }
}

@Composable
private fun TabletLoading() {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator()
    }
}

@Composable
private fun TabletEmpty(
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = body,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (actionLabel != null && onAction != null) {
            Spacer(Modifier.height(16.dp))
            Button(onClick = onAction) {
                Text(actionLabel)
            }
        }
    }
}
