package org.qosp.notes.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotebookMetaTest {
    @Test
    fun `local assignment wins over remote entry`() {
        val merged = mergeNotebookMeta(
            remoteMeta = mapOf("a.md" to "Old"),
            remoteKeys = setOf("a.md"),
            localByKey = mapOf("a.md" to "New"),
        )
        assertEquals(mapOf("a.md" to "New"), merged)
    }

    @Test
    fun `removed local notebook drops the entry`() {
        val merged = mergeNotebookMeta(
            remoteMeta = mapOf("a.md" to "Work"),
            remoteKeys = setOf("a.md"),
            localByKey = mapOf("a.md" to null),
        )
        assertTrue(merged.isEmpty())
    }

    @Test
    fun `unmapped remote file keeps its entry`() {
        val merged = mergeNotebookMeta(
            remoteMeta = mapOf("a.md" to "Work"),
            remoteKeys = setOf("a.md"),
            localByKey = emptyMap(),
        )
        assertEquals(mapOf("a.md" to "Work"), merged)
    }

    @Test
    fun `stale entries for deleted files are pruned`() {
        val merged = mergeNotebookMeta(
            remoteMeta = mapOf("gone.md" to "Work", "a.md" to "Work"),
            remoteKeys = setOf("a.md"),
            localByKey = mapOf("a.md" to "Work"),
        )
        assertEquals(mapOf("a.md" to "Work"), merged)
    }

    @Test
    fun `new local assignment is added`() {
        val merged = mergeNotebookMeta(
            remoteMeta = emptyMap(),
            remoteKeys = setOf("a.md"),
            localByKey = mapOf("a.md" to "Personal"),
        )
        assertEquals(mapOf("a.md" to "Personal"), merged)
    }

    @Test
    fun `normalize trims rejects blank and caps length`() {
        assertEquals("Work", normalizeNotebookName("  Work  "))
        assertEquals(null, normalizeNotebookName("   "))
        assertEquals(null, normalizeNotebookName(null))
        assertEquals(128, normalizeNotebookName("x".repeat(500))!!.length)
    }

    @Test
    fun `parse tolerates garbage and unknown fields`() {
        assertTrue(parseNotebookMeta(null).isEmpty())
        assertTrue(parseNotebookMeta("").isEmpty())
        assertTrue(parseNotebookMeta("{not json").isEmpty())
        assertEquals(
            mapOf("a.md" to "Work"),
            parseNotebookMeta("""{"version":99,"notebooks":{"a.md":"Work"},"extra":[1]}"""),
        )
    }

    @Test
    fun `retention cutoff is 30 days back`() {
        val now = 1_000_000L
        assertEquals(now - 30L * 24 * 60 * 60, org.qosp.notes.data.model.NoteVersion.retentionCutoffSec(now))
        assertEquals(30L, org.qosp.notes.data.model.NoteVersion.RETENTION_DAYS)
    }
    @Test
    fun `encode round-trips through parse`() {
        val meta = mapOf("a.md" to "Work", "b.txt" to "Lavoro mio")
        assertEquals(meta, parseNotebookMeta(encodeNotebookMeta(meta)))
    }
}
