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
import org.qosp.notes.data.sync.core.ISyncBackend
import org.qosp.notes.data.sync.core.SyncNote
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

    private val Note.smbFileName: String
        get() {
            val t = title.ifBlank { "Untitled" }.trim()
                .replace(Regex("[/\\\\:*?\"<>|]"), "_")
            val ext = if (isMarkdownEnabled) "md" else "txt"
            return "$t.$ext"
        }

    private fun Note.toStorableContent(): String = when {
        isList -> taskList.joinToString("\n") {
            val prefix = if (it.isDone) "- [x]" else "- [ ]"
            "$prefix ${it.content.trim()}"
        }
        else -> content
    }

    private fun effectiveDir(): String = config.effectivePath.trim('/').let { if (it.isEmpty()) "" else it }

    private fun filePath(fileName: String): String {
        val dir = effectiveDir()
        return if (dir.isEmpty()) fileName else "$dir/$fileName"
    }

    private fun filePathFromIdStr(idStr: String): String {
        // idStr stored as smb://host/share/path/file.md or just path
        return if (idStr.startsWith("smb://")) {
            // strip smb://host/share/
            val afterShare = idStr.substringAfter("/${config.share}/", "")
            if (afterShare.isEmpty()) idStr else afterShare
        } else idStr
    }

    private fun idStrFor(fileName: String): String = "smb://${config.host}/${config.share}/${filePath(fileName)}"

    private fun titleFromFileName(name: String): String = name.substringBeforeLast('.')

    private suspend fun <T> withShare(block: suspend (DiskShare) -> T): T = withContext(Dispatchers.IO) {
        // Bound timeouts: default smbj waits OS-default on dead hosts (slow test + sync).
        // LAN handshake stays ~ms; unreachable hosts now fail in ~5s (connect) / 15s (ops).
        val smbClientConfig = com.hierynomus.smbj.SmbConfig.builder()
            .withTimeout(15, java.util.concurrent.TimeUnit.SECONDS)
            .withSoTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
            .build()
        val client = SMBClient(smbClientConfig)
        var connection: com.hierynomus.smbj.connection.Connection? = null
        var session: com.hierynomus.smbj.session.Session? = null
        var share: DiskShare? = null
        try {
            val (bareHost, port) = SmbConfig.splitHostPort(config.host)
            connection = client.connect(bareHost, port)
            val pwChars = config.getPassword().toCharArray()
            try {
                val ac = AuthenticationContext(
                    config.username,
                    pwChars,
                    config.domain.ifBlank { bareHost }
                )
                session = connection.authenticate(ac)
            } finally {
                java.util.Arrays.fill(pwChars, '\u0000')
            }
            share = session.connectShare(config.share) as DiskShare
            // ensure directory exists
            val dir = effectiveDir()
            if (dir.isNotEmpty() && !share.folderExists(dir)) {
                try { share.mkdir(dir) } catch (_: Exception) {}
            }
            block(share)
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
            withShare { share ->
                // Try list dir
                val dir = effectiveDir()
                try {
                    share.list(dir)
                } catch (e: Exception) {
                    // try to create dir then list again
                    if (dir.isNotEmpty()) {
                        try { share.mkdir(dir) } catch (_: Exception) {}
                        share.list(dir)
                    } else throw e
                }
            }
            AvailabilityStatus.Available
        } catch (e: Exception) {
            val msg = e.message ?: e.toString()
            when {
                msg.contains("STATUS_LOGON_FAILURE", true) || msg.contains("authentication", true) ->
                    AvailabilityStatus.Unavailable("SMB authentication failed for ${config.username}@${config.host}")
                msg.contains("STATUS_BAD_NETWORK_NAME", true) ->
                    AvailabilityStatus.Unavailable("SMB share not found: ${config.share} on ${config.host}")
                msg.contains("UnknownHost", true) ->
                    AvailabilityStatus.Unavailable("Cannot reach SMB host: ${config.host}")
                else -> AvailabilityStatus.Unavailable("SMB unavailable: $msg")
            }
        }
        cachedStatus = status
        cacheExpTime = timeSource.markNow() + cacheExpiration
        return@withLock status
    }

    override suspend fun createNote(note: Note): SyncNote = withContext(Dispatchers.IO) {
        val fileName = note.smbFileName
        val content = note.toStorableContent()
        val path = filePath(fileName)
        Log.d(tag, "createNote: $fileName -> $path on ${config.host}/${config.share}")
        withShare { share ->
            // Ensure not exists? Overwrite if exists
            writeFile(share, path, content)
            val info = try { share.getFileInformation(path) } catch (_: Exception) { null }
            val lastMod = info?.basicInformation?.lastWriteTime?.toEpochMillis()?.div(1000) ?: (System.currentTimeMillis() / 1000)
            val etag = "${lastMod}:${content.length}"
            SyncNote(id = 0, idStr = idStrFor(fileName), content = content, title = note.title, lastModified = lastMod, extra = etag)
        }
    }

    override suspend fun updateNote(note: Note, mapping: IdMapping): IdMapping = withContext(Dispatchers.IO) {
        val oldIdStr = mapping.storageUri ?: ""
        val oldPath = filePathFromIdStr(oldIdStr)
        val newFileName = note.smbFileName
        val newPath = filePath(newFileName)
        val content = note.toStorableContent()
        Log.d(tag, "updateNote: $oldPath -> $newPath")
        withShare { share ->
            if (oldPath != newPath && oldPath.isNotEmpty()) {
                // Write new, delete old
                writeFile(share, newPath, content)
                try { share.rm(oldPath) } catch (_: Exception) {
                    try { share.rm(oldPath.replace("/", "\\")) } catch (_: Exception) {}
                }
            } else {
                writeFile(share, newPath, content)
            }
            val info = try { share.getFileInformation(newPath) } catch (_: Exception) { null }
            val lastMod = info?.basicInformation?.lastWriteTime?.toEpochMillis()?.div(1000) ?: (System.currentTimeMillis() / 1000)
            val etag = "${lastMod}:${content.length}"
            mapping.copy(storageUri = idStrFor(newFileName), extras = etag)
        }
    }

    override suspend fun deleteNote(mapping: IdMapping): Boolean = try {
        withShare { share ->
            val path = filePathFromIdStr(mapping.storageUri ?: return@withShare false)
            try {
                share.rm(path)
                true
            } catch (e: Exception) {
                // try alternate separator
                try { share.rm(path.replace("/", "\\")); true } catch (_: Exception) { false }
            }
        }
    } catch (e: Exception) {
        Log.e(tag, "deleteNote failed", e)
        false
    }

    override suspend fun getNote(mapping: IdMapping): SyncNote? = try {
        withShare { share ->
            val path = filePathFromIdStr(mapping.storageUri ?: return@withShare null)
            if (!share.fileExists(path) && !share.fileExists(path.replace("/", "\\"))) return@withShare null
            val content = readFile(share, path) ?: readFile(share, path.replace("/", "\\")) ?: return@withShare null
            val info = try { share.getFileInformation(path) } catch (_: Exception) {
                try { share.getFileInformation(path.replace("/", "\\")) } catch (_: Exception) { null }
            }
            val lastMod = info?.basicInformation?.lastWriteTime?.toEpochMillis()?.div(1000) ?: mapping.extras?.substringBefore(':')?.toLongOrNull() ?: 0L
            val etag = mapping.extras ?: "${lastMod}:${content.length}"
            val title = titleFromFileName(path.substringAfterLast('/').substringAfterLast('\\'))
            SyncNote(id = 0, idStr = mapping.storageUri ?: idStrFor(title), content = content, title = title, lastModified = lastMod, extra = etag)
        }
    } catch (e: Exception) {
        Log.e(tag, "getNote failed", e)
        null
    }

    override suspend fun getAll(): List<SyncNote>? = try {
        withShare { share ->
            val dir = effectiveDir()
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
                    val content = readFile(share, path) ?: continue
                    val lastMod = info.lastWriteTime.toEpochMillis() / 1000
                    val etag = "${lastMod}:${info.endOfFile}"
                    val title = titleFromFileName(name)
                    result.add(SyncNote(id = 0, idStr = idStrFor(name), content = content, title = title, lastModified = lastMod, extra = etag))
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
