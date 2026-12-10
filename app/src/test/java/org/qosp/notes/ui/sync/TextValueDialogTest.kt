package org.qosp.notes.ui.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class TextValueDialogTest {

    @Test
    fun `usernames are trimmed`() {
        assertEquals("mario", TextValueDialog.normalizedValue("  mario ", trim = true))
    }

    @Test
    fun `passwords keep their spaces verbatim`() {
        assertEquals(" a b ", TextValueDialog.normalizedValue(" a b ", trim = false))
    }

    @Test
    fun `blank usernames are rejected`() {
        assertNull(TextValueDialog.normalizedValue("   ", trim = true))
        assertNull(TextValueDialog.normalizedValue("", trim = true))
    }

    @Test
    fun `empty passwords are rejected but whitespace is a password`() {
        assertNull(TextValueDialog.normalizedValue("", trim = false))
        assertEquals("   ", TextValueDialog.normalizedValue("   ", trim = false))
    }
}
