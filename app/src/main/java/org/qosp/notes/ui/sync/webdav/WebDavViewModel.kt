package org.qosp.notes.ui.sync.webdav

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
import org.qosp.notes.data.sync.webdav.ValidateWebDav
import org.qosp.notes.data.sync.webdav.WebDavConfig
import org.qosp.notes.preferences.CloudService
import org.qosp.notes.preferences.PreferenceRepository
import org.qosp.notes.preferences.WebDavTrustMode
class WebDavViewModel(
    private val applicationContext: android.content.Context,
    private val preferenceRepository: PreferenceRepository,
    private val noteRepository: NoteRepository,
    private val validateWebDav: ValidateWebDav,
) : ViewModel() {
    val homeUrl = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_URL_HOME)
    val awayUrl = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_URL_AWAY)
    val detectionHost = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_DETECTION_HOST)
    val username = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_USERNAME)
    val password = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_PASSWORD)
    val remotePath = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_REMOTE_PATH)
    val pinnedCert = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_PINNED_CERT)

    private val _testState = MutableStateFlow<AvailabilityStatus?>(null)
    val testState: StateFlow<AvailabilityStatus?> = _testState.asStateFlow()

    /** Rebuild config from CURRENT prefs and probe it with a fresh backend (no 30s cache). */
    fun testConnection() = viewModelScope.launch(Dispatchers.IO) {
        _testState.value = null
        val h = homeUrl.first()
        val a = awayUrl.first()
        val d = detectionHost.first()
        val u = username.first()
        val p = password.first()
        val rp = remotePath.first()
        val pin = pinnedCert.first()
        val trust = preferenceRepository.get<WebDavTrustMode>().first()
        if ((h.isBlank() && a.isBlank()) || u.isBlank() || p.isBlank()) {
            _testState.value = AvailabilityStatus.Unavailable(applicationContext.getString(R.string.message_test_incomplete_webdav))
            return@launch
        }
        _testState.value = validateWebDav(
            WebDavConfig(
                homeUrl = h,
                awayUrl = a,
                detectionHost = d,
                username = u,
                password = p,
                remotePath = rp.ifBlank { "/notes/" },
                trustMode = trust,
                pinnedCertHash = pin.takeIf { it.isNotBlank() }
            )
        )
    }
    /** Silent auto-probe after each save; runs only when the config is complete. */
    private fun autoTestIfComplete() = viewModelScope.launch(Dispatchers.IO) {
        try {
            val h = homeUrl.first()
            val a = awayUrl.first()
            val u = username.first().trim()
            val p = password.first()
            if ((h.isNotBlank() || a.isNotBlank()) && u.isNotBlank() && p.isNotEmpty()) {
                testConnection()
            }
        } catch (_: Exception) { }
    }
    fun setHomeUrl(url: String) = viewModelScope.launch {
        val norm = normalizeUrl(url)
        val prev = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_URL_HOME).first()
        if (norm != prev) noteRepository.deleteIdMappingsForCloudService(CloudService.WEBDAV)
        preferenceRepository.putEncryptedStrings(PreferenceRepository.WEBDAV_URL_HOME to norm)
        autoTestIfComplete()
    }

    /** Quick fill: full collection URL goes to home, remote path resets (no duplication). */
    fun setFullUrl(url: String) = viewModelScope.launch {
        val norm = normalizeUrl(url)
        if (norm.isBlank()) return@launch
        val prevHome = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_URL_HOME).first()
        val prevPath = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_REMOTE_PATH).first()
        if (norm != prevHome || prevPath != "/") {
            noteRepository.deleteIdMappingsForCloudService(CloudService.WEBDAV)
        }
        preferenceRepository.putEncryptedStrings(
            PreferenceRepository.WEBDAV_URL_HOME to norm,
            PreferenceRepository.WEBDAV_REMOTE_PATH to "/",
        )
        autoTestIfComplete()
    }
    fun setAwayUrl(url: String) = viewModelScope.launch {
        val norm = if (url.isBlank()) "" else normalizeUrl(url)
        preferenceRepository.putEncryptedStrings(PreferenceRepository.WEBDAV_URL_AWAY to norm)
        autoTestIfComplete()
    }

    fun setDetectionHost(host: String) = viewModelScope.launch {
        preferenceRepository.putEncryptedStrings(PreferenceRepository.WEBDAV_DETECTION_HOST to host.trim())
        autoTestIfComplete()
    }

    fun setRemotePath(path: String) = viewModelScope.launch {
        val norm = normalizePath(path)
        val prev = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_REMOTE_PATH).first()
        if (norm != prev) noteRepository.deleteIdMappingsForCloudService(CloudService.WEBDAV)
        preferenceRepository.putEncryptedStrings(PreferenceRepository.WEBDAV_REMOTE_PATH to norm)
        autoTestIfComplete()
    }

    fun setPinnedCert(pin: String) = viewModelScope.launch {
        preferenceRepository.putEncryptedStrings(PreferenceRepository.WEBDAV_PINNED_CERT to pin.trim())
        autoTestIfComplete()
    }

    fun setUsername(user: String) = viewModelScope.launch {
        val norm = user.trim()
        if (norm.isBlank()) return@launch
        val prevUser = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_USERNAME).first()
        if (norm != prevUser) noteRepository.deleteIdMappingsForCloudService(CloudService.WEBDAV)
        preferenceRepository.putEncryptedStrings(PreferenceRepository.WEBDAV_USERNAME to norm)
        autoTestIfComplete()
    }
    fun setPassword(pass: String) = viewModelScope.launch {
        if (pass.isEmpty()) return@launch
        preferenceRepository.putEncryptedStrings(PreferenceRepository.WEBDAV_PASSWORD to pass)
        autoTestIfComplete()
    }
    fun setCredentials(user: String, pass: String) = viewModelScope.launch {
        val prevUser = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_USERNAME).first()
        if (user != prevUser) noteRepository.deleteIdMappingsForCloudService(CloudService.WEBDAV)
        preferenceRepository.putEncryptedStrings(
            PreferenceRepository.WEBDAV_USERNAME to user,
            PreferenceRepository.WEBDAV_PASSWORD to pass
        )
        autoTestIfComplete()
    }
    fun clearCredentials() = viewModelScope.launch {
        preferenceRepository.putEncryptedStrings(
            PreferenceRepository.WEBDAV_URL_HOME to "",
            PreferenceRepository.WEBDAV_URL_AWAY to "",
            PreferenceRepository.WEBDAV_USERNAME to "",
            PreferenceRepository.WEBDAV_PASSWORD to "",
            PreferenceRepository.WEBDAV_REMOTE_PATH to "",
            PreferenceRepository.WEBDAV_DETECTION_HOST to "",
            PreferenceRepository.WEBDAV_PINNED_CERT to ""
        )
        noteRepository.deleteIdMappingsForCloudService(CloudService.WEBDAV)
    }
    private fun normalizeUrl(url: String): String {
        var u = url.trim()
        if (u.isEmpty()) return ""
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            u = "https://$u"
        }
        if (!u.endsWith("/")) u += "/"
        return u
    }

    private fun normalizePath(path: String): String {
        var p = path.trim()
        if (p.isEmpty()) return "/notes/"
        if (!p.startsWith("/")) p = "/$p"
        if (!p.endsWith("/")) p += "/"
        return p
    }
}
