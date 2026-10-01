package org.qosp.notes.data.sync.smb

import android.util.Log
import com.hierynomus.msdtyp.AccessMask
import com.hierynomus.msfscc.FileAttributes
import com.hierynomus.mssmb2.SMB2CreateDisposition
import com.hierynomus.mssmb2.SMB2ShareAccess
import com.hierynomus.smbj.SMBClient
import com.hierynomus.smbj.auth.AuthenticationContext
import com.hierynomus.smbj.share.DiskShare
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.qosp.notes.data.model.IdMapping
import org.qosp.notes.data.model.Note
import org.qosp.notes.data.sync.core.AvailabilityStatus
import org.qosp.notes.data.sync.core.RemoteNameCollisionException
import org.qosp.notes.data.sync.core.ISyncBackend
import org.qosp.notes.data.sync.core.SyncNote
import org.qosp.notes.data.sync.NOTEBOOK_META_FILENAME
import org.qosp.notes.data.sync.SyncFileName
import org.qosp.notes.data.sync.NoteFrontMatter
import org.qosp.notes.data.sync.encodeNotebookMeta
import org.qosp.notes.data.sync.parseNotebookMeta
import org.qosp.notes.preferences.CloudService
import java.util.EnumSet
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class SmbBackend(
    private val config: SmbConfig,
    private val timeSource: TimeSource = TimeSource.Monotonic
) : ISyncBackend {

    override val type: CloudService = CloudService.SMB
    private val tag = "SmbBackend"
    private val cacheExpiration = 30.seconds
    private var cachedStatus: AvailabilityStatus? = null
    private var cacheExpTime = timeSource.markNow()
    private val mutex = Mutex()

    /** Resolved endpoint for the current network (home/away via detection host). */
    private data class Endpoint(
        val hostPort: String,
        val bareHost: String,
        val port: Int,
        val share: String,
        val dir: String,
    )

    private suspend fun endpoint(): Endpoint {
        val (hostPort, share, path) = config.effectiveParts()
        val (bareHost, port) = SmbConfig.splitHostPort(hostPort)
        val dir = path.trim('/').let { if (it.isEmpty()) "" else it }
        return Endpoint(hostPort, bareHost, port, share, dir)
    }

    private val Note.smbFileName: String
        get() = SyncFileName.fileNameFor(
            title = title,
            localId = id,
            isMarkdown = isMarkdownEnabled,
            sanitize = { raw ->
                raw.replace(Regex("[/\\\\:*?\"<>|]"), "_")
                    .replace(Regex("\\.+\\.+"), "_")
            },
        )

    private fun Note.toStorableContent(): String = when {
        isList -> taskList.joinToString("\n") {
            val prefix = if (it.isDone) "- [x]" else "- [ ]"
            "$prefix ${it.content.trim()}"
        }
        else -> content
    }

    private fun filePath(ep: Endpoint, fileName: String): String =
        if (ep.dir.isEmpty()) fileName else "${ep.dir}/$fileName"

    private fun filePathFromIdStr(idStr: String): String {
        // idStr stored as smb://host/share/dir/file.md — strip scheme + host + share
        // generically so mappings survive home/away host changes.
        return if (idStr.startsWith("smb://", ignoreCase = true)) {
            val rest = idStr.substringAfter("://")
            val segments = rest.split('/').filter { it.isNotEmpty() }.drop(2)
            segments.joinToString("/")
        } else idStr
    }

    private fun idStrFor(ep: Endpoint, fileName: String): String =
        "smb://${ep.hostPort}/${ep.share}/${filePath(ep, fileName)}"

    private fun titleFromFileName(name: String): String = SyncFileName.titleFrom(name)

    private suspend fun <T> withShare(block: suspend (DiskShare, Endpoint) -> T): T = withContext(Dispatchers.IO) {
        val ep = endpoint()
        // Bound timeouts from settings: unreachable hosts fail fast instead of hanging.
        val smbClientConfig = com.hierynomus.smbj.SmbConfig.builder()
            .withTimeout(config.opTimeoutSec, java.util.concurrent.TimeUnit.SECONDS)
            .withSoTimeout(config.connectTimeoutSec, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        val client = SMBClient(smbClientConfig)
        var connection: com.hierynomus.smbj.connection.Connection? = null
        var session: com.hierynomus.smbj.session.Session? = null
        var share: DiskShare? = null
        try {
            connection = client.connect(ep.bareHost, ep.port)
            val pwChars = config.getPassword().toCharArray()
            try {
                val ac = AuthenticationContext(
                    config.username,
                    pwChars,
                    config.domain.ifBlank { ep.bareHost }
                )
                session = connection.authenticate(ac)
            } finally {
                java.util.Arrays.fill(pwChars, '\u0000')
            }
            val activeSession = requireNotNull(session) { "SMB session not established" }
            share = activeSession.connectShare(ep.share) as DiskShare
            // ensure directory exists
            val dir = ep.dir
            if (dir.isNotEmpty() && !share.folderExists(dir)) {
                try { share.mkdir(ep.dir) } catch (_: Exception) {}
            }
            block(share, ep)
        } finally {
            try { share?.close() } catch (_: Exception) {}
            try { session?.logoff() } catch (_: Exception) {}
            try { connection?.close() } catch (_: Exception) {}
            try { client.close() } catch (_: Exception) {}
        }
    }

    override suspend fun isAvailable(): AvailabilityStatus = mutex.withLock {
        if (cachedStatus != null && !cacheExpTime.hasPassedNow()) return@withLock cachedStatus!!
        val status = try {
            withShare { share, ep ->
                // Try list dir
                try {
                    share.list(ep.dir)
                } catch (e: Exception) {
                    // try to create dir then list again
                    if (ep.dir.isNotEmpty()) {
                        try { share.mkdir(ep.dir) } catch (_: Exception) {}
                        share.list(ep.dir)
                    } else throw e
                }
            }
            AvailabilityStatus.Available
        } catch (e: Exception) {
            val msg = e.message ?: e.toString()
            when {
                msg.contains("STATUS_LOGON_FAILURE", true) || msg.contains("authentication", true) ->
                    AvailabilityStatus.Unavailable("SMB authentication failed for ${config.username}")
                msg.contains("STATUS_BAD_NETWORK_NAME", true) ->
                    AvailabilityStatus.Unavailable("SMB share not found")
                msg.contains("UnknownHost", true) ->
                    AvailabilityStatus.Unavailable("Cannot reach SMB host")
                else -> AvailabilityStatus.Unavailable("SMB unavailable: $msg")
            }
        }
        cachedStatus = status
        cacheExpTime = timeSource.markNow() + cacheExpiration
        return@withLock status
    }

    /** Identity of the note currently stored at [path], null if absent or unreadable. */
    private fun existingSyncIdAt(share: DiskShare, path: String): String? {
        val alternate = path.replace("/", "\\")
        val raw = when {
            share.fileExists(path) -> readFile(share, path)
            share.fileExists(alternate) -> readFile(share, alternate)
            else -> null
        } ?: return null
        return NoteFrontMatter.parse(raw).syncId
    }

    override suspend fun createNote(note: Note): SyncNote = withContext(Dispatchers.IO) {
        val fileName = note.smbFileName
        val content = note.toStorableFileContent()
        withShare { share, ep ->
            val path = filePath(ep, fileName)
            Log.d(tag, "createNote: $fileName -> $path on ${ep.hostPort}/${ep.share}")
            // Never overwrite a file that belongs to another note: the title is
            // the file name, so two notes titled alike would destroy each other.
            val occupant = existingSyncIdAt(share, path)
            if (occupant != null && occupant != note.syncId) {
                throw RemoteNameCollisionException(fileName, occupant)
            }
            writeFile(share, path, content)
            val info = try { share.getFileInformation(path) } catch (_: Exception) { null }
            val lastMod = info?.basicInformation?.lastWriteTime?.toEpochMillis()?.div(1000) ?: (System.currentTimeMillis() / 1000)
            val etag = "${lastMod}:${content.length}"
            SyncNote(
                id = 0, idStr = idStrFor(ep, fileName), content = note.toStorableContent(),
                title = note.title, lastModified = lastMod, extra = etag, syncId = note.syncId,
            )
        }
    }

    override suspend fun updateNote(note: Note, mapping: IdMapping): IdMapping = withContext(Dispatchers.IO) {
        val oldIdStr = mapping.storageUri ?: ""
        val oldPath = filePathFromIdStr(oldIdStr)
        val newFileName = note.smbFileName
        val content = note.toStorableContent()
        Log.d(tag, "updateNote: $oldPath -> $newFileName")
        withShare { share, ep ->
            val newPath = filePath(ep, newFileName)
            if (oldPath != newPath && oldPath.isNotEmpty()) {
                // Write new, delete old. A swallowed delete failure left the old file
                // behind as an orphan that the next full sync re-imported as a
                // duplicate note, so failure must propagate to the retry loop.
                writeFile(share, newPath, content)
                deleteRemoteFileOrThrow(share, oldPath)
            } else {
                writeFile(share, newPath, content)
            }
            val info = try { share.getFileInformation(newPath) } catch (_: Exception) { null }
            val lastMod = info?.basicInformation?.lastWriteTime?.toEpochMillis()?.div(1000) ?: (System.currentTimeMillis() / 1000)
            val etag = "${lastMod}:${content.length}"
            mapping.copy(storageUri = idStrFor(ep, newFileName), extras = etag)
        }
    }

    /** Remove a remote file, tolerating the two SMB path separators. */
    private fun deleteRemoteFileOrThrow(share: DiskShare, path: String) {
        val alternate = path.replace("/", "\\")
        val removed = try {
            share.rm(path); true
        } catch (_: Exception) {
            try { share.rm(alternate); true } catch (_: Exception) { false }
        }
        // Already gone counts as removed: the goal is "no orphan left behind".
        val gone = removed || !share.fileExists(path) && !share.fileExists(alternate)
        if (!gone) throw java.io.IOException("SMB delete failed for $path")
    }

    override suspend fun deleteNote(mapping: IdMapping): Boolean = try {
        withShare { share, _ ->
            val path = filePathFromIdStr(mapping.storageUri ?: return@withShare false)
            deleteRemoteFileOrThrow(share, path)
            true
        }
    } catch (e: Exception) {
        Log.e(tag, "deleteNote failed", e)
        false
    }

    override suspend fun getNote(mapping: IdMapping): SyncNote? = try {
        withShare { share, ep ->
            val path = filePathFromIdStr(mapping.storageUri ?: return@withShare null)
            if (!share.fileExists(path) && !share.fileExists(path.replace("/", "\\"))) return@withShare null
            val content = readFile(share, path) ?: readFile(share, path.replace("/", "\\")) ?: return@withShare null
            val info = try { share.getFileInformation(path) } catch (_: Exception) {
                try { share.getFileInformation(path.replace("/", "\\")) } catch (_: Exception) { null }
            }
            val lastMod = info?.basicInformation?.lastWriteTime?.toEpochMillis()?.div(1000) ?: mapping.extras?.substringBefore(':')?.toLongOrNull() ?: 0L
            val etag = mapping.extras ?: "${lastMod}:${content.length}"
            val title = titleFromFileName(path.substringAfterLast('/').substringAfterLast('\\'))
            SyncNote(id = 0, idStr = mapping.storageUri ?: idStrFor(ep, title), content = content, title = title, lastModified = lastMod, extra = etag)
        }
    } catch (e: Exception) {
        Log.e(tag, "getNote failed", e)
        null
    }

    override suspend fun getAll(): List<SyncNote>? = try {
        withShare { share, ep ->
            val dir = ep.dir
            val list = try { share.list(dir) } catch (e: Exception) {
                Log.w(tag, "list failed for $dir", e)
                return@withShare emptyList<SyncNote>()
            }
            val result = mutableListOf<SyncNote>()
            for (info in list) {
                val name = info.fileName
                if (name == "." || name == "..") continue
                if (name.startsWith(".")) continue
                if (!(name.endsWith(".md", true) || name.endsWith(".txt", true))) continue
                // Skip directories — fileAttributes is a bitmask long
                val isDir = (info.fileAttributes and FileAttributes.FILE_ATTRIBUTE_DIRECTORY.value) != 0L
                if (isDir) continue
                val path = if (dir.isEmpty()) name else "$dir/$name"
                try {
                    val raw = readFile(share, path) ?: continue
                    val parsed = NoteFrontMatter.parse(raw)
                    val lastMod = info.lastWriteTime.toEpochMillis() / 1000
                    val etag = "${lastMod}:${info.endOfFile}"
                    val title = titleFromFileName(name)
                    result.add(
                        SyncNote(
                            id = 0, idStr = idStrFor(ep, name), content = parsed.body,
                            title = title, lastModified = lastMod, extra = etag, syncId = parsed.syncId,
                        )
                    )
                } catch (e: Exception) {
                    Log.w(tag, "getAll: failed to read $name", e)
                }
            }
            result
        }
    } catch (e: Exception) {
        Log.e(tag, "getAll failed", e)
        null
    }
    /**
     * Write/read/delete probe with a dotfile the sync listing ignores
     * ([getAll] skips dotfiles and non-.md/.txt). Null = fully writable,
     * else a short human-readable reason (used by the connection check).
     */
    suspend fun probePermissions(): String? = withContext(Dispatchers.IO) {
        val probe = ".quillpad-probe-${System.currentTimeMillis()}.probe"
        val content = "quillpad write probe"
        var path = probe
        try {
            withShare { share, ep ->
                path = filePath(ep, probe)
                try {
                    writeFile(share, path, content)
                } catch (e: Exception) {
                    throw java.io.IOException("SMB write denied ($probe): ${e.message?.take(160)}")
                }
                val read = try {
                    readFile(share, path)
                } catch (e: Exception) {
                    throw java.io.IOException("SMB read failed ($probe): ${e.message?.take(160)}")
                }
                if (read != content) throw java.io.IOException("SMB read-back mismatch ($probe)")
                val deleted = try {
                    share.rm(path); true
                } catch (_: Exception) {
                    try { share.rm(path.replace("/", "\\")); true } catch (_: Exception) { false }
                }
                if (!deleted) throw java.io.IOException("SMB delete denied ($probe)")
            }
            null
        } catch (e: Exception) {
            // Best-effort cleanup, then report. Never throws.
            try {
                withShare { share, _ -> try { share.rm(path) } catch (_: Exception) {} }
            } catch (_: Exception) {}
            e.message ?: "SMB permission probe failed"
        }
    }

    override fun metaKeyForId(idStr: String): String =
        idStr.substringAfterLast('/').substringAfterLast('\\')

    override suspend fun readNotebookMeta(): Map<String, String> = withContext(Dispatchers.IO) {
        try {
            withShare { share, ep ->
                val content = readFile(share, filePath(ep, NOTEBOOK_META_FILENAME))
                parseNotebookMeta(content)
            }
        } catch (e: Exception) {
            Log.w(tag, "readNotebookMeta failed", e)
            emptyMap()
        }
    }

    override suspend fun writeNotebookMeta(meta: Map<String, String>) = withContext(Dispatchers.IO) {
        withShare { share, ep ->
            writeFile(share, filePath(ep, NOTEBOOK_META_FILENAME), encodeNotebookMeta(meta))
        }
    }

    private fun writeFile(share: DiskShare, path: String, content: String) {
        val bytes = content.toByteArray(Charsets.UTF_8)
        // Try with forward slash, fallback to backslash
        var lastEx: Exception? = null
        for (p in listOf(path, path.replace("/", "\\"))) {
            try {
                val file = share.openFile(
                    p,
                    EnumSet.of(AccessMask.GENERIC_WRITE),
                    EnumSet.of(FileAttributes.FILE_ATTRIBUTE_NORMAL),
                    SMB2ShareAccess.ALL,
                    SMB2CreateDisposition.FILE_OVERWRITE_IF,
                    null
                )
                try {
                    file.outputStream.use { out ->
                        out.write(bytes)
                        out.flush()
                    }
                } finally {
                    file.close()
                }
                return
            } catch (e: Exception) {
                lastEx = e
            }
        }
        throw lastEx ?: java.io.IOException("Failed to write $path")
    }

    private fun readFile(share: DiskShare, path: String): String? {
        return try {
            val file = share.openFile(
                path,
                EnumSet.of(AccessMask.GENERIC_READ),
                null,
                SMB2ShareAccess.ALL,
                SMB2CreateDisposition.FILE_OPEN,
                null
            )
            try {
                file.inputStream.use { ins ->
                    val bytes = ins.readBytes()
                    String(bytes, Charsets.UTF_8)
                }
            } finally {
                file.close()
            }
        } catch (e: Exception) {
            null
        }
    }
}
