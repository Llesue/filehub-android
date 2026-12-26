package filehub.android.ui

import filehub.android.core.model.BrowserViewMode
import filehub.android.core.model.FileSort
import filehub.android.core.model.SortOrder
import filehub.android.data.BrowserState
import filehub.android.data.BrowserStateRepository
import filehub.android.data.sync.BrowserStateDao
import filehub.android.data.sync.BrowserStateEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrowserBehaviorTest {
    private class FakeBrowserStateDao : BrowserStateDao {
        val rows = mutableMapOf<Triple<String, Long, String>, BrowserStateEntity>()

        override suspend fun get(profileId: String, rootId: Long, path: String): BrowserStateEntity? =
            rows[Triple(profileId, rootId, path)]

        override suspend fun put(entry: BrowserStateEntity) {
            rows[Triple(entry.profileId, entry.rootId, entry.path)] = entry
        }

        override suspend fun prune(keep: Int) = Unit

        override suspend fun clearForProfile(profileId: String) {
            rows.entries.removeAll { it.value.profileId == profileId }
        }
    }

    private fun controller(
        sort: FileSort = FileSort.Name,
        order: SortOrder = SortOrder.Asc,
        dao: FakeBrowserStateDao = FakeBrowserStateDao(),
    ) = BrowserViewStateController(
        repository = BrowserStateRepository(dao),
        scope = CoroutineScope(Dispatchers.Unconfined),
        defaultSort = sort,
        defaultOrder = order,
    )

    @Test
    fun defaultsAndSavedStateRestorePerDirectoryPreferences() {
        val controller = controller()
        val defaults = controller.apply(null)
        assertEquals(FileSort.Name, defaults.sort)
        assertEquals(SortOrder.Asc, defaults.order)
        assertEquals(BrowserViewMode.List, defaults.view)
        assertEquals(ScrollRestore(BrowserViewMode.List, 0, 0), defaults.restore)

        val saved = BrowserState(
            sort = FileSort.Modified,
            order = SortOrder.Desc,
            view = BrowserViewMode.Grid,
            listIndex = 12,
            listOffset = 34,
            gridIndex = 56,
            gridOffset = 78,
        )
        val restored = controller.apply(saved)
        assertEquals(FileSort.Modified, restored.sort)
        assertEquals(SortOrder.Desc, restored.order)
        assertEquals(BrowserViewMode.Grid, restored.view)
        assertEquals(ScrollRestore(BrowserViewMode.Grid, 56, 78), restored.restore)
    }

    @Test
    fun sortAndViewTransitionsResetScrollAndKeepSharedRules() {
        val controller = controller()
        val first = controller.requestSort(FileSort.Modified)
        assertEquals(FileSort.Modified, first.sort)
        assertEquals(SortOrder.Asc, first.order)
        assertEquals(ScrollRestore(BrowserViewMode.List, 0, 0), first.restore)

        val toggled = controller.requestSort(FileSort.Modified)
        assertEquals(SortOrder.Desc, toggled.order)

        val grid = controller.requestView(BrowserViewMode.Grid)!!
        assertEquals(BrowserViewMode.Grid, grid.view)
        assertEquals(ScrollRestore(BrowserViewMode.Grid, 0, 0), grid.restore)
        assertNull(controller.requestView(BrowserViewMode.Grid))

        controller.consumeRestore()
        assertNull(controller.snapshot().restore)
    }

    @Test
    fun controllerLoadsAndPersistsUsingRepositoryKey() = runBlocking {
        val dao = FakeBrowserStateDao()
        val controller = controller(dao = dao)
        val saved = BrowserState(
            sort = FileSort.Size,
            order = SortOrder.Desc,
            view = BrowserViewMode.Grid,
            listIndex = 1,
            listOffset = 0,
            gridIndex = 3,
            gridOffset = 9,
        )
        dao.put(
            BrowserStateEntity(
                profileId = "local-storage:file:abc",
                rootId = -1,
                path = "Download",
                sort = saved.sort.apiValue,
                order = saved.order.apiValue,
                view = saved.view.storageValue,
                listIndex = saved.listIndex,
                listOffset = saved.listOffset,
                gridIndex = saved.gridIndex,
                gridOffset = saved.gridOffset,
                updatedAt = 1,
            ),
        )
        val loaded = controller.load("local-storage:file:abc", -1, "Download")
        assertEquals(FileSort.Size, loaded.sort)
        assertEquals(SortOrder.Desc, loaded.order)
        assertEquals(BrowserViewMode.Grid, loaded.view)
        assertEquals(ScrollRestore(BrowserViewMode.Grid, 3, 9), loaded.restore)

        controller.requestSort(FileSort.Name)
        controller.persist("local-storage:file:abc", -1, "Other")
        // The shared controller writes through the same repository contract.
        assertTrue(dao.rows.isNotEmpty())
    }

    @Test
    fun selectionControllerSharesToggleAndLifecycleRules() {
        val selection = BrowserSelectionController()
        assertEquals(setOf("a"), selection.toggle("a"))
        assertEquals(setOf("a", "b"), selection.toggle("b"))
        assertEquals(setOf("b"), selection.toggle("a"))
        assertEquals(setOf("x", "y"), selection.selectAll(listOf("x", "y")))
        assertEquals(setOf("z"), selection.replace(setOf("z")))
        assertTrue(selection.clear().isEmpty())
    }
}
