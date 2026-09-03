package org.qosp.notes.data.sync.smb

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import org.qosp.notes.preferences.PreferenceRepository

data class SmbConfig(
    val host: String,
    val share: String,
    val path: String,
    val username: String,
    private val password: String,
    val domain: String
) {
    val effectivePath: String
        get() = path.trim().trim('/').let { if (it.isEmpty()) "" else "$it/" }

    val smbUrl: String
        get() = "smb://$host/$share/${effectivePath}"

    fun filePath(fileName: String): String = "${effectivePath}$fileName"
    fun getPassword(): String = password

    /** Host without port (for NTLM domain fallback and display). */
    val bareHost: String get() = splitHostPort(host).first

    /** Port parsed from `host:port`, default 445. */
    val port: Int get() = splitHostPort(host).second

    // NEVER leak password via data-class toString (logs, crash reports).
    override fun toString(): String =
        "SmbConfig(host=$host, share=$share, path=$path, username=$username, password=[REDACTED], domain=$domain)"

    companion object {
        const val DEFAULT_PORT = 445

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
            val host = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_HOST)
            val share = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_SHARE)
            val path = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_PATH)
            val username = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_USERNAME)
            val password = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_PASSWORD)
            val domain = preferenceRepository.getEncryptedString(PreferenceRepository.SMB_DOMAIN)

            val stringsFlow: Flow<List<String>> = combine(
                host, share, path, username, password, domain
            ) { args: Array<String> -> args.toList() }

            return stringsFlow.map { list ->
                val h = list[0].trim()
                val s = list[1].trim().trim('/')
                val p = list[2].trim()
                val u = list[3].trim()
                val pw = list[4]
                val d = list[5].trim()
                if (h.isBlank() || s.isBlank() || u.isBlank() || pw.isBlank()) null
                else SmbConfig(host = h, share = s, path = p.ifBlank { "/" }, username = u, password = pw, domain = d)
            }
        }
    }
}
