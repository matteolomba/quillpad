package org.qosp.notes.ui.editor

import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.qosp.notes.data.model.Note

/**
 * Serialises read-modify-write on the note being edited.
 *
 * Every keystroke used to launch its own coroutine reading the last value from
 * the DB flow and writing back the whole row. Two keystrokes could read the same
 * snapshot, so the slower write overwrote the faster one and characters were
 * lost. Writes now run one at a time against the last value this object produced.
 *
 * External changes (a sync pull) are adopted only for another note id: adopting
 * the same note mid-edit would clobber what the user is typing.
 */
class NoteEditSerializer(private val write: suspend (Note) -> Unit) {
    private val mutex = Mutex()
    private var latest: Note? = null

    /** Seed/refresh from the database flow. Never replaces an in-progress edit of the same note. */
    suspend fun adopt(note: Note) = mutex.withLock {
        if (latest?.id != note.id) latest = note
    }

    /** Apply [transform] to the latest value and persist it, one writer at a time. */
    suspend fun update(transform: (Note) -> Note) = mutex.withLock {
        val current = latest ?: return@withLock
        val next = transform(current)
        latest = next
        write(next)
    }

    /** Test seam: what the next update will start from. */
    suspend fun current(): Note? = mutex.withLock { latest }
}