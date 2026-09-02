package org.qosp.notes.data.sync.webdav

import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Test
import org.qosp.notes.data.sync.core.AvailabilityStatus
import org.qosp.notes.preferences.PreferenceRepository
import org.qosp.notes.preferences.WebDavTrustMode

class WebDavBackendTest {
    @Test
    fun testWebDavIsAvailableAndCrud() = runBlocking {
        val mockRepo = mockk<PreferenceRepository>(relaxed = true)
        every { mockRepo.getEncryptedString(any()) } returns flowOf("")
        every { mockRepo.get<WebDavTrustMode>() } returns flowOf(WebDavTrustMode.SYSTEM)

        val config = WebDavConfig(
            homeUrl = "http://127.0.0.1:8181/",
            awayUrl = "",
            detectionHost = "",
            username = "user",
            password = "pass",
            remotePath = "/",
            trustMode = WebDavTrustMode.SYSTEM,
            pinnedCertHash = null
        )
        val provider = WebDavClientProvider(mockRepo)
        val backend = WebDavBackend(config, provider)
        val status = backend.isAvailable()
        println("webdav isAvailable: $status")
        org.junit.Assume.assumeTrue("WebDAV server not available, skipping: $status", status is AvailabilityStatus.Available)

        val note = org.qosp.notes.data.model.Note(title = "TestWebDAV", content = "Hello WebDAV", isMarkdownEnabled = true)
        val created = backend.createNote(note)
        println("created: $created")
        assertTrue(created.title == "TestWebDAV")

        val all = backend.getAll()
        println("getAll: ${all?.size} ${all?.map { it.title }}")
        assertTrue(all != null && all.any { it.title == "TestWebDAV" })

        val mapping = org.qosp.notes.data.model.IdMapping(localNoteId = 1L, remoteNoteId = null, provider = org.qosp.notes.preferences.CloudService.WEBDAV, extras = created.extra, isDeletedLocally = false, storageUri = created.idStr)
        val fetched = backend.getNote(mapping)
        println("fetched: $fetched")
        assertTrue(fetched != null && fetched.content?.contains("Hello WebDAV") == true)

        val updated = note.copy(content = "Hello WebDAV updated")
        val updatedMapping = backend.updateNote(updated, mapping)
        println("updatedMapping: $updatedMapping")
        val fetched2 = backend.getNote(updatedMapping)
        println("fetched2: $fetched2")
        assertTrue(fetched2?.content?.contains("updated") == true)

        val deleted = backend.deleteNote(updatedMapping)
        println("deleted: $deleted")
        assertTrue(deleted)

        val all2 = backend.getAll()
        println("getAll after delete: ${all2?.size}")
        assertTrue(all2?.none { it.title == "TestWebDAV" } == true)
    }
}
