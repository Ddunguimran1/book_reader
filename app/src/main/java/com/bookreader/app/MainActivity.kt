package com.bookreader.app

import com.bookreader.app.you.ThemeScreen
import com.bookreader.app.you.FinishedScreen
import com.bookreader.app.notes.toggleCheck
import com.bookreader.app.widgets.widgetFacts
import com.bookreader.app.widgets.WidgetsScreen
import com.bookreader.app.you.EyesScreen
import com.bookreader.app.library.ownGenres
import com.bookreader.app.library.shelfName
import com.bookreader.app.library.shelf
import com.bookreader.app.library.SortScreen
import com.bookreader.app.library.Shelves
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.time.LocalDate
import com.bookreader.app.you.TapsScreen
import com.bookreader.app.you.StatsScreen
import com.bookreader.app.you.BackupScreen
import com.bookreader.app.notes.ReviewScreen
import com.bookreader.app.notes.NotesScreen
import com.bookreader.app.notes.ExportScreen
import com.bookreader.app.notes.BookNotesScreen
import com.bookreader.app.data.Note
import androidx.activity.result.contract.ActivityResultContracts.CreateDocument
import android.widget.Toast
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
private val TABS = listOf("library", "notes", "you")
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
        val notes by app.books.notes().collectAsStateWithLifecycle(emptyList())
        val days by app.books.days().collectAsStateWithLifecycle(emptyList())
        val everything by app.books.watchEverything().collectAsStateWithLifecycle(books)
        val today = LocalDate.now().toEpochDay()
        val openNote = { note: Note ->
            val book = books.firstOrNull { it.id == note.bookId }
            if (book != null) if (book.missing) details(book) else startActivity(ReaderActivity.intent(this, note))
        }
        val pages = rememberPagerState { 2 }
        val scope = rememberCoroutineScope()
        val route = nav.currentBackStackEntryAsState().value?.destination?.route

        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            NavHost(nav, "library", Modifier.weight(1f), enterTransition = { fadeIn(tween(120)) }, exitTransition = { fadeOut(tween(120)) }) {
                composable("library") {
                    val recent = remember(books) { books.forCarousel().take(CAROUSEL_BOOKS) }
                    val all = @Composable { AllBooksScreen(books, settings.sort, { sort -> change { it.copy(sort = sort) } }, read, details, search, add, byGenre = settings.shelves, onByGenre = { on -> change { it.copy(shelves = on) } }) {
                        Shelves(books, open, details, { nav.navigate("genre/${Uri.encode(it)}") }) { nav.navigate("sort") }
                    } }
                    when {
                        books.isEmpty() -> FirstOpenScreen(chooseFolder, chooseFiles)
                        settings.opensOnGrid -> all()
                        else -> LibraryPages(pages, { LibraryScreen(recent, books.size, read, details, { scope.launch { pages.animateScrollToPage(1) } }, search, add) }, all)
                    }
                }
                composable("genre/{shelf}") { entry ->
                    val shelf = entry.arguments?.getString("shelf")
                    val here = remember(books, shelf) { books.filter { it.shelf == shelf } }
                    // Its last book was moved to another shelf.
                    if (here.isEmpty()) LaunchedEffect(Unit) { nav.popBackStack() }
                    else {
                        val both = rememberPagerState { 2 }
                        val name = shelfName(shelf)
                        LibraryPages(
                            both,
                            { LibraryScreen(remember(here) { here.forCarousel().take(CAROUSEL_BOOKS) }, here.size, read, details, { scope.launch { both.animateScrollToPage(1) } }, search, add, name) { nav.popBackStack() } },
                        ) { AllBooksScreen(here, settings.sort, { sort -> change { it.copy(sort = sort) } }, read, details, search, add, name) }
                    }
                }
                composable("sort") { SortScreen(books, { book, shelf -> app.scope.launch { app.books.saveGenre(book.id, shelf) } }) { nav.popBackStack() } }
                composable("search") { LibrarySearchScreen(books, open) { nav.popBackStack() } }
                composable("book/{id}", listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                    val book = books.firstOrNull { it.id == entry.arguments?.getLong("id") }
                    if (book != null) Details(book, books.ownGenres(), { read(book) }) { nav.popBackStack() }
                }
                composable("add") {
                    val items by app.importer.items.collectAsStateWithLifecycle()
                    val busy by app.importer.looking.collectAsStateWithLifecycle()
                    AddBooksScreen(items, busy, chooseFolder, chooseFiles, { nav.popBackStack("library", false) }) { nav.popBackStack() }
                }
                composable("notes") {
                    NotesScreen(notes, everything, today, { nav.navigate("review") }, { id -> nav.navigate("notes/$id") }) { nav.navigate("export") }
                }
                composable("notes/{id}", listOf(navArgument("id") { type = NavType.LongType })) { entry ->
                    val id = entry.arguments?.getLong("id")
                    val book = everything.firstOrNull { it.id == id }
                    if (book != null) BookNotesScreen(book, notes.filter { it.bookId == id }, openNote.takeUnless { book.removed }, { note, line -> app.scope.launch { app.books.update(note.copy(text = toggleCheck(note.text, line), changedAt = System.currentTimeMillis())) } }) { nav.popBackStack() }
                }
                composable("review") {
                    ReviewScreen(notes, everything, today, { note, gap -> app.scope.launch { app.books.saveReview(note.id, today, gap) } }, openNote) { nav.popBackStack() }
                }
                composable("export") {
                    ExportScreen(notes, everything, { to, text -> write(to, text) }) { nav.popBackStack() }
                }
                composable("you") { YouScreen(settings, days, everything.count { it.finishedAt != null }, ::change) { nav.navigate(it) } }
                composable("finished") { FinishedScreen(everything, days, notes, { details(it) }) { nav.popBackStack() } }
                composable("stats") { StatsScreen(days, everything, settings, ::change) { nav.popBackStack() } }
                composable("theme") { ThemeScreen(settings, ::change) { nav.popBackStack() } }
                composable("eyes") { EyesScreen(settings, ::change) { nav.popBackStack() } }
                composable("widgets") { WidgetsScreen({ widgetFacts(app) }) { nav.popBackStack() } }
                composable("taps") { TapsScreen(settings, ::change) { nav.popBackStack() } }
                composable("backup") { BackupWindow(settings) { nav.popBackStack() } }
                composable("look") { GeneralLookScreen(settings, ::change) { nav.popBackStack() } }
                composable("licences") { LicencesScreen { nav.popBackStack() } }
            }
            // Someone with no books yet can still reach a backup to restore.
            if (route in TABS && (books.isNotEmpty() || everything.isNotEmpty() || route != "notes")) Tabs(route) { to ->
                when {
                    to != "library" -> nav.navigate(to) { popUpTo("library"); launchSingleTop = true }
                    route == "library" -> scope.launch { pages.animateScrollToPage(0) }
                    else -> nav.popBackStack("library", false)
                }
            }
        }
    }

    private fun write(to: Uri, text: String) {
        app.scope.launch(Dispatchers.IO) {
            val ok = runCatching { contentResolver.openOutputStream(to, "wt")!!.use { it.write(text.toByteArray()) } }.isSuccess
            withContext(Dispatchers.Main) { Toast.makeText(app, if (ok) R.string.saved else R.string.save_failed, Toast.LENGTH_LONG).show() }
        }
    }

    @Composable
    private fun BackupWindow(settings: AppSettings, onBack: () -> Unit) {
        var message by rememberSaveable { mutableStateOf<Int?>(null) }
        val save = rememberLauncherForActivityResult(CreateDocument("application/json")) { to ->
            if (to != null) {
                // Without this the file could be written only now, not again later. Some places do not offer it.
                runCatching { contentResolver.takePersistableUriPermission(to, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION) }
                app.scope.launch(Dispatchers.Main) { message = if (app.backups.save(to)) R.string.saved else R.string.save_failed }
            }
        }
        val restore = rememberLauncherForActivityResult(OpenDocument()) { from ->
            if (from != null) app.scope.launch(Dispatchers.Main) {
                message = if (app.backups.restore(from)) R.string.restored else R.string.not_a_backup
                app.importer.checkFolders(show = false)
            }
        }
        val name = stringResource(R.string.backup_file)
        BackupScreen(settings, message?.let { stringResource(it) }, { save.launch(name) }, { restore.launch(arrayOf("application/json", "application/octet-stream", "text/plain")) }, {
            message = null
            change { it.copy(backupUri = null) }
        }, onBack)
    }

    @Composable
    private fun Details(book: Book, own: List<String>, onRead: () -> Unit, onBack: () -> Unit) {
        var wrong by rememberSaveable(book.id) { mutableStateOf(false) }
        val find = rememberLauncherForActivityResult(OpenDocument()) { uri: Uri? ->
            if (uri != null) app.scope.launch { wrong = !app.importer.relink(book, uri) }
        }
        BookDetailsScreen(book, wrong, onRead, { find.launch(BOOK_FILES) }, { onBack(); app.scope.launch { app.importer.remove(book); app.texts.forget(book) } }, onBack, own, { app.scope.launch { app.books.saveGenre(book.id, it) } }, onName = { title, author -> app.scope.launch { app.books.saveName(book.id, title, author) } }, onFinished = { on -> app.scope.launch { app.books.setFinished(book.id, if (on) System.currentTimeMillis() else null) } })
    }
}

@Composable
private fun Tabs(at: String?, onGo: (String) -> Unit) = Column {
    HorizontalDivider(color = Palette.line)
    Row(Modifier.fillMaxWidth().selectableGroup()) {
        listOf(R.string.library to Glyph.BOOKS, R.string.notes to Glyph.NOTE, R.string.you to Glyph.PERSON).forEachIndexed { i, (name, glyph) ->
            val on = at == TABS[i]
            val tint = if (on) Palette.accent else Palette.quiet
            Column(
                Modifier.weight(1f).selectable(on, role = Role.Tab) { onGo(TABS[i]) }.heightIn(min = 64.dp),
                Arrangement.spacedBy(4.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
            ) {
                Glyph(glyph, null, tint = tint)
                Text(stringResource(name), style = Type.tiny, color = tint)
            }
        }
    }
}
