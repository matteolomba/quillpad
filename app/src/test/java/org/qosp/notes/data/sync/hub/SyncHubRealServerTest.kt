package org.qosp.notes.data.sync.hub

import kotlinx.coroutines.runBlocking
import org.junit.Assume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.qosp.notes.data.model.Attachment
import org.qosp.notes.data.model.IdMapping
import org.qosp.notes.data.model.Note
import org.qosp.notes.data.sync.core.AvailabilityStatus
import org.qosp.notes.preferences.CloudService

/**
 * Live check against a real sync-hub server. Skipped unless HUB_URL and
 * HUB_TOKEN are set in the environment, e.g.:
 *   HUB_URL=http://127.0.0.1:8321 HUB_TOKEN=sh_... ./gradlew :app:testDebugUnitTest --tests "*SyncHubRealServerTest*"
 */
class SyncHubRealServerTest {

    private fun backend(baseUrl: String, token: String) = SyncHubBackend(
        context = null,
        config = SyncHubConfig(baseUrl = baseUrl, token = token),
        notebookDao = null,
        attachmentBytes = { att -> if (att.fileName == "photo.jpg") "fake-image-bytes".toByteArray() else null },
    )

    @Test
    fun crudAgainstRealServer() = runBlocking {
        val url = System.getenv("HUB_URL")
        val token = System.getenv("HUB_TOKEN")
        Assume.assumeTrue(!url.isNullOrBlank() && !token.isNullOrBlank())

        val backend = backend(url!!, token!!)
        assertTrue(backend.isAvailable() is AvailabilityStatus.Available)

        val uid = "live-${System.currentTimeMillis()}"
        val note = Note(
            id = 11L,
            uid = uid,
            syncId = "cafe0002",
            title = "real server note",
            content = "hello real hub",
            creationDate = 100L,
            modifiedDate = 200L,
            attachments = listOf(
                Attachment(type = Attachment.Type.IMAGE, path = "/local/photo.jpg", fileName = "photo.jpg")
            ),
        )

        val created = backend.createNote(note)
        assertEquals(uid, created.idStr)

        val secondDevice = backend(url, token)
        val pulled = secondDevice.getAll()
        assertTrue(pulled!!.any { it.idStr == uid && it.title == "real server note" })

        val mapping = IdMapping(
            localNoteId = 11L,
            remoteNoteId = uid.hashCode().toLong(),
            provider = CloudService.SYNC_HUB,
            extras = created.extra,
            isDeletedLocally = false,
            storageUri = uid,
        )
        assertTrue(secondDevice.deleteNote(mapping))
    }
}
