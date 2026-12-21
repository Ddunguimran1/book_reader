package com.bookreader.app.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test

class ThemeTest {
    private fun contrast(a: Color, b: Color): Float {
        val (hi, lo) = listOf(a.luminance(), b.luminance()).sortedDescending()
        return (hi + 0.05f) / (lo + 0.05f)
    }

    @Test
    fun `text is readable on every ground it sits on`() {
        val pairs = AppTheme.entries.flatMap {
            listOf(it.ink to it.bg, it.ink to it.control, it.quiet to it.bg, it.quiet to it.raised, it.quiet to it.control, it.ink to it.chosen, it.onAccent to it.accent, it.accent to it.bg, it.accent to it.raised)
        } + PageTheme.entries.map { it.ink to it.background }
        pairs.forEach { (ink, ground) -> assertTrue("$ink on $ground", contrast(ink, ground) >= 4.5f) }
    }
}
