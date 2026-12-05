package filehub.android.ui

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Test

class EditorTabTest {
    @Test
    fun insertsSpacesAtColumnZero() {
        val value = TextFieldValue(text = "ab", selection = TextRange(0))
        val result = insertTabAtSelection(value)
        assertEquals("    ab", result.text)
        assertEquals(TextRange(4), result.selection)
    }

    @Test
    fun reachesNextFourColumnStop() {
        val value = TextFieldValue(text = "ab", selection = TextRange(1))
        val result = insertTabAtSelection(value)
        assertEquals("a   b", result.text)
        assertEquals(TextRange(4), result.selection)
    }

    @Test
    fun replacesForwardSelection() {
        val value = TextFieldValue(text = "abcd", selection = TextRange(1, 3))
        val result = insertTabAtSelection(value)
        assertEquals("a   d", result.text)
        assertEquals(TextRange(4), result.selection)
    }

    @Test
    fun replacesReversedSelection() {
        val value = TextFieldValue(text = "abcd", selection = TextRange(3, 1))
        val result = insertTabAtSelection(value)
        assertEquals("a   d", result.text)
        assertEquals(TextRange(4), result.selection)
    }

    @Test
    fun insertsAtEnd() {
        val value = TextFieldValue(text = "ab", selection = TextRange(2))
        val result = insertTabAtSelection(value)
        assertEquals("ab  ", result.text)
        assertEquals(TextRange(4), result.selection)
    }
}
