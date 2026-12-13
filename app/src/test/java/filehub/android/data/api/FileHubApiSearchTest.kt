package filehub.android.data.api

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class FileHubApiSearchTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun api(): FileHubApi = FileHubApi(server.url("/").toString(), "token")

    @Test
    fun scopedSearchSendsServerFiltersAndParsesSources() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{
                   "entries":[
                     {"root_id":7,"name":"report.pdf","path":"docs/report.pdf",
                      "is_dir":false,"size":12,"modified":100,"mime_type":"application/pdf",
                      "has_preview":true}
                   ],
                   "next_cursor":"next",
                   "scope":"all",
                   "scope_index_state":"missing",
                   "fallback":true,
                   "fallback_reason":"empty",
                   "sources":[
                     {"root_id":7,"kind":"local","alias":"Files","status":"not_indexed",
                      "index_state":"missing","indexed":false},
                     {"root_id":8,"kind":"remote","alias":"Peer","status":"offline",
                      "error_code":"REMOTE_OFFLINE","indexed":false}
                   ]
                }""",
            ),
        )

        val page = api().searchAll(
            query = "report",
            scopeRootId = 7,
            scopePath = "docs",
            includeRemote = false,
            fallback = false,
        )

        val request = server.takeRequest()
        assertTrue(request.path.orEmpty().contains("include_remote=0"))
        assertTrue(request.path.orEmpty().contains("scope_root=7"))
        assertTrue(request.path.orEmpty().contains("scope_path=docs"))
        assertTrue(request.path.orEmpty().contains("fallback=none"))
        assertEquals(1, page.results.size)
        assertEquals(7L, page.results.single().rootId)
        assertEquals("next", page.nextCursor)
        assertEquals("all", page.scope)
        assertEquals("missing", page.scopeIndexState)
        assertTrue(page.fallback)
        assertEquals("empty", page.fallbackReason)
        assertEquals(2, page.sources.size)
        assertEquals("not_indexed", page.sources[0].status)
        assertEquals("REMOTE_OFFLINE", page.sources[1].errorCode)
        assertFalse(page.sources[1].indexed)
    }
}
