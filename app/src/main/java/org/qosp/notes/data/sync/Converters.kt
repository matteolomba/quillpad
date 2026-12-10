package org.qosp.notes.data.sync

import org.qosp.notes.data.model.IdMapping
import org.qosp.notes.data.model.Note
import org.qosp.notes.data.sync.core.SyncNote
import org.qosp.notes.data.sync.nextcloud.NextcloudNote
import org.qosp.notes.preferences.CloudService
import org.qosp.notes.data.sync.hub.HubPayloadCodec
import org.qosp.notes.data.sync.hub.SyncHubBackend

fun NextcloudNote.asSyncNote() = SyncNote(
    id = id,
    idStr = id.toString(),
    content = content,
    title = title,
    lastModified = modified, // Nextcloud already uses epoch seconds.
    extra = etag,
    category = category,
    favorite = favorite,
    readOnly = readOnly == true,
)

// Convert SyncNote to local Note with full content
// Convert SyncNote to local Note with full content. Sync-hub notes carry the
// complete payload in `extra`; other providers keep the legacy title/content path.
fun SyncNote.toLocalNote(defaultPinned: Boolean): Note {
    val hubPayload = hubPayloadOrNull()
    if (hubPayload != null) {
        return HubPayloadCodec.payloadToNote(hubPayload).copy(
            isPinned = hubPayload.isPinned,
        )
    }
    return Note(
        id = 0L, // Will be assigned by a database
        title = title,
        content = content ?: "",
        isPinned = favorite ?: defaultPinned,
        modifiedDate = lastModified,
        notebookId = null, // TODO: Handle category to notebook conversion if needed
        isMarkdownEnabled = true, // Default to Markdown enabled
        // Keep the identity read from the file: regenerating it here would give two
        // devices that import the same note different ids.
        syncId = syncId,
    )
}

fun SyncNote.hubPayloadOrNull() = SyncHubBackend.parsePayloadJson(extra)
    ?.takeIf { it.isNotBlank() }
    ?.let { runCatching { HubPayloadCodec.decodePayload(it) }.getOrNull() }

fun SyncNote.updateLocalNote(localNote: Note): Note {
    val hubPayload = hubPayloadOrNull()
    if (hubPayload != null) {
        val converted = HubPayloadCodec.payloadToNote(hubPayload, localId = localNote.id)
        return localNote.copy(
            uid = converted.uid,
            syncId = converted.syncId ?: localNote.syncId,
            title = converted.title,
            content = converted.content,
            isList = converted.isList,
            taskList = converted.taskList,
            isArchived = converted.isArchived,
            isDeleted = converted.isDeleted,
            isPinned = converted.isPinned,
            isHidden = converted.isHidden,
            isMarkdownEnabled = converted.isMarkdownEnabled,
            isCompactPreview = converted.isCompactPreview,
            screenAlwaysOn = converted.screenAlwaysOn,
            color = converted.color,
            creationDate = converted.creationDate,
            modifiedDate = converted.modifiedDate,
            deletionDate = converted.deletionDate,
            attachments = converted.attachments,
        )
    }
    return localNote.copy(
        title = title,
        content = content ?: "",
        isPinned = favorite ?: localNote.isPinned,
        modifiedDate = lastModified,
        syncId = syncId ?: localNote.syncId,
    )
}

fun SyncNote.getMapping(noteId: Long, service: CloudService) = IdMapping(
    localNoteId = noteId,
    remoteNoteId = id,
    provider = service,
    extras = extra,
    isDeletedLocally = false,
    storageUri = idStr
)

/** Stable identity of the synced payload: title + storable content, SHA-256 hex. */
fun Note.syncContentHash(): String {
    val digest = java.security.MessageDigest.getInstance("SHA-256")
    val bytes = ("$title\n${toStorableContent()}").toByteArray(Charsets.UTF_8)
    return digest.digest(bytes).joinToString("") { "%02x".format(it) }
}
