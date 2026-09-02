package org.qosp.notes.ui.sync.smb

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.qosp.notes.data.repo.NoteRepository
import org.qosp.notes.preferences.CloudService
import org.qosp.notes.preferences.PreferenceRepository

class SmbViewModel(
    private val preferenceRepository: PreferenceRepository,
    private val noteRepository: NoteRepository
) : ViewModel() {
    val host = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_HOST)
    val share = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_SHARE)
    val path = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_PATH)
    val username = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_USERNAME)
    val password = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_PASSWORD)
    val domain = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_DOMAIN)

    fun setHost(v: String) = viewModelScope.launch {
        val norm = v.trim()
        val prev = host.first()
        if (norm != prev) noteRepository.deleteIdMappingsForCloudService(CloudService.SMB)
        preferenceRepository.putEncryptedStrings(PreferenceRepository.SMB_HOST to norm)
    }
    fun setShare(v: String) = viewModelScope.launch {
        val norm = v.trim().trim('/')
        val prev = share.first()
        if (norm != prev) noteRepository.deleteIdMappingsForCloudService(CloudService.SMB)
        preferenceRepository.putEncryptedStrings(PreferenceRepository.SMB_SHARE to norm)
    }
    fun setPath(v: String) = viewModelScope.launch {
        var p = v.trim()
        if (p.isEmpty()) p = "/"
        if (!p.startsWith("/")) p = "/$p"
        preferenceRepository.putEncryptedStrings(PreferenceRepository.SMB_PATH to p)
    }
    fun setDomain(v: String) = viewModelScope.launch {
        preferenceRepository.putEncryptedStrings(PreferenceRepository.SMB_DOMAIN to v.trim())
    }
    fun setCredentials(u: String, p: String) = viewModelScope.launch {
        val prevU = username.first()
        if (u != prevU) noteRepository.deleteIdMappingsForCloudService(CloudService.SMB)
        preferenceRepository.putEncryptedStrings(
            PreferenceRepository.SMB_USERNAME to u,
            PreferenceRepository.SMB_PASSWORD to p
        )
    }
    fun clear() = viewModelScope.launch {
        preferenceRepository.putEncryptedStrings(
            PreferenceRepository.SMB_HOST to "",
            PreferenceRepository.SMB_SHARE to "",
            PreferenceRepository.SMB_PATH to "",
            PreferenceRepository.SMB_USERNAME to "",
            PreferenceRepository.SMB_PASSWORD to "",
            PreferenceRepository.SMB_DOMAIN to ""
        )
        noteRepository.deleteIdMappingsForCloudService(CloudService.SMB)
    }
}
