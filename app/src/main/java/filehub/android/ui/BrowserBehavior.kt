package filehub.android.ui

import filehub.android.core.model.BrowserViewMode
import filehub.android.core.model.FileSort
import filehub.android.core.model.SortOrder
import filehub.android.data.BrowserState
import filehub.android.data.BrowserStateRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

internal data class BrowserViewSnapshot(
    val sort: FileSort,
    val order: SortOrder,
    val view: BrowserViewMode,
    val restore: ScrollRestore?,
)

/**
 * Shared per-directory browser preferences and scroll restoration. Both the
 * server browser and local storage drive sort/view state and persistence
 * through this controller so directory memory behaves identically.
 */
internal class BrowserViewStateController(
    private val repository: BrowserStateRepository,
    private val scope: CoroutineScope,
    private val defaultSort: FileSort,
    private val defaultOrder: SortOrder,
    private val defaultView: BrowserViewMode = BrowserViewMode.List,
) {
    private var sort: FileSort = defaultSort
    private var order: SortOrder = defaultOrder
    private var view: BrowserViewMode = defaultView
    private var restore: ScrollRestore? = null
    private var listIndex = 0
    private var listOffset = 0
    private var gridIndex = 0
    private var gridOffset = 0
    private var persistScrollJob: Job? = null

    val currentRestore: ScrollRestore? get() = restore

    fun snapshot(): BrowserViewSnapshot = BrowserViewSnapshot(
        sort = sort,
        order = order,
        view = view,
        restore = restore,
    )

    fun apply(saved: BrowserState?): BrowserViewSnapshot {
        val state = saved ?: BrowserState(
            sort = defaultSort,
            order = defaultOrder,
            view = defaultView,
            listIndex = 0,
            listOffset = 0,
            gridIndex = 0,
            gridOffset = 0,
        )
        sort = state.sort
        order = state.order
        view = state.view
        listIndex = state.listIndex.coerceAtLeast(0)
        listOffset = state.listOffset.coerceAtLeast(0)
        gridIndex = state.gridIndex.coerceAtLeast(0)
        gridOffset = state.gridOffset.coerceAtLeast(0)
        restore = if (view == BrowserViewMode.List) {
            ScrollRestore(view, listIndex, listOffset)
        } else {
            ScrollRestore(view, gridIndex, gridOffset)
        }
        return snapshot()
    }

    suspend fun load(scopeId: String, rootId: Long, path: String): BrowserViewSnapshot {
        val saved = runCatching { repository.get(scopeId, rootId, path) }.getOrNull()
        return apply(saved)
    }

    fun sync(sort: FileSort, order: SortOrder, view: BrowserViewMode): BrowserViewSnapshot {
        this.sort = sort
        this.order = order
        this.view = view
        resetScroll()
        restore = null
        return snapshot()
    }

    fun requestSort(newSort: FileSort): BrowserViewSnapshot {
        order = if (newSort == sort) {
            if (order == SortOrder.Asc) SortOrder.Desc else SortOrder.Asc
        } else {
            SortOrder.Asc
        }
        sort = newSort
        resetScroll()
        restore = ScrollRestore(view, 0, 0)
        return snapshot()
    }

    fun requestView(newView: BrowserViewMode): BrowserViewSnapshot? {
        if (newView == view) return null
        view = newView
        resetScroll()
        restore = ScrollRestore(newView, 0, 0)
        return snapshot()
    }

    fun consumeRestore() {
        restore = null
    }

    fun currentRestore(): ScrollRestore = ScrollRestore(
        view = view,
        index = if (view == BrowserViewMode.List) listIndex else gridIndex,
        offset = if (view == BrowserViewMode.List) listOffset else gridOffset,
    )

    fun restore(
        sort: FileSort,
        order: SortOrder,
        view: BrowserViewMode,
        scroll: ScrollRestore?,
    ): BrowserViewSnapshot {
        this.sort = sort
        this.order = order
        this.view = view
        if (scroll == null) {
            resetScroll()
            restore = null
        } else {
            listIndex = if (scroll.view == BrowserViewMode.List) scroll.index else 0
            listOffset = if (scroll.view == BrowserViewMode.List) scroll.offset else 0
            gridIndex = if (scroll.view == BrowserViewMode.Grid) scroll.index else 0
            gridOffset = if (scroll.view == BrowserViewMode.Grid) scroll.offset else 0
            restore = scroll
        }
        return snapshot()
    }

    fun resetScroll() {
        listIndex = 0
        listOffset = 0
        gridIndex = 0
        gridOffset = 0
    }

    fun reportScroll(
        isCurrent: Boolean,
        view: BrowserViewMode,
        index: Int,
        offset: Int,
        persist: Boolean,
        persistAction: () -> Unit,
    ) {
        if (!isCurrent || restore != null) return
        if (view == BrowserViewMode.List) {
            listIndex = index.coerceAtLeast(0)
            listOffset = offset.coerceAtLeast(0)
        } else {
            gridIndex = index.coerceAtLeast(0)
            gridOffset = offset.coerceAtLeast(0)
        }
        if (!persist) return
        persistScrollJob?.cancel()
        persistScrollJob = scope.launch {
            delay(500)
            persistAction()
        }
    }

    fun currentBrowserState(): BrowserState = BrowserState(
        sort = sort,
        order = order,
        view = view,
        listIndex = listIndex,
        listOffset = listOffset,
        gridIndex = gridIndex,
        gridOffset = gridOffset,
    )

    fun cancelPendingPersist() {
        persistScrollJob?.cancel()
        persistScrollJob = null
    }

    fun persist(scopeId: String, rootId: Long, path: String) {
        cancelPendingPersist()
        val snapshot = currentBrowserState()
        scope.launch {
            runCatching { repository.put(scopeId, rootId, path, snapshot) }
        }
    }
}

/**
 * Shared multi-selection behavior; remote and local browsers keep the actual
 * entry models, but selection keys and lifecycle transitions are identical.
 */
internal class BrowserSelectionController {
    var selected: Set<String> = emptySet()
        private set

    fun toggle(key: String): Set<String> {
        selected = if (key in selected) selected - key else selected + key
        return selected
    }

    fun clear(): Set<String> {
        selected = emptySet()
        return selected
    }

    fun selectAll(keys: Collection<String>): Set<String> {
        selected = keys.toSet()
        return selected
    }

    fun replace(keys: Set<String>): Set<String> {
        selected = keys
        return selected
    }
}
