package org.qosp.notes.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SyncFileNameTest {
    @Test
    fun `blank titles get unique names per note`() {
        val a = SyncFileName.fileNameFor("", localId = 1L, isMarkdown = true)
        val b = SyncFileName.fileNameFor("", localId = 2L, isMarkdown = true)
        org.junit.Assert.assertNotEquals("two untitled notes must not share a file", a, b)
        assertEquals("Untitled-1.md", a)
        assertEquals("Untitled-2.md", b)
    }

    @Test
    fun `blank title keeps the same name after content edits`() {
        val first = SyncFileName.fileNameFor("", localId = 7L, isMarkdown = true)
        val edited = SyncFileName.fileNameFor("", localId = 7L, isMarkdown = true)
        assertEquals(first, edited)
    }

    @Test
    fun `titled notes still use the sanitized title`() {
        assertEquals("Lista spesa.md", SyncFileName.fileNameFor("Lista spesa", 3L, true))
        assertEquals("a_b.md", SyncFileName.fileNameFor("a/b", 3L, true) { s -> s.replace('/', '_') })
    }

    @Test
    fun `txt extension for non markdown notes`() {
        assertEquals("Untitled-4.txt", SyncFileName.fileNameFor("", 4L, isMarkdown = false))
    }

    @Test
    fun `generated untitled names decode back to a blank title`() {
        assertEquals("", SyncFileName.titleFrom("Untitled-9.md"))
        assertEquals("", SyncFileName.titleFrom("Untitled-9.txt"))
    }

    @Test
    fun `generated name round-trips to a blank title`() {
        val generated = SyncFileName.fileNameFor("", localId = 1L, isMarkdown = true)
        assertEquals("", SyncFileName.titleFrom(generated))
    }

    @Test
    fun `a real title that looks generated decodes blank - documented trade-off`() {
        // Known ambiguity: a note literally titled "Untitled-1" reads back untitled.
        // Chosen over the alternative (untitled notes gaining a title on every other
        // device), which would corrupt them on every sync.
        assertEquals("", SyncFileName.titleFrom("Untitled-1.md"))
    }

    @Test
    fun `titles that are not our generated form are preserved`() {
        assertEquals("Untitled", SyncFileName.titleFrom("Untitled.md"))
        assertEquals("Untitled-x", SyncFileName.titleFrom("Untitled-x.md"))
        assertEquals("Untitled-01 note", SyncFileName.titleFrom("Untitled-01 note.md"))
    }

    @Test
    fun `title that sanitizes to empty falls back to the untitled name`() {
        assertEquals(
            "Untitled-5.md",
            SyncFileName.fileNameFor("///", localId = 5L, isMarkdown = true) { "" },
        )
    }

    @Test
    fun `untitled files are recognised to skip renames`() {
        assertTrue(SyncFileName.isUntitledFile("Untitled-2.md"))
        assertFalse(SyncFileName.isUntitledFile("Untitled.md"))
        assertFalse(SyncFileName.isUntitledFile("Spesa.md"))
    }
}
