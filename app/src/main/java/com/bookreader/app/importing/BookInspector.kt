package com.bookreader.app.importing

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
import org.readium.r2.shared.util.Url
import org.readium.r2.shared.util.asset.AssetRetriever
import org.readium.r2.shared.util.format.FormatHints
import org.readium.r2.shared.util.getOrElse
import org.readium.r2.shared.util.http.HttpClient
import org.readium.r2.shared.util.http.HttpError
import org.readium.r2.shared.util.http.HttpRequest
import org.readium.r2.shared.util.http.HttpStreamResponse
import org.readium.r2.shared.util.http.HttpTry
import org.readium.r2.shared.util.mediatype.MediaType
import org.readium.r2.shared.util.resource.Resource
import org.readium.r2.shared.util.resource.TransformingContainer
import org.readium.r2.shared.util.resource.map
import org.readium.r2.shared.util.toAbsoluteUrl
import org.readium.r2.streamer.PublicationOpener
import org.readium.r2.streamer.parser.DefaultPublicationParser
import java.io.IOException

enum class SkipReason { DAMAGED, PROTECTED, PASSWORD, UNSUPPORTED, DUPLICATE, NO_SPACE, UNREADABLE }

sealed interface Inspection {
    data class Ok(val title: String, val author: String?, val format: BookFormat, val cover: Bitmap?) : Inspection
    data class Skip(val reason: SkipReason) : Inspection
}

/** Books never go online: anything that asks is refused. */
private object Offline : HttpClient {
    override suspend fun stream(request: HttpRequest): HttpTry<HttpStreamResponse> =
        Try.failure(HttpError.Unreachable(ThrowableError(IOException("Offline"))))
}

private val PAGES = setOf("xhtml", "html", "htm", "xht", "xml", "svg")
private val SCRIPT = Regex("<script\\b[^>]*?(?:/>|>.*?</script\\s*>)", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
private val TAG = Regex("<[a-zA-Z][^>]*>")
private val HANDLER = Regex("""\son\w+\s*=\s*("[^"]*"|'[^']*')""", RegexOption.IGNORE_CASE)

/** A book is for reading: whatever it wants to run is taken out before the page is shown. */
private fun withoutScripts(url: Url, resource: Resource): Resource {
    if (url.extension?.value?.lowercase() !in PAGES) return resource
    return resource.map { bytes ->
        // One byte per letter, so every other character in the page passes through unchanged.
        val page = bytes.toString(Charsets.ISO_8859_1)
        // Most pages have nothing to remove, and rebuilding a long one is slow.
        if (!page.contains("<script", ignoreCase = true) && !HANDLER.containsMatchIn(page)) return@map Try.success(bytes)
        Try.success(page.replace(SCRIPT, "").replace(TAG) { it.value.replace(HANDLER, "") }.toByteArray(Charsets.ISO_8859_1))
    }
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
        val publication = opener.open(asset, allowUserInteraction = false, onCreatePublication = { container = TransformingContainer(container, ::withoutScripts) }).getOrElse { asset.close(); return@withContext null }
        publication.takeIf { it.conformsTo(Publication.Profile.EPUB) && it.readingOrder.isNotEmpty() } ?: run { publication.close(); null }
    }

    private suspend fun epub(uri: Uri, name: String): Inspection? {
        val publication = open(uri) ?: return null
        return try {
            if (publication.isRestricted) return Inspection.Skip(SkipReason.PROTECTED)
            Inspection.Ok(
                title = publication.metadata.title?.trim()?.ifBlank { null } ?: name,
                author = publication.metadata.authors.map { it.name.trim() }.filter { it.isNotEmpty() }.distinct().joinToString(", ").ifEmpty { null },
                format = BookFormat.EPUB,
                cover = publication.coverFitting(Size(COVER_WIDTH, COVER_HEIGHT)),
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
            val cover = it.openPage(0).use { page ->
                val scale = minOf(COVER_WIDTH / page.width.toFloat(), COVER_HEIGHT / page.height.toFloat())
                Bitmap.createBitmap((page.width * scale).toInt().coerceAtLeast(1), (page.height * scale).toInt().coerceAtLeast(1), Bitmap.Config.ARGB_8888)
                    .also { bitmap ->
                        bitmap.eraseColor(Color.WHITE)
                        page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
            }
            Inspection.Ok(name, null, BookFormat.PDF, cover)
        }
    }
}
