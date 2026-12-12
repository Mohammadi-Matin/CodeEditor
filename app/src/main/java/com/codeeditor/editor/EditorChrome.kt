package com.codeeditor.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codeeditor.core.designsystem.Ui
import com.codeeditor.core.designsystem.JetBrainsMono

@Composable
fun EditorTabBar(
    tabs: List<EditorTab>,
    activeId: String?,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = Ui.colors
    LazyRow(modifier.fillMaxWidth().background(colors.sidebar)) {
        items(tabs, key = { it.id }) { t ->
            val active = t.id == activeId
            Row(
                Modifier
                    .height(36.dp)
                    .background(if (active) colors.editorBackground else colors.sidebar)
                    .drawBehind {
                        if (active) {
                            drawRect(
                                color = colors.accent,
                                topLeft = Offset(0f, 0f),
                                size = Size(size.width, 2.dp.toPx())
                            )
                        }
                    }
                    .clickable { onSelect(t.id) }
                    .padding(start = 12.dp, end = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = t.name,
                    fontSize = 13.sp,
                    color = if (active) colors.text else colors.secondaryText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.widthIn(max = 160.dp)
                )
                Box(
                    Modifier.size(30.dp).clickable { onClose(t.id) },
                    contentAlignment = Alignment.Center
                ) {
                    if (t.isDirty) {
                        Box(Modifier.size(8.dp).background(colors.accent, CircleShape))
                    } else {
                        Icon(
                            Icons.Filled.Close,
                            contentDescription = "Close ${t.name}",
                            modifier = Modifier.size(14.dp),
                            tint = colors.secondaryText
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun MiniButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false,
    enabled: Boolean = true
) {
    val colors = Ui.colors
    Box(
        modifier
            .defaultMinSize(minWidth = 34.dp, minHeight = 34.dp)
            .background(if (active) colors.accent.copy(alpha = 0.25f) else Color.Transparent, RoundedCornerShape(6.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 13.sp,
            color = if (!enabled) colors.secondaryText.copy(alpha = 0.5f) else if (active) colors.accent else colors.text
        )
    }
}

@Composable
fun CompactField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    modifier: Modifier = Modifier,
    onFocusChange: (Boolean) -> Unit = {},
    imeAction: ImeAction = ImeAction.Done,
    onAction: () -> Unit = {}
) {
    val colors = Ui.colors
    Box(
        modifier
            .height(36.dp)
            .background(colors.editorBackground, RoundedCornerShape(6.dp))
            .border(1.dp, colors.divider, RoundedCornerShape(6.dp))
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        if (value.isEmpty()) Text(placeholder, color = colors.secondaryText, fontSize = 13.sp)
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = TextStyle(color = colors.text, fontSize = 13.sp, fontFamily = JetBrainsMono),
            cursorBrush = SolidColor(colors.accent),
            keyboardOptions = KeyboardOptions(imeAction = imeAction, autoCorrect = false),
            keyboardActions = KeyboardActions(onSearch = { onAction() }, onDone = { onAction() }),
            modifier = Modifier.fillMaxWidth().onFocusChanged { onFocusChange(it.isFocused) }
        )
    }
}

@Composable
fun FindBar(
    query: String,
    onQueryChange: (String) -> Unit,
    replacement: String,
    onReplacementChange: (String) -> Unit,
    caseSensitive: Boolean,
    onToggleCase: () -> Unit,
    countLabel: String,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    onReplace: () -> Unit,
    onReplaceAll: () -> Unit,
    onClose: () -> Unit,
    onFocusChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = Ui.colors
    Column(
        modifier.fillMaxWidth().background(colors.sidebar).padding(horizontal = 8.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            CompactField(
                query, onQueryChange, "Find", Modifier.weight(1f),
                onFocusChange = onFocusChange, imeAction = ImeAction.Search, onAction = onNext
            )
            MiniButton("Aa", onToggleCase, active = caseSensitive)
            Text(countLabel, fontSize = 12.sp, color = colors.secondaryText, modifier = Modifier.widthIn(min = 40.dp))
            MiniButton("↑", onPrev)
            MiniButton("↓", onNext)
            MiniButton("✕", onClose)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            CompactField(
                replacement, onReplacementChange, "Replace with", Modifier.weight(1f),
                onFocusChange = onFocusChange, imeAction = ImeAction.Done, onAction = onReplace
            )
            MiniButton("Replace", onReplace)
            MiniButton("All", onReplaceAll)
        }
    }
}

@Composable
private fun ToolbarKey(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Ui.colors
    Box(
        modifier
            .defaultMinSize(minWidth = 38.dp)
            .height(40.dp)
            .clickable(onClick = onClick)
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontFamily = JetBrainsMono, fontSize = 16.sp, color = colors.text)
    }
}

private val SYMBOLS = "{}[]();:=+-*/<>!&|#_.,\"'".toList()

/** Completion chips + programming keys shown above the Android keyboard. */
@Composable
fun SymbolToolbar(
    suggestions: List<String>,
    onSuggestion: (String) -> Unit,
    onSymbol: (Char) -> Unit,
    onTab: () -> Unit,
    onOutdent: () -> Unit,
    onMove: (Direction) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = Ui.colors
    Column(modifier.fillMaxWidth().background(colors.sidebar)) {
        HorizontalDivider(color = colors.divider)
        if (suggestions.isNotEmpty()) {
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 6.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (s in suggestions) {
                    Box(
                        Modifier
                            .background(colors.accent.copy(alpha = 0.18f), RoundedCornerShape(14.dp))
                            .clickable { onSuggestion(s) }
                            .padding(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Text(s, fontFamily = JetBrainsMono, fontSize = 13.sp, color = colors.text)
                    }
                }
            }
        }
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
            ToolbarKey("Tab", onTab)
            ToolbarKey("⇤", onOutdent)
            ToolbarKey("←", { onMove(Direction.LEFT) })
            ToolbarKey("→", { onMove(Direction.RIGHT) })
            ToolbarKey("↑", { onMove(Direction.UP) })
            ToolbarKey("↓", { onMove(Direction.DOWN) })
            for (ch in SYMBOLS) ToolbarKey(ch.toString(), { onSymbol(ch) })
        }
    }
}

@Composable
fun EditorStatusBar(
    statusText: String?,
    line: Int,
    column: Int,
    languageLabel: String,
    tabSize: Int,
    crlf: Boolean,
    notice: String?,
    modifier: Modifier = Modifier
) {
    val colors = Ui.colors
    Row(
        modifier
            .fillMaxWidth()
            .height(24.dp)
            .background(colors.sidebar)
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (statusText != null) Text(statusText, fontSize = 11.sp, color = colors.accent, maxLines = 1)
        Text("Ln $line, Col $column", fontSize = 11.sp, color = colors.secondaryText, maxLines = 1)
        Text(languageLabel, fontSize = 11.sp, color = colors.secondaryText, maxLines = 1)
        Text("Spaces: $tabSize", fontSize = 11.sp, color = colors.secondaryText, maxLines = 1)
        Text("UTF-8", fontSize = 11.sp, color = colors.secondaryText, maxLines = 1)
        Text(if (crlf) "CRLF" else "LF", fontSize = 11.sp, color = colors.secondaryText, maxLines = 1)
        if (notice != null) Text(notice, fontSize = 11.sp, color = colors.warning, maxLines = 1)
    }
}
