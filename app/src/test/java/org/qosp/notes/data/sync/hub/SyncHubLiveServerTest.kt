package org.qosp.notes.data.sync.hub

import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.put
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.qosp.notes.data.model.Attachment
import org.qosp.notes.data.model.IdMapping
import org.qosp.notes.data.model.Note
import org.qosp.notes.data.sync.core.AvailabilityStatus
import org.qosp.notes.preferences.CloudService
import java.io.InputStream
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread

/**
 * End-to-end on the JVM: SyncHubBackend over real HTTP (OkHttp) against a
 * minimal socket server speaking the sync-hub v1 contract.
 */
class SyncHubLiveServerTest {

    private data class StoredDoc(
        var revision: Int,
        var seq: Long,
        var payload: JsonObject?,
        var deleted: Boolean = false,
    )

    private val docs = mutableMapOf<String, StoredDoc>()
    private val blobs = mutableMapOf<String, ByteArray>()
    private var seq = 0L
    private lateinit var serverSocket: ServerSocket
    @Volatile private var running = true
    private val json = Json { ignoreUnknownKeys = true }

    @Before
    fun setUp() {
        running = true
        serverSocket = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        thread(isDaemon = true) {
            while (running) {
                try {
                    val socket = serverSocket.accept()
                    thread(isDaemon = true) {
                        socket.use { serve(it.getInputStream(), it.getOutputStream()) }
                    }
                } catch (e: Exception) {
                }
            }
        }
    }

    @After
    fun tearDown() {
        running = false
        runCatching { serverSocket.close() }
    }

    private fun serve(input: InputStream, output: java.io.OutputStream) {
        val reader = input.bufferedReader()
        val requestLine = reader.readLine() ?: return
        val parts = requestLine.split(" ")
        if (parts.size < 2) return
        val method = parts[0]
        val rawPath = parts[1]
        var contentLength = 0
        while (true) {
            val line = reader.readLine() ?: break
            if (line.isEmpty()) break
            if (line.startsWith("Content-Length:", ignoreCase = true)) {
                contentLength = line.substringAfter(":").trim().toIntOrNull() ?: 0
            }
        }
        val body = if (contentLength > 0) {
            val chars = CharArray(contentLength)
            var read = 0
            while (read < contentLength) {
                val n = reader.read(chars, read, contentLength - read)
                if (n < 0) break
                read += n
            }
            String(chars, 0, read).toByteArray()
        } else {
            byteArrayOf()
        }
        val path = rawPath.substringBefore("?")
        val (status, responseBody) = handle(method, path, body)
        val header = "HTTP/1.1 $status X\r\nContent-Length: ${responseBody.size}\r\nConnection: close\r\n\r\n"
        output.write(header.toByteArray())
        if (method != "HEAD") output.write(responseBody)
        output.flush()
    }

    private fun handle(method: String, path: String, body: ByteArray): Pair<Int, ByteArray> {
        return try {
            when {
                path == "/v1/quillpad/changes" -> 200 to """{"items":[]}""".toByteArray()

                path == "/v1/quillpad/snapshot" -> {
                    val items = docs.entries
                        .filter { !it.value.deleted }
                        .joinToString(",") { (key, doc) ->
                            docJson(key.substringBefore("/"), key.substringAfter("/"), doc)
                        }
                    200 to """{"items":[$items]}""".toByteArray()
                }

                path.startsWith("/v1/quillpad/blobs/") -> {
                    val sha = path.substringAfterLast("/")
                    when (method) {
                        "HEAD" -> (if (blobs.containsKey(sha)) 200 else 404) to byteArrayOf()
                        "PUT" -> {
                            blobs[sha] = body
                            200 to """{"sha256":"$sha"}""".toByteArray()
                        }

                        "GET" -> blobs[sha]?.let { 200 to it } ?: (404 to byteArrayOf())
                        else -> 405 to byteArrayOf()
                    }
                }

                path.startsWith("/v1/quillpad/entities/") -> {
                    val rest = path.removePrefix("/v1/quillpad/entities/")
                    val type = rest.substringBefore("/")
                    val id = rest.substringAfter("/")
                    val key = "$type/$id"
                    when (method) {
                        "GET" -> {
                            val doc = docs[key]
                            if (doc == null) 404 to """{"code":"not_found"}""".toByteArray()
                            else 200 to docJson(type, id, doc).toByteArray()
                        }

                        "PUT" -> {
                            val request = json.parseToJsonElement(body.decodeToString()).jsonObject
                            val baseRevision = request["baseRevision"]?.jsonPrimitive?.intOrNull ?: 0
                            val current = docs[key]
                            val currentRevision = current?.revision ?: 0
                            if (baseRevision != currentRevision) {
                                val conflictBody = buildJsonObject {
                                    put("code", "conflict_revision")
                                    put(
                                        "document",
                                        current?.let {
                                            json.parseToJsonElement(docJson(type, id, it)).jsonObject
                                        } ?: JsonObject(emptyMap()),
                                    )
                                }.toString()
                                409 to conflictBody.toByteArray()
                            } else {
                                seq++
                                val stored = StoredDoc(
                                    revision = currentRevision + 1,
                                    seq = seq,
                                    payload = request["payload"]?.jsonObject,
                                )
                                docs[key] = stored
                                200 to docJson(type, id, stored).toByteArray()
                            }
                        }

                        "DELETE" -> {
                            val current = docs[key]
                            if (current == null) {
                                404 to """{"code":"not_found"}""".toByteArray()
                            } else {
                                val request = json.parseToJsonElement(body.decodeToString()).jsonObject
                                val baseRevision = request["baseRevision"]?.jsonPrimitive?.intOrNull ?: 0
                                if (baseRevision != current.revision) {
                                    409 to """{"code":"conflict_revision"}""".toByteArray()
                                } else {
                                    seq++
                                    current.revision += 1
                                    current.seq = seq
                                    current.deleted = true
                                    current.payload = null
                                    200 to docJson(type, id, current).toByteArray()
                                }
                            }
                        }

                        else -> 405 to byteArrayOf()
                    }
                }

                else -> 404 to byteArrayOf()
            }
        } catch (e: Exception) {
            500 to """{"code":"internal","message":"${e.message}"}""".toByteArray()
        }
    }

    private fun docJson(type: String, id: String, doc: StoredDoc): String = buildJsonObject {
        put("app", "quillpad")
        put("type", type)
        put("id", id)
        put("schemaVersion", 1)
        put("revision", doc.revision)
        put("seq", doc.seq)
        put("updatedAt", "2026-01-01T00:00:00Z")
        if (doc.deleted) put("deletedAt", "2026-01-01T00:00:00Z")
        val payload = doc.payload
        if (payload != null) put("payload", payload)
    }.toString()

    private fun backend() = SyncHubBackend(
        context = null,
        config = SyncHubConfig(
            baseUrl = "http://127.0.0.1:${serverSocket.localPort}",
            token = "test-token",
        ),
        notebookDao = null,
        attachmentBytes = { att -> if (att.fileName == "photo.jpg") "fake-image-bytes".toByteArray() else null },
    )

    @Test
    fun crudOverRealHttp() = runBlocking {
        val backend = backend()
        assertTrue(backend.isAvailable() is AvailabilityStatus.Available)

        val uid = "22222222-3333-4444-5555-666666666666"
        val note = Note(
            id = 7L,
            uid = uid,
            syncId = "cafe0001",
            title = "live note",
            content = "hello hub",
            creationDate = 100L,
            modifiedDate = 200L,
            attachments = listOf(
                Attachment(type = Attachment.Type.IMAGE, path = "/local/photo.jpg", fileName = "photo.jpg")
            ),
        )

        val created = backend.createNote(note)
        assertEquals(uid, created.idStr)
        assertTrue(created.extra!!.startsWith("rev:1\n"))
        assertEquals(1, blobs.size)

        val all = backend.getAll()
        assertEquals(1, all!!.size)
        assertEquals("live note", all[0].title)

        val mapping = IdMapping(
            localNoteId = 7L,
            remoteNoteId = uid.hashCode().toLong(),
            provider = CloudService.SYNC_HUB,
            extras = created.extra,
            isDeletedLocally = false,
            storageUri = uid,
        )
        val updated = backend.updateNote(note.copy(title = "edited", modifiedDate = 300L), mapping)
        assertTrue(updated.extras!!.startsWith("rev:2\n"))

        assertTrue(backend.deleteNote(updated))
        assertTrue(backend.getAll()!!.isEmpty())
    }
}
