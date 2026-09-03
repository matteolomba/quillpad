package org.qosp.notes.data.sync.smb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SmbUrlParseTest {
    @Test
    fun parseFullUrl() {
        val parts = SmbConfig.parseUrl("smb://nas.local/notes/sub")
        assertEquals(Triple("nas.local", "notes", "/sub/"), parts)
    }

    @Test
    fun parseWithoutScheme() {
        val parts = SmbConfig.parseUrl("nas.local/notes")
        assertEquals(Triple("nas.local", "notes", "/"), parts)
    }

    @Test
    fun parseStripsUserinfo() {
        val parts = SmbConfig.parseUrl("smb://quill@nas.local:1445/notes")
        assertEquals(Triple("nas.local:1445", "notes", "/"), parts)
    }

    @Test
    fun parseRejectsMissingShare() {
        assertNull(SmbConfig.parseUrl("smb://nas.local"))
        assertNull(SmbConfig.parseUrl(""))
        assertNull(SmbConfig.parseUrl("smb://"))
    }

    @Test
    fun splitHostPortCases() {
        assertEquals("nas.local" to 445, SmbConfig.splitHostPort("nas.local"))
        assertEquals("nas.local" to 1445, SmbConfig.splitHostPort("nas.local:1445"))
        assertEquals("::1" to 445, SmbConfig.splitHostPort("[::1]:445"))
        assertEquals("nas.local:bad" to 445, SmbConfig.splitHostPort("nas.local:bad"))
    }
}
