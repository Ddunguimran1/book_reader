package com.bookreader.app.reader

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

enum class Panel { NONE, CONTROLS, CONTENTS, SEARCH, LOOK, MORE }

data class SearchState(val query: String = "", val running: Boolean = false, val matches: List<Match> = emptyList(), val more: Boolean = false)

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
                ownLook.value = Look.fromJson(book.look)
                app.filterNotNull().first()
                opened.value = ReaderState.Ready(book, open)
            }
        }
        // One writer, so an older place can never land on top of a newer one.
        saveScope.launch { for (place in unsaved) books.savePosition(bookId, place.position, place.percent, now()) }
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
        // Reading on from the new place means the old one is no longer wanted.
        if (from != null && to.step - from.step in 0.0001..3.0 && ++turnsSince >= FORGET_AFTER) origin.value = null
        if (from != null && from.position != to.position) pace.turned(now(), to.step - from.step)
        left.value = pace.minutesLeft(to.chapterStepsLeft)
        unsaved.trySend(to)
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
    private fun leave() {
        if (origin.value == null || turnsSince > 0) origin.value = current.value
        turnsSince = 0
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

    /** A PDF has only this one choice, and it never changes how other books look. */
    fun setPdfScroll(on: Boolean) {
        if (ownLook.value == null) setOnlyThisBook(true)
        changeLook((look.value ?: Look()).copy(scroll = on))
    }

    fun setOnlyThisBook(on: Boolean) {
        val own = if (on) look.value ?: Look() else null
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
