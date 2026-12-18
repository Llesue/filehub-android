package filehub.android.data.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UploadMtimeTest {
    @Test
    fun keepsUnixSeconds() {
        assertEquals(1_700_000_000L, normalizeMtimeSeconds(1_700_000_000L))
    }

    @Test
    fun convertsMillisecondsToSeconds() {
        assertEquals(1_700_000_000L, normalizeMtimeSeconds(1_700_000_000_000L))
    }

    @Test
    fun convertsLegacyNanosecondsAndRejectsInvalidValues() {
        assertEquals(1_700_000_000L, normalizeMtimeSeconds(1_700_000_000_000_000_000L))
        assertNull(normalizeMtimeSeconds(null))
        assertNull(normalizeMtimeSeconds(0))
        assertNull(normalizeMtimeSeconds(-1))
    }
}
