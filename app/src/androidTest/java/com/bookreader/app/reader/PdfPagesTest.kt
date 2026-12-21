package com.bookreader.app.reader

import com.bookreader.app.data.TapAction
import android.graphics.pdf.PdfDocument
import android.os.ParcelFileDescriptor
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bookreader.app.testApp
import com.bookreader.app.ui.BookReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class PdfPagesTest {
    @get:Rule
    val compose = createComposeRule()

    private fun engine(pages: Int, start: String? = null): PdfEngine {
        val file = File(testApp.cacheDir, "pages.pdf")
        PdfDocument().run {
            repeat(pages) { finishPage(startPage(PdfDocument.PageInfo.Builder(300, 400, it + 1).create())) }
            file.outputStream().use(::writeTo)
            close()
        }
        return PdfEngine(PdfBook(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)), start)
    }

    private fun show(engine: PdfEngine, bare: Boolean = true, left: TapAction = TapAction.BACK, right: TapAction = TapAction.NEXT) = compose.setContent { BookReaderTheme { PdfPages(engine, false, true, bare, left, right) {} } }
    private fun tapRight() = compose.onNodeWithTag("pdf").performTouchInput { down(Offset(width * 0.9f, height / 2f)); up() }

    @Test
    fun `the sides do what the reader chose`() {
        val engine = engine(6, "2")
        show(engine, left = TapAction.NEXT, right = TapAction.NOTHING)
        compose.waitUntil(5000) { engine.place.value?.position == "2" }
        tapRight()
        compose.onNodeWithTag("pdf").performTouchInput { down(Offset(width * 0.1f, height / 2f)); up() }
        compose.waitUntil(5000) { engine.place.value?.position == "3" }
    }

    @Test
    fun `a saved page past the end opens the last page`() {
        assertEquals(2, engine(3, "99").page)
        assertEquals(0, engine(3, "nonsense").page)
    }

    @Test
    fun `quick turns add up`() {
        val engine = engine(9)
        show(engine)
        compose.runOnIdle { repeat(3) { engine.next() } }
        compose.waitUntil(5000) { engine.page == 3 }
        compose.runOnIdle { engine.previous() }
        compose.waitUntil(5000) { engine.page == 2 }
    }

    @Test
    fun `quick taps turn one page each`() {
        val engine = engine(9)
        show(engine)
        compose.onNodeWithTag("pdf").performTouchInput { repeat(6) { down(Offset(width * 0.9f, height / 2f)); advanceEventTime(40); up(); advanceEventTime(90) } }
        compose.waitUntil(5000) { engine.page == 6 }
        compose.onNodeWithTag("pdf").performTouchInput { repeat(2) { down(Offset(width * 0.1f, height / 2f)); advanceEventTime(40); up(); advanceEventTime(90) } }
        compose.waitUntil(5000) { engine.page == 4 }
    }

    @Test
    fun `a finger on a turning page does not stop later turns`() {
        val engine = engine(9)
        show(engine)
        compose.waitForIdle()
        compose.mainClock.autoAdvance = false
        compose.runOnUiThread { engine.next() }
        compose.mainClock.advanceTimeBy(100)
        compose.onNodeWithTag("pdf").performTouchInput { down(center); moveBy(Offset(-60f, 0f)); moveBy(Offset(-60f, 0f)); up() }
        compose.mainClock.autoAdvance = true
        compose.waitForIdle()
        val now = engine.page
        compose.runOnIdle { engine.next() }
        compose.waitUntil(5000) { engine.page == now + 1 }
    }

    @Test
    fun `taps do not turn the page while a window is open over it`() {
        val engine = engine(9)
        show(engine, bare = false)
        tapRight()
        compose.mainClock.advanceTimeBy(1000)
        compose.waitForIdle()
        assertEquals(0, engine.page)
    }
}
