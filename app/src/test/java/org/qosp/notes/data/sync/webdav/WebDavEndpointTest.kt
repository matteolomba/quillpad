package org.qosp.notes.data.sync.webdav

import org.junit.Assert.assertEquals
import org.junit.Test

class WebDavEndpointTest {
    @Test
    fun effectivePrefersHomeWhenNoDetection() = kotlinx.coroutines.test.runTest {
        val cfg = WebDavConfig(
            homeUrl = "https://nas.local/notes/",
            awayUrl = "https://nas.example.com/notes/",
            detectionHost = "",
            username = "u",
            password = "p",
            remotePath = "/notes/",
            trustMode = org.qosp.notes.preferences.WebDavTrustMode.SYSTEM,
            pinnedCertHash = null,
        )
        assertEquals("https://nas.local/notes/", cfg.effectiveBaseUrl())
    }

    @Test
    fun collectionJoinsBaseAndPath() = kotlinx.coroutines.test.runTest {
        val cfg = WebDavConfig(
            homeUrl = "https://nas.local/",
            awayUrl = "",
            detectionHost = "",
            username = "u",
            password = "p",
            remotePath = "/notes/",
            trustMode = org.qosp.notes.preferences.WebDavTrustMode.SYSTEM,
            pinnedCertHash = null,
        )
        assertEquals("https://nas.local/notes/", cfg.effectiveCollectionUrl())
    }
}
