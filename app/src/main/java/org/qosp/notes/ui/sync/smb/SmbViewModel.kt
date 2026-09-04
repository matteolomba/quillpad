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
    val homeUrl = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_URL_HOME)
    val awayUrl = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_URL_AWAY)
    val detectionHost = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_DETECTION_HOST)
    val username = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_USERNAME)
    val password = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_PASSWORD)
    val domain = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_DOMAIN)

    init {
        // One-time migration: legacy host/share/path → home URL, then drop legacy keys.
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (homeUrl.first().isBlank() && awayUrl.first().isBlank()) {
                    val lh = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_HOST).first().trim()
                    val ls = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_SHARE).first().trim().trim('/')
                    val lp = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_PATH).first().trim()
                    if (lh.isNotBlank() && ls.isNotBlank()) {
                        val composed = "smb://$lh/$ls/${lp.trim().trim('/')}/".replace("/+$/".toRegex(), "/")
                        preferenceRepository.putEncryptedStrings(
                            PreferenceRepository.SMB_URL_HOME to composed,
                            PreferenceRepository.SMB_HOST to "",
                            PreferenceRepository.SMB_SHARE to "",
                            PreferenceRepository.SMB_PATH to "",
                        )
                    }
                }
            } catch (_: Exception) { }
        }
    }

    private val _testState = MutableStateFlow<AvailabilityStatus?>(null)
    val testState: StateFlow<AvailabilityStatus?> = _testState.asStateFlow()

    /** Rebuild config from CURRENT prefs and probe it with a fresh backend (no 30s cache). */
    fun testConnection() = viewModelScope.launch(Dispatchers.IO) {
        _testState.value = null
        val h = homeUrl.first()
        val a = awayUrl.first()
        val d = detectionHost.first()
        val u = username.first().trim()
        val pw = password.first()
        val dom = domain.first().trim()
        if ((h.isBlank() && a.isBlank()) || u.isBlank() || pw.isBlank()) {
            _testState.value = AvailabilityStatus.Unavailable(applicationContext.getString(R.string.message_test_incomplete_smb))
            return@launch
        }
        _testState.value = validateSmb(
            SmbConfig(homeUrl = h, awayUrl = a, detectionHost = d, username = u, password = pw, domain = dom)
        )
    }

    /** Silent auto-probe after each save; runs only when the config is complete. */
    private fun autoTestIfComplete() = viewModelScope.launch(Dispatchers.IO) {
        try {
            val h = homeUrl.first()
            val a = awayUrl.first()
            val u = username.first().trim()
            val pw = password.first()
            if ((h.isNotBlank() || a.isNotBlank()) && u.isNotBlank() && pw.isNotEmpty()) {
                testConnection()
            }
        } catch (_: Exception) { }
    }

    fun setHomeUrl(v: String) = viewModelScope.launch {
        val norm = SmbConfig.normalizeUrl(v)
        if (norm.isBlank()) return@launch
        val prev = homeUrl.first()
        if (norm != prev) noteRepository.deleteIdMappingsForCloudService(CloudService.SMB)
        preferenceRepository.putEncryptedStrings(PreferenceRepository.SMB_URL_HOME to norm)
        autoTestIfComplete()
    }
    fun setAwayUrl(v: String) = viewModelScope.launch {
        val norm = if (v.isBlank()) "" else SmbConfig.normalizeUrl(v)
        preferenceRepository.putEncryptedStrings(PreferenceRepository.SMB_URL_AWAY to norm)
        autoTestIfComplete()
    }
    fun setDetectionHost(v: String) = viewModelScope.launch {
        preferenceRepository.putEncryptedStrings(PreferenceRepository.SMB_DETECTION_HOST to v.trim())
        autoTestIfComplete()
    }
    fun setDomain(v: String) = viewModelScope.launch {
        preferenceRepository.putEncryptedStrings(PreferenceRepository.SMB_DOMAIN to v.trim())
        autoTestIfComplete()
    }
    fun setUsername(u: String) = viewModelScope.launch {
        val norm = u.trim()
        if (norm.isBlank()) return@launch
        val prevU = username.first()
        if (norm != prevU) noteRepository.deleteIdMappingsForCloudService(CloudService.SMB)
        preferenceRepository.putEncryptedStrings(PreferenceRepository.SMB_USERNAME to norm)
        autoTestIfComplete()
    }
    fun setPassword(p: String) = viewModelScope.launch {
        if (p.isEmpty()) return@launch
        preferenceRepository.putEncryptedStrings(PreferenceRepository.SMB_PASSWORD to p)
        autoTestIfComplete()
    }
    fun setCredentials(u: String, p: String) = viewModelScope.launch {
        val prevU = username.first()
        if (u != prevU) noteRepository.deleteIdMappingsForCloudService(CloudService.SMB)
        preferenceRepository.putEncryptedStrings(
            PreferenceRepository.SMB_USERNAME to u,
            PreferenceRepository.SMB_PASSWORD to p
        )
        autoTestIfComplete()
    }
    fun clear() = viewModelScope.launch {
        preferenceRepository.putEncryptedStrings(
            PreferenceRepository.SMB_URL_HOME to "",
            PreferenceRepository.SMB_URL_AWAY to "",
            PreferenceRepository.SMB_DETECTION_HOST to "",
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
