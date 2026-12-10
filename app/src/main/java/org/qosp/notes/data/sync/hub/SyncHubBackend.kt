package org.qosp.notes.data.sync.hub

import android.content.Context
import android.net.Uri
import android.util.Log
import kotlinx.coroutines.flow.first
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import org.qosp.notes.R
import org.qosp.notes.data.dao.NotebookDao
import org.qosp.notes.data.model.Attachment
import org.qosp.notes.data.model.IdMapping
import org.qosp.notes.data.model.Note
import org.qosp.notes.data.sync.core.AvailabilityStatus
import org.qosp.notes.data.sync.core.ISyncBackend
import org.qosp.notes.data.sync.core.SyncNote
import org.qosp.notes.preferences.CloudService
import java.io.File
import java.util.UUID

/**
 * Notes backend over the sync-hub document API. The full note travels as one
 * JSON payload (schemaVersion 1) in the document body; [SyncNote.extra]
 * carries `rev:<revision>\n<payloadJson>` so the existing engine and its
 * conflict detection keep working unchanged.
 */
class SyncHubBackend(
    val context: Context?,
    val config: SyncHubConfig,
    val httpClient: HubHttpClient = HubHttpClient(config),
    private val notebookDao: NotebookDao? = null,
    private val attachmentBytes: suspend (Attachment) -> ByteArray? = { att ->
        defaultAttachmentBytes(context, att)
    },
) : ISyncBackend {

    override val type: CloudService = CloudService.SYNC_HUB

    private var lastCheckAt = 0L
    private var lastCheckOk = false

    override suspend fun isAvailable(): AvailabilityStatus {
        val now = System.currentTimeMillis()
        if (now - lastCheckAt < AVAILABILITY_CACHE_MS) {
            return if (lastCheckOk) AvailabilityStatus.Available
            else AvailabilityStatus.Unavailable(unavailableReason())
        }
        return try {
            httpClient.get("/v1/quillpad/changes?since=0&limit=1")
            lastCheckOk = true
            AvailabilityStatus.Available
        } catch (e: HubHttpException) {
            lastCheckOk = false
            AvailabilityStatus.Unavailable(unavailableReason(e))
        } finally {
            lastCheckAt = now
        }
    }

    private fun unavailableReason(error: HubHttpException? = null): String {
        val ctx = context
        return when {
            error?.status == 401 && ctx != null ->
                ctx.getString(R.string.message_sync_hub_token_rejected)
            ctx != null -> ctx.getString(R.string.message_sync_hub_token_rejected)
            else -> "Sync Hub unavailable"
        }
    }

    override suspend fun createNote(note: Note): SyncNote {
        val uid = note.uid.ifBlank { note.syncId.orEmpty() }
        require(uid.isNotBlank()) { "note without hub identity cannot be pushed" }
        val payload = buildPayload(note, uid)
        val doc = putNoteDocument(uid, payload, baseRevision = 0)
        return doc.toSyncNote(payload)
    }

    override suspend fun updateNote(note: Note, mapping: IdMapping): IdMapping {
        val uid = mapping.storageUri?.takeIf { it.isNotBlank() } ?: note.uid
        val payload = buildPayload(note, uid)
        val baseRevision = parseRevision(mapping.extras) ?: 0
        val doc = putNoteDocument(uid, payload, baseRevision = baseRevision)
        return mapping.copy(
            remoteNoteId = doc.id.hashCode().toLong(),
            storageUri = doc.id,
            extras = extraWithRevision(doc.revision, payload),
            isDeletedLocally = false,
        )
    }

    /** Push the current local state of [note] as a hub document (used by the outbox drain). */
    suspend fun pushNoteDocument(note: Note) {
        val uid = note.uid.ifBlank { note.syncId.orEmpty() }
        if (uid.isBlank()) return
        val payload = buildPayload(note, uid)
        putNoteDocument(uid, payload, baseRevision = currentRevision(uid) ?: 0)
    }

    override suspend fun deleteNote(mapping: IdMapping): Boolean {
        val uid = mapping.storageUri?.takeIf { it.isNotBlank() } ?: return true
        val revision = parseRevision(mapping.extras) ?: currentRevision(uid) ?: return true
        return try {
            httpClient.deleteJson(
                path = "/v1/quillpad/entities/note/$uid",
                body = buildJsonObject { put("baseRevision", revision) }.toString(),
                idempotencyKey = UUID.randomUUID().toString(),
            )
            true
        } catch (e: HubConflictException) {
            val fresh = currentRevision(uid) ?: return true
            httpClient.deleteJson(
                path = "/v1/quillpad/entities/note/$uid",
                body = buildJsonObject { put("baseRevision", fresh) }.toString(),
                idempotencyKey = UUID.randomUUID().toString(),
            )
            true
        } catch (e: HubHttpException) {
            e.status == 404
        }
    }

    override suspend fun getNote(mapping: IdMapping): SyncNote? {
        val uid = mapping.storageUri?.takeIf { it.isNotBlank() } ?: return null
        return try {
            val doc = decodeDocument(httpClient.get("/v1/quillpad/entities/note/$uid"))
            if (doc.deletedAt != null) null else doc.toSyncNote()
        } catch (e: HubHttpException) {
            if (e.status == 404) null else throw e
        }
    }

    override suspend fun getAll(): List<SyncNote>? {
        val body = httpClient.get("/v1/quillpad/snapshot")
        return HubPayloadCodec.decodeDocumentList(body)
            .filter { it.type == NOTE_TYPE && it.deletedAt == null }
            .mapNotNull { doc ->
                // A foreign or legacy document must not wedge the whole sync:
                // skip what this client cannot decode and log why.
                runCatching { decodePayload(doc) }
                    .onFailure { e -> runCatching { Log.w("SyncHubBackend", "skipping undecodable hub doc ${doc.id}", e) } }
                    .getOrNull()
                    ?.let { payload -> doc.toSyncNote(payload) }
            }
    }

    // ----- helpers -----

    internal suspend fun buildPayload(note: Note, uid: String): HubNotePayload {
        val attachments = mutableListOf<HubAttachmentPayload>()
        for (att in note.attachments) {
            val entry = attachmentEntry(att)
            if (entry != null) attachments += entry
        }
        val notebookUid = note.notebookId?.let { localId ->
            runCatching { notebookDao?.getById(localId)?.first()?.uid?.takeIf { it.isNotBlank() } }
                .getOrNull()
        }
        return HubNotePayload(
            uid = uid,
            syncId = note.syncId,
            title = note.title,
            content = note.content,
            isList = note.isList,
            taskList = note.taskList.map { HubTaskPayload(it.id, it.content, it.isDone) },
            isArchived = note.isArchived,
            isDeleted = note.isDeleted,
            isPinned = note.isPinned,
            isHidden = note.isHidden,
            isMarkdownEnabled = note.isMarkdownEnabled,
            isCompactPreview = note.isCompactPreview,
            screenAlwaysOn = note.screenAlwaysOn,
            color = note.color.name,
            creationDate = note.creationDate,
            modifiedDate = note.modifiedDate,
            deletionDate = note.deletionDate,
            notebookUid = notebookUid,
            attachments = attachments,
        )
    }

    private suspend fun attachmentEntry(att: Attachment): HubAttachmentPayload? {
        if (att.path.startsWith(HubPayloadCodec.HUB_BLOB_PREFIX)) {
            val sha = att.path.removePrefix(HubPayloadCodec.HUB_BLOB_PREFIX)
            if (sha.isBlank()) return null
            return HubAttachmentPayload(
                sha256 = sha,
                fileName = att.fileName,
                type = att.type.name,
                description = att.description,
            )
        }
        val bytes = runCatching { attachmentBytes(att) }.getOrNull() ?: return null
        val sha = sha256Hex(bytes)
        val path = "/v1/quillpad/blobs/$sha"
        if (!httpClient.head(path)) {
            httpClient.putBytes(path, bytes, UUID.randomUUID().toString())
        }
        return HubAttachmentPayload(
            sha256 = sha,
            fileName = att.fileName.ifBlank { att.path.substringAfterLast('/') },
            type = att.type.name,
            description = att.description,
            size = bytes.size.toLong(),
        )
    }

    private suspend fun putNoteDocument(
        uid: String,
        payload: HubNotePayload,
        baseRevision: Int,
    ): HubDocument {
        val body = buildJsonObject {
            put("schemaVersion", 1)
            put("baseRevision", baseRevision)
            put("payload", HubPayloadCodec.json.encodeToJsonElement(HubNotePayload.serializer(), payload))
        }.toString()
        return try {
            decodeDocument(
                httpClient.putJson("/v1/quillpad/entities/note/$uid", body, UUID.randomUUID().toString())
            )
        } catch (e: HubConflictException) {
            // Local work wins after adopting the server revision (same stance as
            // the WebDAV incrementale push overwriting on a 412).
            val freshRevision = currentRevision(uid) ?: throw e
            val retryBody = buildJsonObject {
                put("schemaVersion", 1)
                put("baseRevision", freshRevision)
                put("payload", HubPayloadCodec.json.encodeToJsonElement(HubNotePayload.serializer(), payload))
            }.toString()
            decodeDocument(
                httpClient.putJson("/v1/quillpad/entities/note/$uid", retryBody, UUID.randomUUID().toString())
            )
        }
    }

    internal suspend fun currentRevision(uid: String): Int? {
        return try {
            decodeDocument(httpClient.get("/v1/quillpad/entities/note/$uid")).revision
        } catch (e: HubHttpException) {
            if (e.status == 404) null else throw e
        }
    }

    internal fun decodeDocument(body: String): HubDocument = HubPayloadCodec.decodeDocument(body)

    internal fun decodePayload(doc: HubDocument): HubNotePayload {
        val payloadJson = doc.payload?.toString()
            ?: throw IllegalStateException("hub document ${doc.id} has no payload")
        return HubPayloadCodec.decodePayload(payloadJson)
    }

    private fun HubDocument.toSyncNote(payload: HubNotePayload): SyncNote = SyncNote(
        id = id.hashCode().toLong(),
        idStr = id,
        content = payload.content,
        title = payload.title,
        lastModified = payload.modifiedDate,
        extra = extraWithRevision(revision, payload),
        favorite = payload.isPinned,
        syncId = payload.syncId,
    )

    private fun HubDocument.toSyncNote(): SyncNote = toSyncNote(decodePayload(this))

    companion object {
        const val NOTE_TYPE = "note"
        private const val AVAILABILITY_CACHE_MS = 30_000L

        fun extraWithRevision(revision: Int, payload: HubNotePayload): String =
            "rev:$revision\n" + HubPayloadCodec.encodePayload(payload)

        fun parseRevision(extra: String?): Int? {
            if (extra.isNullOrBlank() || !extra.startsWith("rev:")) return null
            return extra.substringAfter("rev:").substringBefore("\n").trim().toIntOrNull()
        }

        fun parsePayloadJson(extra: String?): String? {
            if (extra == null) return null
            return if (extra.startsWith("rev:")) extra.substringAfter("\n", "") else extra
        }

        internal suspend fun defaultAttachmentBytes(context: Context?, att: Attachment): ByteArray? {
            if (att.path.isBlank()) return null
            return try {
                if (att.path.startsWith("content://") && context != null) {
                    context.contentResolver.openInputStream(Uri.parse(att.path))?.use { it.readBytes() }
                } else {
                    File(att.path).takeIf { it.isFile }?.readBytes()
                }
            } catch (e: Exception) {
                Log.w("SyncHubBackend", "cannot read attachment ${att.fileName}", e)
                null
            }
        }
    }
}
