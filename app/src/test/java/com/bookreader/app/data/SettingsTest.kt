package com.bookreader.app.data

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.bookreader.app.ui.PageTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SettingsTest {
    @get:Rule
    val folder = TemporaryFolder()

    private suspend fun <R> withStore(use: suspend (androidx.datastore.core.DataStore<androidx.datastore.preferences.core.Preferences>) -> R): R {
        val job = Job()
        val store = PreferenceDataStoreFactory.create(scope = CoroutineScope(Dispatchers.IO + job)) { File(folder.root, "s.preferences_pb") }
        return use(store).also { job.cancelAndJoin() }
    }

    @Test
    fun `settings and look survive closing the app`() = runBlocking {
        val changed = AppSettings(opensOnGrid = true, volumeKeys = false, folders = listOf("content://x"), look = Look(size = 24, theme = PageTheme.SEPIA, brightness = 0.3f))
        withStore { Settings(it).update { changed } }
        assertEquals(changed, withStore { Settings(it).flow.first() })
    }

    @Test
    fun `a damaged look falls back without losing the folder`() = runBlocking {
        withStore { store ->
            Settings(store).update { it.copy(folders = listOf("content://x"), look = Look(size = 28)) }
            store.edit { it[stringPreferencesKey("look")] = "{broken" }
            assertEquals(AppSettings(folders = listOf("content://x")), Settings(store).flow.first())
        }
    }

    @Test
    fun `a look from a newer version keeps what it can`() {
        assertEquals(Look(size = 22), Look.fromJson("""{"size":22,"font":"COMIC","sparkle":true}"""))
        assertNull(Look.fromJson("nonsense"))
        assertNull(Look.fromJson(null))
    }
}
