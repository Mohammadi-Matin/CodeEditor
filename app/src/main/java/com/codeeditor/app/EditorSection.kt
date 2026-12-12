package com.codeeditor.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Redo
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Undo
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codeeditor.core.designsystem.Ui
import com.codeeditor.core.model.Language
import com.codeeditor.editor.CodeEditor
import com.codeeditor.editor.CompletionProvider
import com.codeeditor.editor.Direction
import com.codeeditor.editor.EditConfig
import com.codeeditor.editor.EditOps
import com.codeeditor.editor.EditorStatusBar
import com.codeeditor.editor.EditorTab
import com.codeeditor.editor.EditorTabBar
import com.codeeditor.editor.FindBar
import com.codeeditor.editor.FindEngine
import com.codeeditor.editor.MAX_HIGHLIGHT_CHARS
import com.codeeditor.editor.MatchHighlights
import com.codeeditor.editor.RevealRequest
import com.codeeditor.editor.SymbolToolbar
import com.codeeditor.editor.TextState
import com.codeeditor.execution.ExecutionStatus
import com.codeeditor.settings.AppSettings
import com.codeeditor.settings.SettingsKeys
import com.codeeditor.terminal.BottomPanel

private val RUNNABLE = setOf(Language.C, Language.CPP, Language.PYTHON)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditorSection(vm: MainViewModel, settings: AppSettings, modifier: Modifier = Modifier) {
    val colors = Ui.colors
    val tab = vm.activeTab
    val imeVisible = WindowInsets.isImeVisible

    var findOpen by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    var replacement by rememberSaveable { mutableStateOf("") }
    var caseSensitive by rememberSaveable { mutableStateOf(false) }
    var findFocused by remember { mutableStateOf(false) }
    val focusRequester = remember { FocusRequester() }

    Column(modifier.fillMaxSize()) {
        EditorTopBar(vm, tab, settings, findOpen, onToggleFind = { findOpen = !findOpen })
        HorizontalDivider(color = colors.divider)

        if (tab == null) {
            EmptyEditor(vm, Modifier.weight(1f))
        } else {
            EditorTabBar(
                tabs = vm.tabs,
                activeId = vm.activeId,
                onSelect = { vm.activate(it) },
                onClose = { vm.requestCloseTab(it) }
            )

            val text = tab.value.text
            val sel = tab.value.selection
            val matchStarts = remember(text, query, caseSensitive, findOpen) {
                if (findOpen && query.isNotEmpty()) FindEngine.findAll(text, query, caseSensitive) else emptyList()
            }
            val currentStart =
                if (query.isNotEmpty() && sel.length == query.length && matchStarts.binarySearch(sel.start) >= 0) sel.start else -1
            val highlights = remember(matchStarts, query.length, currentStart) {
                if (matchStarts.isEmpty()) MatchHighlights.NONE
                else MatchHighlights(matchStarts.take(3000), query.length, currentStart)
            }

            fun goTo(idx: Int) {
                if (idx < 0 || idx >= matchStarts.size) return
                val s = matchStarts[idx]
                tab.setSelection(s, s + query.length)
                vm.revealRequest = RevealRequest(s, (vm.revealRequest?.nonce ?: 0) + 1)
            }

            if (findOpen) {
                val idx = if (currentStart >= 0) matchStarts.binarySearch(currentStart) + 1 else 0
                val label = when {
                    query.isEmpty() -> ""
                    matchStarts.isEmpty() -> "0/0"
                    else -> "${if (idx > 0) idx else "–"}/${matchStarts.size}"
                }
                FindBar(
                    query = query,
                    onQueryChange = { query = it },
                    replacement = replacement,
                    onReplacementChange = { replacement = it },
                    caseSensitive = caseSensitive,
                    onToggleCase = { caseSensitive = !caseSensitive },
                    countLabel = label,
                    onPrev = { goTo(FindEngine.previousMatch(matchStarts, tab.value.selection.start)) },
                    onNext = { goTo(FindEngine.nextMatch(matchStarts, tab.value.selection.end)) },
                    onReplace = {
                        if (currentStart >= 0) {
                            val t = text.substring(0, currentStart) + replacement + text.substring(currentStart + query.length)
                            val c = currentStart + replacement.length
                            tab.applyEdit(TextState(t, c, c))
                        } else {
                            goTo(FindEngine.nextMatch(matchStarts, tab.value.selection.end))
                        }
                    },
                    onReplaceAll = {
                        if (query.isNotEmpty()) {
                            val (t, n) = FindEngine.replaceAll(text, query, replacement, caseSensitive)
                            if (n > 0) {
                                val c = minOf(sel.start, t.length)
                                tab.applyEdit(TextState(t, c, c))
                            }
                        }
                    },
                    onClose = { findOpen = false; findFocused = false },
                    onFocusChange = { findFocused = it }
                )
                HorizontalDivider(color = colors.divider)
            }

            Box(Modifier.weight(1f).fillMaxWidth()) {
                androidx.compose.runtime.key(tab.id) {
                    CodeEditor(
                        tab = tab,
                        settings = settings,
                        matches = highlights,
                        reveal = vm.revealRequest,
                        focusRequester = focusRequester,
                        onSave = { vm.save(tab) }
                    )
                }
                if (tab.language in RUNNABLE) {
                    val running = vm.output.status == ExecutionStatus.RUNNING
                    SmallFloatingActionButton(
                        onClick = { if (running) vm.stopRun() else vm.runActive() },
                        modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
                        containerColor = if (running) colors.error else colors.accent,
                        contentColor = Color.White
                    ) {
                        Icon(if (running) Icons.Filled.Stop else Icons.Filled.PlayArrow, if (running) "Stop" else "Run")
                    }
                }
            }

            if (!imeVisible || vm.output.stdinFocused) {
                BottomPanel(
                    output = vm.output,
                    expanded = vm.panelExpanded,
                    onExpandedChange = { vm.panelExpanded = it },
                    heightDp = vm.panelHeightDp,
                    onHeightChange = { vm.panelHeightDp = it },
                    selected = vm.panelTab,
                    onSelect = { vm.panelTab = it },
                    onStop = { vm.stopRun() },
                    onProblemClick = { d -> if (d.file == tab.name) vm.goToLine(d.line) }
                )
            }

            val lc = remember(text, sel.end) { EditOps.lineColumn(text, sel.end) }
            EditorStatusBar(
                statusText = if (vm.output.status == ExecutionStatus.IDLE) null else vm.output.status.label,
                line = lc.first,
                column = lc.second,
                languageLabel = tab.language.displayName,
                tabSize = settings.tabSize,
                crlf = tab.crlf,
                notice = if (settings.syntaxHighlight && text.length > MAX_HIGHLIGHT_CHARS) "Highlighting off (large file)" else null
            )

            if (imeVisible && !findFocused && !vm.output.stdinFocused) {
                val cfg = EditConfig(settings.tabSize, settings.autoIndent, settings.autoClose, tab.language)
                val suggestions = remember(text, sel.end, tab.language) {
                    if (sel.collapsed) CompletionProvider.suggestions(text, sel.end, tab.language) else emptyList()
                }
                SymbolToolbar(
                    suggestions = suggestions,
                    onSuggestion = { tab.applyEdit(CompletionProvider.apply(tab.state(), it)) },
                    onSymbol = { ch -> tab.applyEdit(EditOps.typeChar(tab.state(), ch, cfg)) },
                    onTab = { tab.applyEdit(EditOps.indent(tab.state(), settings.tabSize)) },
                    onOutdent = { tab.applyEdit(EditOps.outdent(tab.state(), settings.tabSize)) },
                    onMove = { dir -> tab.applyEdit(EditOps.moveCursor(tab.state(), dir)) }
                )
            }
        }
    }
}

@Composable
private fun EditorTopBar(
    vm: MainViewModel,
    tab: EditorTab?,
    settings: AppSettings,
    findOpen: Boolean,
    onToggleFind: () -> Unit
) {
    val colors = Ui.colors
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().height(46.dp).background(colors.sidebar).padding(start = 12.dp, end = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = tab?.name ?: "Code Editor",
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (tab != null) {
                Text(
                    text = tab.language.displayName + if (tab.uri == null) " · not saved to a file" else "",
                    fontSize = 11.sp,
                    color = colors.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (tab != null) {
            IconButton(onClick = { tab.undo() }, enabled = tab.canUndo, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.Undo, "Undo", tint = if (tab.canUndo) colors.text else colors.secondaryText.copy(alpha = 0.4f))
            }
            IconButton(onClick = { tab.redo() }, enabled = tab.canRedo, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.Redo, "Redo", tint = if (tab.canRedo) colors.text else colors.secondaryText.copy(alpha = 0.4f))
            }
            IconButton(onClick = onToggleFind, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.Search, "Find and replace", tint = if (findOpen) colors.accent else colors.text)
            }
            IconButton(onClick = { vm.saveActive() }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.Save, "Save", tint = if (tab.isDirty || tab.uri == null) colors.accent else colors.secondaryText)
            }
        }
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.MoreVert, "More", tint = colors.text)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(text = { Text("New file") }, onClick = { menu = false; vm.requestNewFile() })
                DropdownMenuItem(text = { Text("Open file") }, onClick = { menu = false; vm.requestOpenFile() })
                DropdownMenuItem(text = { Text("Open folder") }, onClick = { menu = false; vm.requestOpenFolder() })
                if (tab != null) {
                    HorizontalDivider(color = colors.divider)
                    DropdownMenuItem(text = { Text("Save As…") }, onClick = { menu = false; vm.requestSaveAs() })
                    DropdownMenuItem(text = { Text("Export copy…") }, onClick = { menu = false; vm.requestExport() })
                    HorizontalDivider(color = colors.divider)
                    DropdownMenuItem(
                        text = { Text(if (settings.wordWrap) "Word wrap: on" else "Word wrap: off") },
                        onClick = { menu = false; vm.updateSetting(SettingsKeys.WORD_WRAP, !settings.wordWrap) }
                    )
                    DropdownMenuItem(
                        text = { Text(if (settings.lineNumbers) "Line numbers: on" else "Line numbers: off") },
                        onClick = { menu = false; vm.updateSetting(SettingsKeys.LINE_NUMBERS, !settings.lineNumbers) }
                    )
                    DropdownMenuItem(text = { Text("Close tab") }, onClick = { menu = false; vm.requestCloseTab(tab.id) })
                }
            }
        }
    }
}

@Composable
private fun EmptyEditor(vm: MainViewModel, modifier: Modifier) {
    val colors = Ui.colors
    Column(
        modifier.fillMaxWidth().background(colors.editorBackground).padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("No file open", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = colors.text)
        Text(
            "Create a file, open one from storage, or open a project folder.",
            fontSize = 13.sp,
            color = colors.secondaryText,
            modifier = Modifier.padding(top = 6.dp, bottom = 18.dp)
        )
        Button(onClick = { vm.requestNewFile() }) { Text("New file") }
        OutlinedButton(onClick = { vm.requestOpenFile() }, modifier = Modifier.padding(top = 8.dp)) { Text("Open file") }
        OutlinedButton(onClick = { vm.requestOpenFolder() }, modifier = Modifier.padding(top = 8.dp)) { Text("Open folder") }
    }
}
