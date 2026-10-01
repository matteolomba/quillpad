package org.qosp.notes.data.sync.core

import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds

/**
 * Retry rules for remote pushes. Only transient network failures retry —
 * auth/config errors (401/403, logon failure, SSL, missing share) fail fast.
 */
object RetryPolicy {
    const val MAX_ATTEMPTS = 3

    private val delays: List<Duration> = listOf(5.seconds, 20.seconds, 60.seconds)

    fun delayFor(attempt: Int): Duration =
        delays.getOrElse(attempt.coerceAtLeast(0)) { delays.last() }

    fun isRetryable(e: Throwable): Boolean {
        val msg = (e.message ?: "").lowercase()
        // Permanent: bad credentials / access / config. Never retry.
        if (msg.contains("401") || msg.contains("403") || msg.contains("404")) return false
        if (msg.contains("status_logon_failure")) return false
        if (msg.contains("status_bad_network_name")) return false
        if (msg.contains("ssl") || msg.contains("pin mismatch") || msg.contains("certificate")) return false
        if (msg.contains("status_access_denied")) return false
        return when (e) {
            // Retrying cannot help: the name stays taken until the user changes it.
            is RemoteNameCollisionException -> false
            is UnknownHostException -> true // transient DNS failure
            is retrofit2.HttpException -> e.code() == 429 || e.code() >= 500
            is com.hierynomus.mssmb2.SMBApiException ->
                msg.contains("timeout") || msg.contains("timed out") || msg.contains("connection")
            else -> msg.contains("timeout") || msg.contains("timed out") ||
                msg.contains("connection") || msg.contains("network") ||
                msg.contains("unreachable") || msg.contains("ehostunreach")
        }
    }
}
