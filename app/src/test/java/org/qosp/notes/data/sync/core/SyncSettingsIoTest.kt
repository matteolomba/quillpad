package org.qosp.notes.data.sync.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SyncSettingsIoTest {
    @Test
    fun roundTripKeepsAllowlistedKeys() {
        val json = SyncSettingsIo.export(
            mapOf(
                "SMB_URL_HOME" to "smb://nas/notes",
                "SMB_PASSWORD" to "secret",
                "UNKNOWN_KEY" to "x"
            ),
            mapOf("sync_mode" to "WIFI", "bogus" to "y")
        )
        val parsed = SyncSettingsIo.parse(json)
        assertEquals(mapOf("SMB_URL_HOME" to "smb://nas/notes"), parsed.strings)
        assertEquals(mapOf("sync_mode" to "WIFI"), parsed.enums)
    }

    @Test
    fun rejectsUnknownKeysAndVersions() {
        try {
            SyncSettingsIo.parse("""{"formatVersion":1,"strings":{"EVIL":"x"},"enums":{}}""")
            fail("must reject unknown keys")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Unknown keys"))
        }
        try {
            SyncSettingsIo.parse("""{"formatVersion":99,"strings":{},"enums":{}}""")
            fail("must reject versions")
        } catch (e: IllegalArgumentException) {
            assertTrue(e.message!!.contains("Unsupported version"))
        }
    }

    @Test
    fun rejectsPasswordKeys() {
        // SMB_PASSWORD is neither exportable nor importable: any rejection is correct.
        try {
            SyncSettingsIo.parse("""{"formatVersion":1,"strings":{"SMB_PASSWORD":"x"},"enums":{}}""")
            fail("must reject password keys")
        } catch (_: IllegalArgumentException) {
        }
    }
}
