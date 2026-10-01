package org.qosp.notes.data.sync.webdav

import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test
import org.qosp.notes.data.sync.core.AvailabilityStatus
import org.qosp.notes.preferences.PreferenceRepository
import org.qosp.notes.preferences.WebDavTrustMode

class WebDavBackendTest {
    @org.junit.Before
    fun setup() {
        // android.util.Base64 is a stub on JVM unit tests: delegate to java.util.Base64.
        io.mockk.mockkStatic(android.util.Base64::class)
        every { android.util.Base64.encodeToString(any<ByteArray>(), any()) } answers {
            java.util.Base64.getEncoder().encodeToString(firstArg())
        }
    }

    @Test
    fun testWebDavIsAvailableAndCrud() = runBlocking {
        // Mock the provider instead and hand the backend a real OkHttpClient.
        val provider = mockk<WebDavClientProvider>()
        coEvery { provider.getClientFor(any(), any()) } returns okhttp3.OkHttpClient()
        coEvery { provider.getClient() } returns okhttp3.OkHttpClient()
        val config = WebDavConfig(
            homeUrl = "http://127.0.0.1:8181/",
            awayUrl = "",
            detectionHost = "",
            username = "user",
            password = "pass",
            remotePath = "/",
            trustMode = WebDavTrustMode.SYSTEM,
            pinnedCertHash = null
        )
        val backend = WebDavBackend(config, provider)
        val status = backend.isAvailable()
        println("webdav isAvailable: $status")
        org.junit.Assume.assumeTrue("WebDAV server not available, skipping: $status", status is AvailabilityStatus.Available)

        val note = org.qosp.notes.data.model.Note(title = "TestWebDAV", content = "Hello WebDAV", isMarkdownEnabled = true)
        val created = backend.createNote(note)
        println("created: $created")
        assertTrue(created.title == "TestWebDAV")

        val all = backend.getAll()
        println("getAll: ${all?.size} ${all?.map { it.title }}")
        assertTrue(all != null && all.any { it.title == "TestWebDAV" })

        val mapping = org.qosp.notes.data.model.IdMapping(localNoteId = 1L, remoteNoteId = null, provider = org.qosp.notes.preferences.CloudService.WEBDAV, extras = created.extra, isDeletedLocally = false, storageUri = created.idStr)
        val fetched = backend.getNote(mapping)
        println("fetched: $fetched")
        assertTrue(fetched != null && fetched.content?.contains("Hello WebDAV") == true)

        val updated = note.copy(content = "Hello WebDAV updated")
        val updatedMapping = backend.updateNote(updated, mapping)
        println("updatedMapping: $updatedMapping")
        val fetched2 = backend.getNote(updatedMapping)
        println("fetched2: $fetched2")
        assertTrue(fetched2?.content?.contains("updated") == true)

        val deleted = backend.deleteNote(updatedMapping)
        println("deleted: $deleted")
        assertTrue(deleted)

        val all2 = backend.getAll()
        println("getAll after delete: ${all2?.size}")
        assertTrue(all2?.none { it.title == "TestWebDAV" } == true)
    }

    @Test
    fun testTwoUntitledNotesGetSeparateFilesAndSurviveRoundTrip() = runBlocking {
        val provider = mockk<WebDavClientProvider>()
        coEvery { provider.getClientFor(any(), any()) } returns okhttp3.OkHttpClient()
        val config = WebDavConfig(
            homeUrl = "http://127.0.0.1:8181/", awayUrl = "", detectionHost = "",
            username = "user", password = "pass", remotePath = "/",
            trustMode = WebDavTrustMode.SYSTEM, pinnedCertHash = null
        )
        val backend = WebDavBackend(config, provider)
        val status = backend.isAvailable()
        org.junit.Assume.assumeTrue("WebDAV server not available, skipping: $status", status is AvailabilityStatus.Available)

        val first = backend.createNote(org.qosp.notes.data.model.Note(id = 901L, title = "", content = "primo", isMarkdownEnabled = true))
        val second = backend.createNote(org.qosp.notes.data.model.Note(id = 902L, title = "", content = "secondo", isMarkdownEnabled = true))
        println("untitled files: ${first.idStr} | ${second.idStr}")

        // The bug: both landed on the same Untitled.md and one destroyed the other.
        org.junit.Assert.assertNotEquals("untitled notes must not share a file", first.idStr, second.idStr)

        // Each file keeps its own content, and the blank title round-trips as blank.
        val all = backend.getAll()!!
        val firstRemote = all.first { it.idStr == first.idStr }
        val secondRemote = all.first { it.idStr == second.idStr }
        assertEquals("primo", firstRemote.content)
        assertEquals("secondo", secondRemote.content)
        assertEquals("", firstRemote.title)
        assertEquals("", secondRemote.title)

        backend.deleteNote(org.qosp.notes.data.model.IdMapping(localNoteId = 901L, remoteNoteId = null, provider = org.qosp.notes.preferences.CloudService.WEBDAV, extras = null, isDeletedLocally = false, storageUri = first.idStr))
        backend.deleteNote(org.qosp.notes.data.model.IdMapping(localNoteId = 902L, remoteNoteId = null, provider = org.qosp.notes.preferences.CloudService.WEBDAV, extras = null, isDeletedLocally = false, storageUri = second.idStr))
        Unit
    }

    @Test
    fun testRenameKeepsIdentityAndBodyInFrontmatter() = runBlocking {
        val provider = mockk<WebDavClientProvider>()
        coEvery { provider.getClientFor(any(), any()) } returns okhttp3.OkHttpClient()
        val config = WebDavConfig(
            homeUrl = "http://127.0.0.1:8181/", awayUrl = "", detectionHost = "",
            username = "user", password = "pass", remotePath = "/",
            trustMode = WebDavTrustMode.SYSTEM, pinnedCertHash = null
        )
        val backend = WebDavBackend(config, provider)
        val status = backend.isAvailable()
        org.junit.Assume.assumeTrue("WebDAV server not available, skipping: $status", status is AvailabilityStatus.Available)

        val syncId = "a1b2c3d4"
        val note = org.qosp.notes.data.model.Note(
            id = 910L, title = "Prima", content = "contenuto", isMarkdownEnabled = true, syncId = syncId,
        )
        val created = backend.createNote(note)
        println("rename syncId round-trip: created=${created.syncId} idStr=${created.idStr}")

        val mapping = org.qosp.notes.data.model.IdMapping(
            localNoteId = 910L, remoteNoteId = null,
            provider = org.qosp.notes.preferences.CloudService.WEBDAV,
            extras = created.extra, isDeletedLocally = false, storageUri = created.idStr,
        )
        val renamed = backend.updateNote(note.copy(title = "Dopo"), mapping)
        println("renamed to: ${renamed.storageUri}")

        val all = backend.getAll()!!
        val after = all.first { it.idStr == renamed.storageUri }
        assertEquals("Dopo", after.title)
        assertEquals("contenuto", after.content)
        assertEquals("Identity survives the rename", syncId, after.syncId)

        backend.deleteNote(renamed)
        Unit
    }


    @Test
    fun testSameTitleDoesNotOverwriteTheOtherNote() = runBlocking {
        val provider = mockk<WebDavClientProvider>()
        coEvery { provider.getClientFor(any(), any()) } returns okhttp3.OkHttpClient()
        val config = WebDavConfig(
            homeUrl = "http://127.0.0.1:8181/", awayUrl = "", detectionHost = "",
            username = "user", password = "pass", remotePath = "/",
            trustMode = WebDavTrustMode.SYSTEM, pinnedCertHash = null
        )
        val backend = WebDavBackend(config, provider)
        val status = backend.isAvailable()
        org.junit.Assume.assumeTrue("WebDAV server not available, skipping: $status", status is AvailabilityStatus.Available)

        val first = org.qosp.notes.data.model.Note(
            id = 920L, title = "Spesa", content = "prima", isMarkdownEnabled = true, syncId = "aaaaaaaa",
        )
        val second = first.copy(id = 921L, content = "seconda", syncId = "bbbbbbbb")
        backend.createNote(first)

        // The second note cannot take the same name: refusing is the safe outcome.
        val refused = try {
            backend.createNote(second)
            false
        } catch (e: org.qosp.notes.data.sync.core.RemoteNameCollisionException) {
            println("collision refused for ${e.fileName} (occupied by ${e.existingSyncId})")
            true
        }
        assertTrue("second note must not overwrite the first", refused)

        // And the first note is intact on disk.
        val stored = backend.getAll()!!.first { it.title == "Spesa" }
        assertEquals("prima", stored.content)
        assertEquals("aaaaaaaa", stored.syncId)
        backend.deleteNote(
            org.qosp.notes.data.model.IdMapping(
                localNoteId = 920L, remoteNoteId = null,
                provider = org.qosp.notes.preferences.CloudService.WEBDAV,
                extras = null, isDeletedLocally = false, storageUri = stored.idStr,
            )
        )
        Unit
    }
    @Test
    fun testValidateFullAccessAndReadOnlyDenial() = runBlocking {
        val provider = mockk<WebDavClientProvider>()
        coEvery { provider.getClientFor(any(), any()) } returns okhttp3.OkHttpClient()
        fun cfg(url: String) = WebDavConfig(
            homeUrl = url, awayUrl = "", detectionHost = "",
            username = "user", password = "pass", remotePath = "/",
            trustMode = WebDavTrustMode.SYSTEM, pinnedCertHash = null
        )
        val ok = ValidateWebDav(provider)(cfg("http://127.0.0.1:8181/"))
        println("validate rw: $ok")
        org.junit.Assume.assumeTrue("WebDAV server not available, skipping: $ok", ok is AvailabilityStatus.Available)

        val denied = ValidateWebDav(provider)(cfg("http://127.0.0.1:8182/"))
        println("validate ro: $denied")
        assertTrue(denied is AvailabilityStatus.Unavailable)
        assertTrue((denied as AvailabilityStatus.Unavailable).reason.contains("denied", ignoreCase = true))
    }

    @Test
    fun testNotebookMetaRoundTripIsInvisibleToSync() = runBlocking {
        val provider = mockk<WebDavClientProvider>()
        coEvery { provider.getClientFor(any(), any()) } returns okhttp3.OkHttpClient()
        val config = WebDavConfig(
            homeUrl = "http://127.0.0.1:8181/", awayUrl = "", detectionHost = "",
            username = "user", password = "pass", remotePath = "/",
            trustMode = WebDavTrustMode.SYSTEM, pinnedCertHash = null
        )
        val backend = WebDavBackend(config, provider)
        val status = backend.isAvailable()
        org.junit.Assume.assumeTrue("WebDAV server not available, skipping: $status", status is AvailabilityStatus.Available)

        assertEquals("My Note.md", backend.metaKeyForId("http://127.0.0.1:8181/notes/My%20Note.md"))
        val meta = mapOf("TestWebDAV.md" to "Work")
        backend.writeNotebookMeta(meta)
        assertEquals(meta, backend.readNotebookMeta())
        val all = backend.getAll()
        assertTrue(all?.none { it.title.contains("quillpad-meta") } == true)
        backend.writeNotebookMeta(emptyMap())
        assertTrue(backend.readNotebookMeta().isEmpty())
    }
}

class WebDavSecurityTest {
    @org.junit.Before
    fun setup() {
        io.mockk.mockkStatic(android.util.Log::class)
        io.mockk.every { android.util.Log.e(any(), any()) } returns 0
        io.mockk.every { android.util.Log.e(any(), any(), any()) } returns 0
    }

    private fun backend(): WebDavBackend {
        val config = WebDavConfig(
            homeUrl = "https://nas.local:5006/remote.php/webdav/notes/",
            awayUrl = "",
            detectionHost = "",
            username = "u",
            password = "p",
            remotePath = "/notes/",
            trustMode = WebDavTrustMode.SYSTEM,
            pinnedCertHash = null,
        )
        val provider = mockk<WebDavClientProvider>(relaxed = true)
        return WebDavBackend(config, provider)
    }

    @Test
    fun `PROPFIND with DOCTYPE is rejected without parsing entities`() {
        val xxe = """<?xml version="1.0"?>
<!DOCTYPE response [<!ENTITY xxe SYSTEM "file:///etc/passwd">]>
<D:multistatus xmlns:D="DAV:"><D:response><D:href>/notes/&xxe;.md</D:href></D:response></D:multistatus>"""
        val parsed = backend().parsePropfind(xxe, "https://nas.local:5006/remote.php/webdav/notes/")
        // Hardened parser refuses DOCTYPE entirely: no resources, no entity expansion, no crash.
        org.junit.Assert.assertTrue(parsed.isEmpty())
    }

    @Test
    fun `PROPFIND without DOCTYPE still parses`() {
        val xml = """<?xml version="1.0"?>
<D:multistatus xmlns:D="DAV:"><D:response><D:href>/notes/hello.md</D:href><D:propstat><D:prop><D:getetag>"abc"</D:getetag></D:prop></D:propstat></D:response></D:multistatus>"""
        val parsed = backend().parsePropfind(xml, "https://nas.local:5006/remote.php/webdav/notes/")
        org.junit.Assert.assertEquals(1, parsed.size)
        org.junit.Assert.assertEquals("abc", parsed[0].etag)
    }

    @Test
    fun `absolute href off-origin never becomes request target`() {
        val b = backend()
        val base = "https://nas.local:5006/remote.php/webdav/notes/"
        // Same origin passes through.
        org.junit.Assert.assertEquals(
            "https://nas.local:5006/other/file.md",
            b.resolveHref(base, "https://nas.local:5006/other/file.md"),
        )
        // Attacker host: credentials must not follow — folded back under our collection.
        val evil = b.resolveHref(base, "https://evil.example/file.md")
        org.junit.Assert.assertTrue(evil.startsWith(base))
        org.junit.Assert.assertFalse(evil.contains("evil.example"))
    }

    @Test
    fun `relative href resolves under collection origin`() {
        val b = backend()
        val base = "https://nas.local:5006/remote.php/webdav/notes/"
        org.junit.Assert.assertEquals(
            "https://nas.local:5006/remote.php/webdav/notes/a.md",
            b.resolveHref(base, "/remote.php/webdav/notes/a.md"),
        )
    }
}
