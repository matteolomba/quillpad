package org.qosp.notes.data.sync.core

import android.util.Log
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableStateFlow as StateFlowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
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
import org.qosp.notes.data.sync.core.RemoteOperation.Update
import org.qosp.notes.di.SyncScope
import org.qosp.notes.preferences.CloudService
import org.qosp.notes.ui.utils.Toaster

/**
 * Regressione lifecycle: una nota senza mappatura riceveva `Update`, la
 * `?.let` non eseguiva nulla e la funzione tornava `true` → nessun retry,
 * nessuna scrittura remota, ma stato "sincronizzato". Dopo chiusura e
 * riapertura dell'app la nota restava indietro per sempre.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ProcessRemoteActionsTest {

    private val dispatcher = StandardTestDispatcher()
    private lateinit var scope: SyncScope
    private lateinit var backendProvider: BackendProvider
    private lateinit var idMappingDao: IdMappingDao
    private lateinit var noteDao: NoteDao
    private lateinit var toaster: Toaster
    private lateinit var tracker: SyncStatusTracker
    private lateinit var backend: ISyncBackend
    private lateinit var sut: ProcessRemoteActions

    @Before
    fun setup() {
        Dispatchers.setMain(dispatcher)
        mockkStatic(Log::class)
        every { Log.d(any<String>(), any<String>()) } returns 0
        every { Log.w(any<String>(), any<String>()) } returns 0
        every { Log.e(any<String>(), any<String>()) } returns 0
        every { Log.e(any<String>(), any<String>(), any<Throwable>()) } returns 0

        scope = SyncScope(CoroutineScope(dispatcher))
        idMappingDao = mockk(relaxed = true)
        noteDao = mockk(relaxed = true)
        toaster = mockk(relaxed = true)
        tracker = SyncStatusTracker()
        backend = mockk(relaxed = true)
        backendProvider = mockk(relaxed = true)

        every { backendProvider.isSyncing } returns true
        every { backendProvider.isPaused } returns false
        every { backendProvider.syncProvider } returns StateFlowOf<ISyncBackend?>(backend)
        every { backend.type } returns CloudService.WEBDAV
        coEvery { backend.isAvailable() } returns AvailabilityStatus.Available

        sut = ProcessRemoteActions(scope, backendProvider, idMappingDao, noteDao, toaster, tracker)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun `update without a mapping creates the note instead of silently succeeding`() =
        runTest(dispatcher) {
            coEvery { idMappingDao.getByLocalIdAndProvider(5L, CloudService.WEBDAV) } returns null
            val created = SyncNote(
                id = 0L, idStr = "https://nas/Untitled-5.md", content = "ciao",
                title = "", lastModified = 100L, extra = "e",
            )
            coEvery { backend.createNote(any()) } returns created

            sut(5L, Update(Note(id = 5L, title = "", content = "ciao", modifiedDate = 100L)))
            advanceUntilIdle()

            coVerify { backend.createNote(any()) }
            coVerify { idMappingDao.insert(any()) }
        }

    @Test
    fun `update with a mapping pushes through the existing mapping`() = runTest(dispatcher) {
        val mapping = IdMapping(
            localNoteId = 6L, remoteNoteId = null, provider = CloudService.WEBDAV,
            extras = "e", isDeletedLocally = false, storageUri = "https://nas/a.md",
        )
        coEvery { idMappingDao.getByLocalIdAndProvider(6L, CloudService.WEBDAV) } returns mapping
        coEvery { backend.updateNote(any(), any()) } returns mapping

        sut(6L, Update(Note(id = 6L, title = "A", content = "b", modifiedDate = 100L)))
        advanceUntilIdle()

        coVerify { backend.updateNote(any(), mapping) }
        coVerify(exactly = 0) { backend.createNote(any()) }
    }

    @Test
    fun `nothing is pushed while syncing is off`() = runTest(dispatcher) {
        every { backendProvider.isSyncing } returns false
        sut(7L, Update(Note(id = 7L, title = "A", content = "b")))
        advanceUntilIdle()
        coVerify(exactly = 0) { backend.createNote(any()) }
        coVerify(exactly = 0) { backend.updateNote(any(), any()) }
    }

    @Test
    fun `paused mid flight stops the push and leaves no success state`() = runTest(dispatcher) {
        coEvery { idMappingDao.getByLocalIdAndProvider(8L, CloudService.WEBDAV) } returns null
        every { backendProvider.isPaused } returns true

        sut(8L, Update(Note(id = 8L, title = "", content = "x")))
        advanceUntilIdle()

        coVerify(exactly = 0) { backend.createNote(any()) }
        assertEquals(0, tracker.notes.value.size)
    }
}
