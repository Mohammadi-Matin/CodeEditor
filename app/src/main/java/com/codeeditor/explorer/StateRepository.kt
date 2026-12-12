package com.codeeditor.explorer

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import java.io.IOException

data class RecentItem(val uri: String, val name: String)

data class PersistedState(
    val recentFiles: List<RecentItem>,
    val recentProjects: List<RecentItem>,
    val projectUri: String?,
    val session: String?
)

private val Context.stateStore by preferencesDataStore(name = "app_state")

/** Persists recents, the open project and the open-tabs session. */
class StateRepository(private val context: Context) {
    private val kFiles = stringPreferencesKey("recent_files")
    private val kProjects = stringPreferencesKey("recent_projects")
    private val kProject = stringPreferencesKey("project_uri")
    private val kSession = stringPreferencesKey("session")

    suspend fun load(): PersistedState {
        val p = context.stateStore.data
            .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
            .first()
        return PersistedState(
            recentFiles = decode(p[kFiles]),
            recentProjects = decode(p[kProjects]),
            projectUri = p[kProject]?.takeIf { it.isNotEmpty() },
            session = p[kSession]
        )
    }

    suspend fun saveRecentFiles(items: List<RecentItem>) {
        context.stateStore.edit { it[kFiles] = encode(items) }
    }

    suspend fun saveRecentProjects(items: List<RecentItem>) {
        context.stateStore.edit { it[kProjects] = encode(items) }
    }

    suspend fun saveProject(uri: String?) {
        context.stateStore.edit { it[kProject] = uri ?: "" }
    }

    suspend fun saveSession(json: String) {
        context.stateStore.edit { it[kSession] = json }
    }

    private fun encode(items: List<RecentItem>): String =
        items.joinToString("\n") { "${it.uri}\t${it.name.replace('\t', ' ').replace('\n', ' ')}" }

    private fun decode(s: String?): List<RecentItem> {
        if (s.isNullOrEmpty()) return emptyList()
        return s.split('\n').mapNotNull { line ->
            val i = line.indexOf('\t')
            if (i <= 0) null else RecentItem(line.substring(0, i), line.substring(i + 1))
        }
    }
}
