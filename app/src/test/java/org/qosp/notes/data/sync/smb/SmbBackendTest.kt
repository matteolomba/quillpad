package org.qosp.notes.data.sync.smb

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test
import org.qosp.notes.data.sync.core.AvailabilityStatus

class SmbBackendTest {
    @Test
    fun testSmbIsAvailableAndCrud() = runBlocking {
        val config = SmbConfig(homeUrl = "smb://127.0.0.1/notes", awayUrl = "", detectionHost = "", username = "quill", password = "quill123", domain = "")
        val backend = SmbBackend(config)
        val status = backend.isAvailable()
        println("isAvailable: $status")
        org.junit.Assume.assumeTrue("SMB server not available, skipping: $status", status is AvailabilityStatus.Available)

        // Create a note
        val note = org.qosp.notes.data.model.Note(title = "TestSMB", content = "Hello SMB", isMarkdownEnabled = true)
        val created = backend.createNote(note)
        println("created: $created")
        assertTrue(created.idStr.contains("TestSMB"))

        // getAll
        val all = backend.getAll()
        println("getAll size: ${all?.size}, titles: ${all?.map { it.title }}")
        assertTrue(all != null && all.any { it.title == "TestSMB" })

        // getNote
        val mapping = created.getMapping(1L, org.qosp.notes.preferences.CloudService.SMB)
        // Note: getMapping defined in Converters.kt, need import but we can manually create IdMapping
        // For test, just use storageUri
        val idMapping = org.qosp.notes.data.model.IdMapping(localNoteId = 1L, remoteNoteId = null, provider = org.qosp.notes.preferences.CloudService.SMB, extras = created.extra, isDeletedLocally = false, storageUri = created.idStr)
        val fetched = backend.getNote(idMapping)
        println("fetched: $fetched")
        assertTrue(fetched != null && fetched.content?.contains("Hello SMB") == true)

        // update
        val updatedNote = note.copy(content = "Hello SMB updated", title = "TestSMB")
        val updatedMapping = backend.updateNote(updatedNote, idMapping)
        println("updatedMapping: $updatedMapping")
        val fetched2 = backend.getNote(updatedMapping)
        println("fetched2: $fetched2")
        assertTrue(fetched2?.content?.contains("updated") == true)

        // delete
        val deleted = backend.deleteNote(updatedMapping)
        println("deleted: $deleted")
        assertTrue(deleted)

        val all2 = backend.getAll()
        println("getAll after delete: ${all2?.size}")
        assertTrue(all2?.none { it.title == "TestSMB" } == true)
    }

    @Test
    fun testSmbNegativeAuth() = runBlocking {
        val config = SmbConfig(homeUrl = "smb://127.0.0.1/notes", awayUrl = "", detectionHost = "", username = "quill", password = "wrong", domain = "")
        val backend = SmbBackend(config)
        val status = backend.isAvailable()
        println("negative auth status: $status")
        assertTrue(status is AvailabilityStatus.Unavailable)
    }

    @Test
    fun testValidateFullAccessAndReadOnlyDenial() = runBlocking {
        val rw = SmbConfig(homeUrl = "smb://127.0.0.1/notes", awayUrl = "", detectionHost = "", username = "quill", password = "quill123", domain = "")
        val ok = ValidateSmb()(rw)
        println("validate rw: $ok")
        org.junit.Assume.assumeTrue("SMB server not available, skipping: $ok", ok is AvailabilityStatus.Available)

        val ro = SmbConfig(homeUrl = "smb://127.0.0.1/notesro", awayUrl = "", detectionHost = "", username = "quill", password = "quill123", domain = "")
        val denied = ValidateSmb()(ro)
        println("validate ro: $denied")
        assertTrue(denied is AvailabilityStatus.Unavailable)
        assertTrue((denied as AvailabilityStatus.Unavailable).reason.contains("denied", ignoreCase = true))
    }

    @Test
    fun testNotebookMetaRoundTripIsInvisibleToSync() = runBlocking {
        val config = SmbConfig(homeUrl = "smb://127.0.0.1/notes", awayUrl = "", detectionHost = "", username = "quill", password = "quill123", domain = "")
        val backend = SmbBackend(config)
        val status = backend.isAvailable()
        org.junit.Assume.assumeTrue("SMB server not available, skipping: $status", status is AvailabilityStatus.Available)

        assertEquals("a.md", backend.metaKeyForId("smb://127.0.0.1/notes/dir/a.md"))
        val meta = mapOf("TestSMB.md" to "Work")
        backend.writeNotebookMeta(meta)
        assertEquals(meta, backend.readNotebookMeta())
        val all = backend.getAll()
        assertTrue(all?.none { it.title.contains("quillpad-meta") } == true)
        backend.writeNotebookMeta(emptyMap())
        assertTrue(backend.readNotebookMeta().isEmpty())
    }
}

fun org.qosp.notes.data.sync.core.SyncNote.getMapping(noteId: Long, service: org.qosp.notes.preferences.CloudService): org.qosp.notes.data.model.IdMapping {
    return org.qosp.notes.data.model.IdMapping(localNoteId = noteId, remoteNoteId = id, provider = service, extras = extra, isDeletedLocally = false, storageUri = idStr)
}
