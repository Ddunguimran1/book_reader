package com.bookreader.app.importing

import android.net.Uri
import com.bookreader.app.epub
import com.bookreader.app.library.generatedCover
import com.bookreader.app.zipOf
import com.bookreader.app.data.BookFormat
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.bookreader.app.testApp
import java.io.File
import kotlin.random.Random

@RunWith(AndroidJUnit4::class)
class BookInspectorTest {
    private val app = testApp

    private fun inspect(name: String, bytes: ByteArray) = runBlocking {
        val file = File(app.cacheDir, "looking.part").apply { writeBytes(bytes) }
        BookInspector(app).inspect(Uri.fromFile(file), name)
    }

    @Test
    fun `reads title and author`() {
        assertEquals(Inspection.Ok("Moby-Dick", "Herman Melville", BookFormat.EPUB, null), inspect("a.epub", epub()))
    }

    @Test
    fun `a book with no title or author goes by its file name`() {
        assertEquals(Inspection.Ok("My old novel", null, BookFormat.EPUB, null), inspect("My old novel.epub", epub(title = null, author = null)))
        assertEquals(Inspection.Ok("Дневник", null, BookFormat.EPUB, null), inspect("Дневник.epub", epub(title = "  ", author = null)))
    }

    @Test
    fun `damaged and foreign files are told apart`() {
        assertEquals(Inspection.Skip(SkipReason.DAMAGED), inspect("a.epub", Random(1).nextBytes(5000)))
        assertEquals(Inspection.Skip(SkipReason.DAMAGED), inspect("a.epub", epub().copyOf(900)))
        assertEquals(Inspection.Skip(SkipReason.DAMAGED), inspect("a.epub", ByteArray(0)))
        assertEquals(Inspection.Skip(SkipReason.UNSUPPORTED), inspect("a.docx", zipOf("word/document.xml" to "<w/>")))
        assertEquals(Inspection.Skip(SkipReason.UNSUPPORTED), inspect("a.txt", "Hello".toByteArray()))
    }

    @Test
    fun `a copy-protected book is refused`() {
        val locked = epub(
            extra = arrayOf(
                "META-INF/rights.xml" to """<rights xmlns="http://ns.adobe.com/adept"><licenseToken/></rights>""",
                "META-INF/encryption.xml" to """<encryption xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><EncryptedData xmlns="http://www.w3.org/2001/04/xmlenc#"><EncryptionMethod Algorithm="http://www.w3.org/2001/04/xmlenc#aes128-cbc"/><KeyInfo xmlns="http://www.w3.org/2000/09/xmldsig#"><resource xmlns="http://ns.adobe.com/adept">urn:uuid:1</resource></KeyInfo><CipherData><CipherReference URI="OPS/c0.xhtml"/></CipherData></EncryptedData></encryption>""",
            ),
        )
        assertEquals(Inspection.Skip(SkipReason.PROTECTED), inspect("a.epub", locked))
    }

    @Test
    fun `nothing written in a page may run`() {
        fun cleaned(page: String, charset: java.nio.charset.Charset = Charsets.UTF_8) = withoutScripts(page.toByteArray(charset)).toString(charset)
        for (head in listOf("<head>", "<HEAD class='x'>", "<h:head>")) {
            val page = cleaned("<html>$head<svg:script>bad()</svg:script></head><body>caf\u00e9</body></html>")
            assertTrue(page, page.contains("$head<meta http-equiv=\"Content-Security-Policy\""))
            assertFalse(page.contains("bad()"))
            assertTrue(page.contains("caf\u00e9"))
        }
        val joined = cleaned("<html><head></head><body><scr<script></script>ipt src='own.js'></script ><script>bad()</script x></body></html>")
        assertFalse(joined, joined.contains("<script") || joined.contains("bad()"))
        assertTrue(cleaned("<html><head></head><body>x</body></html>", Charsets.UTF_16).contains("Content-Security-Policy"))
        val picture = cleaned("""<svg/onload="bad()" width="5"><script>bad()</script><text>on = fine</text></svg>""")
        assertFalse(picture, picture.contains("bad()"))
        assertTrue(picture.contains("on = fine") && picture.contains("width=\"5\""))
    }

    @Test
    fun `a pdf with pages is read and a broken one refused`() {
        val pdf = java.io.ByteArrayOutputStream().also { out ->
            android.graphics.pdf.PdfDocument().run {
                finishPage(startPage(android.graphics.pdf.PdfDocument.PageInfo.Builder(300, 14400, 1).create()))
                writeTo(out)
                close()
            }
        }.toByteArray()
        assertEquals("Plan", (inspect("Plan.pdf", pdf) as Inspection.Ok).title)
        assertEquals(Inspection.Skip(SkipReason.DAMAGED), inspect("a.pdf", "%PDF-1.4 nothing".toByteArray()))
    }

    @Test
    fun `covers can be drawn for any title`() {
        listOf("" to null, "word ".repeat(60) to "A", "ألف ليلة وليلة" to "مجهول").forEach { (title, author) ->
            val cover = generatedCover(app, title, author)
            assertEquals(400 to 600, cover.width to cover.height)
        }
    }
}
