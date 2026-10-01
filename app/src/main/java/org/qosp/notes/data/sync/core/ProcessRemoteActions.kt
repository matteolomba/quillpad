package org.qosp.notes.data.sync.core

import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.qosp.notes.Config
import org.qosp.notes.data.dao.IdMappingDao
import org.qosp.notes.data.dao.NoteDao
import org.qosp.notes.data.model.Note
import org.qosp.notes.data.sync.core.RemoteOperation.Create
import org.qosp.notes.data.sync.core.RemoteOperation.Delete
import org.qosp.notes.data.sync.core.RemoteOperation.Update
import org.qosp.notes.data.sync.getMapping
import org.qosp.notes.data.sync.syncContentHash
import org.qosp.notes.di.SyncScope
import org.qosp.notes.ui.utils.Toaster
import java.util.concurrent.ConcurrentHashMap

class ProcessRemoteActions(
    private val syncingScope: SyncScope,
    private val backendProvider: BackendProvider,
    private val idMappingDao: IdMappingDao,
    private val noteDao: NoteDao,
    private val toaster: Toaster,
    private val statusTracker: SyncStatusTracker,
) {
    private val tag = "ProcessRemoteActions"

    // Thread-safe map to store the latest operation for each noteId
    private val operationQueue = ConcurrentHashMap<Long, RemoteOperation>()

    // Map to track pending remote operation jobs by noteId
    private val pendingJobs = ConcurrentHashMap<Long, Job>()

    // Retry attempts per noteId (reset on success or new operation)
    private val attempts = ConcurrentHashMap<Long, Int>()

    /**
     * Process a remote operation for a note.
     * Only the latest operation per noteId runs; transient network failures
     * retry with backoff ([RetryPolicy]), pause defers to the next full sync.
     */
    operator fun invoke(noteId: Long, operation: RemoteOperation) {
        if (!backendProvider.isSyncing) return // Not syncing now (paused, offline, disabled)
        statusTracker.markPending(noteId)

        // Store the operation in the queue, replacing any existing operation for this noteId
        operationQueue[noteId] = operation
        attempts.remove(noteId)

        if (pendingJobs[noteId] != null) return // If there's an existing job, let it finish.
        val job = syncingScope.launch { // Create a new job to process the operation
            var last: String = ""
            try {
                // Add debounce delay to allow for batching of rapid operations
                delay(Config.RemoteUpdateDebounceTime)

                // Paused meanwhile: the queue is in-memory and nothing re-reads it
                // (a new invoke for this note is the only other entry point), so the
                // op is dropped. The next full sync reconciles from the DB by
                // timestamp, which is the same outcome without a stuck "pending".
                if (backendProvider.isPaused) {
                    operationQueue.remove(noteId)
                    statusTracker.clearNote(noteId)
                    return@launch
                }

                // Check backend availability before processing
                val syncProvider = backendProvider.syncProvider.value
                if (syncProvider == null) {
                    // Backend gone (disabled while queued): release the pending state.
                    operationQueue.remove(noteId)
                    statusTracker.clearNote(noteId)
                    return@launch
                }
                when (val status = syncProvider.isAvailable()) {
                    is AvailabilityStatus.Available -> { /* Continue */
                    }

                    is AvailabilityStatus.Unavailable -> {
                        Log.w(tag, "Backend unavailable for remote operation: ${status.reason}")
                        toaster.showLong(status.reason)
                        // Nothing was pushed: drop the op and the pending state, the next
                        // full sync reconciles. Otherwise the note stays "pending" forever.
                        operationQueue.remove(noteId)
                        statusTracker.clearNote(noteId)
                        return@launch
                    }
                }

                // Get the latest operation for this noteId
                var latestAction = operationQueue.remove(noteId)
                while (latestAction != null) {
                    val action = latestAction
                    // Process the operation based on its type
                    when (action) {
                        is Create -> {
                            last = action.note.content.takeLast(4)
                            Log.d(tag, "insertRemoteNote: for note ID=$noteId ending ...$last")
                            backendProvider.syncProvider.value?.let { runWithRetry(noteId, action.note) { insertRemote(it, action.note) } }
                        }

                        is Update -> {
                            last = action.note.content.takeLast(4)
                            Log.d(tag, "updateRemoteNote: for note ID=$noteId ending ...$last")
                            backendProvider.syncProvider.value?.let { runWithRetry(noteId, action.note) { updateRemote(action.note, it) } }
                        }

                        is Delete -> {
                            last = action.note.content.takeLast(4)
                            Log.d(tag, "deleteRemoteNotes: for $noteId ending ...$last")
                            backendProvider.syncProvider.value?.let { runWithRetry(noteId, action.note) { deleteRemoteNotes(action.note, it) } }
                        }
                    }
                    latestAction = operationQueue.remove(noteId)
                }
            } catch (_: CancellationException) {
                // Job was canceled, which is expected when a newer operation comes in
            } catch (e: Exception) {
                Log.e(tag, "processRemoteOperation: Error processing operation: ${e.message}", e)
            } finally {
                // Remove the job from the maps when done
                pendingJobs.remove(noteId)
                Log.d(tag, "Completed ...$last")
            }
        }
        // Store the job in the map
        pendingJobs[noteId] = job
    }

    /**
     * Run [block] with backoff retries on transient failures.
     * Returns after success, permanent failure, pause, or exhausted attempts.
     */
    private suspend fun runWithRetry(noteId: Long, note: Note, block: suspend () -> Boolean) {
        var attempt = attempts[noteId] ?: 0
        while (true) {
            // Paused meanwhile: drop this attempt; the next full sync reconciles by timestamp.
            if (backendProvider.isPaused) return
            val ok: Boolean
            try {
                ok = block()
            } catch (e: Exception) {
                if (attempt >= RetryPolicy.MAX_ATTEMPTS || !RetryPolicy.isRetryable(e)) {
                    failPermanently(noteId, note, e)
                    return
                }
                attempt++
                attempts[noteId] = attempt
                Log.w(tag, "runWithRetry: note $noteId attempt $attempt failed (${e.message}), retrying")
                delay(RetryPolicy.delayFor(attempt))
                continue
            }
            if (ok) {
                attempts.remove(noteId)
                statusTracker.markSynced(note.id)
                return
            }
            // Boolean-false means transient failure without exception (backend returned false/null path).
            if (attempt >= RetryPolicy.MAX_ATTEMPTS) {
                failPermanently(noteId, note, null)
                return
            }
            attempt++
            attempts[noteId] = attempt
            Log.w(tag, "runWithRetry: note $noteId attempt $attempt failed, retrying")
            delay(RetryPolicy.delayFor(attempt))
        }
    }

    private fun failPermanently(noteId: Long, note: Note, e: Exception?) {
        attempts.remove(noteId)
        val collision = e as? RemoteNameCollisionException
        val reason = when {
            collision != null ->
                "Another note already uses \"${collision.fileName}\" remotely — rename this note to sync it."
            else -> e?.message ?: "Sync failed"
        }
        statusTracker.markError(note.id, reason)
        Log.e(tag, "processRemoteOperation: note $noteId failed permanently: $reason", e)
        toaster.showShort(reason)
    }

    private suspend fun deleteRemoteNotes(note: Note, syncProvider: ISyncBackend): Boolean = try {
        idMappingDao.getByLocalIdAndProvider(note.id, syncProvider.type)?.let { mapping ->
            if (!syncProvider.deleteNote(mapping = mapping)) return false
            idMappingDao.deleteByLocalId(note.id)
        }
        statusTracker.clearNote(note.id)
        true
    } catch (e: Exception) {
        Log.e(tag, "processRemoteOperation: Failed to delete notes: ${e.message}", e)
        throw e
    }

    private suspend fun insertRemote(syncProvider: ISyncBackend, note: Note): Boolean = try {
        val created = syncProvider.createNote(note)
        idMappingDao.insert(created.getMapping(note.id, syncProvider.type))
        noteDao.updateLastModified(note.id, created.lastModified)
        idMappingDao.updateSyncState(note.id, syncProvider.type, note.syncContentHash(), created.lastModified)
        true
    } catch (e: Exception) {
        Log.e(tag, "processRemoteOperation: Failed to create note ID=${note.id}: ${e.message}", e)
        throw e
    }
    /**
     * Push a local edit. A note with no mapping is not an error: it means the
     * mapping was lost (app killed mid-push, or the note was created while the
     * backend was down), so we create it instead of reporting a silent success
     * that would strand the note locally forever.
     */
    private suspend fun updateRemote(note: Note, syncProvider: ISyncBackend): Boolean {
        val mapping = idMappingDao.getByLocalIdAndProvider(note.id, syncProvider.type)
        if (mapping == null) {
            Log.i(tag, "updateRemote: no mapping for note ${note.id}, creating it")
            return insertRemote(syncProvider, note)
        }
        return try {
            val updatedMapping = syncProvider.updateNote(note, mapping)
            idMappingDao.update(updatedMapping)
            // Converged now: remote mtime ≈ now, local payload is what we just pushed.
            idMappingDao.updateSyncState(
                note.id,
                syncProvider.type,
                note.syncContentHash(),
                java.time.Instant.now().epochSecond,
            )
            true
        } catch (e: Exception) {
            Log.e(tag, "processRemoteOperation: Failed to update note ID=${note.id}: ${e.message}", e)
            throw e
        }
    }
}
