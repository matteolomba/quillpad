package org.qosp.notes.data.repo

import android.util.Log
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import me.msoul.datastore.defaultOf
import org.qosp.notes.data.model.IdMapping
import org.qosp.notes.data.dao.IdMappingDao
import org.qosp.notes.data.dao.NoteDao
import org.qosp.notes.data.dao.NotebookDao
import org.qosp.notes.data.dao.NoteVersionDao
import org.qosp.notes.data.dao.ReminderDao
import org.qosp.notes.data.dao.NoteTagDao
import org.qosp.notes.data.dao.SyncOutboxDao
import org.qosp.notes.data.dao.TagDao
import org.qosp.notes.data.model.SyncOutboxEntry
import org.qosp.notes.data.sync.hub.HubExtrasSync
import org.qosp.notes.data.sync.hub.SyncHubBackend
import org.qosp.notes.preferences.PreferenceRepository
import java.util.UUID
import org.qosp.notes.data.model.Note
import org.qosp.notes.data.model.Notebook
import org.qosp.notes.data.model.NoteEntity
import org.qosp.notes.data.model.NoteVersion
import org.qosp.notes.data.sync.core.AvailabilityStatus
import org.qosp.notes.data.sync.core.BackendProvider
import org.qosp.notes.data.sync.core.BaseResult
import org.qosp.notes.data.sync.core.GenericError
import org.qosp.notes.data.sync.core.ISyncBackend
import org.qosp.notes.data.sync.core.NoteAction
import org.qosp.notes.data.sync.core.ProcessRemoteActions
import org.qosp.notes.data.sync.core.RemoteOperation.Create
import org.qosp.notes.data.sync.core.RemoteOperation.Delete
import org.qosp.notes.data.sync.core.RemoteOperation.Update
import org.qosp.notes.data.sync.core.SyncStatusTracker
import org.qosp.notes.data.sync.core.Success
import org.qosp.notes.data.sync.core.SyncMethod
import org.qosp.notes.data.sync.core.SyncNote
import org.qosp.notes.data.sync.core.SyncNotesResult
import org.qosp.notes.data.sync.core.SynchronizeNotes
import org.qosp.notes.data.sync.fs.findLegacyTitleFixes
import org.qosp.notes.data.sync.getMapping
import org.qosp.notes.data.sync.NoteFrontMatter
import org.qosp.notes.data.sync.mergeNotebookMeta
import org.qosp.notes.data.sync.normalizeNotebookName
import org.qosp.notes.data.sync.syncContentHash
import org.qosp.notes.data.sync.toLocalNote
import org.qosp.notes.data.sync.updateLocalNote
import org.qosp.notes.di.SyncScope
import org.qosp.notes.preferences.CloudService
import org.qosp.notes.preferences.SortMethod
import org.qosp.notes.ui.utils.Toaster
import java.time.Instant
class NoteRepositoryImpl(
    private val noteDao: NoteDao,
    private val notebookDao: NotebookDao,
    private val idMappingDao: IdMappingDao,
    private val noteVersionDao: NoteVersionDao,
    private val reminderDao: ReminderDao,
    private val backendProvider: BackendProvider,
    private val synchronizeNotes: SynchronizeNotes,
    private val processRemoteActions: ProcessRemoteActions,
    private val syncingScope: SyncScope,
    private val toaster: Toaster,
    private val statusTracker: SyncStatusTracker,
    private val tagDao: TagDao,
    private val noteTagDao: NoteTagDao,
    private val syncOutboxDao: SyncOutboxDao,
    private val preferenceRepository: PreferenceRepository,
) : NoteRepository {

    private val tag = NoteRepositoryImpl::class.java.simpleName
    private val syncMutex = Mutex()

    private fun hubBackend(): SyncHubBackend? =
        backendProvider.syncProvider.value as? SyncHubBackend

    private fun hubExtrasOrNull(): HubExtrasSync? {
        val backend = hubBackend() ?: return null
        val context = backend.context ?: return null
        return HubExtrasSync(
            context, noteDao, notebookDao, tagDao, noteTagDao, reminderDao,
            syncOutboxDao, preferenceRepository, backend,
        )
    }

    private suspend fun enqueueHubNote(note: Note) {
        if (hubBackend() == null) return
        val uid = note.uid.takeIf { it.isNotBlank() } ?: return
        syncOutboxDao.insert(
            SyncOutboxEntry(entityType = "note", entityUid = uid, operation = "upsert", createdAt = Instant.now().epochSecond)
        )
    }

    private suspend fun cleanMappingsForLocalNotes(vararg notes: Note) {
        val n = notes.filter { it.isLocalOnly }
        Log.d(tag, "cleanMappingsForLocalNotes: Cleaning ${n.size} local-only notes from ${notes.size} total")
        idMappingDao.setNotesToBeDeleted(*n.map { it.id }.toLongArray())
    }

    override suspend fun syncNotes(): BaseResult {
        Log.d(tag, "syncNotes: Starting synchronization")

        val syncProvider = backendProvider.syncProvider.value
        if (syncProvider == null || !backendProvider.isSyncing) {
            Log.i(tag, "syncNotes: Sync not available or disabled")
            return Success
        }

        // Check backend availability before proceeding
        when (val status = syncProvider.isAvailable()) {
            is AvailabilityStatus.Available -> {
                Log.d(tag, "syncNotes: Backend is available")
            }

            is AvailabilityStatus.Unavailable -> {
                Log.w(tag, "syncNotes: Backend unavailable - ${status.reason}")
                toaster.showLong(status.reason)
                return GenericError(status.reason)
            }
        }

        return syncMutex.withLock {
            val syncMethod =
                if (idMappingDao.getCountByCloudService(syncProvider.type) == 0)
                    SyncMethod.TITLE else SyncMethod.MAPPING
            try {
                hubExtrasOrNull()?.ensureUids()
                // Get all local notes (excluding local-only ones)
                val localNotes = getAll().first().filterNot { it.isLocalOnly || it.isDeleted }

                // Get all remote notes and convert to metadata
                val allRemoteNotes =
                    syncProvider.getAll() ?: return@withLock GenericError("Failed to fetch remote notes")
                Log.d(
                    tag, "syncNotes: Syncing by $syncMethod. " +
                        "Found ${allRemoteNotes.size} remote notes, and ${localNotes.size} local notes"
                )

                // Use SynchronizeNotes to determine what updates are needed
                val syncResult =
                    synchronizeNotes(localNotes, allRemoteNotes, service = syncProvider.type, syncMethod)
                Log.d(
                    tag, "sync updates: ${syncResult.localUpdates.size} local, " +
                        "${syncResult.remoteUpdates.size} remote"
                )
                if (syncMethod == SyncMethod.TITLE) applyMappingChanges(syncResult, syncProvider) // Initial import
                applyLocalUpdates(syncResult.localUpdates, syncProvider)
                applyRemoteUpdates(syncResult.remoteUpdates)
                syncNotebooks(syncProvider, localNotes, allRemoteNotes)
                hubExtrasOrNull()?.sync()
                purgeOldVersions()
                if (syncMethod == SyncMethod.MAPPING && syncProvider.type == CloudService.FILE_STORAGE) {
                    healLegacyTitles(localNotes, allRemoteNotes, syncResult)
                }
                Log.i(tag, "syncNotes: Synchronization completed successfully")
                statusTracker.setLastResult(null)
                Success
            } catch (e: Exception) {
                Log.e(tag, "syncNotes: Synchronization failed: ${e.message}", e)
                statusTracker.setLastResult(e.message ?: "Unknown error")
                return@withLock GenericError(e.message ?: "Unknown error")
            }
        }
    }

    private suspend fun applyLocalUpdates(localUpdates: List<NoteAction>, syncProvider: ISyncBackend) {
        for (action in localUpdates) {
            try {
                when (action) {
                    is NoteAction.Create -> {
                        val syncNote = action.remoteNote
                        val localNote = syncNote.toLocalNote(defaultPinned = false)
                        val noteId = insertNote(localNote, sync = false)
                        idMappingDao.insert(syncNote.getMapping(noteId, syncProvider.type))
                        idMappingDao.updateSyncState(noteId, syncProvider.type, localNote.syncContentHash(), syncNote.lastModified)
                        statusTracker.markSynced(noteId)
                    }

                    is NoteAction.Update -> {
                        // Snapshot BEFORE the remote content overwrites local (last-writer-wins safety net).
                        snapshotVersion(action.note, NoteVersion.ORIGIN_LOCAL_UPDATE)
                        val mergedNote = action.remoteNote.updateLocalNote(action.note)
                        val note = if (action.note.isList) {
                            val tasks = mergedNote.mdToTaskList(mergedNote.content)
                            mergedNote.copy(content = "", taskList = tasks, isList = true)
                        } else {
                            mergedNote
                        }
                        idMappingDao.updateNoteExtras(
                            localId = action.note.id,
                            cloudService = syncProvider.type,
                            extras = action.remoteNote.extra
                        )
                        updateNote(note, sync = false)
                        idMappingDao.updateSyncState(note.id, syncProvider.type, note.syncContentHash(), action.remoteNote.lastModified)
                        statusTracker.markSynced(action.note.id)
                    }

                    is NoteAction.Conflict -> {
                        // Both sides changed: snapshot local, surface to user, do NOT overwrite.
                        snapshotVersion(action.note, NoteVersion.ORIGIN_LOCAL_UPDATE)
                        statusTracker.markConflict(action.note.id, action.remoteNote)
                    }

                    is NoteAction.Delete -> {
                        snapshotVersion(action.note, NoteVersion.ORIGIN_LOCAL_DELETE)
                        moveNotesToBin(action.note, sync = false)
                        statusTracker.clearNote(action.note.id)
                    }
                }
            } catch (e: Exception) {
                val failedId = when (action) {
                    is NoteAction.Create -> -1L
                    is NoteAction.Update -> action.note.id
                    is NoteAction.Conflict -> action.note.id
                    is NoteAction.Delete -> action.note.id
                }
                if (failedId != -1L) statusTracker.markError(failedId, e.message ?: "Apply failed")
                Log.e(tag, "applyLocalUpdates: Failed to apply action $action: ${e.message}")
            }
    }
    }

    /** Archive current local content before a sync overwrite/delete (cap kept). Never fails sync. */
    private suspend fun snapshotVersion(note: Note, origin: String) {
        try {
            noteVersionDao.insert(
                NoteVersion(
                    noteId = note.id,
                    title = note.title,
                    content = note.toStorableContent(),
                    createdAt = Instant.now().epochSecond,
                    isList = note.isList,
                    origin = origin,
                )
            )
            noteVersionDao.prune(note.id, NoteVersion.MAX_PER_NOTE)
        } catch (e: Exception) {
            Log.w(tag, "snapshotVersion: skipped for note ${note.id}: ${e.message}")
        }
    }

    /** Drop snapshots past retention (deleted notes included). Best-effort, never throws. */
    private suspend fun purgeOldVersions() {
        try {
            noteVersionDao.purgeOlderThan(NoteVersion.retentionCutoffSec(Instant.now().epochSecond))
        } catch (e: Exception) {
            Log.w(tag, "purgeOldVersions: skipped", e)
        }
    }

    override suspend fun resolveConflict(noteId: Long, resolution: ConflictResolution): Boolean {
        val remote = statusTracker.conflicts.value[noteId] ?: return false
        val local = getById(noteId).first() ?: return false
        val provider = backendProvider.syncProvider.value?.type ?: return false
        return try {
            when (resolution) {
                ConflictResolution.KEEP_LOCAL -> {
                    // Local becomes newer → next sync pushes it. Hash re-arms on push success.
                    updateNotes(local.copy(modifiedDate = Instant.now().epochSecond), sync = true)
                }
                ConflictResolution.KEEP_REMOTE -> {
                    applyRemoteContent(local, remote, provider)
                }
            }
            statusTracker.resolveConflict(noteId)
            true
        } catch (e: Exception) {
            Log.e(tag, "resolveConflict: failed for note $noteId", e)
            statusTracker.markError(noteId, e.message ?: "Resolve failed")
            false
        }
    }

    override suspend fun restoreNoteVersion(noteId: Long, versionId: Long): Boolean {
        val version = try {
            noteVersionDao.listByNote(noteId, 100).firstOrNull { it.versionId == versionId }
        } catch (_: Exception) {
            null
        } ?: return false
        val local = getById(noteId).first() ?: return false
        return try {
            // Snapshot current content first — restore itself stays recoverable.
            snapshotVersion(local, NoteVersion.ORIGIN_LOCAL_UPDATE)
            val restored = versionToNote(local, version.title, version.content)
            updateNotes(restored.copy(modifiedDate = Instant.now().epochSecond), sync = true)
            true
        } catch (e: Exception) {
            Log.e(tag, "restoreNoteVersion: failed for note $noteId", e)
            statusTracker.markError(noteId, e.message ?: "Restore failed")
            false
        }
    }

    override fun observeOrphanVersions(): Flow<List<NoteVersion>> =
        noteVersionDao.observeOrphans()

    override suspend fun restoreOrphanVersion(versionId: Long): Long? {
        val version = try {
            noteVersionDao.getById(versionId)
        } catch (_: Exception) {
            null
        } ?: return null
        return try {
            val note = if (version.isList) {
                val tasks = Note().mdToTaskList(version.content)
                Note(title = version.title, content = "", taskList = tasks, isList = true)
            } else {
                Note(title = version.title, content = version.content)
            }
            val newId = insertNote(note, sync = true)
            // The restored note inherits the deleted note's history.
            noteVersionDao.reassign(version.noteId, newId)
            statusTracker.markSynced(newId)
            newId
        } catch (e: Exception) {
            Log.e(tag, "restoreOrphanVersion: failed for version $versionId", e)
            null
        }
    }

    /** Rebuild a Note from stored markdown, parsing task lists for list-type notes. */
    private fun versionToNote(local: Note, title: String, storableContent: String): Note {
        val base = local.copy(title = title, content = storableContent)
        return if (local.isList) {
            val tasks = base.mdToTaskList(storableContent)
            base.copy(content = "", taskList = tasks, isList = true)
        } else {
            base
        }
    }

    /** Overwrite local with remote content (list-aware), then mark converged. */
    private suspend fun applyRemoteContent(local: Note, remote: SyncNote, provider: CloudService) {
        val merged = remote.updateLocalNote(local)
        val note = if (local.isList) {
            val tasks = merged.mdToTaskList(merged.content)
            merged.copy(content = "", taskList = tasks, isList = true)
        } else {
            merged
        }
        updateNote(note, sync = false)
        idMappingDao.updateSyncState(note.id, provider, note.syncContentHash(), remote.lastModified)
        statusTracker.markSynced(note.id)
    }

    private fun applyRemoteUpdates(remoteUpdates: List<NoteAction>) {
        for (action in remoteUpdates) {
            try {
                when (action) {
                    is NoteAction.Create -> processRemoteActions(action.note.id, Create(action.note))
                    is NoteAction.Update -> processRemoteActions(action.note.id, Update(action.note))
                    is NoteAction.Conflict -> Unit // resolved explicitly via resolveConflict
                    is NoteAction.Delete -> processRemoteActions(action.note.id, Delete(action.note))
                }
            } catch (e: Exception) {
                Log.e(tag, "applyRemoteUpdates: Failed to apply action $action: ${e.message}")
            }
    }
    }

    /**
     * Repairs titles that were overwritten with a provider's opaque document id by versions up to 1.5.15.
     * Runs after the regular updates so that a rename queued here supersedes a stale queued update.
     */
    private suspend fun healLegacyTitles(
        localNotes: List<Note>,
        remoteNotes: List<SyncNote>,
        syncResult: SyncNotesResult,
    ) {
        // Notes about to be overwritten from remote already receive the remote title.
        val skipNoteIds = syncResult.localUpdates.mapNotNull {
            when (it) {
                is NoteAction.Update -> it.note.id
                is NoteAction.Delete -> it.note.id
                is NoteAction.Conflict -> it.note.id
                is NoteAction.Create -> null
            }
        }.toSet()
        val mappings = idMappingDao.getAllByCloudService(CloudService.FILE_STORAGE)
        for (fix in findLegacyTitleFixes(localNotes, remoteNotes, mappings, skipNoteIds)) {
            Log.i(tag, "healLegacyTitles: Note ID=${fix.note.id} '${fix.note.title}' -> '${fix.newTitle}'")
            try {
                noteDao.updateTitle(fix.note.id, fix.newTitle)
                if (fix.renameRemote) processRemoteActions(fix.note.id, Update(fix.note.copy(title = fix.newTitle)))
            } catch (e: Exception) {
                Log.e(tag, "healLegacyTitles: Failed for note ID=${fix.note.id}: ${e.message}")
            }
        }
    }

    private suspend fun applyMappingChanges(syncResult: SyncNotesResult, syncProvider: ISyncBackend) {
        syncResult.newMappings.forEach { idMappingDao.insert(it) }
        syncResult.localUpdates.filterIsInstance<NoteAction.Update>().map {
            it.remoteNote.getMapping(it.note.id, syncProvider.type)
        }.forEach { idMappingDao.insert(it) }
        syncResult.remoteUpdates.filterIsInstance<NoteAction.Update>().map {
            it.remoteNote.getMapping(it.note.id, syncProvider.type)
        }.forEach { idMappingDao.insert(it) }
    }

    /**
     * Sync notebook assignments through the backend metadata sidecar.
     * Notebooks match by NAME (local ids differ per device). Best-effort:
     * any failure only skips notebooks, never the note sync.
     */
    private suspend fun syncNotebooks(
        syncProvider: ISyncBackend,
        localNotes: List<Note>,
        remoteNotes: List<SyncNote>,
    ) {
        try {
            val remoteMeta = try {
                syncProvider.readNotebookMeta()
            } catch (e: Exception) {
                Log.w(tag, "syncNotebooks: remote metadata unreadable", e)
                return
            }
            val mappings = idMappingDao.getAllByCloudService(syncProvider.type)
            val localById = localNotes.associateBy { it.id }
            val idToName = notebookDao.getAll().first().associateBy({ it.id }, { it.name }).toMutableMap()
            // Match across devices on the canonical spelling; existing rows keep theirs.
            val normToId = mutableMapOf<String, Long>()
            for ((id, name) in idToName) {
                normalizeNotebookName(name)?.let { normToId.putIfAbsent(it, id) }
            }

            // Pull: assign remote notebooks locally (create missing notebooks by name).
            // Absent entry or blank name → leave the local assignment untouched, never clear it.
            for (mapping in mappings) {
                val key = mapping.storageUri?.let { syncProvider.metaKeyForId(it) } ?: continue
                val want = normalizeNotebookName(remoteMeta[key]) ?: continue
                val local = localById[mapping.localNoteId] ?: continue
                val current = local.notebookId?.let { idToName[it] }?.let(::normalizeNotebookName)
                if (current == want) continue
                val nbId = normToId[want] ?: notebookDao.insert(Notebook(want)).also {
                    idToName[it] = want
                    normToId[want] = it
                }
                noteDao.update(local.copy(notebookId = nbId).toEntity())
            }

            // Push: rebuild the metadata from current local assignments.
            val remoteKeys = remoteNotes.map { syncProvider.metaKeyForId(it.idStr) }.toSet()
            val keyToMapping = mappings.mapNotNull { m ->
                m.storageUri?.let { syncProvider.metaKeyForId(it) to m }
            }.toMap()
            val localByKey = keyToMapping.mapValues { (_, m) ->
                localById[m.localNoteId]?.notebookId?.let { idToName[it] }?.let(::normalizeNotebookName)
            }
            val outgoing = mergeNotebookMeta(remoteMeta, remoteKeys, localByKey)
            if (outgoing != remoteMeta) {
                try {
                    syncProvider.writeNotebookMeta(outgoing)
                } catch (e: Exception) {
                    Log.w(tag, "syncNotebooks: metadata write failed", e)
                }
            }
        } catch (e: Exception) {
            Log.w(tag, "syncNotebooks: skipped", e)
        }
    }

    override suspend fun insertNote(note: Note, sync: Boolean): Long {
        // Every note gets a stable random identity once, so the file backends can
        // recognise it across renames and devices (the local id would differ).
        var toInsert = note
        if (toInsert.syncId.isNullOrBlank()) {
            toInsert = toInsert.copy(syncId = NoteFrontMatter.newSyncId())
        }
        if (toInsert.uid.isBlank()) {
            toInsert = toInsert.copy(uid = UUID.randomUUID().toString())
        }
        Log.d(tag, "insertNote: Creating note '${note.title}', isLocalOnly=${note.isLocalOnly}")
        val noteId = noteDao.insert(toInsert.toEntity())
        if (toInsert.isLocalOnly.not() && backendProvider.isSyncing && sync) {
            val note1 = toInsert.copy(id = noteId)
            enqueueHubNote(note1)
        }
        return noteId
    }

    override suspend fun updateNotes(vararg notes: Note, sync: Boolean) = notes.forEach { updateNote(it, sync) }

    private suspend fun updateNote(note: Note, sync: Boolean) {
        Log.d(tag, "updateNote: Updating note ID=${note.id}, title='${note.title}'")
        noteDao.update(note.toEntity())
        if (note.isLocalOnly.not() && backendProvider.isSyncing && sync) {
            enqueueHubNote(note)
            processRemoteActions(note.id, Update(note))
        }
    }

    override suspend fun moveNotesToBin(vararg notes: Note, sync: Boolean) {
        Log.d(tag, "moveNotesToBin: Moving ${notes.size} notes to bin")
        val entities = notes.map { it.toEntity().copy(isDeleted = true, deletionDate = Instant.now().epochSecond) }
            .toTypedArray<NoteEntity>()

        noteDao.update(*entities)
        reminderDao.deleteIfNoteIdIn(notes.map { it.id })
        cleanMappingsForLocalNotes(*notes)
        notes.filterNot { it.isLocalOnly }.forEach {
            if (sync) processRemoteActions(it.id, Delete(it))
        }
    }

    override suspend fun restoreNotes(vararg notes: Note) {
        Log.d(tag, "restoreNotes: Restoring ${notes.size} notes from bin")
        val array = notes
            .map { it.toEntity().copy(isDeleted = false, deletionDate = null) }
            .toTypedArray()
        noteDao.update(*array)
        cleanMappingsForLocalNotes(*notes)
        // Same queue as every other push: debounce, retry with backoff, and the
        // lost-mapping path turns a stray Update into a Create. Calling
        // createNote directly here would have none of that, and a single failure
        // left the note restored locally but unmapped forever.
        notes.filterNot { it.isLocalOnly }.forEach { restored ->
            if (backendProvider.isSyncing) {
                processRemoteActions(restored.id, Create(restored.copy(isDeleted = false)))
            }
        }
    }

    override suspend fun deleteNotes(vararg notes: Note, sync: Boolean) {
        Log.d(tag, "deleteNotes: Permanently deleting ${notes.size} notes")
        val array = notes.map { it.toEntity() }.toTypedArray()
        noteDao.delete(*array)
        // Versions survive the note: 30-day safety net, purged by retention.
        purgeOldVersions()
        if (sync) notes.filterNot { it.isLocalOnly }.forEach {
            processRemoteActions(it.id, Delete(it))
        }
    }

    override suspend fun discardEmptyNotes(): Boolean {
        val notes = noteDao.getAllBlankTitleNotes().first().filter { it.isEmpty() }.toTypedArray()
        Log.d(tag, "discardEmptyNotes: Found ${notes.size} empty notes to discard")
        deleteNotes(*notes)
        return notes.isNotEmpty()
    }

    override suspend fun permanentlyDeleteNotesInBin() {
        val noteIds = noteDao.getDeleted(defaultOf()).first().map { it.id }.toLongArray()
        Log.d(tag, "permanentlyDeleteNotesInBin: Permanently deleting ${noteIds.size} notes from bin")
        idMappingDao.deleteByLocalId(*noteIds)
        noteDao.permanentlyDeleteNotesInBin()
        // Versions survive the notes: 30-day safety net, purged by retention.
        purgeOldVersions()
    }

    override fun getById(noteId: Long): Flow<Note?> {
        return noteDao.getById(noteId)
    }

    override fun getDeleted(sortMethod: SortMethod): Flow<List<Note>> {
        return noteDao.getDeleted(sortMethod)
    }

    override fun getArchived(sortMethod: SortMethod): Flow<List<Note>> {
        return noteDao.getArchived(sortMethod)
    }

    override fun getNonDeleted(sortMethod: SortMethod): Flow<List<Note>> {
        return noteDao.getNonDeleted(sortMethod)
    }

    override fun getNonDeletedOrArchived(sortMethod: SortMethod): Flow<List<Note>> {
        return noteDao.getNonDeletedOrArchived(sortMethod)
    }

    override fun getAll(sortMethod: SortMethod): Flow<List<Note>> {
        return noteDao.getAll(sortMethod)
    }

    override fun getByNotebook(notebookId: Long, sortMethod: SortMethod): Flow<List<Note>> {
        return noteDao.getByNotebook(notebookId, sortMethod)
    }

    override fun getNonRemoteNotes(provider: CloudService, sortMethod: SortMethod): Flow<List<Note>> {
        return noteDao.getNonRemoteNotes(sortMethod, provider)
    }

    override fun getNotesWithoutNotebook(sortMethod: SortMethod): Flow<List<Note>> {
        return noteDao.getNotesWithoutNotebook(sortMethod)
    }

    override suspend fun getNotesByCloudService(provider: CloudService): Map<IdMapping, Note?> {
        val allNotes = getAll().first().associateBy { it.id }
        val mappings = idMappingDao.getAllByCloudService(provider)
        Log.d(tag, "getNotesByCloudService: Found ${mappings.size} mappings for $provider")
        return mappings.associateWith { allNotes[it.localNoteId] }
    }

    override suspend fun deleteIdMappingsForCloudService(cloudService: CloudService) =
        idMappingDao.deleteAllMappingsFor(cloudService)
}
