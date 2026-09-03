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

    // NEVER leak password via data-class toString (logs, crash reports).
    override fun toString(): String =
        "SmbConfig(host=$host, share=$share, path=$path, username=$username, password=[REDACTED], domain=$domain)"

    companion object {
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
