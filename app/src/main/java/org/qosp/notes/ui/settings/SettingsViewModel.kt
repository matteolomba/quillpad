package org.qosp.notes.ui.settings

import androidx.core.net.toUri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import me.msoul.datastore.EnumPreference
import org.qosp.notes.R
import org.qosp.notes.data.repo.NoteRepository
import org.qosp.notes.data.sync.fs.StorageBackend
import org.qosp.notes.data.sync.fs.StorageConfig
import org.qosp.notes.data.sync.core.AvailabilityStatus
import org.qosp.notes.data.sync.nextcloud.BackendValidationResult
import org.qosp.notes.data.sync.nextcloud.NextcloudConfig
import org.qosp.notes.preferences.CloudService
import org.qosp.notes.preferences.PreferenceRepository
import org.qosp.notes.preferences.SyncMode

class SettingsViewModel(
    private val applicationContext: android.content.Context,
    private val preferenceRepository: PreferenceRepository,
    private val noteRepository: NoteRepository
) : ViewModel() {

    val appPreferences = preferenceRepository.getAll()
    val loggedInUsername = NextcloudConfig.fromPreferences(preferenceRepository).map { it?.username }

    private val _storageTestState = MutableStateFlow<AvailabilityStatus?>(null)
    val storageTestState: StateFlow<AvailabilityStatus?> = _storageTestState.asStateFlow()

    /** Probe current storage location with a fresh backend (no cache). */
    fun testStorage() = viewModelScope.launch(Dispatchers.IO) {
        _storageTestState.value = null
        val raw = preferenceRepository.getEncryptedString(PreferenceRepository.STORAGE_LOCATION).first()
        if (raw.isBlank()) {
            _storageTestState.value = AvailabilityStatus.Unavailable(
                applicationContext.getString(R.string.preferences_file_storage_select)
            )
            return@launch
        }
        val result = StorageBackend(applicationContext, StorageConfig(raw.toUri())).validateConfig()
        _storageTestState.value = when (result) {
            BackendValidationResult.Success -> AvailabilityStatus.Available
            else -> AvailabilityStatus.Unavailable(
                applicationContext.getString(R.string.message_storage_not_accessible)
            )
        }
    }
    fun <T> setPreference(pref: T) where T : Enum<T>, T : EnumPreference {
        when (pref) {
            is CloudService -> {
                if (pref in listOf(CloudService.FILE_STORAGE, CloudService.DISABLED)) {
                    setPreference(SyncMode.ALWAYS)
                }
            }
        }
        viewModelScope.launch(Dispatchers.IO) {
            preferenceRepository.set(pref)
        }
    }

    suspend fun <T> setPreferenceSuspending(pref: T) where T : Enum<T>, T : EnumPreference {
        preferenceRepository.set(pref)
    }

    fun getEncryptedString(key: String): Flow<String> {
        return preferenceRepository.getEncryptedString(key)
    }

    fun setEncryptedString(key: String, value: String) =
        viewModelScope.launch { preferenceRepository.putEncryptedStrings(key to value) }

    suspend fun putEncryptedStrings(vararg pairs: Pair<String, String>) =
        preferenceRepository.putEncryptedStrings(*pairs)
    fun clearNextcloudCredentials() = viewModelScope.launch {
        preferenceRepository.putEncryptedStrings(
            PreferenceRepository.NEXTCLOUD_INSTANCE_URL to "",
            PreferenceRepository.NEXTCLOUD_PASSWORD to "",
            PreferenceRepository.NEXTCLOUD_USERNAME to "",
        )
        noteRepository.deleteIdMappingsForCloudService(CloudService.NEXTCLOUD)
    }

    /**
     * Removes all IdMappings for file storage if the current cloud service is FILE_STORAGE
     * and the new storage location is different from the previous one.
     *
     * @param newLocation The new storage location URI as a string
     * @param previousLocation The previous storage location URI as a string
     */
    fun removeFileStorageIdMappingsIfNeeded(newLocation: String, previousLocation: String) {
        if (newLocation != previousLocation) {
            viewModelScope.launch(Dispatchers.IO) {
                val currentCloudService = preferenceRepository.getAll().first().cloudService
                if (currentCloudService == CloudService.FILE_STORAGE) {
                    noteRepository.deleteIdMappingsForCloudService(CloudService.FILE_STORAGE)
                }
            }
        }
    }
}
