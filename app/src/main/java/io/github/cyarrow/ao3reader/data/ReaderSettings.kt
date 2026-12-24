package io.github.cyarrow.ao3reader.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import io.github.cyarrow.ao3reader.ao3.SearchQuery
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
enum class ReadingMode { Scroll, Paged }

@Serializable
enum class ReaderTheme { Light, Paper, Green, Dark, Black }

/** App-wide (non-reader) appearance. */
@Serializable
enum class AppThemeMode { System, Light, Dark }

@Serializable
enum class AppAccent { Ao3Red, Forest, Indigo, Wisteria, Amber, Rose }

@Serializable
data class ReaderSettings(
    val mode: ReadingMode = ReadingMode.Scroll,
    val fontId: String = "noto_serif_tc",
    val fontSize: Float = 19f,
    val fontWeight: Int = 400,
    val lineHeight: Float = 1.8f,
    /** Space between paragraphs, in multiples of the font size. */
    val paragraphSpacing: Float = 0.9f,
    val horizontalMargin: Int = 22,
    val indent: Boolean = true,
    val justify: Boolean = true,
    val theme: ReaderTheme = ReaderTheme.Paper,
    val convertMode: ConvertMode = ConvertMode.Auto,
    val taiwanPhrases: Boolean = false,
    val keepScreenOn: Boolean = true,
    val volumeKeys: Boolean = true,
    val tapToTurn: Boolean = true,
    val showNotes: Boolean = true,
    /** Screen brightness 0..1, or negative to follow the system. */
    val brightness: Float = -1f,
    val tapHintShown: Boolean = false,
    /** Slide animation when turning pages by tap or volume key (swiping always follows the finger). */
    val pageAnimation: Boolean = true,
    /** Translation engine id: "mlkit" (on-device) or "deepl". */
    val translationEngine: String = "mlkit",
    val appThemeMode: AppThemeMode = AppThemeMode.System,
    val appAccent: AppAccent = AppAccent.Ao3Red,
    /** Android 12+: take colors from the wallpaper (Material You) instead of [appAccent]. */
    val dynamicColor: Boolean = false,
)

private val Context.readerStore by preferencesDataStore(name = "reader")

/** Reader settings and the last search, stored as JSON in DataStore. */
class ReaderPreferences(private val context: Context) {
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }
    private val settingsKey = stringPreferencesKey("reader_settings")
    private val searchKey = stringPreferencesKey("last_search")

    val settings: Flow<ReaderSettings> = context.readerStore.data.map { prefs ->
        prefs[settingsKey]?.let { runCatching { json.decodeFromString<ReaderSettings>(it) }.getOrNull() }
            ?: ReaderSettings()
    }

    suspend fun update(transform: (ReaderSettings) -> ReaderSettings) {
        context.readerStore.edit { prefs ->
            val current = prefs[settingsKey]?.let { runCatching { json.decodeFromString<ReaderSettings>(it) }.getOrNull() }
                ?: ReaderSettings()
            prefs[settingsKey] = json.encodeToString(ReaderSettings.serializer(), transform(current))
        }
    }

    val lastSearch: Flow<SearchQuery> = context.readerStore.data.map { prefs ->
        prefs[searchKey]?.let { runCatching { json.decodeFromString<SearchQuery>(it) }.getOrNull() } ?: SearchQuery()
    }

    suspend fun saveSearch(query: SearchQuery) {
        context.readerStore.edit { it[searchKey] = json.encodeToString(SearchQuery.serializer(), query) }
    }

    private val recentKey = stringPreferencesKey("recent_searches")

    /** Most recent distinct searches, newest first (filters and sort are kept). */
    val recentSearches: Flow<List<SearchQuery>> = context.readerStore.data.map { prefs ->
        prefs[recentKey]?.let { runCatching { json.decodeFromString<List<SearchQuery>>(it) }.getOrNull() } ?: emptyList()
    }

    suspend fun addRecentSearch(query: SearchQuery) {
        if (query.isBrowse) return
        context.readerStore.edit { prefs ->
            val current = prefs[recentKey]?.let { runCatching { json.decodeFromString<List<SearchQuery>>(it) }.getOrNull() } ?: emptyList()
            val next = (listOf(query) + current.filter { it != query }).take(10)
            prefs[recentKey] = json.encodeToString(next)
        }
    }

    suspend fun clearRecentSearches() {
        context.readerStore.edit { it.remove(recentKey) }
    }
}
