package org.qosp.notes.ui.utils

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.wifi.WifiManager
import androidx.core.content.getSystemService
import org.qosp.notes.preferences.CloudService
import org.qosp.notes.preferences.PreferenceRepository
import org.qosp.notes.preferences.SyncMode
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

class ConnectionManager(private val context: Context) {

    fun isConnectionAvailable(
        syncMode: SyncMode?,
        cloudService: CloudService?,
        allowedSsids: List<String> = emptyList(),
    ): Boolean {
        if (cloudService != CloudService.NEXTCLOUD && cloudService != CloudService.WEBDAV && cloudService != CloudService.SMB && cloudService != CloudService.SYNC_HUB) return true
        val connectivityManager = context.getSystemService<ConnectivityManager>() ?: return false
        val network = connectivityManager.activeNetwork ?: return false
        val capabilities = connectivityManager.getNetworkCapabilities(network) ?: return false
        return when {
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> {
                if (allowedSsids.isEmpty()) return true
                val current = currentWifiSsid() ?: return true // fail OPEN when undeterminable
                allowedSsids.any { it.equals(current, ignoreCase = true) }
            }
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> true
            capabilities.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> syncMode == SyncMode.ALWAYS
            else -> true
        }
    }

    /**
     * Best-effort current Wi-Fi SSID, without quotes.
     * Prefers `NetworkCapabilities.transportInfo` (WifiInfo, API 29+), falls back
     * to `WifiManager.connectionInfo` (deprecated but still working).
     * Returns null when undeterminable (no permission, location off) → callers fail OPEN,
     * never block sync for missing permission.
     */
    fun currentWifiSsid(): String? {
        return try {
            val connectivityManager = context.getSystemService<ConnectivityManager>()
            val network = connectivityManager?.activeNetwork
            val capabilities = network?.let { connectivityManager.getNetworkCapabilities(it) }
            val fromCaps = (capabilities?.transportInfo as? android.net.wifi.WifiInfo)?.ssid
            val ssid = (fromCaps ?: legacySsid()).trim().removeSurrounding("\"")
            if (ssid.isBlank() || ssid == "<unknown ssid>") null else ssid
        } catch (_: SecurityException) {
            null
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun legacySsid(): String {
        val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
            ?: return ""
        return wifi.connectionInfo?.ssid ?: ""
    }

    companion object {
        fun ssidsFlow(preferenceRepository: PreferenceRepository): Flow<List<String>> =
            preferenceRepository.getEncryptedString(PreferenceRepository.SYNC_WIFI_SSIDS).map { parseSsids(it) }

        fun parseSsids(raw: String): List<String> =
            raw.split(",").map { it.trim().removeSurrounding("\"") }.filter { it.isNotEmpty() }

        fun formatSsids(ssids: List<String>): String = ssids.joinToString(", ")
    }
}
