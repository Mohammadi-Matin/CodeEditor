package com.codeeditor.terminal

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codeeditor.core.designsystem.Ui
import com.codeeditor.core.designsystem.JetBrainsMono
import com.codeeditor.execution.Diagnostic
import com.codeeditor.execution.ExecutionStatus
import com.codeeditor.execution.Severity

@Composable
fun BottomPanel(
    output: OutputState,
    expanded: Boolean,
    onExpandedChange: (Boolean) -> Unit,
    heightDp: Float,
    onHeightChange: (Float) -> Unit,
    selected: PanelTab,
    onSelect: (PanelTab) -> Unit,
    onStop: () -> Unit,
    onProblemClick: (Diagnostic) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = Ui.colors
    val density = LocalDensity.current
    val currentHeight by rememberUpdatedState(heightDp)

    Column(modifier.fillMaxWidth().background(colors.editorBackground)) {
        HorizontalDivider(color = colors.divider)
        if (expanded) {
            // Drag handle to resize the panel.
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(14.dp)
                    .background(colors.sidebar)
                    .pointerInput(Unit) {
                        detectVerticalDragGestures { change, dragAmount ->
                            change.consume()
                            val deltaDp = dragAmount / density.density
                            onHeightChange((currentHeight - deltaDp).coerceIn(120f, 520f))
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Box(Modifier.width(36.dp).height(4.dp).background(colors.divider, RoundedCornerShape(2.dp)))
            }
        }
        Row(
            Modifier
                .fillMaxWidth()
                .height(36.dp)
                .background(colors.sidebar)
                .clickable(enabled = !expanded) { onExpandedChange(true) }
                .padding(horizontal = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            for (tab in PanelTab.values()) {
                val label = if (tab == PanelTab.PROBLEMS && output.problems.isNotEmpty())
                    "${tab.label} (${output.problems.size})" else tab.label
                val isSel = expanded && tab == selected
                Box(
                    Modifier
                        .height(36.dp)
                        .clickable { onSelect(tab); onExpandedChange(true) }
                        .padding(horizontal = 8.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        fontSize = 12.sp,
                        color = if (isSel) colors.text else colors.secondaryText
                    )
                }
            }
            Box(Modifier.weight(1f))
            if (output.status != ExecutionStatus.IDLE) {
                Text(
                    output.status.label,
                    fontSize = 11.sp,
                    color = when (output.status) {
                        ExecutionStatus.SUCCEEDED -> colors.success
                        ExecutionStatus.FAILED -> colors.error
                        ExecutionStatus.NOT_AVAILABLE -> colors.warning
                        else -> colors.accent
                    },
                    maxLines = 1
                )
            }
            if (output.status == ExecutionStatus.RUNNING) {
                Box(Modifier.size(34.dp).clickable(onClick = onStop), contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Stop, "Stop", Modifier.size(18.dp), tint = colors.error)
                }
            }
            if (expanded) {
                Box(Modifier.size(34.dp).clickable { output.clear() }, contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Delete, "Clear output", Modifier.size(18.dp), tint = colors.secondaryText)
                }
            }
            Box(Modifier.size(34.dp).clickable { onExpandedChange(!expanded) }, contentAlignment = Alignment.Center) {
                Icon(
                    if (expanded) Icons.Filled.KeyboardArrowDown else Icons.Filled.KeyboardArrowUp,
                    if (expanded) "Collapse panel" else "Expand panel",
                    Modifier.size(20.dp),
                    tint = colors.secondaryText
                )
            }
        }
        if (expanded) {
            Box(Modifier.fillMaxWidth().height(heightDp.dp)) {
                when (selected) {
                    PanelTab.OUTPUT -> Column(Modifier.fillMaxSize()) {
                        StdinBar(output)
                        Box(Modifier.weight(1f).fillMaxWidth()) { OutputBody(output) }
                    }
                    PanelTab.TERMINAL -> MessageBody(
                        "Programs run on a remote server, so there is no interactive terminal. " +
                            "Type program input in the stdin box on the Output tab before you press Run."
                    )
                    PanelTab.PROBLEMS -> ProblemsBody(output, onProblemClick)
                }
            }
        }
    }
}

@Composable
private fun MessageBody(text: String) {
    val colors = Ui.colors
    Text(text, color = colors.secondaryText, fontSize = 13.sp, modifier = Modifier.padding(14.dp))
}

@Composable
private fun OutputBody(output: OutputState) {
    val colors = Ui.colors
    if (output.lines.isEmpty()) {
        MessageBody("No output yet. Press Run to execute the current file.")
        return
    }
    val listState = rememberLazyListState()
    LaunchedEffect(output.lines.size) {
        if (output.lines.isNotEmpty()) listState.scrollToItem(output.lines.lastIndex)
    }
    LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp)) {
        items(output.lines) { line ->
            Text(
                text = line.text.ifEmpty { " " },
                fontFamily = JetBrainsMono,
                fontSize = 12.sp,
                color = when (line.kind) {
                    LineKind.STDOUT -> colors.text
                    LineKind.STDERR -> colors.error
                    LineKind.SYSTEM -> colors.accent
                }
            )
        }
    }
}

@Composable
private fun ProblemsBody(output: OutputState, onClick: (Diagnostic) -> Unit) {
    val colors = Ui.colors
    if (output.problems.isEmpty()) {
        MessageBody("No problems reported.")
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(10.dp)) {
        items(output.problems) { d ->
            val color = when (d.severity) {
                Severity.ERROR -> colors.error
                Severity.WARNING -> colors.warning
                Severity.INFO -> colors.accent
            }
            Column(Modifier.fillMaxWidth().clickable { onClick(d) }.padding(bottom = 10.dp)) {
                Text(d.message, color = color, fontSize = 13.sp)
                Text("${d.file}:${d.line}:${d.column}", color = colors.secondaryText, fontSize = 11.sp)
            }
        }
    }
}

@Composable
private fun StdinBar(output: OutputState) {
    val colors = Ui.colors
    Row(
        Modifier.fillMaxWidth().background(colors.sidebar).padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.Top
    ) {
        Text("stdin", fontSize = 11.sp, color = colors.secondaryText, modifier = Modifier.padding(top = 9.dp, end = 8.dp))
        Box(
            Modifier
                .weight(1f)
                .heightIn(min = 34.dp, max = 84.dp)
                .background(colors.editorBackground, RoundedCornerShape(6.dp))
                .border(1.dp, colors.divider, RoundedCornerShape(6.dp))
                .padding(horizontal = 8.dp, vertical = 7.dp)
        ) {
            if (output.stdin.isEmpty()) {
                Text("Program input (optional)", fontSize = 12.sp, color = colors.secondaryText)
            }
            BasicTextField(
                value = output.stdin,
                onValueChange = { output.stdin = it },
                textStyle = TextStyle(color = colors.text, fontSize = 12.sp, fontFamily = JetBrainsMono),
                cursorBrush = SolidColor(colors.accent),
                modifier = Modifier.fillMaxWidth().onFocusChanged { output.stdinFocused = it.isFocused }
            )
        }
    }
}
