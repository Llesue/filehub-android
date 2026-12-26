package filehub.android.ui

import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import filehub.android.FileHubApplication
import filehub.android.R
import filehub.android.core.rethrowIfCancellation
import filehub.android.core.model.FileKind
import filehub.android.core.model.SearchPage
import filehub.android.core.model.SearchResult
import filehub.android.core.model.SearchSource
import filehub.android.core.model.supportsServerVersion
import filehub.android.data.FilesRepository
import filehub.android.data.api.IndexStatusDto
import filehub.android.data.SessionRepository
import filehub.android.data.transfer.TransferRepository
import filehub.android.data.toUserMessage
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

data class SearchState(
    val query: String = "",
    val scopeRootId: Long? = null,
    val scopePath: String = "",
    val includeRemote: Boolean = true,
    val kind: String? = null,
    val results: List<SearchResult> = emptyList(),
    val sources: List<SearchSource> = emptyList(),
    val scopeIndexState: String? = null,
    val fallback: Boolean = false,
    val fallbackReason: String? = null,
    val loading: Boolean = false,
    val error: String? = null,
    val nextCursor: String? = null,
    val searched: Boolean = false,
    val indexStatus: IndexStatusDto? = null,
    val indexLoading: Boolean = false,
    val indexError: String? = null,
    val selected: Set<String> = emptySet(),
    val deleteOpen: Boolean = false,
    val deleteCount: Int = 0,
    val actionLoading: Boolean = false,
    val actionError: String? = null,
) {
    fun key(result: SearchResult): String = "${result.rootId}:${result.path}"
}

class SearchViewModel(
    private val application: Application,
    private val filesRepository: FilesRepository,
    private val sessionRepository: SessionRepository,
    private val transferRepository: TransferRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(SearchState())
    val state: StateFlow<SearchState> = _state.asStateFlow()

    private val selection = BrowserSelectionController()

    private var job: Job? = null

    fun setScope(rootId: Long?, path: String = "") {
        _state.update { it.copy(scopeRootId = rootId, scopePath = path.trim('/')) }
        if (_state.value.query.isNotBlank()) {
            search(_state.value.query)
        }
    }

    fun setIncludeRemote(enabled: Boolean) {
        _state.update { it.copy(includeRemote = enabled) }
        if (_state.value.query.isNotBlank()) {
            search(_state.value.query)
        }
    }

    fun setKind(kind: String?) {
        _state.update { it.copy(kind = kind) }
        if (_state.value.query.isNotBlank()) {
            search(_state.value.query)
        }
    }

    fun search(rawQuery: String) {
        val query = rawQuery.trim()
        _state.update { it.copy(query = rawQuery) }
        if (!isValid(query)) {
            job?.cancel()
            _state.update {
                it.copy(results = emptyList(), loading = false, error = null, nextCursor = null, searched = false)
            }
            return
        }
        val profile = sessionRepository.state.value.active ?: return
        job?.cancel()
        _state.update { it.copy(loading = true, error = null, searched = true) }
        job = viewModelScope.launch {
            runCatching {
                val current = _state.value
                val scope = current.scopeRootId
                val scopedSearchSupported = supportsServerVersion(
                    profile.serverVersion,
                    "0.4.0",
                )
                if (scope != null && !scopedSearchSupported) {
                    filesRepository.search(
                        profile = profile,
                        rootId = scope,
                        query = query,
                        kind = current.kind,
                    )
                } else {
                    filesRepository.searchAll(
                        profile = profile,
                        query = query,
                        cursor = null,
                        kind = current.kind,
                        scopeRootId = scope,
                        scopePath = current.scopePath,
                        includeRemote = current.includeRemote,
                    )
                }
            }.onSuccess { page ->
                _state.update {
                    it.copy(
                        results = page.results,
                        nextCursor = page.nextCursor,
                        sources = page.sources,
                        scopeIndexState = page.scopeIndexState,
                        fallback = page.fallback,
                        fallbackReason = page.fallbackReason,
                        loading = false,
                        error = null,
                        selected = selection.clear(),
                    )
                }
                if (page.results.isEmpty()) checkIndex()
            }.onFailure { error ->
                _state.update {
                    it.copy(loading = false, error = error.toUserMessage(application))
                }
            }
        }
    }

    fun thumbnailUrl(result: SearchResult): String? {
        if (!result.hasPreview) return null
        val kind = result.toEntry().kind
        if (kind != FileKind.Image && kind != FileKind.Video) return null
        val profile = sessionRepository.state.value.active ?: return null
        val base = profile.baseUrl.toHttpUrlOrNull() ?: return null
        return base.newBuilder()
            .addPathSegments("api/v1/thumb")
            .addQueryParameter("root", result.rootId.toString())
            .addQueryParameter("path", result.path)
            .addQueryParameter("w", "128")
            .addQueryParameter("wait", "1")
            .addQueryParameter("v", result.modified.toString())
            .build()
            .toString()
    }

    fun loadMore() {
        val current = _state.value
        val cursor = current.nextCursor ?: return
        if (current.loading) return
        val profile = sessionRepository.state.value.active ?: return
        val scopedSearchSupported = supportsServerVersion(profile.serverVersion, "0.4.0")
        if (current.scopeRootId != null && !scopedSearchSupported) return
        _state.update { it.copy(loading = true) }
        viewModelScope.launch {
            runCatching {
                filesRepository.searchAll(
                    profile = profile,
                    query = current.query.trim(),
                    cursor = cursor,
                    kind = current.kind,
                    scopeRootId = current.scopeRootId,
                    scopePath = current.scopePath,
                    includeRemote = current.includeRemote,
                )
            }.onSuccess { page ->
                _state.update {
                    it.copy(
                        results = it.results + page.results,
                        nextCursor = page.nextCursor,
                        sources = page.sources,
                        scopeIndexState = page.scopeIndexState,
                        fallback = page.fallback,
                        fallbackReason = page.fallbackReason,
                        loading = false,
                    )
                }
            }.onFailure { error ->
                _state.update { it.copy(loading = false, error = error.toUserMessage(application)) }
            }
        }
    }

    fun toggleSelection(result: SearchResult) {
        val current = _state.value
        val next = selection.toggle(current.key(result))
        _state.update { it.copy(selected = next) }
    }

    fun clearSelection() {
        val next = selection.clear()
        _state.update { it.copy(selected = next) }
    }

    fun selectAll() {
        val current = _state.value
        val next = selection.selectAll(current.results.map(current::key))
        _state.update { it.copy(selected = next) }
    }

    fun selectedResults(): List<SearchResult> {
        val current = _state.value
        return current.results.filter { current.key(it) in current.selected }
    }

    fun downloadSelected() {
        val profile = sessionRepository.state.value.active ?: return
        val results = selectedResults().filterNot { it.isDir }
        if (results.isEmpty()) return
        viewModelScope.launch {
            results.forEach { result ->
                runCatching {
                    transferRepository.enqueueDownload(
                        profile = profile,
                        rootId = result.rootId,
                        remotePath = result.path,
                        name = result.name,
                        size = result.size,
                        mimeType = result.mimeType,
                    )
                }.onFailure { error ->
                    _state.update { it.copy(actionError = error.toUserMessage(application)) }
                }
            }
            clearSelection()
        }
    }

    fun requestDeleteSelected() {
        val profile = sessionRepository.state.value.active ?: return
        val results = selectedResults()
        if (results.isEmpty()) return
        val groups = results.groupBy { it.rootId }
        viewModelScope.launch {
            _state.update { it.copy(actionLoading = true, actionError = null) }
            val previews = mutableListOf<Pair<String, String>>()
            var count = 0
            var requiresCode = false
            for ((rootId, items) in groups) {
                val preview = runCatching {
                    filesRepository.deletePreview(profile, rootId, items.map { it.path })
                }.getOrElse { error ->
                    _state.update {
                        it.copy(
                            actionLoading = false,
                            actionError = error.toUserMessage(application),
                        )
                    }
                    return@launch
                }
                count += preview.items.size
                requiresCode = requiresCode || preview.requiresCode
                previews += preview.token to preview.confirmCode
            }
            if (requiresCode) {
                _state.update {
                    it.copy(
                        actionLoading = false,
                        actionError = application.getString(R.string.search_delete_requires_code),
                    )
                }
                return@launch
            }
            pendingDeletes = previews
            _state.update {
                it.copy(actionLoading = false, deleteOpen = true, deleteCount = count)
            }
        }
    }

    fun confirmDelete() {
        val profile = sessionRepository.state.value.active ?: return
        val deletes = pendingDeletes
        viewModelScope.launch {
            _state.update { it.copy(actionLoading = true, actionError = null) }
            for ((token, code) in deletes) {
                runCatching { filesRepository.deleteConfirm(profile, token, code) }
                    .onFailure { error ->
                        error.rethrowIfCancellation()
                        _state.update {
                            it.copy(
                                actionLoading = false,
                                actionError = error.toUserMessage(application),
                            )
                        }
                        return@launch
                    }
            }
            pendingDeletes = emptyList()
            _state.update {
                it.copy(
                    actionLoading = false,
                    deleteOpen = false,
                    selected = selection.clear(),
                )
            }
            search(_state.value.query)
        }
    }

    fun dismissDelete() {
        pendingDeletes = emptyList()
        _state.update { it.copy(deleteOpen = false, actionLoading = false) }
    }

    fun clearActionError() {
        _state.update { it.copy(actionError = null) }
    }

    private var pendingDeletes: List<Pair<String, String>> = emptyList()

    fun checkIndex() {
        val profile = sessionRepository.state.value.active ?: return
        val rootId = _state.value.scopeRootId
            ?: sessionRepository.state.value.roots.firstOrNull()?.id
            ?: return
        _state.update { it.copy(indexLoading = true, indexError = null) }
        viewModelScope.launch {
            runCatching {
                filesRepository.indexStatus(profile, rootId, _state.value.scopePath)
            }
                .onSuccess { status ->
                    _state.update { it.copy(indexStatus = status, indexLoading = false) }
                }
                .onFailure { error ->
                    error.rethrowIfCancellation()
                    _state.update {
                        it.copy(indexLoading = false, indexError = error.toUserMessage(application))
                    }
                }
        }
    }

    fun startIndex() {
        val profile = sessionRepository.state.value.active ?: return
        val rootId = _state.value.scopeRootId
            ?: sessionRepository.state.value.roots.firstOrNull()?.id
            ?: return
        _state.update { it.copy(indexLoading = true, indexError = null) }
        viewModelScope.launch {
            runCatching {
                filesRepository.startIndex(
                    profile,
                    rootId,
                    _state.value.scopePath,
                    recursive = true,
                )
            }
                .onSuccess {
                    repeat(60) {
                        val status = runCatching {
                            filesRepository.indexStatus(profile, rootId, _state.value.scopePath)
                        }.getOrNull()
                        if (status != null) {
                            _state.update { state -> state.copy(indexStatus = status) }
                            val running = status.job != null &&
                                status.job.status != "completed" &&
                                status.job.status != "failed" &&
                                status.job.status != "cancelled"
                            if (!running && status.status == "ready") {
                                _state.update { state -> state.copy(indexLoading = false) }
                                return@launch
                            }
                        }
                        kotlinx.coroutines.delay(2000)
                    }
                    _state.update { it.copy(indexLoading = false) }
                }
                .onFailure { error ->
                    error.rethrowIfCancellation()
                    _state.update {
                        it.copy(indexLoading = false, indexError = error.toUserMessage(application))
                    }
                }
        }
    }

    fun clearError() {
        _state.update { it.copy(error = null) }
    }

    fun reset() {
        job?.cancel()
        pendingDeletes = emptyList()
        selection.clear()
        _state.value = SearchState()
    }

    private fun isValid(query: String): Boolean {
        val length = query.codePointCount(0, query.length)
        if (length >= 3) return true
        return length == 2 && query.all(::isCjk)
    }

    private fun isCjk(character: Char): Boolean {
        val code = character.code
        return code in 0x3400..0x4DBF ||
            code in 0x4E00..0x9FFF ||
            code in 0xF900..0xFAFF
    }

    companion object {
        fun factory(application: Application): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = application as FileHubApplication
                SearchViewModel(
                    app,
                    app.container.filesRepository,
                    app.container.sessionRepository,
                    app.container.transferRepository,
                )
            }
        }
    }
}
