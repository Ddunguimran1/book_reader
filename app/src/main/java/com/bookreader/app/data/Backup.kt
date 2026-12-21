package com.bookreader.app.data

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.IOException

private const val EVERY = 60 * 60 * 1000L
private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true; encodeDefaults = true }

/** Everything the reader made, without the book files. */
@Serializable
data class Backup(
    val version: Int = 1,
    val madeAt: Long,
    val books: List<Book>,
    val bookmarks: List<Bookmark>,
    val notes: List<Note>,
    val days: List<ReadingDay>,
    val settings: AppSettings,
    val look: Look,
) {
    fun toJson() = json.encodeToString(serializer(), this)

    companion object {
        /** Null when the text is not one of our backups. */
        fun fromJson(text: String): Backup? = runCatching { json.decodeFromString(serializer(), text) }.getOrNull()
    }
}

/** Writes to a file the reader picked. That may be in Google Drive, because Android's own file picker reaches it; the app itself stays offline. */
class Backups(private val context: Context, private val books: BookDao, private val settings: Settings, private val now: () -> Long = System::currentTimeMillis) {
    private val oneAtATime = Mutex()

    suspend fun gather(): Backup {
        val app = settings.flow.first()
        return Backup(madeAt = now(), books = books.everything(), bookmarks = books.everyBookmark(), notes = books.notes().first(), days = books.days().first(), settings = app, look = app.look)
    }

    suspend fun save(to: Uri): Boolean = withContext(Dispatchers.IO) {
        oneAtATime.withLock {
            val text = gather().toJson()
            runCatching { (context.contentResolver.openOutputStream(to, "wt") ?: throw IOException("No content")).use { it.write(text.toByteArray()) } }.isSuccess
                .also { ok -> if (ok) settings.update { it.copy(backupUri = to.toString(), backedUpAt = now()) } }
        }
    }

    /** Called when a window closes. Quiet, and at most once an hour. */
    suspend fun saveIfDue() {
        val app = settings.flow.first()
        if (app.backupUri != null && now() - app.backedUpAt > EVERY) save(Uri.parse(app.backupUri))
    }

    suspend fun restore(from: Uri): Boolean = withContext(Dispatchers.IO) {
        val text = runCatching { context.contentResolver.openInputStream(from)?.use { it.readBytes().toString(Charsets.UTF_8) } }.getOrNull()
        val backup = text?.let(Backup::fromJson) ?: return@withContext false
        books.restore(backup)
        // Folders and the backup file are permissions of the phone they were given on, so this phone keeps its own.
        settings.update { backup.settings.copy(folders = it.folders, backupUri = it.backupUri, backedUpAt = it.backedUpAt, look = backup.look) }
        true
    }
}
