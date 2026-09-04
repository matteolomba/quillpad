package org.qosp.notes.ui.sync

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import org.qosp.notes.R
import org.qosp.notes.data.dao.IdMappingDao
import org.qosp.notes.data.dao.NoteVersionDao
import org.qosp.notes.data.model.NoteVersion
import org.qosp.notes.data.repo.ConflictResolution
import org.qosp.notes.data.repo.NoteRepository
import org.qosp.notes.data.sync.core.BackendProvider
import org.qosp.notes.data.sync.core.NoteSyncState
import org.qosp.notes.data.sync.core.SyncNote
import org.qosp.notes.data.sync.core.SyncStatusTracker
import org.qosp.notes.databinding.DialogNoteSyncBinding
import org.qosp.notes.ui.common.BaseDialog
import org.qosp.notes.ui.common.setButton
import java.text.DateFormat
import java.util.Date

/**
 * Per-note sync inspector, opened from the editor sync chip.
 * Shows backend, remote identity, live state, open conflicts (with
 * keep-mine/theirs/both resolution) and the local version history
 * with one-tap restore.
 */
class NoteSyncDialog : BaseDialog<DialogNoteSyncBinding>() {
    private val tracker by inject<SyncStatusTracker>()
    private val backendProvider by inject<BackendProvider>()
    private val noteRepository by inject<NoteRepository>()
    private val idMappingDao by inject<IdMappingDao>()
    private val noteVersionDao by inject<NoteVersionDao>()

    private var noteId: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        noteId = arguments?.getLong(NOTE_ID, 0L) ?: 0L
    }

    override fun createBinding(inflater: LayoutInflater) = DialogNoteSyncBinding.inflate(inflater)

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        dialog.setTitle(getString(R.string.preferences_sync_note_title, noteId))
        binding.listVersions.layoutManager = LinearLayoutManager(requireContext())
        binding.buttonKeepLocal.setText(R.string.preferences_sync_conflict_keep_local)
        binding.buttonKeepRemote.setText(R.string.preferences_sync_conflict_keep_remote)
        binding.buttonKeepBoth.setText(R.string.preferences_sync_conflict_keep_both)
        binding.buttonKeepLocal.setOnClickListener { resolve(ConflictResolution.KEEP_LOCAL) }
        binding.buttonKeepRemote.setOnClickListener { resolve(ConflictResolution.KEEP_REMOTE) }
        binding.buttonKeepBoth.setOnClickListener { keepBoth() }
        refresh()

        dialog.setButton(AlertDialog.BUTTON_POSITIVE, getString(R.string.preferences_sync_retry), this) {
            lifecycleScope.launch(Dispatchers.IO) {
                try {
                    noteRepository.syncNotes()
                } catch (e: Exception) {
                    withContext(Dispatchers.Main) {
                        Toast.makeText(requireContext(), e.message ?: "?", Toast.LENGTH_LONG).show()
                    }
                }
                withContext(Dispatchers.Main) { refresh() }
            }
        }
        dialog.setButton(AlertDialog.BUTTON_NEGATIVE, getString(R.string.action_cancel), this) {
            dismiss()
        }
    }

    private fun refresh() {
        lifecycleScope.launch(Dispatchers.IO) {
            val backend = backendProvider.syncProvider.value
            val mappings = idMappingDao.getAllByLocalId(noteId)
            val mapping = mappings.firstOrNull()
            val info = tracker.notes.value[noteId]
            val conflict = tracker.conflicts.value[noteId]
            val versions = try {
                noteVersionDao.listByNote(noteId, NoteVersion.MAX_PER_NOTE)
            } catch (_: Exception) {
                emptyList()
            }
            val backendName = backend?.let { getString(it.type.nameResource) }
                ?: getString(R.string.preferences_cloud_service_disabled)
            val remote = mapping?.let {
                it.storageUri?.takeIf { s -> s.isNotBlank() }
                    ?: it.remoteNoteId?.toString()
                    ?: "—"
            } ?: getString(R.string.preferences_sync_note_unmapped)
            val (stateText, detail) = when (info?.state) {
                NoteSyncState.CONFLICT -> getString(R.string.preferences_sync_conflict_title) to null
                NoteSyncState.ERROR -> getString(R.string.preferences_sync_status_last_failed) to info.detail
                NoteSyncState.PENDING -> getString(R.string.preferences_sync_status_pending_simple) to null
                else -> getString(R.string.preferences_sync_status_ok) to null
            }
            withContext(Dispatchers.Main) {
                binding.textSyncBackend.text = backendName
                binding.textSyncRemote.text = remote
                binding.textSyncState.text = stateText
                binding.textSyncDetail.text = detail.orEmpty()
                binding.textSyncDetail.visibility = if (detail.isNullOrBlank()) View.GONE else View.VISIBLE
                binding.textSyncVersions.text =
                    getString(R.string.preferences_sync_note_versions, versions.size)
                bindConflict(conflict)
                binding.listVersions.adapter = VersionAdapter(versions) { askRestore(it) }
                binding.listVersions.visibility = if (versions.isEmpty()) View.GONE else View.VISIBLE
            }
        }
    }

    private fun bindConflict(remote: SyncNote?) {
        binding.layoutConflict.visibility = if (remote == null) View.GONE else View.VISIBLE
        if (remote == null) return
        binding.textConflictTitle.text = getString(R.string.preferences_sync_conflict_title)
        val date = formatDate(remote.lastModified)
        val snippet = (remote.content ?: "").take(300)
        binding.textConflictRemote.text =
            getString(R.string.preferences_sync_conflict_remote, remote.title, date, snippet)
    }

    private fun resolve(resolution: ConflictResolution) {
        lifecycleScope.launch(Dispatchers.IO) {
            val ok = noteRepository.resolveConflict(noteId, resolution)
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    requireContext(),
                    if (ok) getString(R.string.preferences_sync_conflict_resolved)
                    else getString(R.string.preferences_sync_conflict_failed),
                    Toast.LENGTH_SHORT,
                ).show()
                refresh()
            }
        }
    }

    /** Duplicate the local note, then take the remote content on the original. */
    private fun keepBoth() {
        lifecycleScope.launch(Dispatchers.IO) {
            val local = noteRepository.getById(noteId).first()
            var ok = false
            if (local != null) {
                val copyTitle = "${local.title} ${getString(R.string.preferences_sync_conflict_copy_suffix)}"
                noteRepository.insertNote(local.copy(id = 0L, title = copyTitle), sync = true)
                ok = noteRepository.resolveConflict(noteId, ConflictResolution.KEEP_REMOTE)
            }
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    requireContext(),
                    if (ok) getString(R.string.preferences_sync_conflict_resolved)
                    else getString(R.string.preferences_sync_conflict_failed),
                    Toast.LENGTH_SHORT,
                ).show()
                refresh()
            }
        }
    }

    private fun askRestore(version: NoteVersion) {
        AlertDialog.Builder(requireContext())
            .setTitle(getString(R.string.preferences_sync_version_restore_title, formatDate(version.createdAt)))
            .setMessage(version.content.take(2000))
            .setPositiveButton(R.string.preferences_sync_version_restore) { _, _ -> restore(version) }
            .setNegativeButton(R.string.action_cancel, null)
            .show()
    }

    private fun restore(version: NoteVersion) {
        lifecycleScope.launch(Dispatchers.IO) {
            val ok = noteRepository.restoreNoteVersion(noteId, version.versionId)
            withContext(Dispatchers.Main) {
                Toast.makeText(
                    requireContext(),
                    if (ok) getString(R.string.preferences_sync_version_restored)
                    else getString(R.string.preferences_sync_conflict_failed),
                    Toast.LENGTH_SHORT,
                ).show()
                refresh()
            }
        }
    }

    private fun formatDate(epochSec: Long): String =
        DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(epochSec * 1000))

    private class VersionAdapter(
        private val versions: List<NoteVersion>,
        private val onClick: (NoteVersion) -> Unit,
    ) : RecyclerView.Adapter<VersionAdapter.Holder>() {
        class Holder(view: View) : RecyclerView.ViewHolder(view) {
            val title: TextView = view.findViewById(android.R.id.text1)
            val subtitle: TextView = view.findViewById(android.R.id.text2)
        }

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): Holder {
            val view = LayoutInflater.from(parent.context)
                .inflate(android.R.layout.simple_list_item_2, parent, false)
            return Holder(view)
        }

        override fun getItemCount() = versions.size

        override fun onBindViewHolder(holder: Holder, position: Int) {
            val version = versions[position]
            val date = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT)
                .format(Date(version.createdAt * 1000))
            holder.title.text = version.title.ifBlank { "—" }
            holder.subtitle.text = "$date · ${version.origin}"
            holder.itemView.setOnClickListener { onClick(version) }
        }
    }

    companion object {
        private const val NOTE_ID = "NOTE_ID"
        fun build(noteId: Long): NoteSyncDialog = NoteSyncDialog().apply {
            arguments = bundleOf(NOTE_ID to noteId)
        }
    }
}
