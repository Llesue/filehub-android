package filehub.android.ui

import filehub.android.core.model.FileRoot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RootAvatarTest {
    @Test
    fun remoteAvatarUrlUsesMountAndVersion() {
        val root = root(
            kind = "remote",
            mountId = 42,
            remoteAvatarVersion = 7,
        )

        assertEquals(
            "https://example.com/api/v1/remote/mounts/42/avatar?k=7",
            remoteAvatarUrl("https://example.com/", root),
        )
    }

    @Test
    fun remoteAvatarUrlPrefersStableAvatarKey() {
        val root = root(
            kind = "remote",
            mountId = 42,
            remoteAvatarVersion = 7,
        ).copy(remoteAvatarKey = "abc123")

        assertEquals(
            "https://example.com/api/v1/remote/mounts/42/avatar?k=abc123",
            remoteAvatarUrl("https://example.com", root),
        )
    }

    @Test
    fun localRootHasNoAvatarUrl() {
        assertNull(remoteAvatarUrl("https://example.com", root(kind = null, mountId = 42)))
    }

    @Test
    fun missingBaseUrlOrMountOrVersionReturnsNull() {
        val remote = root(kind = "remote", mountId = 42, remoteAvatarVersion = 7)

        assertNull(remoteAvatarUrl(null, remote))
        assertNull(remoteAvatarUrl("", remote))
        assertNull(remoteAvatarUrl("https://example.com", remote.copy(mountId = null)))
        assertNull(remoteAvatarUrl("https://example.com", remote.copy(remoteAvatarVersion = 0)))
    }

    @Test
    fun onDeviceRootIsDistinctFromServerLocalRoot() {
        val serverLocal = root(kind = "local")
        val onDevice = serverLocal.copy(id = -1, alias = "Local storage", kind = "on_device")
        assertFalse(isOnDeviceRoot(serverLocal))
        assertTrue(isOnDeviceRoot(onDevice))
    }

    private fun root(
        kind: String?,
        mountId: Long? = null,
        remoteAvatarVersion: Long = 0,
    ) = FileRoot(
        id = 1,
        alias = "Remote",
        readOnly = false,
        kind = kind,
        mountId = mountId,
        remoteOwnerName = "Owner",
        remoteAvatarVersion = remoteAvatarVersion,
    )
}
