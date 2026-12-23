package com.bookreader.app

import com.bookreader.app.library.cutOff
import com.bookreader.app.data.shownTheme
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.MutableStateFlow
import android.content.res.Configuration
import android.content.ComponentCallbacks
import com.bookreader.app.widgets.keepWidgetsFresh
import com.bookreader.app.library.tidyName
import com.bookreader.app.data.BookFormat
import com.bookreader.app.pdftext.TextVersions
import com.bookreader.app.data.Backups
import android.app.Application
import android.content.Context
import android.util.Log
import androidx.datastore.core.handlers.ReplaceFileCorruptionHandler
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.preferencesDataStore
import com.bookreader.app.data.BookDatabase
import com.bookreader.app.data.Settings
import com.bookreader.app.importing.BookInspector
import com.bookreader.app.importing.Importer
import com.bookreader.app.importing.PickedFolders
import com.bookreader.app.ui.Palette
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val Context.settingsStore by preferencesDataStore("settings", ReplaceFileCorruptionHandler { emptyPreferences() })

class App : Application() {
    /** Work that must finish even when its window closes: imports and saving the reading position. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> Log.e("BookReader", "Background work failed", e) })
    val settings by lazy { Settings(settingsStore) }
    val inspector by lazy { BookInspector(this) }
    val books by lazy { BookDatabase.open(this).books() }
    val backups by lazy { Backups(this, books, settings) }
    val texts by lazy { TextVersions(this, inspector, scope) }
    val importer by lazy {
        Importer(this, books, inspector::inspect, PickedFolders(this), folders = { settings.flow.first().folders })
    }

    override fun onCreate() {
        super.onCreate()
        scope.launch { importer.cleanUp(); tidyNames() }
        scope.launch { keepWidgetsFresh() }
        // shortcut: a light theme shows a moment of dark while this loads; store it in SharedPreferences if that bothers people
        val night = MutableStateFlow(resources.configuration.isNight())
        registerComponentCallbacks(object : ComponentCallbacks {
            override fun onConfigurationChanged(changed: Configuration) { night.value = changed.isNight() }
            @Deprecated("Deprecated in Java") override fun onLowMemory() {}
        })
        scope.launch(Dispatchers.Main) { combine(settings.flow, night) { it, dark -> it.shownTheme(dark) }.collect { Palette.theme = it } }
    }
}

/** Once, for books added before file names were turned into proper ones. */
private suspend fun App.tidyNames() {
    if (!settings.flow.first().namesTidied) {
        for (book in books.everything()) if (book.format == BookFormat.PDF && book.author == null) {
            val name = tidyName(book.title)
            if (name.title != book.title) books.saveName(book.id, name.title, name.author)
        }
        settings.update { it.copy(namesTidied = true) }
    }
    if (settings.flow.first().titlesCut) return
    for (book in books.everything()) if (book.format == BookFormat.PDF) {
        val title = cutOff(book.title)
        if (title != book.title) books.saveName(book.id, title, book.author)
    }
    settings.update { it.copy(titlesCut = true) }
}

private fun Configuration.isNight() = uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

val Context.app get() = applicationContext as App
