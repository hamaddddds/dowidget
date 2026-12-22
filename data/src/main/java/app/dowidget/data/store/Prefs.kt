package app.dowidget.data.store

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore

private val Context.doPrefsStore: DataStore<Preferences> by preferencesDataStore(name = "dowidget")

/** The single DataStore of the app (one JSON blob per key). */
internal fun Context.doPrefs(): DataStore<Preferences> = applicationContext.doPrefsStore
