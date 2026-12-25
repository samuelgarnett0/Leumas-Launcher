package com.leumas.launcher.data.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.store by preferencesDataStore("settings")

data class LauncherSettings(
    val steamGridDbKey: String = "",
    val googleKey: String = "",
    val googleCx: String = "",
    /** Chosen by hand; blank means find it automatically. */
    val nuvioPackage: String = "",
    val meeTubePackage: String = "",
    /** The fork's exported backup file (a content:// link we may read again later). */
    val nuvioBackupUri: String = "",
    /** Tells a newly exported backup from the one already read. */
    val nuvioBackupStamp: Int = 0,
    val leagues: Set<String> = setOf("soccer/eng.1", "soccer/uefa.champions", "racing/f1", "mma/ufc"),
    val hideScores: Boolean = false,
    /** Open an app on the first tap on the big screen too, instead of showing it in the hero first. */
    val oneTapLaunch: Boolean = false,
    val welcomed: Boolean = false,
)

class SettingsStore(private val context: Context) {
    private object K {
        val sgdb = stringPreferencesKey("steamgriddb_key")
        val gKey = stringPreferencesKey("google_key")
        val gCx = stringPreferencesKey("google_cx")
        val nuvio = stringPreferencesKey("nuvio_package")
        val meetube = stringPreferencesKey("meetube_package")
        val backup = stringPreferencesKey("nuvio_backup_uri")
        val stamp = androidx.datastore.preferences.core.intPreferencesKey("nuvio_backup_stamp")
        val leagues = stringSetPreferencesKey("leagues")
        val hideScores = booleanPreferencesKey("hide_scores")
        val oneTap = booleanPreferencesKey("one_tap")
        val welcomed = booleanPreferencesKey("welcomed")
    }

    val settings: Flow<LauncherSettings> = context.store.data.map(::read)

    suspend fun current(): LauncherSettings = settings.first()

    private fun read(p: Preferences): LauncherSettings {
        val d = LauncherSettings()
        return LauncherSettings(
            steamGridDbKey = p[K.sgdb] ?: d.steamGridDbKey,
            googleKey = p[K.gKey] ?: d.googleKey,
            googleCx = p[K.gCx] ?: d.googleCx,
            nuvioPackage = p[K.nuvio] ?: d.nuvioPackage,
            meeTubePackage = p[K.meetube] ?: d.meeTubePackage,
            nuvioBackupUri = p[K.backup] ?: d.nuvioBackupUri,
            nuvioBackupStamp = p[K.stamp] ?: d.nuvioBackupStamp,
            leagues = p[K.leagues] ?: d.leagues,
            hideScores = p[K.hideScores] ?: d.hideScores,
            oneTapLaunch = p[K.oneTap] ?: d.oneTapLaunch,
            welcomed = p[K.welcomed] ?: d.welcomed,
        )
    }

    suspend fun update(change: (LauncherSettings) -> LauncherSettings) {
        context.store.edit { p ->
            val s = change(read(p))
            p[K.sgdb] = s.steamGridDbKey.trim()
            p[K.gKey] = s.googleKey.trim()
            p[K.gCx] = s.googleCx.trim()
            p[K.nuvio] = s.nuvioPackage
            p[K.meetube] = s.meeTubePackage
            p[K.backup] = s.nuvioBackupUri
            p[K.stamp] = s.nuvioBackupStamp
            p[K.leagues] = s.leagues
            p[K.hideScores] = s.hideScores
            p[K.oneTap] = s.oneTapLaunch
            p[K.welcomed] = s.welcomed
        }
    }
}
