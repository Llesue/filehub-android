package filehub.android.data.api

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferRequestTest {
    private val json = Json { encodeDefaults = true }

    @Test
    fun preserveMtimeDefaultsToTrue() {
        val request = TransferRequest(
            sourceRoot = 1,
            paths = listOf("a.txt"),
            destRoot = 2,
            destPath = "backup",
        )
        val encoded = json.encodeToString(TransferRequest.serializer(), request)
        assertTrue(encoded.contains("\"preserve_mtime\":true"))
    }

    @Test
    fun preserveMtimeCanBeDisabled() {
        val request = TransferRequest(
            sourceRoot = 1,
            paths = listOf("a.txt"),
            destRoot = 2,
            destPath = "backup",
            preserveMtime = false,
        )
        val encoded = json.encodeToString(TransferRequest.serializer(), request)
        assertTrue(encoded.contains("\"preserve_mtime\":false"))
    }
}
