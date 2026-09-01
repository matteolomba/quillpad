package org.qosp.notes.ui.sync.webdav

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.qosp.notes.data.repo.NoteRepository
import org.qosp.notes.preferences.CloudService
import org.qosp.notes.preferences.PreferenceRepository

class WebDavViewModel(
    private val preferenceRepository: PreferenceRepository,
    private val noteRepository: NoteRepository
) : ViewModel() {

    val homeUrl = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_URL_HOME)
    val awayUrl = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_URL_AWAY)
    val detectionHost = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_DETECTION_HOST)
    val username = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_USERNAME)
    val password = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_PASSWORD)
    val remotePath = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_REMOTE_PATH)
    val pinnedCert = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_PINNED_CERT)

    fun setHomeUrl(url: String) = viewModelScope.launch {
        val norm = normalizeUrl(url)
        val prev = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_URL_HOME).first()
        if (norm != prev) noteRepository.deleteIdMappingsForCloudService(CloudService.WEBDAV)
        preferenceRepository.putEncryptedStrings(PreferenceRepository.WEBDAV_URL_HOME to norm)
    }

    fun setAwayUrl(url: String) = viewModelScope.launch {
        val norm = if (url.isBlank()) "" else normalizeUrl(url)
        preferenceRepository.putEncryptedStrings(PreferenceRepository.WEBDAV_URL_AWAY to norm)
    }

    fun setDetectionHost(host: String) = viewModelScope.launch {
        preferenceRepository.putEncryptedStrings(PreferenceRepository.WEBDAV_DETECTION_HOST to host.trim())
    }

    fun setRemotePath(path: String) = viewModelScope.launch {
        val norm = normalizePath(path)
        val prev = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_REMOTE_PATH).first()
        if (norm != prev) noteRepository.deleteIdMappingsForCloudService(CloudService.WEBDAV)
        preferenceRepository.putEncryptedStrings(PreferenceRepository.WEBDAV_REMOTE_PATH to norm)
    }

    fun setPinnedCert(pin: String) = viewModelScope.launch {
        preferenceRepository.putEncryptedStrings(PreferenceRepository.WEBDAV_PINNED_CERT to pin.trim())
    }

    fun setCredentials(user: String, pass: String) = viewModelScope.launch {
        val prevUser = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_USERNAME).first()
        if (user != prevUser) noteRepository.deleteIdMappingsForCloudService(CloudService.WEBDAV)
        preferenceRepository.putEncryptedStrings(
            PreferenceRepository.WEBDAV_USERNAME to user,
            PreferenceRepository.WEBDAV_PASSWORD to pass
        )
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
