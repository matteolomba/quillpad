package org.qosp.notes.data.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteFrontMatterTest {

    @Test
    fun `round trip keeps the identity and the body`() {
        val body = "# Spesa\n\n- pane\n- latte"
        val wrapped = NoteFrontMatter.wrap("a1b2c3d4", body)
        val parsed = NoteFrontMatter.parse(wrapped)
        assertEquals("a1b2c3d4", parsed.syncId)
        assertEquals(body, parsed.body)
    }

    @Test
    fun `empty body survives`() {
        val parsed = NoteFrontMatter.parse(NoteFrontMatter.wrap("a1b2c3d4", ""))
        assertEquals("a1b2c3d4", parsed.syncId)
        assertEquals("", parsed.body)
    }

    @Test
    fun `a markdown rule at the top is NOT treated as frontmatter`() {
        val body = "---\n\nAfter a rule\n\nmore text"
        val parsed = NoteFrontMatter.parse(body)
        assertNull(parsed.syncId)
        assertEquals(body, parsed.body)
    }

    @Test
    fun `an unterminated header is left alone`() {
        val body = "---\nquillpad-id: a1b2c3d4\nno closing delimiter"
        val parsed = NoteFrontMatter.parse(body)
        assertNull(parsed.syncId)
        assertEquals(body, parsed.body)
    }

    @Test
    fun `a header without our key is left alone`() {
        val body = "---\ntitle: something\n---\nbody"
        val parsed = NoteFrontMatter.parse(body)
        assertNull(parsed.syncId)
        assertEquals(body, parsed.body)
    }

    @Test
    fun `plain content has no identity and stays intact`() {
        assertEquals("hello", NoteFrontMatter.parse("hello").body)
    }

    @Test
    fun `blank or malformed ids are rejected`() {
        assertTrue(NoteFrontMatter.isSyncId("0123abcd"))
        org.junit.Assert.assertFalse(NoteFrontMatter.isSyncId(""))
        org.junit.Assert.assertFalse(NoteFrontMatter.isSyncId("XYZ"))
        org.junit.Assert.assertFalse(NoteFrontMatter.isSyncId("abc"))
    }

    @Test
    fun `generated ids are unique and well formed`() {
        val ids = (1..200).map { NoteFrontMatter.newSyncId() }
        assertEquals(200, ids.toSet().size)
        assertTrue(ids.all { NoteFrontMatter.isSyncId(it) })
    }
}