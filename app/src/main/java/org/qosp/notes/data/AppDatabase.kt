package org.qosp.notes.data

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import org.qosp.notes.data.dao.IdMappingDao
import org.qosp.notes.data.dao.NoteDao
import org.qosp.notes.data.dao.NoteTagDao
import org.qosp.notes.data.dao.NoteVersionDao
import org.qosp.notes.data.dao.NotebookDao
import org.qosp.notes.data.dao.ReminderDao
import org.qosp.notes.data.dao.TagDao
import org.qosp.notes.data.dao.SyncOutboxDao
import org.qosp.notes.data.model.IdMapping
import org.qosp.notes.data.model.NoteEntity
import org.qosp.notes.data.model.NoteTagJoin
import org.qosp.notes.data.model.NoteVersion
import org.qosp.notes.data.model.Notebook
import org.qosp.notes.data.model.Reminder
import org.qosp.notes.data.model.Tag
import org.qosp.notes.data.model.SyncOutboxEntry

@Database(
    entities = [
        NoteEntity::class,
        NoteTagJoin::class,
        Notebook::class,
        Tag::class,
        Reminder::class,
        IdMapping::class,
        NoteVersion::class,
        SyncOutboxEntry::class,
    ],
    version = 10,
    exportSchema = true
)
@TypeConverters(DatabaseConverters::class)
abstract class AppDatabase : RoomDatabase() {

    abstract val noteDao: NoteDao
    abstract val notebookDao: NotebookDao
    abstract val noteTagDao: NoteTagDao
    abstract val tagDao: TagDao
    abstract val reminderDao: ReminderDao
    abstract val idMappingDao: IdMappingDao
    abstract val noteVersionDao: NoteVersionDao
    abstract val syncOutboxDao: SyncOutboxDao

    companion object {
        const val DB_NAME = "notes_database"

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.apply {
                    execSQL("ALTER TABLE notes ADD COLUMN isCompactPreview INTEGER NOT NULL DEFAULT (0)")
                }
            }
        }
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.apply {
                    execSQL("ALTER TABLE notes ADD COLUMN screenAlwaysOn INTEGER NOT NULL DEFAULT (0)")
                }
            }
        }
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.apply {
                    execSQL("ALTER TABLE cloud_ids ADD COLUMN storageUri TEXT")
                }
            }
        }

        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.apply {
                    execSQL("CREATE INDEX IF NOT EXISTS cloud_ids_id_index ON cloud_ids (localNoteId)")
                    execSQL("CREATE INDEX IF NOT EXISTS cloud_ids_id_provider_index ON cloud_ids (localNoteId, provider)")
                }
            }
        }

        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.apply {
                    execSQL(
                        """CREATE TABLE IF NOT EXISTS `note_versions` (
                            `versionId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                            `noteId` INTEGER NOT NULL,
                            `title` TEXT NOT NULL,
                            `content` TEXT NOT NULL,
                            `createdAt` INTEGER NOT NULL,
                            `origin` TEXT NOT NULL
                        )"""
                    )
                    execSQL("CREATE INDEX IF NOT EXISTS note_versions_note_index ON note_versions (noteId)")
                    execSQL("CREATE INDEX IF NOT EXISTS note_versions_note_time_index ON note_versions (noteId, createdAt)")
                }
            }
        }

        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.apply {
                    execSQL("ALTER TABLE cloud_ids ADD COLUMN lastSyncedHash TEXT")
                    execSQL("ALTER TABLE cloud_ids ADD COLUMN lastSyncedAt INTEGER NOT NULL DEFAULT (0)")
                }
            }
        }

        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.apply {
                    execSQL("ALTER TABLE note_versions ADD COLUMN isList INTEGER NOT NULL DEFAULT (0)")
                }
            }
        }

        /**
         * Stable per-note identity, so a note keeps its identity across renames
         * and devices. Backfilled with random bytes: every existing note gets a
         * distinct id with overwhelming probability, and a collision would only
         * trigger the (harmless) contested-mapping fallback.
         */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE notes ADD COLUMN syncId TEXT")
                db.execSQL("UPDATE notes SET syncId = lower(hex(randomblob(4))) WHERE syncId IS NULL")
            }
        }

        /**
         * sync-hub identities: a UUID-shaped random uid plus modifiedAt/deletedAt
         * on every syncable entity, and the persistent outbox table. Backfilled
         * ids are random bytes (same approach as syncId above); reminders take
         * their scheduled date as the initial modifiedAt.
         */
        val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.apply {
                    execSQL("ALTER TABLE notes ADD COLUMN uid TEXT NOT NULL DEFAULT ''")
                    execSQL("ALTER TABLE reminders ADD COLUMN uid TEXT NOT NULL DEFAULT ''")
                    execSQL("ALTER TABLE reminders ADD COLUMN modifiedAt INTEGER NOT NULL DEFAULT 0")
                    execSQL("ALTER TABLE reminders ADD COLUMN deletedAt INTEGER")
                    execSQL("ALTER TABLE tags ADD COLUMN uid TEXT NOT NULL DEFAULT ''")
                    execSQL("ALTER TABLE tags ADD COLUMN modifiedAt INTEGER NOT NULL DEFAULT 0")
                    execSQL("ALTER TABLE tags ADD COLUMN deletedAt INTEGER")
                    execSQL("ALTER TABLE notebooks ADD COLUMN uid TEXT NOT NULL DEFAULT ''")
                    execSQL("ALTER TABLE notebooks ADD COLUMN modifiedAt INTEGER NOT NULL DEFAULT 0")
                    execSQL("ALTER TABLE notebooks ADD COLUMN deletedAt INTEGER")
                    execSQL("UPDATE notes SET uid = lower(hex(randomblob(16))) WHERE uid = ''")
                    execSQL("UPDATE reminders SET uid = lower(hex(randomblob(16))), modifiedAt = date WHERE uid = ''")
                    execSQL("UPDATE tags SET uid = lower(hex(randomblob(16))) WHERE uid = ''")
                    execSQL("UPDATE notebooks SET uid = lower(hex(randomblob(16))) WHERE uid = ''")
                    execSQL(
                        """CREATE TABLE IF NOT EXISTS `sync_outbox` (
                            `entityType` TEXT NOT NULL,
                            `entityUid` TEXT NOT NULL,
                            `operation` TEXT NOT NULL,
                            `createdAt` INTEGER NOT NULL,
                            `id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL
                        )"""
                    )
                }
            }
        }
    }
}
