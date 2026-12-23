package com.bookreader.app.reader

import kotlinx.coroutines.cancelAndJoin
import androidx.lifecycle.viewModelScope
import com.bookreader.app.data.NoteColor
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.bookreader.app.data.Look
import com.bookreader.app.data.Settings
import com.bookreader.app.data.aBook
import com.bookreader.app.epub
import com.bookreader.app.importing.BookInspector
import com.bookreader.app.ui.PageTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bookreader.app.freshDatabase
import com.bookreader.app.testApp
import java.io.File

class FakeEngine(val known: Set<String> = setOf("a", "b", "c")) : ReaderEngine {
    override val place = MutableStateFlow<Place?>(null)
    var turns = 0
    var wentTo: Any? = null
    override fun next() { turns++ }
    override fun previous() { turns-- }
    override fun goTo(position: String) = (position in known).also { if (it) wentTo = position }
    override suspend fun goToPercent(percent: Double) { wentTo = percent }
}

class FakeBook(override val chapters: List<Chapter> = emptyList(), private val matches: Int = 0) : OpenBook {
    override val canSearch = true
    var closed = false
    override suspend fun search(query: String, onMatch: (Match) -> Boolean) {
        delay(if (query == "slow") 2000 else 1)
        repeat(matches) { if (!onMatch(Match("", query, "", null, "$it"))) return }
    }
    override fun close() { closed = true }
}

@RunWith(AndroidJUnit4::class)
class ReaderViewModelTest {
    private val app = testApp
    private val db = freshDatabase()
    private val books = db.books()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val settings = Settings(PreferenceDataStoreFactory.create(scope = scope) { File(app.filesDir, "t${System.nanoTime()}.preferences_pb") })
    private val engine = FakeEngine()
    private val id = runBlocking { books.insert(aBook("a")) }

    private val screens = mutableListOf<ReaderViewModel>()
    private fun screen(id: Long, books: com.bookreader.app.data.BookDao, settings: com.bookreader.app.data.Settings, open: suspend (com.bookreader.app.data.Book) -> OpenBook?, scope: kotlinx.coroutines.CoroutineScope, now: () -> Long = System::currentTimeMillis) =
        ReaderViewModel(id, books, settings, open, scope, now = now).also { screens += it }

    @After
    fun stop() {
        scope.cancel()
        // A screen still listening to a closed database would bring the whole run down.
        runBlocking { screens.forEach { it.viewModelScope.coroutineContext[kotlinx.coroutines.Job]!!.cancelAndJoin() } }
        db.close()
    }

    private fun reading(open: OpenBook? = FakeBook(), book: Long = id) = screen(book, books, settings, { open }, scope).also { vm ->
        until { vm.state.value != ReaderState.Loading }
        act { vm.attach(engine) }
    }

    /** Does it on the main thread, as the app would, and lets what follows from it finish. */
    private fun act(step: () -> Unit) = InstrumentationRegistry.getInstrumentation().run { runOnMainSync(step); waitForIdleSync() }

    /** Real time, because the database runs on its own threads. */
    private fun until(check: suspend () -> Boolean) = runBlocking { withTimeout(5000) { while (!check()) delay(10) } }

    @Test
    fun `every new place is saved the last one last`() {
        val vm = reading()
        act { engine.place.value = Place("a", 0.1) }
        act { engine.place.value = Place("b", 0.2) }
        act { engine.place.value = Place("c", 0.3) }
        until { books.byId(id)!!.position == "c" }
        runBlocking { assertEquals(0.3, books.byId(id)!!.percent, 0.0) }
        assertEquals(Place("c", 0.3), vm.place.value)
    }

    @Test
    fun `a place that no longer exists falls back to the percent`() {
        val vm = reading()
        act { vm.jump("gone", 0.42) }
        assertEquals(0.42, engine.wentTo)
        act { vm.jump("b", 0.42) }
        assertEquals("b", engine.wentTo)
    }

    @Test
    fun `after a jump the old page is one tap away until you read on`() {
        val vm = reading()
        fun at(name: String, step: Double) { act { engine.place.value = Place(name, step / 100, step = step) } }
        at("a", 10.0)
        act { vm.jumpToPercent(0.6) }
        at("x", 60.0)
        act { vm.jumpToPercent(0.7) }
        at("y", 70.0)
        assertEquals("the first place, not the stop on the way", "a", vm.cameFrom.value?.position)
        act { vm.goBack() }
        assertEquals("a", engine.wentTo)
        assertNull(vm.cameFrom.value)
        at("a", 10.0)
        act { vm.jump("b") }
        at("b", 50.0)
        repeat(9) { at("p$it", 51.0 + it) }
        assertEquals("a", vm.cameFrom.value?.position)
        at("p9", 60.0)
        assertNull(vm.cameFrom.value)
    }

    @Test
    fun `a book that cannot be opened says so`() {
        assertEquals(ReaderState.Failed, reading(open = null).state.value)
        assertEquals(ReaderState.Failed, reading(book = 999).state.value)
        val throwing = screen(id, books, settings, { throw SecurityException() }, scope)
        until { throwing.state.value == ReaderState.Failed }
    }

    @Test
    fun `bookmarking the same page twice leaves none`() {
        val vm = reading()
        act { vm.toggleBookmark("nowhere yet") }
        act { engine.place.value = Place("a", 0.1) }
        act { vm.toggleBookmark("Loomings · 10%") }
        until { vm.isBookmarked.value }
        assertEquals("Loomings · 10%", vm.bookmarks.value.single().label)
        act { engine.place.value = Place("b", 0.2) }
        until { !vm.isBookmarked.value }
        act { engine.place.value = Place("a", 0.1) }
        until { vm.isBookmarked.value }
        act { vm.toggleBookmark("Loomings · 10%") }
        until { vm.bookmarks.value.isEmpty() && !vm.isBookmarked.value }
    }

    @Test
    fun `neighbouring pages with the same percent have their own bookmarks`() {
        fun at(progress: Double) = Place("""{"href":"c1.xhtml","type":"text/html","locations":{"progression":$progress,"totalProgression":0.2}}""", 0.2)
        val vm = reading()
        act { engine.place.value = at(0.10) }
        act { vm.toggleBookmark("first") }
        until { vm.isBookmarked.value }
        act { engine.place.value = at(0.11) }
        until { !vm.isBookmarked.value }
        act { vm.toggleBookmark("second") }
        until { vm.bookmarks.value.size == 2 }
    }

    @Test
    fun `search stops at five hundred and says there are more`() {
        val vm = reading(FakeBook(matches = 800))
        act { vm.search("whale") }
        until { !vm.search.value.running }
        assertEquals(500, vm.search.value.matches.size)
        assertTrue(vm.search.value.more)
    }

    @Test
    fun `a new search replaces a slow one and blank clears it`() {
        val vm = reading(FakeBook(matches = 3))
        act { vm.search("slow") }
        runBlocking { delay(500) }
        act { vm.search("whale") }
        until { !vm.search.value.running }
        assertEquals("whale", vm.search.value.matches.first().hit)
        runBlocking { delay(2200) }
        assertEquals("whale", vm.search.value.query)
        act { vm.search("   ") }
        assertEquals(emptyList<Match>(), vm.search.value.matches)
        assertFalse(vm.search.value.running)
    }

    @Test
    fun `back closes the top window then the controls then the book`() {
        val vm = reading()
        act { vm.toggleControls() }
        act { vm.show(Panel.LOOK) }
        act { vm.show(Panel.MORE) }
        assertEquals(listOf(Panel.LOOK, Panel.CONTROLS, Panel.NONE), List(3) { assertTrue(vm.back()); vm.panel.value })
        assertFalse(vm.back())
    }

    @Test
    fun `a books own look leaves the others alone`() {
        val vm = reading()
        act { vm.changeLook(Look(size = 22)) }
        until { settings.flow.first().look.size == 22 && vm.look.value?.size == 22 }
        act { vm.setOnlyThisBook(true) }
        act { vm.changeLook(Look(size = 28, theme = PageTheme.DARK)) }
        until { Look.fromJson(books.byId(id)!!.look)?.size == 28 }
        assertEquals(22, runBlocking { settings.flow.first().look.size })
        assertEquals(28, vm.look.value?.size)
        act { vm.setOnlyThisBook(false) }
        until { books.byId(id)!!.look == null }
        assertEquals(22, vm.look.value?.size)
    }

    @Test
    fun `the pages and the text of a PDF scroll on their own`() {
        fun pdf(name: String, look: String?) = runBlocking { books.insert(aBook(name).copy(format = com.bookreader.app.data.BookFormat.PDF, look = look)) }
        fun ReaderViewModel.ways() = look.value!!.let { it.pagesScroll to it.scroll }
        val id = pdf("p", null)
        val vm = reading(book = id)
        until { vm.look.value != null }
        act { vm.setPdfScroll(true) }
        until { vm.ways() == (true to false) }
        act { vm.setPdfScroll(false); vm.changeLook(vm.look.value!!.copy(scroll = true)) }
        until { vm.ways() == (false to true) && Look.fromJson(books.byId(id)!!.look)!!.let { it.scroll && !it.pagesScroll } }
        val again = reading(book = id)
        until { again.look.value != null }
        assertEquals("both are remembered", false to true, again.ways())
        val stuck = reading(book = pdf("stuck", """{"scroll":true}"""))
        until { stuck.look.value != null }
        assertEquals("a book from before is put right", true to false, stuck.ways())
    }

    @Test
    fun `volume keys turn pages only over the bare page`() {
        val down = android.view.KeyEvent.KEYCODE_VOLUME_DOWN
        val up = android.view.KeyEvent.KEYCODE_VOLUME_UP
        assertEquals(true, volumeTurn(down, true, Panel.NONE))
        assertEquals(false, volumeTurn(up, true, Panel.NONE))
        assertNull(volumeTurn(down, false, Panel.NONE))
        assertNull(volumeTurn(down, true, Panel.LOOK))
        assertNull(volumeTurn(android.view.KeyEvent.KEYCODE_A, true, Panel.NONE))
    }

    private fun realBook() = runBlocking {
        val file = File(app.cacheDir, "real.epub").apply { writeBytes(epub()) }
        EpubBook.of(BookInspector(app).open(Uri.fromFile(file))!!)
    }

    @Test
    fun `a real book gives its chapters resumes and is searched`() = runBlocking {
        val book = realBook()
        assertEquals(listOf("Loomings", "The Carpet-Bag", "The Spouter-Inn"), book.chapters.map { it.title })
        val second = book.chapters[1]
        assertEquals(second.part, book.resume(second.position, 0.4)!!.href.toString())
        val gone = second.position.replace("c1.xhtml", "deleted.xhtml")
        assertTrue(gone != second.position)
        assertEquals("nearest by percent", book.chapters[2].part, book.resume(gone, 0.9)!!.href.toString())
        assertEquals("starts again if there is nothing to go by", null, book.resume("not a place", 0.0))
        val found = mutableListOf<Match>()
        book.search("WHALE") { found += it; true }
        assertEquals(3, found.size)
        assertEquals("whale", found[0].hit)
        assertTrue(found[0].before.endsWith("The "))
        found.clear()
        book.search("whale") { found += it; false }
        assertEquals(1, found.size)
    }

    @Test
    fun `chapters sharing one file are told apart`() = runBlocking {
        val text = "word ".repeat(2000)
        val page = """<html xmlns="http://www.w3.org/1999/xhtml"><head><title>x</title></head><body><h2 id="a">A</h2><p>$text</p><h2><a id='b'/>B</h2><p>$text</p></body></html>"""
        val nav = """<html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><body><nav epub:type="toc"><ol><li><a href="c0.xhtml#a">First</a></li><li><a href="c0.xhtml#b">Second</a></li><li><a href="c2.xhtml">Third</a></li></ol></nav></body></html>"""
        val file = File(app.cacheDir, "shared.epub").apply { writeBytes(epub(replace = mapOf("OPS/c0.xhtml" to page, "OPS/nav.xhtml" to nav))) }
        val book = EpubBook.of(BookInspector(app).open(Uri.fromFile(file))!!)
        assertEquals(listOf(0.0, 0.5, 0.0), book.chapters.map { Math.round(it.start * 100) / 100.0 })
        val part = book.chapters[0].part
        assertEquals(listOf(0, 0, 1, 1), listOf(0.0, 0.3, 0.5, 0.9).map { book.chapterAt(part, it) })
        val between = book.publication.readingOrder[1].url().toString()
        assertEquals("a file with no chapter of its own continues the last one", 1, book.chapterAt(between, 0.0))
        assertEquals(2, book.chapterAt(book.chapters[2].part, 0.0))
    }

    @Test
    fun `a highlight is stored at once and a written note when it closes`() {
        val vm = reading()
        act { engine.place.value = Place("a", 0.1) }
        act { vm.mark("here", "marked words", "Chapter 1", NoteColor.GREEN, write = false) }
        until { vm.notes.value.singleOrNull()?.quote == "marked words" }
        assertEquals(Panel.NONE, vm.panel.value)

        act { vm.show(Panel.NOTES); vm.edit(vm.notes.value[0]); vm.change { it.copy(text = "a thought") } }
        act { vm.back() }
        assertEquals("back to the list it was opened from", Panel.NOTES, vm.panel.value)
        until { vm.notes.value.single().text == "a thought" }
        act { vm.edit(vm.notes.value[0]); vm.deleteNote(vm.notes.value[0]) }
        until { vm.notes.value.isEmpty() }
    }

    @Test
    fun `leaving the app half way through a note keeps the words once`() {
        val vm = reading()
        act { engine.place.value = Place("a", 0.1) }
        act { vm.mark(null, null, "Chapter 1", NoteColor.YELLOW, write = true); vm.change { it.copy(text = "half") } }
        act { vm.paused() }
        until { vm.notes.value.singleOrNull()?.text == "half" && vm.editing.value?.id != 0L }
        act { vm.change { it.copy(text = "half and whole") }; vm.back() }
        until { vm.notes.value.single().text == "half and whole" }
        act { vm.mark(null, null, "Chapter 1", NoteColor.YELLOW, write = true) }
        act { vm.back() }
        assertEquals("an empty note leaves nothing behind", 1, vm.notes.value.size)
    }

    @Test
    fun `reading time counts turns and forgives a phone left open`() {
        var clock = 1_000_000L
        val vm = screen(id, books, settings, { FakeBook() }, scope, now = { clock })
        until { vm.state.value != ReaderState.Loading }
        act { vm.attach(engine); engine.place.value = Place("a", 0.1); vm.resumed() }
        clock += 60_000
        act { engine.place.value = Place("b", 0.2) }
        clock += 3_600_000
        act { engine.place.value = Place("c", 1.0) }
        clock += 30_000
        act { vm.paused() }
        clock += 500_000
        act { engine.place.value = Place("a", 0.1) }
        try { until { books.days().first().sumOf { it.millis } == 60_000L + 120_000 + 30_000 } } catch (e: Exception) { throw AssertionError("time was " + runBlocking { books.days().first() }, e) }
        try { until { books.byId(id)!!.finishedAt != null } } catch (e: Exception) { throw AssertionError("book was " + runBlocking { books.byId(id) }, e) }
        until { vm.finishedNow.value == 1 }
        act { vm.finishedNow.value = null; engine.place.value = Place("b", 0.5) }
        act { engine.place.value = Place("c", 1.0) }
        Thread.sleep(300)
        assertEquals("only once", null, vm.finishedNow.value)
    }

    @Test
    fun `the last page counts even when the phone is too busy to save it`() {
        val waiting = java.util.concurrent.ConcurrentLinkedQueue<Runnable>()
        var busy = true
        val slow = object : kotlinx.coroutines.CoroutineDispatcher() {
            override fun dispatch(context: kotlin.coroutines.CoroutineContext, block: Runnable) { if (busy) waiting += block else kotlinx.coroutines.Dispatchers.IO.dispatch(context, block) }
        }
        val vm = screen(id, books, settings, { FakeBook() }, kotlinx.coroutines.CoroutineScope(slow))
        until { vm.state.value != ReaderState.Loading }
        act { vm.attach(engine); engine.place.value = Place("b", 0.9) }
        act { engine.place.value = Place("c", 1.0) }
        act { engine.place.value = Place("a", 0.1) }
        busy = false
        waiting.forEach { it.run() }
        until { books.byId(id)!!.position == "a" }
        until { books.byId(id)!!.finishedAt != null }
    }

    @Test
    fun `scripts inside a book are taken out`() = runBlocking {
        val book = realBook().publication
        val page = book.get(book.readingOrder[0])!!.read().getOrNull()!!.toString(Charsets.UTF_8)
        assertFalse(page.contains("window.bad"))
        assertTrue(page.contains("Call me Ishmael"))
    }
}
