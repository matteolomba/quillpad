package org.qosp.notes.ui.utils

import org.junit.Assert.assertEquals
import org.junit.Test

class SsidListTest {
    @Test
    fun parseDedupesAndTrims() {
        val parsed = ConnectionManager.parseSsids("Casa, casa , \"Ufficio\", ,")
        assertEquals(listOf("Casa", "casa", "Ufficio"), parsed)
    }

    @Test
    fun formatRoundTrip() {
        val list = listOf("Casa", "Ufficio")
        assertEquals(list, ConnectionManager.parseSsids(ConnectionManager.formatSsids(list)))
    }

    @Test
    fun emptyStaysEmpty() {
        assertEquals(emptyList<String>(), ConnectionManager.parseSsids(""))
        assertEquals("", ConnectionManager.formatSsids(emptyList()))
    }

    @Test
    fun addIsIdempotentCaseInsensitive() {
        val current = mutableListOf("Casa")
        listOf("casa", "  UFFICIO ").forEach { raw ->
            ConnectionManager.parseSsids(raw).forEach { ssid ->
                if (current.none { it.equals(ssid, ignoreCase = true) }) current.add(ssid)
            }
        }
        assertEquals(listOf("Casa", "UFFICIO"), current)
    }
}
