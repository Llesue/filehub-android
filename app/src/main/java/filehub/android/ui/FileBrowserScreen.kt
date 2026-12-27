package filehub.android.ui

import filehub.android.data.sync.LocalFolderAccess
import filehub.android.data.local.isLocalStorageRootId
import filehub.android.data.local.LocalBrowserFsFactory
import filehub.android.FileHubApplication
import android.Manifest
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import android.text.format.Formatter
import coil3.ImageLoader
import coil3.compose.AsyncImage
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Surface
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.focusable
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import filehub.android.BuildConfig
import java.io.File
import filehub.android.R
import filehub.android.core.model.BrowserViewMode
import filehub.android.core.model.FileEntry
import filehub.android.core.model.supportsServerVersion
import filehub.android.core.model.ServerProfile
import filehub.android.core.model.FileRoot
import filehub.android.core.model.FileKind
import filehub.android.core.model.FileSort
import filehub.android.core.model.SortOrder
import kotlinx.coroutines.flow.first
import filehub.android.ui.theme.FileHubFileBlue
import filehub.android.ui.theme.FileHubFileBrown
import filehub.android.ui.theme.FileHubFileCyan
import filehub.android.ui.theme.FileHubFileGray
import filehub.android.ui.theme.FileHubFileOrange
import filehub.android.ui.theme.FileHubFilePurple
import filehub.android.ui.theme.FileHubFileRed
import filehub.android.ui.theme.FileHubFileTeal

private data class PendingTransfer(
    val move: Boolean,
    val rootId: Long,
    val path: String,
    val rootAlias: String,
    val targets: List<FileEntry>?,
    val count: Int,
    val allowPreserveMtime: Boolean,
    val initialPreserveMtime: Boolean,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FileBrowserScreen(
    viewModel: FilesViewModel,
    roots: List<FileRoot>,
    onSearch: (Long?) -> Unit,
    onPauseAudio: () -> Unit,
    onResumeAudio: () -> Unit,
    directoryPicker: DirectoryPickerViewModel,
    shell: ShellMode = ShellMode.Compact,
    onOpenMy: (() -> Unit)? = null,
    columnMode: Boolean = false,
    tabletMode: Boolean = false,
    tabletCreateRequest: Int = 0,
    onTabletCreateRequestConsumed: (() -> Unit)? = null,
    columnHeaderVisible: Boolean = true,
    onColumnHeaderScroll: ((Int) -> Unit)? = null,
    onColumnBack: (() -> Unit)? = null,
    onEnterDirectory: ((FileEntry) -> Unit)? = null,
    onOpenLocalDirectory: (() -> Unit)? = null,
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refreshOnResume()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val compact = shell == ShellMode.Compact
    val imageLoader by viewModel.imageLoader.collectAsStateWithLifecycle()
    val pickerState by directoryPicker.state.collectAsStateWithLifecycle()
    val browserFocus = remember { FocusRequester() }
    var newFolder by remember { mutableStateOf(false) }
    var newFile by remember { mutableStateOf(false) }
    var renameEntry by remember { mutableStateOf<FileEntry?>(null) }
    var moreSheet by remember { mutableStateOf(false) }
    var createSheet by remember { mutableStateOf(false) }
    var transferMove by remember { mutableStateOf(true) }
    var transferTargets by remember { mutableStateOf<List<FileEntry>?>(null) }
    var zipDialog by remember { mutableStateOf(false) }
    var zipTargets by remember { mutableStateOf<List<FileEntry>?>(null) }
    var contextEntry by remember { mutableStateOf<FileEntry?>(null) }
    var imageMenu by remember { mutableStateOf(false) }
    var pendingTransfer by remember { mutableStateOf<PendingTransfer?>(null) }
    LaunchedEffect(state.path) {
        contextEntry = null
    }
    LaunchedEffect(tabletCreateRequest) {
        if (tabletMode && tabletCreateRequest > 0) {
            val current = viewModel.state.value
            val entry = current.previewEntry
            val textOpen = entry != null && !entry.isDir && (
                entry.kind == FileKind.Text ||
                    entry.kind == FileKind.Code ||
                    entry.kind == FileKind.Config ||
                    entry.isMarkdown ||
                    current.previewAsText
                )
            if (!textOpen) createSheet = true
            onTabletCreateRequestConsumed?.invoke()
        }
    }
    LaunchedEffect(Unit) {
        browserFocus.requestFocus()
    }
    val context = LocalContext.current
    val appContext = context.applicationContext as FileHubApplication
    val localStorageEnabled by appContext.container.settingsStore.localDirectoryEnabled
        .collectAsStateWithLifecycle(initialValue = false)
    val localStorageSafUri by appContext.container.settingsStore.localDirectorySafUri
        .collectAsStateWithLifecycle(initialValue = "")
    val localStorageAvailable = localStorageEnabled && if (!LocalFolderAccess.canUseFileAccess()) {
        localStorageSafUri.isNotBlank() &&
            LocalBrowserFsFactory.hasPersistedPermission(context, localStorageSafUri)
    } else {
        LocalFolderAccess.hasFileAccess(context)
    }
    var cameraUri by remember { mutableStateOf<Uri?>(null) }
    var cameraFile by remember { mutableStateOf<File?>(null) }
    var cameraTargetPath by remember { mutableStateOf<String?>(null) }
    var cameraError by remember { mutableStateOf<String?>(null) }
    val cameraUnavailable = stringResource(R.string.camera_unavailable)

    val notificationPermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }
    val storagePermission = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (Build.VERSION.SDK_INT <= 28 &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.WRITE_EXTERNAL_STORAGE) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            storagePermission.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
    }
    val filePicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            requestNotificationPermission()
            viewModel.enqueueUploads(uris)
        }
    }
    val mediaPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments(),
    ) { uris ->
        if (uris.isNotEmpty()) {
            requestNotificationPermission()
            viewModel.enqueueUploads(uris)
        }
    }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { ok ->
        if (ok) {
            requestNotificationPermission()
            val takenAt = cameraFile?.lastModified()?.takeIf { it > 0 }?.div(1000)
            cameraUri?.let {
                viewModel.enqueueUploads(
                    listOf(it),
                    directory = cameraTargetPath,
                    mtime = takenAt,
                )
            }
        } else {
            cameraFile?.delete()
        }
        cameraFile = null
        cameraUri = null
        cameraTargetPath = null
    }

    fun openDirectoryPicker(targets: List<FileEntry>? = null) {
        val current = state
        val root = current.root ?: return
        val selected = targets ?: current.entries.filter { it.name in current.selected }
        transferTargets = targets
        val excluded = selected.filter { it.isDir }.map { entry ->
            if (current.path.isEmpty()) entry.name else "${current.path}/${entry.name}"
        }
        directoryPicker.open(
            roots = roots,
            initialRootId = root.id,
            initialPath = current.path,
            mode = DirectoryPickerMode.MoveCopy,
            excludeRootId = root.id,
            excludePaths = excluded,
            showPreserveMtime = supportsServerVersion(
                current.profile?.serverVersion,
                "0.3.0",
            ),
            allowLocalStorage = localStorageAvailable,
        )
    }

    fun takePhoto() {
        val file = File(context.cacheDir, "camera-${System.currentTimeMillis()}.jpg")
        val uri = FileProvider.getUriForFile(context, "${BuildConfig.APPLICATION_ID}.files", file)
        cameraFile = file
        cameraUri = uri
        cameraTargetPath = state.path
        runCatching { cameraLauncher.launch(uri) }
            .onFailure { cameraError = cameraUnavailable }
    }

    fun openEntry(entry: FileEntry) {
        if (!entry.readable) {
            viewModel.showPermissionDenied()
            return
        }
        when (entry.kind) {
            FileKind.Audio -> {
                requestNotificationPermission()
                viewModel.requestAudioPlay(entry)
            }
            FileKind.Video -> {
                onPauseAudio()
                viewModel.enter(entry)
            }
            else -> {
                if (entry.isDir && onEnterDirectory != null) {
                    onEnterDirectory(entry)
                } else {
                    viewModel.enter(entry)
                }
            }
        }
    }

    BackHandler(
        enabled = state.selectedEntry == null &&
            state.previewEntry == null &&
            state.deletePreview == null &&
            !newFolder && !newFile && renameEntry == null &&
            !(tabletMode && state.path.isEmpty() && !state.selectionMode),
    ) {
        if (state.selectionMode) {
            moreSheet = false
            viewModel.clearSelection()
        } else {
            onBack()
        }
    }
    val selectedEntries = state.entries.filter { it.name in state.selected }
    val singleSelected = selectedEntries.singleOrNull()
    val remoteOps = state.root?.isRemote != true ||
        supportsServerVersion(state.profile?.serverVersion, "0.2.12")
    val canDownload = selectedEntries.any { !it.isDir && it.readable }
    val canZip = !state.readOnly &&
        selectedEntries.size > 1 &&
        selectedEntries.all { it.readable } &&
        (state.root?.isRemote != true || remoteOps)
    val canExtract = singleSelected != null && !singleSelected.isDir &&
        singleSelected.name.endsWith(".zip", ignoreCase = true) &&
        singleSelected.writable &&
        !state.readOnly &&
        (state.root?.isRemote != true || remoteOps)
    val canOpenAsText = singleSelected != null && !singleSelected.isDir &&
        singleSelected.readable && singleSelected.kind == FileKind.File
    val canShare = selectedEntries.isNotEmpty() &&
        selectedEntries.size <= 100 &&
        (selectedEntries.size == 1 || selectedEntries.none { it.isDir }) &&
        selectedEntries.all { it.readable } &&
        (state.root?.isRemote != true || (remoteOps && selectedEntries.size == 1))
    val canMoveSelection = !state.readOnly &&
        selectedEntries.isNotEmpty() &&
        selectedEntries.all { it.writable && it.canDelete }
    val canDeleteSelection = !state.readOnly &&
        selectedEntries.isNotEmpty() &&
        selectedEntries.all { it.canDelete }

    val textEntry = state.previewEntry?.takeIf { entry ->
        !entry.isDir && (
            entry.kind == FileKind.Text ||
                entry.kind == FileKind.Code ||
                entry.kind == FileKind.Config ||
                entry.isMarkdown ||
                state.previewAsText
            )
    }
    if (!columnMode && textEntry != null) {
        val profile = state.profile
        val root = state.root
        if (profile != null && root != null) {
            val path = if (state.path.isEmpty()) textEntry.name else "${state.path}/${textEntry.name}"
            val text = state.textPreview
            if (text != null) {
                DocumentHost(
                    profile = profile,
                    root = root,
                    path = path,
                    entry = textEntry,
                    initialText = text,
                    session = state.previewSession,
                    onClose = viewModel::closePreview,
                    onSaved = viewModel::refresh,
                    allowEditing = textEntry.writable && !state.readOnly,
                    markdownImages = viewModel.markdownImageContext(textEntry, path),
                    onOpenLink = viewModel::openMarkdownTarget,
                    dockOutline = tabletMode,
                )
            } else {
                DocumentLoading(
                    name = textEntry.name,
                    loading = state.previewLoading,
                    error = state.previewError,
                    onClose = viewModel::closePreview,
                    onRetry = { viewModel.reloadPreviewText(state.previewEncoding) },
                )
            }
            return
        }
    }

    BrowserPageSurface {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .focusRequester(browserFocus)
                .focusable()
            .onPreviewKeyEvent { event ->
                val target = singleSelected
                if (
                    event.type == KeyEventType.KeyDown &&
                    event.key == Key.F2 &&
                    target != null &&
                    target.writable &&
                    !state.readOnly &&
                    state.previewEntry == null &&
                    state.selectedEntry == null &&
                    state.deletePreview == null &&
                    renameEntry == null &&
                    !newFolder &&
                    !newFile
                ) {
                    renameEntry = target
                    true
                } else {
                    false
                }
            },
    ) {
        AnimatedVisibility(
            visible = if (tabletMode) {
                state.selectionMode
            } else if (columnMode) {
                true
            } else {
                compact || state.selectionMode || columnHeaderVisible
            },
            enter = slideInVertically(tween(180)) { -it } + fadeIn(tween(140)),
            exit = slideOutVertically(tween(180)) { -it } + fadeOut(tween(120)),
        ) {
        if (compact) {
            BrowserCompactHeader(
                selectionMode = state.selectionMode,
                selectedCount = state.selected.size,
                onCloseSelection = viewModel::clearSelection,
                onSelectAll = viewModel::selectAll,
                onBack = onBack,
                title = state.root?.alias.orEmpty(),
                subtitle = if (state.readOnly) {
                    stringResource(R.string.file_read_only_reason)
                } else {
                    null
                },
                onSearch = if (state.root?.isRemote != true) {
                    { onSearch(state.root?.id) }
                } else {
                    null
                },
                view = state.view,
                onToggleView = {
                    viewModel.setView(
                        if (state.view == BrowserViewMode.List) {
                            BrowserViewMode.Grid
                        } else {
                            BrowserViewMode.List
                        },
                    )
                },
                sort = state.sort,
                order = state.order,
                sortRemote = state.root?.isRemote == true,
                onSort = viewModel::setSort,
                onRefresh = viewModel::refresh,
            )
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 8.dp, top = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (state.selectionMode) {
                    BrowserSelectionHeader(
                        count = state.selected.size,
                        onClose = viewModel::clearSelection,
                        onSelectAll = viewModel::selectAll,
                    )
                } else {
                    BrowserColumnToolbar(
                        title = state.path.substringAfterLast('/')
                            .ifEmpty { state.root?.alias.orEmpty() },
                        onBack = onColumnBack,
                        onSearch = if (state.root?.isRemote != true) {
                            { onSearch(state.root?.id) }
                        } else {
                            null
                        },
                        view = state.view,
                        onToggleView = {
                            viewModel.setView(
                                if (state.view == BrowserViewMode.List) {
                                    BrowserViewMode.Grid
                                } else {
                                    BrowserViewMode.List
                                },
                            )
                        },
                        sort = state.sort,
                        order = state.order,
                        sortRemote = state.root?.isRemote == true,
                        onSort = viewModel::setSort,
                        onCreate = if (!state.readOnly) {
                            { createSheet = true }
                        } else {
                            null
                        },
                        trailing = if (shell == ShellMode.Wide) {
                            onOpenMy?.let { open ->
                                {
                                    IconButton(onClick = open) {
                                        Icon(
                                            Icons.Filled.Person,
                                            contentDescription = stringResource(R.string.tab_my),
                                        )
                                    }
                                }
                            }
                        } else {
                            null
                        },
                    )
                }
            }
        }
        }

        if (compact) {
            Breadcrumb(
                path = state.path,
                onNavigate = viewModel::navigateTo,
            )
        } else if (tabletMode) {
            ThinBreadcrumb(
                rootName = state.root?.alias.orEmpty(),
                path = state.path,
                onNavigate = viewModel::navigateTo,
            )
        }

        if (state.selectionMode && !compact) {
            SelectionBar(
                count = state.selected.size,
                showShare = canShare,
                showMove = canMoveSelection,
                showDelete = canDeleteSelection,
                onMove = {
                    transferMove = true
                    openDirectoryPicker()
                },
                onDelete = viewModel::requestDeleteSelected,
                onShare = viewModel::openShareSelection,
                onMore = { moreSheet = true },
            )
        }

        cameraError?.let { message ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                    )
                    IconButton(onClick = { cameraError = null }) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        }

        state.activeJobs.firstOrNull()?.let { job ->
            JobProgressBar(job = job, onCancel = { viewModel.cancelJob(job.id) })
        }

        state.operationError?.let { message ->
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                color = MaterialTheme.colorScheme.errorContainer,
                shape = RoundedCornerShape(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp),
                    )
                    IconButton(onClick = viewModel::clearOperationError) {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                        )
                    }
                }
            }
        }

        if (state.loading && state.entries.isNotEmpty()) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            Spacer(Modifier.height(1.dp))
        }

        val listState = rememberLazyListState()
        val gridState = rememberLazyGridState()
        val tabletListState = rememberLazyListState()
        val currentPath by rememberUpdatedState(state.path)

        LaunchedEffect(listState) {
            if (tabletMode) return@LaunchedEffect
            var lastHeaderIndex = 0
            var lastHeaderOffset = 0
            snapshotFlow {
                Triple(
                    listState.firstVisibleItemIndex,
                    listState.firstVisibleItemScrollOffset,
                    listState.isScrollInProgress,
                )
            }.collect { (index, offset, scrolling) ->
                viewModel.reportScroll(
                    path = currentPath,
                    view = BrowserViewMode.List,
                    index = index,
                    offset = offset.coerceAtLeast(0),
                    persist = !scrolling,
                )
                if (columnMode && scrolling) {
                    val direction = when {
                        index == 0 && offset == 0 -> -1
                        index > lastHeaderIndex ||
                            (index == lastHeaderIndex && offset > lastHeaderOffset) -> 1
                        index < lastHeaderIndex ||
                            (index == lastHeaderIndex && offset < lastHeaderOffset) -> -1
                        else -> 0
                    }
                    if (direction != 0) onColumnHeaderScroll?.invoke(direction)
                }
                lastHeaderIndex = index
                lastHeaderOffset = offset
            }
        }
        LaunchedEffect(tabletListState) {
            if (!tabletMode) return@LaunchedEffect
            var lastHeaderIndex = 0
            var lastHeaderOffset = 0
            snapshotFlow {
                Triple(
                    tabletListState.firstVisibleItemIndex,
                    tabletListState.firstVisibleItemScrollOffset,
                    tabletListState.isScrollInProgress,
                )
            }.collect { (index, offset, scrolling) ->
                viewModel.reportScroll(
                    path = currentPath,
                    view = BrowserViewMode.List,
                    index = index,
                    offset = offset.coerceAtLeast(0),
                    persist = !scrolling,
                )
                if (scrolling) {
                    val direction = when {
                        index == 0 && offset == 0 -> -1
                        index > lastHeaderIndex ||
                            (index == lastHeaderIndex && offset > lastHeaderOffset) -> 1
                        index < lastHeaderIndex ||
                            (index == lastHeaderIndex && offset < lastHeaderOffset) -> -1
                        else -> 0
                    }
                    if (direction != 0) onColumnHeaderScroll?.invoke(direction)
                }
                lastHeaderIndex = index
                lastHeaderOffset = offset
            }
        }
        LaunchedEffect(gridState) {
            var lastHeaderIndex = 0
            var lastHeaderOffset = 0
            snapshotFlow {
                Triple(
                    gridState.firstVisibleItemIndex,
                    gridState.firstVisibleItemScrollOffset,
                    gridState.isScrollInProgress,
                )
            }.collect { (index, offset, scrolling) ->
                viewModel.reportScroll(
                    path = currentPath,
                    view = BrowserViewMode.Grid,
                    index = index,
                    offset = offset.coerceAtLeast(0),
                    persist = !scrolling,
                )
                if (columnMode && scrolling) {
                    val direction = when {
                        index == 0 && offset == 0 -> -1
                        index > lastHeaderIndex ||
                            (index == lastHeaderIndex && offset > lastHeaderOffset) -> 1
                        index < lastHeaderIndex ||
                            (index == lastHeaderIndex && offset < lastHeaderOffset) -> -1
                        else -> 0
                    }
                    if (direction != 0) onColumnHeaderScroll?.invoke(direction)
                }
                lastHeaderIndex = index
                lastHeaderOffset = offset
            }
        }
        LaunchedEffect(state.path, state.view, state.restore, state.entries.size) {
            val target = state.restore ?: return@LaunchedEffect
            if (state.entries.isEmpty()) return@LaunchedEffect
            val max = state.entries.lastIndex
            val index = target.index.coerceIn(0, max)
            when {
                target.view == BrowserViewMode.List && state.view == BrowserViewMode.List -> {
                    if (tabletMode) {
                        tabletListState.scrollToItem(index, target.offset.coerceAtLeast(0))
                    } else {
                        listState.scrollToItem(index, target.offset.coerceAtLeast(0))
                    }
                    viewModel.consumeRestore()
                }
                target.view == BrowserViewMode.Grid && state.view == BrowserViewMode.Grid -> {
                    gridState.scrollToItem(index, target.offset.coerceAtLeast(0))
                    viewModel.consumeRestore()
                }
            }
        }

        LaunchedEffect(
            state.previewEntry?.name,
            state.previewEntry?.modified,
            state.view,
            state.entries.size,
        ) {
            val preview = state.previewEntry ?: return@LaunchedEffect
            if (preview.kind != FileKind.Image && preview.kind != FileKind.Video) {
                return@LaunchedEffect
            }
            val index = state.entries.indexOfFirst {
                it.name == preview.name && it.modified == preview.modified
            }
            if (index < 0) return@LaunchedEffect
            when {
                state.view == BrowserViewMode.List && tabletMode -> {
                    if (tabletListState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                        tabletListState.scrollToItem(index)
                    }
                }
                state.view == BrowserViewMode.List -> {
                    if (listState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                        listState.scrollToItem(index)
                    }
                }
                else -> {
                    if (gridState.layoutInfo.visibleItemsInfo.none { it.index == index }) {
                        gridState.scrollToItem(index)
                    }
                }
            }
        }

        Box(modifier = Modifier.weight(1f)) {
            when {
                state.loginRequired -> StatusMessage(
                    icon = Icons.Filled.Warning,
                    title = stringResource(R.string.file_login_required),
                )
                state.error != null && state.entries.isEmpty() -> StatusMessage(
                    icon = Icons.Filled.Warning,
                    title = state.error.orEmpty(),
                    body = stringResource(R.string.file_error_body),
                    actionLabel = stringResource(R.string.common_retry),
                    onAction = viewModel::retry,
                )
                state.loading && state.entries.isEmpty() -> BrowserSkeleton(state.view)
                state.entries.isEmpty() -> BrowserEmptyState(
                    onAction = if (!state.readOnly) ({ createSheet = true }) else null,
                )
                else -> Column(modifier = Modifier.fillMaxSize()) {
                    if (state.offline) {
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = stringResource(R.string.file_offline_cached),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = viewModel::retry) {
                                    Text(stringResource(R.string.common_retry))
                                }
                            }
                        }
                    } else {
                        state.error?.let { message ->
                            Surface(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 4.dp),
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.errorContainer,
                            ) {
                                Row(
                                    modifier = Modifier.padding(start = 12.dp, end = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = message,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onErrorContainer,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                    )
                                    TextButton(onClick = viewModel::retry) {
                                        Text(stringResource(R.string.common_retry))
                                    }
                                }
                            }
                        }
                    }
                    BrowserPullRefresh(
                        isRefreshing = state.refreshing,
                        onRefresh = viewModel::refresh,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                    ) {
                        if (state.view == BrowserViewMode.List) {
                            BrowserList(
                                state = if (tabletMode) tabletListState else listState,
                                compact = compact,
                                card = tabletMode,
                            ) {
                                items(
                                    state.entries,
                                    key = { it.name + it.modified + it.size },
                                ) { entry ->
                                    FileCard(
                                        entry = entry,
                                        imageLoader = imageLoader,
                                        thumbnailUrl = viewModel.thumbnailUrl(entry),
                                        selected = entry.name in state.selected,
                                        selectionMode = state.selectionMode,
                                        card = tabletMode,
                                        onEntry = { openEntry(entry) },
                                        onToggle = { viewModel.toggleSelection(entry) },
                                        dirSizeState = viewModel.dirSizeState(entry),
                                        onRequestDirSize = { viewModel.requestDirSize(entry) },
                                        onMore = if (tabletMode) {
                                            { contextEntry = entry }
                                        } else {
                                            null
                                        },
                                        contextMenuExpanded = tabletMode &&
                                            contextEntry?.name == entry.name &&
                                            contextEntry?.modified == entry.modified,
                                        onDismissContextMenu = { contextEntry = null },
                                        contextMenu = if (tabletMode) {
                                            {
                                                BrowserContextAction(
                                                    text = stringResource(R.string.context_details),
                                                    onClick = {
                                                        contextEntry = null
                                                        viewModel.showDetails(entry)
                                                    },
                                                )
                                                if (!entry.isDir && entry.readable) {
                                                    BrowserContextAction(
                                                        text = stringResource(R.string.transfer_download_action),
                                                        onClick = {
                                                            contextEntry = null
                                                            requestNotificationPermission()
                                                            viewModel.enqueueDownload(entry)
                                                        },
                                                    )
                                                }
                                                if (entry.readable &&
                                                    (state.root?.isRemote != true || remoteOps)
                                                ) {
                                                    if (!state.readOnly) {
                                                        BrowserContextAction(
                                                            text = stringResource(R.string.context_zip),
                                                            onClick = {
                                                                contextEntry = null
                                                                zipTargets = listOf(entry)
                                                                zipDialog = true
                                                            },
                                                        )
                                                    }
                                                    BrowserContextAction(
                                                        text = stringResource(R.string.file_action_share),
                                                        onClick = {
                                                            contextEntry = null
                                                            viewModel.openShare(entry)
                                                        },
                                                    )
                                                }
                                                if (!state.readOnly && entry.writable) {
                                                    BrowserContextAction(
                                                        text = stringResource(R.string.action_rename),
                                                        onClick = {
                                                            contextEntry = null
                                                            renameEntry = entry
                                                        },
                                                    )
                                                }
                                                if (entry.readable) {
                                                    BrowserContextAction(
                                                        text = stringResource(R.string.copy_to),
                                                        onClick = {
                                                            contextEntry = null
                                                            transferMove = false
                                                            openDirectoryPicker(listOf(entry))
                                                        },
                                                    )
                                                }
                                                if (!state.readOnly && entry.writable && entry.canDelete) {
                                                    BrowserContextAction(
                                                        text = stringResource(R.string.move_to),
                                                        onClick = {
                                                            contextEntry = null
                                                            transferMove = true
                                                            openDirectoryPicker(listOf(entry))
                                                        },
                                                    )
                                                }
                                                if (entry.kind == FileKind.File &&
                                                    !entry.isDir && entry.readable
                                                ) {
                                                    BrowserContextAction(
                                                        text = stringResource(R.string.action_open_as_text),
                                                        onClick = {
                                                            contextEntry = null
                                                            viewModel.openAsText(entry)
                                                        },
                                                    )
                                                }
                                                if (!entry.isDir && entry.writable && !state.readOnly &&
                                                    entry.name.endsWith(".zip", ignoreCase = true) &&
                                                    (state.root?.isRemote != true || remoteOps)
                                                ) {
                                                    BrowserContextAction(
                                                        text = stringResource(R.string.extract),
                                                        onClick = {
                                                            contextEntry = null
                                                            viewModel.unzip(entry)
                                                        },
                                                    )
                                                }
                                                if (!state.readOnly && entry.canDelete) {
                                                    BrowserContextAction(
                                                        text = stringResource(R.string.selection_delete),
                                                        color = MaterialTheme.colorScheme.error,
                                                        onClick = {
                                                            contextEntry = null
                                                            viewModel.requestDelete(listOf(entry))
                                                        },
                                                    )
                                                }
                                            }
                                        } else {
                                            null
                                        },
                                    )
                                }
                                state.nextCursor?.let { cursor ->
                                    item(key = "footer-$cursor") {
                                        LaunchedEffect(cursor) { viewModel.loadMore() }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(24.dp),
                                                strokeWidth = 2.dp,
                                            )
                                        }
                                    }
                                }
                            }
                        } else {
                            BrowserGrid(
                                state = gridState,
                                compact = compact,
                                columnMode = columnMode,
                                modifier = Modifier.fillMaxSize(),
                            ) {
                                gridItems(
                                    state.entries,
                                    key = { it.name + it.modified + it.size },
                                ) { entry ->
                                    GridCard(
                                        entry = entry,
                                        imageLoader = imageLoader,
                                        thumbnailUrl = viewModel.thumbnailUrl(entry),
                                        selected = entry.name in state.selected,
                                        onEntry = { openEntry(entry) },
                                        onToggle = { viewModel.toggleSelection(entry) },
                                    )
                                }
                                state.nextCursor?.let { cursor ->
                                    item(
                                        key = "grid-footer-$cursor",
                                        span = { GridItemSpan(maxLineSpan) },
                                    ) {
                                        LaunchedEffect(cursor) { viewModel.loadMore() }
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(16.dp),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            CircularProgressIndicator(
                                                modifier = Modifier.size(24.dp),
                                                strokeWidth = 2.dp,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            if (compact &&
                !state.readOnly &&
                !state.selectionMode &&
                state.previewEntry == null &&
                state.unsupportedPreview == null
            ) {
                FloatingActionButton(
                    onClick = { createSheet = true },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(16.dp),
                ) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = stringResource(R.string.fab_create),
                    )
                }
            }
        }
        if (state.selectionMode && compact) {
            SelectionBar(
                count = state.selected.size,
                showShare = canShare,
                showMove = canMoveSelection,
                showDelete = canDeleteSelection,
                onMove = {
                    transferMove = true
                    openDirectoryPicker()
                },
                onDelete = viewModel::requestDeleteSelected,
                onShare = viewModel::openShareSelection,
                onMore = { moreSheet = true },
            )
        }
        }
    }

    if (newFolder) {
        TextInputDialog(
            title = stringResource(R.string.dialog_new_folder_title),
            confirmLabel = stringResource(R.string.dialog_create),
            onDismiss = { newFolder = false },
            onConfirm = { name ->
                newFolder = false
                viewModel.createFolder(name)
            },
        )
    }
    if (newFile) {
        TextInputDialog(
            title = stringResource(R.string.dialog_new_file_title),
            confirmLabel = stringResource(R.string.dialog_create),
            onDismiss = { newFile = false },
            onConfirm = { name ->
                newFile = false
                viewModel.createFile(name)
            },
        )
    }
    renameEntry?.let { entry ->
        TextInputDialog(
            title = stringResource(R.string.dialog_rename_title),
            initialValue = entry.name,
            confirmLabel = stringResource(R.string.dialog_save),
            onDismiss = { renameEntry = null },
            onConfirm = { newName ->
                renameEntry = null
                viewModel.rename(entry, newName)
            },
        )
    }
    if (pickerState.visible) {
        DirectoryPickerDialog(
            state = pickerState,
            viewModel = directoryPicker,
            localStorageAction = if (localStorageEnabled && !localStorageAvailable) {
                onOpenLocalDirectory
            } else {
                null
            },
            onPick = { rootId, path ->
                pendingTransfer = PendingTransfer(
                    move = transferMove,
                    rootId = rootId,
                    path = path,
                    rootAlias = pickerState.rootAlias,
                    targets = transferTargets,
                    count = transferTargets?.size ?: state.selected.size,
                    allowPreserveMtime = pickerState.showPreserveMtime &&
                        !isLocalStorageRootId(rootId),
                    initialPreserveMtime = pickerState.preserveMtime,
                )
                transferTargets = null
                directoryPicker.close()
            },
        )
    }
    pendingTransfer?.let { pending ->
        TransferConfirmDialog(
            move = pending.move,
            destination = pending.rootAlias + ":/" + pending.path,
            count = pending.count,
            allowPreserveMtime = pending.allowPreserveMtime,
            initialPreserveMtime = pending.initialPreserveMtime,
            onDismiss = { pendingTransfer = null },
            onConfirm = { preserveMtime ->
                val targets = pending.targets
                    ?: state.entries.filter { it.name in state.selected }
                if (isLocalStorageRootId(pending.rootId)) {
                    viewModel.copyEntriesToLocal(targets, pending.rootId, pending.path, pending.move)
                } else if (targets.isNotEmpty()) {
                    if (pending.targets != null) {
                        if (pending.move) {
                            viewModel.moveEntries(targets, pending.rootId, pending.path, preserveMtime)
                        } else {
                            viewModel.copyEntries(targets, pending.rootId, pending.path, preserveMtime)
                        }
                    } else if (pending.move) {
                        viewModel.moveSelected(pending.rootId, pending.path, preserveMtime)
                    } else {
                        viewModel.copySelected(pending.rootId, pending.path, preserveMtime)
                    }
                }
                pendingTransfer = null
            },
        )
    }
    if (createSheet) {
        ModalBottomSheet(onDismissRequest = { createSheet = false }) {
            Column(
                modifier = Modifier
                    .padding(bottom = 12.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                SheetAction(R.drawable.ic_file_folder, R.string.action_new_folder) {
                    createSheet = false
                    newFolder = true
                }
                SheetAction(R.drawable.ic_file_document, R.string.action_new_file) {
                    createSheet = false
                    newFile = true
                }
                SheetAction(R.drawable.ic_camera, R.string.transfer_camera_action) {
                    createSheet = false
                    takePhoto()
                }
                SheetAction(R.drawable.ic_upload, R.string.transfer_upload_action) {
                    createSheet = false
                    filePicker.launch(arrayOf("*/*"))
                }
                SheetAction(R.drawable.ic_file_image, R.string.transfer_photo_action) {
                    createSheet = false
                    mediaPicker.launch(arrayOf("image/*", "video/*"))
                }
            }
        }
    }
    if (moreSheet) {
        ModalBottomSheet(onDismissRequest = { moreSheet = false }) {
            Column(
                modifier = Modifier
                    .padding(bottom = 12.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                if (canDownload) {
                    SheetAction(R.string.transfer_download_action) {
                        moreSheet = false
                        requestNotificationPermission()
                        viewModel.downloadSelected()
                    }
                }
                if (canMoveSelection) {
                    SheetAction(R.string.copy_to) {
                        moreSheet = false
                        transferMove = false
                        openDirectoryPicker()
                    }
                }
                if (singleSelected != null) {
                    if (!state.readOnly && singleSelected.writable) {
                        SheetAction(R.string.action_rename) {
                            moreSheet = false
                            renameEntry = singleSelected
                        }
                    }
                    SheetAction(R.string.file_details) {
                        moreSheet = false
                        viewModel.showDetails(singleSelected)
                    }
                    if (canOpenAsText) {
                        SheetAction(R.string.action_open_as_text) {
                            moreSheet = false
                            viewModel.openAsText(singleSelected)
                        }
                    }
                    if (canExtract) {
                        SheetAction(R.string.extract) {
                            moreSheet = false
                            viewModel.unzip(singleSelected)
                        }
                    }
                }
                if (canZip) {
                    SheetAction(R.string.zip_create) {
                        moreSheet = false
                        zipTargets = null
                        zipDialog = true
                    }
                }
            }
        }
    }
    if (zipDialog) {
        TextInputDialog(
            title = stringResource(R.string.zip_create),
            initialValue = "archive.zip",
            confirmLabel = stringResource(R.string.dialog_create),
            onDismiss = { zipDialog = false },
            onConfirm = { name ->
                zipDialog = false
                val targets = zipTargets
                zipTargets = null
                if (targets != null) {
                    viewModel.zipEntries(targets, name)
                } else {
                    viewModel.zipSelected(name)
                }
            },
        )
    }
    if (state.shareEntries.isNotEmpty() && state.shareCreated == null) {
        val collection = state.shareEntries.size > 1
        val remoteShare = state.root?.isRemote == true
        ShareCreateDialog(
            entryName = if (collection) {
                stringResource(R.string.share_collection_count, state.shareEntries.size)
            } else {
                state.shareEntries.first().name
            },
            collection = collection,
            remote = remoteShare,
            readOnlyLocked = remoteShare && (
                state.root?.readOnly == true ||
                    state.shareEntries.any { !it.writable }
                ),
            loading = state.shareLoading,
            error = state.shareError,
            onDismiss = viewModel::dismissShare,
            onCreate = viewModel::createShare,
        )
    }
    state.shareCreated?.let { created ->
        val collection = state.shareEntries.size > 1
        val entry = state.shareEntries.firstOrNull()
        val kind = if (collection || entry?.isDir == true) {
            FileKind.Folder
        } else {
            entry?.kind ?: FileKind.File
        }
        val title = if (collection) {
            stringResource(R.string.share_collection_count, state.shareEntries.size)
        } else {
            entry?.name.orEmpty()
        }
        ShareCardDialog(
            spec = ShareCardSpec(
                url = created.url,
                title = title,
                kind = kind,
                iconColor = fileIconColor(kind).toArgb(),
                hasPassword = state.shareHasPassword,
                expiryText = shareExpiryLabel(created.expiresAt),
                faviconUrl = state.profile?.iconUrl,
                headerTitle = "FileHub",
                headerSubtitle = stringResource(R.string.share_card_header),
                passwordText = stringResource(R.string.share_card_password),
                footerText = stringResource(R.string.share_card_footer),
            ),
            onDismiss = viewModel::dismissShare,
        )
    }
    state.audioPicker?.let { picker ->
        AlertDialog(
            onDismissRequest = viewModel::dismissAudioPicker,
            title = { Text(stringResource(R.string.audio_track_title)) },
            text = {
                Column {
                    picker.info.tracks.forEach { track ->
                        TextButton(
                            onClick = { viewModel.chooseAudioTrack(track.index) },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Text(
                                text = stringResource(
                                    R.string.audio_track_label,
                                    track.index + 1,
                                    track.codec.ifBlank { "?" },
                                    track.channels,
                                    track.language ?: "—",
                                ),
                                modifier = Modifier.weight(1f),
                            )
                            if (track.supported) {
                                Text(stringResource(R.string.audio_track_native))
                            } else {
                                Text(stringResource(R.string.audio_track_transcode))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissAudioPicker) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
    state.deletePreview?.let { preview ->
        DeleteConfirmDialog(
            preview = preview,
            loading = state.operationLoading,
            error = state.operationError,
            onDismiss = viewModel::dismissDeletePreview,
            onConfirm = viewModel::confirmDelete,
        )
    }
    state.unsupportedPreview?.let { unsupported ->
        UnsupportedPreviewDialog(
            preview = unsupported,
            onOpenAsText = {
                viewModel.dismissUnsupported()
                viewModel.openAsText(unsupported.entry)
            },
            onDownload = {
                requestNotificationPermission()
                viewModel.dismissUnsupported()
                viewModel.enqueueDownload(unsupported.entry)
            },
            onShare = if (
                unsupported.entry.readable &&
                (state.root?.isRemote != true || remoteOps)
            ) {
                {
                    viewModel.dismissUnsupported()
                    viewModel.openShare(unsupported.entry)
                }
            } else {
                null
            },
            onDetails = {
                viewModel.dismissUnsupported()
                viewModel.showDetails(unsupported.entry)
            },
            onDismiss = viewModel::dismissUnsupported,
        )
    }
    if (textEntry == null) state.previewEntry?.let { entry ->
        PreviewDialog(
            entry = entry,
            imageEntries = state.previewImages,
            videoEntries = state.previewVideos,
            session = state.previewSession,
            imageLoader = imageLoader,
            imageUrlFor = viewModel::previewImageUrl,
            thumbnailUrlFor = viewModel::thumbnailUrl,
            downloadUrlFor = viewModel::downloadUrl,
            imageInfo = state.previewImageInfo,
            cropUrlFor = viewModel::previewCropUrl,
            text = state.textPreview,
            pdfFile = state.pdfPreviewFile,
            loading = state.previewLoading,
            mediaReady = state.previewMediaReady,
            error = state.previewError,
            previewAsText = state.previewAsText,
            pdfFullWidth = shell == ShellMode.Landscape || shell == ShellMode.Wide,
            tabletMode = tabletMode,
            encoding = state.previewEncoding,
            markdownImages = viewModel.markdownImageContext(entry),
            playerFactory = viewModel::createPlayer,
            onPageChanged = viewModel::previewPage,
            onLongPress = {
                imageMenu = true
                viewModel.loadProperties(entry)
            },
            onEdit = null,
            onReloadEncoding = viewModel::reloadPreviewText,
            onRetryText = { viewModel.reloadPreviewText(state.previewEncoding) },
            onDownload = {
                requestNotificationPermission()
                viewModel.enqueueDownload(entry)
            },
            onShare = if (entry.readable && (state.root?.isRemote != true || remoteOps)) {
                { viewModel.openShare(entry) }
            } else {
                null
            },
            onDetails = { viewModel.showDetails(entry) },
            canRotate = entry.kind == FileKind.Image &&
                !state.readOnly &&
                state.root?.isRemote != true &&
                entry.writable &&
                state.properties?.image?.rotatable == true,
            onRotateLeft = {
                viewModel.rotatePreview(entry, clockwise = false)
                viewModel.clearProperties()
            },
            onRotateRight = {
                viewModel.rotatePreview(entry, clockwise = true)
                viewModel.clearProperties()
            },
            canDelete = !state.readOnly && entry.canDelete,
            onDelete = { viewModel.requestDeletePreview(entry) },
            onVideoEnded = {},
            onOpenLink = viewModel::openMarkdownTarget,
            onClose = {
                val wasVideo = state.previewEntry?.kind == FileKind.Video
                viewModel.closePreview()
                if (wasVideo) onResumeAudio()
            },
        )
    }
    if (imageMenu) {
        state.previewEntry?.let { entry ->
            ImageDetailsDialog(
                entry = entry,
                properties = state.properties,
                loading = state.propertiesLoading,
                error = state.propertiesError,
                onDismiss = {
                    imageMenu = false
                    viewModel.clearProperties()
                },
            )
        }
    }
    state.selectedEntry?.let { entry ->
        FileDetailsDialog(
            entry = entry,
            path = state.path,
            dirSizeState = viewModel.dirSizeState(entry),
            onRetryDirSize = { viewModel.retryDirSize(entry) },
            thumbStatus = state.thumbStatus,
            onRetryThumb = { viewModel.retryThumbnail(entry) },
            properties = state.properties,
            propertiesLoading = state.propertiesLoading,
            propertiesError = state.propertiesError,
            onRetryProperties = { viewModel.loadProperties(entry) },
            onDismiss = viewModel::dismissSelected,
        )
    }
}

@Composable
internal fun SelectionBar(
    count: Int,
    showShare: Boolean,
    showMove: Boolean,
    showDelete: Boolean,
    onMove: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onMore: () -> Unit,
) {
    val compactPadding = androidx.compose.foundation.layout.PaddingValues(
        horizontal = 6.dp,
        vertical = 4.dp,
    )
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 3.dp,
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.selection_selected, count),
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                modifier = Modifier.weight(1f),
            )
            if (showMove) {
                TextButton(onClick = onMove, contentPadding = compactPadding) {
                    Text(stringResource(R.string.move_to))
                }
            }
            if (showShare) {
                TextButton(onClick = onShare, contentPadding = compactPadding) {
                    Text(stringResource(R.string.file_action_share))
                }
            }
            if (showDelete) {
                TextButton(onClick = onDelete, contentPadding = compactPadding) {
                    Text(
                        text = stringResource(R.string.selection_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
            TextButton(onClick = onMore, contentPadding = compactPadding) {
                Text(stringResource(R.string.file_action_more))
            }
        }
    }
}

@Composable
private fun SortMenuItem(
    sort: FileSort,
    current: FileSort,
    order: SortOrder,
    onClick: () -> Unit,
) {
    val selected = sort == current
    CompactDropdownMenuItem(
        text = {
            Text(
                text = sortLabel(sort) + if (selected) {
                    if (order == SortOrder.Asc) "  ↑" else "  ↓"
                } else {
                    ""
                },
            )
        },
        onClick = onClick,
    )
}

@Composable
private fun sortLabel(sort: FileSort): String = when (sort) {
    FileSort.Name -> stringResource(R.string.file_sort_name)
    FileSort.Size -> stringResource(R.string.file_sort_size)
    FileSort.Modified -> stringResource(R.string.file_sort_modified)
}

@Composable
internal fun SortChip(
    sort: FileSort,
    order: SortOrder,
    remote: Boolean,
    onSort: (FileSort) -> Unit,
    enabled: Boolean = true,
) {
    var menu by remember { mutableStateOf(false) }
    Box {
        Surface(
            modifier = Modifier.clickable(enabled = false) {},
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(8.dp),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        ) {
            Text(
                text = sortLabel(sort) + if (order == SortOrder.Asc) " ↑" else " ↓",
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
            )
        }
        Box(
            modifier = Modifier
                .matchParentSize()
                .clickable { menu = true },
        )
        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
            SortMenuItem(FileSort.Name, sort, order) {
                menu = false
                onSort(FileSort.Name)
            }
            SortMenuItem(FileSort.Size, sort, order) {
                menu = false
                onSort(FileSort.Size)
            }
            SortMenuItem(FileSort.Modified, sort, order) {
                menu = false
                onSort(FileSort.Modified)
            }
            if (remote) {
                Text(
                    text = stringResource(R.string.sort_remote_size_hint),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                )
            }
        }
    }
}

@Composable
internal fun ThinBreadcrumb(
    rootName: String,
    path: String,
    onNavigate: (String) -> Unit,
) {
    val segments = path.split('/').filter { it.isNotEmpty() }
    val scrollState = rememberScrollState()
    LaunchedEffect(path, scrollState.maxValue) {
        scrollState.animateScrollTo(scrollState.maxValue)
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 26.dp)
            .horizontalScroll(scrollState)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(
            painter = painterResource(R.drawable.ic_file_folder),
            contentDescription = null,
            tint = fileIconColor(FileKind.Folder),
            modifier = Modifier.size(14.dp),
        )
        Spacer(Modifier.size(6.dp))
        Text(
            text = rootName.ifEmpty { "/" },
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .clickable { onNavigate("") }
                .padding(horizontal = 2.dp, vertical = 1.dp),
        )
        segments.forEachIndexed { index, segment ->
            Text(
                text = "/",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 3.dp),
            )
            Text(
                text = segment,
                style = MaterialTheme.typography.labelSmall,
                color = if (index == segments.lastIndex) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier
                    .clickable {
                        onNavigate(segments.take(index + 1).joinToString("/"))
                    }
                    .padding(horizontal = 2.dp, vertical = 1.dp),
            )
        }
    }
}

@Composable
internal fun Breadcrumb(
    path: String,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    dense: Boolean = false,
) {
    val segments = path.split('/').filter { it.isNotEmpty() }
    val scrollState = rememberScrollState()
    LaunchedEffect(path) {
        snapshotFlow { scrollState.maxValue }.first { it > 0 }
        scrollState.animateScrollTo(scrollState.maxValue)
    }
    Surface(
        modifier = if (dense) modifier else modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(18.dp),
    ) {
        Row(
            modifier = Modifier
                .horizontalScroll(scrollState)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(
                painter = painterResource(R.drawable.ic_file_folder),
                contentDescription = null,
                tint = fileIconColor(FileKind.Folder),
                modifier = Modifier.size(14.dp),
            )
            Spacer(Modifier.size(6.dp))
            Text(
                text = "/",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clickable { onNavigate("") }
                    .padding(horizontal = 4.dp, vertical = 2.dp),
            )
            segments.forEachIndexed { index, segment ->
                if (index > 0) {
                    Text(
                        text = "/",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 1.dp),
                    )
                }
                Text(
                    text = segment,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (index == segments.lastIndex) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    fontWeight = if (index == segments.lastIndex) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier
                        .clickable {
                            onNavigate(segments.take(index + 1).joinToString("/"))
                        }
                        .padding(horizontal = 4.dp, vertical = 2.dp),
                )
            }
            // Keep the last path segment away from the screen edge.
            Spacer(Modifier.size(24.dp))
        }
    }
}

@Composable
private fun FileCard(
    entry: FileEntry,
    imageLoader: ImageLoader?,
    thumbnailUrl: String?,
    selected: Boolean,
    selectionMode: Boolean,
    onEntry: () -> Unit,
    onToggle: () -> Unit,
    dirSizeState: DirSizeState?,
    onRequestDirSize: () -> Unit,
    card: Boolean = false,
    onMore: (() -> Unit)? = null,
    contextMenuExpanded: Boolean = false,
    onDismissContextMenu: () -> Unit = {},
    contextMenu: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val sizeUnknown = entry.isDir && entry.size <= 0
    val size = if (sizeUnknown) {
        dirSizeLabel(dirSizeState)
    } else {
        Formatter.formatShortFileSize(context, entry.size)
    }
    val time = relativeTimeText(entry.modified)
    val access = when {
        !entry.readable -> stringResource(R.string.file_no_access)
        !entry.writable -> stringResource(R.string.file_read_only)
        else -> null
    }
    val details = if (entry.isDir) {
        if (sizeUnknown || entry.size > 0) "$size · $time" else time
    } else {
        "$size · $time"
    }
    LaunchedEffect(entry.name, entry.modified, sizeUnknown) {
        if (sizeUnknown && dirSizeState == null) onRequestDirSize()
    }
    BrowserItemRow(
        name = entry.name,
        details = details,
        kind = entry.kind,
        selected = selected,
        selectionMode = selectionMode,
        onEntry = onEntry,
        onToggle = onToggle,
        card = card,
        imageModel = thumbnailUrl,
        imageLoader = imageLoader,
        accessLabel = access,
        dimmed = entry.hidden,
        onMore = onMore,
        contextMenuExpanded = contextMenuExpanded,
        onDismissContextMenu = onDismissContextMenu,
        contextMenu = contextMenu,
    )
}

@Composable
private fun GridCard(
    entry: FileEntry,
    imageLoader: ImageLoader?,
    thumbnailUrl: String?,
    selected: Boolean,
    onEntry: () -> Unit,
    onToggle: () -> Unit,
) {
    val context = LocalContext.current
    val access = when {
        !entry.readable -> stringResource(R.string.file_no_access)
        !entry.writable -> stringResource(R.string.file_read_only)
        else -> null
    }
    val baseLabel = stringResource(
        R.string.file_item_description,
        entry.name,
        fileKindLabel(entry.kind),
    )
    val label = if (access != null) "$baseLabel, $access" else baseLabel
    val meta = if (entry.isDir) {
        relativeTimeText(entry.modified)
    } else {
        Formatter.formatShortFileSize(context, entry.size) + " · " +
            relativeTimeText(entry.modified)
    }
    BrowserItemGridCard(
        name = entry.name,
        meta = meta,
        kind = entry.kind,
        selected = selected,
        accessLabel = access,
        contentDescription = label,
        onEntry = onEntry,
        onToggle = onToggle,
        imageModel = thumbnailUrl,
        imageLoader = imageLoader,
        dimmed = entry.hidden,
    )
}

@Composable
private fun FileDetailsDialog(
    entry: FileEntry,
    path: String,
    dirSizeState: DirSizeState?,
    onRetryDirSize: () -> Unit,
    thumbStatus: filehub.android.data.api.ThumbStatusDto?,
    onRetryThumb: () -> Unit,
    properties: filehub.android.core.model.FileProperties?,
    propertiesLoading: Boolean,
    propertiesError: String?,
    onRetryProperties: () -> Unit,
    onDismiss: () -> Unit,
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val sizeUnknown = entry.isDir && entry.size <= 0
    val size = if (sizeUnknown) {
        dirSizeLabel(dirSizeState)
    } else {
        Formatter.formatShortFileSize(context, entry.size)
    }
    val modified = absoluteTimeText(entry.modified)
    BrowserDetailsDialog(
        name = entry.name,
        onDismiss = onDismiss,
    ) {
                BrowserDetailRow(stringResource(R.string.file_type), fileKindLabel(entry.kind))
                BrowserDetailRow(stringResource(R.string.file_size), size)
                if (entry.isDir && dirSizeState is DirSizeState.Ready) {
                    if (dirSizeState.refreshing) {
                        Text(
                            text = stringResource(R.string.file_dir_size_refreshing),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    val actual = dirSizeState.actualSize
                    if (dirSizeState.mode != "disk" &&
                        actual != null &&
                        actual != dirSizeState.size
                    ) {
                        BrowserDetailRow(
                            stringResource(R.string.file_actual_size),
                            Formatter.formatShortFileSize(context, actual),
                        )
                    }
                    if (dirSizeState.hardlinkFiles > 0) {
                        BrowserDetailRow(
                            stringResource(R.string.file_hardlink_files),
                            dirSizeState.hardlinkFiles.toString(),
                        )
                    }
                }
                if (sizeUnknown && dirSizeState is DirSizeState.Failed) {
                    TextButton(onClick = onRetryDirSize) {
                        Text(stringResource(R.string.common_retry))
                    }
                }
                if (thumbStatus?.state == "failed") {
                    BrowserDetailRow(
                        stringResource(R.string.thumb_status),
                        thumbStatus.message ?: thumbStatus.reason ?: "—",
                    )
                    TextButton(onClick = onRetryThumb) {
                        Text(stringResource(R.string.thumb_retry))
                    }
                } else if (thumbStatus?.state == "missing" && entry.hasPreview) {
                    TextButton(onClick = onRetryThumb) {
                        Text(stringResource(R.string.thumb_retry))
                    }
                }
                BrowserDetailRow(stringResource(R.string.file_modified), modified)
                BrowserDetailRow(
                    stringResource(R.string.file_path),
                    listOf(path, entry.name)
                        .filter { it.isNotEmpty() }
                        .joinToString("/", prefix = "/"),
                )
                if (entry.isSymlink) {
                    BrowserDetailRow(stringResource(R.string.file_symlink), entry.symlinkState ?: "—")
                }
                if (entry.hardlinkCount > 1) {
                    BrowserDetailRow(
                        stringResource(R.string.file_hardlink_count),
                        entry.hardlinkCount.toString(),
                    )
                }
                if (entry.kind == FileKind.Image) {
                    ImagePropertiesSection(
                        properties = properties,
                        loading = propertiesLoading,
                        error = propertiesError,
                        fallbackFormat = entry.mimeType,
                        onRetry = onRetryProperties,
                    )
                }
    }
}

@Composable
private fun JobProgressBar(job: ActiveJob, onCancel: () -> Unit) {
    val status = when (job.status) {
        "queued" -> stringResource(R.string.job_queued)
        "running" -> stringResource(R.string.job_running)
        "completed" -> stringResource(R.string.job_completed)
        "failed" -> stringResource(R.string.job_failed)
        "cancelled" -> stringResource(R.string.job_cancelled)
        else -> job.status
    }
    val fraction = when {
        job.total > 0 -> (job.progress.toFloat() / job.total).coerceIn(0f, 1f)
        job.bytesTotal > 0 -> (job.bytesDone.toFloat() / job.bytesTotal).coerceIn(0f, 1f)
        else -> null
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        shape = RoundedCornerShape(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
            ) {
                Text(
                    text = "${job.label} · $status",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (fraction == null) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                    )
                } else {
                    LinearProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                    )
                }
            }
            IconButton(onClick = onCancel) {
                Icon(
                    Icons.Filled.Close,
                    contentDescription = stringResource(R.string.job_cancel),
                    tint = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
        }
    }
}

@Composable
private fun dirSizeLabel(state: DirSizeState?): String {
    val context = androidx.compose.ui.platform.LocalContext.current
    return when (state) {
        null, DirSizeState.Failed -> "—"
        DirSizeState.Loading -> stringResource(R.string.file_dir_size_computing)
        is DirSizeState.Ready -> {
            val prefix = if (state.partial) "≥ " else ""
            prefix + Formatter.formatShortFileSize(context, state.size)
        }
    }
}

@Composable
internal fun SheetAction(labelRes: Int, onClick: () -> Unit) {
    SheetActionContent(iconRes = null, labelRes = labelRes, onClick = onClick)
}

@Composable
internal fun SheetAction(iconRes: Int, labelRes: Int, onClick: () -> Unit) {
    SheetActionContent(iconRes = iconRes, labelRes = labelRes, onClick = onClick)
}

@Composable
private fun SheetActionContent(
    iconRes: Int?,
    labelRes: Int,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (iconRes != null) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(24.dp),
            )
            Spacer(Modifier.size(16.dp))
        }
        Text(
            text = stringResource(labelRes),
            style = MaterialTheme.typography.bodyLarge,
        )
    }
}

@Composable
internal fun DocumentHost(
    profile: ServerProfile,
    root: FileRoot,
    path: String,
    entry: FileEntry,
    initialText: filehub.android.data.api.TextFileDto,
    session: Long,
    onClose: () -> Unit,
    onSaved: () -> Unit,
    allowEditing: Boolean = true,
    markdownImages: MarkdownImageContext? = null,
    onOpenLink: ((filehub.android.core.model.MarkdownLinkTarget) -> Unit)? = null,
    allowTaskToggle: Boolean = allowEditing,
    dockOutline: Boolean = false,
) {
    val application = LocalContext.current.applicationContext as android.app.Application
    val documentViewModel: TextEditorViewModel = viewModel(
        key = "document-view-model",
        factory = TextEditorViewModel.factory(application, "", 0, "", false),
    )
    LaunchedEffect(profile.id, root.id, path, session) {
        documentViewModel.open(
            profileId = profile.id,
            rootId = root.id,
            path = path,
            markdown = entry.isMarkdown,
            initialText = initialText,
        )
    }
    key(session, path) {
        TextEditorScreen(
            viewModel = documentViewModel,
            onBack = {
                onClose()
            },
            startInEdit = false,
            onSaved = onSaved,
            allowEditing = allowEditing,
            markdownImages = markdownImages,
            onOpenLink = onOpenLink,
            allowTaskToggle = allowTaskToggle,
            dockOutline = dockOutline,
        )
    }
}

@Composable
internal fun DocumentLoading(
    name: String,
    loading: Boolean,
    error: String?,
    onClose: () -> Unit,
    onRetry: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 8.dp, top = 8.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onClose) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = stringResource(R.string.common_back),
                )
            }
            FileNameText(
                name = name,
                modifier = Modifier.weight(1f),
                style = MaterialTheme.typography.titleMedium,
            )
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(32.dp),
            contentAlignment = Alignment.Center,
        ) {
            if (error != null) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = error,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                    if (!loading) {
                        Spacer(Modifier.height(12.dp))
                        TextButton(onClick = onRetry) {
                            Text(stringResource(R.string.common_retry))
                        }
                    }
                }
            } else {
                CircularProgressIndicator()
            }
        }
    }
}
