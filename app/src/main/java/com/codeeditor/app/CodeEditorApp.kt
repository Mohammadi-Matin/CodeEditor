package com.codeeditor.app

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codeeditor.core.designsystem.Ui
import com.codeeditor.explorer.CreateDocumentContract
import com.codeeditor.explorer.CreateRequest
import com.codeeditor.explorer.ExplorerScreen
import com.codeeditor.explorer.OpenDocumentContract
import com.codeeditor.explorer.OpenTreeContract
import com.codeeditor.explorer.RecentScreen
import com.codeeditor.settings.AppSettings
import com.codeeditor.settings.SettingsScreen
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CodeEditorApp(vm: MainViewModel, settings: AppSettings) {
    val colors = Ui.colors
    val snackbar = remember { SnackbarHostState() }

    val openFile = rememberLauncherForActivityResult(OpenDocumentContract()) { uri -> if (uri != null) vm.onFilePicked(uri) }
    val openFolder = rememberLauncherForActivityResult(OpenTreeContract()) { uri -> if (uri != null) vm.onFolderPicked(uri) }
    val importFile = rememberLauncherForActivityResult(OpenDocumentContract()) { uri -> vm.onImportPicked(uri) }
    val defaultLocation = rememberLauncherForActivityResult(OpenTreeContract()) { uri -> vm.onDefaultLocationPicked(uri) }
    val saveAs = rememberLauncherForActivityResult(CreateDocumentContract()) { uri -> vm.onSaveAsPicked(uri) }
    val export = rememberLauncherForActivityResult(CreateDocumentContract()) { uri -> vm.onExportPicked(uri) }

    LaunchedEffect(Unit) {
        vm.events.collect { e ->
            when (e) {
                UiEvent.PickFile -> openFile.launch(Unit)
                UiEvent.PickFolder -> openFolder.launch(Unit)
                UiEvent.PickImport -> importFile.launch(Unit)
                UiEvent.PickDefaultLocation -> defaultLocation.launch(Unit)
                is UiEvent.SaveAs -> saveAs.launch(CreateRequest(e.suggestedName, e.initialDir))
                is UiEvent.Export -> export.launch(CreateRequest(e.suggestedName))
            }
        }
    }
    LaunchedEffect(Unit) {
        vm.messages.collect { m ->
            launch {
                snackbar.currentSnackbarData?.dismiss()
                snackbar.showSnackbar(m)
            }
        }
    }

    BackHandler(enabled = vm.section != Section.EDITOR) { vm.section = Section.EDITOR }

    val imeVisible = WindowInsets.isImeVisible

    Box(Modifier.fillMaxSize().background(colors.background).systemBarsPadding().imePadding()) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val wide = maxWidth >= 840.dp
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    when (vm.section) {
                        Section.EDITOR ->
                            if (wide) {
                                Row(Modifier.fillMaxSize()) {
                                    ExplorerScreen(vm, Modifier.width(300.dp))
                                    Box(Modifier.width(1.dp).fillMaxHeight().background(colors.divider))
                                    EditorSection(vm, settings, Modifier.weight(1f))
                                }
                            } else {
                                EditorSection(vm, settings)
                            }
                        Section.EXPLORER -> ExplorerScreen(vm)
                        Section.RECENT -> RecentScreen(vm)
                        Section.SETTINGS -> SettingsScreen(vm, settings)
                    }
                }
                if (!imeVisible) {
                    HorizontalDivider(color = colors.divider)
                    Row(Modifier.fillMaxWidth().height(54.dp).background(colors.sidebar)) {
                        for (s in Section.values()) {
                            val icon = when (s) {
                                Section.EXPLORER -> Icons.Filled.Folder
                                Section.EDITOR -> Icons.Filled.Code
                                Section.RECENT -> Icons.Filled.History
                                Section.SETTINGS -> Icons.Filled.Settings
                            }
                            NavItem(s.label, icon, vm.section == s) { vm.section = s }
                        }
                    }
                }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).padding(bottom = 64.dp))
    }

    AppDialogs(vm)
}

@Composable
private fun RowScope.NavItem(label: String, icon: ImageVector, selected: Boolean, onClick: () -> Unit) {
    val colors = Ui.colors
    Column(
        Modifier.weight(1f).fillMaxHeight().clickable(onClick = onClick),
        verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(icon, label, Modifier.size(22.dp), tint = if (selected) colors.accent else colors.secondaryText)
        Text(label, fontSize = 10.sp, color = if (selected) colors.accent else colors.secondaryText)
    }
}
