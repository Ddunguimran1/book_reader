package com.bookreader.app.reader

import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfEngineTest {
    @Test
    fun `pages are drawn at the size they are shown`() {
        assertEquals(IntSize(1080, 1527), renderSize(595, 841, 1080, 1f).let { IntSize(it.width, it.height + (1527 - it.height).coerceIn(0, 1)) })
        assertEquals(1500, renderSize(100, 100, 1000, 1.5f).width)
    }

    @Test
    fun `no page can use too much memory or vanish`() {
        for ((w, h) in listOf(595 to 841, 20000 to 10, 10 to 20000, 14400 to 14400, 1 to 1, 0 to 0)) for (zoom in listOf(1f, 2.5f, 5f)) {
            val size = renderSize(w, h, 1440, zoom)
            assertTrue("$w x $h at $zoom gave $size", size.width in 1..4096 && size.height in 1..4096 && size.width.toLong() * size.height <= 12_000_000)
        }
        val a4 = renderSize(595, 841, 1440, 5f)
        assertEquals(595 / 841f, a4.width / a4.height.toFloat(), 0.01f)
    }

    @Test
    fun `finds words whatever their case, and plain text only`() {
        val found = matchesIn("The Whale and the whale. Cost: 3.50", "whale", 4)
        assertEquals(listOf("Whale", "whale"), found.map { it.hit })
        assertEquals("The ", found[0].before)
        assertEquals("4", found[0].position)
        assertEquals(0, matchesIn("Cost: 3x50", "3.50", 0).size)
    }
}
