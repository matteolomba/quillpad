package org.qosp.notes.data.sync

import java.security.SecureRandom

/**
 * Stable note identity carried inside the file (Storage/WebDAV/SMB only —
 * Nextcloud keeps the server-assigned id and must stay untouched).
 *
 * The file name is the title, so it changes on every rename and collides for
 * equal titles. The identity therefore lives in a small frontmatter header:
 *
 *     ---
 *     quillpad-id: a1b2c3d4
 *     ---
 *
 * That id is random per note (NOT the local autoincrement row id, which differs
 * per device) so a note keeps its identity across renames, devices and syncs.
 *
 * A body that merely starts with `---` (a markdown rule) is left untouched: we
 * only strip a header that actually carries our key.
 */
object NoteFrontMatter {
    private const val KEY = "quillpad-id"
    private const val DELIMITER = "---"
    private val random = SecureRandom()

    /** Random 8-hex-char id. */
    fun newSyncId(): String {
        val bytes = ByteArray(4)
        random.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun isSyncId(value: String?): Boolean =
        !value.isNullOrBlank() && value.length == 8 && value.all { it in "0123456789abcdef" }

    /** Wrap [body] with the identity header. Blank [syncId] means "write as-is". */
    fun wrap(syncId: String, body: String): String {
        if (!isSyncId(syncId)) return body
        val cleanBody = body.trimStart('\n')
        return "$DELIMITER\n$KEY: $syncId\n$DELIMITER\n\n$cleanBody"
    }

    data class Parsed(val syncId: String?, val body: String)

    /** Split a file into its identity and body. Never loses content. */
    fun parse(raw: String): Parsed {
        if (!raw.startsWith("$DELIMITER\n") && !raw.startsWith("$DELIMITER\r\n")) return Parsed(null, raw)
        val lines = raw.lines()
        var id: String? = null
        var end = -1
        for (i in 1 until lines.size) {
            val line = lines[i].trim()
            if (line == DELIMITER) {
                end = i
                break
            }
            if (line.startsWith("$KEY:")) {
                val candidate = line.removePrefix("$KEY:").trim()
                if (isSyncId(candidate)) id = candidate
            }
        }
        // No closing delimiter, or no identity in it: not our header.
        if (end < 0 || id == null) return Parsed(null, raw)
        // Everything after the closing delimiter, minus the single blank line we wrote.
        val body = lines.subList(end + 1, lines.size).joinToString("\n").removePrefix("\n")
        return Parsed(id, body)
    }
}