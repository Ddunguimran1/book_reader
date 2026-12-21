package com.bookreader.app.reader

import android.app.Application
import android.net.Uri
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.bookreader.app.data.BookDatabase
import com.bookreader.app.data.Look
import com.bookreader.app.data.Settings
import com.bookreader.app.data.aBook
import com.bookreader.app.epub
import com.bookreader.app.importing.BookInspector
import com.bookreader.app.ui.PageTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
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

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class ReaderViewModelTest {
    private val app = RuntimeEnvironment.getApplication()
    private val db = BookDatabase.open(app)
    private val books = db.books()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val settings = Settings(PreferenceDataStoreFactory.create(scope = scope) { File(app.filesDir, "t${System.nanoTime()}.preferences_pb") })
    private val engine = FakeEngine()
    private val id = runBlocking { books.insert(aBook("a")) }

    @Before fun start() = Dispatchers.setMain(Dispatchers.Unconfined)

    @After
    fun stop() {
        scope.cancel()
        db.close()
        Dispatchers.resetMain()
    }

    private fun reading(open: OpenBook? = FakeBook(), book: Long = id) = ReaderViewModel(book, books, settings, { open }, scope).also { vm ->
        until { vm.state.value != ReaderState.Loading }
        vm.attach(engine)
    }

    /** Real time, because the database runs on its own threads. */
    private fun until(check: suspend () -> Boolean) = runBlocking { withTimeout(5000) { while (!check()) delay(10) } }

    @Test
    fun `every new place is saved, the last one last`() {
        val vm = reading()
        engine.place.value = Place("a", 0.1)
        engine.place.value = Place("b", 0.2)
        engine.place.value = Place("c", 0.3)
        until { books.byId(id)!!.position == "c" }
        runBlocking { assertEquals(0.3, books.byId(id)!!.percent, 0.0) }
        assertEquals(Place("c", 0.3), vm.place.value)
    }

    @Test
    fun `a place that no longer exists falls back to the percent`() {
        val vm = reading()
        vm.jump("gone", 0.42)
        assertEquals(0.42, engine.wentTo)
        vm.jump("b", 0.42)
        assertEquals("b", engine.wentTo)
    }

    @Test
    fun `after a jump the old page is one tap away until you read on`() {
        val vm = reading()
        fun at(name: String, step: Double) { engine.place.value = Place(name, step / 100, step = step) }
        at("a", 10.0)
        vm.jumpToPercent(0.6)
        at("x", 60.0)
        vm.jumpToPercent(0.7)
        at("y", 70.0)
        assertEquals("the first place, not the stop on the way", "a", vm.cameFrom.value?.position)
        vm.goBack()
        assertEquals("a", engine.wentTo)
        assertNull(vm.cameFrom.value)
        at("a", 10.0)
        vm.jump("b")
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
        val throwing = ReaderViewModel(id, books, settings, { throw SecurityException() }, scope)
        until { throwing.state.value == ReaderState.Failed }
    }

    @Test
    fun `bookmarking the same page twice leaves none`() {
        val vm = reading()
        vm.toggleBookmark("nowhere yet")
        engine.place.value = Place("a", 0.1)
        vm.toggleBookmark("Loomings · 10%")
        until { vm.isBookmarked.value }
        assertEquals("Loomings · 10%", vm.bookmarks.value.single().label)
        engine.place.value = Place("b", 0.2)
        until { !vm.isBookmarked.value }
        engine.place.value = Place("a", 0.1)
        until { vm.isBookmarked.value }
        vm.toggleBookmark("Loomings · 10%")
        until { vm.bookmarks.value.isEmpty() && !vm.isBookmarked.value }
    }

    @Test
    fun `search stops at five hundred and says there are more`() {
        val vm = reading(FakeBook(matches = 800))
        vm.search("whale")
        until { !vm.search.value.running }
        assertEquals(500, vm.search.value.matches.size)
        assertTrue(vm.search.value.more)
    }

    @Test
    fun `a new search replaces a slow one and blank clears it`() {
        val vm = reading(FakeBook(matches = 3))
        vm.search("slow")
        runBlocking { delay(500) }
        vm.search("whale")
        until { !vm.search.value.running }
        assertEquals("whale", vm.search.value.matches.first().hit)
        runBlocking { delay(2200) }
        assertEquals("whale", vm.search.value.query)
        vm.search("   ")
        assertEquals(emptyList<Match>(), vm.search.value.matches)
        assertFalse(vm.search.value.running)
    }

    @Test
    fun `back closes the top window, then the controls, then the book`() {
        val vm = reading()
        vm.toggleControls()
        vm.show(Panel.LOOK)
        vm.show(Panel.MORE)
        assertEquals(listOf(Panel.LOOK, Panel.CONTROLS, Panel.NONE), List(3) { assertTrue(vm.back()); vm.panel.value })
        assertFalse(vm.back())
    }

    @Test
    fun `a book's own look leaves the others alone`() {
        val vm = reading()
        vm.changeLook(Look(size = 22))
        until { settings.flow.first().look.size == 22 && vm.look.value?.size == 22 }
        vm.setOnlyThisBook(true)
        vm.changeLook(Look(size = 28, theme = PageTheme.DARK))
        until { Look.fromJson(books.byId(id)!!.look)?.size == 28 }
        assertEquals(22, runBlocking { settings.flow.first().look.size })
        assertEquals(28, vm.look.value?.size)
        vm.setOnlyThisBook(false)
        until { books.byId(id)!!.look == null }
        assertEquals(22, vm.look.value?.size)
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
    fun `a real book gives its chapters, resumes and is searched`() = runBlocking {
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
    fun `scripts inside a book are taken out`() = runBlocking {
        val book = realBook().publication
        val page = book.get(book.readingOrder[0])!!.read().getOrNull()!!.toString(Charsets.UTF_8)
        assertFalse(page.contains("script", ignoreCase = true))
        assertTrue(page.contains("Call me Ishmael"))
    }
}
