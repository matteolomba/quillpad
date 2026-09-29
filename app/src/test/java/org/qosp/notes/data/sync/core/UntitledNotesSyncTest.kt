package org.qosp.notes.data.sync.core

import android.util.Log
import io.mockk.coEvery
import io.mockk.every
import io.mockk.impl.annotations.InjectMockKs
import io.mockk.impl.annotations.MockK
import io.mockk.junit4.MockKRule
import io.mockk.mockkStatic
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.qosp.notes.data.model.IdMapping
import org.qosp.notes.data.model.Note
import org.qosp.notes.data.repo.IdMappingRepository
import org.qosp.notes.preferences.CloudService

/**
 * Regression: two untitled notes used to share one remote file (both named
 * `Untitled.md`), so they overwrote each other and the sync ping-ponged.
 */
class UntitledNotesSyncTest {

    @get:Rule
    val mockkRule = MockKRule(this)

    @MockK
    private lateinit var idMappingRepository: IdMappingRepository

    @InjectMockKs
    private lateinit var synchronizeNotes: SynchronizeNotes

    @Before
    fun setup() {
        mockkStatic(Log::class)
        every { Log.d(any(), any()) } returns 0
    }

    private fun mapping(localId: Long, uri: String) = IdMapping(
        localNoteId = localId,
        remoteNoteId = null,
        provider = CloudService.WEBDAV,
        extras = null,
        isDeletedLocally = false,
        storageUri = uri,
    )

    @Test
    fun `two untitled notes collapsed on the same remote file get separated`() = runTest {
        // Given: legacy data where note 1 and note 2 both map to the same file.
        val sharedUri = "https://nas/notes/Untitled.md"
        val first = Note(id = 1L, title = "", content = "primo", modifiedDate = 100L)
        val second = Note(id = 2L, title = "", content = "secondo", modifiedDate = 100L)
        coEvery { idMappingRepository.getAllByProvider(CloudService.WEBDAV) } returns
            listOf(mapping(1L, sharedUri), mapping(2L, sharedUri))
        val remote = listOf(
            SyncNote(id = 0L, idStr = sharedUri, title = "", content = "primo", lastModified = 100L)
        )

        // When
        val result = synchronizeNotes(listOf(first, second), remote, CloudService.WEBDAV)

        // Then: the loser of the collision is treated as unmapped and gets a fresh file,
        // instead of both fighting over the same one.
        val creates = result.remoteUpdates.filterIsInstance<NoteAction.Create>()
        assertEquals(1, creates.size)
        assertEquals(second.id, creates[0].note.id)
        // The winner is not pushed, not pulled, and not deleted.
        assertTrue(result.localUpdates.isEmpty())
    }

    @Test
    fun `untitled note with its own file is not touched`() = runTest {
        val uri = "https://nas/notes/Untitled-2.md"
        val note = Note(id = 2L, title = "", content = "secondo", modifiedDate = 100L)
        coEvery { idMappingRepository.getAllByProvider(CloudService.WEBDAV) } returns
            listOf(mapping(2L, uri))
        val remote = listOf(
            SyncNote(id = 0L, idStr = uri, title = "", content = "secondo", lastModified = 100L)
        )

        val result = synchronizeNotes(listOf(note), remote, CloudService.WEBDAV)

        assertTrue(result.localUpdates.isEmpty())
        assertTrue(result.remoteUpdates.isEmpty())
    }

    @Test
    fun `two notes with the same non-blank title still share a file by design`() {
        // Documented limitation: the file name IS the title for titled notes, so two
        // notes titled "Spesa" still map to one file. Only blank titles get a unique
        // per-note name. The contested-mapping healing keeps that from ping-ponging.
        val a = org.qosp.notes.data.sync.SyncFileName.fileNameFor("Spesa", 10L, true)
        val b = org.qosp.notes.data.sync.SyncFileName.fileNameFor("Spesa", 11L, true)
        assertEquals(a, b)
    }
}
