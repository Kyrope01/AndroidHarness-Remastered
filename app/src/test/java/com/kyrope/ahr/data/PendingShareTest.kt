package com.kyrope.ahr.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PendingShareTest {

    @Test
    fun `a second share is appended without losing the first or its sheet identity`() {
        val first = PendingShare(text = "first article", mime = "text/plain")
        val merged = first.mergedWith(PendingShare(text = "second article", mime = "image/png"))
        assertEquals(first.id, merged.id)
        assertEquals("first article\n\nsecond article", merged.text)
        assertEquals("text/plain", merged.mime)
    }

    @Test
    fun `duplicate text and null values do not produce empty separators`() {
        val first = PendingShare(text = "same")
        assertEquals("same", first.mergedWith(PendingShare(text = "same")).text)
        assertEquals("same", first.mergedWith(PendingShare()).text)
        assertNull(PendingShare().mergedWith(PendingShare()).text)
    }
}
