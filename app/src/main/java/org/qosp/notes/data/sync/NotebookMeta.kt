package org.qosp.notes.data.sync

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Dotfile holding per-file metadata (notebooks). Ignored by every note listing. */
const val NOTEBOOK_META_FILENAME = ".quillpad-meta.json"

/** Max notebook-name length accepted from sync (UI/file sanity, not a silent cut elsewhere). */
const val MAX_NOTEBOOK_NAME_LENGTH = 128

/**
 * Canonical form for cross-device matching: trimmed, length-capped.
 * Blank → null (never create nameless notebooks from sync data).
 */
fun normalizeNotebookName(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    return trimmed.take(MAX_NOTEBOOK_NAME_LENGTH)
}
private val metaJson = Json { ignoreUnknownKeys = true }

@Serializable
data class NotebookMetaDoc(
    val version: Int = 1,
    val notebooks: Map<String, String> = emptyMap(),
)

/** Parse leniently: corrupt or foreign content means "no metadata", never a crash. */
fun parseNotebookMeta(raw: String?): Map<String, String> {
    if (raw.isNullOrBlank()) return emptyMap()
    return try {
        metaJson.decodeFromString<NotebookMetaDoc>(raw).notebooks
    } catch (_: Exception) {
        emptyMap()
    }
}

fun encodeNotebookMeta(notebooks: Map<String, String>): String =
    metaJson.encodeToString(NotebookMetaDoc(notebooks = notebooks))

/**
 * Pure merge for the metadata file. Keys are remote filenames.
 *
 * @param remoteMeta entries currently stored remotely.
 * @param remoteKeys filenames actually present on the server (prunes the rest).
 * @param localByKey local notebook name per mapped filename (null = not in any notebook).
 */
fun mergeNotebookMeta(
    remoteMeta: Map<String, String>,
    remoteKeys: Set<String>,
    localByKey: Map<String, String?>,
): Map<String, String> {
    val merged = mutableMapOf<String, String>()
    for (key in remoteKeys) {
        if (localByKey.containsKey(key)) {
            localByKey[key]?.let { merged[key] = it }
            // null local notebook → entry dropped (removed from notebook locally)
        } else {
            remoteMeta[key]?.let { merged[key] = it }
            // unknown locally (not mapped yet) → keep the remote entry
        }
    }
    return merged
}
