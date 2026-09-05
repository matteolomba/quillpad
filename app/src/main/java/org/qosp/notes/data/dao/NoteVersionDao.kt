package org.qosp.notes.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import org.qosp.notes.data.model.NoteVersion

@Dao
interface NoteVersionDao {
    @Insert
    suspend fun insert(version: NoteVersion): Long

    @Query("SELECT COUNT(versionId) FROM note_versions WHERE noteId = :noteId")
    suspend fun countByNote(noteId: Long): Int

    @Query("SELECT * FROM note_versions WHERE noteId = :noteId ORDER BY createdAt DESC LIMIT :limit")
    suspend fun listByNote(noteId: Long, limit: Int): List<NoteVersion>

    /**
     * Keep only the newest [keep] snapshots per note. Runs after every insert.
     */
    @Query(
        """DELETE FROM note_versions WHERE noteId = :noteId AND versionId NOT IN (
            SELECT versionId FROM note_versions WHERE noteId = :noteId
            ORDER BY createdAt DESC, versionId DESC LIMIT :keep
        )"""
    )
    suspend fun prune(noteId: Long, keep: Int)

    @Query("DELETE FROM note_versions WHERE noteId IN (:ids)")
    suspend fun deleteByNoteId(vararg ids: Long)

    /** Drop snapshots older than the retention cutoff (any note, deleted or not). */
    @Query("DELETE FROM note_versions WHERE createdAt < :cutoffEpochSec")
    suspend fun purgeOlderThan(cutoffEpochSec: Long)
}
