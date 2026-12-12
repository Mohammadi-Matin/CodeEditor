package com.codeeditor.explorer

import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codeeditor.app.MainViewModel
import com.codeeditor.core.designsystem.Ui

@Composable
fun RecentScreen(vm: MainViewModel, modifier: Modifier = Modifier) {
    val colors = Ui.colors
    Column(modifier.fillMaxSize().background(colors.sidebar)) {
        Row(
            Modifier.fillMaxWidth().height(46.dp).padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "RECENT", fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                color = colors.secondaryText, modifier = Modifier.weight(1f)
            )
            if (vm.recentFiles.isNotEmpty() || vm.recentProjects.isNotEmpty()) {
                TextButton(onClick = { vm.clearRecents() }) { Text("Clear") }
            }
        }
        HorizontalDivider(color = colors.divider)
        if (vm.recentFiles.isEmpty() && vm.recentProjects.isEmpty()) {
            Text(
                "Files and folders you open will appear here.",
                fontSize = 13.sp, color = colors.secondaryText, modifier = Modifier.padding(16.dp)
            )
            return@Column
        }
        LazyColumn(Modifier.fillMaxSize()) {
            if (vm.recentProjects.isNotEmpty()) {
                item {
                    Text(
                        "Folders", fontSize = 12.sp, color = colors.secondaryText,
                        modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 4.dp)
                    )
                }
                items(vm.recentProjects.toList(), key = { "p:" + it.uri }) { item ->
                    RecentRow(item, isFolder = true) { vm.openRecentProject(item) }
                }
            }
            if (vm.recentFiles.isNotEmpty()) {
                item {
                    Text(
                        "Files", fontSize = 12.sp, color = colors.secondaryText,
                        modifier = Modifier.padding(start = 14.dp, top = 12.dp, bottom = 4.dp)
                    )
                }
                items(vm.recentFiles.toList(), key = { "f:" + it.uri }) { item ->
                    RecentRow(item, isFolder = false) { vm.openUri(Uri.parse(item.uri)) }
                }
            }
        }
    }
}

@Composable
private fun RecentRow(item: RecentItem, isFolder: Boolean, onClick: () -> Unit) {
    val colors = Ui.colors
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (isFolder) Icons.Filled.Folder else Icons.Filled.Description, null,
            Modifier.size(20.dp), tint = if (isFolder) colors.accent else colors.secondaryText
        )
        Column(Modifier.padding(start = 12.dp)) {
            Text(item.name, fontSize = 14.sp, color = colors.text, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                Uri.decode(item.uri).substringAfterLast("/tree/").take(80),
                fontSize = 11.sp, color = colors.secondaryText, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
    }
}
