package com.bookreader.app.reader

import org.junit.Assert.assertTrue
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import androidx.test.platform.app.InstrumentationRegistry
import android.graphics.Paint
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bookreader.app.app
import com.bookreader.app.data.BookFormat
import com.bookreader.app.data.aBook
import com.bookreader.app.testApp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.shared.ExperimentalReadiumApi
import java.io.File

@OptIn(ExperimentalReadiumApi::class)
@RunWith(AndroidJUnit4::class)
class ScrollThenTextTest {
    @Test
    fun `scrolling the pages of a PDF leaves its text turning`(): Unit = runBlocking {
        val app = testApp.app
        val file = File(testApp.cacheDir, "scroll.pdf")
        PdfDocument().run {
            repeat(3) { n ->
                val page = startPage(PdfDocument.PageInfo.Builder(400, 600, n + 1).create())
                repeat(20) { page.canvas.drawText("Page ${n + 1} line $it has some words to read.", 40f, 60f + it * 24, Paint().apply { textSize = 14f }) }
                finishPage(page)
            }
            file.outputStream().use(::writeTo)
            close()
        }
        app.books.byFingerprint("scroll")?.let { app.books.saveLook(it.id, null) }
        val id = app.books.byFingerprint("scroll")?.id ?: app.books.insert(aBook("Scroll").copy(format = BookFormat.PDF, uri = Uri.fromFile(file).toString(), fingerprint = "scroll", position = "0"))
        val book = app.books.byId(id)!!
        app.texts.forget(book)
        app.books.savePosition(id, "0", 0.0, 1)
        app.texts.make(book)
        withTimeout(20_000) { app.texts.making.first { it == null || it.failed } }

        ActivityScenario.launch<ReaderActivity>(ReaderActivity.intent(testApp, id)).use { window ->
            suspend fun until(check: (ReaderActivity) -> Boolean) = withTimeout(10_000) { do { var done = false; window.onActivity { done = check(it) }; if (!done) delay(50) } while (!done) }
            fun ReaderActivity.text() = supportFragmentManager.fragments.filterIsInstance<EpubNavigatorFragment>().firstOrNull()
            until { it.vm.place.value != null }
            window.onActivity { it.vm.setPdfScroll(true) }
            until { it.vm.look.value != null }
            window.onActivity { it.vm.showText() }
            until { it.text() != null && it.pageShown.value }
            window.onActivity { assertEquals("the text scrolls", false, it.text()!!.settings.value.scroll) }

            // The same switch in the Look window, while reading the text.
            suspend fun ask(script: String): Int {
                var pages: EpubNavigatorFragment? = null
                window.onActivity { pages = it.text() }
                return withContext(Dispatchers.Main) { pages!!.evaluateJavascript(script) }!!.trim('"').toDouble().toInt()
            }
            suspend fun swipeUp() {
                InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("input swipe 540 1700 540 700 200").close()
                delay(1500)
            }
            window.onActivity { it.vm.changeLook(it.vm.look.value!!.copy(scroll = true)) }
            until { it.text()!!.settings.value.scroll }
            delay(1000)
            swipeUp()
            assertTrue("scrolling text follows the finger", ask("window.scrollY") > 0)
            window.onActivity { it.vm.changeLook(it.vm.look.value!!.copy(scroll = false)) }
            until { !it.text()!!.settings.value.scroll }
            delay(1000)
            swipeUp()
            assertEquals("turning text stays still", 0, ask("window.scrollY"))
            assertTrue("and has pages beside each other", ask("document.scrollingElement.scrollWidth - window.innerWidth") > 0)
        }
    }
}
