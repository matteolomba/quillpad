package org.qosp.notes.data.sync.hub

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import org.qosp.notes.preferences.PreferenceRepository

/** Connection settings for the personal sync-hub backend (never logged with the token). */
data class SyncHubConfig(
    val baseUrl: String,
    private val token: String,
) {
    val authHeader: String = "Bearer $token"

    override fun toString(): String =
        "SyncHubConfig(baseUrl=$baseUrl, token=[REDACTED])"

    companion object {
        fun fromPreferences(preferenceRepository: PreferenceRepository): Flow<SyncHubConfig?> {
            val baseUrl = preferenceRepository.getEncryptedString(PreferenceRepository.SYNC_HUB_BASE_URL)
            val token = preferenceRepository.getEncryptedString(PreferenceRepository.SYNC_HUB_TOKEN)
            return combine(baseUrl, token) { url, tok ->
                val trimmed = url.trim().trimEnd('/')
                if (trimmed.isBlank() || tok.isBlank()) {
                    null
                } else {
                    SyncHubConfig(baseUrl = trimmed, token = tok.trim())
                }
            }
        }
    }
}
