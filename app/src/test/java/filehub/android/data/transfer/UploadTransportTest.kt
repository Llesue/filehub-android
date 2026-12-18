package filehub.android.data.transfer

import filehub.android.data.api.FileHubApi
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class UploadTransportTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun api(): FileHubApi = FileHubApi(server.url("/").toString(), "token")

    private fun json(body: String): MockResponse = MockResponse()
        .setHeader("Content-Type", "application/json")
        .setBody(body)

    @Test
    fun resumesFromReportedChunksAndReportsProgress() = runTest {
        server.enqueue(
            json(
                """{"upload_id":"up1","total_size":10,"chunk_size":4,"received":4,
                   "received_chunks":[0],"expires_at":0,"sha256_expected":null}""",
            ),
        )
        server.enqueue(MockResponse().setResponseCode(200))
        server.enqueue(MockResponse().setResponseCode(200))
        server.enqueue(json("""{"path":"docs/file.txt","size":10,"verified":false}"""))

        val offsets = mutableListOf<Long>()
        val progress = mutableListOf<Long>()
        var session: UploadSession? = null
        val result = ChunkedUploadTransport(api()).upload(
            UploadRequest(
                rootId = 3,
                path = "docs",
                filename = "file.txt",
                totalSize = 10,
                mtime = 1,
                existingUploadId = "up1",
                readChunk = { offset, length ->
                    offsets.add(offset)
                    ByteArray(length.toInt()) { (offset + it).toByte() }
                },
                onSession = { session = it },
                onProgress = { progress.add(it) },
            ),
        )

        assertEquals("docs/file.txt", result.path)
        assertEquals("up1", result.uploadId)
        assertEquals(listOf(4L, 8L), offsets)
        assertEquals(listOf(8L, 10L), progress)
        assertEquals(setOf(0), session?.receivedChunks)

        val status = server.takeRequest()
        assertEquals("/api/v1/uploads/up1", status.path)
        val firstChunk = server.takeRequest()
        assertEquals("PUT", firstChunk.method)
        assertEquals("/api/v1/uploads/up1/chunks/1", firstChunk.path)
        assertEquals(4, firstChunk.bodySize)
        val secondChunk = server.takeRequest()
        assertEquals("/api/v1/uploads/up1/chunks/2", secondChunk.path)
        assertEquals(2, secondChunk.bodySize)
        val complete = server.takeRequest()
        assertEquals("/api/v1/uploads/up1/complete", complete.path)
    }

    @Test
    fun recreatesSessionWhenServerLostIt() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))
        server.enqueue(json("""{"upload_id":"new","chunk_size":4,"chunks":2}"""))
        server.enqueue(MockResponse().setResponseCode(200))
        server.enqueue(MockResponse().setResponseCode(200))
        server.enqueue(json("""{"path":"file.txt","size":8,"verified":false}"""))

        var session: UploadSession? = null
        val result = ChunkedUploadTransport(api()).upload(
            UploadRequest(
                rootId = 3,
                path = "",
                filename = "file.txt",
                totalSize = 8,
                mtime = null,
                existingUploadId = "lost",
                readChunk = { _, length -> ByteArray(length.toInt()) },
                onSession = { session = it },
            ),
        )

        assertEquals("file.txt", result.path)
        assertEquals("new", result.uploadId)
        assertEquals("new", session?.uploadId)
        assertTrue(server.requestCount >= 5)
        val create = server.takeRequest()
        assertEquals("/api/v1/uploads/lost", create.path)
        assertEquals("POST", server.takeRequest().method)
    }

    @Test
    fun createUploadNormalizesMillisecondMtimeToSeconds() = runTest {
        server.enqueue(json("""{"upload_id":"up-mtime","chunk_size":4,"chunks":1}"""))
        server.enqueue(MockResponse().setResponseCode(200))
        server.enqueue(json("""{"path":"file.bin","size":4,"verified":false}"""))

        ChunkedUploadTransport(api()).upload(
            UploadRequest(
                rootId = 3,
                path = "",
                filename = "file.bin",
                totalSize = 4,
                mtime = 1_700_000_000_000L,
                readChunk = { _, length -> ByteArray(length.toInt()) },
            ),
        )

        val create = server.takeRequest()
        assertEquals("POST", create.method)
        assertEquals("/api/v1/uploads", create.path)
        val body = create.body.readUtf8()
        assertTrue(body.contains("\"mtime\":1700000000"))
        assertFalse(body.contains("\"mtime\":1700000000000"))
    }

    @Test
    fun recreatesSessionWhenExpectedHashDiffers() = runTest {
        server.enqueue(
            json(
                """{"upload_id":"old","total_size":4,"chunk_size":4,"received":0,
                   "received_chunks":[],"expires_at":0,
                   "sha256_expected":"old-hash"}""",
            ),
        )
        server.enqueue(json("""{"upload_id":"fresh","chunk_size":4,"chunks":1}"""))
        server.enqueue(MockResponse().setResponseCode(200))
        server.enqueue(json("""{"path":"file.bin","size":4,"verified":true}"""))

        val result = ChunkedUploadTransport(api()).upload(
            UploadRequest(
                rootId = 3,
                path = "",
                filename = "file.bin",
                totalSize = 4,
                mtime = null,
                existingUploadId = "old",
                expectedSha256 = "new-hash",
                sha256 = "new-hash",
                verify = "auto",
                readChunk = { _, length -> ByteArray(length.toInt()) },
            ),
        )

        assertEquals("fresh", result.uploadId)
        assertEquals("/api/v1/uploads/old", server.takeRequest().path)
        val create = server.takeRequest()
        assertEquals("POST", create.method)
        assertTrue(create.body.readUtf8().contains("new-hash"))
    }
}
