package com.codeeditor.explorer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codeeditor.app.AppDialog
import com.codeeditor.app.MainViewModel
import com.codeeditor.core.designsystem.Ui

@Composable
fun ExplorerScreen(vm: MainViewModel, modifier: Modifier = Modifier) {
    val colors = Ui.colors
    var menu by remember { mutableStateOf(false) }
    Column(modifier.fillMaxSize().background(colors.sidebar)) {
        Row(
            Modifier.fillMaxWidth().height(46.dp).padding(start = 14.dp, end = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (vm.projectUri != null) vm.projectName.uppercase() else "EXPLORER",
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.secondaryText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            IconButton(onClick = { vm.selectNode(null); vm.requestNewFile() }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.NoteAdd, "New file", tint = colors.text)
            }
            IconButton(onClick = { vm.requestNewFolder() }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.CreateNewFolder, "New folder", tint = colors.text)
            }
            IconButton(onClick = { vm.refreshExplorer() }, modifier = Modifier.size(40.dp)) {
                Icon(Icons.Filled.Refresh, "Refresh", tint = colors.text)
            }
            Box {
                IconButton(onClick = { menu = true }, modifier = Modifier.size(40.dp)) {
                    Icon(Icons.Filled.MoreVert, "More", tint = colors.text)
                }
                DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                    DropdownMenuItem(text = { Text("Open folder…") }, onClick = { menu = false; vm.requestOpenFolder() })
                    DropdownMenuItem(text = { Text("Open file…") }, onClick = { menu = false; vm.requestOpenFile() })
                    DropdownMenuItem(text = { Text("Import file into project…") }, onClick = { menu = false; vm.requestImport() })
                }
            }
        }
        if (vm.explorerBusy) LinearProgressIndicator(Modifier.fillMaxWidth()) else HorizontalDivider(color = colors.divider)

        if (vm.projectUri == null) {
            Column(
                Modifier.fillMaxSize().padding(24.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(Icons.Filled.FolderOpen, null, Modifier.size(40.dp), tint = colors.secondaryText)
                Text("No folder open", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = colors.text, modifier = Modifier.padding(top = 10.dp))
                Text(
                    "Open a folder to browse, create, rename and delete files. Folders stay where they are on your device.",
                    fontSize = 13.sp,
                    color = colors.secondaryText,
                    modifier = Modifier.padding(top = 6.dp, bottom = 16.dp)
                )
                Button(onClick = { vm.requestOpenFolder() }) { Text("Open folder") }
                OutlinedButton(onClick = { vm.requestOpenFile() }, modifier = Modifier.padding(top = 8.dp)) { Text("Open file") }
            }
        } else if (vm.visibleNodes.isEmpty() && !vm.explorerBusy) {
            Text("This folder is empty.", fontSize = 13.sp, color = colors.secondaryText, modifier = Modifier.padding(16.dp))
        } else {
            LazyColumn(Modifier.fillMaxSize()) {
                items(vm.visibleNodes, key = { it.uri.toString() }) { node -> NodeRow(vm, node) }
            }
        }
    }
}

@Composable
private fun NodeRow(vm: MainViewModel, node: FileNode) {
    val colors = Ui.colors
    var menu by remember { mutableStateOf(false) }
    val selected = vm.selectedNode?.uri == node.uri
    val active = vm.activeTab?.uri == node.uri
    Row(
        Modifier
            .fillMaxWidth()
            .height(40.dp)
            .background(if (selected) colors.accent.copy(alpha = 0.16f) else androidx.compose.ui.graphics.Color.Transparent)
            .clickable { vm.onNodeClick(node) }
            .padding(start = (8 + node.depth * 14).dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (node.isDirectory) {
            Icon(
                if (node.expanded) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowRight,
                null, Modifier.size(18.dp), tint = colors.secondaryText
            )
        } else {
            Spacer(Modifier.width(18.dp))
        }
        Icon(
            if (node.isDirectory) Icons.Filled.Folder else Icons.Filled.Description,
            null,
            Modifier.padding(horizontal = 6.dp).size(18.dp),
            tint = if (node.isDirectory) colors.accent else colors.secondaryText
        )
        Text(
            node.name,
            fontSize = 14.sp,
            color = if (active) colors.accent else colors.text,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Box {
            IconButton(onClick = { menu = true }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.Filled.MoreVert, "Actions for ${node.name}", Modifier.size(18.dp), tint = colors.secondaryText)
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                if (node.isDirectory) {
                    DropdownMenuItem(text = { Text("New file here") }, onClick = { menu = false; vm.selectNode(node); vm.requestNewFile() })
                    DropdownMenuItem(text = { Text("New folder here") }, onClick = { menu = false; vm.selectNode(node); vm.requestNewFolder() })
                }
                DropdownMenuItem(text = { Text("Rename") }, onClick = { menu = false; vm.dialog = AppDialog.Rename(node) })
                DropdownMenuItem(text = { Text("Delete") }, onClick = { menu = false; vm.dialog = AppDialog.Delete(node) })
            }
        }
    }
}
