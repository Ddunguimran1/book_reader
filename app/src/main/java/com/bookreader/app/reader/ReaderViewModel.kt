package com.bookreader.app.reader

import com.bookreader.app.notes.toggleCheck
import kotlinx.coroutines.flow.flowOf
import com.bookreader.app.pdftext.TextVersions
import com.bookreader.app.pdftext.Making
import com.bookreader.app.data.BookFormat
import kotlinx.coroutines.CancellationException
import android.util.Log
import java.time.LocalDate
import com.bookreader.app.data.NoteColor
import com.bookreader.app.data.Note
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.bookreader.app.data.AppSettings
import com.bookreader.app.data.Book
import com.bookreader.app.data.BookDao
import com.bookreader.app.data.Bookmark
import com.bookreader.app.data.Look
import com.bookreader.app.data.Settings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.abs

sealed interface ReaderState {
    data object Loading : ReaderState
    data object Failed : ReaderState
    data class Ready(val book: Book, val open: OpenBook) : ReaderState
}

enum class Panel { NONE, CONTROLS, CONTENTS, SEARCH, LOOK, MORE, NOTES, NOTE }

data class SearchState(val query: String = "", val running: Boolean = false, val matches: List<Match> = emptyList(), val more: Boolean = false)

private const val MOST_ON_A_PAGE = 2 * 60 * 1000L
private const val MOST_MATCHES = 500
private const val FORGET_AFTER = 10

class ReaderViewModel(
    private val bookId: Long,
    private val books: BookDao,
    private val settings: Settings,
    private val open: suspend (Book) -> OpenBook?,
    /** Outlives the window, so the last page turn is always written. */
    private val saveScope: CoroutineScope,
    private val now: () -> Long = System::currentTimeMillis,
    private val texts: TextVersions? = null,
) : ViewModel() {
    private val opened = MutableStateFlow<ReaderState>(ReaderState.Loading)
    val state = opened.asStateFlow()

    val app: StateFlow<AppSettings?> = settings.flow.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val ownLook = MutableStateFlow<Look?>(null)
    val onlyThisBook = ownLook.map { it != null }.stateIn(viewModelScope, SharingStarted.Eagerly, false)
    val look: StateFlow<Look?> = combine(ownLook, app) { own, app -> own ?: app?.look }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val current = MutableStateFlow<Place?>(null)
    val place = current.asStateFlow()
    private val left = MutableStateFlow(0)
    val minutesLeft = left.asStateFlow()
    private val pace = Pace()

    /** Where the reader was before jumping away, so a slip of the slider never loses their place. */
    private val origin = MutableStateFlow<Place?>(null)
    val cameFrom = origin.asStateFlow()
    private var turnsSince = 0

    val bookmarks: StateFlow<List<Bookmark>> = books.bookmarks(bookId).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val isBookmarked: StateFlow<Boolean> = combine(bookmarks, place) { all, at -> at != null && all.any { it.isAt(at) } }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val shown = MutableStateFlow(Panel.NONE)
    val panel = shown.asStateFlow()
    private val searching = MutableStateFlow(SearchState())
    val search = searching.asStateFlow()

    var engine: ReaderEngine? = null
        private set
    private var following: Job? = null
    private val unsaved = Channel<Place>(Channel.CONFLATED)

    init {
        viewModelScope.launch {
            val book = books.byId(bookId)
            val open = book?.let { runCatching { open(it) }.getOrNull() }
            if (book == null || open == null) {
                opened.value = ReaderState.Failed
            } else {
                // The switch for a PDF's pages used to be stored as the one for text, which left the text scrolling.
                ownLook.value = Look.fromJson(book.look)?.let { if (book.format == BookFormat.PDF && it.scrollPages == null) it.copy(scroll = false, scrollPages = it.scroll) else it }
                app.filterNotNull().first()
                opened.value = ReaderState.Ready(book, open)
            }
        }
        // One writer, so an older place can never land on top of a newer one.
        saveScope.launch {
            for (place in unsaved) try {
                books.savePosition(bookId, place.position, place.percent, now())
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) { // One failed write must not stop the later ones.
                Log.e("BookReader", "Could not save the place", e)
            }
        }
    }

    /** Called when the pages are on screen, and again after the phone is turned. */
    fun attach(engine: ReaderEngine) {
        if (this.engine === engine) return
        this.engine = engine
        following?.cancel()
        following = viewModelScope.launch { engine.place.filterNotNull().collect(::moved) }
    }

    private fun moved(to: Place) {
        val from = current.value
        current.value = to
        if (from != null && from.position != to.position) countTime()
        // Reading on from the new place means the old one is no longer wanted.
        if (from != null && to.step - from.step in 0.0001..3.0 && ++turnsSince >= FORGET_AFTER) origin.value = null
        if (from != null && from.position != to.position) pace.turned(now(), to.step - from.step)
        left.value = pace.minutesLeft(to.chapterStepsLeft)
        unsaved.trySend(to)
        // Not left to the writer above: it skips places already passed, and the last page must not be one of them.
        if (to.percent >= 1.0) {
            val first = !celebrated && (opened.value as? ReaderState.Ready)?.book?.finishedAt == null
            celebrated = true
            keep { books.markFinished(bookId, now()); if (first) finishedNow.value = books.finishedCount() }
        }
    }

    /** Finishes even if the book is closed at once. Started in place, so quick changes stay in order. */
    private fun keep(job: suspend () -> Unit) { saveScope.launch(start = CoroutineStart.UNDISPATCHED) { job() } }

    fun show(panel: Panel) { shown.value = panel }

    fun toggleControls() { shown.update { if (it == Panel.NONE) Panel.CONTROLS else Panel.NONE } }

    /** Closes the top window first. False when only the page is left, so the book itself should close. */
    fun back(): Boolean {
        val up = when (shown.value) {
            Panel.NONE -> return false
            Panel.CONTROLS -> Panel.NONE
            Panel.CONTENTS, Panel.SEARCH, Panel.LOOK -> Panel.CONTROLS
            Panel.MORE -> Panel.LOOK
            Panel.NOTES -> Panel.NONE
            Panel.NOTE -> { finishNote(); noteFrom }
        }
        shown.value = up
        return true
    }

    fun jump(position: String, percent: Double? = null) {
        shown.value = Panel.NONE
        leave()
        val engine = engine ?: return
        if (!engine.goTo(position) && percent != null) viewModelScope.launch { engine.goToPercent(percent) }
    }

    fun jumpToPercent(percent: Double) {
        leave()
        viewModelScope.launch { engine?.goToPercent(percent) }
    }

    fun goBack() {
        val to = origin.value ?: return
        jump(to.position, to.percent)
        origin.value = null
    }

    /** Several jumps in a row still lead back to the page that was being read. */
    fun leave() {
        if (origin.value == null || turnsSince > 0) origin.value = current.value
        turnsSince = 0
    }

    val notes: StateFlow<List<Note>> = books.notes(bookId).stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** True while words on the page are selected. */
    val selecting = MutableStateFlow(false)
    val footnote = MutableStateFlow<String?>(null)

    /** The note being written. Not stored until it is closed or the app is left. */
    private val draft = MutableStateFlow<Note?>(null)
    val editing = draft.asStateFlow()
    private var noteFrom = Panel.NONE

    /** Marks [quote], or the whole page when it is null. [place] is how the reader will find it again: a chapter or page. */
    fun mark(position: String?, quote: String?, place: String, color: NoteColor, write: Boolean) {
        val at = current.value ?: return
        val note = Note(bookId = bookId, position = position ?: at.position, percent = at.percent, place = place, quote = quote, color = color, createdAt = now())
        if (write) edit(note) else keep { books.insert(note) }
    }

    fun edit(note: Note) {
        noteFrom = if (shown.value == Panel.NOTES) Panel.NOTES else Panel.NONE
        draft.value = note
        shown.value = Panel.NOTE
    }

    fun change(how: (Note) -> Note) { draft.update { it?.let(how) } }

    private fun finishNote() {
        val note = draft.value ?: return
        draft.value = null
        keep { store(note) }
    }

    /** Closing never loses words: there is no way to leave a note unsaved except to delete it. */
    private suspend fun store(note: Note): Long = when {
        note.quote == null && note.text.isBlank() -> { books.deleteNote(note.id); 0 }
        note.id == 0L -> books.insert(note)
        else -> { if (note != notes.value.firstOrNull { it.id == note.id }) books.update(note.copy(changedAt = now())); note.id }
    }

    private var celebrated = false

    /** How many books are finished, set when this one has just been finished for the first time. */
    val finishedNow = MutableStateFlow<Int?>(null)

    fun tick(note: Note, line: Int) { keep { books.update(note.copy(text = toggleCheck(note.text, line), changedAt = now())) } }

    fun deleteNote(note: Note) {
        draft.value = null
        if (shown.value == Panel.NOTE) shown.value = noteFrom
        keep { books.deleteNote(note.id) }
    }

    /** How far the text version of this PDF is, while it is being made. */
    val making: StateFlow<Making?> = combine(texts?.making ?: flowOf(null), opened) { made, state ->
        made.takeIf { it?.fingerprint == (state as? ReaderState.Ready)?.book?.fingerprint }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private var waiting: Job? = null

    /** Shows a PDF as flowing text, making that version first if there is none yet. */
    fun showText() {
        val texts = texts ?: return
        val book = (opened.value as? ReaderState.Ready)?.takeIf { it.open is PdfBook }?.book ?: return
        if (!texts.has(book)) {
            texts.make(book)
            waiting?.cancel()
            waiting = viewModelScope.launch {
                texts.making.first { it?.fingerprint != book.fingerprint }
                // Someone who went on reading is not pulled away; the next tap opens it at once.
                if (texts.has(book) && shown.value == Panel.CONTROLS) showText()
            }
            return
        }
        swap { texts.asText(book, current.value?.position?.toIntOrNull() ?: 0) }
    }

    fun showPages() {
        val now = opened.value as? ReaderState.Ready ?: return
        if (now.open is PdfBook || now.book.format != BookFormat.PDF) return
        swap { texts?.asPages(now.book, current.value?.position) }
    }

    fun stopMaking() { waiting?.cancel(); texts?.stop() }

    private var swapping: Job? = null

    /** Puts another version of the same book on the screen, at the same words. */
    private fun swap(to: suspend () -> Pair<OpenBook, String>?) {
        if (swapping?.isActive == true) return
        swapping = viewModelScope.launch {
            val old = opened.value as? ReaderState.Ready ?: return@launch
            val percent = current.value?.percent ?: 0.0
            val (open, position) = runCatching { to() }.getOrNull() ?: return@launch
            following?.cancel()
            engine = null
            current.value = null
            origin.value = null
            shown.value = Panel.NONE
            opened.value = ReaderState.Ready(old.book.copy(position = position.ifEmpty { null }, percent = percent), open)
            old.open.close()
        }
    }

    private var since: Long? = null

    fun resumed() { since = now() }

    fun paused() {
        countTime()
        since = null
        val note = draft.value ?: return
        if (note.quote != null || note.text.isNotBlank()) keep { val id = store(note); draft.update { if (it?.createdAt == note.createdAt) it.copy(id = id) else it } }
    }

    /** Adds the time since the last turn. A phone left lying open counts for two minutes at most. */
    private fun countTime() {
        val from = since ?: return
        val spent = (now() - from).coerceIn(0, MOST_ON_A_PAGE)
        since = now()
        if (spent > 0) keep { books.addTime(bookId, LocalDate.now().toEpochDay(), spent) }
    }

    fun toggleBookmark(label: String) {
        val at = current.value ?: return
        val here = bookmarks.value.filter { it.isAt(at) }
        keep {
            if (here.isEmpty()) books.insert(Bookmark(bookId = bookId, position = at.position, percent = at.percent, label = label, createdAt = now()))
            else here.forEach { books.deleteBookmark(it.id) }
        }
    }

    fun deleteBookmark(bookmark: Bookmark) = keep { books.deleteBookmark(bookmark.id) }

    private var searchJob: Job? = null

    fun search(query: String) {
        val book = (opened.value as? ReaderState.Ready)?.open ?: return
        searchJob?.cancel()
        val wanted = query.trim()
        searching.value = SearchState(query, running = wanted.isNotEmpty())
        if (wanted.isEmpty()) return
        searchJob = viewModelScope.launch {
            delay(300) // let typing finish
            val found = ArrayList<Match>()
            var more = false
            runCatching {
                book.search(wanted) { match ->
                    if (found.size == MOST_MATCHES) more = true else found += match
                    if (found.size % 25 == 1) searching.update { it.copy(matches = found.toList()) }
                    !more
                }
            }
            ensureActive() // a newer search has taken over
            searching.value = SearchState(query, false, found, more)
        }
    }

    fun changeLook(to: Look) {
        if (ownLook.value != null) {
            ownLook.value = to
            keep { books.saveLook(bookId, to.toJson()) }
        } else {
            keep { settings.update { it.copy(look = to) } }
        }
    }

    /** Only for the pages of this PDF: its text and other books keep their own way of moving. */
    fun setPdfScroll(on: Boolean) {
        if (ownLook.value == null) setOnlyThisBook(true)
        changeLook((look.value ?: Look()).copy(scrollPages = on))
    }

    fun setOnlyThisBook(on: Boolean) {
        val own = if (on) (look.value ?: Look()).let { it.copy(scrollPages = it.pagesScroll) } else null
        ownLook.value = own
        keep { books.saveLook(bookId, own?.toJson()) }
    }

    override fun onCleared() {
        unsaved.close()
        (opened.value as? ReaderState.Ready)?.open?.close()
    }
}

/** The percent moves only every few pages, so it cannot tell neighbours apart; the place inside the part can. */
private fun Bookmark.isAt(place: Place): Boolean {
    if (position == place.position) return true
    val (a, b) = (parseLocator(position) ?: return false) to (parseLocator(place.position) ?: return false)
    return a.href == b.href && abs((a.locations.progression ?: 0.0) - (b.locations.progression ?: 0.0)) < 1e-5
}
