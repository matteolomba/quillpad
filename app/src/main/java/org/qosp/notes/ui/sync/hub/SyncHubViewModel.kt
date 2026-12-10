package org.qosp.notes.ui.sync.hub

import android.content.Context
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
import org.qosp.notes.data.sync.hub.SyncHubBackend
import org.qosp.notes.data.sync.hub.SyncHubConfig
import org.qosp.notes.preferences.CloudService
import org.qosp.notes.preferences.PreferenceRepository

class SyncHubViewModel(
    private val applicationContext: Context,
    private val preferenceRepository: PreferenceRepository,
    private val noteRepository: NoteRepository,
) : ViewModel() {
    val baseUrl = preferenceRepository.getEncryptedString(PreferenceRepository.SYNC_HUB_BASE_URL)
    val token = preferenceRepository.getEncryptedString(PreferenceRepository.SYNC_HUB_TOKEN)

    private val _testState = MutableStateFlow<AvailabilityStatus?>(null)
    val testState: StateFlow<AvailabilityStatus?> = _testState.asStateFlow()

    fun testConnection() = viewModelScope.launch(Dispatchers.IO) {
        _testState.value = null
        val url = baseUrl.first().trim().trimEnd('/')
        val tok = token.first().trim()
        if (url.isBlank() || tok.isBlank()) {
            _testState.value = AvailabilityStatus.Unavailable(
                applicationContext.getString(R.string.message_test_incomplete_sync_hub)
            )
            return@launch
        }
        _testState.value = SyncHubBackend(
            applicationContext,
            SyncHubConfig(baseUrl = url, token = tok),
        ).isAvailable()
    }

    fun setBaseUrl(url: String) = viewModelScope.launch {
        val norm = url.trim().trimEnd('/')
        val prev = baseUrl.first()
        if (norm != prev) noteRepository.deleteIdMappingsForCloudService(CloudService.SYNC_HUB)
        preferenceRepository.putEncryptedStrings(PreferenceRepository.SYNC_HUB_BASE_URL to norm)
    }

    fun setToken(value: String) = viewModelScope.launch {
        preferenceRepository.putEncryptedStrings(PreferenceRepository.SYNC_HUB_TOKEN to value.trim())
    }

    fun clearCredentials() = viewModelScope.launch {
        preferenceRepository.putEncryptedStrings(
            PreferenceRepository.SYNC_HUB_BASE_URL to "",
            PreferenceRepository.SYNC_HUB_TOKEN to "",
        )
        noteRepository.deleteIdMappingsForCloudService(CloudService.SYNC_HUB)
    }
}
