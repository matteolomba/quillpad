package org.qosp.notes.data.model

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import kotlinx.serialization.Serializable

/**
 * Local snapshot of a note taken BEFORE a sync overwrite or delete.
 * First line of defense against last-writer-wins data loss; the server
 * side (plain files) intentionally stays untouched — see docs/note-versioning.md.
 * Versions of permanently deleted notes are kept [RETENTION_DAYS] days, then purged.
 */
@Serializable
@Entity(
    tableName = "note_versions",
    indices = [
        Index(value = ["noteId"], name = "note_versions_note_index"),
        Index(value = ["noteId", "createdAt"], name = "note_versions_note_time_index"),
    ],
)
data class NoteVersion(
    @PrimaryKey(autoGenerate = true)
    val versionId: Long = 0L,
    val noteId: Long,
    val title: String,
    val content: String,
    val createdAt: Long,
    val isList: Boolean = false,
    /** LOCAL_UPDATE, LOCAL_DELETE — which sync path archived this snapshot. */
    val origin: String,
) {
    companion object {
        const val ORIGIN_LOCAL_UPDATE = "LOCAL_UPDATE"
        const val ORIGIN_LOCAL_DELETE = "LOCAL_DELETE"
        const val MAX_PER_NOTE = 5
        /** Deleted-note versions older than this are purged (best-effort, on sync/delete). */
        const val RETENTION_DAYS = 30L
        fun retentionCutoffSec(nowEpochSec: Long): Long =
            nowEpochSec - RETENTION_DAYS * 24 * 60 * 60
    }
}
