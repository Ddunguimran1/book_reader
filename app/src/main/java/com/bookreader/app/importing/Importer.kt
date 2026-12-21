package com.bookreader.app.importing

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.system.ErrnoException
import android.system.OsConstants
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import androidx.core.net.toUri
import com.bookreader.app.data.Book
import com.bookreader.app.data.BookDao
import com.bookreader.app.data.PassedOver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.security.MessageDigest

enum class ImportState { WAITING, WORKING, DONE, SKIPPED }

data class ImportItem(val name: String, val state: ImportState, val reason: SkipReason? = null)

data class FolderFile(val uri: String, val name: String, val size: Long, val modified: Long)

fun interface FolderSource {
    /** Every EPUB and PDF below [folder], or null when the folder cannot be reached. */
    suspend fun list(folder: String): List<FolderFile>?
}

fun interface Inspector {
    suspend fun inspect(uri: Uri, fileName: String): Inspection
}

/** [book] is set when the file is a book that is already here. */
private class Skipped(val reason: SkipReason, val book: Long? = null) : Exception()

sealed interface Brought {
    data class Here(val book: Long) : Brought
    data class Not(val reason: SkipReason) : Brought
}

/** Brings books in. Never changes or deletes anything in the reader's own folders. */
class Importer(
    private val context: Context,
    private val books: BookDao,
    private val inspector: Inspector,
    private val source: FolderSource,
    private val folders: suspend () -> List<String>,
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val store = File(context.filesDir, "books").apply { mkdirs() }
    private val coverStore = File(context.filesDir, "covers").apply { mkdirs() }
    private val oneAtATime = Mutex()
    private val progress = MutableStateFlow<List<ImportItem>>(emptyList())
    val items: StateFlow<List<ImportItem>> = progress.asStateFlow()
    private val busy = MutableStateFlow<Boolean?>(null)

    /** True while adding what the reader chose, false once done, null before they chose anything. */
    val looking: StateFlow<Boolean?> = busy.asStateFlow()

    suspend fun adding(job: suspend () -> Unit) {
        busy.value = true
        try { job() } finally { busy.value = false }
    }

    /** Puts the last results away, unless books are still being added. */
    fun startAfresh() { busy.compareAndSet(false, null) }

    /** Clears what an interrupted copy left behind. Run when the app starts. */
    suspend fun cleanUp() = work {
        val wanted = books.everything().filter { it.ownCopy && !it.removed }.mapTo(HashSet()) { it.uri }
        store.listFiles()?.filter { Uri.fromFile(it).toString() !in wanted }?.forEach { it.delete() }
    }

    suspend fun addFiles(uris: List<Uri>) = work {
        val names = uris.map(::nameOf)
        progress.value = names.map { ImportItem(it, ImportState.WAITING) }
        uris.forEachIndexed { i, uri -> report(i) { addFile(uri, names[i]) } }
    }

    /** Adds one file from another app and says which book it is. One already in the library is simply that book. */
    suspend fun bring(uri: Uri): Brought = work {
        try {
            Brought.Here(addFile(uri, nameOf(uri)))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (e is Error && e !is OutOfMemoryError) throw e
            (e as? Skipped)?.book?.let(Brought::Here) ?: Brought.Not(reasonFor(e))
        }
    }

    private suspend fun addFile(uri: Uri, name: String): Long {
        val part = File(store, "incoming.part")
        try {
            val fingerprint = copy(uri, part)
            val known = books.byFingerprint(fingerprint)
            if (known != null && !known.removed && !known.missing) throw Skipped(SkipReason.DUPLICATE, known.id)
            val found = if (known == null) inspect(Uri.fromFile(part), name) else null
            val file = File(store, "$fingerprint.book")
            val size = part.length()
            if (!part.renameTo(file)) throw IOException("Could not keep the copy")
            val kept = Uri.fromFile(file).toString()
            if (known == null) return insert(found!!, kept, true, fingerprint, size, 0)
            books.saveFile(known.id, kept, true, fingerprint, size, 0, removed = false)
            return known.id
        } finally {
            part.delete()
        }
    }

    /** Compares the reader's folders with the library: new books, moved books, lost books. */
    suspend fun checkFolders(show: Boolean = true) = work {
        val everything = books.everything()
        val passedOver = books.passedOver().associateBy { it.uri }
        // The quiet check on opening the app must not wipe the results of what the reader just added.
        if (show) progress.value = emptyList()
        for (folder in folders()) {
            val known = everything.filter { !it.ownCopy && it.uri.startsWith("$folder/") }
            val files = source.list(folder)
            if (files == null) {
                known.filter { !it.missing }.forEach { books.saveMissing(it.id, true) }
                continue
            }
            val byUri = known.associateBy { it.uri }
            val present = files.mapTo(HashSet()) { it.uri }
            val lost = known.filterTo(LinkedHashSet()) { it.uri !in present }
            // When a book has just gone, a copy we passed over earlier may be its replacement.
            val lookAgain = lost.any { !it.missing }
            val unread = files.filter { file ->
                val book = byUri[file.uri]
                val seen = passedOver[file.uri].takeUnless { lookAgain }
                when {
                    book != null && book.size == file.size && book.modified == file.modified -> {
                        if (book.missing) books.saveMissing(book.id, false)
                        false
                    }
                    else -> seen == null || seen.size != file.size || seen.modified != file.modified
                }
            }
            val first = progress.value.size
            if (show) progress.update { it + unread.map { file -> ImportItem(file.name, ImportState.WAITING) } }
            unread.forEachIndexed { i, file -> report(if (show) first + i else -1, file) { addFromFolder(file, byUri[file.uri], present) } }
            lost.forEach { book -> if (books.byId(book.id)?.uri == book.uri) books.saveMissing(book.id, true) }
        }
    }

    private suspend fun addFromFolder(file: FolderFile, here: Book?, present: Set<String>) {
        val uri = file.uri.toUri()
        val fingerprint = copy(uri, null)
        val same = books.byFingerprint(fingerprint)
        when {
            // The same contents in a new place: renamed or moved, or a copy of a book we have.
            same != null && same.id != here?.id -> {
                val stillThere = same.ownCopy && !same.removed && !same.missing || !same.ownCopy && same.uri in present
                if (stillThere) throw Skipped(SkipReason.DUPLICATE)
                // A book the reader removed stays removed until they pick it themselves.
                books.saveFile(same.id, file.uri, false, fingerprint, file.size, file.modified, same.removed)
            }
            // A new version of a book saved over the old one keeps its place in the library.
            here != null -> {
                if (same == null) inspect(uri, file.name)
                books.saveFile(here.id, file.uri, false, fingerprint, file.size, file.modified, here.removed)
            }
            else -> insert(inspect(uri, file.name), file.uri, false, fingerprint, file.size, file.modified)
        }
    }

    suspend fun remove(book: Book) = work {
        books.markRemoved(book.id)
        if (book.ownCopy) File(book.uri.toUri().path!!).takeIf { it.parentFile == store }?.delete()
    }

    /** Gives a lost book its file back. False when the chosen file is a different book. */
    suspend fun relink(book: Book, uri: Uri): Boolean = work {
        val part = File(store, "incoming.part")
        try {
            val fingerprint = copy(uri, part)
            val file = File(store, "$fingerprint.book")
            val size = part.length()
            if (fingerprint != book.fingerprint || !part.renameTo(file)) return@work false
            books.saveFile(book.id, Uri.fromFile(file).toString(), true, fingerprint, size, 0, removed = false)
            true
        } catch (_: IOException) {
            false
        } catch (_: SecurityException) {
            false
        } finally {
            part.delete()
        }
    }

    private suspend fun <R> work(job: suspend () -> R): R = withContext(Dispatchers.IO) { oneAtATime.withLock { job() } }

    private fun reasonFor(e: Throwable): SkipReason {
        if (e is Skipped) return e.reason
        // Asked of the error itself, because the half copy that filled the phone is already gone.
        val full = generateSequence(e) { it.cause }.take(9).any { it is ErrnoException && it.errno == OsConstants.ENOSPC }
        return if (full) SkipReason.NO_SPACE else SkipReason.UNREADABLE
    }

    /** One bad file is noted and never stops the rest. */
    private suspend fun report(index: Int, file: FolderFile? = null, job: suspend () -> Unit) {
        fun set(state: ImportState, reason: SkipReason? = null) =
            progress.update { list -> list.mapIndexed { i, item -> if (i == index) item.copy(state = state, reason = reason) else item } }
        set(ImportState.WORKING)
        val reason = try {
            job()
            null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            reasonFor(e)
        } catch (e: OutOfMemoryError) {
            reasonFor(e)
        }
        if (reason == null) set(ImportState.DONE) else set(ImportState.SKIPPED, reason)
        if (file != null && reason != null && reason != SkipReason.UNREADABLE && reason != SkipReason.NO_SPACE) {
            books.insert(PassedOver(file.uri, file.size, file.modified))
        }
    }

    private suspend fun inspect(uri: Uri, name: String): Inspection.Ok = when (val found = inspector.inspect(uri, name)) {
        is Inspection.Ok -> found
        is Inspection.Skip -> throw Skipped(found.reason)
    }

    private suspend fun insert(found: Inspection.Ok, uri: String, ownCopy: Boolean, fingerprint: String, size: Long, modified: Long): Long {
        val cover = found.cover?.let { bitmap ->
            File(coverStore, "$fingerprint.jpg").also { file -> file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 88, it) } }.path
        }
        return books.insert(
            Book(
                title = found.title, author = found.author, format = found.format, uri = uri, ownCopy = ownCopy,
                fingerprint = fingerprint, size = size, modified = modified, coverPath = cover, addedAt = now(), subjects = found.subjects,
            ),
        )
    }

    /** Reads the whole file, copying it to [to] when given, and returns the SHA-256 of its contents. */
    private fun copy(from: Uri, to: File?): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val input = context.contentResolver.openInputStream(from) ?: throw IOException("No content")
        input.use {
            val output = to?.outputStream()
            output.use {
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                    output?.write(buffer, 0, read)
                }
            }
        }
        return digest.digest().toHexString()
    }

    private fun nameOf(uri: Uri): String = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull() ?: uri.lastPathSegment?.substringAfterLast('/') ?: uri.toString()
}

/** Lists a folder chosen in Android's file picker, with everything below it. */
class PickedFolders(private val context: Context) : FolderSource {
    override suspend fun list(folder: String): List<FolderFile>? = withContext(Dispatchers.IO) {
        val tree = folder.toUri()
        val found = mutableListOf<FolderFile>()
        val waiting = ArrayDeque(listOf(DocumentsContract.getTreeDocumentId(tree)))
        try {
            while (waiting.isNotEmpty()) {
                val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, waiting.removeFirst())
                val cursor = context.contentResolver.query(children, COLUMNS, null, null, null) ?: return@withContext null
                cursor.use {
                    while (it.moveToNext()) {
                        val id = it.getString(0)
                        val name = it.getString(1) ?: continue
                        if (it.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                            waiting += id
                        } else if (name.endsWith(".epub", true) || name.endsWith(".pdf", true)) {
                            found += FolderFile(DocumentsContract.buildDocumentUriUsingTree(tree, id).toString(), name, it.getLong(3), it.getLong(4))
                        }
                    }
                }
            }
            found
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) { // Permission withdrawn, card taken out, or the provider gave up.
            null
        }
    }

    private companion object {
        val COLUMNS = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE,
            DocumentsContract.Document.COLUMN_SIZE, DocumentsContract.Document.COLUMN_LAST_MODIFIED,
        )
    }
}
