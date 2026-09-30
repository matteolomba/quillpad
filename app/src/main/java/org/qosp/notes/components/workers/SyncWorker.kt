package org.qosp.notes.components.workers

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import org.qosp.notes.data.repo.NoteRepository
import org.qosp.notes.data.sync.core.Success
import org.qosp.notes.preferences.BackgroundSync
import org.qosp.notes.preferences.PreferenceRepository
import org.qosp.notes.preferences.SyncPaused

/**
 * Full sync. The database is the durable record of what still needs pushing
 * (`notes.modifiedDate` vs `cloud_ids.lastSyncedAt`), so running this on app
 * start reconciles anything a killed in-memory push queue dropped.
 */
class SyncWorker(
    private val preferenceRepository: PreferenceRepository,
    private val noteRepository: NoteRepository,
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        // App-start syncs are user-initiated: the background-sync toggle gates the
        // periodic worker only, not the reconcile the user expects on open.
        if (!inputData.getBoolean(KEY_FOREGROUND, false)) {
            if (preferenceRepository.get<BackgroundSync>().first() == BackgroundSync.DISABLED) {
                return@withContext Result.failure()
            }
        }
        if (preferenceRepository.get<SyncPaused>().first() == SyncPaused.YES) {
            return@withContext Result.success()
        }

        when (noteRepository.syncNotes()) {
            Success -> Result.success()
            // Transient: let WorkManager back off and retry instead of dropping the sync.
            else -> Result.retry()
        }
    }

    companion object {
        const val KEY_FOREGROUND = "foreground"
        const val UNIQUE_APP_START = "SYNC_ON_APP_START"
    }
}