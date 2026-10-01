package org.qosp.notes.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.qosp.notes.data.model.Note
import org.qosp.notes.data.sync.core.SyncNote

/**
 * L'identità letta dal file deve arrivare alla nota locale: se si rigenerasse
 * qui, due device che importano lo stesso file avrebbero id diversi.
 */
class SyncIdentityTransferTest {

    private fun remote(id: String?) = SyncNote(
        id = 0L, idStr = "https://nas/n.md", content = "corpo",
        title = "Nota", lastModified = 100L, syncId = id,
    )

    @Test
    fun `import keeps the identity read from the file`() {
        val local = remote("a1b2c3d4").toLocalNote(defaultPinned = false)
        assertEquals("a1b2c3d4", local.syncId)
    }

    @Test
    fun `a legacy file without identity imports with no id, to be generated`() {
        val local = remote(null).toLocalNote(defaultPinned = false)
        assertNull(local.syncId)
    }

    @Test
    fun `pull keeps the existing identity when the remote has none`() {
        val existing = Note(id = 1L, title = "Nota", syncId = "deadbeef")
        val merged = remote(null).updateLocalNote(existing)
        assertEquals("deadbeef", merged.syncId)
    }

    @Test
    fun `pull adopts a differing remote identity`() {
        val existing = Note(id = 1L, title = "Nota", syncId = "deadbeef")
        val merged = remote("00112233").updateLocalNote(existing)
        assertEquals("00112233", merged.syncId)
    }

    @Test
    fun `storable file content carries the identity, plain content does not`() {
        val note = Note(id = 1L, title = "Nota", content = "corpo", syncId = "a1b2c3d4")
        assertEquals("corpo", note.toStorableContent())
        val file = note.toStorableFileContent()
        assertEquals("a1b2c3d4", NoteFrontMatter.parse(file).syncId)
        assertEquals("corpo", NoteFrontMatter.parse(file).body)
    }
}