package org.qosp.notes.data.sync.hub

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.qosp.notes.data.model.Attachment
import org.qosp.notes.data.model.Note
import org.qosp.notes.data.model.NoteColor
import org.qosp.notes.data.model.NoteTask

/** Attachment reference inside a hub note payload; bytes live in the blob store by [sha256]. */
@Serializable
data class HubAttachmentPayload(
    val sha256: String,
    val fileName: String,
    val type: String,
    val description: String = "",
    val size: Long = 0L,
)

@Serializable
data class HubTaskPayload(
    val id: Long,
    val content: String,
    val isDone: Boolean,
)

/** Full note document payload (schemaVersion 1) carried by sync-hub. */
@Serializable
data class HubNotePayload(
    val uid: String,
    val syncId: String? = null,
    val title: String,
    val content: String,
    val isList: Boolean,
    val taskList: List<HubTaskPayload>,
    val isArchived: Boolean,
    val isDeleted: Boolean,
    val isPinned: Boolean,
    val isHidden: Boolean,
    val isMarkdownEnabled: Boolean,
    val isCompactPreview: Boolean,
    val screenAlwaysOn: Boolean,
    val color: String,
    val creationDate: Long,
    val modifiedDate: Long,
    val deletionDate: Long? = null,
    val notebookUid: String? = null,
    val attachments: List<HubAttachmentPayload> = listOf(),
)

/** One sync-hub document envelope as returned by /snapshot and /changes. */
@Serializable
data class HubDocument(
    val app: String,
    val type: String,
    val id: String,
    val schemaVersion: Int,
    val revision: Int,
    val seq: Long,
    val updatedAt: String,
    val deletedAt: String? = null,
    val payload: kotlinx.serialization.json.JsonObject? = null,
)

@Serializable
data class HubDocumentList(
    val items: List<HubDocument>,
)

object HubPayloadCodec {
    val json: Json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** Marker path for an attachment whose bytes still need to be downloaded from the blob store. */
    const val HUB_BLOB_PREFIX = "hubblob:"

    fun encodePayload(payload: HubNotePayload): String = json.encodeToString(payload)

    fun decodePayload(payloadJson: String): HubNotePayload = json.decodeFromString(payloadJson)

    fun decodeDocument(payloadJson: String): HubDocument = json.decodeFromString(payloadJson)

    fun decodeDocumentList(body: String): List<HubDocument> = json.decodeFromString<HubDocumentList>(body).items

    fun payloadToNote(payload: HubNotePayload, localId: Long = 0L): Note = Note(
        id = localId,
        uid = payload.uid,
        syncId = payload.syncId,
        title = payload.title,
        content = payload.content,
        isList = payload.isList,
        taskList = payload.taskList.map { NoteTask(it.id, it.content, it.isDone) },
        isArchived = payload.isArchived,
        isDeleted = payload.isDeleted,
        isPinned = payload.isPinned,
        isHidden = payload.isHidden,
        isMarkdownEnabled = payload.isMarkdownEnabled,
        isCompactPreview = payload.isCompactPreview,
        screenAlwaysOn = payload.screenAlwaysOn,
        color = runCatching { NoteColor.valueOf(payload.color) }.getOrDefault(NoteColor.Default),
        creationDate = payload.creationDate,
        modifiedDate = payload.modifiedDate,
        deletionDate = payload.deletionDate,
        notebookId = null, // resolved by HubExtrasSync from notebookUid
        attachments = payload.attachments.map { att ->
            Attachment(
                type = runCatching { Attachment.Type.valueOf(att.type) }.getOrDefault(Attachment.Type.GENERIC),
                // Bytes are fetched by HubExtrasSync; the marker carries the sha256 until then.
                path = HUB_BLOB_PREFIX + att.sha256,
                description = att.description,
                fileName = att.fileName,
            )
        },
    )
}

/** sha256 hex of [bytes], used as the blob-store key. */
fun sha256Hex(bytes: ByteArray): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    return digest.digest(bytes).joinToString("") { "%02x".format(it) }
}
