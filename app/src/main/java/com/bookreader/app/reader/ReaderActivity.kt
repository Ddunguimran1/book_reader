@file:OptIn(ExperimentalReadiumApi::class)

package com.bookreader.app.reader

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

class ReaderActivity : AppCompatActivity(), EpubNavigatorFragment.Listener, EpubNavigatorFragment.PaginationListener {
    val vm: ReaderViewModel by viewModels {
        viewModelFactory {
            initializer {
                ReaderViewModel(
                    intent.getLongExtra(BOOK, 0), app.books, app.settings,
                    open = { book ->
                        withContext(Dispatchers.IO) { when (book.format) {
                            BookFormat.EPUB -> app.inspector.open(book.uri.toUri())?.let { EpubBook.of(it) }
                            BookFormat.PDF -> contentResolver.openFileDescriptor(book.uri.toUri(), "r")?.let(::PdfBook)
                        } }
                    },
                    saveScope = app.scope,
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

    /** Must run before the page fragment is created. */
    fun prepare(book: EpubBook, start: Locator?, look: com.bookreader.app.data.Look) {
        supportFragmentManager.fragmentFactory = EpubNavigatorFactory(book.publication).createFragmentFactory(
            initialLocator = start, initialPreferences = look.toEpubPreferences(), listener = this, paginationListener = this, configuration = bookFonts(),
        )
    }

    fun attach(pages: EpubNavigatorFragment, book: EpubBook) {
        if (attached === pages) return
        attached = pages
        val animate = { vm.app.value?.animateTurns != false }
        pages.addInputListener(object : InputListener {
            override fun onTap(event: TapEvent): Boolean {
                // With something open over the page, the first tap only puts it away.
                if (vm.panel.value == Panel.NONE && DirectionalNavigationAdapter(pages, animatedTransition = animate()).onTap(event)) return true
                vm.toggleControls()
                return true
            }
        })
        vm.attach(EpubEngine(book, pages, atEnd, lifecycleScope, animate))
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
        fun intent(context: Context, bookId: Long) = Intent(context, ReaderActivity::class.java).putExtra(BOOK, bookId)
    }
}

/** True to go on, false to go back, null when the key should change the volume as usual. */
fun volumeTurn(key: Int, on: Boolean, panel: Panel): Boolean? = when {
    !on || panel != Panel.NONE -> null
    key == KeyEvent.KEYCODE_VOLUME_DOWN -> true
    key == KeyEvent.KEYCODE_VOLUME_UP -> false
    else -> null
}
