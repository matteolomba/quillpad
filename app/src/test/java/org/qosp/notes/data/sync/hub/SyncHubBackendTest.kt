package org.qosp.notes.data.sync.hub

import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.qosp.notes.data.model.IdMapping
import org.qosp.notes.data.model.Note
import org.qosp.notes.preferences.CloudService

class SyncHubBackendTest {

    private val uid = "11111111-2222-3333-4444-555555555555"

    private fun docJson(revision: Int, title: String = "t"): String =
        """{"app":"quillpad","type":"note","id":"$uid","schemaVersion":1,"revision":$revision,"seq":$revision,"updatedAt":"2026-01-01T00:00:00Z","deletedAt":null,"payload":{"uid":"$uid","syncId":"abcd1234","title":"$title","content":"body","isList":false,"taskList":[],"isArchived":false,"isDeleted":false,"isPinned":false,"isHidden":false,"isMarkdownEnabled":true,"isCompactPreview":false,"screenAlwaysOn":false,"color":"Default","creationDate":100,"modifiedDate":200,"deletionDate":null,"notebookUid":null,"attachments":[]}}"""

    private fun note() = Note(
        id = 5L,
        uid = uid,
        syncId = "abcd1234",
        title = "t",
        content = "body",
        creationDate = 100L,
        modifiedDate = 200L,
    )

    private fun backend(http: HubHttpClient) = SyncHubBackend(
        context = null,
        config = SyncHubConfig(baseUrl = "http://hub.test", token = "tok"),
        httpClient = http,
        notebookDao = null,
        attachmentBytes = { null },
    )

    @Test
    fun createNotePutsDocumentAndReturnsRevisionExtra() = runBlocking {
        val http = mockk<HubHttpClient>()
        coEvery { http.putJson(any(), any(), any()) } returns docJson(revision = 1)

        val created = backend(http).createNote(note())

        assertEquals(uid, created.idStr)
        assertTrue(created.extra!!.startsWith("rev:1\n"))
    }

    @Test
    fun updateNoteOnConflictAdoptsServerRevisionAndRetries() = runBlocking {
        val http = mockk<HubHttpClient>()
        var puts = 0
        coEvery { http.putJson(any(), any(), any()) } answers {
            puts++
            if (puts == 1) throw HubConflictException(null) else docJson(revision = 6)
        }
        coEvery { http.get(any()) } returns docJson(revision = 5)

        val mapping = IdMapping(
            localNoteId = 5L,
            remoteNoteId = uid.hashCode().toLong(),
            provider = CloudService.SYNC_HUB,
            extras = "rev:1\n{}",
            isDeletedLocally = false,
            storageUri = uid,
        )
        val updated = backend(http).updateNote(note(), mapping)

        assertEquals(2, puts)
        assertTrue(updated.extras!!.startsWith("rev:6\n"))
        assertEquals(uid, updated.storageUri)
    }

    @Test
    fun getAllReadsSnapshotDocuments() = runBlocking {
        val http = mockk<HubHttpClient>()
        coEvery { http.get(any()) } returns """{"items":[${docJson(revision = 2, title = "from hub")}]}"""

        val all = backend(http).getAll()

        assertEquals(1, all!!.size)
        assertEquals("from hub", all[0].title)
        assertEquals(uid, all[0].idStr)
    }

    @Test
    fun deleteNoteDeletesDocument() = runBlocking {
        val http = mockk<HubHttpClient>()
        coEvery { http.deleteJson(any(), any(), any()) } returns docJson(revision = 2)

        val mapping = IdMapping(
            localNoteId = 5L,
            remoteNoteId = uid.hashCode().toLong(),
            provider = CloudService.SYNC_HUB,
            extras = "rev:1\n{}",
            isDeletedLocally = false,
            storageUri = uid,
        )

        assertTrue(backend(http).deleteNote(mapping))
    }
}
