package com.bookreader.app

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
        scope.launch { importer.cleanUp() }
        // shortcut: a light theme shows a moment of dark while this loads; store it in SharedPreferences if that bothers people
        scope.launch(Dispatchers.Main) { settings.flow.collect { Palette.theme = it.theme } }
    }
}

val Context.app get() = applicationContext as App
