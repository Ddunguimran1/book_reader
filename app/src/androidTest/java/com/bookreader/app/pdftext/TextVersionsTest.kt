package com.bookreader.app.pdftext

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.net.Uri
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bookreader.app.data.Book
import com.bookreader.app.data.BookFormat
import com.bookreader.app.data.aBook
import com.bookreader.app.importing.BookInspector
import com.bookreader.app.reader.EpubBook
import com.bookreader.app.reader.PdfBook
import com.bookreader.app.testApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class TextVersionsTest {
    private val scope = CoroutineScope(Dispatchers.IO + Job())
    private val texts = TextVersions(testApp, BookInspector(testApp), scope)

    private fun words(canvas: Canvas, scale: Float, vararg lines: String) {
        val paint = Paint().apply { color = Color.BLACK; textSize = 14 * scale; isAntiAlias = true }
        lines.forEachIndexed { i, line -> canvas.drawText(line, 40 * scale, (80 + i * 20) * scale, paint) }
    }

    private fun book(name: String, vararg pages: (Canvas) -> Unit): Book {
        val file = File(testApp.cacheDir, "$name.pdf")
        PdfDocument().run {
            pages.forEachIndexed { i, draw -> finishPage(startPage(PdfDocument.PageInfo.Builder(400, 600, i + 1).create()).also { draw(it.canvas) }) }
            file.outputStream().use(::writeTo)
            close()
        }
        return aBook(name).copy(format = BookFormat.PDF, uri = Uri.fromFile(file).toString(), fingerprint = name).also(texts::forget)
    }

    private fun make(book: Book) = runBlocking {
        texts.make(book)
        withTimeout(45_000) { texts.making.first { it == null || it.failed } }
    }

    private suspend fun EpubBook.words() = publication.readingOrder.map { link ->
        publication.get(link)!!.read().getOrNull()!!.toString(Charsets.UTF_8).substringAfter("<body>").replace(Regex("<[^>]*>"), "")
    }.joinToString(" ")

    @Test
    fun `printed scanned and drawn pages all come through`() = runBlocking {
        val book = book(
            "mixed",
            { words(it, 1f, "The first page has printed words", "that carry on to the") },
            { canvas ->
                val scan = Bitmap.createBitmap(1200, 1800, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
                words(canvas, 1f, "secnnd pa9e whlch vvas badly", "rcad by sorne 0ther prograrn")
                words(Canvas(scan), 3f, "second page, which was only", "a photograph of the words.")
                canvas.drawBitmap(scan, null, RectF(0f, 0f, 400f, 600f), null)
            },
            { it.drawCircle(200f, 300f, 120f, Paint().apply { color = Color.RED }) },
            { },
            { words(it, 1f, "The last page ends the book here.") },
        )
        assertEquals(null, make(book))
        val (open, position) = texts.asText(book, 1)!!
        val text = (open as EpubBook).words()
        assertTrue(text, text.contains("that carry on to the second page, which was only a photograph of the words."))
        assertTrue(text, text.contains("The last page ends the book here."))
        assertTrue("the drawing is kept as a picture", open.publication.readingOrder.isNotEmpty() && String(java.util.zip.ZipFile(File(testApp.filesDir, "text-2/mixed.epub")).use { zip -> zip.getInputStream(zip.getEntry("OPS/c0.xhtml")).readBytes() }).contains("2.jpg"))
        assertTrue("the second page can be found", open.resume(position, 0.0) != null && position.contains("p1"))
        open.close()

        val (pages, page) = texts.asPages(book, """{"href":"OPS/c0.xhtml","type":"application/xhtml+xml","locations":{"progression":0.999}}""")!!
        assertEquals("4", page)
        assertTrue(pages is PdfBook)
        pages.close()
    }

    @Test
    fun `a PDF without words says so and leaves nothing behind`() = runBlocking {
        val book = book("empty", { })
        assertTrue(make(book)!!.failed)
        assertFalse(texts.has(book))
        File(testApp.cacheDir, "broken.pdf").writeText("%PDF-1.4 not really")
        val broken = book.copy(uri = Uri.fromFile(File(testApp.cacheDir, "broken.pdf")).toString(), fingerprint = "broken")
        assertTrue(make(broken)!!.failed)
    }
}
