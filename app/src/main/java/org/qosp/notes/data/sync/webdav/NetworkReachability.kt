package org.qosp.notes.data.sync.webdav

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Socket

object NetworkReachability {

    /**
     * Check if detectionHost is reachable on local network.
     * Tries: 1) DNS + isReachable (ICMP may be blocked) 2) TCP connect to common ports 80,443,5006,8080
     * Host may be "192.168.1.10", "nas.local", "nas.local:5006" or "https://nas.local".
     */
    suspend fun isHostReachable(rawHost: String, timeoutMs: Int = 1500): Boolean = withContext(Dispatchers.IO) {
        val host = sanitizeHost(rawHost) ?: return@withContext false
        val port = extractPort(rawHost)

        // 1. Try InetAddress.isReachable (works for some, but ICMP often blocked)
        try {
            val addr = InetAddress.getByName(host)
            if (addr.isReachable(timeoutMs)) return@withContext true
        } catch (_: Exception) {
            // ignore, try TCP
        }

        // 2. Try TCP connect to explicit port or common ports
        val portsToTry = if (port != null) listOf(port) else listOf(80, 443, 5006, 5005, 8080, 8443)
        for (p in portsToTry) {
            try {
                Socket().use { socket ->
                    socket.connect(InetSocketAddress(host, p), timeoutMs)
                    return@withContext true
                }
            } catch (_: Exception) {
                continue
            }
        }
        false
    }

    private fun sanitizeHost(raw: String): String? {
        var h = raw.trim()
        if (h.isEmpty()) return null
        // Strip scheme
        h = h.replace(Regex("^https?://"), "")
        // Strip path
        h = h.substringBefore("/")
        // Strip port
        h = h.substringBefore(":")
        // Strip user@ if any
        h = h.substringAfterLast("@")
        return h.takeIf { it.isNotEmpty() }
    }

    private fun extractPort(raw: String): Int? {
        var h = raw.trim().replace(Regex("^https?://"), "").substringBefore("/")
        // h may be host:port
        val idx = h.lastIndexOf(':')
        if (idx == -1) return null
        val portStr = h.substring(idx + 1)
        return portStr.toIntOrNull()
    }
}
