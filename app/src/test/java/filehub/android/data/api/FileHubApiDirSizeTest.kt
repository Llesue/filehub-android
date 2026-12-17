package filehub.android.data.api

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test

class FileHubApiDirSizeTest {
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
    fun queuedLocalScanHasNullSizeAndJobId() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"status":"queued","size":null,"indexed":false,"partial":false,
                   "stale":false,"refreshing":true,"error":null,"job_id":"abc"}""",
            ),
        )
        val result = api().dirSize(1, "archive")
        assertEquals("queued", result.status)
        assertNull(result.size)
    }

    @Test
    fun runningLocalScanParses() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"status":"running","size":null,"indexed":false,"partial":false,
                   "stale":false,"refreshing":true,"error":null}""",
            ),
        )
        val result = api().dirSize(1, "archive")
        assertEquals("running", result.status)
        assertNull(result.size)
    }

    @Test
    fun readyLocalScanCarriesSize() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"status":"ready","size":123456,"indexed":false,"partial":true,
                   "stale":false,"refreshing":false,"error":null}""",
            ),
        )
        val result = api().dirSize(1, "archive")
        assertEquals("ready", result.status)
        assertEquals(123456L, result.size)
        assertEquals(true, result.partial)
        assertNull(result.actualSize)
        assertEquals(0L, result.hardlinkFiles)
        assertNull(result.mode)
    }

    @Test
    fun partialLowerBoundKeepsRefreshingFlag() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"status":"ready","size":123456,"indexed":true,"partial":true,
                   "stale":true,"refreshing":true,"error":"indexed directory size is partial"}""",
            ),
        )
        val result = api().dirSize(1, "archive")
        assertEquals("ready", result.status)
        assertEquals(123456L, result.size)
        assertEquals(true, result.partial)
        assertEquals(true, result.stale)
        assertEquals(true, result.refreshing)
    }

    @Test
    fun readyLocalScanParsesActualUsageAndHardlinks() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"status":"ready","size":123456,"actual_size":98765,
                   "hardlink_files":12,"mode":"logical","indexed":true,
                   "partial":false,"stale":false,"refreshing":false,"error":null}""",
            ),
        )
        val result = api().dirSize(1, "archive")
        assertEquals(98765L, result.actualSize)
        assertEquals(12L, result.hardlinkFiles)
        assertEquals("logical", result.mode)
    }

    @Test
    fun diskModeKeepsActualSize() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"status":"ready","size":98765,"actual_size":98765,
                   "hardlink_files":0,"mode":"disk","indexed":false,
                   "partial":false,"stale":false,"refreshing":false,"error":null}""",
            ),
        )
        val result = api().dirSize(1, "archive")
        assertEquals(98765L, result.actualSize)
        assertEquals("disk", result.mode)
        assertEquals(0L, result.hardlinkFiles)
    }
}
