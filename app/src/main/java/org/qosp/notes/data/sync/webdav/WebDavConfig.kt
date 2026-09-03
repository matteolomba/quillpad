package org.qosp.notes.data.sync.webdav

import android.util.Base64
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import org.qosp.notes.preferences.PreferenceRepository
import org.qosp.notes.preferences.WebDavTrustMode

data class WebDavConfig(
    val homeUrl: String,
    val awayUrl: String,
    val detectionHost: String,
    val username: String,
    private val password: String,
    val remotePath: String,
    val trustMode: WebDavTrustMode,
    val pinnedCertHash: String?,
) {
    val credentials: String = ("Basic " + Base64.encodeToString("$username:$password".toByteArray(), Base64.NO_WRAP)).trim()

    val authHeaders: Map<String, String>
        get() = mapOf("Authorization" to credentials)

    // NEVER leak password/credentials via data-class toString (logs, crash reports).
    override fun toString(): String =
        "WebDavConfig(homeUrl=$homeUrl, awayUrl=$awayUrl, detectionHost=$detectionHost, username=$username, password=[REDACTED], remotePath=$remotePath, trustMode=$trustMode, pinnedCertHash=${if (pinnedCertHash.isNullOrBlank()) "null" else "[SET]"})"
    /**
     * Resolve effective base URL based on home/away + detection host.
     * If detectionHost is blank, always use homeUrl (or awayUrl if home blank).
     * If detectionHost reachable → homeUrl, else awayUrl (fallback to homeUrl).
     */
    suspend fun effectiveBaseUrl(): String {
        val home = homeUrl.trim()
        val away = awayUrl.trim()
        val host = detectionHost.trim()
        if (host.isEmpty()) {
            return home.ifEmpty { away }
        }
        val useHome = try {
            NetworkReachability.isHostReachable(host)
        } catch (_: Exception) {
            false
        }
        return if (useHome) {
            home.ifEmpty { away }
        } else {
            away.ifEmpty { home }
        }
    }

    /**
     * Full collection URL where notes are stored.
     * Combines effective base URL + remotePath with normalization.
     */
    suspend fun effectiveCollectionUrl(): String {
        val base = effectiveBaseUrl().trim().trimEnd('/')
        if (base.isEmpty()) return ""
        val path = remotePath.trim().trim('/', ' ')
        return if (path.isEmpty()) {
            "$base/"
        } else {
            // Avoid duplicating if base already ends with path
            if (base.endsWith("/$path", ignoreCase = true)) {
                "$base/"
            } else {
                "$base/$path/"
            }
        }
    }

    fun fileUrl(fileName: String): String {
        // Called after effectiveCollectionUrl resolved; keep sync version for direct use
        return "${fileName}"
    }

    companion object {
        fun fromPreferences(preferenceRepository: PreferenceRepository): Flow<WebDavConfig?> {
            val homeUrl = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_URL_HOME)
            val awayUrl = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_URL_AWAY)
            val detectionHost = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_DETECTION_HOST)
            val username = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_USERNAME)
            val password = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_PASSWORD)
            val remotePath = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_REMOTE_PATH)
            val pinnedCert = preferenceRepository.getEncryptedString(PreferenceRepository.WEBDAV_PINNED_CERT)
            val trustFlow: Flow<WebDavTrustMode> = preferenceRepository.get<WebDavTrustMode>()

            // Combine 7 String flows first, then combine with trust mode to avoid overload with mixed types
            val stringsFlow: Flow<List<String>> = combine(
                homeUrl, awayUrl, detectionHost, username, password, remotePath, pinnedCert
            ) { args: Array<String> ->
                args.toList()
            }
            return combine(stringsFlow, trustFlow) { strings: List<String>, trust: WebDavTrustMode ->
                val h = strings[0]
                val a = strings[1]
                val d = strings[2]
                val u = strings[3]
                val p = strings[4]
                val rp = strings[5]
                val pin = strings[6]
                val hasUrl = h.isNotBlank() || a.isNotBlank()
                if (!hasUrl || u.isBlank() || p.isBlank()) {
                    null
                } else {
                    WebDavConfig(
                        homeUrl = h,
                        awayUrl = a,
                        detectionHost = d,
                        username = u,
                        password = p,
                        remotePath = if (rp.isBlank()) "/notes/" else rp,
                        trustMode = trust,
                        pinnedCertHash = if (pin.isBlank()) null else pin
                    )
                }
            }
        }
    }
}
