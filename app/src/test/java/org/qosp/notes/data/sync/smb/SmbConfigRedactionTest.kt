package org.qosp.notes.data.sync.smb

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SmbConfigRedactionTest {
    @Test
    fun toString_neverContainsPassword() {
        val config = SmbConfig(
            homeUrl = "smb://nas.local/notes",
            awayUrl = "",
            detectionHost = "",
            username = "quill",
            password = "s3cr3t-pw",
            domain = ""
        )
        val str = config.toString()
        assertFalse("toString leaks password", str.contains("s3cr3t-pw"))
        assertTrue("toString must mark redaction", str.contains("[REDACTED]"))
        assertTrue("toString keeps non-secret fields", str.contains("nas.local") && str.contains("quill"))
    }
}
