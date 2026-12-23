package com.bookreader.app.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import com.bookreader.app.ui.AppTheme
import com.bookreader.app.ui.PageTheme
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.json.Json

/** What a tap on one side of the page does. The middle always shows the controls, so there is always a way out. */
enum class TapAction { BACK, NEXT, CONTROLS, NOTHING }
enum class BookSort { RECENT, TITLE, AUTHOR, ADDED }
enum class BookFont { LITERATA, NEWSREADER, INSTRUMENT_SERIF, FIGTREE, OPEN_DYSLEXIC }

/** The theme to show while the phone is in dark mode or not. */
fun AppSettings.shownTheme(night: Boolean) = if (!matchPhone) theme else if (night) nightTheme else dayTheme

/** Picking a theme: with Match phone on, it fills the slot of its own kind. */
fun AppSettings.pick(to: AppTheme) = if (to.light) copy(theme = to, dayTheme = to) else copy(theme = to, nightTheme = to)

/** How a page looks. Brightness is null while it follows the phone. */
@Serializable
data class Look(
    val size: Int = 19,
    val theme: PageTheme = PageTheme.LIGHT,
    val font: BookFont = BookFont.LITERATA,
    val scroll: Boolean = false,
    val margins: Float = 1f,
    val lineSpacing: Float = 1.6f,
    val paragraphSpacing: Float = 0f,
    val brightness: Float? = null,
    val justify: Boolean = false,
    val splitWords: Boolean = true,
    /** Whether the pages of a PDF scroll. Null until chosen: they then move the way text does. */
    val scrollPages: Boolean? = null,
) {
    val pagesScroll get() = scrollPages ?: scroll

    fun toJson(): String = json.encodeToString(serializer(), this)

    companion object {
        fun fromJson(text: String?): Look? = text?.let { runCatching { json.decodeFromString(serializer(), it) }.getOrNull() }
    }
}

@Serializable
data class AppSettings(
    val opensOnGrid: Boolean = false,
    val volumeKeys: Boolean = true,
    val keepScreenOn: Boolean = true,
    val animateTurns: Boolean = true,
    val theme: AppTheme = AppTheme.MIDNIGHT,
    /** Light in the day and dark at night, as the phone is set, using the two themes below. */
    val matchPhone: Boolean = false,
    val dayTheme: AppTheme = AppTheme.PAPER,
    val nightTheme: AppTheme = AppTheme.MIDNIGHT,
    val sort: BookSort = BookSort.RECENT,
    val folders: List<String> = emptyList(),
    val leftTap: TapAction = TapAction.BACK,
    val rightTap: TapAction = TapAction.NEXT,
    val swipeUpNotes: Boolean = true,
    val edgeBrightness: Boolean = true,
    val countStreaks: Boolean = true,
    /** All books as shelves by genre instead of one grid. */
    val shelves: Boolean = false,
    /** Eye comfort: how warm the page is made, from 0 to 1, whether only in the evening, and minutes between reminders to look up. */
    val warmth: Float = 0f,
    val warmEvenings: Boolean = true,
    val breakEvery: Int = 0,
    /** Names of books added before names were tidied have been tidied too. */
    val namesTidied: Boolean = false,
    val titlesCut: Boolean = false,
    /** The file the reader chose for backups, and when it was last written. */
    val backupUri: String? = null,
    val backedUpAt: Long = 0,
    @Transient val look: Look = Look(),
)

private val json = Json { ignoreUnknownKeys = true; coerceInputValues = true }
private val APP = stringPreferencesKey("app")
private val LOOK = stringPreferencesKey("look")

class Settings(private val store: DataStore<Preferences>) {
    val flow: Flow<AppSettings> = store.data.map(::read)

    suspend fun update(change: (AppSettings) -> AppSettings) {
        store.edit {
            val next = change(read(it))
            it[APP] = json.encodeToString(AppSettings.serializer(), next)
            it[LOOK] = next.look.toJson()
        }
    }

    // Kept apart, so a damaged look cannot take the folder setting with it.
    private fun read(stored: Preferences): AppSettings =
        (stored[APP]?.let { runCatching { json.decodeFromString(AppSettings.serializer(), it) }.getOrNull() } ?: AppSettings())
            .copy(look = Look.fromJson(stored[LOOK]) ?: Look())
}
