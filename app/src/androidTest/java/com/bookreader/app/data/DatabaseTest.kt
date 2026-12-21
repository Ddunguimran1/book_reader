package com.bookreader.app.data

import kotlinx.coroutines.launch
import com.bookreader.app.freshDatabase
import com.bookreader.app.testApp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4

fun aBook(name: String, addedAt: Long = 1, openedAt: Long? = null, removed: Boolean = false, uri: String = "file:///$name", ownCopy: Boolean = true) = Book(
    title = name, author = "Someone", format = BookFormat.EPUB, uri = uri, ownCopy = ownCopy,
    fingerprint = "print-$name", size = 10, addedAt = addedAt, openedAt = openedAt, removed = removed,
)

@RunWith(AndroidJUnit4::class)
class DatabaseTest {
    private val db = freshDatabase()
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

    @Test
    fun `a library from the first version opens with every place in it`() {
        testApp.deleteDatabase("old.db")
        val old = listOf(
            """CREATE TABLE IF NOT EXISTS `Book` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `title` TEXT NOT NULL, `author` TEXT, `format` TEXT NOT NULL, `uri` TEXT NOT NULL, `ownCopy` INTEGER NOT NULL, `fingerprint` TEXT NOT NULL, `size` INTEGER NOT NULL, `modified` INTEGER NOT NULL, `coverPath` TEXT, `addedAt` INTEGER NOT NULL, `openedAt` INTEGER, `position` TEXT, `percent` REAL NOT NULL, `look` TEXT, `removed` INTEGER NOT NULL, `missing` INTEGER NOT NULL)""",
            """CREATE UNIQUE INDEX IF NOT EXISTS `index_Book_fingerprint` ON `Book` (`fingerprint`)""",
            """CREATE TABLE IF NOT EXISTS `Bookmark` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `bookId` INTEGER NOT NULL, `position` TEXT NOT NULL, `percent` REAL NOT NULL, `label` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, FOREIGN KEY(`bookId`) REFERENCES `Book`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )""",
            """CREATE INDEX IF NOT EXISTS `index_Bookmark_bookId` ON `Bookmark` (`bookId`)""",
            """CREATE TABLE IF NOT EXISTS `PassedOver` (`uri` TEXT NOT NULL, `size` INTEGER NOT NULL, `modified` INTEGER NOT NULL, PRIMARY KEY(`uri`))""",
            """CREATE TABLE IF NOT EXISTS room_master_table (id INTEGER PRIMARY KEY,identity_hash TEXT)""",
            """INSERT OR REPLACE INTO room_master_table (id,identity_hash) VALUES(42, 'e732dbd61e6bea9f1d6137450a463ece')""",
            "INSERT INTO Book VALUES (7,'Emma','Jane Austen','EPUB','file:///e',1,'print-e',10,0,NULL,1,5,'page 9',0.5,NULL,0,0)",
            "INSERT INTO Bookmark VALUES (3,7,'page 2',0.1,'early',1)",
        )
        testApp.openOrCreateDatabase("old.db", 0, null).use { db -> old.forEach(db::execSQL); db.version = 1 }
        val opened = BookDatabase.open(testApp, "old.db")
        runBlocking {
            opened.books().byId(7)!!.let { assertEquals("page 9", it.position); assertEquals(0.5, it.percent, 0.0); assertEquals(null, it.finishedAt); assertEquals(null, it.genre) }
            opened.books().saveGenre(7, "FICTION")
            opened.books().saveName(7, "New name", null)
            opened.books().byId(7)!!.let { assertEquals("FICTION", it.genre); assertEquals("New name", it.title); assertEquals("page 9", it.position) }
            assertEquals("early", opened.books().bookmarks(7).first().single().label)
            opened.books().insert(aNote(7))
            opened.books().addTime(7, 100, 30)
            opened.books().addTime(7, 100, 12)
            assertEquals(42, opened.books().days().first().single().millis)
        }
        opened.close()
    }

    private fun aNote(book: Long, created: Long = 5, text: String = "mine") = Note(bookId = book, position = "p", percent = 0.2, place = "Chapter 1", quote = "words", text = text, createdAt = created)

    @Test
    fun `a backup comes back on another phone and never undoes newer work`() = runBlocking {
        val id = books.insert(aBook("a", openedAt = 50).copy(position = "old", percent = 0.2))
        books.insert(Bookmark(bookId = id, position = "2", percent = 0.9, label = "late", createdAt = 1))
        books.insert(aNote(id))
        books.addTime(id, 100, 1000)
        val file = java.io.File(testApp.cacheDir, "backup.json")
        val job = kotlinx.coroutines.Job()
        val store = androidx.datastore.preferences.core.PreferenceDataStoreFactory.create(scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO + job)) { java.io.File(testApp.cacheDir, "b${System.nanoTime()}.preferences_pb") }
        val backups = Backups(testApp, books, Settings(store))
        assertEquals(true, backups.save(android.net.Uri.fromFile(file)))

        // Restoring over the same library adds nothing twice and keeps the newer place.
        books.savePosition(id, "newer", 0.6, 90)
        assertEquals(true, backups.restore(android.net.Uri.fromFile(file)))
        assertEquals("newer", books.byId(id)!!.position)
        assertEquals(listOf(1, 1, 1), listOf(books.bookmarks(id).first().size, books.notes().first().size, books.days().first().size))

        val phone = BookDatabase.open(testApp, "other.db".also { testApp.deleteDatabase(it) })
        phone.books().restore(Backup.fromJson(file.readText())!!)
        val there = phone.books().everything().single()
        assertEquals("old", there.position)
        assertEquals("its file is not here yet", true, there.missing)
        assertEquals("mine", phone.books().notes(there.id).first().single().text)
        phone.close()
        file.writeText("{not a backup")
        assertEquals(false, backups.restore(android.net.Uri.fromFile(file)))
        job.cancel()
        Unit
    }

    /** Room 3.0.2 could hold a lock for good when windows opened while something was being saved, and nothing was stored after that. */
    @Test
    fun `saving survives windows opening and closing at the same moment`() = runBlocking {
        val id = books.insert(aBook("a"))
        kotlinx.coroutines.withTimeout(40_000) {
            repeat(150) { round ->
                val windows = List(6) { i ->
                    launch(kotlinx.coroutines.Dispatchers.Default) {
                        when (i % 3) { 0 -> books.notes(id).first(); 1 -> books.days().first(); else -> books.bookmarks(id).first() }
                    }
                }
                val saves = List(4) { launch(kotlinx.coroutines.Dispatchers.IO) { books.addTime(id, 1, 1) } }
                (windows + saves).forEach { it.join() }
                assertEquals((round + 1) * 4L, books.days().first().single().millis)
            }
        }
    }
}
