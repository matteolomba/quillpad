package org.qosp.notes.data.sync.core

import org.qosp.notes.data.sync.webdav.NetworkReachability

/**
 * Shared home/away endpoint resolution for LAN backends (WebDAV, SMB).
 * When [detectionHost] is blank, [home] wins (fallback [away]).
 * Otherwise the host is probed: reachable → [home], else [away] (fallback [home]).
 */
data class HomeAway(
    val home: String,
    val away: String,
    val detectionHost: String,
) {
    suspend fun effective(): String {
        val h = home.trim()
        val a = away.trim()
        val host = detectionHost.trim()
        if (host.isEmpty()) {
            return h.ifEmpty { a }
        }
        val useHome = try {
            NetworkReachability.isHostReachable(host)
        } catch (_: Exception) {
            false
        }
        return if (useHome) {
            h.ifEmpty { a }
        } else {
            a.ifEmpty { h }
        }
    }
}
