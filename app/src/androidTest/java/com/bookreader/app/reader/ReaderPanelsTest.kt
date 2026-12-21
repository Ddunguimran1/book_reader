package com.bookreader.app.reader

import kotlinx.coroutines.cancelAndJoin
import androidx.lifecycle.viewModelScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import com.bookreader.app.data.Settings
import com.bookreader.app.data.aBook
import com.bookreader.app.ui.BookReaderTheme
import com.bookreader.app.ui.PageTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bookreader.app.freshDatabase
import com.bookreader.app.testApp
import java.io.File

@RunWith(AndroidJUnit4::class)
class ReaderPanelsTest {
    @get:Rule
    val compose = createComposeRule()

    private val app = testApp
    private val db = freshDatabase()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val settings = Settings(PreferenceDataStoreFactory.create(scope = scope) { File(app.filesDir, "p${System.nanoTime()}.preferences_pb") })
    private val engine = FakeEngine()
    private var left = false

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

    private fun show(book: FakeBook): ReaderViewModel {
        val id = runBlocking { db.books().insert(aBook("Moby-Dick")) }
        val vm = screen(id, db.books(), settings, { book }, scope)
        compose.waitUntil(5000) { vm.state.value is ReaderState.Ready }
        vm.attach(engine)
        engine.place.value = Place("a", 0.31, chapter = "The Chart", part = "c44", chapterNumber = 0, chapterStepsLeft = 12.0)
        compose.setContent { BookReaderTheme { ReaderPanels(vm, vm.state.value as ReaderState.Ready) { left = true } } }
        return vm
    }

    private fun see(text: String) = compose.waitUntil(5000) { runCatching { compose.onNodeWithText(text).assertIsDisplayed() }.isSuccess }

    @Test
    fun `controls show where you are and lead to every window`() {
        val vm = show(FakeBook(listOf(Chapter("The Chart", "a", "c44", 0), Chapter("The Affidavit", "b", "c45", 0))))
        compose.onNodeWithText("Contents").assertDoesNotExist()
        compose.runOnUiThread { vm.toggleControls() }
        see("Moby-Dick")
        see("8 min left in chapter")
        compose.onNodeWithText("Contents").performClick()
        see("You are here")
        compose.onNodeWithText("The Affidavit").performClick()
        assertEquals("b", engine.wentTo)
        assertEquals(Panel.NONE, vm.panel.value)
    }

    @Test
    fun `a book without contents goes straight to bookmarks`() {
        val vm = show(FakeBook())
        compose.runOnUiThread { vm.toggleControls() }
        see("Moby-Dick")
        compose.onNodeWithContentDescription("Add bookmark").performClick()
        compose.waitUntil(5000) { runCatching { compose.onNodeWithContentDescription("Remove bookmark").assertIsDisplayed() }.isSuccess }
        compose.runOnUiThread { vm.show(Panel.CONTENTS) }
        see("The Chart · 31%")
        compose.onNodeWithText("Chapters").assertDoesNotExist()
        compose.onNodeWithText("The Chart · 31%").performClick()
        assertEquals("a", engine.wentTo)
    }

    @Test
    fun `search shows what it found`() {
        val vm = show(FakeBook(matches = 2))
        compose.runOnUiThread { vm.show(Panel.SEARCH) }
        compose.onNodeWithContentDescription("Search this book").performTextInput("whale")
        see("2 matches")
    }

    @Test
    fun `the Look panel changes the page`() {
        val vm = show(FakeBook())
        compose.runOnUiThread { vm.show(Panel.LOOK) }
        see("Sepia")
        compose.onNodeWithText("Sepia").performClick()
        compose.waitUntil(5000) { vm.look.value?.theme == PageTheme.SEPIA }
        compose.onNodeWithText("More options").performClick()
        see("Only for this book")
    }
}
