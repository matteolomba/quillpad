package org.qosp.notes.data.sync.webdav

import android.util.Log
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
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
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.StringReader
import java.net.URLDecoder
import java.net.URLEncoder
import java.time.Instant
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeSource

class WebDavBackend(
    private val config: WebDavConfig,
    private val clientProvider: WebDavClientProvider,
    private val timeSource: TimeSource = TimeSource.Monotonic
) : ISyncBackend {

    override val type: CloudService = CloudService.WEBDAV
    private val tag = "WebDavBackend"
    private val cacheExpiration = 30.seconds
    private var cachedStatus: AvailabilityStatus? = null
    private var cacheExpTime = timeSource.markNow()
    private val mutex = Mutex()

    private val Note.filename: String
        get() = SyncFileName.fileNameFor(
            title = title,
            localId = id,
            isMarkdown = isMarkdownEnabled,
            sanitize = { raw ->
                // Strip path separators + traversal so a title can never escape the collection.
                raw.replace(Regex("[/\\\\]"), "_")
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

    private suspend fun collectionUrl(): String = config.effectiveCollectionUrl()

    private suspend fun fileUrlFor(fileName: String): String {
        val col = collectionUrl().trimEnd('/')
        val encoded = URLEncoder.encode(fileName, "UTF-8").replace("+", "%20")
        return "$col/$encoded"
    }

    private suspend fun fileUrlFromIdStr(idStr: String): String {
        // idStr is full URL stored; if relative, resolve against collection
        return if (idStr.startsWith("http://") || idStr.startsWith("https://")) {
            idStr
        } else {
            val col = collectionUrl()
            if (idStr.startsWith("/")) col.trimEnd('/') + idStr else col + idStr
        }
    }

    override suspend fun isAvailable(): AvailabilityStatus = mutex.withLock {
        if (cachedStatus != null && !cacheExpTime.hasPassedNow()) {
            return@withLock cachedStatus!!
        }
        val status = try {
            val client = clientProvider.getClientFor(config.trustMode, config.pinnedCertHash)
            val url = collectionUrl()
            if (url.isBlank()) {
                AvailabilityStatus.Unavailable("WebDAV URL not configured")
            } else {
                val request = Request.Builder()
                    .url(url)
                    .method("PROPFIND", propfindBody().toRequestBody("application/xml; charset=utf-8".toMediaType()))
                    .header("Depth", "0")
                    .header("Authorization", config.credentials)
                    .build()
                val resp = client.newCall(request).execute()
                resp.use {
                    when (resp.code) {
                        207, 200 -> AvailabilityStatus.Available
                        401, 403 -> AvailabilityStatus.Unavailable("WebDAV authentication failed (401/403)")
                        404 -> {
                            // Try to create collection via MKCOL
                            val mkcol = Request.Builder().url(url).method("MKCOL", null)
                                .header("Authorization", config.credentials).build()
                            val mk = client.newCall(mkcol).execute()
                            mk.use {
                                if (mk.code in 200..299) AvailabilityStatus.Available
                                else AvailabilityStatus.Unavailable("WebDAV collection not found: $url (404)")
                            }
                        }
                        else -> AvailabilityStatus.Unavailable("WebDAV unavailable: HTTP ${resp.code}")
                    }
                }
            }
        } catch (e: java.net.UnknownHostException) {
            AvailabilityStatus.Unavailable("Cannot reach WebDAV host: ${e.message}")
        } catch (e: java.net.SocketTimeoutException) {
            AvailabilityStatus.Unavailable("WebDAV connection timed out")
        } catch (e: javax.net.ssl.SSLHandshakeException) {
            AvailabilityStatus.Unavailable("SSL error - check certificate settings: ${e.message}")
        } catch (e: javax.net.ssl.SSLPeerUnverifiedException) {
            AvailabilityStatus.Unavailable("SSL pin mismatch or untrusted cert: ${e.message}")
        } catch (e: java.net.ConnectException) {
            AvailabilityStatus.Unavailable("Cannot connect to WebDAV: ${e.message}")
        } catch (e: Exception) {
            AvailabilityStatus.Unavailable("WebDAV error: ${e.message ?: "Unknown"}")
        }
        cachedStatus = status
        cacheExpTime = timeSource.markNow() + cacheExpiration
        return@withLock status
    }

    /** Identity of the note currently stored at [url], null if absent or unreadable. */
    private fun existingSyncIdAt(client: okhttp3.OkHttpClient, url: String): String? {
        val req = Request.Builder().url(url).get().header("Authorization", config.credentials).build()
        return client.newCall(req).execute().use { resp ->
            if (resp.code != 200) null else NoteFrontMatter.parse(resp.body?.string() ?: "").syncId
        }
    }

    override suspend fun createNote(note: Note): SyncNote {
        val client = clientProvider.getClientFor(config.trustMode, config.pinnedCertHash)
        val url = fileUrlFor(note.filename)
        val content = note.toStorableFileContent()
        Log.d(tag, "createNote: ${note.title} -> $url")
        // Never overwrite a file that belongs to another note: the title is the
        // file name, so two notes titled alike would otherwise destroy each other.
        val occupant = existingSyncIdAt(client, url)
        if (occupant != null && occupant != note.syncId) {
            throw RemoteNameCollisionException(note.filename, occupant)
        }
        val req = Request.Builder()
            .url(url)
            .put(content.toRequestBody("text/markdown; charset=utf-8".toMediaType()))
            .header("Authorization", config.credentials)
            .header("Content-Type", "text/markdown; charset=utf-8")
            .build()
        val resp = client.newCall(req).execute()
        resp.use {
            if (resp.code !in 200..299 && resp.code != 201 && resp.code != 204) {
                throw java.io.IOException("WebDAV PUT failed: HTTP ${resp.code} ${resp.message}")
            }
            val etag = resp.header("ETag")?.trim()?.removeSurrounding("\"") ?: ""
            val lastMod = resp.header("Last-Modified")?.let { parseHttpDate(it) } ?: (System.currentTimeMillis() / 1000)
            return SyncNote(
                id = 0,
                idStr = url,
                content = note.toStorableContent(),
                title = note.title,
                lastModified = lastMod,
                extra = etag,
                syncId = note.syncId,
            )
        }
    }

    override suspend fun updateNote(note: Note, mapping: IdMapping): IdMapping {
        val client = clientProvider.getClientFor(config.trustMode, config.pinnedCertHash)
        val oldUrl = mapping.storageUri ?: fileUrlFor(note.filename)
        val newUrl = fileUrlFor(note.filename)
        val content = note.toStorableFileContent()
        val etag = mapping.extras

        // If filename changed, PUT to new URL and DELETE old
        val targetUrl = newUrl
        val builder = Request.Builder()
            .url(targetUrl)
            .put(content.toRequestBody("text/markdown; charset=utf-8".toMediaType()))
            .header("Authorization", config.credentials)
        if (!etag.isNullOrBlank()) {
            builder.header("If-Match", "\"$etag\"")
        }
        val resp = client.newCall(builder.build()).execute()
        var newEtag: String? = etag
        resp.use {
            if (it.code == 412) {
                // Precondition failed - ETag mismatch, overwrite anyway?
                Log.w(tag, "ETag mismatch on update, overwriting")
                val retry = Request.Builder().url(targetUrl)
                    .put(content.toRequestBody("text/markdown; charset=utf-8".toMediaType()))
                    .header("Authorization", config.credentials).build()
                val r2 = client.newCall(retry).execute()
                r2.use { r ->
                    if (r.code !in 200..299 && r.code != 201 && r.code != 204) {
                        throw java.io.IOException("WebDAV PUT retry failed: HTTP ${r.code}")
                    }
                    newEtag = r.header("ETag")?.trim()?.removeSurrounding("\"") ?: newEtag
                }
            } else if (it.code !in 200..299 && it.code != 201 && it.code != 204) {
                throw java.io.IOException("WebDAV PUT failed: HTTP ${it.code} ${it.message}")
            } else {
                newEtag = it.header("ETag")?.trim()?.removeSurrounding("\"") ?: newEtag
            }
        }

        // If renamed, delete the old file. A swallowed failure here left the old
        // file behind as an orphan: the mapping already pointed at the new path, so
        // the next full sync saw an unmapped remote file and re-imported it as a
        // duplicate note. Treat "gone" (404) as success, anything else as a retryable
        // failure so the retry loop cleans it up.
        if (oldUrl != newUrl) {
            val del = Request.Builder().url(oldUrl).delete().header("Authorization", config.credentials).build()
            client.newCall(del).execute().use { resp ->
                val gone = resp.code in 200..299 || resp.code == 404
                if (!gone) {
                    throw java.io.IOException("WebDAV DELETE of renamed file failed: HTTP ${resp.code}")
                }
            }
        }

        return mapping.copy(storageUri = newUrl, extras = newEtag)
    }

    override suspend fun deleteNote(mapping: IdMapping): Boolean {
        return try {
            val client = clientProvider.getClientFor(config.trustMode, config.pinnedCertHash)
            val url = mapping.storageUri ?: return false
            val req = Request.Builder().url(fileUrlFromIdStr(url)).delete()
                .header("Authorization", config.credentials).build()
            val resp = client.newCall(req).execute()
            resp.use { it.code in 200..299 || it.code == 404 }
        } catch (e: Exception) {
            Log.e(tag, "deleteNote failed", e)
            false
        }
    }

    override suspend fun getNote(mapping: IdMapping): SyncNote? {
        return try {
            val client = clientProvider.getClientFor(config.trustMode, config.pinnedCertHash)
            val url = fileUrlFromIdStr(mapping.storageUri ?: return null)
            val req = Request.Builder().url(url).get().header("Authorization", config.credentials).build()
            val resp = client.newCall(req).execute()
            resp.use {
                if (it.code != 200) return null
                val content = it.body?.string() ?: return null
                val etag = it.header("ETag")?.trim()?.removeSurrounding("\"") ?: mapping.extras
                val lastMod = it.header("Last-Modified")?.let { h -> parseHttpDate(h) } ?: (System.currentTimeMillis() / 1000)
                val title = extractTitleFromUrl(url)
                SyncNote(id = 0, idStr = url, content = content, title = title, lastModified = lastMod, extra = etag)
            }
        } catch (e: Exception) {
            Log.e(tag, "getNote failed", e)
            null
        }
    }

    override suspend fun getAll(): List<SyncNote>? {
        return try {
            val client = clientProvider.getClientFor(config.trustMode, config.pinnedCertHash)
            val colUrl = collectionUrl()
            if (colUrl.isBlank()) return null
            val resources = propfindList(client, colUrl) ?: return null
            // Filter to .md/.txt files, exclude collection itself
            val files = resources.filter { !it.isCollection && (it.href.endsWith(".md", true) || it.href.endsWith(".txt", true)) }
            if (files.isEmpty()) return emptyList()

            // Fetch content per file
            val result = mutableListOf<SyncNote>()
            for (res in files) {
                try {
                    val fileUrl = resolveHref(colUrl, res.href)
                    val req = Request.Builder().url(fileUrl).get().header("Authorization", config.credentials).build()
                    val resp = client.newCall(req).execute()
                    resp.use {
                        if (it.code == 200) {
                            val parsed = NoteFrontMatter.parse(it.body?.string() ?: "")
                            val etag = it.header("ETag")?.trim()?.removeSurrounding("\"") ?: res.etag
                            val lastMod = it.header("Last-Modified")?.let { h -> parseHttpDate(h) } ?: res.lastModified
                            val title = extractTitleFromHref(res.href)
                            result.add(
                                SyncNote(
                                    id = 0, idStr = fileUrl, content = parsed.body, title = title,
                                    lastModified = lastMod, extra = etag, syncId = parsed.syncId,
                                )
                            )
                        } else {
                            // fallback without content
                            val title = extractTitleFromHref(res.href)
                            result.add(SyncNote(id = 0, idStr = resolveHref(colUrl, res.href), content = null, title = title, lastModified = res.lastModified, extra = res.etag))
                        }
                    }
                } catch (e: Exception) {
                    Log.w(tag, "getAll: failed to fetch ${res.href}", e)
                }
            }
            result
        } catch (e: Exception) {
            Log.e(tag, "getAll failed", e)
            null
        }
    }

    /**
     * Write/read/delete probe with a `.probe` file the sync listing ignores
     * ([getAll] only takes .md/.txt). Null = fully writable, else a short
     * human-readable reason (used by the connection check).
     */
    suspend fun probePermissions(): String? {
        val client = clientProvider.getClientFor(config.trustMode, config.pinnedCertHash)
        val col = collectionUrl().trimEnd('/')
        if (col.isBlank()) return "WebDAV URL not configured"
        val name = ".quillpad-probe-${System.currentTimeMillis()}.probe"
        val url = "$col/$name"
        val content = "quillpad write probe"
        val body = content.toRequestBody("text/plain; charset=utf-8".toMediaType())
        fun deleteQuietly() {
            try {
                Request.Builder().url(url).delete().header("Authorization", config.credentials)
                    .build().let { client.newCall(it).execute().close() }
            } catch (_: Exception) {}
        }
        try {
            client.newCall(
                Request.Builder().url(url).put(body).header("Authorization", config.credentials).build()
            ).execute().use {
                if (it.code !in 200..299 && it.code != 201 && it.code != 204) {
                    return "WebDAV write denied ($name): HTTP ${it.code}"
                }
            }
            client.newCall(
                Request.Builder().url(url).get().header("Authorization", config.credentials).build()
            ).execute().use {
                if (it.code != 200) return "WebDAV read failed ($name): HTTP ${it.code}"
                if ((it.body?.string() ?: "") != content) return "WebDAV read-back mismatch ($name)"
            }
            client.newCall(
                Request.Builder().url(url).delete().header("Authorization", config.credentials).build()
            ).execute().use {
                if (it.code !in 200..299 && it.code != 404) return "WebDAV delete denied ($name): HTTP ${it.code}"
            }
            return null
        } catch (e: Exception) {
            return "WebDAV probe failed: ${e.message?.take(160) ?: "Unknown"}"
        } finally {
            deleteQuietly()
        }
    }

    override fun metaKeyForId(idStr: String): String =
        try {
            URLDecoder.decode(idStr.substringAfterLast('/').substringBefore('?'), "UTF-8")
        } catch (_: Exception) {
            idStr.substringAfterLast('/')
        }

    override suspend fun readNotebookMeta(): Map<String, String> {
        return try {
            val client = clientProvider.getClientFor(config.trustMode, config.pinnedCertHash)
            val url = "${collectionUrl().trimEnd('/')}/$NOTEBOOK_META_FILENAME"
            client.newCall(
                Request.Builder().url(url).get().header("Authorization", config.credentials).build()
            ).execute().use {
                if (it.code != 200) return emptyMap()
                parseNotebookMeta(it.body?.string())
            }
        } catch (e: Exception) {
            Log.w(tag, "readNotebookMeta failed", e)
            emptyMap()
        }
    }

    override suspend fun writeNotebookMeta(meta: Map<String, String>) {
        val client = clientProvider.getClientFor(config.trustMode, config.pinnedCertHash)
        val url = "${collectionUrl().trimEnd('/')}/$NOTEBOOK_META_FILENAME"
        client.newCall(
            Request.Builder().url(url)
                .put(encodeNotebookMeta(meta).toRequestBody("application/json; charset=utf-8".toMediaType()))
                .header("Authorization", config.credentials).build()
        ).execute().use {
            if (it.code !in 200..299 && it.code != 201 && it.code != 204) {
                throw java.io.IOException("WebDAV meta PUT failed: HTTP ${it.code}")
            }
        }
    }

    private fun propfindBody(): String = """<?xml version="1.0" encoding="utf-8" ?>
<D:propfind xmlns:D="DAV:">
  <D:prop>
    <D:getetag/>
    <D:getlastmodified/>
    <D:getcontentlength/>
    <D:resourcetype/>
    <D:displayname/>
  </D:prop>
</D:propfind>"""

    private suspend fun propfindList(client: okhttp3.OkHttpClient, url: String): List<WebDavResource>? {
        val req = Request.Builder()
            .url(url)
            .method("PROPFIND", propfindBody().toRequestBody("application/xml; charset=utf-8".toMediaType()))
            .header("Depth", "1")
            .header("Authorization", config.credentials)
            .build()
        val resp = client.newCall(req).execute()
        resp.use {
            val code = it.code
            // Some servers return 200 instead of 207
            if (code != 207 && code != 200) {
                Log.w(tag, "PROPFIND failed: HTTP $code")
                return null
            }
            val body = it.body?.string() ?: return null
            return parsePropfind(body, url)
        }
    }
    internal fun parsePropfind(xml: String, baseUrl: String): List<WebDavResource> {
        val result = mutableListOf<WebDavResource>()
        try {
            val factory = javax.xml.parsers.DocumentBuilderFactory.newInstance().apply {
                isNamespaceAware = true
                // Harden PROPFIND parsing: server XML must never resolve entities (XXE).
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
                setFeature("http://xml.org/sax/features/external-general-entities", false)
                setFeature("http://xml.org/sax/features/external-parameter-entities", false)
                setFeature("http://apache.org/xml/features/nonvalidating/load-external-dtd", false)
                isXIncludeAware = false
                isExpandEntityReferences = false
            }
            val builder = factory.newDocumentBuilder()
            val doc = builder.parse(org.xml.sax.InputSource(StringReader(xml)))
            val responses = doc.getElementsByTagNameNS("DAV:", "response")
            val nodes = when {
                responses.length > 0 -> responses
                doc.getElementsByTagName("D:response").length > 0 -> doc.getElementsByTagName("D:response")
                else -> doc.getElementsByTagName("response")
            }
            for (i in 0 until nodes.length) {
                val resp = nodes.item(i) as org.w3c.dom.Element
                val href = getTagText(resp, "href") ?: getTagTextNS(resp, "DAV:", "href") ?: continue
                val etag = getTagTextRecursive(resp, "getetag")?.trim()?.removeSurrounding("\"")?.removePrefix("W/")?.trim()?.removeSurrounding("\"")
                val lastModStr = getTagTextRecursive(resp, "getlastmodified")
                val lastMod = lastModStr?.let { parseHttpDate(it) } ?: 0L
                val isCollection = resp.getElementsByTagNameNS("DAV:", "collection").length > 0 ||
                    resp.getElementsByTagName("D:collection").length > 0 ||
                    resp.getElementsByTagName("collection").length > 0
                result.add(WebDavResource(href = href, etag = etag, lastModified = lastMod, isCollection = isCollection, contentLength = null))
            }
        } catch (e: Exception) {
            Log.e(tag, "parsePropfind failed", e)
        }
        return result
    }

    private fun getTagText(parent: org.w3c.dom.Element, tag: String): String? {
        val nodes = parent.getElementsByTagName(tag)
        if (nodes.length > 0) return nodes.item(0).textContent?.trim()
        val nodes2 = parent.getElementsByTagName("D:$tag")
        if (nodes2.length > 0) return nodes2.item(0).textContent?.trim()
        return null
    }

    private fun getTagTextNS(parent: org.w3c.dom.Element, ns: String, tag: String): String? {
        val nodes = parent.getElementsByTagNameNS(ns, tag)
        if (nodes.length > 0) return nodes.item(0).textContent?.trim()
        return null
    }

    private fun getTagTextRecursive(parent: org.w3c.dom.Element, tag: String): String? {
        // Search recursively for tag in whole response
        var res = getTagText(parent, tag)
        if (res != null) return res
        res = getTagTextNS(parent, "DAV:", tag)
        if (res != null) return res
        // Fallback: walk all descendants
        val all = parent.getElementsByTagName("*")
        for (i in 0 until all.length) {
            val el = all.item(i) as? org.w3c.dom.Element ?: continue
            if (el.localName == tag || el.tagName.endsWith(":$tag") || el.tagName == tag) {
                return el.textContent?.trim()
            }
        }
        return null
    }

    private fun parseHttpDate(value: String): Long {
        return try {
            // Try RFC1123
            val zdt = ZonedDateTime.parse(value, DateTimeFormatter.RFC_1123_DATE_TIME)
            zdt.toEpochSecond()
        } catch (_: Exception) {
            try {
                // Try ISO
                Instant.parse(value).epochSecond
            } catch (_: Exception) {
                try {
                    // Try WebDAV lastmodified without timezone: "2026-09-01T10:00:00Z"
                    val fmt = java.text.SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss z", Locale.US)
                    fmt.parse(value)?.time?.div(1000) ?: 0L
                } catch (_: Exception) {
                    0L
                }
            }
        }
    }

    private fun extractTitleFromUrl(url: String): String {
        val last = url.substringAfterLast('/').substringBefore('?')
        val decoded = try { URLDecoder.decode(last, "UTF-8") } catch (_: Exception) { last }
        return SyncFileName.titleFrom(decoded)
    }

    private fun extractTitleFromHref(href: String): String {
        val last = href.substringAfterLast('/').trim()
        if (last.isEmpty()) return ""
        val decoded = try { URLDecoder.decode(last, "UTF-8") } catch (_: Exception) { last }
        return SyncFileName.titleFrom(decoded)
    }

    internal fun resolveHref(baseUrl: String, href: String): String {
        // Never follow absolute hrefs off-origin: the Basic credential must stay on our server.
        if (href.startsWith("http://") || href.startsWith("https://")) {
            return try {
                val base = java.net.URL(baseUrl)
                val target = java.net.URL(href)
                val sameOrigin = target.protocol.equals(base.protocol, true) &&
                    target.host.equals(base.host, true) &&
                    (if (target.port == -1) target.defaultPort else target.port) ==
                    (if (base.port == -1) base.defaultPort else base.port)
                if (sameOrigin) href else baseUrl.trimEnd('/') + "/" + target.path.trimStart('/')
            } catch (_: Exception) {
                baseUrl
            }
        }
        // href may be like /remote.php/webdav/notes/file.md
        // Try to resolve against baseUrl's origin
        return try {
            val base = java.net.URL(baseUrl)
            val origin = "${base.protocol}://${base.host}${if (base.port != -1) ":${base.port}" else ""}"
            if (href.startsWith("/")) "$origin$href" else "${baseUrl.trimEnd('/')}/$href"
        } catch (_: Exception) {
            baseUrl.trimEnd('/') + "/" + href.trimStart('/')
        }
    }

    internal data class WebDavResource(
        val href: String,
        val etag: String?,
        val lastModified: Long,
        val isCollection: Boolean,
        val contentLength: Long?
    )
}
