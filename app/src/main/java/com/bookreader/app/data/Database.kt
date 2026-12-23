package com.bookreader.app.data

import kotlinx.serialization.Serializable
import kotlinx.coroutines.flow.first
import androidx.room3.Update
import androidx.room3.Transaction
import androidx.room3.AutoMigration
import android.content.Context
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.OnConflictStrategy
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.AndroidSQLiteDriver
import kotlinx.coroutines.flow.Flow

enum class BookFormat { EPUB, PDF }

@Serializable
@Entity(indices = [Index("fingerprint", unique = true)])
data class Book(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val author: String?,
    val format: BookFormat,
    val uri: String,
    /** True when the file is our copy, false when it lives in the reader's own folder. */
    val ownCopy: Boolean,
    val fingerprint: String,
    val size: Long,
    val modified: Long = 0,
    val coverPath: String? = null,
    val addedAt: Long,
    val openedAt: Long? = null,
    val position: String? = null,
    /** 0 to 1. */
    val percent: Double = 0.0,
    /** This book's own look, when it has one. */
    val look: String? = null,
    val removed: Boolean = false,
    val missing: Boolean = false,
    /** When the last page was first reached. */
    val finishedAt: Long? = null,
    /** The shelf the reader chose. Null while we may guess. */
    val genre: String? = null,
    /** What the file itself says it is about. */
    val subjects: String? = null,
)

@Serializable
@Entity(
    foreignKeys = [ForeignKey(Book::class, ["id"], ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId")],
)
data class Bookmark(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val position: String,
    val percent: Double,
    val label: String,
    val createdAt: Long,
)

enum class NoteColor { YELLOW, GREEN, BLUE, PINK }

/** A highlight, a thought about one, or a thought about a page. */
@Serializable
@Entity(
    foreignKeys = [ForeignKey(Book::class, ["id"], ["bookId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("bookId")],
)
data class Note(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val bookId: Long,
    val position: String,
    val percent: Double,
    val place: String,
    /** The marked words. Null for a note about the whole page. */
    val quote: String?,
    val text: String = "",
    /** Separated by spaces, without the # sign. */
    val tags: String = "",
    val color: NoteColor = NoteColor.YELLOW,
    val createdAt: Long,
    val changedAt: Long = createdAt,
    /** Day of the last daily review it was in, and how many days to wait before the next. */
    val reviewedOn: Long = 0,
    val reviewGap: Int = 1,
)

/** Time spent in one book on one day. Days are counted from 1970 in the reader's own time zone. */
@Serializable
@Entity(primaryKeys = ["bookId", "day"])
data class ReadingDay(val bookId: Long, val day: Long, val millis: Long)

/** A file in a reader's folder that is not a new book. Remembered so it is not read again every time the app opens. */
@Entity
data class PassedOver(@PrimaryKey val uri: String, val size: Long, val modified: Long)

@Dao
interface BookDao {
    @Query("SELECT * FROM Book WHERE NOT removed")
    fun all(): Flow<List<Book>>

    @Query("SELECT * FROM Book WHERE NOT removed ORDER BY openedAt IS NULL, openedAt DESC, addedAt DESC, id DESC LIMIT :limit")
    fun recent(limit: Int): Flow<List<Book>>

    @Query("SELECT * FROM Book WHERE id = :id")
    suspend fun byId(id: Long): Book?

    @Query("SELECT * FROM Book WHERE id = :id")
    fun watch(id: Long): Flow<Book?>

    /** Finds removed books too, so a book that comes back keeps its place. */
    @Query("SELECT * FROM Book WHERE fingerprint = :fingerprint")
    suspend fun byFingerprint(fingerprint: String): Book?

    /** Every book there has ever been, removed ones included. */
    @Query("SELECT * FROM Book")
    suspend fun everything(): List<Book>

    @Insert
    suspend fun insert(book: Book): Long

    @Query("UPDATE Book SET position = :position, percent = :percent, openedAt = :openedAt WHERE id = :id")
    suspend fun savePosition(id: Long, position: String, percent: Double, openedAt: Long)

    @Query("UPDATE Book SET look = :look WHERE id = :id")
    suspend fun saveLook(id: Long, look: String?)

    /** Changes only where the file is, so it can never overwrite a newer reading position. */
    @Query("UPDATE Book SET uri = :uri, ownCopy = :ownCopy, fingerprint = :fingerprint, size = :size, modified = :modified, missing = 0, removed = :removed WHERE id = :id")
    suspend fun saveFile(id: Long, uri: String, ownCopy: Boolean, fingerprint: String, size: Long, modified: Long, removed: Boolean)

    @Query("UPDATE Book SET title = :title, author = :author WHERE id = :id")
    suspend fun saveName(id: Long, title: String, author: String?)

    @Query("UPDATE Book SET genre = :genre WHERE id = :id")
    suspend fun saveGenre(id: Long, genre: String?)

    @Query("UPDATE Book SET missing = :missing WHERE id = :id")
    suspend fun saveMissing(id: Long, missing: Boolean)

    @Query("UPDATE Book SET removed = 1 WHERE id = :id")
    suspend fun markRemoved(id: Long)

    @Query("SELECT * FROM PassedOver")
    suspend fun passedOver(): List<PassedOver>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(file: PassedOver)

    @Query("SELECT * FROM Bookmark WHERE bookId = :bookId ORDER BY percent, createdAt")
    fun bookmarks(bookId: Long): Flow<List<Bookmark>>

    @Insert
    suspend fun insert(bookmark: Bookmark): Long

    @Query("DELETE FROM Bookmark WHERE id = :id")
    suspend fun deleteBookmark(id: Long)

    @Query("SELECT * FROM Bookmark")
    suspend fun everyBookmark(): List<Bookmark>

    @Query("UPDATE Book SET finishedAt = :at WHERE id = :id")
    suspend fun setFinished(id: Long, at: Long?)

    @Query("SELECT COUNT(*) FROM Book WHERE finishedAt IS NOT NULL")
    suspend fun finishedCount(): Int

    @Query("UPDATE Book SET finishedAt = :at WHERE id = :id AND finishedAt IS NULL")
    suspend fun markFinished(id: Long, at: Long)

    @Query("SELECT * FROM Note ORDER BY percent, createdAt")
    fun notes(): Flow<List<Note>>

    @Query("SELECT * FROM Note WHERE bookId = :bookId ORDER BY percent, createdAt")
    fun notes(bookId: Long): Flow<List<Note>>

    /** Removed books too: their notes and reading time stay. */
    @Query("SELECT * FROM Book")
    fun watchEverything(): Flow<List<Book>>

    @Insert
    suspend fun insert(note: Note): Long

    @Update
    suspend fun update(note: Note)

    @Query("UPDATE Note SET reviewedOn = :day, reviewGap = :gap WHERE id = :id")
    suspend fun saveReview(id: Long, day: Long, gap: Int)

    @Query("DELETE FROM Note WHERE id = :id")
    suspend fun deleteNote(id: Long)

    @Query("SELECT * FROM ReadingDay")
    fun days(): Flow<List<ReadingDay>>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun startDay(day: ReadingDay)

    @Query("UPDATE ReadingDay SET millis = millis + :millis WHERE bookId = :bookId AND day = :day")
    suspend fun lengthenDay(bookId: Long, day: Long, millis: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun setDay(day: ReadingDay)

    @Transaction
    suspend fun addTime(bookId: Long, day: Long, millis: Long) {
        startDay(ReadingDay(bookId, day, 0))
        lengthenDay(bookId, day, millis)
    }

    /** Adds what a backup holds to what is here. Nothing here is ever deleted, and the newer of two versions wins. */
    @Transaction
    suspend fun restore(from: Backup) {
        val ids = HashMap<Long, Long>()
        for (book in from.books) {
            val here = byFingerprint(book.fingerprint)
            // Until its file turns up again it is shown as "File not found", with its place and notes safe.
            ids[book.id] = here?.id ?: insert(book.copy(id = 0, uri = "", ownCopy = false, coverPath = null, missing = true))
            if (here != null && book.position != null && (book.openedAt ?: 0) > (here.openedAt ?: 0)) savePosition(here.id, book.position, book.percent, book.openedAt ?: 0)
            if (here != null && here.genre == null && book.genre != null) saveGenre(here.id, book.genre)
            if (here != null && book.finishedAt != null) markFinished(here.id, book.finishedAt)
        }
        val marks = everyBookmark().mapTo(HashSet()) { it.bookId to it.position }
        for (mark in from.bookmarks) {
            val book = ids[mark.bookId] ?: continue
            if (marks.add(book to mark.position)) insert(mark.copy(id = 0, bookId = book))
        }
        val notes = notes().first().associateBy { Triple(it.bookId, it.createdAt, it.position) }
        for (note in from.notes) {
            val book = ids[note.bookId] ?: continue
            val here = notes[Triple(book, note.createdAt, note.position)]
            if (here == null) insert(note.copy(id = 0, bookId = book)) else if (note.changedAt > here.changedAt) update(note.copy(id = here.id, bookId = book))
        }
        val days = days().first().associateBy { it.bookId to it.day }
        for (day in from.days) {
            val book = ids[day.bookId] ?: continue
            if (day.millis > (days[book to day.day]?.millis ?: -1)) setDay(day.copy(bookId = book))
        }
    }
}

/** Every version change needs a migration: losing someone's place in a book is never acceptable. */
@Database(entities = [Book::class, Bookmark::class, PassedOver::class, Note::class, ReadingDay::class], version = 3, autoMigrations = [AutoMigration(1, 2), AutoMigration(2, 3)])
abstract class BookDatabase : RoomDatabase() {
    abstract fun books(): BookDao

    companion object {
        fun open(context: Context, name: String = "books.db"): BookDatabase =
            Room.databaseBuilder<BookDatabase>(context, name).setDriver(AndroidSQLiteDriver()).build()
    }
}
