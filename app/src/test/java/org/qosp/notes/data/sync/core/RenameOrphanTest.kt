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
 * Rinomina: la PUT sul nuovo nome va a buon fine ma il DELETE del vecchio
 * file non arriva. Senza intervento il file vecchio, che ha lo stesso
 * `quillpad-id`, veniva reimportato come nota duplicata.
 */
class RenameOrphanTest {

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
        localNoteId = localId, remoteNoteId = null, provider = CloudService.WEBDAV,
        extras = null, isDeletedLocally = false, storageUri = uri,
    )

    @Test
    fun `stale file left by a rename is deleted, not imported as a duplicate`() = runTest {
        val id = "a1b2c3d4"
        val local = Note(id = 1L, title = "Nuovo titolo", content = "corpo", modifiedDate = 200L, syncId = id)
        val mapping = mapping(1L, "https://nas/Nuovo%20titolo.md")
        coEvery { idMappingRepository.getAllByProvider(CloudService.WEBDAV) } returns listOf(mapping)

        // The new file is mapped; the old one survived with the same identity.
        val remote = listOf(
            SyncNote(
                id = 0L, idStr = "https://nas/Nuovo%20titolo.md", content = "corpo",
                title = "Nuovo titolo", lastModified = 200L, syncId = id,
            ),
            SyncNote(
                id = 0L, idStr = "https://nas/Titolo%20vecchio.md", content = "corpo",
                title = "Titolo vecchio", lastModified = 100L, syncId = id,
            ),
        )

        val result = synchronizeNotes(listOf(local), remote, CloudService.WEBDAV)

        // No duplicate local note is created...
        assertEquals(0, result.localUpdates.size)
        // ...and the stale remote file is cleaned up.
        val deletes = result.remoteUpdates.filterIsInstance<NoteAction.Delete>()
        assertEquals(1, deletes.size)
        assertEquals("https://nas/Titolo%20vecchio.md", deletes[0].remoteNote.idStr)
    }

    @Test
    fun `a genuinely new remote note is still imported`() = runTest {
        val local = Note(id = 1L, title = "Mia", content = "a", modifiedDate = 200L, syncId = "11111111")
        val mapping = mapping(1L, "https://nas/Mia.md")
        coEvery { idMappingRepository.getAllByProvider(CloudService.WEBDAV) } returns listOf(mapping)

        val remote = listOf(
            SyncNote(
                id = 0L, idStr = "https://nas/Mia.md", content = "a",
                title = "Mia", lastModified = 200L, syncId = "11111111",
            ),
            SyncNote(
                id = 0L, idStr = "https://nas/Altra.md", content = "b",
                title = "Altra", lastModified = 300L, syncId = "99999999",
            ),
        )

        val result = synchronizeNotes(listOf(local), remote, CloudService.WEBDAV)

        val creates = result.localUpdates.filterIsInstance<NoteAction.Create>()
        assertEquals(1, creates.size)
        assertEquals("Altra", creates[0].note.title)
        assertEquals("99999999", creates[0].note.syncId)
        assertTrue(result.remoteUpdates.none { it is NoteAction.Delete })
    }

    @Test
    fun `remote files without identity keep importing by their own rules`() = runTest {
        // Legacy files (no frontmatter): still imported, never treated as orphans.
        val mapping = mapping(1L, "https://nas/Mia.md")
        coEvery { idMappingRepository.getAllByProvider(CloudService.WEBDAV) } returns listOf(mapping)

        val remote = listOf(
            SyncNote(
                id = 0L, idStr = "https://nas/Mia.md", content = "a",
                title = "Mia", lastModified = 200L,
            ),
            SyncNote(
                id = 0L, idStr = "https://nas/Vecchia.md", content = "b",
                title = "Vecchia", lastModified = 100L,
            ),
        )

        val result = synchronizeNotes(
            listOf(Note(id = 1L, title = "Mia", content = "a", modifiedDate = 200L)),
            remote, CloudService.WEBDAV,
        )

        assertEquals(1, result.localUpdates.filterIsInstance<NoteAction.Create>().size)
    }
}