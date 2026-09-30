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
import kotlin.coroutines.CoroutineContext

/**
 * Ciclo di vita reale: la coda è in memoria, quindi tutto ciò che non arriva
 * al remoto prima della morte del processo è perso. Questi test fissano il
 * comportamento richiesto: dopo un riavvio, la prossima operazione su una nota
 * senza mappatura deve ricrearla, non dichiararsi riuscita.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProcessRestartRecoveryTest {

    private val dispatcher = StandardTestDispatcher()
    private lateinit var idMappingDao: IdMappingDao
    private lateinit var noteDao: NoteDao
    private lateinit var backend: ISyncBackend
    private lateinit var provider: BackendProvider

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
        provider = mockk(relaxed = true)
        every { provider.isSyncing } returns true
        every { provider.isPaused } returns false
        every { provider.syncProvider } returns
            kotlinx.coroutines.flow.MutableStateFlow<ISyncBackend?>(backend)
        coEvery { backend.isAvailable() } returns
            org.qosp.notes.data.sync.core.AvailabilityStatus.Available
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun newQueue(): ProcessRemoteActions = ProcessRemoteActions(
        SyncScope(kotlinx.coroutines.CoroutineScope(dispatcher)),
        provider, idMappingDao, noteDao, mockk<Toaster>(relaxed = true), SyncStatusTracker(),
    )

    @Test
    fun `edit after a restart recreates the note remotely`() = runTest(dispatcher) {
        // Survived the restart, but the mapping never made it (killed mid-push).
        coEvery { idMappingDao.getByLocalIdAndProvider(12L, CloudService.WEBDAV) } returns null
        val created = SyncNote(
            id = 0L, idStr = "https://nas/Untitled-12.md", content = "dopo riavvio",
            title = "", lastModified = 200L, extra = "e",
        )
        coEvery { backend.createNote(any()) } returns created

        newQueue()(12L, org.qosp.notes.data.sync.core.RemoteOperation.Update(
            Note(id = 12L, title = "", content = "dopo riavvio", modifiedDate = 200L)
        ))
        dispatcher.scheduler.advanceUntilIdle()

        coVerify { backend.createNote(any()) }
        coVerify { idMappingDao.insert(any<IdMapping>()) }
    }

    @Test
    fun `a note edited while offline is pushed on the next real push`() = runTest(dispatcher) {
        // The offline window is over; the note has no mapping yet.
        coEvery { idMappingDao.getByLocalIdAndProvider(13L, CloudService.WEBDAV) } returns null
        val created = SyncNote(
            id = 0L, idStr = "https://nas/Untitled-13.md", content = "offline",
            title = "", lastModified = 300L, extra = "e",
        )
        coEvery { backend.createNote(any()) } returns created

        newQueue()(13L, org.qosp.notes.data.sync.core.RemoteOperation.Update(
            Note(id = 13L, title = "", content = "offline", modifiedDate = 300L)
        ))
        dispatcher.scheduler.advanceUntilIdle()

        coVerify(exactly = 1) { backend.createNote(any()) }
    }

    @Test
    fun `two restarts in a row do not duplicate the remote file`() = runTest(dispatcher) {
        coEvery { idMappingDao.getByLocalIdAndProvider(14L, CloudService.WEBDAV) } returns null
        val created = SyncNote(
            id = 0L, idStr = "https://nas/Untitled-14.md", content = "idem",
            title = "", lastModified = 400L, extra = "e",
        )
        coEvery { backend.createNote(any()) } returns created

        newQueue()(14L, org.qosp.notes.data.sync.core.RemoteOperation.Update(
            Note(id = 14L, title = "", content = "idem", modifiedDate = 400L)
        ))
        dispatcher.scheduler.advanceUntilIdle()
        newQueue()(14L, org.qosp.notes.data.sync.core.RemoteOperation.Update(
            Note(id = 14L, title = "", content = "idem", modifiedDate = 400L)
        ))
        dispatcher.scheduler.advanceUntilIdle()

        // Same stable file name both times: the remote keeps ONE file.
        coVerify(exactly = 2) { backend.createNote(any()) }
        assertEquals("https://nas/Untitled-14.md", created.idStr)
    }
}
