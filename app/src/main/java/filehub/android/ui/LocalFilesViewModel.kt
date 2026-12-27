package filehub.android.ui

import filehub.android.data.local.uniqueLocalFolder
import filehub.android.data.local.replaceLocalEntryBytes
import filehub.android.data.local.localTaskErrorRes
import filehub.android.data.local.LocalTaskSpec
import filehub.android.data.local.LocalTaskLauncher
import filehub.android.data.local.LOCAL_TASK_ZIP
import filehub.android.data.local.LOCAL_TASK_TRANSFER
import filehub.android.data.local.LOCAL_TASK_EXTRACT
import filehub.android.data.local.KEY_TASK_RESULT_TYPE
import filehub.android.data.local.KEY_TASK_RESULT_MOVE
import filehub.android.data.local.KEY_TASK_RESULT_ERROR
import filehub.android.data.local.KEY_TASK_RESULT_COUNT
import filehub.android.data.local.KEY_TASK_PROGRESS
import filehub.android.data.local.KEY_TASK_LABEL
import androidx.work.WorkInfo
import android.os.Build
import android.os.SystemClock
import android.graphics.Matrix
import android.graphics.Bitmap
import java.nio.charset.CodingErrorAction
import java.nio.charset.Charset
import java.nio.ByteBuffer
import java.io.ByteArrayOutputStream
import io.noties.markwon.image.ImageItem
import filehub.android.data.playback.AudioTrack
import filehub.android.core.model.resolveMarkdownLink
import filehub.android.core.model.detectKind
import filehub.android.core.model.FileKind
import android.text.format.Formatter
import android.media.MediaMetadataRetriever
import kotlinx.coroutines.delay
import java.security.MessageDigest
import filehub.android.data.transfer.TransferStatus
import filehub.android.data.BrowserStateRepository
import filehub.android.data.BrowserState
import filehub.android.data.local.LocalStorageVolume
import filehub.android.data.local.LocalFsException
import filehub.android.data.local.LocalFsErrorKind
import filehub.android.data.local.LOCAL_STORAGE_ROOT_ID
import android.media.ExifInterface
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import java.io.File
import filehub.android.core.model.BrowserViewMode
import android.graphics.BitmapFactory
import android.app.Application
import android.net.Uri
import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import filehub.android.FileHubApplication
import filehub.android.R
import filehub.android.core.model.FileEntry
import filehub.android.core.model.FileSort
import filehub.android.core.model.ServerProfile
import filehub.android.core.model.SortOrder
import filehub.android.core.rethrowIfCancellation
import filehub.android.data.FilesRepository
import filehub.android.data.SessionRepository
import filehub.android.data.local.LocalBrowserFs
import filehub.android.data.local.LocalBrowserFsFactory
import filehub.android.data.local.LocalEntry
import filehub.android.data.local.localFileNameValid
import filehub.android.data.local.SettingsStore
import filehub.android.data.sync.LocalFolderAccess
import filehub.android.data.transfer.TransferRepository
import filehub.android.data.toUserMessage
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun sortLocalEntries(
    entries: List<LocalEntry>,
    sort: FileSort,
    order: SortOrder,
): List<LocalEntry> {
    val comparator: Comparator<LocalEntry> = when (sort) {
        FileSort.Name -> compareBy<LocalEntry> { it.name.lowercase() }
        FileSort.Size -> compareBy<LocalEntry> { it.size }
        FileSort.Modified -> compareBy<LocalEntry> { it.modified }
    }.let { if (order == SortOrder.Desc) it.reversed() else it }
    return entries.sortedWith(
        compareByDescending<LocalEntry> { it.isDir }.then(comparator),
    )
}

internal const val LOCAL_STATE_NAMESPACE = "local-storage:"

internal fun localStateScopeFor(access: String, identity: String): String {
    val digest = MessageDigest.getInstance("SHA-256")
        .digest(identity.toByteArray(Charsets.UTF_8))
        .take(12)
        .joinToString("") { "%02x".format(it) }
    return "$LOCAL_STATE_NAMESPACE$access:$digest"
}

internal fun localRelativePathLabel(pathLabel: String): String = pathLabel.trim('/')

data class LocalTextDocument(
    val text: String,
    val encoding: String,
    val bom: Boolean,
)

private fun encodingKey(charset: Charset): String = when (charset.name().uppercase()) {
    "UTF-8" -> "utf-8"
    "UTF-16LE" -> "utf-16le"
    "UTF-16BE" -> "utf-16be"
    "GBK" -> "gbk"
    "GB18030" -> "gb18030"
    "BIG5" -> "big5"
    "SHIFT_JIS" -> "shift_jis"
    "EUC-KR" -> "euc-kr"
    "WINDOWS-1250" -> "windows-1250"
    "WINDOWS-1251" -> "windows-1251"
    "WINDOWS-1252" -> "windows-1252"
    "ISO-8859-1" -> "iso-8859-1"
    "ISO-8859-15" -> "iso-8859-15"
    else -> charset.name().lowercase()
}

private fun decodeStrict(bytes: ByteArray, offset: Int, charset: Charset): String? {
    val decoder = charset.newDecoder()
        .onMalformedInput(CodingErrorAction.REPORT)
        .onUnmappableCharacter(CodingErrorAction.REPORT)
    return runCatching {
        decoder.decode(ByteBuffer.wrap(bytes, offset, bytes.size - offset)).toString()
    }.getOrNull()
}

internal fun decodeLocalText(bytes: ByteArray, requested: String?): LocalTextDocument {
    if (requested != null) {
        val charset = Charset.forName(requested)
        var offset = 0
        var bom = false
        when {
            bytes.size >= 3 && bytes[0] == 0xEF.toByte() &&
                bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte() -> {
                offset = 3
                bom = true
            }
            bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte() -> {
                offset = 2
                bom = true
            }
            bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte() -> {
                offset = 2
                bom = true
            }
        }
        val text = String(bytes, offset, bytes.size - offset, charset)
        return LocalTextDocument(text.removePrefix("\uFEFF"), encodingKey(charset), bom)
    }
    if (bytes.size >= 3 && bytes[0] == 0xEF.toByte() &&
        bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
    ) {
        return LocalTextDocument(
            text = String(bytes, 3, bytes.size - 3, Charsets.UTF_8),
            encoding = "utf-8",
            bom = true,
        )
    }
    if (bytes.size >= 2 && bytes[0] == 0xFF.toByte() && bytes[1] == 0xFE.toByte()) {
        return LocalTextDocument(
            text = String(bytes, 2, bytes.size - 2, Charsets.UTF_16LE),
            encoding = "utf-16le",
            bom = true,
        )
    }
    if (bytes.size >= 2 && bytes[0] == 0xFE.toByte() && bytes[1] == 0xFF.toByte()) {
        return LocalTextDocument(
            text = String(bytes, 2, bytes.size - 2, Charsets.UTF_16BE),
            encoding = "utf-16be",
            bom = true,
        )
    }
    decodeStrict(bytes, 0, Charsets.UTF_8)?.let {
        return LocalTextDocument(it.removePrefix("\uFEFF"), "utf-8", bom = false)
    }
    for (name in listOf("GB18030", "Big5", "Shift_JIS")) {
        val charset = runCatching { Charset.forName(name) }.getOrNull() ?: continue
        decodeStrict(bytes, 0, charset)?.let {
            return LocalTextDocument(it, encodingKey(charset), bom = false)
        }
    }
    val fallback = Charset.forName("windows-1252")
    return LocalTextDocument(
        text = String(bytes, fallback).removePrefix("\uFEFF"),
        encoding = "windows-1252",
        bom = false,
    )
}

internal fun encodeLocalText(content: String, encoding: String, bom: Boolean): ByteArray {
    val charset = Charset.forName(encoding)
    val body = content.toByteArray(charset)
    if (!bom) return body
    val prefix = when (charset.name().uppercase()) {
        "UTF-8" -> byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        "UTF-16LE" -> byteArrayOf(0xFF.toByte(), 0xFE.toByte())
        "UTF-16BE" -> byteArrayOf(0xFE.toByte(), 0xFF.toByte())
        else -> ByteArray(0)
    }
    return prefix + body
}

enum class LocalConflictPolicy {
    KEEP_BOTH,
    OVERWRITE,
}

data class LocalConflictPrompt(
    val entries: List<LocalEntry>,
    val targetRootId: Long,
    val targetPath: String,
    val move: Boolean,
    val conflictNames: List<String>,
)

data class LocalZipConflictPrompt(
    val entries: List<LocalEntry>,
    val dirKey: String,
    val zipName: String,
)

data class LocalSearchResult(
    val entry: LocalEntry,
    val relativePath: String,
)

data class LocalFilesUiState(
    val ready: Boolean = false,
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val currentKey: String = "",
    val rootLabel: String = "",
    val access: String = "",
    val volumes: List<LocalStorageVolume> = emptyList(),
    val volumeRootId: Long = LOCAL_STORAGE_ROOT_ID,
    val volumeLabel: String = "",
    val pathLabel: String = "/",
    val parentKey: String? = null,
    val entries: List<LocalEntry> = emptyList(),
    val selected: Set<String> = emptySet(),
    val sort: FileSort = FileSort.Name,
    val order: SortOrder = SortOrder.Asc,
    val view: BrowserViewMode = BrowserViewMode.List,
    val restore: ScrollRestore? = null,
    val busy: Boolean = false,
    val taskProgress: Float? = null,
    val taskLabel: String? = null,
    val conflictPrompt: LocalConflictPrompt? = null,
    val zipConflictPrompt: LocalZipConflictPrompt? = null,
    val searchQuery: String = "",
    val searchResults: List<LocalSearchResult> = emptyList(),
    val searchLoading: Boolean = false,
    val searchError: String? = null,
    val searchRequestToken: Int = 0,
    val error: String? = null,
    val message: String? = null,
)

private data class LocalUploadPlan(
    val dirs: MutableSet<String> = linkedSetOf(),
    val files: MutableList<Pair<LocalEntry, String>> = mutableListOf(),
)

private data class RemoteDownloadFile(
    val path: String,
    val relativePath: String,
    val name: String,
    val size: Long,
    val mtime: Long,
    val mimeType: String,
)

private data class RemoteDownloadPlan(
    val dirs: MutableList<String> = mutableListOf(),
    val files: MutableList<RemoteDownloadFile> = mutableListOf(),
)

class LocalFilesViewModel(
    private val application: Application,
    private val transferRepository: TransferRepository,
    private val filesRepository: FilesRepository,
    private val sessionRepository: SessionRepository,
    private val settingsStore: SettingsStore,
    private val browserStateRepository: BrowserStateRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(LocalFilesUiState())
    val state: StateFlow<LocalFilesUiState> = _state.asStateFlow()

    private var fs: LocalBrowserFs? = null
    private var showHidden = false
    private var initialized = false
    private var expectedLocalTaskWorkId: String? = null
    private var observedLocalTaskWorkId: String? = null
    private var searchJob: Job? = null
    private var stateProfileId: String = ""

    private val viewState = BrowserViewStateController(
        repository = browserStateRepository,
        scope = viewModelScope,
        defaultSort = FileSort.Name,
        defaultOrder = SortOrder.Asc,
        defaultView = BrowserViewMode.List,
    )
    private val selection = BrowserSelectionController()

    init {
        viewModelScope.launch {
            sessionRepository.state
                .map { it.showHidden }
                .distinctUntilChanged()
                .collect { value ->
                    showHidden = value
                    if (initialized && fs != null) refresh()
                }
        }
        viewModelScope.launch {
            var finished = emptySet<String>()
            transferRepository.items.collect { items ->
                val terminal = items.filter {
                    it.status == TransferStatus.COMPLETED ||
                        it.status == TransferStatus.FAILED ||
                        it.status == TransferStatus.CANCELLED
                }.mapTo(mutableSetOf()) { it.id }
                val newlyFinished = terminal.any { it !in finished }
                finished = terminal
                if (newlyFinished && initialized && fs != null && _state.value.ready) {
                    refresh()
                }
            }
        }
        viewModelScope.launch {
            LocalTaskLauncher.workInfos(application).collect { infos ->
                val info = infos.lastOrNull() ?: return@collect
                val workId = info.id.toString()
                when (info.state) {
                    WorkInfo.State.RUNNING,
                    WorkInfo.State.ENQUEUED,
                    WorkInfo.State.BLOCKED,
                    -> {
                        observedLocalTaskWorkId = workId
                        val rawProgress = info.progress.getFloat(KEY_TASK_PROGRESS, Float.NaN)
                        val progress = if (rawProgress.isNaN()) {
                            _state.value.taskProgress
                        } else {
                            rawProgress.coerceIn(0f, 1f)
                        }
                        val label = info.progress.getString(KEY_TASK_LABEL)
                            ?: _state.value.taskLabel
                            ?: application.getString(R.string.local_files_working)
                        _state.value = _state.value.copy(
                            busy = true,
                            taskProgress = progress,
                            taskLabel = label,
                        )
                    }
                    WorkInfo.State.SUCCEEDED,
                    WorkInfo.State.FAILED,
                    WorkInfo.State.CANCELLED,
                    -> {
                        val matches = expectedLocalTaskWorkId == workId ||
                            observedLocalTaskWorkId == workId
                        if (!matches) return@collect
                        expectedLocalTaskWorkId = null
                        observedLocalTaskWorkId = null
                        when (info.state) {
                            WorkInfo.State.SUCCEEDED -> {
                                val type = info.outputData.getString(KEY_TASK_RESULT_TYPE)
                                val count = info.outputData.getInt(KEY_TASK_RESULT_COUNT, 0)
                                val move = info.outputData.getBoolean(KEY_TASK_RESULT_MOVE, false)
                                val message = when (type) {
                                    LOCAL_TASK_TRANSFER -> application.getString(
                                        if (move) R.string.local_files_message_local_moved
                                        else R.string.local_files_message_local_copied,
                                        count,
                                    )
                                    else -> application.getString(R.string.local_files_archive_done)
                                }
                                _state.value = _state.value.copy(
                                    busy = false,
                                    taskProgress = null,
                                    taskLabel = null,
                                    selected = selection.clear(),
                                    message = message,
                                )
                                loadCurrent()
                            }
                            WorkInfo.State.FAILED -> {
                                val kind = info.outputData.getString(KEY_TASK_RESULT_ERROR)
                                val res = localTaskErrorRes(kind)
                                _state.value = _state.value.copy(
                                    busy = false,
                                    taskProgress = null,
                                    taskLabel = null,
                                    error = if (res != null) {
                                        application.getString(res)
                                    } else {
                                        application.getString(R.string.local_files_error_operation)
                                    },
                                )
                            }
                            WorkInfo.State.CANCELLED -> {
                                _state.value = _state.value.copy(
                                    busy = false,
                                    taskProgress = null,
                                    taskLabel = null,
                                    message = application.getString(
                                        R.string.local_files_archive_cancelled,
                                    ),
                                )
                            }
                            else -> Unit
                        }
                    }
                    else -> Unit
                }
            }
        }
    }

    private suspend fun stateScopeFor(opened: LocalBrowserFs): String {
        val identity = if (opened.access == LocalFolderAccess.SAF) {
            settingsStore.localDirectorySafUriValue()
        } else {
            opened.rootKey
        }
        return localStateScopeFor(opened.access, identity)
    }

    private fun persistCurrentState() {
        val scope = stateProfileId
        if (scope.isBlank()) return
        val current = _state.value
        if (!current.ready || current.currentKey.isEmpty()) return
        viewState.persist(
            scopeId = scope,
            rootId = current.volumeRootId,
            path = localRelativePathLabel(current.pathLabel),
        )
    }

    fun reportScroll(
        currentKey: String,
        view: BrowserViewMode,
        index: Int,
        offset: Int,
        persist: Boolean,
    ) {
        viewState.reportScroll(
            isCurrent = _state.value.currentKey == currentKey,
            view = view,
            index = index,
            offset = offset,
            persist = persist,
            persistAction = { persistCurrentState() },
        )
    }

    fun consumeRestore() {
        viewState.consumeRestore()
        _state.value = _state.value.copy(restore = null)
    }

    fun search(query: String) {
        val current = fs ?: return
        val dirKey = _state.value.currentKey
        val trimmed = query.trim()
        searchJob?.cancel()
        if (trimmed.isEmpty()) {
            _state.value = _state.value.copy(
                searchQuery = query,
                searchResults = emptyList(),
                searchLoading = false,
                searchError = null,
            )
            return
        }
        _state.value = _state.value.copy(
            searchQuery = query,
            searchResults = emptyList(),
            searchLoading = true,
            searchError = null,
        )
        searchJob = viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching { searchLocalRecursive(current, dirKey, trimmed) }
            }
            if (_state.value.currentKey != dirKey || _state.value.searchQuery != query) {
                return@launch
            }
            result.onSuccess { results ->
                _state.value = _state.value.copy(
                    searchResults = results,
                    searchLoading = false,
                    searchError = null,
                )
            }.onFailure { error ->
                if (error is CancellationException) throw error
                _state.value = _state.value.copy(
                    searchResults = emptyList(),
                    searchLoading = false,
                    searchError = error.localErrorMessage(application),
                )
            }
        }
    }

    fun clearSearch() {
        searchJob?.cancel()
        searchJob = null
        _state.value = _state.value.copy(
            searchQuery = "",
            searchResults = emptyList(),
            searchLoading = false,
            searchError = null,
        )
    }

    fun requestSearch() {
        _state.value = _state.value.copy(
            searchRequestToken = _state.value.searchRequestToken + 1,
        )
    }

    suspend fun listFolders(relativePath: String): List<LocalEntry> = withContext(Dispatchers.IO) {
        val current = fs ?: return@withContext emptyList()
        runCatching {
            current.list(current.keyForRelative(relativePath), showHidden)
                .filter { it.isDir }
        }.getOrDefault(emptyList())
    }

    private suspend fun searchLocalRecursive(
        current: LocalBrowserFs,
        startKey: String,
        query: String,
    ): List<LocalSearchResult> {
        val results = mutableListOf<LocalSearchResult>()
        val queue = ArrayDeque<Triple<String, String, Int>>()
        queue += Triple(startKey, "", 0)
        var visited = 0
        while (queue.isNotEmpty() && results.size < MAX_SEARCH_RESULTS) {
            currentCoroutineContext().ensureActive()
            val (dirKey, prefix, depth) = queue.removeFirst()
            if (depth > MAX_SEARCH_DEPTH) continue
            val children = runCatching { current.list(dirKey, showHidden) }.getOrNull()
                ?: continue
            for (child in children) {
                currentCoroutineContext().ensureActive()
                visited += 1
                if (visited > MAX_SEARCH_VISITED) break
                val relative = if (prefix.isEmpty()) child.name else "$prefix/${child.name}"
                if (child.name.contains(query, ignoreCase = true)) {
                    results += LocalSearchResult(child, relative)
                    if (results.size >= MAX_SEARCH_RESULTS) break
                }
                if (child.isDir) {
                    queue += Triple(child.key, relative, depth + 1)
                }
            }
            if (visited > MAX_SEARCH_VISITED) break
        }
        return results.sortedWith(
            compareByDescending<LocalSearchResult> { it.entry.isDir }
                .thenBy { it.relativePath.lowercase() },
        )
    }

    suspend fun relativeEntry(path: String): LocalEntry? = withContext(Dispatchers.IO) {
        val current = fs ?: return@withContext null
        runCatching { current.entry(current.keyForRelative(path)) }.getOrNull()
    }

    fun pathForEntry(entry: LocalEntry): String {
        val current = fs ?: return entry.name
        return runCatching { current.pathLabel(entry.key) }.getOrElse { entry.name }
    }

    private suspend fun openRoot(rootId: Long): LocalBrowserFs? =
        if (rootId == LOCAL_STORAGE_ROOT_ID) {
            LocalBrowserFsFactory.openConfigured(application, settingsStore)
        } else {
            LocalBrowserFsFactory.openLocalRoot(application, settingsStore, rootId)
        }

    fun initialize() {
        if (initialized) return
        initialized = true
        viewModelScope.launch {
            val opened = openRoot(LOCAL_STORAGE_ROOT_ID)
            if (opened == null) {
                _state.value = LocalFilesUiState(
                    ready = false,
                    loading = false,
                    error = application.getString(R.string.local_files_error_permission),
                )
                return@launch
            }
            fs = opened
            val scope = stateScopeFor(opened)
            stateProfileId = scope
            val rootLabel = opened.rootLabel.ifBlank {
                application.getString(R.string.local_storage_title)
            }
            val volumes = if (opened.access == LocalFolderAccess.FILE) {
                LocalBrowserFsFactory.storageVolumes(application)
            } else {
                emptyList()
            }
            val snapshot = viewState.load(scope, LOCAL_STORAGE_ROOT_ID, "")
            selection.clear()
            _state.value = LocalFilesUiState(
                ready = true,
                loading = true,
                currentKey = opened.rootKey,
                rootLabel = rootLabel,
                access = opened.access,
                volumes = volumes,
                volumeRootId = LOCAL_STORAGE_ROOT_ID,
                volumeLabel = rootLabel,
                pathLabel = opened.pathLabel(opened.rootKey),
                parentKey = null,
                sort = snapshot.sort,
                order = snapshot.order,
                view = snapshot.view,
                restore = snapshot.restore,
            )
            loadCurrent()
        }
    }

    fun switchVolume(rootId: Long) {
        val current = _state.value
        if (current.busy || rootId == current.volumeRootId) return
        if (rootId != LOCAL_STORAGE_ROOT_ID &&
            current.volumes.none { it.rootId == rootId }
        ) {
            return
        }
        persistCurrentState()
        viewModelScope.launch {
            selection.clear()
            _state.value = current.copy(
                loading = true,
                entries = emptyList(),
                selected = selection.clear(),
                error = null,
                pathLabel = "/",
                parentKey = null,
                searchQuery = "",
                searchResults = emptyList(),
                searchLoading = false,
                searchError = null,
            )
            val opened = openRoot(rootId)
            if (opened == null) {
                _state.value = _state.value.copy(
                    loading = false,
                    error = application.getString(R.string.local_files_error_permission),
                )
                return@launch
            }
            fs = opened
            val scope = stateScopeFor(opened)
            stateProfileId = scope
            val rootLabel = opened.rootLabel.ifBlank {
                application.getString(R.string.local_storage_title)
            }
            val snapshot = viewState.load(scope, rootId, "")
            _state.value = _state.value.copy(
                ready = true,
                loading = true,
                currentKey = opened.rootKey,
                rootLabel = rootLabel,
                access = opened.access,
                volumeRootId = rootId,
                volumeLabel = rootLabel,
                pathLabel = opened.pathLabel(opened.rootKey),
                parentKey = null,
                error = null,
                entries = emptyList(),
                sort = snapshot.sort,
                order = snapshot.order,
                view = snapshot.view,
                restore = snapshot.restore,
            )
            loadCurrent()
        }
    }

    fun retryIfNotReady() {
        if (!_state.value.ready) {
            initialized = false
            initialize()
        }
    }

    fun onResume() {
        val current = _state.value
        if (!current.ready) {
            retryIfNotReady()
            return
        }
        if (current.loading || current.busy || current.refreshing) return
        refreshInternal(showIndicator = false)
    }

    fun refresh() {
        if (_state.value.busy) return
        refreshInternal(showIndicator = true)
    }

    private fun refreshInternal(showIndicator: Boolean) {
        if (fs == null) return
        viewModelScope.launch {
            val startedAt = SystemClock.elapsedRealtime()
            _state.value = if (showIndicator) {
                _state.value.copy(refreshing = true, error = null)
            } else {
                _state.value.copy(error = null)
            }
            loadCurrent()
            if (showIndicator) {
                val remaining = MIN_REFRESH_VISIBLE_MS -
                    (SystemClock.elapsedRealtime() - startedAt)
                if (remaining > 0) delay(remaining)
                _state.value = _state.value.copy(refreshing = false)
            }
        }
    }

    private suspend fun loadCurrent() {
        val current = fs ?: return
        val dirKey = _state.value.currentKey
        val result = withContext(Dispatchers.IO) {
            runCatching { current.list(dirKey, showHidden) }
        }
        result.onSuccess { entries ->
            _state.value = _state.value.copy(
                ready = true,
                loading = false,
                entries = sortLocalEntries(entries, _state.value.sort, _state.value.order),
                pathLabel = current.pathLabel(dirKey),
                parentKey = current.parentKey(dirKey),
                error = null,
            )
        }.onFailure { error ->
            _state.value = _state.value.copy(
                loading = false,
                error = error.localErrorMessage(application),
            )
        }
    }

    fun navigate(key: String) {
        if (_state.value.busy) return
        val current = fs ?: return
        searchJob?.cancel()
        searchJob = null
        persistCurrentState()
        val pathLabel = current.pathLabel(key)
        val parentKey = current.parentKey(key)
        val scope = stateProfileId
        val rootId = _state.value.volumeRootId
        viewModelScope.launch {
            val snapshot = if (scope.isBlank()) {
                viewState.apply(null)
            } else {
                viewState.load(scope, rootId, localRelativePathLabel(pathLabel))
            }
            selection.clear()
            _state.value = _state.value.copy(
                loading = true,
                currentKey = key,
                selected = selection.clear(),
                pathLabel = pathLabel,
                parentKey = parentKey,
                entries = emptyList(),
                error = null,
                searchQuery = "",
                searchResults = emptyList(),
                searchLoading = false,
                searchError = null,
                sort = snapshot.sort,
                order = snapshot.order,
                view = snapshot.view,
                restore = snapshot.restore,
            )
            loadCurrent()
        }
    }

    fun up() {
        if (_state.value.busy) return
        val key = fs?.parentKey(_state.value.currentKey) ?: return
        navigate(key)
    }

    fun navigateRelative(path: String) {
        if (_state.value.busy) return
        val current = fs ?: return
        navigate(current.keyForRelative(path))
    }

    fun setSort(sort: FileSort) {
        val current = _state.value
        val snapshot = viewState.requestSort(sort)
        _state.value = current.copy(
            sort = snapshot.sort,
            order = snapshot.order,
            entries = sortLocalEntries(current.entries, snapshot.sort, snapshot.order),
            restore = snapshot.restore,
        )
        persistCurrentState()
    }

    fun setView(view: BrowserViewMode) {
        val current = _state.value
        val snapshot = viewState.requestView(view) ?: return
        _state.value = current.copy(
            view = snapshot.view,
            restore = snapshot.restore,
        )
        persistCurrentState()
    }

    fun dismissConflict() {
        _state.value = _state.value.copy(conflictPrompt = null)
    }

    private fun relativePathOf(fs: LocalBrowserFs, key: String): String =
        fs.pathLabel(key).trimStart('/')

    private suspend fun enqueueTransferSpec(
        source: LocalBrowserFs,
        entries: List<LocalEntry>,
        targetRootId: Long,
        targetRelativePath: String,
        move: Boolean,
        overwrite: Boolean,
    ) {
        val label = application.getString(
            if (move) R.string.local_files_task_moving else R.string.local_files_task_copying,
        )
        _state.value = _state.value.copy(
            busy = true,
            taskLabel = label,
            taskProgress = null,
        )
        val workId = LocalTaskLauncher.enqueue(
            application,
            LocalTaskSpec(
                type = LOCAL_TASK_TRANSFER,
                sourceRootId = _state.value.volumeRootId,
                sourceEntries = entries.map { relativePathOf(source, it.key) },
                targetRootId = targetRootId,
                targetPath = targetRelativePath,
                move = move,
                overwrite = overwrite,
            ),
        )
        expectedLocalTaskWorkId = workId
    }

    fun copySelectionLocal(
        entries: List<LocalEntry>,
        targetRootId: Long,
        targetRelativePath: String,
        move: Boolean,
    ) {
        if (_state.value.busy || entries.isEmpty()) return
        val source = fs ?: return
        _state.value = _state.value.copy(
            busy = true,
            error = null,
            message = null,
            taskLabel = null,
            taskProgress = null,
        )
        viewModelScope.launch {
            try {
                val target = openRoot(targetRootId)
                    ?: throw LocalFsException(LocalFsErrorKind.CannotOpen)
                val targetKey = target.keyForRelative(targetRelativePath)
                val targetEntry = target.entry(targetKey)
                    ?: throw LocalFsException(LocalFsErrorKind.NotFound)
                if (!targetEntry.isDir) throw LocalFsException(LocalFsErrorKind.NotDirectory)
                val sameRoot = target.rootKey == source.rootKey && target.access == source.access
                if (sameRoot && targetKey == _state.value.currentKey) {
                    error(application.getString(R.string.local_files_error_same_folder))
                }
                entries.forEach { entry ->
                    if (entry.isDir && sameRoot && (targetKey == entry.key ||
                            targetKey.startsWith(entry.key.trimEnd('/') + "/"))
                    ) {
                        error(application.getString(R.string.local_files_error_same_folder))
                    }
                }
                val conflicts = entries.filter { target.findChild(targetKey, it.name) != null }
                if (conflicts.isNotEmpty()) {
                    _state.value = _state.value.copy(
                        busy = false,
                        taskLabel = null,
                        taskProgress = null,
                        conflictPrompt = LocalConflictPrompt(
                            entries = entries,
                            targetRootId = targetRootId,
                            targetPath = targetRelativePath,
                            move = move,
                            conflictNames = conflicts.map { it.name },
                        ),
                    )
                    return@launch
                }
                enqueueTransferSpec(
                    source = source,
                    entries = entries,
                    targetRootId = targetRootId,
                    targetRelativePath = targetRelativePath,
                    move = move,
                    overwrite = false,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    busy = false,
                    taskLabel = null,
                    taskProgress = null,
                    error = error.localErrorMessage(application),
                )
            }
        }
    }

    fun resolveLocalConflict(policy: LocalConflictPolicy) {
        val prompt = _state.value.conflictPrompt ?: return
        val source = fs ?: return
        _state.value = _state.value.copy(
            conflictPrompt = null,
            busy = true,
            error = null,
            message = null,
            taskLabel = null,
            taskProgress = null,
        )
        viewModelScope.launch {
            try {
                enqueueTransferSpec(
                    source = source,
                    entries = prompt.entries,
                    targetRootId = prompt.targetRootId,
                    targetRelativePath = prompt.targetPath,
                    move = prompt.move,
                    overwrite = policy == LocalConflictPolicy.OVERWRITE,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    busy = false,
                    taskLabel = null,
                    taskProgress = null,
                    error = error.localErrorMessage(application),
                )
            }
        }
    }

    suspend fun readText(
        entry: LocalEntry,
        encoding: String? = null,
    ): Result<LocalTextDocument> = withContext(Dispatchers.IO) {
        runCatching {
            val current = fs ?: throw LocalFsException(LocalFsErrorKind.CannotOpen)
            if (entry.size > MAX_TEXT_BYTES) {
                error(application.getString(R.string.local_files_error_too_large))
            }
            if (encoding != null && runCatching { Charset.isSupported(encoding) }.getOrDefault(false).not()) {
                error(application.getString(R.string.text_encoding_unsupported))
            }
            val bytes = current.openInput(entry.key).use { input ->
                val buffer = ByteArrayOutputStream()
                val chunk = ByteArray(64 * 1024)
                var total = 0
                while (true) {
                    val read = input.read(chunk)
                    if (read <= 0) break
                    total += read
                    if (total > MAX_TEXT_BYTES) {
                        error(application.getString(R.string.local_files_error_too_large))
                    }
                    buffer.write(chunk, 0, read)
                }
                buffer.toByteArray()
            }
            decodeLocalText(bytes, encoding)
        }
    }

    suspend fun saveText(
        entry: LocalEntry,
        content: String,
        encoding: String? = null,
        bom: Boolean = false,
    ): Result<Unit> {
        if (_state.value.busy) {
            return Result.failure(IllegalStateException(application.getString(R.string.local_files_working)))
        }
        _state.value = _state.value.copy(busy = true, error = null, message = null)
        return try {
            withContext(Dispatchers.IO) {
                val current = fs ?: throw LocalFsException(LocalFsErrorKind.CannotOpen)
                val charset = encoding ?: "utf-8"
                if (runCatching { Charset.isSupported(charset) }.getOrDefault(false).not()) {
                    error(application.getString(R.string.text_encoding_unsupported))
                }
                current.openOutput(entry.key).use { output ->
                    output.write(encodeLocalText(content, charset, bom))
                }
            }
            _state.value = _state.value.copy(
                busy = false,
                message = application.getString(R.string.local_files_message_saved),
            )
            loadCurrent()
            Result.success(Unit)
        } catch (error: CancellationException) {
            _state.value = _state.value.copy(busy = false)
            throw error
        } catch (error: Exception) {
            _state.value = _state.value.copy(
                busy = false,
                error = error.localErrorMessage(application),
            )
            Result.failure(error)
        }
    }

    suspend fun previewFile(entry: LocalEntry): File? = withContext(Dispatchers.IO) {
        val current = fs ?: return@withContext null
        current.localFile(entry.key)?.let { return@withContext it }
        runCatching {
            val dir = File(application.cacheDir, "local-preview").apply { mkdirs() }
            val safeName = entry.name.replace(Regex("[^A-Za-z0-9._-]"), "_").take(64).ifBlank { "file" }
            val target = File(dir, "${entry.key.hashCode()}-${entry.modified}-$safeName")
            if (!target.isFile || target.length() != entry.size) {
                current.openInput(entry.key).use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
            }
            target
        }.getOrNull()
    }

    suspend fun imageInfo(entry: LocalEntry): String? = withContext(Dispatchers.IO) {
        val current = fs ?: return@withContext null
        runCatching {
            var width = 0
            var height = 0
            var format = ""
            current.openInput(entry.key).use { input ->
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeStream(input, null, options)
                width = options.outWidth
                height = options.outHeight
                format = options.outMimeType?.substringAfter('/')?.uppercase().orEmpty()
            }
            val exif = runCatching {
                current.openInput(entry.key).use { input -> ExifInterface(input) }
            }.getOrNull()
            if (width <= 0 && exif != null) {
                width = exif.getAttributeInt(ExifInterface.TAG_IMAGE_WIDTH, 0)
                height = exif.getAttributeInt(ExifInterface.TAG_IMAGE_LENGTH, 0)
            }
            val parts = mutableListOf<String>()
            if (width > 0 && height > 0) parts += "$width × $height"
            if (format.isNotBlank()) parts += format
            if (exif != null) {
                val taken = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                val cleanTaken = taken?.takeIf { it.isNotBlank() }?.let { value ->
                    val date = value.substringBefore(' ').replace(':', '-')
                    val time = value.substringAfter(' ', "").take(5)
                    if (time.isNotBlank()) "$date $time" else date
                }
                if (cleanTaken != null) parts += cleanTaken
                val model = exif.getAttribute(ExifInterface.TAG_MODEL)
                    ?.trim()
                    ?.takeIf { it.isNotBlank() }
                if (model != null) parts += model
            }
            parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
        }.getOrNull()
    }

    suspend fun extraInfo(entry: LocalEntry): List<String> = withContext(Dispatchers.IO) {
        val current = fs ?: return@withContext emptyList()
        val lines = mutableListOf<String>()
        if (!entry.writable) {
            lines += application.getString(R.string.local_files_detail_read_only)
        }
        when (detectKind(entry.name, entry.mimeType, entry.isDir)) {
            FileKind.Image -> imageInfo(entry)?.let { info ->
                lines += "${application.getString(R.string.local_files_image_info)}: $info"
            }
            FileKind.Audio, FileKind.Video -> {
                mediaInfo(entry, current)?.let { lines += it }
            }
            FileKind.Folder -> {
                folderInfo(entry, current)?.let { lines += it }
            }
            else -> Unit
        }
        lines
    }

    private fun mediaInfo(entry: LocalEntry, current: LocalBrowserFs): String? = runCatching {
        val uri = current.openWithUri(application, entry)
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(application, uri)
            val parts = mutableListOf<String>()
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull()
                ?.let { durationMs ->
                    val seconds = (durationMs / 1000).coerceAtLeast(0)
                    val text = if (seconds >= 3600) {
                        "%d:%02d:%02d".format(seconds / 3600, (seconds % 3600) / 60, seconds % 60)
                    } else {
                        "%d:%02d".format(seconds / 60, seconds % 60)
                    }
                    parts += "${application.getString(R.string.local_files_detail_duration)}: $text"
                }
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull()
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull()
            if (width != null && height != null && width > 0 && height > 0) {
                parts += "${application.getString(R.string.local_files_detail_resolution)}: $width × $height"
            }
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                ?.toLongOrNull()
                ?.takeIf { it > 0 }
                ?.let { bitrate ->
                    parts += "${application.getString(R.string.local_files_detail_bitrate)}: " +
                        "${(bitrate / 1000).coerceAtLeast(1)} kbps"
                }
            parts.joinToString(" · ").takeIf { it.isNotBlank() }
        } finally {
            runCatching { retriever.release() }
        }
    }.getOrNull()

    private suspend fun folderInfo(entry: LocalEntry, current: LocalBrowserFs): String? {
        var count = 0
        var bytes = 0L
        var truncated = false
        suspend fun walk(dirKey: String, depth: Int) {
            currentCoroutineContext().ensureActive()
            if (depth > MAX_FOLDER_STATS_DEPTH || count >= MAX_FOLDER_STATS_FILES) {
                truncated = true
                return
            }
            val children = runCatching { current.list(dirKey, showHidden = true) }.getOrNull()
                ?: return
            for (child in children) {
                if (count >= MAX_FOLDER_STATS_FILES) {
                    truncated = true
                    return
                }
                count += 1
                if (child.isDir) {
                    walk(child.key, depth + 1)
                } else {
                    bytes += child.size.coerceAtLeast(0)
                }
            }
        }
        walk(entry.key, 0)
        val sizeText = Formatter.formatShortFileSize(application, bytes)
        val countText = if (truncated) "$count+" else count.toString()
        return application.getString(
            R.string.local_files_detail_folder_summary,
            countText,
            sizeText,
        )
    }

    suspend fun rotateImage(entry: LocalEntry, clockwise: Boolean): Result<Unit> =
        withContext(Dispatchers.IO) {
            runCatching {
                val current = fs ?: throw LocalFsException(LocalFsErrorKind.CannotOpen)
                if (!entry.writable) throw LocalFsException(LocalFsErrorKind.CannotWrite)
                if (detectKind(entry.name, entry.mimeType, entry.isDir) != FileKind.Image) {
                    throw LocalFsException(LocalFsErrorKind.InvalidPath)
                }
                if (entry.size > MAX_IMAGE_ROTATE_BYTES) {
                    error(application.getString(R.string.local_files_error_image_too_large))
                }
                val bytes = current.openInput(entry.key).use { it.readBytes() }
                val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options)
                if (options.outWidth <= 0 || options.outHeight <= 0) {
                    error(application.getString(R.string.local_files_error_invalid_file))
                }
                if (options.outWidth.toLong() * options.outHeight.toLong() > MAX_IMAGE_ROTATE_PIXELS) {
                    error(application.getString(R.string.local_files_error_image_too_large))
                }
                val bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    ?: error(application.getString(R.string.local_files_error_invalid_file))
                val matrix = Matrix().apply {
                    postRotate(if (clockwise) 90f else -90f)
                }
                val rotated = Bitmap.createBitmap(
                    bitmap,
                    0,
                    0,
                    bitmap.width,
                    bitmap.height,
                    matrix,
                    true,
                )
                if (rotated !== bitmap) bitmap.recycle()
                val lower = entry.name.lowercase()
                val format = when {
                    lower.endsWith(".png") -> Bitmap.CompressFormat.PNG
                    lower.endsWith(".webp") -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        Bitmap.CompressFormat.WEBP_LOSSY
                    } else {
                        Bitmap.CompressFormat.WEBP
                    }
                    else -> Bitmap.CompressFormat.JPEG
                }
                val output = ByteArrayOutputStream()
                if (!rotated.compress(format, 95, output)) {
                    rotated.recycle()
                    error(application.getString(R.string.local_files_error_cannot_write))
                }
                rotated.recycle()
                replaceLocalEntryBytes(current, entry, output.toByteArray())
            }
        }

    internal fun localMarkdownContext(entry: LocalEntry): LocalMarkdownContext? {
        val current = fs ?: return null
        val relativePath = runCatching {
            current.pathLabel(entry.key).trimStart('/')
        }.getOrNull() ?: return null
        fun resolve(src: String): String? =
            resolveMarkdownLink(src, 0L, relativePath)?.path

        fun resolveImage(src: String): String? {
            val target = resolve(src) ?: return null
            val key = current.keyForRelative(target)
            val targetEntry = runCatching { current.entry(key) }.getOrNull() ?: return null
            if (targetEntry.isDir) return null
            return "filehub-local://local/" + Uri.encode(targetEntry.key)
        }

        fun loadImage(raw: String): ImageItem? {
            if (!raw.startsWith("filehub-local://local/")) return null
            val key = Uri.decode(raw.removePrefix("filehub-local://local/"))
            val targetEntry = runCatching { current.entry(key) }.getOrNull() ?: return null
            if (targetEntry.isDir) return null
            val mime = targetEntry.mimeType.ifBlank {
                filehub.android.data.local.localMimeOf(targetEntry.name)
            }
            val input = runCatching { current.openInput(targetEntry.key) }.getOrNull()
                ?: return null
            return runCatching { ImageItem.withDecodingNeeded(mime, input) }
                .onFailure { runCatching { input.close() } }
                .getOrNull()
        }

        return LocalMarkdownContext(
            resolveLink = ::resolve,
            resolveImage = ::resolveImage,
            loadImage = ::loadImage,
        )
    }

    fun localAudioTracks(entry: LocalEntry): Pair<List<AudioTrack>, Int>? {
        val current = fs ?: return null
        if (detectKind(entry.name, entry.mimeType, false) != FileKind.Audio) return null
        val audioEntries = buildList {
            addAll(_state.value.entries.filter {
                detectKind(it.name, it.mimeType, it.isDir) == FileKind.Audio
            })
            if (none { it.key == entry.key }) add(entry)
        }
        val tracks = audioEntries.mapNotNull { audio ->
            val uri = openWithUri(audio) ?: return@mapNotNull null
            AudioTrack(
                id = audio.key,
                title = audio.name,
                url = uri.toString(),
                mimeType = audio.mimeType.ifBlank { "audio/*" },
                rootId = _state.value.volumeRootId,
                path = audio.key,
            )
        }
        if (tracks.isEmpty()) return null
        val index = tracks.indexOfFirst { it.id == entry.key }.coerceAtLeast(0)
        return tracks to index
    }

    fun cancelTask() {
        if (_state.value.taskLabel == null) return
        LocalTaskLauncher.cancel(application)
    }

    fun open(entry: LocalEntry) {
        if (entry.isDir) {
            navigate(entry.key)
        }
    }

    fun toggleSelected(key: String) {
        _state.value = _state.value.copy(selected = selection.toggle(key))
    }

    fun selectOnly(key: String) {
        _state.value = _state.value.copy(selected = selection.replace(setOf(key)))
    }

    fun clearSelection() {
        _state.value = _state.value.copy(selected = selection.clear())
    }

    fun selectAll() {
        _state.value = _state.value.copy(
            selected = selection.selectAll(_state.value.entries.map { it.key }),
        )
    }

    fun selectedEntries(): List<LocalEntry> {
        val selected = _state.value.selected
        return _state.value.entries.filter { it.key in selected }
    }

    fun openWithUri(entry: LocalEntry): Uri? {
        val current = fs ?: return null
        return runCatching { current.openWithUri(application, entry) }.getOrNull()
    }

    fun createFolder(name: String) = mutate {
        val current = fs ?: throw LocalFsException(LocalFsErrorKind.CannotOpen)
        if (!localFileNameValid(name)) throw LocalFsException(LocalFsErrorKind.InvalidName)
        current.createDir(_state.value.currentKey, name)
    }

    fun createFile(name: String) = mutate {
        val current = fs ?: throw LocalFsException(LocalFsErrorKind.CannotOpen)
        if (!localFileNameValid(name)) throw LocalFsException(LocalFsErrorKind.InvalidName)
        current.createFile(_state.value.currentKey, name)
    }

    fun renameSelected(entry: LocalEntry, newName: String) = mutate {
        val current = fs ?: throw LocalFsException(LocalFsErrorKind.CannotOpen)
        if (!localFileNameValid(newName)) throw LocalFsException(LocalFsErrorKind.InvalidName)
        current.rename(entry, newName)
        _state.value = _state.value.copy(selected = selection.clear())
    }

    fun deleteEntries(entries: List<LocalEntry>) = mutate {
        val current = fs ?: throw LocalFsException(LocalFsErrorKind.CannotOpen)
        entries.forEach { entry ->
            if (!current.delete(entry.key)) throw LocalFsException(LocalFsErrorKind.CannotDelete)
        }
        _state.value = _state.value.copy(selected = selection.clear())
    }

    fun zipEntries(entries: List<LocalEntry>, name: String) {
        if (_state.value.busy || entries.isEmpty()) return
        val current = fs ?: return
        val dirKey = _state.value.currentKey
        val trimmed = name.trim().ifBlank { "archive" }
        val zipName = if (trimmed.endsWith(".zip", ignoreCase = true)) trimmed else "$trimmed.zip"
        if (!localFileNameValid(zipName)) {
            _state.value = _state.value.copy(
                error = application.getString(R.string.local_files_error_invalid_name),
            )
            return
        }
        if (current.findChild(dirKey, zipName) != null) {
            _state.value = _state.value.copy(
                zipConflictPrompt = LocalZipConflictPrompt(
                    entries = entries,
                    dirKey = dirKey,
                    zipName = zipName,
                ),
            )
            return
        }
        enqueueZip(entries, dirKey, zipName, overwrite = false)
    }

    fun dismissZipConflict() {
        _state.value = _state.value.copy(zipConflictPrompt = null)
    }

    fun resolveZipConflict(overwrite: Boolean) {
        val prompt = _state.value.zipConflictPrompt ?: return
        _state.value = _state.value.copy(zipConflictPrompt = null)
        enqueueZip(prompt.entries, prompt.dirKey, prompt.zipName, overwrite)
    }

    private fun enqueueZip(
        entries: List<LocalEntry>,
        dirKey: String,
        zipName: String,
        overwrite: Boolean,
    ) {
        if (_state.value.busy || entries.isEmpty()) return
        val current = fs ?: return
        _state.value = _state.value.copy(
            busy = true,
            error = null,
            message = null,
            taskLabel = zipName,
            taskProgress = 0f,
        )
        viewModelScope.launch {
            try {
                val workId = LocalTaskLauncher.enqueue(
                    application,
                    LocalTaskSpec(
                        type = LOCAL_TASK_ZIP,
                        sourceRootId = _state.value.volumeRootId,
                        sourceDirPath = _state.value.pathLabel.trim('/'),
                        sourceEntries = entries.map { relativePathOf(current, it.key) },
                        zipName = zipName,
                        overwrite = overwrite,
                    ),
                )
                expectedLocalTaskWorkId = workId
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    busy = false,
                    taskLabel = null,
                    taskProgress = null,
                    error = error.localErrorMessage(application),
                )
            }
        }
    }

    fun extractZip(entry: LocalEntry, targetName: String? = null) {
        if (_state.value.busy) return
        val current = fs ?: return
        if (entry.isDir || !entry.name.endsWith(".zip", ignoreCase = true)) {
            _state.value = _state.value.copy(
                error = application.getString(R.string.local_files_error_not_zip),
            )
            return
        }
        val baseName = targetName?.trim()?.takeIf { it.isNotBlank() }
            ?: entry.name.dropLast(4).ifBlank { "archive" }
        if (!localFileNameValid(baseName)) {
            _state.value = _state.value.copy(
                error = application.getString(R.string.local_files_error_invalid_name),
            )
            return
        }
        _state.value = _state.value.copy(
            busy = true,
            error = null,
            message = null,
            taskLabel = entry.name,
            taskProgress = 0f,
        )
        viewModelScope.launch {
            try {
                val workId = LocalTaskLauncher.enqueue(
                    application,
                    LocalTaskSpec(
                        type = LOCAL_TASK_EXTRACT,
                        sourceRootId = _state.value.volumeRootId,
                        sourceDirPath = _state.value.pathLabel.trim('/'),
                        extractEntryPath = relativePathOf(current, entry.key),
                        extractTargetName = targetName,
                    ),
                )
                expectedLocalTaskWorkId = workId
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                _state.value = _state.value.copy(
                    busy = false,
                    taskLabel = null,
                    taskProgress = null,
                    error = error.localErrorMessage(application),
                )
            }
        }
    }

    fun copySelectionToServer(
        profile: ServerProfile,
        rootId: Long,
        destPath: String,
        entries: List<LocalEntry>,
        move: Boolean,
    ) {
        if (_state.value.busy || entries.isEmpty()) return
        _state.value = _state.value.copy(busy = true, error = null, message = null)
        viewModelScope.launch {
            try {
                val current = fs ?: error(application.getString(R.string.local_files_error_operation))
                val totalQueued = withContext(Dispatchers.IO) {
                    var queued = 0
                    for (top in entries) {
                        val plan = LocalUploadPlan()
                        collectUploadPlan(current, top, destPath, plan, 0)
                        if (plan.files.size > 5000) {
                            error(application.getString(R.string.local_files_error_too_many))
                        }
                        val dirs = plan.dirs.toList().sortedBy { it.count { ch -> ch == '/' } }
                        dirs.forEach { dir ->
                            filesRepository.ensureDirectory(profile, rootId, dir)
                        }
                        val groupId = if (move) UUID.randomUUID().toString() else null
                        if (plan.files.isEmpty()) {
                            if (move && !current.delete(top.key)) throw LocalFsException(LocalFsErrorKind.CannotDelete)
                        } else {
                            for ((file, remoteDir) in plan.files) {
                                transferRepository.enqueueLocalUpload(
                                    profile = profile,
                                    rootId = rootId,
                                    remoteDir = remoteDir,
                                    entry = file,
                                    mtime = file.modified,
                                    moveGroupId = groupId,
                                    moveLocalKey = if (move) top.key else null,
                                    moveLocalAccess = if (move) current.access else null,
                                )
                                queued += 1
                            }
                        }
                    }
                    queued
                }
                _state.value = _state.value.copy(
                    busy = false,
                    selected = selection.clear(),
                    message = application.getString(
                        if (move) R.string.local_files_message_move_queued
                        else R.string.local_files_message_queued,
                        totalQueued,
                    ),
                )
                if (move) refresh()
            } catch (error: Exception) {
                error.rethrowIfCancellation()
                _state.value = _state.value.copy(
                    busy = false,
                    error = error.toUserMessage(application),
                )
            }
        }
    }

    private fun collectUploadPlan(
        current: LocalBrowserFs,
        entry: LocalEntry,
        remoteParent: String,
        plan: LocalUploadPlan,
        depth: Int,
    ) {
        if (depth > 32) error(application.getString(R.string.local_files_error_too_many))
        if (!entry.isDir) {
            plan.files += entry to remoteParent.trim('/')
            return
        }
        val remoteDir = joinRemote(remoteParent, entry.name)
        plan.dirs += remoteDir
        current.list(entry.key, showHidden = true).forEach { child ->
            collectUploadPlan(current, child, remoteDir, plan, depth + 1)
        }
    }

    fun importFromServer(
        profile: ServerProfile,
        rootId: Long,
        sourcePath: String,
        move: Boolean,
    ) {
        if (_state.value.busy) return
        if (move && sourcePath.isBlank()) {
            _state.value = _state.value.copy(
                error = application.getString(R.string.local_files_error_move_root),
            )
            return
        }
        _state.value = _state.value.copy(busy = true, error = null, message = null)
        viewModelScope.launch {
            try {
                val current = fs ?: error(application.getString(R.string.local_files_error_operation))
                val localParentKey = _state.value.currentKey
                val folderName = if (sourcePath.isBlank()) {
                    application.getString(R.string.local_files_remote_root_folder)
                } else {
                    sourcePath.substringAfterLast('/')
                }
                val totalQueued = withContext(Dispatchers.IO) {
                    val plan = RemoteDownloadPlan()
                    collectRemotePlan(profile, rootId, sourcePath, "", plan, 0)
                    if (plan.files.size > 5000) {
                        error(application.getString(R.string.local_files_error_too_many))
                    }
                    val localRoot = uniqueLocalFolder(current, localParentKey, folderName)
                    plan.dirs.forEach { relative ->
                        var parent = localRoot.key
                        relative.split('/').filter { it.isNotEmpty() }.forEach { segment ->
                            parent = current.ensureDir(parent, segment).key
                        }
                    }
                    val groupId = if (move && plan.files.isNotEmpty()) UUID.randomUUID().toString() else null
                    var queued = 0
                    for (file in plan.files) {
                        var parent = localRoot.key
                        file.relativePath.substringBeforeLast('/', "")
                            .split('/')
                            .filter { it.isNotEmpty() }
                            .forEach { segment ->
                                parent = current.ensureDir(parent, segment).key
                            }
                        val target = current.createFile(parent, file.name)
                        transferRepository.enqueueLocalDownload(
                            profile = profile,
                            rootId = rootId,
                            remotePath = file.path,
                            targetUri = target.uri,
                            name = file.name,
                            size = file.size,
                            mimeType = file.mimeType.ifBlank { "application/octet-stream" },
                            mtime = file.mtime,
                            moveGroupId = groupId,
                            moveRemotePath = if (move) sourcePath else null,
                        )
                        queued += 1
                    }
                    if (move && plan.files.isEmpty()) {
                        deleteRemote(profile, rootId, sourcePath)
                    }
                    queued
                }
                _state.value = _state.value.copy(
                    busy = false,
                    message = application.getString(
                        if (move) R.string.local_files_message_import_move_queued
                        else R.string.local_files_message_import_queued,
                        totalQueued,
                    ),
                )
                loadCurrent()
            } catch (error: Exception) {
                error.rethrowIfCancellation()
                _state.value = _state.value.copy(
                    busy = false,
                    error = error.toUserMessage(application),
                )
            }
        }
    }

    private suspend fun collectRemotePlan(
        profile: ServerProfile,
        rootId: Long,
        dirPath: String,
        prefix: String,
        plan: RemoteDownloadPlan,
        depth: Int,
    ) {
        if (depth > 32 || plan.files.size > 5000) {
            error(application.getString(R.string.local_files_error_too_many))
        }
        var cursor: String? = null
        do {
            val listing = filesRepository.list(
                profile = profile,
                rootId = rootId,
                path = dirPath,
                sort = FileSort.Name,
                order = SortOrder.Asc,
                cursor = cursor,
                limit = 200,
                includeSizes = true,
            )
            for (entry in listing.entries) {
                val relative = if (prefix.isEmpty()) entry.name else "$prefix/${entry.name}"
                if (entry.isDir) {
                    plan.dirs += relative
                    collectRemotePlan(
                        profile,
                        rootId,
                        joinRemote(dirPath, entry.name),
                        relative,
                        plan,
                        depth + 1,
                    )
                } else {
                    plan.files += RemoteDownloadFile(
                        path = joinRemote(dirPath, entry.name),
                        relativePath = relative,
                        name = entry.name,
                        size = entry.size,
                        mtime = entry.modified,
                        mimeType = entry.mimeType,
                    )
                    if (plan.files.size > 5000) {
                        error(application.getString(R.string.local_files_error_too_many))
                    }
                }
            }
            cursor = listing.nextCursor
        } while (cursor != null)
    }

    private suspend fun deleteRemote(profile: ServerProfile, rootId: Long, path: String) {
        val preview = filesRepository.deletePreview(profile, rootId, listOf(path))
        filesRepository.deleteConfirm(
            profile = profile,
            token = preview.token,
            confirmCode = if (preview.requiresCode) preview.confirmCode else null,
        )
    }

    private fun joinRemote(base: String, name: String): String {
        val a = base.trim('/')
        val b = name.trim('/')
        return when {
            a.isEmpty() -> b
            b.isEmpty() -> a
            else -> "$a/$b"
        }
    }

    private fun mutate(block: suspend () -> Unit) {
        if (_state.value.busy) return
        _state.value = _state.value.copy(busy = true, error = null, message = null)
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { block() }
                _state.value = _state.value.copy(busy = false)
                loadCurrent()
            } catch (error: Exception) {
                error.rethrowIfCancellation()
                _state.value = _state.value.copy(
                    busy = false,
                    error = error.localErrorMessage(application),
                )
            }
        }
    }

    fun clearError() {
        _state.value = _state.value.copy(error = null)
    }

    fun consumeMessage() {
        _state.value = _state.value.copy(message = null)
    }

    companion object {
        private const val MAX_TEXT_BYTES = 2L * 1024 * 1024
        private const val MAX_SEARCH_RESULTS = 200
        private const val MAX_SEARCH_VISITED = 5000
        private const val MAX_SEARCH_DEPTH = 32
        private const val MAX_FOLDER_STATS_FILES = 5000
        private const val MAX_FOLDER_STATS_DEPTH = 32
        private const val MAX_IMAGE_ROTATE_BYTES = 64L * 1024 * 1024
        private const val MAX_IMAGE_ROTATE_PIXELS = 40_000_000L

        fun factory(application: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = application as FileHubApplication
                LocalFilesViewModel(
                    app,
                    app.container.transferRepository,
                    app.container.filesRepository,
                    app.container.sessionRepository,
                    app.container.settingsStore,
                    app.container.browserStateRepository,
                )
            }
        }
    }
}
