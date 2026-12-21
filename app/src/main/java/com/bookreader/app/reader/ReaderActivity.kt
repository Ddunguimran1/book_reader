@file:OptIn(ExperimentalReadiumApi::class)

package com.bookreader.app.reader

import org.readium.r2.shared.publication.Link
import org.readium.r2.navigator.HyperlinkNavigator
import org.readium.r2.navigator.DecorableNavigator
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.filterNotNull
import com.bookreader.app.data.TapAction
import com.bookreader.app.data.Note
import android.view.MenuItem
import android.view.Menu
import android.view.ActionMode
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.bookreader.app.app
import com.bookreader.app.data.BookFormat
import com.bookreader.app.ui.BookReaderTheme
import com.bookreader.app.ui.Palette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.readium.r2.navigator.epub.EpubNavigatorFactory
import org.readium.r2.navigator.epub.EpubNavigatorFragment
import org.readium.r2.navigator.input.InputListener
import org.readium.r2.navigator.input.TapEvent
import org.readium.r2.navigator.util.DirectionalNavigationAdapter
import org.readium.r2.shared.ExperimentalReadiumApi
import org.readium.r2.shared.publication.Locator
import org.readium.r2.shared.util.AbsoluteUrl

const val HIGHLIGHTS = "highlights"

class ReaderActivity : AppCompatActivity(), EpubNavigatorFragment.Listener, EpubNavigatorFragment.PaginationListener {
    val vm: ReaderViewModel by viewModels {
        viewModelFactory {
            initializer {
                ReaderViewModel(
                    intent.getLongExtra(BOOK, 0), app.books, app.settings,
                    open = { book ->
                        withContext(Dispatchers.IO) { when (book.format) {
                            BookFormat.EPUB -> app.inspector.open(book.uri.toUri())?.let { EpubBook.of(it) }
                            // A place in the text version is stored as a locator, a place in the PDF as a page number.
                            BookFormat.PDF -> (if (book.position?.startsWith("{") == true) app.texts.open(book) else null) ?: contentResolver.openFileDescriptor(book.uri.toUri(), "r")?.let(::PdfBook)
                        } }
                    },
                    saveScope = app.scope, texts = app.texts,
                )
            }
        }
    }

    private val atEnd = MutableStateFlow(false)
    private var attached: EpubNavigatorFragment? = null
    val pageShown = MutableStateFlow(false)
    val leaving = MutableStateFlow<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        // Pages are always rebuilt from the saved place, never from Android's copy of the old window.
        super.onCreate(null)
        setContent { BookReaderTheme { ReaderScreen(vm, this) } }
        val at = intent.getStringExtra(AT)
        if (savedInstanceState == null && at != null) lifecycleScope.launch {
            vm.place.filterNotNull().first()
            vm.jump(at, intent.getDoubleExtra(PERCENT, 0.0))
        }
        lifecycleScope.launch {
            combine(vm.app, vm.look, vm.panel) { app, look, panel -> Triple(app?.keepScreenOn == true, look, panel) }.collect { (awake, look, panel) ->
                if (awake) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                window.attributes = window.attributes.apply { screenBrightness = look?.brightness ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE }
                WindowCompat.getInsetsController(window, window.decorView).apply {
                    systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                    isAppearanceLightStatusBars = if (panel == Panel.LOOK || panel == Panel.MORE) look?.theme?.light == true else Palette.theme.light
                    if (panel == Panel.NONE) hide(WindowInsetsCompat.Type.systemBars()) else show(WindowInsetsCompat.Type.systemBars())
                }
            }
        }
    }

    /** Keeps Android's selection but not its menu: ours is the bar at the bottom. */
    private val selection = object : ActionMode.Callback {
        override fun onCreateActionMode(mode: ActionMode, menu: Menu): Boolean { menu.clear(); vm.selecting.value = true; return true }
        override fun onPrepareActionMode(mode: ActionMode, menu: Menu): Boolean { menu.clear(); return true }
        override fun onActionItemClicked(mode: ActionMode, item: MenuItem) = false
        override fun onDestroyActionMode(mode: ActionMode) { vm.selecting.value = false }
    }

    suspend fun picked(): Locator? = attached?.currentSelection()?.locator

    fun letGo() { attached?.clearSelection(); vm.selecting.value = false }

    override fun onStart() { super.onStart(); vm.resumed() }

    override fun onStop() {
        super.onStop()
        vm.paused()
        app.scope.launch { app.backups.saveIfDue() }
    }

    /** Follows the finger at once; [keepBrightness] stores it when the finger lifts. */
    fun brighten(by: Float) {
        window.attributes = window.attributes.apply { screenBrightness = ((screenBrightness.takeIf { it >= 0 } ?: 0.5f) + by).coerceIn(0.01f, 1f) }
    }

    fun keepBrightness() { vm.look.value?.let { vm.changeLook(it.copy(brightness = window.attributes.screenBrightness)) } }

    /** Must run before the page fragment is created. */
    fun prepare(book: EpubBook, start: Locator?, look: com.bookreader.app.data.Look) {
        supportFragmentManager.fragmentFactory = EpubNavigatorFactory(book.publication).createFragmentFactory(
            initialLocator = start, initialPreferences = look.toEpubPreferences(), listener = this, paginationListener = this,
            configuration = bookFonts().apply { selectionActionModeCallback = selection },
        )
    }

    fun attach(pages: EpubNavigatorFragment, book: EpubBook) {
        if (attached === pages) return
        attached = pages
        val animate = { vm.app.value?.animateTurns != false }
        pages.addInputListener(object : InputListener {
            override fun onTap(event: TapEvent): Boolean {
                // With something open over the page, the first tap only puts it away.
                if (vm.panel.value == Panel.NONE && !turnsAsUsual()) return sideTap(pages, event, animate())
                if (vm.panel.value == Panel.NONE && DirectionalNavigationAdapter(pages, animatedTransition = animate()).onTap(event)) return true
                vm.toggleControls()
                return true
            }
        })
        pages.addDecorationListener(HIGHLIGHTS, object : DecorableNavigator.Listener {
            override fun onDecorationActivated(event: DecorableNavigator.OnActivatedEvent): Boolean {
                vm.notes.value.firstOrNull { it.id.toString() == event.decoration.id }?.let(vm::edit)
                return true
            }
        })
        vm.attach(EpubEngine(book, pages, atEnd, lifecycleScope, animate))
    }

    private fun turnsAsUsual() = vm.app.value.let { it == null || it.leftTap == TapAction.BACK && it.rightTap == TapAction.NEXT }

    private fun sideTap(pages: EpubNavigatorFragment, event: TapEvent, animate: Boolean): Boolean {
        val width = pages.publicationView.width
        val app = vm.app.value
        val action = when {
            vm.look.value?.scroll == true || app == null -> TapAction.CONTROLS
            event.point.x < width * 0.3f -> app.leftTap
            event.point.x > width * 0.7f -> app.rightTap
            else -> TapAction.CONTROLS
        }
        when (action) {
            TapAction.BACK -> pages.goBackward(animate)
            TapAction.NEXT -> pages.goForward(animate)
            TapAction.CONTROLS -> vm.toggleControls()
            TapAction.NOTHING -> {}
        }
        return true
    }

    /** A footnote opens over the page. Any other link is followed, with a way back. */
    override fun shouldFollowInternalLink(link: Link, context: HyperlinkNavigator.LinkContext?): Boolean {
        if (context is HyperlinkNavigator.FootnoteContext) { vm.footnote.value = context.noteContent; return false }
        vm.leave()
        return true
    }

    override fun onPageChanged(pageIndex: Int, totalPages: Int, locator: Locator) {
        val book = (vm.state.value as? ReaderState.Ready)?.open as? EpubBook ?: return
        atEnd.value = pageIndex >= totalPages - 1 && locator.href.toString() == book.publication.readingOrder.last().url().toString()
    }

    override fun onPageLoaded() { pageShown.value = true }

    override fun onExternalLinkActivated(url: AbsoluteUrl) {
        if (url.scheme.value.lowercase() in setOf("http", "https", "mailto")) leaving.value = url.toString()
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean = turnsPage(event) || super.dispatchKeyEvent(event)

    private fun turnsPage(event: KeyEvent): Boolean {
        val forward = volumeTurn(event.keyCode, vm.app.value?.volumeKeys == true, vm.panel.value) ?: return false
        if (event.action == KeyEvent.ACTION_DOWN) vm.engine?.run { if (forward) next() else previous() }
        return true
    }

    companion object {
        private const val BOOK = "book"
        private const val AT = "at"
        private const val PERCENT = "percent"
        fun intent(context: Context, bookId: Long) = Intent(context, ReaderActivity::class.java).putExtra(BOOK, bookId)
        fun intent(context: Context, note: Note) = intent(context, note.bookId).putExtra(AT, note.position).putExtra(PERCENT, note.percent)
    }
}

/** True to go on, false to go back, null when the key should change the volume as usual. */
fun volumeTurn(key: Int, on: Boolean, panel: Panel): Boolean? = when {
    !on || panel != Panel.NONE -> null
    key == KeyEvent.KEYCODE_VOLUME_DOWN -> true
    key == KeyEvent.KEYCODE_VOLUME_UP -> false
    else -> null
}
