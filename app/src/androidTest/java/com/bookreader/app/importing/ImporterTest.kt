package com.bookreader.app.importing

import android.net.Uri
import com.bookreader.app.data.Book
import com.bookreader.app.data.BookFormat
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bookreader.app.freshDatabase
import com.bookreader.app.testApp
import java.io.File

@RunWith(AndroidJUnit4::class)
class ImporterTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val app = testApp
    private val db = freshDatabase()
    private val books = db.books()
    private val store = File(app.filesDir, "books")
    private val shelf by lazy { temporary.newFolder("shelf") }
    private val folder get() = Uri.fromFile(shelf).toString()
    private var reachable = true
    private var inspected = 0

    private val importer = Importer(
        app, books,
        inspector = { uri, name ->
            inspected++
            if (File(uri.path!!).readText().startsWith("bad")) Inspection.Skip(SkipReason.DAMAGED) else Inspection.Ok(name.substringBefore('.'), null, BookFormat.EPUB, null)
        },
        source = {
            if (!reachable) null else shelf.walkTopDown().filter { it.isFile }.map { FolderFile(Uri.fromFile(it).toString(), it.name, it.length(), it.lastModified()) }.toList()
        },
        folders = { listOf(folder) },
    )

    @After
    fun close() = db.close()

    private fun file(name: String, text: String, where: File = temporary.root) = File(where, name).apply { writeText(text) }
    private fun add(vararg files: File) = runBlocking { importer.addFiles(files.map(Uri::fromFile)) }
    private fun check() = runBlocking { importer.checkFolders() }
    private fun library(): List<Book> = runBlocking { books.all().first().sortedBy { it.title } }
    private fun titles() = library().map { it.title }
    private fun outcomes() = importer.items.value.map { it.reason ?: it.state }
    private fun reading(book: Book) = runBlocking { books.savePosition(book.id, "page 9", 0.5, 5) }

    @Test
    fun `the same contents twice give one book`() {
        add(file("a.epub", "one"), file("b.epub", "one"))
        assertEquals(listOf("a"), titles())
        assertEquals(listOf(ImportState.DONE, SkipReason.DUPLICATE), outcomes())
    }

    @Test
    fun `one damaged file does not stop the others`() {
        add(file("a.epub", "one"), file("b.epub", "bad"), File(temporary.root, "nowhere.epub"), file("c.epub", "two"))
        assertEquals(listOf("a", "c"), titles())
        assertEquals(listOf(ImportState.DONE, SkipReason.DAMAGED, SkipReason.UNREADABLE, ImportState.DONE), outcomes())
        assertEquals("only the two good copies are kept", 2, store.listFiles()!!.size)
    }

    @Test
    fun `new folder files are added and known ones are not read again`() {
        file("a.epub", "one", shelf)
        file("broken.epub", "bad", shelf)
        check()
        assertEquals(listOf("a"), titles())
        assertEquals(2, inspected)
        file("b.epub", "two", shelf)
        check()
        assertEquals(listOf("a", "b"), titles())
        assertEquals(3, inspected)
        assertEquals(1, importer.items.value.size)
    }

    @Test
    fun `a lost folder book keeps its place and can come back`() {
        val a = file("a.epub", "one", shelf)
        check()
        reading(library().single())
        val when_ = a.lastModified()
        a.delete()
        check()
        assertTrue(library().single().missing)
        file("a.epub", "one", shelf).setLastModified(when_)
        check()
        library().single().let { assertFalse(it.missing); assertEquals("page 9", it.position) }
    }

    @Test
    fun `a renamed file is still the same book`() {
        val a = file("a.epub", "one", shelf)
        check()
        reading(library().single())
        a.renameTo(File(shelf.resolve("new").apply { mkdir() }, "z.epub"))
        check()
        library().single().let {
            assertEquals("page 9", it.position)
            assertTrue(it.uri.endsWith("z.epub"))
            assertFalse(it.missing)
        }
    }

    @Test
    fun `a spare copy takes over when the first one goes`() {
        val a = file("a.epub", "one", shelf)
        check()
        file("copy.epub", "one", shelf)
        check()
        assertEquals(listOf(SkipReason.DUPLICATE), outcomes())
        a.delete()
        check()
        library().single().let { assertFalse(it.missing); assertTrue(it.uri.endsWith("copy.epub")) }
    }

    @Test
    fun `a new version saved over the old one keeps its place`() {
        val a = file("a.epub", "one", shelf)
        check()
        reading(library().single())
        a.writeText("one, corrected")
        check()
        library().single().let { assertEquals("page 9", it.position); assertFalse(it.missing); assertEquals(a.length(), it.size) }
    }

    @Test
    fun `losing the folder loses no book`() {
        file("a.epub", "one", shelf)
        file("b.epub", "two", shelf)
        check()
        library().forEach(::reading)
        reachable = false
        check()
        assertEquals(listOf(true, true), library().map { it.missing })
        reachable = true
        check()
        assertEquals(listOf(false to "page 9", false to "page 9"), library().map { it.missing to it.position })
    }

    @Test
    fun `a removed folder book stays away until it is picked by hand`() {
        val a = file("a.epub", "one", shelf)
        check()
        reading(library().single())
        runBlocking { importer.remove(library().single()) }
        check()
        assertEquals(emptyList<String>(), titles())
        assertTrue("the reader's own file is never touched", a.exists())
        a.renameTo(File(shelf, "b.epub"))
        check()
        assertEquals(emptyList<String>(), titles())
        add(File(shelf, "b.epub"))
        assertEquals("page 9", library().single().position)
    }

    @Test
    fun `removing deletes our own copy only`() {
        val original = file("a.epub", "one")
        add(original)
        assertEquals(1, store.listFiles()!!.size)
        runBlocking { importer.remove(library().single()) }
        assertEquals(0, store.listFiles()!!.size)
        assertTrue(original.exists())
        add(original)
        assertEquals(listOf("a"), titles())
    }

    @Test
    fun `an interrupted copy never becomes a book and is cleared away`() {
        add(file("a.epub", "one"))
        File(store, "incoming.part").writeText("half")
        File(store, "orphan.book").writeText("copied but never recorded")
        runBlocking { importer.cleanUp() }
        assertEquals(listOf("a"), titles())
        assertEquals(listOf(File(Uri.parse(library().single().uri).path!!)), store.listFiles()!!.toList())
    }

    @Test
    fun `the quiet check adds books but keeps the results on screen`() {
        add(file("a.epub", "one"), file("b.epub", "bad"))
        val shown = importer.items.value
        file("c.epub", "three", shelf)
        runBlocking { importer.checkFolders(show = false) }
        assertEquals(listOf("a", "c"), titles())
        assertEquals(shown, importer.items.value)
    }

    @Test
    fun `finding a lost book accepts only the same book`() {
        val a = file("a.epub", "one", shelf)
        check()
        reading(library().single())
        a.delete()
        check()
        val lost = library().single()
        assertFalse(runBlocking { importer.relink(lost, Uri.fromFile(file("other.epub", "two"))) })
        assertEquals(lost, library().single())
        assertTrue(runBlocking { importer.relink(lost, Uri.fromFile(file("found.epub", "one"))) })
        library().single().let { assertFalse(it.missing); assertTrue(it.ownCopy); assertEquals("page 9", it.position) }
    }

    @Test
    fun `a book handed over by another app is added once and then simply opened`() = runBlocking {
        val file = File(testApp.cacheDir, "handed.epub").apply { writeText("handed over") }
        val first = importer.bring(Uri.fromFile(file)) as Brought.Here
        assertEquals("handed", books.byId(first.book)!!.title)
        assertEquals("the same book again", first, importer.bring(Uri.fromFile(file)))
        importer.remove(books.byId(first.book)!!)
        assertEquals("a removed one comes back with its place", first, importer.bring(Uri.fromFile(file)))
        assertEquals(false, books.byId(first.book)!!.removed)
        file.writeText("bad book")
        assertEquals(true, importer.bring(Uri.fromFile(file)) is Brought.Not)
        assertEquals(Brought.Not(SkipReason.UNREADABLE), importer.bring(Uri.parse("content://nowhere/1")))
    }

    @Test
    fun `only files Android hands over are accepted`() {
        val inside = android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse("file:///data/data/com.bookreader.app/databases/books.db"))
        assertEquals(null, bookIn(inside))
        assertEquals(null, bookIn(android.content.Intent()))
        val shared = android.content.Intent(android.content.Intent.ACTION_SEND).putExtra(android.content.Intent.EXTRA_STREAM, Uri.parse("content://a/b"))
        assertEquals(Uri.parse("content://a/b"), bookIn(shared))
    }
}
