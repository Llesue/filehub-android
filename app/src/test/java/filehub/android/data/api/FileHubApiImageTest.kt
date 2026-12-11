package filehub.android.data.api

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test

class FileHubApiImageTest {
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
    fun imageInfoParsesOrientedDimensions() = runBlocking {
        server.enqueue(
            MockResponse().setBody(
                """{"width":8000,"height":6000,"display_width":6000,
                   "display_height":8000,"pixels":48000000,"limit":50000000,
                   "previewable":true,"reason":null,"pages":1}""",
            ),
        )
        val result = api().imageInfo(1, "photo.jpg")
        assertEquals(8000, result.width)
        assertEquals(6000, result.displayWidth)
        assertEquals(8000, result.displayHeight)
        assertEquals(1, result.pages)
    }

    @Test
    fun rotateImageSendsDirection() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"ok":true}"""))
        api().rotateImage(7, "a/b.jpg", clockwise = false)
        val request = server.takeRequest()
        assertEquals("/api/v1/fs/image-rotate", request.path)
        assertEquals("POST", request.method)
        assertEquals(
            """{"root":7,"path":"a/b.jpg","direction":"ccw"}""",
            request.body.readUtf8(),
        )
    }
}
