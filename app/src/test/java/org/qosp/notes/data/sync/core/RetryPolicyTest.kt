package org.qosp.notes.data.sync.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException

class RetryPolicyTest {
    @Test
    fun transientNetworkErrorsRetry() {
        assertTrue(RetryPolicy.isRetryable(SocketTimeoutException("timed out")))
        assertTrue(RetryPolicy.isRetryable(UnknownHostException("nas.local")))
        assertTrue(RetryPolicy.isRetryable(ConnectException("connection refused")))
        assertTrue(RetryPolicy.isRetryable(java.io.IOException("Network unreachable")))
    }

    @Test
    fun permanentErrorsDoNotRetry() {
        assertFalse(RetryPolicy.isRetryable(RuntimeException("401 Unauthorized")))
        assertFalse(RetryPolicy.isRetryable(RuntimeException("403 Forbidden")))
        assertFalse(RetryPolicy.isRetryable(RuntimeException("STATUS_LOGON_FAILURE")))
        assertFalse(RetryPolicy.isRetryable(RuntimeException("STATUS_BAD_NETWORK_NAME")))
        assertFalse(RetryPolicy.isRetryable(SSLHandshakeException("PKIX path building failed")))
        assertFalse(RetryPolicy.isRetryable(RuntimeException("Certificate pin mismatch")))
    }

    @Test
    fun delaysGrowWithAttempts() {
        val first = RetryPolicy.delayFor(0)
        val second = RetryPolicy.delayFor(1)
        val third = RetryPolicy.delayFor(2)
        assertTrue(second >= first)
        assertTrue(third >= second)
    }
}
