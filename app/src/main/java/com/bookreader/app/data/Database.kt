package com.bookreader.app.data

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
)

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
}

/** Every version change needs a migration: losing someone's place in a book is never acceptable. */
@Database(entities = [Book::class, Bookmark::class, PassedOver::class], version = 1)
abstract class BookDatabase : RoomDatabase() {
    abstract fun books(): BookDao

    companion object {
        fun open(context: Context, name: String = "books.db"): BookDatabase =
            Room.databaseBuilder<BookDatabase>(context, name).setDriver(AndroidSQLiteDriver()).build()
    }
}
