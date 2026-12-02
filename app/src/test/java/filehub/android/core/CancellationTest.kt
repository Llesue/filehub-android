package filehub.android.core

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.fail
import org.junit.Test

class CancellationTest {
    @Test
    fun rethrowsCancellationWithOriginalIdentity() {
        val cancellation = CancellationException("t10 was canceled")
        try {
            cancellation.rethrowIfCancellation()
            fail("cancellation should be rethrown")
        } catch (error: CancellationException) {
            assertSame(cancellation, error)
            assertEquals("t10 was canceled", error.message)
        }
    }

    @Test
    fun keepsOrdinaryFailuresForErrorMapping() {
        val failure = IllegalStateException("disk full")
        failure.rethrowIfCancellation()
    }
}
