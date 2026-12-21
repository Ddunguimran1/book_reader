package com.bookreader.app.data

import android.app.Application
import org.robolectric.RuntimeEnvironment
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

fun aBook(name: String, addedAt: Long = 1, openedAt: Long? = null, removed: Boolean = false, uri: String = "file:///$name", ownCopy: Boolean = true) = Book(
    title = name, author = "Someone", format = BookFormat.EPUB, uri = uri, ownCopy = ownCopy,
    fingerprint = "print-$name", size = 10, addedAt = addedAt, openedAt = openedAt, removed = removed,
)

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class DatabaseTest {
    private val db = BookDatabase.open(RuntimeEnvironment.getApplication())
    private val books = db.books()

    @After
    fun close() = db.close()

    @Test
    fun `recent puts opened books first and hides removed ones`() = runBlocking {
        books.insert(aBook("old", addedAt = 1))
        books.insert(aBook("new", addedAt = 9))
        books.insert(aBook("read", addedAt = 2, openedAt = 50))
        books.insert(aBook("reading", addedAt = 3, openedAt = 90))
        books.insert(aBook("gone", addedAt = 99, openedAt = 99, removed = true))
        assertEquals(listOf("reading", "read", "new", "old"), books.recent(7).first().map { it.title })
        assertEquals(listOf("reading", "read"), books.recent(2).first().map { it.title })
        assertEquals(4, books.all().first().size)
    }

    @Test
    fun `saving the position changes nothing else`() = runBlocking {
        val id = books.insert(aBook("a").copy(look = "{}"))
        val before = books.byId(id)!!
        books.savePosition(id, "here", 0.4, 77)
        assertEquals(before.copy(position = "here", percent = 0.4, openedAt = 77), books.byId(id))
    }

    @Test
    fun `finding or moving the file keeps the reading position`() = runBlocking {
        val id = books.insert(aBook("a").copy(position = "here", percent = 0.4, missing = true))
        books.saveFile(id, "file:///b", false, "print-b", 12, 5, removed = false)
        val after = books.byId(id)!!
        assertEquals("here", after.position)
        assertEquals(false, after.missing)
        assertEquals("file:///b", after.uri)
    }

    @Test
    fun `a removed book can still be found by its contents`() = runBlocking {
        val id = books.insert(aBook("a", removed = true))
        assertEquals(id, books.byFingerprint("print-a")?.id)
        assertEquals(null, books.byFingerprint("print-b"))
    }

    @Test
    fun `the same contents cannot be stored twice`() {
        runBlocking { books.insert(aBook("a")) }
        assertThrows(Exception::class.java) { runBlocking { books.insert(aBook("a")) } }
    }

    @Test
    fun `bookmarks come in reading order and can be deleted`() = runBlocking {
        val id = books.insert(aBook("a"))
        val late = books.insert(Bookmark(bookId = id, position = "2", percent = 0.9, label = "late", createdAt = 1))
        books.insert(Bookmark(bookId = id, position = "1", percent = 0.1, label = "early", createdAt = 2))
        assertEquals(listOf("early", "late"), books.bookmarks(id).first().map { it.label })
        books.deleteBookmark(late)
        assertEquals(listOf("early"), books.bookmarks(id).first().map { it.label })
    }
}
