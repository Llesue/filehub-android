package filehub.android.core.model

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerVersionTest {
    @Test
    fun comparesNumericComponents() {
        assertTrue(supportsServerVersion("0.2.12", "0.2.12"))
        assertTrue(supportsServerVersion("0.2.13", "0.2.12"))
        assertTrue(supportsServerVersion("0.3.0", "0.2.12"))
        assertFalse(supportsServerVersion("0.2.11", "0.2.12"))
        assertFalse(supportsServerVersion("0.1.99", "0.2.0"))
    }

    @Test
    fun parsesPrefixedVersions() {
        assertTrue(supportsServerVersion("v0.2.12", "0.2.12"))
        assertTrue(supportsServerVersion("FileHub 0.2.12", "0.2.12"))
    }

    @Test
    fun unknownVersionsAreTreatedAsOld() {
        assertFalse(supportsServerVersion(null, "0.2.12"))
        assertFalse(supportsServerVersion("", "0.2.12"))
        assertFalse(supportsServerVersion("dev", "0.2.12"))
    }
}
