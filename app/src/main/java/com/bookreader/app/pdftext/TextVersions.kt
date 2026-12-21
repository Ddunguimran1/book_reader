package com.bookreader.app.pdftext

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.util.Log
import androidx.core.graphics.get
import androidx.core.net.toUri
import com.bookreader.app.data.Book
import com.bookreader.app.data.BookFormat
import com.bookreader.app.importing.BookInspector
import com.bookreader.app.reader.EpubBook
import com.bookreader.app.reader.OpenBook
import com.bookreader.app.reader.PdfBook
import com.bookreader.app.reader.parseLocator
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import com.tom_roush.pdfbox.contentstream.operator.Operator
import com.tom_roush.pdfbox.cos.COSBase
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.io.MemoryUsageSetting
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

/** Raise it when books should be made again because the way of reading them got better. */
private const val WAY = 2
private const val FEW_LETTERS = 20
private const val SCAN_WIDTH = 1600
private const val PICTURE_WIDTH = 1000

/** Work on one book. [failed] once it has given up. */
data class Making(val fingerprint: String, val done: Int, val total: Int, val failed: Boolean = false)

/** The same book as flowing text. Made once from the PDF, kept as an EPUB, and opened like any other. */
class TextVersions(private val context: Context, private val inspector: BookInspector, private val scope: CoroutineScope) {
    private val store = File(context.filesDir, "text-$WAY")
    private val work = MutableStateFlow<Making?>(null)
    val making = work.asStateFlow()
    private var job: Job? = null

    private fun fileOf(book: Book) = File(store, "${book.fingerprint}.epub")
    fun has(book: Book) = fileOf(book).exists()

    suspend fun open(book: Book): EpubBook? = withContext(Dispatchers.IO) { if (has(book)) inspector.open(Uri.fromFile(fileOf(book)))?.let { EpubBook.of(it) } else null }

    /** The text version, and the position in it where [page] begins. */
    suspend fun asText(book: Book, page: Int): Pair<OpenBook, String>? = withContext(Dispatchers.IO) {
        val text = open(book) ?: return@withContext null
        val part = ZipFile(fileOf(book)).use { zip ->
            // A blank page has no mark of its own, so the one before it will do.
            val marks = zip.entries().asSequence().filter { it.name.endsWith(".xhtml") && it.name.startsWith("OPS/c") }
                .flatMap { entry -> MARKS.findAll(zip.getInputStream(entry).bufferedReader().readText()).map { it.groupValues[1].toInt() to entry.name } }
            marks.filter { it.first <= page }.maxByOrNull { it.first }
        }
        val at = part?.let { (mark, name) ->
            JSONObject().put("href", name).put("type", "application/xhtml+xml").put("locations", JSONObject().put("fragments", org.json.JSONArray().put(anchor(mark)))).toString()
        }
        text to at.orEmpty()
    }

    /** The PDF itself, and the page the words at [position] were printed on. */
    suspend fun asPages(book: Book, position: String?): Pair<OpenBook, String>? = withContext(Dispatchers.IO) {
        val pages = context.contentResolver.openFileDescriptor(book.uri.toUri(), "r")?.let(::PdfBook) ?: return@withContext null
        val at = parseLocator(position)
        val page = at?.let {
            runCatching {
                ZipFile(fileOf(book)).use { zip -> zip.getInputStream(zip.getEntry(at.href.toString())).bufferedReader().readText() }
            }.getOrNull()?.let { html ->
                // A little ahead, because a screen seldom begins exactly where the page did.
                val here = (at.locations.progression ?: 0.0) + 0.002
                EpubBook.anchors(html).entries.lastOrNull { it.value <= here }?.key?.removePrefix("p")
            }
        }
        pages to page.orEmpty()
    }

    fun make(book: Book) {
        if (job?.isActive == true && work.value?.fingerprint == book.fingerprint) return
        job?.cancel()
        work.value = Making(book.fingerprint, 0, 0)
        job = scope.launch(Dispatchers.IO) {
            try {
                build(book)
                work.value = null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("BookReader", "No text version", e)
                work.value = Making(book.fingerprint, 0, 0, failed = true)
            } catch (e: OutOfMemoryError) {
                Log.w("BookReader", "No text version", e)
                work.value = Making(book.fingerprint, 0, 0, failed = true)
            }
        }
    }

    fun stop() { job?.cancel(); work.value = null }

    fun forget(book: Book) { listOf("epub", "pages").forEach { File(store, "${book.fingerprint}.$it").delete() } }

    private suspend fun build(book: Book) = withContext(Dispatchers.IO) {
        if (book.format != BookFormat.PDF) throw IOException("Not a PDF")
        store.mkdirs()
        context.filesDir.listFiles { file -> file.name.startsWith("text") && file != store }?.forEach { it.deleteRecursively() }
        PDFBoxResourceLoader.init(context)
        val copy = File.createTempFile("pdf", null, context.cacheDir)
        val pictures = File(context.cacheDir, "pictures-${book.fingerprint}").apply { mkdirs() }
        val pages = context.contentResolver.openFileDescriptor(book.uri.toUri(), "r")?.let(::PdfBook) ?: throw IOException("No file")
        val reader by lazy { TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS) }
        var scanned = false
        try {
            context.contentResolver.openInputStream(book.uri.toUri())!!.use { from -> copy.outputStream().use { from.copyTo(it) } }
            // Android can stop the app half way through a long scan; what was read so far is kept and carried on from.
            val kept = File(store, "${book.fingerprint}.pages")
            val found = kept.takeIf { it.exists() }?.readLines().orEmpty().mapNotNull { runCatching { Json.decodeFromString<PageText>(it) }.getOrNull() }.toMutableList()
            val outline = PDDocument.load(copy, MemoryUsageSetting.setupTempFileOnly().setTempDir(context.cacheDir)).use { document ->
                val words = Words()
                kept.bufferedWriter().use { out ->
                    found.forEach { out.appendLine(Json.encodeToString(it)) }
                    for (number in found.size until pages.pageCount) {
                        ensureActive()
                        work.value = Making(book.fingerprint, number, pages.pageCount)
                        val typed = runCatching { words.on(document, number) }.getOrDefault(emptyList())
                        var lines = typed
                        // Behind a photograph of a page there is often text some other program read badly. The photograph is what to trust.
                        val isScan = typed.letters() < FEW_LETTERS || words.pictured > 0.8f
                        if (isScan) pages.draw(number, SCAN_WIDTH, 1f)?.let { image ->
                            if (!image.isBlank()) { scanned = true; lines = Tasks.await(reader.process(InputImage.fromBitmap(image, 0))).toLines((pages.size(number)?.width ?: image.width) / image.width.toFloat()) }
                            if (lines.letters() < FEW_LETTERS) lines = typed
                            image.recycle()
                        }
                        val page = PageText(lines, isScan, isScan && (number == 0 || lines.letters() < FEW_LETTERS))
                        found += page
                        out.appendLine(Json.encodeToString(page))
                        out.flush()
                    }
                }
                outlineOf(document)
            }
            // The first page is the cover: a picture says more than the words scattered over it.
            if (found.all { it.lines.isEmpty() }) throw IOException("No words in it")
            val shown = found.mapIndexed { number, page ->
                if (!page.picture) return@mapIndexed page
                val image = pages.draw(number, PICTURE_WIDTH, 1f)
                val blank = image == null || image.isBlank()
                if (!blank) File(pictures, "$number.jpg").outputStream().use { image!!.compress(Bitmap.CompressFormat.JPEG, 80, it) }
                image?.recycle()
                if (blank) page.copy(lines = emptyList(), picture = false) else page
            }
            val part = File(store, "${book.fingerprint}.part")
            writeEpub(part, book, flow(shown, outline), pictures.listFiles().orEmpty().sortedBy { it.name })
            if (!part.renameTo(fileOf(book))) throw IOException("Could not keep the text")
            kept.delete()
        } finally {
            pages.close()
            copy.delete()
            pictures.deleteRecursively()
            if (scanned) reader.close()
        }
    }

    private companion object { val MARKS = Regex("""<a id="p(\d+)">""") }
}

private fun List<Line>.letters() = sumOf { line -> line.text.count(Char::isLetterOrDigit) }

/** [scale] turns the picture's dots into the page's own units, so scanned and printed pages of one book match. */
private fun com.google.mlkit.vision.text.Text.toLines(scale: Float) = textBlocks.flatMap { it.lines }.mapNotNull { line ->
    line.boundingBox?.let { Line(line.text, it.left * scale, it.bottom * scale, it.right * scale, it.height() * 0.8f * scale) }
}

/** Looks at a grid of points, which is enough to tell an empty page from a printed one. */
private fun Bitmap.isBlank(): Boolean {
    val first = this[width / 2, height / 2]
    for (x in 0 until 60) for (y in 0 until 90) {
        val here = this[x * width / 60, y * height / 90]
        if (kotlin.math.abs(Color.green(here) - Color.green(first)) > 24 || kotlin.math.abs(Color.red(here) - Color.red(first)) > 24) return false
    }
    return true
}

/** Gathers the lines of one page with where and how large they were printed. */
private class Words : PDFTextStripper() {
    private val lines = mutableListOf<Line>()
    private val text = StringBuilder()
    private val letters = mutableListOf<TextPosition>()

    /** How much of the page pictures cover, from 0 to 1. */
    var pictured = 0f
        private set

    fun on(document: PDDocument, page: Int): List<Line> {
        lines.clear()
        pictured = 0f
        startPage = page + 1
        endPage = page + 1
        getText(document)
        finish()
        return lines.toList()
    }

    override fun processOperator(operator: Operator, operands: MutableList<COSBase>) {
        val name = operands.firstOrNull() as? COSName
        if (operator.name == "Do" && name != null && resources?.isImageXObject(name) == true) {
            val size = graphicsState.currentTransformationMatrix
            pictured += size.scalingFactorX * size.scalingFactorY / (currentPage.cropBox.width * currentPage.cropBox.height)
        }
        super.processOperator(operator, operands)
    }

    override fun writeString(words: String, positions: MutableList<TextPosition>) { text.append(words); letters += positions }
    override fun writeWordSeparator() { text.append(' ') }
    override fun writeLineSeparator() = finish()

    private fun finish() {
        val words = text.toString().trim()
        val shown = letters.filter { it.unicode?.isNotBlank() == true }
        // Sideways writing, such as a library stamp in the margin, is not part of the text.
        if (words.isNotEmpty() && shown.isNotEmpty() && shown[0].dir == 0f) {
            lines += Line(words, shown.minOf { it.xDirAdj }, shown[0].yDirAdj, shown.maxOf { it.xDirAdj + it.widthDirAdj }, shown.map { it.fontSizeInPt }.sorted()[shown.size / 2])
        }
        text.clear()
        letters.clear()
    }
}

/** The PDF's own list of chapters, two levels deep, with the page each begins on. */
private fun outlineOf(document: PDDocument): List<Pair<String, Int>> = runCatching {
    val top = document.documentCatalog.documentOutline?.children()?.take(500) ?: return@runCatching emptyList()
    top.flatMap { item -> listOf(item) + item.children().take(100) }.mapNotNull { item ->
        val page = runCatching { item.findDestinationPage(document) }.getOrNull() ?: return@mapNotNull null
        document.pages.indexOf(page).takeIf { it >= 0 }?.let { item.title.orEmpty() to it }
    }
}.getOrDefault(emptyList())

internal fun writeEpub(to: File, book: Book, sections: List<Section>, pictures: List<File>) = ZipOutputStream(to.outputStream().buffered()).use { zip ->
    fun put(name: String, bytes: ByteArray) { zip.putNextEntry(ZipEntry(name)); zip.write(bytes); zip.closeEntry() }
    fun page(title: String, body: String) =
        """<?xml version="1.0" encoding="UTF-8"?><html xmlns="http://www.w3.org/1999/xhtml" xmlns:epub="http://www.idpf.org/2007/ops"><head><title>${escape(title)}</title><style>p{margin:0;text-indent:1.4em}h2{margin:1.6em 0 .8em}h2+p,p.page{text-indent:0}blockquote{margin:1em 0 1em 1.4em;font-style:italic;font-size:.9em}blockquote p{text-indent:0}p.page{text-align:center}img{max-width:100%}</style></head><body>$body</body></html>""".toByteArray()
    val kind = "application/epub+zip".toByteArray()
    zip.putNextEntry(ZipEntry("mimetype").apply { method = ZipEntry.STORED; size = kind.size.toLong(); crc = CRC32().apply { update(kind) }.value })
    zip.write(kind)
    zip.closeEntry()
    put("META-INF/container.xml", """<?xml version="1.0"?><container version="1.0" xmlns="urn:oasis:names:tc:opendocument:xmlns:container"><rootfiles><rootfile full-path="OPS/book.opf" media-type="application/oebps-package+xml"/></rootfiles></container>""".toByteArray())
    sections.forEachIndexed { i, section -> put("OPS/c$i.xhtml", page(section.title ?: book.title, section.html)) }
    pictures.forEach { put("OPS/${it.name}", it.readBytes()) }
    val chapters = sections.withIndex().filter { it.value.title != null }.ifEmpty { listOf(IndexedValue(0, Section(book.title, ""))) }
    put("OPS/nav.xhtml", page(book.title, """<nav epub:type="toc"><ol>${chapters.joinToString("") { (i, section) -> "<li><a href=\"c$i.xhtml\">${escape(section.title.orEmpty())}</a></li>" }}</ol></nav>"""))
    put(
        "OPS/book.opf",
        """<?xml version="1.0"?><package xmlns="http://www.idpf.org/2007/opf" version="3.0" unique-identifier="id"><metadata xmlns:dc="http://purl.org/dc/elements/1.1/"><dc:identifier id="id">${book.fingerprint}</dc:identifier><dc:language>en</dc:language><dc:title>${escape(book.title)}</dc:title>${book.author?.let { "<dc:creator>${escape(it)}</dc:creator>" }.orEmpty()}</metadata><manifest><item id="nav" href="nav.xhtml" media-type="application/xhtml+xml" properties="nav"/>${sections.indices.joinToString("") { """<item id="c$it" href="c$it.xhtml" media-type="application/xhtml+xml"/>""" }}${pictures.joinToString("") { """<item id="i${it.nameWithoutExtension}" href="${it.name}" media-type="image/jpeg"/>""" }}</manifest><spine>${sections.indices.joinToString("") { """<itemref idref="c$it"/>""" }}</spine></package>""".toByteArray(),
    )
}
