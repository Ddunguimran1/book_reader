package com.bookreader.app.library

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
        show { YouScreen(settings, { settings = it(settings) }, {}, {}) }
        compose.onNodeWithText("Paper").performScrollTo().performClick()
        assertEquals(AppTheme.PAPER, settings.theme)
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
    fun `every switch on the You tab changes its setting`() {
        var settings = AppSettings()
        show { YouScreen(settings, { settings = it(settings) }, {}, {}) }
        listOf("Grid", "Volume keys turn pages", "Keep screen on", "Page turn animation").forEach { compose.onNodeWithText(it).performScrollTo().performClick() }
        assertEquals(AppSettings(opensOnGrid = true, volumeKeys = false, keepScreenOn = false, animateTurns = false), settings)
    }
}
