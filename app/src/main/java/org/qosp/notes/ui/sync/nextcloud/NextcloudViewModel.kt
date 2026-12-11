package org.qosp.notes.ui.sync.nextcloud

import android.webkit.URLUtil
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.qosp.notes.R
import org.qosp.notes.data.repo.NoteRepository
import org.qosp.notes.data.sync.core.AvailabilityStatus
import org.qosp.notes.data.sync.nextcloud.BackendValidationResult
import org.qosp.notes.data.sync.nextcloud.NextcloudConfig
import org.qosp.notes.data.sync.nextcloud.ValidateNextcloud
import org.qosp.notes.preferences.CloudService
import org.qosp.notes.preferences.PreferenceRepository

class NextcloudViewModel(
    private val applicationContext: android.content.Context,
    private val preferenceRepository: PreferenceRepository,
    private val validateNextcloud: ValidateNextcloud,
    private val noteRepository: NoteRepository
) : ViewModel() {

    val username = preferenceRepository.getEncryptedString(PreferenceRepository.NEXTCLOUD_USERNAME)
    val password = preferenceRepository.getEncryptedString(PreferenceRepository.NEXTCLOUD_PASSWORD)

    private val _testState = MutableStateFlow<AvailabilityStatus?>(null)
    val testState: StateFlow<AvailabilityStatus?> = _testState.asStateFlow()

    /** Probe current prefs with a fresh validation (no cache). */
    fun testConnection() = viewModelScope.launch(Dispatchers.IO) {
        _testState.value = null
        val url = preferenceRepository.getEncryptedString(PreferenceRepository.NEXTCLOUD_INSTANCE_URL).first()
        val u = username.first()
        val p = password.first()
        if (url.isBlank() || u.isBlank() || p.isBlank()) {
            _testState.value = AvailabilityStatus.Unavailable(
                applicationContext.getString(R.string.message_test_incomplete_nextcloud)
            )
            return@launch
        }
        val result = withContext(Dispatchers.IO) {
            validateNextcloud(NextcloudConfig(remoteAddress = url, username = u, password = p))
        }
        _testState.value = when (result) {
            BackendValidationResult.Success -> AvailabilityStatus.Available
            BackendValidationResult.InvalidConfig -> AvailabilityStatus.Unavailable(
                applicationContext.getString(R.string.message_invalid_credentials)
            )
            BackendValidationResult.CertificateError -> AvailabilityStatus.Unavailable(
                applicationContext.getString(R.string.message_certificates_invalid)
            )
            BackendValidationResult.Incompatible -> AvailabilityStatus.Unavailable(
                applicationContext.getString(R.string.message_server_not_compatible)
            )
            BackendValidationResult.NotesNotInstalled -> AvailabilityStatus.Unavailable(
                applicationContext.getString(R.string.message_notes_not_installed)
            )
            BackendValidationResult.ConnectionError -> AvailabilityStatus.Unavailable(
                applicationContext.getString(R.string.message_internet_not_available)
            )
            BackendValidationResult.UnexpectedError -> AvailabilityStatus.Unavailable(
                applicationContext.getString(R.string.message_something_went_wrong)
            )
        }
    }
    fun setURL(url: String) = viewModelScope.launch {
        if (!URLUtil.isHttpsUrl(url)) return@launch

        val url = if (url.endsWith("/")) url else "$url/"
        val previousUrl = preferenceRepository.getEncryptedString(PreferenceRepository.NEXTCLOUD_INSTANCE_URL).first()

        if (url != previousUrl) {
            noteRepository.deleteIdMappingsForCloudService(CloudService.NEXTCLOUD)
        }

        preferenceRepository.putEncryptedStrings(
            PreferenceRepository.NEXTCLOUD_INSTANCE_URL to url,
        )
        autoTestIfComplete()
    }

    /** Silent auto-probe after each save; runs only when the config is complete. */
    private fun autoTestIfComplete() = viewModelScope.launch(Dispatchers.IO) {
        try {
            val savedUrl = preferenceRepository.getEncryptedString(PreferenceRepository.NEXTCLOUD_INSTANCE_URL).first()
            val u = username.first()
            val p = password.first()
            if (savedUrl.isNotBlank() && u.isNotBlank() && p.isNotEmpty()) {
                testConnection()
            }
        } catch (_: Exception) { }
    }
    suspend fun authenticate(username: String, password: String): BackendValidationResult {
        val config = NextcloudConfig(
            username = username,
            password = password,
            remoteAddress = preferenceRepository.getEncryptedString(PreferenceRepository.NEXTCLOUD_INSTANCE_URL).first()
        )

        val response = withContext(Dispatchers.IO) { validateNextcloud(config) }
        if (response == BackendValidationResult.Success) {
            val previousUsername =
                preferenceRepository.getEncryptedString(PreferenceRepository.NEXTCLOUD_USERNAME).first()
            if (username != previousUsername) {
                noteRepository.deleteIdMappingsForCloudService(CloudService.NEXTCLOUD)
            }
            preferenceRepository.putEncryptedStrings(
                PreferenceRepository.NEXTCLOUD_USERNAME to username,
                PreferenceRepository.NEXTCLOUD_PASSWORD to password,
            )
            _testState.value = AvailabilityStatus.Available
        }
        return response
    }
}
