package org.qosp.notes.data.sync.hub

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.qosp.notes.data.model.Attachment
import org.qosp.notes.data.model.Note
import org.qosp.notes.data.model.NoteColor
import org.qosp.notes.data.model.NoteTask
import org.qosp.notes.data.sync.core.SyncNote
import org.qosp.notes.data.sync.toLocalNote
import org.qosp.notes.data.sync.updateLocalNote

class HubNotePayloadTest {

    private fun samplePayload() = HubNotePayload(
        uid = "11111111-2222-3333-4444-555555555555",
        syncId = "abcd1234",
        title = "Groceries",
        content = "body",
        isList = true,
        taskList = listOf(HubTaskPayload(id = 7L, content = "milk", isDone = true)),
        isArchived = true,
        isDeleted = false,
        isPinned = true,
        isHidden = false,
        isMarkdownEnabled = false,
        isCompactPreview = true,
        screenAlwaysOn = true,
        color = "Teal",
        creationDate = 100L,
        modifiedDate = 200L,
        deletionDate = null,
        notebookUid = "nb-1",
        attachments = listOf(
            HubAttachmentPayload(sha256 = "deadbeef", fileName = "photo.jpg", type = "IMAGE", size = 42L)
        ),
    )

    @Test
    fun payloadRoundTripsThroughCodec() {
        val payload = samplePayload()
        val restored = HubPayloadCodec.decodePayload(HubPayloadCodec.encodePayload(payload))
        assertEquals(payload, restored)
    }

    @Test
    fun payloadBecomesFullLocalNote() {
        val payload = samplePayload()
        val note = HubPayloadCodec.payloadToNote(payload, localId = 9L)
        assertEquals(9L, note.id)
        assertEquals(payload.uid, note.uid)
        assertEquals("abcd1234", note.syncId)
        assertEquals(NoteColor.Teal, note.color)
        assertEquals(100L, note.creationDate)
        assertTrue(note.isArchived && note.isPinned && note.isCompactPreview)
        assertEquals(listOf(NoteTask(7L, "milk", true)), note.taskList)
        assertEquals(1, note.attachments.size)
        assertEquals(HubPayloadCodec.HUB_BLOB_PREFIX + "deadbeef", note.attachments[0].path)
        assertEquals(Attachment.Type.IMAGE, note.attachments[0].type)
    }

    @Test
    fun convertersApplyHubPayloadFromExtra() {
        val payload = samplePayload()
        val syncNote = SyncNote(
            id = 1L,
            idStr = payload.uid,
            content = payload.content,
            title = payload.title,
            lastModified = payload.modifiedDate,
            extra = SyncHubBackend.extraWithRevision(3, payload),
            syncId = payload.syncId,
        )

        val created = syncNote.toLocalNote(defaultPinned = false)
        assertEquals(payload.uid, created.uid)
        assertEquals(NoteColor.Teal, created.color)
        assertEquals(100L, created.creationDate)

        val local = created.copy(id = 55L, title = "old local title")
        val updated = syncNote.updateLocalNote(local)
        assertEquals(55L, updated.id)
        assertEquals("Groceries", updated.title)
        assertEquals(payload.uid, updated.uid)
    }
}
