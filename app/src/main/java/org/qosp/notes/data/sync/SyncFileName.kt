package org.qosp.notes.data.sync

/**
 * File naming for the file-based backends (Storage, WebDAV, SMB).
 *
 * A note's title is the human name AND the file name. Blank titles used to all
 * collapse to the same `Untitled.<ext>`, so two untitled notes overwrote each
 * other and their id-mappings (keyed by the remote URI) collapsed too: the sync
 * then ping-ponged, deleting and recreating the same file forever.
 *
 * Rule: a blank title becomes `Untitled-<localId>`, unique per note and stable
 * across edits, and decoding that name back yields a blank title again.
 */
object SyncFileName {
    const val UNTITLED_PREFIX = "Untitled-"

    /** Blank title → `Untitled-<id>`, so two untitled notes never share a file. */
    fun untitledName(id: Long): String = "$UNTITLED_PREFIX$id"

    private fun isGeneratedUntitled(base: String): Boolean {
        if (!base.startsWith(UNTITLED_PREFIX)) return false
        val suffix = base.removePrefix(UNTITLED_PREFIX)
        return suffix.isNotEmpty() && suffix.all { it.isDigit() }
    }

    /**
     * File name for a note. [sanitize] strips characters the target filesystem
     * rejects, applied to the title only (never to the generated untitled stem).
     */
    fun fileNameFor(
        title: String,
        localId: Long,
        isMarkdown: Boolean,
        sanitize: (String) -> String = { it },
    ): String {
        val trimmed = title.trim()
        val stem = if (trimmed.isEmpty()) untitledName(localId) else sanitize(trimmed).ifEmpty { untitledName(localId) }
        return "$stem.${if (isMarkdown) "md" else "txt"}"
    }

    /**
     * Title decoded from a remote file name. Generated untitled names decode back
     * to blank so an untitled note stays untitled across devices.
     */
    fun titleFrom(fileName: String): String {
        val base = fileName.substringBeforeLast('.').ifEmpty { fileName }
        return if (isGeneratedUntitled(base)) "" else base
    }

    /**
     * True when [fileName] was generated here for an untitled note, so a rename
     * is skipped and the stable name is kept instead of churning the file.
     */
    fun isUntitledFile(fileName: String): Boolean =
        isGeneratedUntitled(fileName.substringBeforeLast('.').ifEmpty { fileName })
}
