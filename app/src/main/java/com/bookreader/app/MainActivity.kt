package com.bookreader.app

import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.core.tween
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.Looper
import android.webkit.WebView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts.OpenDocument
import androidx.activity.result.contract.ActivityResultContracts.OpenDocumentTree
import androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.bookreader.app.data.AppSettings
import com.bookreader.app.data.Book
import com.bookreader.app.importing.AddBooksScreen
import com.bookreader.app.importing.FirstOpenScreen
import com.bookreader.app.library.AllBooksScreen
import com.bookreader.app.library.BookDetailsScreen
import com.bookreader.app.library.LibraryScreen
import com.bookreader.app.library.LibraryPages
import com.bookreader.app.library.LibrarySearchScreen
import com.bookreader.app.library.forCarousel
import com.bookreader.app.reader.ReaderActivity
import com.bookreader.app.ui.BookReaderTheme
import com.bookreader.app.ui.Glyph
import com.bookreader.app.ui.Palette
import com.bookreader.app.ui.Type
import com.bookreader.app.you.GeneralLookScreen
import com.bookreader.app.you.LicencesScreen
import com.bookreader.app.you.YouScreen
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

private const val CAROUSEL_BOOKS = 7
private val BOOK_FILES = arrayOf("application/epub+zip", "application/pdf", "application/octet-stream")

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        // The first page of the first book waits for Android's page engine, so start it while nothing else is happening.
        Looper.myQueue().addIdleHandler { runCatching { WebView(applicationContext).destroy() }; false }
        setContent {
            BookReaderTheme {
                val books by app.books.all().collectAsStateWithLifecycle(null)
                val settings by app.settings.flow.collectAsStateWithLifecycle(null)
                LaunchedEffect(Palette.theme) {
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        isAppearanceLightStatusBars = Palette.theme.light
                        isAppearanceLightNavigationBars = Palette.theme.light
                    }
                }
                Box(Modifier.fillMaxSize().background(Palette.bg)) {
                    // Blank for the moment it takes to load, rather than flashing "add your first book".
                    Windows(books ?: return@Box, settings ?: return@Box)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        app.scope.launch { app.importer.checkFolders(show = false) }
    }

    private fun adding(job: suspend () -> Unit) { app.scope.launch(start = CoroutineStart.UNDISPATCHED) { app.importer.adding(job) } }

    private fun change(change: (AppSettings) -> AppSettings) { app.scope.launch(start = CoroutineStart.UNDISPATCHED) { app.settings.update(change) } }

    @Composable
    private fun Windows(books: List<Book>, settings: AppSettings) {
        val nav = rememberNavController()
        val folder = rememberLauncherForActivityResult(OpenDocumentTree()) { uri ->
            if (uri != null) {
                contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                nav.navigate("add") { launchSingleTop = true }
                adding {
                    app.settings.update { it.copy(folders = (it.folders + uri.toString()).distinct()) }
                    app.importer.checkFolders()
                }
            }
        }
        val files = rememberLauncherForActivityResult(OpenMultipleDocuments()) { uris ->
            if (uris.isNotEmpty()) {
                nav.navigate("add") { launchSingleTop = true }
                adding { app.importer.addFiles(uris) }
            }
        }
        val chooseFolder = { folder.launch(null) }
        val chooseFiles = { files.launch(BOOK_FILES) }
        val read = { book: Book -> startActivity(ReaderActivity.intent(this, book.id)) }
        val details = { book: Book -> nav.navigate("book/${book.id}") }
        val add = { app.importer.startAfresh(); nav.navigate("add") }
        val search = { nav.navigate("search") }
        // One tap reads. A book whose file is gone goes to the page that can find it.
        val open = { book: Book -> if (book.missing) details(book) else read(book) }
        val pages = rememberPagerState { 2 }
        val scope = rememberCoroutineScope()
        val route = nav.currentBackStackEntryAsState().value?.destination?.route

        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            NavHost(nav, "library", Modifier.weight(1f), enterTransition = { fadeIn(tween(120)) }, exitTransition = { fadeOut(tween(120)) }) {
                composable("library") {
                    val recent = remember(books) { books.forCarousel().take(CAROUSEL_BOOKS) }
                    val all = @Composable { AllBooksScreen(books, settings.sort, { sort -> change { it.copy(sort = sort) } }, read, details, search, add) }
                    when {
                        books.isEmpty() -> FirstOpenScreen(chooseFolder, chooseFiles)
                        settings.opensOnGrid -> all()
                        else -> LibraryPages(pages, { LibraryScreen(recent, books.size, read, details, { scope.launch { pages.animateScrollToPage(1) } }, search, add) }, all)
                    }
                }
                composable("search") { LibrarySearchScreen(books, open) { nav.popBackStack() } }
                composable("book/{id}", listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                    val book = books.firstOrNull { it.id == entry.arguments?.getLong("id") }
                    if (book != null) Details(book, { read(book) }) { nav.popBackStack() }
                }
                composable("add") {
                    val items by app.importer.items.collectAsStateWithLifecycle()
                    val busy by app.importer.looking.collectAsStateWithLifecycle()
                    AddBooksScreen(items, busy, chooseFolder, chooseFiles, { nav.popBackStack("library", false) }) { nav.popBackStack() }
                }
                composable("you") { YouScreen(settings, ::change, { nav.navigate("look") }) { nav.navigate("licences") } }
                composable("look") { GeneralLookScreen(settings, ::change) { nav.popBackStack() } }
                composable("licences") { LicencesScreen { nav.popBackStack() } }
            }
            if (books.isNotEmpty() && route in listOf("library", "you")) {
                Tabs(route == "you", { if (route == "you") nav.popBackStack("library", false) else scope.launch { pages.animateScrollToPage(0) } }) {
                    nav.navigate("you") { popUpTo("library"); launchSingleTop = true }
                }
            }
        }
    }

    @Composable
    private fun Details(book: Book, onRead: () -> Unit, onBack: () -> Unit) {
        var wrong by rememberSaveable(book.id) { mutableStateOf(false) }
        val find = rememberLauncherForActivityResult(OpenDocument()) { uri: Uri? ->
            if (uri != null) app.scope.launch { wrong = !app.importer.relink(book, uri) }
        }
        BookDetailsScreen(book, wrong, onRead, { find.launch(BOOK_FILES) }, { onBack(); app.scope.launch { app.importer.remove(book) } }, onBack)
    }
}

@Composable
private fun Tabs(you: Boolean, onLibrary: () -> Unit, onYou: () -> Unit) = Column {
    HorizontalDivider(color = Palette.line)
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        listOf(Triple(R.string.library, Glyph.BOOKS, onLibrary), Triple(R.string.you, Glyph.PERSON, onYou)).forEachIndexed { i, (name, glyph, go) ->
            val on = (i == 1) == you
            val tint = if (on) Palette.accent else Palette.quiet
            Column(
                Modifier.weight(1f).selectable(on, role = Role.Tab, onClick = go).heightIn(min = 64.dp),
                Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
            ) {
                Glyph(glyph, null, tint = tint)
                Text(stringResource(name), style = Type.tiny, color = tint)
            }
        }
    }
}
