package org.qosp.notes.ui.deleted

import androidx.lifecycle.ViewModel
import org.qosp.notes.data.repo.NoteRepository

class DeletedVersionsViewModel(
    private val noteRepository: NoteRepository,
) : ViewModel() {
    val orphans = noteRepository.observeOrphanVersions()

    suspend fun restore(versionId: Long): Long? =
        noteRepository.restoreOrphanVersion(versionId)
}
