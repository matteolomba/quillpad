package org.qosp.notes.data.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/** A hub-bound mutation waiting to be pushed; survives process death. */
@Entity(tableName = "sync_outbox")
data class SyncOutboxEntry(
    val entityType: String,
    val entityUid: String,
    val operation: String,
    val createdAt: Long,
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
)
