package org.qosp.notes.ui.editor

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.joinAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.qosp.notes.data.model.Note

class NoteEditSerializerTest {

    @Test
    fun `concurrent edits never lose a change`() = runTest {
        val writes = mutableListOf<Note>()
        val sut = NoteEditSerializer { writes.add(it) }
        sut.adopt(Note(id = 1L, title = "a", content = ""))

        // 50 keystrokes racing on the same note.
        val jobs = (1..50).map {
            launch(Dispatchers.Default) {
                sut.update { note -> note.copy(content = note.content + "x") }
            }
        }
        jobs.joinAll()

        assertEquals("no keystroke may be lost", 50, sut.current()!!.content.length)
        assertEquals(50, writes.last().content.length)
    }

    @Test
    fun `update before any adopt is a no-op`() = runTest {
        var wrote = false
        val sut = NoteEditSerializer { wrote = true }
        sut.update { it.copy(title = "x") }
        assertEquals(false, wrote)
        assertNull(sut.current())
    }

    @Test
    fun `a different note is adopted, the same note is not clobbered`() = runTest {
        val sut = NoteEditSerializer { }
        sut.adopt(Note(id = 1L, title = "originale", content = "mio"))
        sut.update { it.copy(content = "mio in modifica") }

        // The DB flow replays a stale copy of the same note: must not win.
        sut.adopt(Note(id = 1L, title = "originale", content = "stale"))
        assertEquals("mio in modifica", sut.current()!!.content)

        // Another note (navigation) is adopted.
        sut.adopt(Note(id = 2L, title = "altra"))
        assertEquals(2L, sut.current()!!.id)
    }
}