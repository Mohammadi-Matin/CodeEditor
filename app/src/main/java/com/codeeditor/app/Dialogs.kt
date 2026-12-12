package com.codeeditor.app

import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.foundation.text.KeyboardActions

@Composable
fun AppDialogs(vm: MainViewModel) {
    when (val d = vm.dialog) {
        null -> Unit
        AppDialog.NewFile -> NameDialog(
            title = "New file",
            label = "File name (for example main.py)",
            initial = "",
            confirmLabel = "Create",
            onConfirm = { vm.dialog = null; vm.createFile(it) },
            onDismiss = { vm.dialog = null }
        )
        AppDialog.NewFolder -> NameDialog(
            title = "New folder",
            label = "Folder name",
            initial = "",
            confirmLabel = "Create",
            onConfirm = { vm.dialog = null; vm.createFolder(it) },
            onDismiss = { vm.dialog = null }
        )
        is AppDialog.Rename -> NameDialog(
            title = "Rename",
            label = "New name",
            initial = d.node.name,
            confirmLabel = "Rename",
            onConfirm = { vm.dialog = null; vm.rename(d.node, it) },
            onDismiss = { vm.dialog = null }
        )
        is AppDialog.Delete -> AlertDialog(
            onDismissRequest = { vm.dialog = null },
            title = { Text("Delete ${if (d.node.isDirectory) "folder" else "file"}?") },
            text = {
                Text(
                    "\"${d.node.name}\" will be permanently deleted" +
                        if (d.node.isDirectory) " together with everything inside it." else "."
                )
            },
            confirmButton = { TextButton(onClick = { vm.dialog = null; vm.delete(d.node) }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { vm.dialog = null }) { Text("Cancel") } }
        )
        is AppDialog.CloseTab -> {
            val name = vm.tabs.firstOrNull { it.id == d.tabId }?.name ?: "this file"
            AlertDialog(
                onDismissRequest = { vm.dialog = null },
                title = { Text("Unsaved changes") },
                text = { Text("\"$name\" has changes that are not saved.") },
                confirmButton = {
                    TextButton(onClick = { vm.dialog = null; vm.saveAndClose(d.tabId) }) { Text("Save") }
                },
                dismissButton = {
                    Row2(
                        { TextButton(onClick = { vm.dialog = null }) { Text("Cancel") } },
                        { TextButton(onClick = { vm.dialog = null; vm.closeTab(d.tabId) }) { Text("Discard") } }
                    )
                }
            )
        }
    }
}

@Composable
private fun Row2(a: @Composable () -> Unit, b: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Row {
        a()
        b()
    }
}

@Composable
private fun NameDialog(
    title: String,
    label: String,
    initial: String,
    confirmLabel: String,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val dot = initial.lastIndexOf('.')
    var value by remember {
        mutableStateOf(TextFieldValue(initial, TextRange(0, if (dot > 0) dot else initial.length)))
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it },
                label = { Text(label) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done, autoCorrect = false),
                keyboardActions = KeyboardActions(onDone = { onConfirm(value.text) }),
                modifier = Modifier.focusRequester(focus)
            )
        },
        confirmButton = { TextButton(onClick = { onConfirm(value.text) }) { Text(confirmLabel) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
