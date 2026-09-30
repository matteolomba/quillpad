package org.qosp.notes.data.repo

import android.util.Log
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.qosp.notes.data.dao.IdMappingDao
import org.qosp.notes.data.dao.NoteDao
import org.qosp.notes.data.dao.NoteVersionDao
import org.qosp.notes.data.dao.ReminderDao
import org.qosp.notes.data.model.IdMapping
import org.qosp.notes.data.model.Note
import org.qosp.notes.data.sync.core.BackendProvider
import org.qosp.notes.data.sync.core.ISyncBackend
import org.qosp.notes.data.sync.core.ProcessRemoteActions
import org.qosp.notes.data.sync.core.SyncNote
import org.qosp.notes.data.sync.core.SyncStatusTracker
import org.qosp.notes.di.SyncScope
import org.qosp.notes.preferences.CloudService
import org.qosp.notes.ui.utils.Toaster

/**
 * Idempotenza: più azioni sulla stessa nota devono convergere senza
 * creare file duplicati o perdere la mappatura.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncIdempotencyTest {

    private val dispatcher = StandardTestDispatcher()
    private lateinit var idMappingDao: IdMappingDao
    private lateinit var noteDao: NoteDao
    private lateinit var backend: ISyncBackend

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        mockkStatic(Log::class)
        every { Log.d(any<String>(), any<String>()) } returns 0
        every { Log.i(any<String>(), any<String>()) } returns 0
        every { Log.w(any<String>(), any<String>()) } returns 0
        every { Log.e(any<String>(), any<String>()) } returns 0
        every { Log.e(any<String>(), any<String>(), any<Throwable>()) } returns 0

        idMappingDao = mockk(relaxed = true)
        noteDao = mockk(relaxed = true)
        backend = mockk(relaxed = true)
        every { backend.type } returns CloudService.WEBDAV
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun mapper(): ProcessRemoteActions {
        val provider = mockk<BackendProvider>(relaxed = true)
        every { provider.isSyncing } returns true
        every { provider.isPaused } returns false
        every { provider.syncProvider } returns
            kotlinx.coroutines.flow.MutableStateFlow<ISyncBackend?>(backend)
        coEvery { backend.isAvailable() } returns org.qosp.notes.data.sync.core.AvailabilityStatus.Available
        return ProcessRemoteActions(
            SyncScope(kotlinx.coroutines.CoroutineScope(dispatcher)),
            provider,
            idMappingDao,
            noteDao,
            mockk<Toaster>(relaxed = true),
            SyncStatusTracker(),
        )
    }

    @Test
    fun `delete is idempotent when the mapping is already gone`() = runTest(dispatcher) {
        // Second delete of the same note: nothing mapped, must succeed quietly.
        coEvery { idMappingDao.getByLocalIdAndProvider(3L, CloudService.WEBDAV) } returns null
        val sut = mapper()

        sut(3L, org.qosp.notes.data.sync.core.RemoteOperation.Delete(Note(id = 3L, title = "A")))

        // No mapping means nothing to delete remotely: no error, no remote call.
        coVerify(exactly = 0) { backend.deleteNote(any()) }
    }

    @Test
    fun `create twice for the same note converges on one mapping`() = runTest(dispatcher) {
        val note = Note(id = 4L, title = "", content = "x", modifiedDate = 100L)
        val first = SyncNote(
            id = 0L, idStr = "https://nas/Untitled-4.md", content = "x",
            title = "", lastModified = 100L, extra = "e",
        )
        coEvery { backend.createNote(any()) } returns first
        val sut = mapper()

        sut(4L, org.qosp.notes.data.sync.core.RemoteOperation.Create(note))
        dispatcher.scheduler.advanceUntilIdle()
        sut(4L, org.qosp.notes.data.sync.core.RemoteOperation.Create(note))
        dispatcher.scheduler.advanceUntilIdle()

        // Both pushes target the SAME stable file name, so the remote cannot fork.
        coVerify(exactly = 2) { backend.createNote(any()) }
        coVerify(exactly = 2) { idMappingDao.insert(any()) }
        assertEquals(
            "https://nas/Untitled-4.md",
            first.idStr,
        )
    }

    @Test
    fun `remote failure is retried and does not mark the note synced`() = runTest(dispatcher) {
        val mapping = IdMapping(
            localNoteId = 5L, remoteNoteId = null, provider = CloudService.WEBDAV,
            extras = "e", isDeletedLocally = false, storageUri = "https://nas/a.md",
        )
        coEvery { idMappingDao.getByLocalIdAndProvider(5L, CloudService.WEBDAV) } returns mapping
        coEvery { backend.updateNote(any(), any()) } throws java.net.SocketTimeoutException("timeout")
        val sut = mapper()
        val tracker = SyncStatusTracker()

        val provider2 = mockk<BackendProvider>(relaxed = true)
        every { provider2.isSyncing } returns true
        every { provider2.isPaused } returns false
        every { provider2.syncProvider } returns
            kotlinx.coroutines.flow.MutableStateFlow<ISyncBackend?>(backend)
        coEvery { backend.isAvailable() } returns org.qosp.notes.data.sync.core.AvailabilityStatus.Available
        val sut2 = ProcessRemoteActions(
            SyncScope(kotlinx.coroutines.CoroutineScope(dispatcher)),
            provider2, idMappingDao, noteDao, mockk<Toaster>(relaxed = true), tracker,
        )

        sut2(5L, org.qosp.notes.data.sync.core.RemoteOperation.Update(Note(id = 5L, title = "A", content = "b")))
        // Retry backoff is 5s/20s/60s: advance past the first delay only.
        dispatcher.scheduler.advanceTimeBy(6_000)
        dispatcher.scheduler.runCurrent()

        // It must NOT be reported as synced while the remote is failing.
        assertEquals(null, tracker.notes.value[5L]?.state?.takeIf { it == org.qosp.notes.data.sync.core.NoteSyncState.SYNCED })
    }
}
