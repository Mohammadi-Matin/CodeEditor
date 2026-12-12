package com.codeeditor.settings

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import java.io.IOException

enum class ThemeMode(val label: String) { DARK("Dark"), LIGHT("Light"), SYSTEM("System") }

enum class EditorFont(val label: String) {
    JETBRAINS_MONO("JetBrains Mono"),
    SYSTEM_MONO("System monospace")
}

data class AppSettings(
    val theme: ThemeMode = ThemeMode.DARK,
    val fontSize: Int = 14,
    val font: EditorFont = EditorFont.JETBRAINS_MONO,
    val tabSize: Int = 4,
    val wordWrap: Boolean = false,
    val lineNumbers: Boolean = true,
    val autoIndent: Boolean = true,
    val autoClose: Boolean = true,
    val syntaxHighlight: Boolean = true,
    val defaultSaveLocation: String = "",
    val defaultSaveLocationName: String = "",
    val remoteUrl: String = "https://ce.judge0.com",
    val remoteHeaders: String = ""
)

object SettingsKeys {
    val THEME = stringPreferencesKey("theme")
    val FONT_SIZE = intPreferencesKey("font_size")
    val FONT = stringPreferencesKey("font")
    val TAB_SIZE = intPreferencesKey("tab_size")
    val WORD_WRAP = booleanPreferencesKey("word_wrap")
    val LINE_NUMBERS = booleanPreferencesKey("line_numbers")
    val AUTO_INDENT = booleanPreferencesKey("auto_indent")
    val AUTO_CLOSE = booleanPreferencesKey("auto_close")
    val SYNTAX = booleanPreferencesKey("syntax_highlight")
    val DEFAULT_LOCATION = stringPreferencesKey("default_save_location")
    val DEFAULT_LOCATION_NAME = stringPreferencesKey("default_save_location_name")
    val REMOTE_URL = stringPreferencesKey("remote_url")
    val REMOTE_HEADERS = stringPreferencesKey("remote_headers")
}

private val Context.settingsStore by preferencesDataStore(name = "settings")

class SettingsRepository(private val context: Context) {

    val settings: Flow<AppSettings> = context.settingsStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { p -> p.toSettings() }

    suspend fun <T> set(key: Preferences.Key<T>, value: T) {
        context.settingsStore.edit { it[key] = value }
    }

    private fun Preferences.toSettings(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            theme = this[SettingsKeys.THEME]?.let { n -> ThemeMode.values().firstOrNull { it.name == n } } ?: d.theme,
            fontSize = (this[SettingsKeys.FONT_SIZE] ?: d.fontSize).coerceIn(10, 28),
            font = this[SettingsKeys.FONT]?.let { n -> EditorFont.values().firstOrNull { it.name == n } } ?: d.font,
            tabSize = (this[SettingsKeys.TAB_SIZE] ?: d.tabSize).coerceIn(1, 8),
            wordWrap = this[SettingsKeys.WORD_WRAP] ?: d.wordWrap,
            lineNumbers = this[SettingsKeys.LINE_NUMBERS] ?: d.lineNumbers,
            autoIndent = this[SettingsKeys.AUTO_INDENT] ?: d.autoIndent,
            autoClose = this[SettingsKeys.AUTO_CLOSE] ?: d.autoClose,
            syntaxHighlight = this[SettingsKeys.SYNTAX] ?: d.syntaxHighlight,
            defaultSaveLocation = this[SettingsKeys.DEFAULT_LOCATION] ?: d.defaultSaveLocation,
            defaultSaveLocationName = this[SettingsKeys.DEFAULT_LOCATION_NAME] ?: d.defaultSaveLocationName,
            remoteUrl = this[SettingsKeys.REMOTE_URL] ?: d.remoteUrl,
            remoteHeaders = this[SettingsKeys.REMOTE_HEADERS] ?: d.remoteHeaders
        )
    }
}
