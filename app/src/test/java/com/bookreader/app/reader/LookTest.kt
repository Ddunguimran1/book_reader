package com.bookreader.app.reader

import com.bookreader.app.data.BookFont
import com.bookreader.app.data.Look
import com.bookreader.app.ui.PageTheme
import org.junit.Assert.assertEquals
import org.junit.Test
import org.readium.r2.navigator.preferences.Color
import org.readium.r2.navigator.preferences.FontFamily
import org.readium.r2.navigator.preferences.TextAlign
import org.readium.r2.shared.ExperimentalReadiumApi

@OptIn(ExperimentalReadiumApi::class)
class LookTest {
    @Test
    fun `a look reaches the page`() {
        val to = Look(size = 19, theme = PageTheme.SEPIA, font = BookFont.OPEN_DYSLEXIC, justify = true, scroll = true).toEpubPreferences()
        assertEquals(19 / 16.0, to.fontSize!!, 0.0)
        assertEquals(Color(0xFFECDCC0.toInt()), to.backgroundColor)
        assertEquals(Color(0xFF3D2C17.toInt()), to.textColor)
        assertEquals(FontFamily.OPEN_DYSLEXIC, to.fontFamily)
        assertEquals(TextAlign.JUSTIFY, to.textAlign)
        assertEquals(true, to.scroll)
        assertEquals("spacing is ignored otherwise", false, to.publisherStyles)
        assertEquals(TextAlign.START, Look().toEpubPreferences().textAlign)
    }
}
