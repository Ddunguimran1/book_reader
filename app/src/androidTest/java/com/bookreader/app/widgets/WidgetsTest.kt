package com.bookreader.app.widgets

import org.junit.Rule
import com.bookreader.app.ui.BookReaderTheme
import com.bookreader.app.MainActivity
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.activity.compose.setContent
import android.view.ViewGroup
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.bookreader.app.R
import com.bookreader.app.data.Note
import com.bookreader.app.data.ReadingDay
import com.bookreader.app.data.aBook
import com.bookreader.app.testApp
import com.bookreader.app.ui.AppTheme
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.time.LocalDate

@RunWith(AndroidJUnit4::class)
class WidgetsTest {
    @get:Rule
    val compose = createAndroidComposeRule<MainActivity>()

    private val today = LocalDate.of(2026, 12, 21)
    private val nothing = WidgetFacts(null, emptyList(), emptyList(), emptyMap(), AppTheme.MIDNIGHT, true, today)

    private fun shown(widget: Widget, facts: WidgetFacts): View {
        val views = runBlocking { widget.views(testApp, facts) }
        lateinit var view: View
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            view = views.apply(testApp, FrameLayout(testApp))
            view.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY))
        }
        return view
    }

    private fun View.words(id: Int) = findViewById<TextView>(id).text.toString()

    @Test
    fun `they show the book the streak and a highlight`() {
        val note = Note(1, 7, "x", 0.1, "Chapter 1", "  Call me Ishmael.  ", createdAt = 1)
        val facts = nothing.copy(
            book = aBook("Moby-Dick").copy(id = 7, percent = 0.31, openedAt = 1),
            days = (0L..2L).map { ReadingDay(7, today.toEpochDay() - it, 12 * 60_000) }, notes = listOf(note), titles = mapOf(7L to "Moby-Dick"),
        )
        for (theme in AppTheme.entries) shown(Widget.CONTINUE, facts.copy(theme = theme))
        shown(Widget.CONTINUE, facts).run { assertEquals("Moby-Dick", words(R.id.title)); assertEquals("31% read", words(R.id.percent)) }
        shown(Widget.STREAK, facts).run { assertEquals("3", words(R.id.number)); assertEquals("12 min today", words(R.id.minutes)) }
        shown(Widget.STREAK, facts.copy(countStreaks = false)).run { assertEquals("12", words(R.id.number)); assertEquals("minutes read today", words(R.id.words)) }
        shown(Widget.HIGHLIGHT, facts).run { assertEquals("Call me Ishmael.", words(R.id.quote)); assertEquals("Moby-Dick", words(R.id.source)) }
    }

    @Test
    fun `the widgets window opens in the app itself`() {
        compose.activity.runOnUiThread { compose.activity.setContent { BookReaderTheme { WidgetsScreen({ nothing.copy(book = aBook("Moby-Dick").copy(openedAt = 1)) }) {} } } }
        compose.onNodeWithText("A highlight a day").performScrollTo().assertExists()
        compose.waitUntil(5000) { found(compose.activity.window.decorView, "Moby-Dick") }
    }

    private fun found(view: View, words: String): Boolean = (view as? TextView)?.text?.toString() == words || (view as? ViewGroup)?.let { g -> (0 until g.childCount).any { found(g.getChildAt(it), words) } } == true

    @Test
    fun `with nothing read yet they say what to do`() {
        assertEquals(testApp.getString(R.string.widget_no_book), shown(Widget.CONTINUE, nothing).words(R.id.title))
        assertEquals("0", shown(Widget.STREAK, nothing).words(R.id.number))
        assertTrue(shown(Widget.HIGHLIGHT, nothing).words(R.id.quote).startsWith("Highlight words"))
    }

    @Test
    fun `a book name in the tens of words and a huge percent do no harm`() {
        val long = nothing.copy(book = aBook("A very long name ".repeat(40)).copy(percent = 7.0, openedAt = 1))
        assertEquals("100% read", shown(Widget.CONTINUE, long).words(R.id.percent))
    }
}
