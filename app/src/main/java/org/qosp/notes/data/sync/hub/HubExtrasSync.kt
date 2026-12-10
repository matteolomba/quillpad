package org.qosp.notes.data.sync.hub

import android.content.Context
import android.util.Log
import kotlinx.coroutines.flow.first
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import org.qosp.notes.data.dao.NoteDao
import org.qosp.notes.data.dao.NoteTagDao
import org.qosp.notes.data.dao.NotebookDao
import org.qosp.notes.data.dao.ReminderDao
import org.qosp.notes.data.dao.SyncOutboxDao
import org.qosp.notes.data.dao.TagDao
import org.qosp.notes.data.model.Attachment
import org.qosp.notes.data.model.NoteTagJoin
import org.qosp.notes.data.model.Notebook
import org.qosp.notes.data.model.Reminder
import org.qosp.notes.data.model.Tag
import org.qosp.notes.data.sync.core.SyncSettingsIo
import org.qosp.notes.preferences.BackgroundSync
import org.qosp.notes.preferences.CloudService
import org.qosp.notes.preferences.NewNotesSyncable
import org.qosp.notes.preferences.PreferenceRepository
import org.qosp.notes.preferences.SyncMode
import org.qosp.notes.preferences.SyncPaused
import org.qosp.notes.preferences.TrustSelfSignedCertificate
import org.qosp.notes.preferences.WebDavTrustMode
import java.io.File
import java.time.Instant
import java.util.UUID

/**
 * Second half of the hub sync: everything that is not a note document.
 * Pulls notebooks, tags, reminders, note-tag links, attachments and settings
 * from the delta feed, then pushes the local state of those entities.
 * Change detection is by payload hash, so UI paths that never touched the
 * hub fields still sync correctly the first time.
 *
 * Known limit: hard-deleted local notebooks/tags/reminders leave no row to
 * read a tombstone from, so their deletion is not propagated (notes use the
 * engine's delete path instead).
 */
class HubExtrasSync(
    context: Context,
    private val noteDao: NoteDao,
    private val notebookDao: NotebookDao,
    private val tagDao: TagDao,
    private val noteTagDao: NoteTagDao,
    private val reminderDao: ReminderDao,
    private val syncOutboxDao: SyncOutboxDao,
    private val preferenceRepository: PreferenceRepository,
    private val backend: SyncHubBackend,
) {
    private val http = backend.httpClient
    private val prefs = context.getSharedPreferences(STATE_PREFS, Context.MODE_PRIVATE)
    private val hubDir: File = File(context.filesDir, "hub_blobs").apply { mkdirs() }

    suspend fun ensureUids() {
        val now = Instant.now().epochSecond
        for (entity in noteDao.getAllEntities()) {
            if (entity.uid.isBlank()) {
                noteDao.update(entity.copy(uid = UUID.randomUUID().toString()))
            }
        }
        for (reminder in reminderDao.getAll().first()) {
            if (reminder.uid.isBlank()) {
                reminderDao.update(
                    reminder.copy(
                        uid = UUID.randomUUID().toString(),
                        modifiedAt = if (reminder.modifiedAt == 0L) now else reminder.modifiedAt,
                    )
                )
            }
        }
        for (tag in tagDao.getAll().first()) {
            if (tag.uid.isBlank()) {
                tagDao.update(tag.copy(uid = UUID.randomUUID().toString(), modifiedAt = now))
            }
        }
        for (notebook in notebookDao.getAll().first()) {
            if (notebook.uid.isBlank()) {
                notebookDao.update(notebook.copy(uid = UUID.randomUUID().toString(), modifiedAt = now))
            }
        }
    }

    suspend fun sync() {
        ensureUids()
        pullType(TYPE_NOTE) { doc -> applyNoteSideEffects(doc) }
        pullType(TYPE_NOTEBOOK) { doc -> applyNotebook(doc) }
        pullType(TYPE_TAG) { doc -> applyTag(doc) }
        pullType(TYPE_REMINDER) { doc -> applyReminder(doc) }
        pullType(TYPE_NOTE_TAG) { doc -> applyNoteTag(doc) }
        pullSettings()
        pushNotebooks()
        pushTags()
        pushReminders()
        pushNoteTags()
        pushSettings()
        drainOutbox()
    }

    // ----- pull -----

    private suspend fun pullType(type: String, apply: suspend (HubDocument) -> Unit) {
        val cursorKey = "cursor_$type"
        var cursor = prefs.getLong(cursorKey, 0L)
        try {
            while (true) {
                val body = http.get("/v1/quillpad/changes?since=$cursor&limit=200")
                val items = HubPayloadCodec.decodeDocumentList(body).filter { it.type == type }
                if (items.isEmpty()) break
                for (doc in items) {
                    apply(doc)
                    prefs.edit().putLong("rev_${doc.type}_${doc.id}", doc.revision.toLong()).apply()
                    cursor = doc.seq.coerceAtLeast(cursor)
                }
                prefs.edit().putLong(cursorKey, cursor).apply()
                if (items.size < 200) break
            }
        } catch (e: HubHttpException) {
            if (e.status != 410) throw e
            Log.w(TAG, "cursor expired for $type, falling back to snapshot")
            val snapshot = HubPayloadCodec.decodeDocumentList(http.get("/v1/quillpad/snapshot"))
                .filter { it.type == type && it.deletedAt == null }
            for (doc in snapshot) {
                apply(doc)
                prefs.edit().putLong("rev_${doc.type}_${doc.id}", doc.revision.toLong()).apply()
                cursor = doc.seq.coerceAtLeast(cursor)
            }
            prefs.edit().putLong(cursorKey, cursor).apply()
        }
    }

    private suspend fun applyNotebook(doc: HubDocument) {
        val payload = doc.payload ?: return
        val local = notebookDao.getByUid(doc.id)
        if (doc.deletedAt != null) {
            if (local != null) notebookDao.delete(local)
            return
        }
        val name = payload["name"]?.jsonPrimitive?.content ?: return
        val modifiedAt = payload["modifiedAt"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
        if (local == null) {
            notebookDao.insert(Notebook(name = name, uid = doc.id, modifiedAt = modifiedAt))
        } else if (local.name != name || local.modifiedAt != modifiedAt) {
            notebookDao.update(local.copy(name = name, modifiedAt = modifiedAt))
        }
    }

    private suspend fun applyTag(doc: HubDocument) {
        val payload = doc.payload ?: return
        val local = tagDao.getByUid(doc.id)
        if (doc.deletedAt != null) {
            if (local != null) tagDao.delete(local)
            return
        }
        val name = payload["name"]?.jsonPrimitive?.content ?: return
        val modifiedAt = payload["modifiedAt"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
        if (local == null) {
            tagDao.insert(Tag(name = name, uid = doc.id, modifiedAt = modifiedAt))
        } else if (local.name != name || local.modifiedAt != modifiedAt) {
            tagDao.update(local.copy(name = name, modifiedAt = modifiedAt))
        }
    }

    private suspend fun applyReminder(doc: HubDocument) {
        val payload = doc.payload ?: return
        val local = reminderDao.getByUid(doc.id)
        if (doc.deletedAt != null) {
            if (local != null) reminderDao.deleteById(local.id)
            return
        }
        val noteUid = payload["noteUid"]?.jsonPrimitive?.content ?: return
        val note = noteDao.getEntityByUid(noteUid) ?: return // note arrives via the engine first
        val name = payload["name"]?.jsonPrimitive?.content.orEmpty()
        val date = payload["date"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
        val modifiedAt = payload["modifiedAt"]?.jsonPrimitive?.content?.toLongOrNull() ?: 0L
        if (local == null) {
            reminderDao.insert(
                Reminder(name = name, noteId = note.id, date = date, uid = doc.id, modifiedAt = modifiedAt)
            )
        } else if (local.name != name || local.date != date || local.noteId != note.id) {
            reminderDao.update(
                local.copy(name = name, date = date, noteId = note.id, modifiedAt = modifiedAt)
            )
        }
    }

    private suspend fun applyNoteTag(doc: HubDocument) {
        val payload = doc.payload ?: return
        val noteUid = payload["noteUid"]?.jsonPrimitive?.content ?: return
        val tagUid = payload["tagUid"]?.jsonPrimitive?.content ?: return
        val note = noteDao.getEntityByUid(noteUid) ?: return
        val tag = tagDao.getByUid(tagUid) ?: return
        if (doc.deletedAt != null) {
            noteTagDao.delete(NoteTagJoin(tagId = tag.id, noteId = note.id))
        } else {
            noteTagDao.insert(NoteTagJoin(tagId = tag.id, noteId = note.id))
        }
    }

    private suspend fun applyNoteSideEffects(doc: HubDocument) {
        if (doc.deletedAt != null) return
        val payload = runCatching { backend.decodePayload(doc) }.getOrNull() ?: return
        val entity = noteDao.getEntityByUid(payload.uid) ?: return

        var changed = false
        var notebookId = entity.notebookId
        val notebookUid = payload.notebookUid
        if (!notebookUid.isNullOrBlank()) {
            val notebook = notebookDao.getByUid(notebookUid)
            if (notebook != null && notebook.id != notebookId) {
                notebookId = notebook.id
                changed = true
            }
        }

        val attachments = entity.attachments.map { local ->
            val remote = payload.attachments.firstOrNull { it.fileName == local.fileName }
                ?: return@map local
            val file = File(hubDir, remote.sha256)
            if (!file.isFile) {
                val bytes = runCatching { http.getBytes("/v1/quillpad/blobs/${remote.sha256}") }
                    .getOrNull() ?: return@map local
                if (sha256Hex(bytes) != remote.sha256) return@map local
                file.writeBytes(bytes)
            }
            if (local.path == file.absolutePath) local else {
                changed = true
                local.copy(path = file.absolutePath)
            }
        }

        if (changed) {
            noteDao.update(entity.copy(notebookId = notebookId, attachments = attachments))
        }
    }

    private suspend fun pullSettings() {
        val doc = try {
            backend.decodeDocument(http.get("/v1/quillpad/entities/settings/default"))
        } catch (e: HubHttpException) {
            if (e.status == 404) return else throw e
        }
        if (doc.deletedAt != null) return
        val settingsJson = doc.payload?.get("settingsJson")?.jsonPrimitive?.content ?: return
        val hash = sha256Hex(settingsJson.toByteArray())
        if (prefs.getString("hash_settings_default", null) == hash) return
        val data = runCatching { SyncSettingsIo.parse(settingsJson) }.getOrNull() ?: return
        preferenceRepository.putEncryptedStrings(
            *data.strings.map { (k, v) -> k to v }.toTypedArray()
        )
        for ((key, value) in data.enums) applyImportedEnum(key, value)
        prefs.edit()
            .putString("hash_settings_default", hash)
            .putLong("rev_settings_default", doc.revision.toLong())
            .apply()
    }

    private suspend fun applyImportedEnum(key: String, value: String) {
        try {
            when (key) {
                "cloud_service" -> preferenceRepository.set(CloudService.valueOf(value))
                "sync_mode" -> preferenceRepository.set(SyncMode.valueOf(value))
                "background_sync" -> preferenceRepository.set(BackgroundSync.valueOf(value))
                "sync_paused" -> preferenceRepository.set(SyncPaused.valueOf(value))
                "new_notes_syncable" -> preferenceRepository.set(NewNotesSyncable.valueOf(value))
                "webdav_trust_mode" -> preferenceRepository.set(WebDavTrustMode.valueOf(value))
                "trust_self_signed_certificate" ->
                    preferenceRepository.set(TrustSelfSignedCertificate.valueOf(value))
            }
        } catch (_: IllegalArgumentException) {
            // Unknown enum name from a newer client: keep the local value.
        }
    }

    // ----- push -----

    private suspend fun pushNotebooks() {
        for (notebook in notebookDao.getAll().first()) {
            if (notebook.uid.isBlank() || notebook.deletedAt != null) continue
            val payload = buildJsonObject {
                put("uid", notebook.uid)
                put("name", notebook.name)
                put("modifiedAt", notebook.modifiedAt)
                put("deletedAt", notebook.deletedAt)
            }
            pushIfChanged(TYPE_NOTEBOOK, notebook.uid, payload)
        }
    }

    private suspend fun pushTags() {
        for (tag in tagDao.getAll().first()) {
            if (tag.uid.isBlank() || tag.deletedAt != null) continue
            val payload = buildJsonObject {
                put("uid", tag.uid)
                put("name", tag.name)
                put("modifiedAt", tag.modifiedAt)
                put("deletedAt", tag.deletedAt)
            }
            pushIfChanged(TYPE_TAG, tag.uid, payload)
        }
    }

    private suspend fun pushReminders() {
        val notesById = noteDao.getAllEntities().associateBy { it.id }
        for (reminder in reminderDao.getAll().first()) {
            if (reminder.uid.isBlank() || reminder.deletedAt != null) continue
            val noteUid = notesById[reminder.noteId]?.uid?.takeIf { it.isNotBlank() } ?: continue
            val payload = buildJsonObject {
                put("uid", reminder.uid)
                put("noteUid", noteUid)
                put("name", reminder.name)
                put("date", reminder.date)
                put("modifiedAt", reminder.modifiedAt)
                put("deletedAt", reminder.deletedAt)
            }
            pushIfChanged(TYPE_REMINDER, reminder.uid, payload)
        }
    }

    private suspend fun pushNoteTags() {
        val notesById = noteDao.getAllEntities().associateBy { it.id }
        val tagsById = tagDao.getAll().first().associateBy { it.id }
        for (join in noteTagDao.getAllNoteTagRelations().first()) {
            val noteUid = notesById[join.noteId]?.uid?.takeIf { it.isNotBlank() } ?: continue
            val tagUid = tagsById[join.tagId]?.uid?.takeIf { it.isNotBlank() } ?: continue
            val payload = buildJsonObject {
                put("noteUid", noteUid)
                put("tagUid", tagUid)
            }
            pushIfChanged(TYPE_NOTE_TAG, "$noteUid:$tagUid", payload)
        }
    }

    private suspend fun pushSettings() {
        val strings = SyncSettingsIo.exportableStringKeys.associateWith { key ->
            preferenceRepository.getEncryptedString(key).first()
        }
        val allPrefs = preferenceRepository.getAll().first()
        val enums = mapOf(
            "cloud_service" to allPrefs.cloudService.name,
            "sync_mode" to allPrefs.syncMode.name,
            "background_sync" to allPrefs.backgroundSync.name,
            "sync_paused" to allPrefs.syncPaused.name,
            "new_notes_syncable" to allPrefs.newNotesSyncable.name,
            "webdav_trust_mode" to allPrefs.webDavTrustMode.name,
            "trust_self_signed_certificate" to allPrefs.trustSelfSignedCertificate.name,
        )
        val exported = SyncSettingsIo.export(strings, enums)
        val payload = buildJsonObject { put("settingsJson", exported) }
        pushIfChanged(TYPE_SETTINGS, "default", payload)
    }

    private suspend fun pushIfChanged(type: String, id: String, payload: JsonObject) {
        val canonical = HubPayloadCodec.json.encodeToString(payload)
        val hash = sha256Hex(canonical.toByteArray())
        if (prefs.getString("hash_${type}_$id", null) == hash) return
        putDocumentForce(type, id, payload)
        prefs.edit().putString("hash_${type}_$id", hash).apply()
    }

    private suspend fun putDocumentForce(type: String, id: String, payload: JsonObject): HubDocument {
        fun body(revision: Int) = buildJsonObject {
            put("schemaVersion", 1)
            put("baseRevision", revision)
            put("payload", payload)
        }.toString()

        val knownRevision = prefs.getLong("rev_${type}_$id", 0L).toInt()
        val doc = try {
            backend.decodeDocument(
                http.putJson("/v1/quillpad/entities/$type/$id", body(knownRevision), UUID.randomUUID().toString())
            )
        } catch (e: HubConflictException) {
            val fresh = backend.decodeDocument(http.get("/v1/quillpad/entities/$type/$id")).revision
            backend.decodeDocument(
                http.putJson("/v1/quillpad/entities/$type/$id", body(fresh), UUID.randomUUID().toString())
            )
        }
        prefs.edit().putLong("rev_${type}_$id", doc.revision.toLong()).apply()
        return doc
    }

    // ----- outbox -----

    private suspend fun drainOutbox() {
        for (row in syncOutboxDao.getAll()) {
            try {
                if (row.entityType == TYPE_NOTE) {
                    val entity = noteDao.getEntityByUid(row.entityUid)
                    if (entity != null && !entity.isDeleted) {
                        backend.pushNoteDocument(entity.toDomainNote())
                    }
                }
                syncOutboxDao.deleteById(row.id)
            } catch (e: Exception) {
                Log.w(TAG, "outbox row ${row.id} will retry next sync", e)
            }
        }
    }

    private fun org.qosp.notes.data.model.NoteEntity.toDomainNote() = org.qosp.notes.data.model.Note(
        id = id,
        uid = uid,
        syncId = syncId,
        title = title,
        content = content,
        isList = isList,
        taskList = taskList,
        isArchived = isArchived,
        isDeleted = isDeleted,
        isPinned = isPinned,
        isHidden = isHidden,
        isMarkdownEnabled = isMarkdownEnabled,
        isLocalOnly = isLocalOnly,
        isCompactPreview = isCompactPreview,
        screenAlwaysOn = screenAlwaysOn,
        creationDate = creationDate,
        modifiedDate = modifiedDate,
        deletionDate = deletionDate,
        attachments = attachments,
        color = color,
        notebookId = notebookId,
    )

    companion object {
        const val TYPE_NOTE = "note"
        const val TYPE_NOTEBOOK = "notebook"
        const val TYPE_TAG = "tag"
        const val TYPE_REMINDER = "reminder"
        const val TYPE_NOTE_TAG = "note_tag"
        const val TYPE_SETTINGS = "settings"
        private const val TAG = "HubExtrasSync"
        private const val STATE_PREFS = "sync_hub_state"
    }
}
