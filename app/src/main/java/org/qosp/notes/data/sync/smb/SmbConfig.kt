package org.qosp.notes.data.sync.smb

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import org.qosp.notes.data.sync.core.HomeAway
import org.qosp.notes.preferences.PreferenceRepository
import org.qosp.notes.preferences.SyncTimeout
import java.io.IOException

data class SmbConfig(
    val homeUrl: String,
    val awayUrl: String,
    val detectionHost: String,
    val username: String,
    private val password: String,
    val domain: String,
    val connectTimeoutSec: Long = 5,
    val opTimeoutSec: Long = 15,
) {
    /** Resolve the effective `smb://host/share/path` for current network, then split it. */
    suspend fun effectiveParts(): Triple<String, String, String> {
        val url = HomeAway(homeUrl, awayUrl, detectionHost).effective()
        return parseUrl(url)
            ?: throw IOException("Invalid SMB URL (expected smb://host/share/...): ${url.ifBlank { "<empty>" }}")
    }

    fun filePathFor(fileName: String, effectivePath: String): String = "$effectivePath$fileName"
    fun getPassword(): String = password

    /** Host without port (for NTLM domain fallback and display). */
    fun bareHostOf(hostPort: String): String = splitHostPort(hostPort).first

    /** Port parsed from `host:port`, default 445. */
    fun portOf(hostPort: String): Int = splitHostPort(hostPort).second

    // NEVER leak password via data-class toString (logs, crash reports).
    override fun toString(): String =
        "SmbConfig(homeUrl=$homeUrl, awayUrl=$awayUrl, detectionHost=$detectionHost, username=$username, password=[REDACTED], domain=$domain)"

    companion object {
        const val DEFAULT_PORT = 445

        /** Trim + ensure `smb://` scheme. Empty stays empty (clears the field). */
        fun normalizeUrl(raw: String): String {
            val s = raw.trim()
            if (s.isEmpty()) return ""
            return if (s.startsWith("smb://", ignoreCase = true)) s else "smb://$s"
        }

        /** `smb://[user@]host[:port]/share[/path]` (scheme optional). Null when host/share missing. */
        fun parseUrl(raw: String): Triple<String, String, String>? {
            var s = raw.trim()
            if (s.isEmpty()) return null
            if (s.startsWith("smb://", ignoreCase = true)) s = s.substring(6)
            s = s.substringBefore('?').trim().trim('/')
            if (s.isEmpty()) return null
            val segments = s.split('/').filter { it.isNotEmpty() }
            if (segments.size < 2) return null
            var host = segments[0].trim()
            if (host.contains('@')) host = host.substringAfterLast('@')
            if (host.isBlank()) return null
            val share = segments[1].trim().trim('/')
            if (share.isBlank()) return null
            val path = if (segments.size > 2) "/" + segments.drop(2).joinToString("/").trim().trim('/') + "/" else "/"
            return Triple(host, share, path)
        }

        /** Split `host:port` (IPv6 `[::1]:445` aware). Never fails. */
        fun splitHostPort(hostPort: String): Pair<String, Int> {
            val h = hostPort.trim()
            if (h.startsWith("[")) {
                val end = h.indexOf(']')
                if (end != -1) {
                    val port = h.substringAfter("]:", "").toIntOrNull()?.takeIf { it in 1..65535 }
                    return h.substring(1, end) to (port ?: DEFAULT_PORT)
                }
                return h to DEFAULT_PORT
            }
            val idx = h.lastIndexOf(':')
            if (idx != -1 && h.indexOf(':') == idx) {
                val port = h.substring(idx + 1).toIntOrNull()?.takeIf { it in 1..65535 }
                if (port != null) return h.substring(0, idx) to port
            }
            return h to DEFAULT_PORT
        }

        fun fromPreferences(preferenceRepository: PreferenceRepository): Flow<SmbConfig?> {
            val homeUrl = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_URL_HOME)
            val awayUrl = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_URL_AWAY)
            val detectionHost = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_DETECTION_HOST)
            // Legacy single-endpoint keys: kept as fallback so existing setups keep working.
            val legacyHost = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_HOST)
            val legacyShare = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_SHARE)
            val legacyPath = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_PATH)
            val username = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_USERNAME)
            val password = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_PASSWORD)
            val domain = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_DOMAIN)
            val timeoutFlow: Flow<SyncTimeout> = preferenceRepository.get<SyncTimeout>()

            val stringsFlow: Flow<List<String>> = combine(
                homeUrl, awayUrl, detectionHost, legacyHost, legacyShare, legacyPath, username, password, domain
            ) { args: Array<String> -> args.toList() }

            return combine(stringsFlow, timeoutFlow) { list: List<String>, timeout: SyncTimeout ->
                val h = list[0].trim()
                val a = list[1].trim()
                val d = list[2].trim()
                val lh = list[3].trim()
                val ls = list[4].trim().trim('/')
                val lp = list[5].trim()
                val u = list[6].trim()
                val pw = list[7]
                val dom = list[8].trim()
                // Migrate legacy host/share/path to a home URL when the new keys are still empty.
                val home = h.ifEmpty {
                    if (lh.isNotBlank() && ls.isNotBlank()) {
                        "smb://$lh/$ls/${lp.trim().trim('/')}/".replace("/+$/".toRegex(), "/")
                    } else ""
                }
                if ((home.isBlank() && a.isBlank()) || u.isBlank() || pw.isBlank()) null
                else SmbConfig(homeUrl = home, awayUrl = a, detectionHost = d, username = u, password = pw, domain = dom, connectTimeoutSec = timeout.connectSec, opTimeoutSec = timeout.opSec)
            }
        }
    }
}
