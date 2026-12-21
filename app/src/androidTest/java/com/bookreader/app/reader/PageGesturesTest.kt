package com.bookreader.app.reader

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PageGesturesTest {
    @get:Rule
    val compose = createComposeRule()

    private var notes = 0
    private var taps = 0
    private var light = 0f
    private var kept = 0

    private fun show(swipes: Boolean = true, slides: Boolean = false) = compose.setContent {
        Box(Modifier.fillMaxSize().testTag("page").pageGestures({ swipes }, { slides }, { notes++ }, { light += it }, { kept++ }).pointerInput(Unit) { detectTapGestures { taps++ } })
    }

    private fun drag(fromX: Float, fromY: Float, toX: Float, toY: Float, ms: Long = 150) =
        compose.onNodeWithTag("page").performTouchInput { swipe(Offset(width * fromX, height * fromY), Offset(width * toX, height * toY), ms) }

    @Test
    fun `only a quick swipe up opens the notes`() {
        show()
        drag(0.5f, 0.8f, 0.5f, 0.3f)
        assertEquals(1, notes)
        drag(0.5f, 0.3f, 0.5f, 0.8f)
        drag(0.9f, 0.5f, 0.1f, 0.45f)
        assertEquals("down and sideways do not", 1, notes)
        // The page underneath here takes any unclaimed drag for a tap, so only the last touch is counted.
        taps = 0
        compose.onNodeWithTag("page").performTouchInput { down(center); up() }
        compose.waitForIdle()
        assertEquals("a tap still reaches the page", 1, taps)
        compose.onNodeWithTag("page").performTouchInput { down(center); advanceEventTime(700); moveBy(Offset(0f, -300f)); up() }
        assertEquals("stretching a selection does not", 1, notes)
    }

    @Test
    fun `the left edge changes the light and nothing else`() {
        show(slides = true)
        drag(0.01f, 0.8f, 0.01f, 0.3f)
        assertEquals(0, notes)
        assertTrue("$light", light in 0.35f..0.55f)
        assertEquals(1, kept)
    }

    @Test
    fun `switched off means the page gets everything`() {
        show(swipes = false)
        drag(0.5f, 0.8f, 0.5f, 0.3f)
        assertEquals(0, notes)
    }
}
