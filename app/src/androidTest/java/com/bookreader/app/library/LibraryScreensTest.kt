package com.bookreader.app.library

import com.bookreader.app.data.shownTheme
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import com.bookreader.app.reader.warmthAt
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import com.bookreader.app.you.TapsScreen
import com.bookreader.app.you.StatsScreen
import com.bookreader.app.notes.ReviewScreen
import com.bookreader.app.notes.NotesScreen
import com.bookreader.app.notes.BookNotesScreen
import com.bookreader.app.data.TapAction
import com.bookreader.app.data.ReadingDay
import com.bookreader.app.data.NoteColor
import com.bookreader.app.data.Note
import androidx.compose.ui.test.swipe
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Offset
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.bookreader.app.data.AppSettings
import com.bookreader.app.data.Book
import com.bookreader.app.data.BookSort
import com.bookreader.app.data.aBook
import com.bookreader.app.importing.AddBooksScreen
import com.bookreader.app.importing.FirstOpenScreen
import com.bookreader.app.importing.ImportItem
import com.bookreader.app.importing.ImportState
import com.bookreader.app.importing.SkipReason
import com.bookreader.app.ui.AppTheme
import com.bookreader.app.ui.BookReaderTheme
import com.bookreader.app.you.YouScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

@RunWith(AndroidJUnit4::class)
class LibraryScreensTest {
    @get:Rule
    val compose = createComposeRule()

    private var opened: Book? = null
    private fun show(content: @Composable () -> Unit) = compose.setContent { BookReaderTheme(content) }
    private fun library(vararg books: Book) = show { LibraryScreen(books.toList(), books.size, { opened = it }, {}, {}, {}, {}) }
    private fun book(id: Long, title: String, percent: Double = 0.0, author: String? = "Someone") = aBook(title, openedAt = id).copy(id = id, percent = percent, author = author)

    @Test
    fun `first open names the formats that work`() {
        show { FirstOpenScreen({}, {}) }
        compose.onNodeWithText("Add your first book").assertExists()
        compose.onNodeWithText("EPUB and PDF").assertExists()
    }

    @Test
    fun `one book shows the carousel without arrows`() {
        library(book(1, "Emma", 0.31))
        compose.waitUntil(5000) { runCatching { compose.onNodeWithContentDescription("Emma, 31% read, 1 of 1").assertIsDisplayed() }.isSuccess }
        compose.onNodeWithText("All 1 book").assertExists()
        compose.onNodeWithContentDescription("Next book").assertDoesNotExist()
        compose.onNodeWithText("Continue reading").performClick()
        assertEquals("Emma", opened?.title)
    }

    @Test
    fun `a screen reader can browse and open the carousel`() {
        library(book(1, "Emma", 0.31), book(2, "Walden"), book(3, "Dracula"))
        compose.waitUntil(5000) { runCatching { compose.onNodeWithContentDescription("Emma, 31% read, 1 of 3").assertIsDisplayed() }.isSuccess }
        val actions = compose.onNodeWithTag("carousel").fetchSemanticsNode().config.getOrNull(SemanticsActions.CustomActions)!!
        assertEquals(listOf("Next book", "Previous book"), actions.map { it.label })
        compose.runOnUiThread { actions[1].action() }
        compose.waitUntil(5000) { runCatching { compose.onNodeWithContentDescription("Dracula, 0% read, 3 of 3").assertIsDisplayed() }.isSuccess }
        val open = compose.onNodeWithTag("carousel").fetchSemanticsNode().config[SemanticsActions.OnClick].action!!
        compose.runOnUiThread { open() }
        assertEquals("Dracula", opened?.title)
    }

    @Test
    fun `the arrows move the carousel`() {
        library(book(1, "Emma"), book(2, "Walden"), book(3, "Dracula"))
        compose.waitUntil(5000) { runCatching { compose.onNodeWithTag("carousel").assertIsDisplayed() }.isSuccess }
        compose.onNodeWithContentDescription("Next book").performClick()
        compose.waitUntil(5000) { runCatching { compose.onNodeWithContentDescription("Walden, 0% read, 2 of 3").assertIsDisplayed() }.isSuccess }
        compose.onNodeWithText("Walden").assertExists()
    }

    @Test
    fun `search ignores case and accents and looks at authors`() {
        val all = listOf(book(1, "Wuthering Heights", author = "Emily Brontë"), book(2, "Dracula"))
        show { LibrarySearchScreen(all, {}, {}) }
        val field = compose.onNodeWithContentDescription("Search your library")
        field.performTextInput("emi bronte")
        compose.onNodeWithText("Wuthering Heights").assertExists()
        compose.onNodeWithText("Dracula").assertDoesNotExist()
        field.performTextInput("zzz")
        compose.onNodeWithText("No books match").assertExists()
    }

    @Test
    fun `sorting ignores case and puts unknown authors last`() {
        val all = listOf(book(1, "b", author = null), book(2, "C", author = "zed"), book(3, "a", author = "Abe"))
        assertEquals("abC", all.sortedFor(BookSort.TITLE).joinToString("") { it.title })
        assertEquals("aCb", all.sortedFor(BookSort.AUTHOR).joinToString("") { it.title })
        assertEquals("aCb", all.sortedFor(BookSort.RECENT).joinToString("") { it.title })
    }

    @Test
    fun `the carousel leads with what is being read then new books then finished ones`() {
        val shelf = listOf(book(1, "older", 0.2), book(2, "done", 1.0), book(3, "now", 0.5)) + (4L..60L).map { book(it, "new").copy(openedAt = null) }
        val order = shelf.forCarousel().map { it.title }
        assertEquals(listOf("now", "older", "new"), order.take(3))
        assertEquals("done", order.last())
    }

    @Test
    fun `a swipe up brings in all books and a swipe down puts them away`() {
        val books = listOf(book(1, "Emma", 0.3), book(2, "Walden"))
        var details: Book? = null
        show {
            LibraryPages(rememberPagerState { 2 }, { LibraryScreen(books, 2, {}, {}, {}, {}, {}) }) {
                AllBooksScreen(books, BookSort.TITLE, {}, { opened = it }, { details = it }, {}, {})
            }
        }
        compose.onNodeWithText("All books").assertIsNotDisplayed()
        // Starts on the carousel itself, where most thumbs will be.
        compose.onNodeWithTag("carousel").performTouchInput { swipe(center, center - Offset(0f, height * 0.6f), 150) }
        compose.onNodeWithText("All books").assertIsDisplayed()
        compose.onNodeWithContentDescription("Walden, Someone, 0% read").performClick()
        assertEquals("one tap reads", "Walden", opened?.title)
        compose.onNodeWithContentDescription("Details of Emma").performClick()
        assertEquals("Emma", details?.title)
        compose.onNodeWithText("All books").performTouchInput { swipe(center, center + Offset(0f, 900f), 150) }
        compose.onNodeWithText("All books").assertIsNotDisplayed()
    }

    @Test
    fun `the name of a book never moves or resizes the carousel`() {
        var books by mutableStateOf(listOf(book(1, "Emma", author = null)))
        show { LibraryScreen(books, 1, {}, {}, {}, {}, {}) }
        fun place(): Rect {
            compose.waitUntil(5000) { runCatching { compose.onNodeWithTag("carousel").assertIsDisplayed() }.isSuccess }
            return compose.onNodeWithTag("carousel").fetchSemanticsNode().boundsInRoot
        }
        val short = place()
        compose.runOnUiThread { books = listOf(book(2, "The Strange Case of Dr Jekyll and Mr Hyde and Many Other Long Stories Besides")) }
        compose.waitForIdle()
        assertEquals(short, place())
    }

    @Test
    fun `opening another book brings it to the front`() {
        var books by mutableStateOf(listOf(book(2, "Emma", 0.3), book(1, "Walden", 0.1)))
        show { LibraryScreen(books, 2, {}, {}, {}, {}, {}) }
        compose.waitUntil(5000) { runCatching { compose.onNodeWithTag("carousel").assertIsDisplayed() }.isSuccess }
        compose.runOnUiThread { books = listOf(books[1].copy(openedAt = 9), books[0]) }
        compose.waitUntil(5000) { runCatching { compose.onNodeWithContentDescription("Walden, 10% read, 1 of 2").assertIsDisplayed() }.isSuccess }
        compose.mainClock.advanceTimeBy(2000)
        compose.onNodeWithText("Walden").assertExists()
    }

    @Test
    fun `picking a theme saves it`() {
        var settings = AppSettings()
        show { com.bookreader.app.you.ThemeScreen(settings, { settings = it(settings) }) {} }
        compose.onNodeWithText("Mocha").performScrollTo().performClick()
        assertEquals(AppTheme.MOCHA, settings.theme)
        compose.onNodeWithText("Match phone").performClick()
        compose.onNodeWithText("Blush").performScrollTo().performClick()
        assertEquals(AppTheme.BLUSH, settings.dayTheme)
        assertEquals(AppTheme.MOCHA, settings.nightTheme)
        assertEquals(AppTheme.MOCHA, settings.shownTheme(night = true))
        assertEquals(AppTheme.BLUSH, settings.shownTheme(night = false))
    }

    @Test
    fun `a lost book offers to find its file`() {
        show { BookDetailsScreen(book(1, "Emma").copy(missing = true), true, {}, {}, {}, {}) }
        compose.onNodeWithText("File not found").assertExists()
        compose.onNodeWithText("Find the file").assertExists()
        compose.onNodeWithText("Continue reading").assertDoesNotExist()
        compose.onNodeWithText("That file is a different book", substring = true).assertExists()
    }

    @Test
    fun `removing asks first and says the file stays`() {
        var removed = false
        show { BookDetailsScreen(book(1, "Emma").copy(ownCopy = false), false, {}, {}, { removed = true }, {}) }
        compose.onNodeWithText("Remove from library").performScrollTo().performClick()
        assertTrue(!removed)
        compose.onNodeWithText("The file stays in your folder", substring = true).assertExists()
        compose.onNodeWithText("Remove").performClick()
        assertTrue(removed)
    }

    @Test
    fun `skipped files say why`() {
        show { AddBooksScreen(listOf(ImportItem("a.epub", ImportState.DONE), ImportItem("manual.pdf", ImportState.SKIPPED, SkipReason.PASSWORD)), false, {}, {}, {}, {}) }
        compose.onNodeWithText("manual.pdf").assertExists()
        compose.onNodeWithText("Skipped: it needs a password").assertExists()
        assertEquals(1, compose.onAllNodesWithText("Added").fetchSemanticsNodes().size)
    }

    @Test
    fun `every switch in Taps and buttons changes its setting`() {
        var settings by mutableStateOf(AppSettings())
        show { TapsScreen(settings, { settings = it(settings) }) {} }
        listOf("Volume keys turn pages", "Keep screen on", "Page turn animation", "Swipe up for notes", "Slide on the left edge for brightness")
            .forEach { compose.onNodeWithText(it).performScrollTo().performClick() }
        compose.onAllNodesWithText("Next")[0].performScrollTo().performClick()
        compose.onAllNodesWithText("Nothing")[1].performScrollTo().performClick()
        assertEquals(AppSettings(volumeKeys = false, keepScreenOn = false, animateTurns = false, swipeUpNotes = false, edgeBrightness = false, leftTap = TapAction.NEXT, rightTap = TapAction.NOTHING), settings)
    }

    private fun note(id: Long, book: Long = 1, text: String = "", color: NoteColor = NoteColor.YELLOW, quote: String? = "Quote $id") =
        Note(id, book, "p$id", 0.1, "Chapter $id", quote, text, color = color, createdAt = System.currentTimeMillis() - id)

    @Test
    fun `the Notes tab lists books and keeps notes of removed ones`() {
        var went: Long? = null
        show { NotesScreen(listOf(note(1), note(2, 2)), listOf(book(1, "Emma"), book(2, "Walden").copy(removed = true)), 100, {}, { went = it }) {} }
        compose.onNodeWithText("2 to look back on").assertExists()
        compose.onNodeWithText("2 in all").assertExists()
        compose.onNode(hasText("Walden") and hasClickAction()).performClick()
        assertEquals(2L, went)
    }

    @Test
    fun `typing a list in a note numbers the next line`() {
        var text by mutableStateOf("")
        show { com.bookreader.app.notes.WritingField("Your thought", text, lines = 3) { text = it } }
        val field = compose.onNodeWithContentDescription("Your thought")
        field.performTextInput("1. Fear")
        field.performTextInput("\n")
        field.performTextInput("Greed")
        field.performTextInput("\n")
        field.performTextInput("\n")
        field.performTextInput("Done")
        assertEquals("1. Fear\n2. Greed\nDone", text)
    }

    @Test
    fun `the note bar makes bold headings and checklists and undoes them`() {
        var text by mutableStateOf("")
        show { com.bookreader.app.notes.WritingField("Your thought", text, lines = 3) { text = it } }
        val field = compose.onNodeWithContentDescription("Your thought")
        field.performTextInput("Plan")
        compose.onNodeWithContentDescription("Heading").performClick()
        field.performTextInput("\n")
        compose.onNodeWithContentDescription("Checklist").performClick()
        field.performTextInput("read")
        field.performTextInput("\n")
        field.performTextInput("note")
        assertEquals("# Plan\n- [ ] read\n- [ ] note", text)
        compose.onNodeWithContentDescription("Bold").performClick()
        field.performTextInput("key")
        assertEquals("# Plan\n- [ ] read\n- [ ] note**key**", text)
        compose.onNodeWithContentDescription("Undo").performClick()
        compose.onNodeWithContentDescription("Undo").performClick()
        assertEquals("# Plan\n- [ ] read\n- [ ] note", text)
        compose.onNodeWithContentDescription("Redo").performClick()
        assertEquals("# Plan\n- [ ] read\n- [ ] note****", text)
    }

    @Test
    fun `checklists in saved notes can be ticked`() {
        var ticked: Int? = null
        show { BookNotesScreen(book(1, "Emma"), listOf(note(1, text = "# Jobs\n- [ ] milk\n- [x] **eggs**", quote = null)), {}, { _, line -> ticked = line }) {} }
        compose.onNodeWithText("Jobs").assertExists()
        compose.onNodeWithText("☑ eggs").assertIsOn()
        compose.onNodeWithText("☐ milk").assertIsOff().performClick()
        assertEquals(1, ticked)
    }

    @Test
    fun `finished books stand by year with their awards`() {
        val done = java.time.LocalDate.of(2025, 3, 2).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        var opened: Book? = null
        show { com.bookreader.app.you.FinishedScreen(listOf(book(1, "Dracula").copy(finishedAt = done), book(2, "Emma")), listOf(ReadingDay(1, 1, 7_200_000)), emptyList(), { opened = it }) {} }
        compose.onNodeWithContentDescription("First book, earned").assertExists()
        compose.onNodeWithContentDescription("5 books, 1 of 5").assertExists()
        compose.onNode(androidx.compose.ui.test.hasScrollAction()).performScrollToNode(androidx.compose.ui.test.hasText("Dracula"))
        compose.onNodeWithText("2025").assertExists()
        compose.onNodeWithText("Emma").assertDoesNotExist()
        compose.onNodeWithText("Dracula").performClick()
        assertEquals(1L, opened?.id)
    }

    @Test
    fun `notes stand under the same genres as the books`() {
        show { NotesScreen(listOf(note(1), note(2, 2), note(3, 2), note(4, 3)), listOf(book(1, "Dracula"), book(2, "Rich Dad Poor Dad"), book(3, "Tide tables")), 100, {}, {}) {} }
        compose.onNodeWithText("Money and business").assertDoesNotExist()
        compose.onNodeWithText("Genres").performClick()
        val order = listOf("Money and business", "Stories and classics", "Not sorted yet").map { compose.onNodeWithText(it).fetchSemanticsNode().boundsInRoot.top }
        assertEquals("most notes first, unsorted last", order.sorted(), order)
        compose.onNode(hasText("Tide tables") and hasClickAction()).assertExists()
    }

    @Test
    fun `book notes can be narrowed to one colour`() {
        show { BookNotesScreen(book(1, "Emma"), listOf(note(1), note(2, text = "A thought", color = NoteColor.BLUE)), {}) {} }
        compose.onNodeWithText("Blue").performClick()
        compose.onNodeWithText("Quote 1").assertDoesNotExist()
        compose.onNodeWithText("A thought").assertExists()
        compose.onNodeWithText("All 2").performClick()
        compose.onNodeWithText("Quote 1").assertExists()
    }

    @Test
    fun `the daily review goes through every card and ends`() {
        var notes by mutableStateOf(listOf(note(1), note(2)))
        show { ReviewScreen(notes, listOf(book(1, "Emma")), 100, { seen, gap -> notes = notes.map { if (it.id == seen.id) it.copy(reviewedOn = 100, reviewGap = gap) else it } }, {}) {} }
        compose.onNodeWithText("1 of 2").assertExists()
        compose.onNodeWithText("Next").performClick()
        compose.onNodeWithText("2 of 2").assertExists()
        compose.onNodeWithText("Show less often").performClick()
        compose.onNodeWithText("That’s all for today").assertExists()
        assertEquals(setOf(2, 6), notes.map { it.reviewGap }.toSet())
    }

    @Test
    fun `stats show the week and hide the streak when asked`() {
        val today = java.time.LocalDate.now().toEpochDay()
        var settings by mutableStateOf(AppSettings())
        show { StatsScreen(listOf(ReadingDay(1, today, 5_400_000), ReadingDay(1, today - 1, 1_800_000)), listOf(book(1, "Emma")), settings, { settings = it(settings) }) {} }
        compose.onAllNodesWithText("2 h 0 min")[0].assertExists()
        compose.onNodeWithText("About 1 h 0 min a day").assertExists()
        compose.onNodeWithText("2 days").performScrollTo().assertExists()
        compose.onNodeWithText("Count streaks").performScrollTo().performClick()
        compose.onNodeWithText("2 days").assertDoesNotExist()
    }

    @Test
    fun `books stand on shelves and a shelf opens`() {
        val books = listOf(book(1, "The psychology of money"), book(2, "Rich Dad Poor Dad"), book(3, "Dracula"), book(4, "Tide tables"))
        var by by mutableStateOf(false)
        var shelf: String? = null
        var sorting = false
        show { AllBooksScreen(books, BookSort.TITLE, {}, {}, {}, {}, {}, byGenre = by, onByGenre = { by = it }) { Shelves(books, { opened = it }, {}, { shelf = it }) { sorting = true } } }
        compose.onNodeWithText("Genres").performClick()
        compose.onNodeWithText("2 books").assertExists()
        compose.onNodeWithText("Stories and classics").assertExists()
        compose.onNodeWithText("Not sorted yet").performScrollTo().performClick()
        assertTrue(sorting)
        compose.onNodeWithText("Money and business").performClick()
        assertEquals("MONEY", shelf)
        compose.onNodeWithContentDescription("Dracula", substring = true).performClick()
        assertEquals(3L, opened!!.id)
    }

    @Test
    fun `sorting goes book by book and takes a genre of ones own`() {
        var books by mutableStateOf(listOf(book(1, "Tide tables"), book(2, "Dracula"), book(3, "Untold")))
        show { SortScreen(books, { at, shelf -> books = books.map { if (it.id == at.id) it.copy(genre = shelf) else it } }) {} }
        compose.onNodeWithText("Tide tables").assertExists()
        compose.onNodeWithText("Your own genre").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Name of the genre").performScrollTo().performTextInput("Sea")
        compose.onNodeWithText("Add").performScrollTo().performClick()
        compose.onNodeWithText("Untold").assertExists()
        compose.onNodeWithText("Sea").assertExists()
        compose.onNodeWithText("Skip").performScrollTo().performClick()
        compose.onNodeWithText("Every book has a place").assertExists()
        assertEquals(listOf("Sea", null, null), books.map { it.genre })
    }

    @Test
    fun `a book can be renamed and moved`() {
        var book by mutableStateOf(book(1, "drcula"))
        show { BookDetailsScreen(book, false, {}, {}, {}, {}, emptyList(), { book = book.copy(genre = it) }, onName = { title, author -> book = book.copy(title = title, author = author) }) }
        compose.onNodeWithText("Name and author").performScrollTo().performClick()
        compose.onNodeWithContentDescription("Title").performTextReplacement("Dracula")
        compose.onNodeWithText("Save").performClick()
        compose.onNodeWithText("Stories and classics").performScrollTo().assertExists()
        compose.onNodeWithText("Genre").performClick()
        compose.onNodeWithText("Ideas and wisdom").performClick()
        assertEquals("IDEAS", book.genre)
    }

    @Test
    fun `eye comfort follows the clock`() {
        val warm = AppSettings(warmth = 0.5f)
        assertEquals(listOf(0.5f, 0.5f, 0f, 0f, 0.5f), listOf(0, 5, 6, 18, 19).map(warm::warmthAt))
        assertEquals(0.5f, warm.copy(warmEvenings = false).warmthAt(12))
    }
}
