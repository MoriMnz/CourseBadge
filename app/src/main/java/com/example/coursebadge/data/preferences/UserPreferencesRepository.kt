package com.example.coursebadge.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

// Requirement 2: Jetpack DataStore Preferences

// The two settings that survive the app being closed. Grouping them in one
// small class means the ViewModel combines a single flow instead of one per
// key, and adding a third setting later doesn't change any signature.
data class UserPreferences(
    val overridePrereqs: Boolean = false,
    val searchQuery: String = ""
)

// An interface, not just the implementation, so the unit tests can hand the
// ViewModel a plain in-memory version instead of touching the filesystem.
interface UserPreferencesRepository {

    val preferences: Flow<UserPreferences>

    suspend fun setOverridePrereqs(enabled: Boolean)

    suspend fun setSearchQuery(query: String)
}

// One DataStore per app, created by this property delegate on the Context.
// It is declared at the top level on purpose, the delegate enforces that a
// given file is only opened once, and a second instance over the same file
// would throw at runtime.
private val Context.userPreferencesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "user_preferences"
)

// DataStore replaces SharedPreferences. The two differences that matter here:
// reads come back as a Flow instead of a blocking get, and writes are suspend
// functions handled on a background dispatcher, so nothing touches disk on the
// main thread.
class DataStoreUserPreferencesRepository(
    private val dataStore: DataStore<Preferences>
) : UserPreferencesRepository {

    // Convenience constructor so callers just pass the application Context
    constructor(context: Context) : this(context.applicationContext.userPreferencesDataStore)

    // Requirement 2: exposed as an observable Flow. Collecting this gives the
    // stored values immediately and then a new value every time one is written,
    // from anywhere in the app.
    override val preferences: Flow<UserPreferences> = dataStore.data
        // A corrupt or unreadable file throws IOException into the flow, which
        // would kill the collector and freeze the screen. Falling back to empty
        // preferences means the app opens with defaults instead of breaking.
        .catch { cause ->
            if (cause is IOException) emit(emptyPreferences()) else throw cause
        }
        .map { prefs ->
            UserPreferences(
                overridePrereqs = prefs[Keys.OVERRIDE_PREREQS] ?: false,
                searchQuery = prefs[Keys.SEARCH_QUERY].orEmpty()
            )
        }

    // edit() reads, applies the change and writes atomically, so two concurrent
    // writes can't lose each other the way SharedPreferences.apply() could.
    override suspend fun setOverridePrereqs(enabled: Boolean) {
        dataStore.edit { prefs -> prefs[Keys.OVERRIDE_PREREQS] = enabled }
    }

    override suspend fun setSearchQuery(query: String) {
        dataStore.edit { prefs -> prefs[Keys.SEARCH_QUERY] = query }
    }

    // Typed keys. The type is part of the key, so reading a Boolean with a
    // String key is a compile error instead of a ClassCastException at runtime,
    // which is the main thing DataStore fixes about SharedPreferences.
    private object Keys {
        val OVERRIDE_PREREQS = booleanPreferencesKey("override_prereqs")
        val SEARCH_QUERY = stringPreferencesKey("search_query")
    }
}
