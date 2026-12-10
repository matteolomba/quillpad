package org.qosp.notes.data.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import org.qosp.notes.data.model.SyncOutboxEntry

@Dao
interface SyncOutboxDao {
    @Insert
    suspend fun insert(entry: SyncOutboxEntry): Long

    @Query("SELECT * FROM sync_outbox ORDER BY createdAt, id")
    suspend fun getAll(): List<SyncOutboxEntry>

    @Query("DELETE FROM sync_outbox WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM sync_outbox WHERE entityType = :type AND entityUid = :uid")
    suspend fun deleteFor(type: String, uid: String)
}
