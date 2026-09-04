package org.qosp.notes.ui.sync

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.koin.android.ext.android.inject
import org.qosp.notes.R
import org.qosp.notes.data.dao.IdMappingDao
import org.qosp.notes.data.dao.NoteVersionDao
import org.qosp.notes.data.repo.NoteRepository
import org.qosp.notes.data.sync.core.BackendProvider
import org.qosp.notes.data.sync.core.NoteSyncState
import org.qosp.notes.data.sync.core.SyncStatusTracker
import org.qosp.notes.databinding.DialogNoteSyncBinding
import org.qosp.notes.ui.common.BaseDialog
import org.qosp.notes.ui.common.setButton

/**
 * Per-note sync inspector, opened from the editor sync chip.
 * Shows backend, remote identity, live state and local version count,
 * with a manual full-sync retry.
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
            val versions = try {
                noteVersionDao.countByNote(noteId)
            } catch (_: Exception) {
                0
            }
            val backendName = backend?.let { getString(it.type.nameResource) }
                ?: getString(R.string.preferences_cloud_service_disabled)
            val remote = mapping?.let {
                it.storageUri?.takeIf { s -> s.isNotBlank() }
                    ?: it.remoteNoteId?.toString()
                    ?: "—"
            } ?: getString(R.string.preferences_sync_note_unmapped)
            val (stateText, detail) = when (info?.state) {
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
                    getString(R.string.preferences_sync_note_versions, versions)
            }
        }
    }

    companion object {
        private const val NOTE_ID = "NOTE_ID"
        fun build(noteId: Long): NoteSyncDialog = NoteSyncDialog().apply {
            arguments = bundleOf(NOTE_ID to noteId)
        }
    }
}
