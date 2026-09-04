package org.qosp.notes.data.sync.core

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import java.time.Instant

enum class NoteSyncState {
    SYNCED,
    PENDING,
    ERROR,
    CONFLICT,
}

data class NoteSyncInfo(
    val state: NoteSyncState,
    val detail: String? = null,
    val atEpochSec: Long = Instant.now().epochSecond,
)

data class SyncOverview(
    val lastSyncAtEpochSec: Long? = null,
    val lastError: String? = null,
    val pendingCount: Int = 0,
    val errorCount: Int = 0,
    val conflictCount: Int = 0,
    val paused: Boolean = false,
)

/**
 * In-memory sync status hub: feeds the drawer header, the per-note editor
 * indicator and the retry queue depth. Never persisted (status, not data).
 */
class SyncStatusTracker {
    private val _overview = MutableStateFlow(SyncOverview())
    val overview: StateFlow<SyncOverview> = _overview.asStateFlow()
    private val _notes = MutableStateFlow<Map<Long, NoteSyncInfo>>(emptyMap())
    val notes: StateFlow<Map<Long, NoteSyncInfo>> = _notes.asStateFlow()

    /** Remote side of each open conflict (in-memory; re-detected on next sync if lost). */
    private val _conflicts = MutableStateFlow<Map<Long, SyncNote>>(emptyMap())
    val conflicts: StateFlow<Map<Long, SyncNote>> = _conflicts.asStateFlow()

    fun markPending(noteId: Long) = setNote(noteId, NoteSyncInfo(NoteSyncState.PENDING, null))

    fun markSynced(noteId: Long) = setNote(noteId, NoteSyncInfo(NoteSyncState.SYNCED, null))

    fun markError(noteId: Long, reason: String) =
        setNote(noteId, NoteSyncInfo(NoteSyncState.ERROR, reason.take(300)))

    fun markConflict(noteId: Long, remote: SyncNote) {
        _conflicts.update { it + (noteId to remote) }
        setNote(noteId, NoteSyncInfo(NoteSyncState.CONFLICT, null))
    }

    fun resolveConflict(noteId: Long) {
        _conflicts.update { it - noteId }
        if (_notes.value[noteId]?.state == NoteSyncState.CONFLICT) clearNote(noteId)
    }

    fun clearNote(noteId: Long) {
        _notes.update { it - noteId }
        refreshCounts()
    }

    fun setLastResult(error: String?) {
        _overview.update {
            it.copy(
                lastSyncAtEpochSec = Instant.now().epochSecond,
                lastError = error?.take(300),
            )
        }
    }

    fun setPaused(paused: Boolean) {
        _overview.update { it.copy(paused = paused) }
    }

    private fun setNote(noteId: Long, info: NoteSyncInfo) {
        _notes.update { it + (noteId to info) }
        refreshCounts()
    }
    private fun refreshCounts() {
        val values = _notes.value.values
        _overview.update {
            it.copy(
                pendingCount = values.count { v -> v.state == NoteSyncState.PENDING },
                errorCount = values.count { v -> v.state == NoteSyncState.ERROR },
                conflictCount = values.count { v -> v.state == NoteSyncState.CONFLICT },
            )
        }
    }
}
