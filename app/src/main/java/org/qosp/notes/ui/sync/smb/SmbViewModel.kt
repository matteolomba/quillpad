package org.qosp.notes.ui.sync.smb

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.qosp.notes.R
import org.qosp.notes.data.repo.NoteRepository
import org.qosp.notes.data.sync.core.AvailabilityStatus
import org.qosp.notes.data.sync.smb.SmbConfig
import org.qosp.notes.data.sync.smb.ValidateSmb
import org.qosp.notes.preferences.CloudService
import org.qosp.notes.preferences.PreferenceRepository

class SmbViewModel(
    private val applicationContext: android.content.Context,
    private val preferenceRepository: PreferenceRepository,
    private val noteRepository: NoteRepository,
    private val validateSmb: ValidateSmb,
) : ViewModel() {
    val host = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_HOST)
    val share = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_SHARE)
    val path = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_PATH)
    val username = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_USERNAME)
    val password = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_PASSWORD)
    val domain = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_DOMAIN)

    private val _testState = MutableStateFlow<AvailabilityStatus?>(null)
    val testState: StateFlow<AvailabilityStatus?> = _testState.asStateFlow()

    /** Rebuild config from CURRENT prefs and probe it with a fresh backend (no 30s cache). */
    fun testConnection() = viewModelScope.launch(Dispatchers.IO) {
        _testState.value = null
        val h = host.first().trim()
        val s = share.first().trim().trim('/')
        val p = path.first().trim()
        val u = username.first().trim()
        val pw = password.first()
        val d = domain.first().trim()
        if (h.isBlank() || s.isBlank() || u.isBlank() || pw.isBlank()) {
            _testState.value = AvailabilityStatus.Unavailable(applicationContext.getString(R.string.message_test_incomplete_smb))
            return@launch
        }
        _testState.value = validateSmb(SmbConfig(host = h, share = s, path = p.ifBlank { "/" }, username = u, password = pw, domain = d))
    }
    fun setHost(v: String) = viewModelScope.launch {
        val norm = v.trim()
        val prev = host.first()
        if (norm != prev) noteRepository.deleteIdMappingsForCloudService(CloudService.SMB)
        preferenceRepository.putEncryptedStrings(PreferenceRepository.SMB_HOST to norm)
    }
    /** Fill host/share/path from a single `smb://host/share/path` URL. */
    fun setUrl(parts: Triple<String, String, String>) = viewModelScope.launch {
        val (h, s, p) = parts
        val prevH = host.first()
        val prevS = share.first()
        val prevP = path.first()
        if (h != prevH || s != prevS || p != prevP) {
            noteRepository.deleteIdMappingsForCloudService(CloudService.SMB)
        }
        preferenceRepository.putEncryptedStrings(
            PreferenceRepository.SMB_HOST to h,
            PreferenceRepository.SMB_SHARE to s,
            PreferenceRepository.SMB_PATH to p,
        )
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
    fun setUsername(u: String) = viewModelScope.launch {
        val norm = u.trim()
        if (norm.isBlank()) return@launch
        val prevU = username.first()
        if (norm != prevU) noteRepository.deleteIdMappingsForCloudService(CloudService.SMB)
        preferenceRepository.putEncryptedStrings(PreferenceRepository.SMB_USERNAME to norm)
    }
    fun setPassword(p: String) = viewModelScope.launch {
        if (p.isEmpty()) return@launch
        preferenceRepository.putEncryptedStrings(PreferenceRepository.SMB_PASSWORD to p)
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
