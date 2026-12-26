package filehub.android.ui

import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import filehub.android.data.playback.AudioPlayerController
import kotlinx.coroutines.launch
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material.icons.filled.Search
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import filehub.android.data.local.isLocalStorageRootId
import androidx.compose.runtime.DisposableEffect
import android.net.Uri
import androidx.compose.foundation.Image
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import filehub.android.core.rethrowIfCancellation
import filehub.android.core.model.SortOrder
import filehub.android.core.model.FileSort
import filehub.android.core.model.FileKind
import filehub.android.core.model.BrowserViewMode
import coil3.compose.AsyncImage
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.Lifecycle
import androidx.core.net.toUri
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.runtime.produceState
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.layout.aspectRatio
import android.media.MediaMetadataRetriever
import android.graphics.Bitmap
import android.content.Intent
import android.text.format.Formatter
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import filehub.android.R
import filehub.android.core.model.detectKind
import filehub.android.data.SessionState
import filehub.android.data.local.LocalEntry

private sealed interface LocalPickPurpose {
    data class Upload(val entries: List<LocalEntry>, val move: Boolean) : LocalPickPurpose
    data class Import(val move: Boolean) : LocalPickPurpose
}

private data class LocalPendingTransfer(
    val move: Boolean,
    val destination: String,
    val rootId: Long,
    val path: String,
    val entries: List<LocalEntry>,
)

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun LocalFilesScreen(
    viewModel: LocalFilesViewModel,
    session: SessionState,
    directoryPicker: DirectoryPickerViewModel,
    audioController: AudioPlayerController,
    embedded: Boolean = false,
    tabletMode: Boolean = false,
    columnMode: Boolean = false,
    createRequest: Int = 0,
    onCreateRequestConsumed: (() -> Unit)? = null,
    onPauseAudio: () -> Unit = {},
    onResumeAudio: () -> Unit = {},
    onPreviewChange: ((Boolean) -> Unit)? = null,
    onRequestLocalPermission: () -> Unit = {},
    onBack: () -> Unit,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val pickerState by directoryPicker.state.collectAsStateWithLifecycle()
    val audioState by audioController.state.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val openFailedText = stringResource(R.string.local_files_open_failed)
    val notFoundText = stringResource(R.string.local_files_error_not_found)
    val profile = session.active
    val listState = rememberLazyListState()
    val gridState = rememberLazyGridState()
    val currentKeyState by rememberUpdatedState(state.currentKey)
    val screenWidthDp = LocalConfiguration.current.screenWidthDp
    val wideLayout = !embedded && screenWidthDp >= 720
    val coroutineScope = rememberCoroutineScope()

    LaunchedEffect(Unit) { viewModel.initialize() }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.retryIfNotReady()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(listState) {
        snapshotFlow {
            Triple(
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset,
                listState.isScrollInProgress,
            )
        }.collect { (index, offset, scrolling) ->
            viewModel.reportScroll(
                currentKey = currentKeyState,
                view = BrowserViewMode.List,
                index = index,
                offset = offset.coerceAtLeast(0),
                persist = !scrolling,
            )
        }
    }
    LaunchedEffect(gridState) {
        snapshotFlow {
            Triple(
                gridState.firstVisibleItemIndex,
                gridState.firstVisibleItemScrollOffset,
                gridState.isScrollInProgress,
            )
        }.collect { (index, offset, scrolling) ->
            viewModel.reportScroll(
                currentKey = currentKeyState,
                view = BrowserViewMode.Grid,
                index = index,
                offset = offset.coerceAtLeast(0),
                persist = !scrolling,
            )
        }
    }
    LaunchedEffect(state.currentKey, state.view, state.restore, state.entries.size) {
        val target = state.restore ?: return@LaunchedEffect
        if (state.entries.isEmpty()) return@LaunchedEffect
        val max = state.entries.lastIndex
        val index = target.index.coerceIn(0, max)
        val offset = target.offset.coerceAtLeast(0)
        when {
            target.view == BrowserViewMode.List && state.view == BrowserViewMode.List -> {
                listState.scrollToItem(index, offset)
                viewModel.consumeRestore()
            }
            target.view == BrowserViewMode.Grid && state.view == BrowserViewMode.Grid -> {
                gridState.scrollToItem(index, offset)
                viewModel.consumeRestore()
            }
            else -> viewModel.consumeRestore()
        }
    }

    var createSheet by remember { mutableStateOf(false) }
    var moreSheet by remember { mutableStateOf(false) }
    var newFolder by remember { mutableStateOf(false) }
    var newFile by remember { mutableStateOf(false) }
    var renameEntry by remember { mutableStateOf<LocalEntry?>(null) }
    var zipDialog by remember { mutableStateOf(false) }
    var detailsEntry by remember { mutableStateOf<LocalEntry?>(null) }
    var confirmDelete by remember { mutableStateOf<List<LocalEntry>?>(null) }
    var pickPurpose by remember { mutableStateOf<LocalPickPurpose?>(null) }
    var pendingTransfer by remember { mutableStateOf<LocalPendingTransfer?>(null) }
    var previewEntry by remember { mutableStateOf<LocalEntry?>(null) }
    var previewEntries by remember { mutableStateOf<List<LocalEntry>>(emptyList()) }
    var previewForceText by remember { mutableStateOf(false) }
    var volumeMenu by remember { mutableStateOf(false) }
    var searchOpen by remember { mutableStateOf(false) }
    var searchInput by remember { mutableStateOf("") }
    var lastSearchToken by remember { mutableIntStateOf(state.searchRequestToken) }
    LaunchedEffect(state.searchRequestToken) {
        if (state.searchRequestToken != lastSearchToken) {
            lastSearchToken = state.searchRequestToken
            viewModel.clearSelection()
            searchInput = ""
            viewModel.search("")
            searchOpen = true
        }
    }
    LaunchedEffect(createRequest) {
        if (embedded && createRequest > 0) {
            createSheet = true
            onCreateRequestConsumed?.invoke()
        }
    }

    val selecting = state.selected.isNotEmpty()
    val selectedEntries = state.entries.filter { it.key in state.selected }
    val singleSelected = selectedEntries.singleOrNull()

    LaunchedEffect(state.message) {
        val message = state.message ?: return@LaunchedEffect
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        viewModel.consumeMessage()
    }

    fun openWith(entry: LocalEntry) {
        val uri = viewModel.openWithUri(entry)
        if (uri == null) {
            Toast.makeText(context, openFailedText, Toast.LENGTH_SHORT).show()
            return
        }
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, entry.mimeType.ifBlank { "*/*" })
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching {
            context.startActivity(Intent.createChooser(intent, entry.name))
        }.onFailure {
            Toast.makeText(context, openFailedText, Toast.LENGTH_SHORT).show()
        }
    }

    fun openEntry(entry: LocalEntry) {
        when {
            entry.isDir -> viewModel.open(entry)
            detectKind(entry.name, entry.mimeType, false) == FileKind.Audio -> {
                val tracks = viewModel.localAudioTracks(entry)
                if (tracks != null) {
                    audioController.playLocalQueue(tracks.first, tracks.second)
                } else {
                    openWith(entry)
                }
            }
            isLocalPreviewable(entry) -> {
                previewForceText = false
                previewEntries = localPreviewSiblings(state.entries, entry)
                previewEntry = entry
            }
            else -> openWith(entry)
        }
    }

    fun chooseSearchResult(result: LocalSearchResult) {
        searchOpen = false
        searchInput = ""
        viewModel.clearSearch()
        if (result.entry.isDir) {
            viewModel.navigate(result.entry.key)
        } else if (detectKind(result.entry.name, result.entry.mimeType, false) == FileKind.Audio) {
            val tracks = viewModel.localAudioTracks(result.entry)
            if (tracks != null) {
                audioController.playLocalQueue(tracks.first, tracks.second)
            } else {
                openWith(result.entry)
            }
        } else {
            previewForceText = false
            previewEntries = listOf(result.entry)
            previewEntry = result.entry
        }
    }

    fun openRelativeLink(path: String) {
        coroutineScope.launch {
            val target = viewModel.relativeEntry(path)
            if (target == null) {
                Toast.makeText(
                    context,
                    notFoundText,
                    Toast.LENGTH_SHORT,
                ).show()
                return@launch
            }
            if (target.isDir) {
                previewEntry = null
                previewForceText = false
                viewModel.navigateRelative(path)
            } else {
                previewForceText = false
                previewEntries = listOf(target)
                previewEntry = target
            }
        }
    }

    fun openPicker(purpose: LocalPickPurpose, forUpload: Boolean) {
        val roots = if (forUpload) {
            session.roots.filter { it.online != false && !it.readOnly }
        } else {
            session.roots.filter { it.online != false }
        }
        if (roots.isEmpty() && !forUpload) return
        val initialRootId = if (forUpload) {
            state.volumeRootId
        } else {
            profile?.lastRootId?.takeIf { id -> roots.any { it.id == id } }
                ?: roots.firstOrNull()?.id ?: return
        }
        val initialPath = if (forUpload) "" else profile?.lastPath.orEmpty()
        pickPurpose = purpose
        directoryPicker.open(
            roots = roots,
            initialRootId = initialRootId,
            initialPath = initialPath,
            mode = DirectoryPickerMode.Sync,
            allowLocalStorage = forUpload,
        )
    }

    fun goBack() {
        when {
            searchOpen -> {
                searchOpen = false
                searchInput = ""
                viewModel.clearSearch()
            }
            selecting -> viewModel.clearSelection()
            state.parentKey != null -> viewModel.up()
            else -> onBack()
        }
    }

    LaunchedEffect(previewEntry != null) {
        onPreviewChange?.invoke(previewEntry != null)
    }
    DisposableEffect(Unit) {
        onDispose { onPreviewChange?.invoke(false) }
    }
    val preview = previewEntry
    if (preview != null) {
        LocalPreviewHost(
            embedded = embedded,
            viewModel = viewModel,
            entries = previewEntries,
            initialEntry = preview,
            forceText = previewForceText,
            onOpenWith = ::openWith,
            onOpenLocalLink = ::openRelativeLink,
            onPauseAudio = onPauseAudio,
            onResumeAudio = onResumeAudio,
            onClose = {
                previewEntry = null
                previewForceText = false
            },
        )
        return
    }

    BackHandler { goBack() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .then(if (embedded) Modifier else Modifier.statusBarsPadding()),
    ) {
        if (embedded && selecting) {
            BrowserSelectionHeader(
                count = state.selected.size,
                onClose = viewModel::clearSelection,
                onSelectAll = viewModel::selectAll,
                modifier = Modifier.padding(start = 4.dp, end = 8.dp, top = 2.dp),
            )
        } else if (embedded && columnMode && !searchOpen) {
            BrowserColumnToolbar(
                title = state.pathLabel.trim('/').substringAfterLast('/').ifEmpty {
                    state.volumeLabel.ifBlank { stringResource(R.string.local_storage_title) }
                },
                onBack = {
                    if (state.parentKey != null) viewModel.up() else onBack()
                },
                onSearch = { viewModel.requestSearch() },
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
                sortRemote = false,
                onSort = viewModel::setSort,
                onCreate = if (state.ready && !state.busy && !selecting) {
                    { createSheet = true }
                } else {
                    null
                },
            )
        }
        if (!embedded) Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 4.dp, end = 8.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (selecting) {
                BrowserSelectionHeader(
                    count = state.selected.size,
                    onClose = viewModel::clearSelection,
                    onSelectAll = viewModel::selectAll,
                )
            } else if (searchOpen) {
                IconButton(
                    onClick = {
                        searchOpen = false
                        searchInput = ""
                        viewModel.clearSearch()
                    },
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.common_back),
                    )
                }
                BrowserSearchField(
                    value = searchInput,
                    onValueChange = { value ->
                        searchInput = value
                        viewModel.search(value)
                    },
                    onClear = {
                        searchInput = ""
                        viewModel.search("")
                    },
                    placeholder = stringResource(R.string.local_files_search_hint),
                    modifier = Modifier
                        .weight(1f)
                        .padding(vertical = 4.dp),
                )
            } else {
                IconButton(onClick = { goBack() }) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.common_back),
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Box {
                        Row(
                            modifier = Modifier
                                .clip(RoundedCornerShape(6.dp))
                                .clickable(enabled = state.volumes.size > 1) {
                                    volumeMenu = true
                                }
                                .padding(end = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_storage),
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.size(6.dp))
                            Text(
                                text = stringResource(R.string.local_storage_title),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (state.volumes.size > 1) {
                                Icon(
                                    Icons.Filled.KeyboardArrowDown,
                                    contentDescription = stringResource(R.string.local_storage_volume),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = volumeMenu,
                            onDismissRequest = { volumeMenu = false },
                        ) {
                            state.volumes.forEach { volume ->
                                CompactDropdownMenuItem(
                                    text = { Text(volume.label) },
                                    onClick = {
                                        volumeMenu = false
                                        viewModel.switchVolume(volume.rootId)
                                    },
                                    leadingIcon = {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_storage),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    trailingIcon = if (volume.rootId == state.volumeRootId) {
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
                    val subtitle = if (state.volumeLabel.isNotBlank()) {
                        "${state.volumeLabel} · ${state.pathLabel}"
                    } else {
                        state.pathLabel
                    }
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                IconButton(
                    onClick = {
                        viewModel.clearSelection()
                        viewModel.requestSearch()
                    },
                ) {
                    Icon(
                        Icons.Filled.Search,
                        contentDescription = stringResource(R.string.search_title),
                    )
                }
                IconButton(
                    onClick = {
                        viewModel.setView(
                            if (state.view == BrowserViewMode.List) {
                                BrowserViewMode.Grid
                            } else {
                                BrowserViewMode.List
                            },
                        )
                    },
                ) {
                    Icon(
                        painter = painterResource(
                            if (state.view == BrowserViewMode.List) {
                                R.drawable.ic_view_grid
                            } else {
                                R.drawable.ic_view_list
                            },
                        ),
                        contentDescription = stringResource(
                            if (state.view == BrowserViewMode.List) {
                                R.string.file_view_grid
                            } else {
                                R.string.file_view_list
                            },
                        ),
                    )
                }
                SortChip(
                    sort = state.sort,
                    order = state.order,
                    remote = false,
                    onSort = viewModel::setSort,
                )
                IconButton(onClick = viewModel::refresh) {
                    Icon(
                        Icons.Filled.Refresh,
                        contentDescription = stringResource(R.string.common_refresh),
                    )
                }
            }
        }

        if (embedded && state.ready && !searchOpen && !selecting) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 4.dp, end = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    ThinBreadcrumb(
                        rootName = state.volumeLabel.ifBlank {
                            stringResource(R.string.local_storage_title)
                        },
                        path = state.pathLabel.trimStart('/'),
                        onNavigate = { path ->
                            if (!state.busy) viewModel.navigateRelative(path)
                        },
                    )
                }
                if (state.volumes.size > 1) {
                    Box {
                        IconButton(
                            onClick = { volumeMenu = true },
                            enabled = !state.busy,
                        ) {
                            Icon(
                                painter = painterResource(R.drawable.ic_storage),
                                contentDescription = stringResource(R.string.local_storage_volume),
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        DropdownMenu(
                            expanded = volumeMenu,
                            onDismissRequest = { volumeMenu = false },
                        ) {
                            state.volumes.forEach { volume ->
                                CompactDropdownMenuItem(
                                    text = { Text(volume.label) },
                                    onClick = {
                                        volumeMenu = false
                                        viewModel.switchVolume(volume.rootId)
                                    },
                                    leadingIcon = {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_storage),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    },
                                    trailingIcon = if (volume.rootId == state.volumeRootId) {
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
            }
        }
        if (!embedded && !selecting && !searchOpen && state.ready && !wideLayout) {
            Breadcrumb(
                path = state.pathLabel.trimStart('/'),
                onNavigate = { path -> viewModel.navigateRelative(path) },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        if (state.loading && state.entries.isNotEmpty()) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        } else {
            Spacer(Modifier.height(1.dp))
        }

        Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (wideLayout && !searchOpen) {
                LocalPathSidebar(
                    state = state,
                    viewModel = viewModel,
                    modifier = Modifier
                        .width(260.dp)
                        .fillMaxHeight(),
                )
                Box(
                    modifier = Modifier
                        .width(1.dp)
                        .fillMaxHeight()
                        .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.3f)),
                )
            }
        Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
            if (searchOpen && !embedded) {
                LocalSearchResultsPane(
                    viewModel = viewModel,
                    state = state,
                    onOpenResult = ::chooseSearchResult,
                )
            } else when {
                !state.ready && !state.loading -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = state.error
                                ?: stringResource(R.string.local_files_error_permission),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(16.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = onRequestLocalPermission) {
                                Text(stringResource(R.string.local_files_action_reauthorize))
                            }
                            Button(onClick = onBack) {
                                Text(stringResource(R.string.common_back))
                            }
                        }
                    }
                }
                state.loading && state.entries.isEmpty() -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
                state.entries.isEmpty() -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(R.string.local_files_empty),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                state.view == BrowserViewMode.Grid -> BoxWithConstraints(
                    modifier = Modifier.fillMaxSize(),
                ) {
                    val columns = fileGridColumns(maxWidth.value)
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Fixed(columns),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 8.dp,
                            end = 8.dp,
                            top = 4.dp,
                            bottom = 96.dp,
                        ),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        gridItems(state.entries, key = { it.key }) { entry ->
                            LocalEntryGridCard(
                                entry = entry,
                                selected = entry.key in state.selected,
                                selectionMode = selecting,
                                thumbUri = viewModel.openWithUri(entry),
                                onClick = {
                                    when {
                                        selecting -> viewModel.toggleSelected(entry.key)
                                        entry.isDir -> viewModel.open(entry)
                                        else -> openEntry(entry)
                                    }
                                },
                                onToggle = { viewModel.toggleSelected(entry.key) },
                            )
                        }
                    }
                }
                else -> LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 8.dp,
                        end = 8.dp,
                        top = 4.dp,
                        bottom = if (embedded) 16.dp else 96.dp,
                    ),
                    verticalArrangement = if (embedded) {
                        Arrangement.spacedBy(6.dp)
                    } else {
                        Arrangement.Top
                    },
                ) {
                    items(state.entries, key = { it.key }) { entry ->
                        LocalEntryRow(
                            entry = entry,
                            selected = entry.key in state.selected,
                            selectionMode = selecting,
                            thumbUri = viewModel.openWithUri(entry),
                            embeddedStyle = embedded,
                            onClick = {
                                when {
                                    selecting -> viewModel.toggleSelected(entry.key)
                                    else -> openEntry(entry)
                                }
                            },
                            onToggle = { viewModel.toggleSelected(entry.key) },
                            onMore = if (embedded) {
                                {
                                    viewModel.selectOnly(entry.key)
                                    moreSheet = true
                                }
                            } else {
                                null
                            },
                        )
                    }
                }
            }
            if (state.busy) {
                Surface(
                    modifier = Modifier.align(Alignment.TopCenter).padding(12.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (state.taskLabel == null) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                )
                            }
                            if (state.taskLabel == null) Spacer(Modifier.size(8.dp))
                            Text(
                                text = state.taskLabel
                                    ?: stringResource(R.string.local_files_working),
                                style = MaterialTheme.typography.bodySmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            if (state.taskLabel != null) {
                                TextButton(onClick = viewModel::cancelTask) {
                                    Text(stringResource(R.string.common_cancel))
                                }
                            }
                        }
                        if (state.taskLabel != null) {
                            val progress = state.taskProgress
                            if (progress != null) {
                                LinearProgressIndicator(
                                    progress = { progress },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            }
                        }
                    }
                }
            }
            if (!selecting && !searchOpen && state.ready && !state.busy && !embedded) {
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
        }

        if (selecting) {
            Box(modifier = if (embedded) Modifier else Modifier.navigationBarsPadding()) {
                SelectionBar(
                    count = selectedEntries.size,
                    showShare = false,
                    showMove = !state.busy,
                    showDelete = !state.busy,
                    onMove = {
                        openPicker(
                            LocalPickPurpose.Upload(selectedEntries, move = true),
                            forUpload = true,
                        )
                    },
                    onDelete = { confirmDelete = selectedEntries },
                    onShare = {},
                    onMore = { moreSheet = true },
                )
            }
        } else if (audioState.hasQueue && !embedded) {
            Box(modifier = Modifier.navigationBarsPadding()) {
                AudioPlayerBar(
                    state = audioState,
                    onTogglePlay = audioController::togglePlayPause,
                    onNext = audioController::next,
                    onPrevious = audioController::previous,
                    onSeek = audioController::seekTo,
                    onExpand = { audioController.setExpanded(true) },
                    onCollapse = { audioController.setExpanded(false) },
                    onClose = audioController::stop,
                )
            }
        }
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
                if (profile != null && session.roots.any { it.online != false }) {
                    SheetAction(R.drawable.ic_globe, R.string.local_files_action_import_copy) {
                        createSheet = false
                        openPicker(LocalPickPurpose.Import(move = false), forUpload = false)
                    }
                    SheetAction(R.drawable.ic_globe, R.string.local_files_action_import_move) {
                        createSheet = false
                        openPicker(LocalPickPurpose.Import(move = true), forUpload = false)
                    }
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
                if (!state.busy) {
                    SheetAction(R.string.copy_to) {
                        moreSheet = false
                        openPicker(
                            LocalPickPurpose.Upload(selectedEntries, move = false),
                            forUpload = true,
                        )
                    }
                }
                if (singleSelected != null) {
                    SheetAction(R.string.action_rename) {
                        moreSheet = false
                        renameEntry = singleSelected
                    }
                    SheetAction(R.string.file_details) {
                        moreSheet = false
                        detailsEntry = singleSelected
                    }
                    if (!singleSelected.isDir &&
                        detectKind(singleSelected.name, singleSelected.mimeType, false) == FileKind.File
                    ) {
                        SheetAction(R.string.action_open_as_text) {
                            moreSheet = false
                            previewForceText = true
                            previewEntries = listOf(singleSelected)
                            previewEntry = singleSelected
                        }
                    }
                    if (!singleSelected.isDir && singleSelected.name.endsWith(".zip", true)) {
                        SheetAction(R.string.extract) {
                            moreSheet = false
                            viewModel.extractZip(singleSelected)
                        }
                    }
                }
                if (selectedEntries.isNotEmpty()) {
                    SheetAction(R.string.zip_create) {
                        moreSheet = false
                        zipDialog = true
                    }
                }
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
            onConfirm = { name ->
                renameEntry = null
                viewModel.renameSelected(entry, name)
            },
        )
    }
    if (zipDialog) {
        TextInputDialog(
            title = stringResource(R.string.zip_create),
            initialValue = "archive.zip",
            confirmLabel = stringResource(R.string.dialog_create),
            onDismiss = { zipDialog = false },
            onConfirm = { name ->
                zipDialog = false
                viewModel.zipEntries(selectedEntries, name)
            },
        )
    }
    detailsEntry?.let { entry ->
        LocalDetailsDialog(
            viewModel = viewModel,
            entry = entry,
            path = viewModel.pathForEntry(entry),
            onDismiss = { detailsEntry = null },
        )
    }
    confirmDelete?.let { entries ->
        AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(stringResource(R.string.local_files_confirm_delete_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.local_files_confirm_delete_body,
                        entries.size,
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmDelete = null
                        viewModel.deleteEntries(entries)
                    },
                ) {
                    Text(
                        stringResource(R.string.selection_delete),
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
    state.conflictPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = viewModel::dismissConflict,
            title = { Text(stringResource(R.string.local_files_conflict_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.local_files_conflict_body))
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        prompt.conflictNames.take(4).forEach { name ->
                            FileNameText(
                                name = name,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (prompt.conflictNames.size > 4) {
                            Text(
                                text = "+${prompt.conflictNames.size - 4}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(
                        onClick = { viewModel.resolveLocalConflict(LocalConflictPolicy.KEEP_BOTH) },
                    ) {
                        Text(stringResource(R.string.local_files_conflict_keep_both))
                    }
                    TextButton(
                        onClick = { viewModel.resolveLocalConflict(LocalConflictPolicy.OVERWRITE) },
                    ) {
                        Text(
                            stringResource(R.string.local_files_conflict_overwrite),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissConflict) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
    state.zipConflictPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = viewModel::dismissZipConflict,
            title = { Text(stringResource(R.string.local_files_conflict_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.local_files_zip_conflict_body))
                    FileNameText(
                        name = prompt.zipName,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            },
            confirmButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    TextButton(onClick = { viewModel.resolveZipConflict(overwrite = false) }) {
                        Text(stringResource(R.string.local_files_conflict_keep_both))
                    }
                    TextButton(onClick = { viewModel.resolveZipConflict(overwrite = true) }) {
                        Text(
                            stringResource(R.string.local_files_conflict_overwrite),
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissZipConflict) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
    if (state.ready && state.error != null) {
        AlertDialog(
            onDismissRequest = viewModel::clearError,
            title = { Text(stringResource(R.string.operation_error)) },
            text = { Text(state.error.orEmpty()) },
            confirmButton = {
                TextButton(onClick = viewModel::clearError) {
                    Text(stringResource(R.string.file_close))
                }
            },
        )
    }
    if (pickerState.visible) {
        DirectoryPickerDialog(
            state = pickerState,
            viewModel = directoryPicker,
            onPick = { rootId, path ->
                val purpose = pickPurpose
                val rootAlias = pickerState.rootAlias
                directoryPicker.close()
                pickPurpose = null
                val active = profile
                when (purpose) {
                    is LocalPickPurpose.Upload -> {
                        if (isLocalStorageRootId(rootId)) {
                            viewModel.copySelectionLocal(
                                entries = purpose.entries,
                                targetRootId = rootId,
                                targetRelativePath = path,
                                move = purpose.move,
                            )
                        } else if (active != null) {
                            pendingTransfer = LocalPendingTransfer(
                                move = purpose.move,
                                destination = "$rootAlias:/$path",
                                rootId = rootId,
                                path = path,
                                entries = purpose.entries,
                            )
                        }
                    }
                    is LocalPickPurpose.Import -> if (active != null) {
                        viewModel.importFromServer(
                            profile = active,
                            rootId = rootId,
                            sourcePath = path,
                            move = purpose.move,
                        )
                    }
                    null -> Unit
                }
            },
        )
    }
    if (embedded && searchOpen) {
        LocalSearchDialog(
            viewModel = viewModel,
            state = state,
            input = searchInput,
            onInputChange = { value ->
                searchInput = value
                viewModel.search(value)
            },
            onClear = {
                searchInput = ""
                viewModel.search("")
            },
            onClose = {
                searchOpen = false
                searchInput = ""
                viewModel.clearSearch()
            },
            onOpenResult = ::chooseSearchResult,
        )
    }
    pendingTransfer?.let { pending ->
        val active = profile
        TransferConfirmDialog(
            move = pending.move,
            destination = pending.destination,
            count = pending.entries.size,
            allowPreserveMtime = false,
            initialPreserveMtime = true,
            onDismiss = { pendingTransfer = null },
            onConfirm = {
                pendingTransfer = null
                if (active != null) {
                    viewModel.copySelectionToServer(
                        profile = active,
                        rootId = pending.rootId,
                        destPath = pending.path,
                        entries = pending.entries,
                        move = pending.move,
                    )
                }
            },
        )
    }
}

@Composable
private fun LocalPathSidebar(
    state: LocalFilesUiState,
    viewModel: LocalFilesViewModel,
    modifier: Modifier = Modifier,
) {
    val pathLabel = state.pathLabel.trim('/')
    val segments = pathLabel.split('/').filter { it.isNotEmpty() }
    LazyColumn(
        modifier = modifier.background(MaterialTheme.colorScheme.surface),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(
            start = 8.dp,
            end = 8.dp,
            top = 10.dp,
            bottom = 24.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        if (state.volumes.size > 1) {
            item(key = "volumes-header") {
                Text(
                    text = stringResource(R.string.local_storage_volume),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
            items(state.volumes, key = { "volume-${it.rootId}" }) { volume ->
                LocalSidebarRow(
                    label = volume.label,
                    selected = volume.rootId == state.volumeRootId,
                    depth = 0,
                    leading = {
                        Icon(
                            painter = painterResource(R.drawable.ic_storage),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    },
                    trailing = if (volume.rootId == state.volumeRootId) {
                        {
                            Icon(
                                Icons.Filled.Check,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    } else {
                        null
                    },
                    onClick = {
                        if (state.busy) return@LocalSidebarRow
                        viewModel.switchVolume(volume.rootId)
                    },
                )
            }
        }
        item(key = "path-header") {
            Text(
                text = stringResource(R.string.local_files_path),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            )
        }
        item(key = "path-root") {
            LocalSidebarRow(
                label = state.volumeLabel.ifBlank {
                    stringResource(R.string.local_storage_title)
                },
                selected = segments.isEmpty(),
                depth = 0,
                leading = {
                    Icon(
                        painter = painterResource(R.drawable.ic_storage),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                },
                onClick = {
                    if (!state.busy && segments.isNotEmpty()) viewModel.navigateRelative("")
                },
            )
        }
        itemsIndexed(segments, key = { index, _ -> "path-$index" }) { index, segment ->
            val targetPath = segments.take(index + 1).joinToString("/")
            LocalSidebarRow(
                label = segment,
                selected = index == segments.lastIndex,
                depth = index + 1,
                leading = {
                    Icon(
                        painter = painterResource(R.drawable.ic_file_folder),
                        contentDescription = null,
                        tint = fileIconColor(FileKind.Folder),
                        modifier = Modifier.size(18.dp),
                    )
                },
                onClick = {
                    if (!state.busy && index != segments.lastIndex) {
                        viewModel.navigateRelative(targetPath)
                    }
                },
            )
        }
    }
}

@Composable
private fun LocalSidebarRow(
    label: String,
    selected: Boolean,
    depth: Int,
    leading: @Composable () -> Unit,
    onClick: () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
            )
            .clickable(onClick = onClick)
            .padding(
                start = (10 + depth * 12).dp,
                end = 8.dp,
                top = 4.dp,
                bottom = 4.dp,
            )
            .heightIn(min = 44.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.size(22.dp), contentAlignment = Alignment.Center) {
            leading()
        }
        Spacer(Modifier.size(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        trailing?.invoke()
    }
}

@Composable
private fun LocalSearchResultRow(
    result: LocalSearchResult,
    thumbUri: Uri?,
    onClick: () -> Unit,
) {
    BrowserFileRow(
        name = result.entry.name,
        details = result.relativePath,
        selected = false,
        selectionMode = false,
        selectOnClick = false,
        horizontalPadding = 8.dp,
        verticalPadding = 6.dp,
        onEntry = onClick,
        onToggle = {},
        leading = {
            LocalEntryThumb(
                entry = result.entry,
                thumbUri = thumbUri,
                selected = false,
                selectionMode = false,
                modifier = Modifier.size(48.dp),
                iconSize = 28.dp,
            )
        },
    )
}

@Composable
private fun LocalEntryRow(
    entry: LocalEntry,
    selected: Boolean,
    selectionMode: Boolean,
    thumbUri: Uri?,
    onClick: () -> Unit,
    onToggle: () -> Unit,
    embeddedStyle: Boolean = false,
    onMore: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val details = if (entry.isDir) {
        relativeTimeText(entry.modified)
    } else {
        Formatter.formatShortFileSize(context, entry.size) + " · " +
            relativeTimeText(entry.modified)
    }
    val access = if (!entry.writable) stringResource(R.string.file_read_only) else null
    val row: @Composable () -> Unit = {
        BrowserFileRow(
            name = entry.name,
            details = details,
            selected = selected,
            selectionMode = selectionMode,
            accessLabel = access,
            minHeight = if (embeddedStyle) 76.dp else 60.dp,
            horizontalPadding = if (embeddedStyle) 16.dp else 8.dp,
            verticalPadding = if (embeddedStyle) 8.dp else 6.dp,
            onEntry = onClick,
            onToggle = onToggle,
            trailing = if (embeddedStyle && onMore != null) {
                {
                    IconButton(
                        onClick = onMore,
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.file_more),
                            modifier = Modifier.size(18.dp),
                        )
                    }
                }
            } else {
                null
            },
            leading = {
                LocalEntryThumb(
                    entry = entry,
                    thumbUri = thumbUri,
                    selected = selected,
                    selectionMode = selectionMode,
                    showCheckbox = embeddedStyle,
                    onCheckboxToggle = if (embeddedStyle) onToggle else null,
                    modifier = Modifier.size(if (embeddedStyle) 56.dp else 48.dp),
                    iconSize = if (embeddedStyle) 32.dp else 28.dp,
                )
            },
        )
    }
    if (embeddedStyle) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(10.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(
                1.dp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.45f),
            ),
        ) {
            row()
        }
    } else {
        row()
    }
}

@Composable
private fun LocalEntryGridCard(
    entry: LocalEntry,
    selected: Boolean,
    selectionMode: Boolean,
    thumbUri: Uri?,
    onClick: () -> Unit,
    onToggle: () -> Unit,
) {
    val context = LocalContext.current
    val details = if (entry.isDir) {
        relativeTimeText(entry.modified)
    } else {
        Formatter.formatShortFileSize(context, entry.size) + " · " +
            relativeTimeText(entry.modified)
    }
    val access = if (!entry.writable) stringResource(R.string.file_read_only) else null
    val kind = detectKind(entry.name, entry.mimeType, entry.isDir)
    val baseLabel = stringResource(R.string.file_item_description, entry.name, fileKindLabel(kind))
    val label = if (access != null) "$baseLabel, $access" else baseLabel
    BrowserFileGridCard(
        name = entry.name,
        meta = details,
        selected = selected,
        accessLabel = access,
        contentDescription = label,
        onEntry = onClick,
        onToggle = onToggle,
        leading = {
            LocalEntryThumb(
                entry = entry,
                thumbUri = thumbUri,
                selected = selected,
                selectionMode = selectionMode,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1.5f),
                iconSize = 40.dp,
            )
        },
    )
}

@Composable
private fun LocalEntryThumb(
    entry: LocalEntry,
    thumbUri: Uri?,
    selected: Boolean,
    selectionMode: Boolean,
    modifier: Modifier = Modifier,
    iconSize: androidx.compose.ui.unit.Dp = 28.dp,
    showCheckbox: Boolean = false,
    onCheckboxToggle: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val kind = detectKind(entry.name, entry.mimeType, entry.isDir)
    var videoFrame by remember(entry.key, entry.modified, thumbUri) {
        mutableStateOf<Bitmap?>(null)
    }
    LaunchedEffect(kind, thumbUri, entry.key, entry.modified) {
        if (kind == FileKind.Video && thumbUri != null) {
            videoFrame = withContext(Dispatchers.IO) {
                runCatching {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(context, thumbUri)
                        retriever.getFrameAtTime(0)
                    } finally {
                        retriever.release()
                    }
                }.getOrNull()
            }
        }
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center,
    ) {
        when {
            kind == FileKind.Image && thumbUri != null -> AsyncImage(
                model = thumbUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            kind == FileKind.Video && videoFrame != null -> Image(
                bitmap = videoFrame?.asImageBitmap() ?: return@Box,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            else -> Icon(
                painter = painterResource(fileIconRes(kind)),
                contentDescription = null,
                tint = fileIconColor(kind),
                modifier = Modifier.size(iconSize),
            )
        }
        if (selected) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)),
            )
        }
        if (showCheckbox || selectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(3.dp)
                    .size(18.dp)
                    .clip(RoundedCornerShape(3.dp))
                    .background(
                        if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.surface
                        },
                    )
                    .border(
                        1.dp,
                        if (selected) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        },
                        RoundedCornerShape(3.dp),
                    )
                    .clickable(enabled = onCheckboxToggle != null) {
                        onCheckboxToggle?.invoke()
                    },
                contentAlignment = Alignment.Center,
            ) {
                if (selected) {
                    Icon(
                        Icons.Filled.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(12.dp),
                    )
                }
            }
        }
    }
}


@Composable
private fun LocalPreviewHost(
    embedded: Boolean,
    viewModel: LocalFilesViewModel,
    entries: List<LocalEntry>,
    initialEntry: LocalEntry,
    forceText: Boolean,
    onOpenWith: (LocalEntry) -> Unit,
    onOpenLocalLink: (String) -> Unit,
    onPauseAudio: () -> Unit,
    onResumeAudio: () -> Unit,
    onClose: () -> Unit,
) {
    if (embedded && !isLocalTextPreview(initialEntry, forceText)) {
        Dialog(
            onDismissRequest = onClose,
            properties = DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            LocalPreviewOverlay(
                viewModel = viewModel,
                entries = entries,
                initialEntry = initialEntry,
                forceText = forceText,
                onOpenWith = onOpenWith,
                onOpenLocalLink = onOpenLocalLink,
                onClose = onClose,
                onPauseAudio = onPauseAudio,
                onResumeAudio = onResumeAudio,
            )
        }
    } else {
        LocalPreviewOverlay(
            viewModel = viewModel,
            entries = entries,
            initialEntry = initialEntry,
            forceText = forceText,
            onOpenWith = onOpenWith,
            onOpenLocalLink = onOpenLocalLink,
            onClose = onClose,
            onPauseAudio = onPauseAudio,
            onResumeAudio = onResumeAudio,
            embeddedInline = embedded && isLocalTextPreview(initialEntry, forceText),
        )
    }
}

@Composable
private fun LocalSearchResultsPane(
    viewModel: LocalFilesViewModel,
    state: LocalFilesUiState,
    onOpenResult: (LocalSearchResult) -> Unit,
) {
    when {
        state.searchError != null -> Box(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = state.searchError,
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        state.searchQuery.isBlank() -> Box(
            modifier = Modifier.fillMaxSize().padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.local_files_search_hint),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
        state.searchLoading && state.searchResults.isEmpty() -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            CircularProgressIndicator()
        }
        state.searchResults.isEmpty() -> Box(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = stringResource(R.string.search_no_results),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        else -> LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 8.dp,
                end = 8.dp,
                top = 4.dp,
                bottom = 24.dp,
            ),
        ) {
            items(state.searchResults, key = { it.entry.key }) { result ->
                LocalSearchResultRow(
                    result = result,
                    thumbUri = viewModel.openWithUri(result.entry),
                    onClick = { onOpenResult(result) },
                )
            }
        }
    }
}

@Composable
private fun LocalSearchDialog(
    viewModel: LocalFilesViewModel,
    state: LocalFilesUiState,
    input: String,
    onInputChange: (String) -> Unit,
    onClear: () -> Unit,
    onClose: () -> Unit,
    onOpenResult: (LocalSearchResult) -> Unit,
) {
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = MaterialTheme.colorScheme.background,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .navigationBarsPadding(),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 4.dp, end = 8.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    IconButton(onClick = onClose) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.common_back),
                        )
                    }
                    BrowserSearchField(
                        value = input,
                        onValueChange = onInputChange,
                        onClear = onClear,
                        placeholder = stringResource(R.string.local_files_search_hint),
                        modifier = Modifier.weight(1f),
                    )
                }
                LocalSearchResultsPane(
                    viewModel = viewModel,
                    state = state,
                    onOpenResult = onOpenResult,
                )
            }
        }
    }
}
