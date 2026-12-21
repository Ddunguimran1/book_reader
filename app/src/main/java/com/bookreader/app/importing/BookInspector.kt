package com.bookreader.app.importing

import com.bookreader.app.library.tidyName
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.net.Uri
import android.util.Size
import com.bookreader.app.data.BookFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.readium.r2.shared.publication.Publication
import org.readium.r2.shared.publication.services.coverFitting
import org.readium.r2.shared.publication.services.isRestricted
import org.readium.r2.shared.util.ThrowableError
import org.readium.r2.shared.util.Try
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.format.FormatHints
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.http.HttpClient
import org.readium.r2.shared.util.http.HttpError
import org.readium.r2.shared.util.http.HttpRequest
import org.readium.r2.shared.util.http.HttpStreamResponse
import org.readium.r2.shared.util.http.HttpTry
import org.readium.r2.shared.util.mediatype.MediaType
import org.readium.r2.shared.util.resource.TransformingContainer
import org.readium.r2.shared.util.resource.map
import org.readium.r2.shared.util.toAbsoluteUrl
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.IOException

enum class SkipReason { DAMAGED, PROTECTED, PASSWORD, UNSUPPORTED, DUPLICATE, NO_SPACE, UNREADABLE }

sealed interface Inspection {
    data class Ok(val title: String, val author: String?, val format: BookFormat, val cover: Bitmap?, val subjects: String? = null) : Inspection
    data class Skip(val reason: SkipReason) : Inspection
}

/** Books never go online: anything that asks is refused. */
private object Offline : HttpClient {
    override suspend fun stream(request: HttpRequest): HttpTry<HttpStreamResponse> =
        Try.failure(HttpError.Unreachable(ThrowableError(IOException("Offline"))))
}

private val PAGES = setOf("xhtml", "html", "htm", "xht", "xml", "svg")
private val HEAD = Regex("<(?:\\w+:)?head\\b[^>]*(?<!/)>", RegexOption.IGNORE_CASE)
private val SCRIPT = Regex("<((?:\\w+:)?script)\\b[^>]*?(?:/>|>.*?</\\1\\b[^>]*>)", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val HANDLER = Regex("""([\s/"'])on\w+\s*=\s*("[^"]*"|'[^']*')""", RegexOption.IGNORE_CASE)

/**
 * No script written in a page may run, only script files; the book's own are handed over empty.
 * The rule cannot name the reading engine's address, because browsers refuse one with an underscore.
 */
private const val RULE = """<meta http-equiv="Content-Security-Policy" content="script-src https:; object-src 'none'; frame-src 'none'"/>"""

/** A book is for reading: whatever it wants to run is switched off before the page is shown. */
internal fun withoutScripts(bytes: ByteArray): ByteArray {
    val wide = bytes.size > 1 && (bytes[0].toInt() and 0xFF to (bytes[1].toInt() and 0xFF)) in setOf(0xFE to 0xFF, 0xFF to 0xFE)
    // Otherwise one byte per letter, so every other character in the page passes through unchanged.
    val charset = if (wide) Charsets.UTF_16 else Charsets.ISO_8859_1
    var page = bytes.toString(charset)
    // Again until nothing is left, because taking one out can join the halves of another.
    while (page.contains("script", ignoreCase = true)) page = page.replace(SCRIPT, "").also { if (it == page) break }
    val head = HEAD.find(page)
    // A picture used as a page has no head to carry the rule, so its handlers are cut out instead.
    page = if (head != null) page.replaceRange(head.range.last + 1, head.range.last + 1, RULE) else page.replace(HANDLER, "$1")
    return page.toByteArray(charset)
}

private const val COVER_WIDTH = 400
private const val COVER_HEIGHT = 600

class BookInspector(private val context: Context) {
    private val assets = AssetRetriever(context.contentResolver, Offline)
    private val opener = PublicationOpener(DefaultPublicationParser(context, Offline, assets, pdfFactory = null))

    suspend fun inspect(uri: Uri, fileName: String): Inspection = withContext(Dispatchers.IO) {
        val extension = fileName.substringAfterLast('.', "").lowercase()
        val name = fileName.substringBeforeLast('.').ifBlank { fileName }
        val unreadable = Inspection.Skip(if (extension == "epub" || extension == "pdf") SkipReason.DAMAGED else SkipReason.UNSUPPORTED)
        val start = context.contentResolver.openInputStream(uri)?.use { input ->
            val head = ByteArray(1024)
            var read = 0
            while (read < head.size) read += input.read(head, read, head.size - read).also { if (it < 0) return@use head.copyOf(read) }
            head
        }?.toString(Charsets.ISO_8859_1) ?: throw IOException("No content")
        when {
            "%PDF-" in start -> pdf(uri, name)
            start.startsWith("PK") -> epub(uri, name) ?: unreadable
            else -> unreadable
        }
    }

    /** Opens an EPUB for reading. Null when it is not one, or cannot be read. */
    suspend fun open(uri: Uri): Publication? = withContext(Dispatchers.IO) {
        val url = uri.toAbsoluteUrl() ?: return@withContext null
        val asset = assets.retrieve(url, FormatHints(mediaType = MediaType.EPUB)).getOrElse { return@withContext null }
        val publication = opener.open(asset, allowUserInteraction = false, onCreatePublication = {
            val files = manifest.readingOrder + manifest.resources
            val pages = files.filter { it.mediaType?.isHtml == true }.mapTo(HashSet()) { it.url().toString() }
            val scripts = files.filter { it.mediaType?.subtype?.contains("script") == true }.mapTo(HashSet()) { it.url().toString() }
            container = TransformingContainer(container) { url, file ->
                val kind = url.extension?.value?.lowercase()
                when {
                    url.toString() in scripts || kind == "js" || kind == "mjs" -> file.map { Try.success(ByteArray(0)) }
                    url.toString() in pages || kind in PAGES -> file.map { Try.success(withoutScripts(it)) }
                    else -> file
                }
            }
        }).getOrElse { asset.close(); return@withContext null }
        publication.takeIf { it.conformsTo(Publication.Profile.EPUB) && it.readingOrder.isNotEmpty() } ?: run { publication.close(); null }
    }

    private suspend fun epub(uri: Uri, name: String): Inspection? {
        val publication = open(uri) ?: return null
        return try {
            if (publication.isRestricted) return Inspection.Skip(SkipReason.PROTECTED)
            Inspection.Ok(
                title = publication.metadata.title?.trim()?.ifBlank { null } ?: tidyName(name).title,
                author = publication.metadata.authors.map { it.name.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(", ").ifEmpty { null },
                format = BookFormat.EPUB,
                cover = publication.coverFitting(Size(COVER_WIDTH, COVER_HEIGHT)),
                subjects = publication.metadata.subjects.map { it.name.trim() }.filter { it.isNotEmpty() }.distinct().joinToString("; ").take(500).ifEmpty { null },
            )
        } finally {
            publication.close()
        }
    }

    private fun pdf(uri: Uri, name: String): Inspection {
        val file = context.contentResolver.openFileDescriptor(uri, "r") ?: throw IOException("No content")
        val renderer = try {
            PdfRenderer(file)
        } catch (_: SecurityException) {
            file.close()
            return Inspection.Skip(SkipReason.PASSWORD)
        } catch (_: IOException) {
            file.close()
            return Inspection.Skip(SkipReason.DAMAGED)
        }
        return renderer.use {
            if (it.pageCount == 0) return Inspection.Skip(SkipReason.DAMAGED)
            val first = try { it.openPage(0) } catch (_: IllegalStateException) { return Inspection.Skip(SkipReason.DAMAGED) }
            val cover = first.use { page ->
                val scale = minOf(COVER_WIDTH / page.width.toFloat(), COVER_HEIGHT / page.height.toFloat())
                Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    .also { bitmap ->
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
            }
            tidyName(name).let { Inspection.Ok(it.title, it.author, BookFormat.PDF, cover) }
        }
    }
}
