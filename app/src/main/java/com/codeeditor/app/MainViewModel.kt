package com.codeeditor.app

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.datastore.preferences.core.Preferences
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.codeeditor.editor.EditorTab
import com.codeeditor.execution.ExecutionEvent
import com.codeeditor.execution.ExecutionRegistry
import com.codeeditor.execution.ExecutionStatus
import com.codeeditor.execution.RunRequest
import com.codeeditor.execution.remote.Judge0Adapter
import com.codeeditor.execution.remote.Judge0Client
import com.codeeditor.execution.remote.LanguageResolver
import com.codeeditor.execution.remote.RemoteConfig
import com.codeeditor.execution.remote.RemoteException
import com.codeeditor.execution.remote.parseHeaders
import com.codeeditor.editor.RevealRequest
import com.codeeditor.execution.Availability
import com.codeeditor.explorer.BinaryFileException
import com.codeeditor.explorer.FileNode
import com.codeeditor.explorer.FileRepository
import com.codeeditor.explorer.FileTooLargeException
import com.codeeditor.explorer.LoadedText
import com.codeeditor.explorer.RecentItem
import com.codeeditor.explorer.StateRepository
import com.codeeditor.settings.AppSettings
import com.codeeditor.settings.SettingsKeys
import com.codeeditor.settings.SettingsRepository
import com.codeeditor.terminal.LineKind
import com.codeeditor.terminal.OutputState
import com.codeeditor.terminal.PanelTab
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

enum class Section(val label: String) { EXPLORER("Explorer"), EDITOR("Editor"), RECENT("Recent"), SETTINGS("Settings") }

sealed interface UiEvent {
    data object PickFile : UiEvent
    data object PickFolder : UiEvent
    data object PickImport : UiEvent
    data object PickDefaultLocation : UiEvent
    data class SaveAs(val suggestedName: String, val initialDir: Uri?) : UiEvent
    data class Export(val suggestedName: String) : UiEvent
}

sealed interface AppDialog {
    data object NewFile : AppDialog
    data object NewFolder : AppDialog
    data class Rename(val node: FileNode) : AppDialog
    data class Delete(val node: FileNode) : AppDialog
    data class CloseTab(val tabId: String) : AppDialog
}

class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val files = FileRepository(app)
    private val settingsRepo = SettingsRepository(app)
    private val stateRepo = StateRepository(app)
    private val draftsDir = File(app.filesDir, "drafts").apply { mkdirs() }

    val settings: StateFlow<AppSettings> =
        settingsRepo.settings.stateIn(viewModelScope, SharingStarted.Eagerly, AppSettings())

    // ---- navigation / dialogs / messages -------------------------------------------------
    var section by mutableStateOf(Section.EDITOR)
    var dialog by mutableStateOf<AppDialog?>(null)

    private val _events = Channel<UiEvent>(Channel.BUFFERED)
    val events = _events.receiveAsFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 16)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private fun toast(msg: String) {
        _messages.tryEmit(msg)
    }

    // ---- tabs ----------------------------------------------------------------------------
    val tabs = mutableStateListOf<EditorTab>()
    var activeId by mutableStateOf<String?>(null)
        private set
    val activeTab: EditorTab? get() = tabs.firstOrNull { it.id == activeId }

    private var pendingSaveAsTabId: String? = null
    private var pendingExportTabId: String? = null
    private val draftJobs = HashMap<String, Job>()
    private val staleDrafts = HashSet<String>()

    // ---- explorer ------------------------------------------------------------------------
    var projectUri by mutableStateOf<Uri?>(null)
        private set
    var projectName by mutableStateOf("")
        private set
    var visibleNodes by mutableStateOf<List<FileNode>>(emptyList())
        private set
    var selectedNode by mutableStateOf<FileNode?>(null)
        private set
    var explorerBusy by mutableStateOf(false)
        private set
    private val childCache = HashMap<String, List<FileNode>>()
    private val expanded = HashSet<String>()

    val recentFiles = mutableStateListOf<RecentItem>()
    val recentProjects = mutableStateListOf<RecentItem>()

    // ---- output panel / execution --------------------------------------------------------
    val output = OutputState()
    var panelExpanded by mutableStateOf(false)
    var panelHeightDp by mutableStateOf(220f)
    var panelTab by mutableStateOf(PanelTab.OUTPUT)
    private val registry = ExecutionRegistry(listOf(Judge0Adapter { remoteConfig() }))
    var revealRequest by mutableStateOf<RevealRequest?>(null)
    var remoteTest by mutableStateOf<String?>(null)
        private set
    var remoteTestBusy by mutableStateOf(false)
        private set
    private var runJob: Job? = null
    private var runSessionId: String? = null

    init {
        viewModelScope.launch { restore() }
    }

    // =========================================================================================
    // Restore / persist
    // =========================================================================================
    private suspend fun restore() {
        val st = stateRepo.load()
        recentFiles.addAll(st.recentFiles)
        recentProjects.addAll(st.recentProjects)
        st.projectUri?.let { openProject(Uri.parse(it), announce = false) }
        st.session?.let { runCatching { restoreSession(it) } }
    }

    private suspend fun restoreSession(json: String) {
        val obj = JSONObject(json)
        val arr = obj.optJSONArray("tabs") ?: return
        val wantedActive = obj.optString("active", "")
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val id = o.getString("id")
            if (tabs.any { it.id == id }) continue
            val name = o.optString("name", "untitled")
            val uri = o.optString("uri", "").takeIf { it.isNotEmpty() }?.let { Uri.parse(it) }
            val draft = readDraft(id)
            val disk: LoadedText? = uri?.let { u -> withContext(Dispatchers.IO) { runCatching { files.readText(u) }.getOrNull() } }
            val tab = when {
                draft != null -> EditorTab(id, name, if (disk != null) uri else null, draft, disk?.text ?: "", disk?.crlf ?: false)
                disk != null -> EditorTab(id, name, uri, disk.text, disk.text, disk.crlf)
                else -> null
            } ?: continue
            tab.onTextChanged = ::onTabTextChanged
            tabs.add(tab)
        }
        if (tabs.isNotEmpty()) activeId = tabs.firstOrNull { it.id == wantedActive }?.id ?: tabs.first().id
    }

    private fun persistSession() {
        val arr = JSONArray()
        for (t in tabs) {
            arr.put(JSONObject().apply {
                put("id", t.id)
                put("name", t.name)
                put("uri", t.uri?.toString() ?: "")
            })
        }
        val json = JSONObject().apply {
            put("tabs", arr)
            put("active", activeId ?: "")
        }.toString()
        viewModelScope.launch { stateRepo.saveSession(json) }
    }

    private fun draftFile(id: String) = File(draftsDir, "$id.txt")

    private fun readDraft(id: String): String? {
        val f = draftFile(id)
        return if (f.exists()) runCatching { f.readText(Charsets.UTF_8) }.getOrNull() else null
    }

    private fun onTabTextChanged(tab: EditorTab) {
        staleDrafts.add(tab.id)
        draftJobs[tab.id]?.cancel()
        draftJobs[tab.id] = viewModelScope.launch {
            delay(800)
            val text = tab.value.text
            val dirty = tab.isDirty
            withContext(Dispatchers.IO) { writeDraft(tab.id, text, dirty) }
            staleDrafts.remove(tab.id)
        }
    }

    private fun writeDraft(id: String, text: String, dirty: Boolean) {
        val f = draftFile(id)
        try {
            if (dirty) f.writeText(text, Charsets.UTF_8) else f.delete()
        } catch (_: Exception) {
        }
    }

    /** Synchronously persists unsaved buffers and the tab list. Called from Activity.onStop. */
    fun flushNow() {
        for (id in staleDrafts.toList()) {
            val tab = tabs.firstOrNull { it.id == id } ?: continue
            draftJobs[id]?.cancel()
            writeDraft(id, tab.value.text, tab.isDirty)
        }
        staleDrafts.clear()
        persistSession()
    }

    // =========================================================================================
    // Tabs / files
    // =========================================================================================
    fun activate(id: String) {
        activeId = id
        persistSession()
    }

    private fun addTab(tab: EditorTab) {
        tab.onTextChanged = ::onTabTextChanged
        tabs.add(tab)
        activeId = tab.id
        section = Section.EDITOR
        persistSession()
    }

    fun requestOpenFile() { _events.trySend(UiEvent.PickFile) }
    fun requestOpenFolder() { _events.trySend(UiEvent.PickFolder) }
    fun requestPickDefaultLocation() { _events.trySend(UiEvent.PickDefaultLocation) }

    fun requestImport() {
        if (importTarget() == null) {
            toast("Open a project folder first — imported files are copied into it.")
            return
        }
        _events.trySend(UiEvent.PickImport)
    }

    fun onFilePicked(uri: Uri) {
        files.takePermission(uri)
        openUri(uri)
    }

    fun openUri(uri: Uri) {
        tabs.firstOrNull { it.uri == uri }?.let {
            activeId = it.id
            section = Section.EDITOR
            persistSession()
            return
        }
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) { files.displayName(uri) }
            val result = withContext(Dispatchers.IO) { runCatching { files.readText(uri) } }
            result.onSuccess { loaded ->
                addTab(EditorTab(UUID.randomUUID().toString(), name, uri, loaded.text, loaded.text, loaded.crlf))
                addRecentFile(RecentItem(uri.toString(), name))
            }.onFailure { e ->
                toast(readErrorMessage(name, e))
                removeRecentFile(uri.toString())
            }
        }
    }

    private fun readErrorMessage(name: String, e: Throwable): String = when (e) {
        is FileTooLargeException -> "\"$name\" is larger than 2 MB and cannot be opened."
        is BinaryFileException -> "\"$name\" looks like a binary file."
        is SecurityException -> "Access to \"$name\" was lost. Re-open it from the file picker."
        else -> "Could not open \"$name\": ${e.message ?: "unknown error"}"
    }

    fun newUntitled(name: String) {
        addTab(EditorTab(UUID.randomUUID().toString(), name, null, "", "", false))
    }

    fun requestCloseTab(id: String) {
        val tab = tabs.firstOrNull { it.id == id } ?: return
        if (tab.isDirty) dialog = AppDialog.CloseTab(id) else closeTab(id)
    }

    fun closeTab(id: String) {
        val idx = tabs.indexOfFirst { it.id == id }
        if (idx < 0) return
        draftJobs.remove(id)?.cancel()
        staleDrafts.remove(id)
        tabs.removeAt(idx)
        viewModelScope.launch(Dispatchers.IO) { draftFile(id).delete() }
        if (activeId == id) activeId = tabs.getOrNull(minOf(idx, tabs.lastIndex))?.id
        persistSession()
    }

    private fun diskText(tab: EditorTab): String =
        if (tab.crlf) tab.value.text.replace("\n", "\r\n") else tab.value.text

    fun saveActive() {
        activeTab?.let { save(it) }
    }

    fun save(tab: EditorTab, then: (() -> Unit)? = null) {
        val uri = tab.uri
        if (uri == null) {
            pendingSaveAsTabId = tab.id
            _events.trySend(UiEvent.SaveAs(tab.name, defaultLocationRoot()))
            return
        }
        val text = tab.value.text
        val onDisk = diskText(tab)
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { files.writeText(uri, onDisk) } }
            r.onSuccess {
                tab.markSaved(text)
                withContext(Dispatchers.IO) { if (!tab.isDirty) draftFile(tab.id).delete() }
                toast("Saved ${tab.name}")
                then?.invoke()
            }.onFailure { toast("Could not save ${tab.name}: ${it.message ?: "unknown error"}") }
        }
    }

    fun saveAndClose(id: String) {
        val tab = tabs.firstOrNull { it.id == id } ?: return
        save(tab) { closeTab(id) }
    }

    fun requestSaveAs() {
        val tab = activeTab ?: return
        pendingSaveAsTabId = tab.id
        _events.trySend(UiEvent.SaveAs(tab.name, defaultLocationRoot()))
    }

    fun onSaveAsPicked(uri: Uri?) {
        val id = pendingSaveAsTabId
        pendingSaveAsTabId = null
        if (uri == null || id == null) return
        val tab = tabs.firstOrNull { it.id == id } ?: return
        files.takePermission(uri)
        val text = tab.value.text
        val onDisk = diskText(tab)
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) {
                runCatching {
                    files.writeText(uri, onDisk)
                    files.displayName(uri)
                }
            }
            r.onSuccess { name ->
                tab.uri = uri
                tab.name = name
                tab.markSaved(text)
                withContext(Dispatchers.IO) { if (!tab.isDirty) draftFile(tab.id).delete() }
                addRecentFile(RecentItem(uri.toString(), name))
                persistSession()
                refreshExplorer()
                toast("Saved $name")
            }.onFailure { toast("Could not save: ${it.message ?: "unknown error"}") }
        }
    }

    fun requestExport() {
        val tab = activeTab ?: return
        pendingExportTabId = tab.id
        _events.trySend(UiEvent.Export(tab.name))
    }

    fun onExportPicked(uri: Uri?) {
        val id = pendingExportTabId
        pendingExportTabId = null
        if (uri == null || id == null) return
        val tab = tabs.firstOrNull { it.id == id } ?: return
        files.takePermission(uri)
        val onDisk = diskText(tab)
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { files.writeText(uri, onDisk) } }
            r.onSuccess { toast("Exported a copy of ${tab.name}") }
                .onFailure { toast("Export failed: ${it.message ?: "unknown error"}") }
        }
    }

    // =========================================================================================
    // Recents
    // =========================================================================================
    private fun addRecentFile(item: RecentItem) {
        recentFiles.removeAll { it.uri == item.uri }
        recentFiles.add(0, item)
        while (recentFiles.size > 25) recentFiles.removeAt(recentFiles.lastIndex)
        val snapshot = recentFiles.toList()
        viewModelScope.launch { stateRepo.saveRecentFiles(snapshot) }
    }

    fun removeRecentFile(uri: String) {
        if (recentFiles.removeAll { it.uri == uri }) {
            val snapshot = recentFiles.toList()
            viewModelScope.launch { stateRepo.saveRecentFiles(snapshot) }
        }
    }

    private fun addRecentProject(item: RecentItem) {
        recentProjects.removeAll { it.uri == item.uri }
        recentProjects.add(0, item)
        while (recentProjects.size > 10) recentProjects.removeAt(recentProjects.lastIndex)
        val snapshot = recentProjects.toList()
        viewModelScope.launch { stateRepo.saveRecentProjects(snapshot) }
    }

    fun clearRecents() {
        recentFiles.clear()
        recentProjects.clear()
        viewModelScope.launch {
            stateRepo.saveRecentFiles(emptyList())
            stateRepo.saveRecentProjects(emptyList())
        }
    }

    fun openRecentProject(item: RecentItem) {
        viewModelScope.launch { openProject(Uri.parse(item.uri), announce = true) }
    }

    // =========================================================================================
    // Explorer / project
    // =========================================================================================
    fun onFolderPicked(uri: Uri) {
        files.takePermission(uri)
        viewModelScope.launch { openProject(uri, announce = true) }
    }

    private suspend fun openProject(tree: Uri, announce: Boolean) {
        explorerBusy = true
        val root = files.rootDocUri(tree)
        val nameResult = withContext(Dispatchers.IO) { runCatching { files.displayName(root) } }
        val kids = withContext(Dispatchers.IO) { runCatching { files.listChildren(tree, root) } }
        explorerBusy = false
        if (kids.isFailure) {
            if (announce) toast("Could not open that folder: ${kids.exceptionOrNull()?.message ?: "access denied"}")
            if (!announce) {
                stateRepo.saveProject(null)
            }
            return
        }
        childCache.clear()
        expanded.clear()
        selectedNode = null
        projectUri = tree
        projectName = nameResult.getOrDefault("Project")
        childCache[root.toString()] = kids.getOrThrow()
        rebuildVisible()
        stateRepo.saveProject(tree.toString())
        addRecentProject(RecentItem(tree.toString(), projectName))
        if (announce) section = Section.EXPLORER
    }

    private fun rootDoc(): Uri? = projectUri?.let { files.rootDocUri(it) }

    private fun rebuildVisible() {
        val root = rootDoc()
        if (root == null) {
            visibleNodes = emptyList()
            return
        }
        val out = ArrayList<FileNode>()
        fun walk(dir: Uri, depth: Int) {
            for (n in childCache[dir.toString()].orEmpty()) {
                val isExpanded = n.isDirectory && n.uri.toString() in expanded
                out.add(n.copy(depth = depth, expanded = isExpanded))
                if (isExpanded) walk(n.uri, depth + 1)
            }
        }
        walk(root, 0)
        visibleNodes = out
    }

    fun selectNode(node: FileNode?) {
        selectedNode = node
    }

    fun onNodeClick(node: FileNode) {
        selectedNode = node
        if (node.isDirectory) toggleDirectory(node) else openUri(node.uri)
    }

    private fun toggleDirectory(node: FileNode) {
        val key = node.uri.toString()
        if (key in expanded) {
            expanded.remove(key)
            rebuildVisible()
            return
        }
        viewModelScope.launch { reloadDir(node.uri) }
    }

    private suspend fun reloadDir(dirUri: Uri) {
        val tree = projectUri ?: return
        explorerBusy = true
        val r = withContext(Dispatchers.IO) { runCatching { files.listChildren(tree, dirUri) } }
        explorerBusy = false
        r.onSuccess {
            childCache[dirUri.toString()] = it
            if (dirUri != rootDoc()) expanded.add(dirUri.toString())
            rebuildVisible()
        }.onFailure { toast("Could not read folder: ${it.message ?: "access denied"}") }
    }

    fun refreshExplorer() {
        val tree = projectUri ?: return
        viewModelScope.launch {
            val dirs = buildList {
                rootDoc()?.let { add(it) }
                expanded.forEach { add(Uri.parse(it)) }
            }
            explorerBusy = true
            for (d in dirs) {
                val r = withContext(Dispatchers.IO) { runCatching { files.listChildren(tree, d) } }
                r.onSuccess { childCache[d.toString()] = it }
                    .onFailure { expanded.remove(d.toString()) }
            }
            explorerBusy = false
            rebuildVisible()
        }
    }

    private fun defaultLocationRoot(): Uri? =
        settings.value.defaultSaveLocation.takeIf { it.isNotEmpty() }
            ?.let { runCatching { files.rootDocUri(Uri.parse(it)) }.getOrNull() }

    private fun importTarget(): Uri? = targetDir(projectOnly = true)

    /** Folder that new files/folders go into: selected folder, selected file's folder, project root, default location. */
    private fun targetDir(projectOnly: Boolean = false): Uri? {
        val sel = selectedNode
        if (sel != null && projectUri != null) return if (sel.isDirectory) sel.uri else sel.parentUri
        rootDoc()?.let { return it }
        return if (projectOnly) null else defaultLocationRoot()
    }

    fun requestNewFile() { dialog = AppDialog.NewFile }
    fun requestNewFolder() {
        if (targetDir(projectOnly = true) == null) {
            toast("Open a project folder first.")
            return
        }
        dialog = AppDialog.NewFolder
    }

    private fun validName(name: String): String? {
        val n = name.trim()
        if (n.isEmpty()) { toast("Name cannot be empty."); return null }
        if (n.contains('/') || n.contains('\\')) { toast("Name cannot contain slashes."); return null }
        return n
    }

    fun createFile(rawName: String) {
        val name = validName(rawName) ?: return
        val parent = targetDir()
        if (parent == null) {
            newUntitled(name)
            toast("No folder is open, so this is an unsaved buffer. Use Save As to choose where it lives.")
            return
        }
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { files.createFile(parent, name) } }
            r.onSuccess { uri ->
                if (projectUri != null) reloadDir(parent)
                openUri(uri)
            }.onFailure { toast("Could not create file: ${it.message ?: "unknown error"}") }
        }
    }

    fun createFolder(rawName: String) {
        val name = validName(rawName) ?: return
        val parent = targetDir(projectOnly = true) ?: return
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { files.createFolder(parent, name) } }
            r.onSuccess { reloadDir(parent) }
                .onFailure { toast("Could not create folder: ${it.message ?: "unknown error"}") }
        }
    }

    fun rename(node: FileNode, rawName: String) {
        val name = validName(rawName) ?: return
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { files.rename(node.uri, name) } }
            r.onSuccess { newUri ->
                tabs.filter { it.uri == node.uri }.forEach {
                    it.uri = newUri
                    it.name = name
                }
                removeRecentFile(node.uri.toString())
                if (selectedNode?.uri == node.uri) selectedNode = null
                reloadDir(node.parentUri)
                persistSession()
            }.onFailure { toast("Rename failed: ${it.message ?: "unknown error"}") }
        }
    }

    fun delete(node: FileNode) {
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { files.delete(node.uri) } }
            r.onSuccess {
                tabs.filter { it.uri == node.uri }.forEach { it.detach() }
                removeRecentFile(node.uri.toString())
                expanded.remove(node.uri.toString())
                if (selectedNode?.uri == node.uri) selectedNode = null
                reloadDir(node.parentUri)
                persistSession()
            }.onFailure { toast("Delete failed: ${it.message ?: "unknown error"}") }
        }
    }

    fun onImportPicked(uri: Uri?) {
        if (uri == null) return
        val parent = importTarget() ?: return
        viewModelScope.launch {
            val r = withContext(Dispatchers.IO) { runCatching { files.importInto(parent, uri) } }
            r.onSuccess {
                reloadDir(parent)
                toast("Imported into the project")
            }.onFailure { toast("Import failed: ${it.message ?: "unknown error"}") }
        }
    }

    fun onDefaultLocationPicked(uri: Uri?) {
        if (uri == null) return
        files.takePermission(uri)
        viewModelScope.launch {
            val name = withContext(Dispatchers.IO) {
                runCatching { files.displayName(files.rootDocUri(uri)) }.getOrDefault("Selected folder")
            }
            settingsRepo.set(SettingsKeys.DEFAULT_LOCATION, uri.toString())
            settingsRepo.set(SettingsKeys.DEFAULT_LOCATION_NAME, name)
        }
    }

    fun clearDefaultLocation() {
        viewModelScope.launch {
            settingsRepo.set(SettingsKeys.DEFAULT_LOCATION, "")
            settingsRepo.set(SettingsKeys.DEFAULT_LOCATION_NAME, "")
        }
    }

    // =========================================================================================
    // Settings
    // =========================================================================================
    fun <T> updateSetting(key: Preferences.Key<T>, value: T) {
        viewModelScope.launch { settingsRepo.set(key, value) }
    }

    // =========================================================================================
    // Execution (remote: Judge0 server)
    // =========================================================================================
    private fun remoteConfig(): RemoteConfig {
        val s = settings.value
        return RemoteConfig(s.remoteUrl, parseHeaders(s.remoteHeaders))
    }

    fun testRemote() {
        if (remoteTestBusy) return
        viewModelScope.launch {
            remoteTestBusy = true
            remoteTest = null
            val cfg = remoteConfig()
            remoteTest = try {
                val langs = LanguageResolver.resolve(Judge0Client(cfg).languages())
                if (langs.isEmpty()) "Connected to ${cfg.host}, but it offers no C, C++ or Python runtime."
                else "Connected to ${cfg.host}: " + langs.values.joinToString(", ") { it.name }
            } catch (e: RemoteException) {
                e.message ?: "Connection failed."
            }
            remoteTestBusy = false
        }
    }

    /** Moves the caret of the active file to [line] (1-based) and scrolls there. */
    fun goToLine(line: Int) {
        val tab = activeTab ?: return
        val text = tab.value.text
        var offset = 0
        var current = 1
        while (current < line) {
            val i = text.indexOf('\n', offset)
            if (i < 0) break
            offset = i + 1
            current++
        }
        tab.setSelection(offset, offset)
        revealRequest = RevealRequest(offset, (revealRequest?.nonce ?: 0) + 1)
    }
    fun runActive() {
        val tab = activeTab ?: return
        if (output.status == ExecutionStatus.RUNNING) {
            toast("A run is already in progress.")
            return
        }
        panelExpanded = true
        panelTab = PanelTab.OUTPUT
        output.clear()
        output.add("▶ ${tab.name} (${tab.language.displayName})", LineKind.SYSTEM)
        val adapter = registry.adapterFor(tab.language)
        if (adapter == null) {
            output.status = ExecutionStatus.NOT_AVAILABLE
            output.add("${tab.language.displayName} files cannot be run. Nothing was run.", LineKind.STDERR)
            return
        }
        val sessionId = UUID.randomUUID().toString()
        runSessionId = sessionId
        val request = RunRequest(sessionId, tab.name, tab.language, tab.value.text, output.stdin)
        runJob = viewModelScope.launch {
            val availability = adapter.availability()
            if (availability is Availability.Missing) {
                output.status = ExecutionStatus.NOT_AVAILABLE
                output.add(availability.reason, LineKind.STDERR)
                return@launch
            }
            output.status = ExecutionStatus.RUNNING
            var finished = false
            try {
                adapter.run(request).collect { ev ->
                    when (ev) {
                        ExecutionEvent.Started -> output.status = ExecutionStatus.RUNNING
                        is ExecutionEvent.Info -> output.add(ev.text, LineKind.SYSTEM)
                        is ExecutionEvent.Stdout -> appendChunk(ev.text, LineKind.STDOUT)
                        is ExecutionEvent.Stderr -> appendChunk(ev.text, LineKind.STDERR)
                        is ExecutionEvent.Problem -> output.problems.add(ev.diagnostic)
                        is ExecutionEvent.Exited -> {
                            finished = true
                            output.status = if (ev.code == 0) ExecutionStatus.SUCCEEDED else ExecutionStatus.FAILED
                            output.statusDetail = "exit code ${ev.code}"
                            output.add("Process exited with code ${ev.code}", LineKind.SYSTEM)
                        }
                        is ExecutionEvent.Failed -> {
                            finished = true
                            output.status = ExecutionStatus.FAILED
                            output.statusDetail = ev.message
                            output.add(ev.message, LineKind.STDERR)
                        }
                    }
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                output.status = ExecutionStatus.FAILED
                output.add("Stopped waiting. (A remote run cannot be aborted; the server finishes it on its own.)", LineKind.SYSTEM)
                throw e
            } catch (e: Exception) {
                finished = true
                output.status = ExecutionStatus.FAILED
                output.add("Runtime error: ${e.message}", LineKind.STDERR)
            }
            if (!finished && output.status == ExecutionStatus.RUNNING) {
                output.status = ExecutionStatus.FAILED
                output.add("The runtime ended without reporting an exit status.", LineKind.STDERR)
            }
        }
    }

    private fun appendChunk(text: String, kind: LineKind) {
        text.removeSuffix("\n").split('\n').forEach { output.add(it, kind) }
    }

    fun stopRun() {
        val id = runSessionId ?: return
        val adapter = activeTab?.let { registry.adapterFor(it.language) }
        runJob?.cancel()
        viewModelScope.launch { adapter?.stop(id) }
    }
}
