package org.qosp.notes.data.model

import android.os.Parcelable
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import kotlinx.parcelize.Parcelize
import kotlinx.serialization.Serializable

@Entity(tableName = "notebooks")
@Serializable
@Parcelize
data class Notebook(
    @ColumnInfo(name = "notebookName")
    val name: String,
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0L,
    /** UUID identity for the sync-hub backend; empty until first hub sync. */
    @ColumnInfo(defaultValue = "''")
    val uid: String = "",
    @ColumnInfo(defaultValue = "0")
    val modifiedAt: Long = 0L,
    val deletedAt: Long? = null
) : Parcelable
