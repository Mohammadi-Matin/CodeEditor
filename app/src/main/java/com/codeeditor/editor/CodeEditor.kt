package com.codeeditor.editor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.codeeditor.core.designsystem.Ui
import com.codeeditor.core.designsystem.editorFontFamily
import com.codeeditor.core.model.Language
import com.codeeditor.settings.AppSettings

/** Asks the editor to scroll so that [offset] is visible. [nonce] makes repeated requests distinct. */
data class RevealRequest(val offset: Int, val nonce: Int)

private fun simpleGutter(text: String): String {
    var lines = 1
    for (ch in text) if (ch == '\n') lines++
    val sb = StringBuilder()
    for (i in 1..lines) {
        if (i > 1) sb.append('\n')
        sb.append(i)
    }
    return sb.toString()
}

private fun buildGutter(layout: TextLayoutResult, text: String): String {
    val sb = StringBuilder()
    var line = 0
    for (i in 0 until layout.lineCount) {
        if (i > 0) sb.append('\n')
        val start = layout.getLineStart(i)
        if (start == 0 || text.getOrNull(start - 1) == '\n') {
            line++
            sb.append(line)
        }
    }
    return sb.toString()
}

@Composable
fun CodeEditor(
    tab: EditorTab,
    settings: AppSettings,
    matches: MatchHighlights,
    reveal: RevealRequest?,
    focusRequester: FocusRequester,
    onSave: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = Ui.colors
    val value = tab.value
    val language = tab.language
    val density = LocalDensity.current

    val highlightable = language == Language.C || language == Language.CPP || language == Language.PYTHON
    val syntaxOn = settings.syntaxHighlight && highlightable && value.text.length <= MAX_HIGHLIGHT_CHARS
    val cache = remember(tab.id) { TokenCache() }
    val bracket = remember(value.text, value.selection.start, value.selection.collapsed, syntaxOn) {
        if (syntaxOn && value.selection.collapsed) BracketMatcher.findPair(value.text, value.selection.start) else null
    }
    val transformation = remember(cache, language, colors, syntaxOn, bracket, matches) {
        HighlightTransformation(cache, language, colors, syntaxOn, bracket, matches)
    }
    val cfg = remember(settings.tabSize, settings.autoIndent, settings.autoClose, language) {
        EditConfig(settings.tabSize, settings.autoIndent, settings.autoClose, language)
    }

    val textStyle = TextStyle(
        color = colors.text,
        fontFamily = editorFontFamily(settings.font),
        fontSize = settings.fontSize.sp,
        lineHeight = (settings.fontSize * 1.5f).sp
    )
    val gutterStyle = textStyle.copy(color = colors.secondaryText, textAlign = TextAlign.End)

    var gutter by remember(tab.id, settings.lineNumbers) { mutableStateOf(simpleGutter(value.text)) }
    val layoutHolder = remember(tab.id) { arrayOfNulls<TextLayoutResult>(1) }
    val vScroll = rememberScrollState()
    val hScroll = rememberScrollState()

    BoxWithConstraints(modifier.fillMaxSize().background(colors.editorBackground)) {
        val viewportH = maxHeight
        val viewportW = maxWidth

        LaunchedEffect(reveal?.nonce) {
            val r = reveal ?: return@LaunchedEffect
            val layout = layoutHolder[0] ?: return@LaunchedEffect
            val off = r.offset.coerceIn(0, tab.value.text.length)
            val line = layout.getLineForOffset(off)
            val top = layout.getLineTop(line)
            val h = with(density) { viewportH.toPx() }
            vScroll.animateScrollTo((top - h / 3f).toInt().coerceAtLeast(0))
            if (!settings.wordWrap) {
                val x = layout.getHorizontalPosition(off, true)
                val w = with(density) { viewportW.toPx() }
                hScroll.scrollTo((x - w / 3f).toInt().coerceAtLeast(0))
            }
        }

        Column(Modifier.fillMaxSize().verticalScroll(vScroll)) {
            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                if (settings.lineNumbers) {
                    Text(
                        text = gutter,
                        style = gutterStyle,
                        softWrap = false,
                        modifier = Modifier.padding(start = 10.dp, end = 8.dp)
                    )
                }

                val field: @Composable (Modifier) -> Unit = { fieldModifier ->
                    BasicTextField(
                        value = value,
                        onValueChange = { tab.onUserValueChange(it, cfg) },
                        modifier = fieldModifier
                            .focusRequester(focusRequester)
                            .onPreviewKeyEvent { ev ->
                                if (ev.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                when {
                                    ev.key == Key.Tab -> {
                                        val s = tab.state()
                                        tab.applyEdit(
                                            if (ev.isShiftPressed) EditOps.outdent(s, settings.tabSize)
                                            else EditOps.indent(s, settings.tabSize)
                                        )
                                        true
                                    }
                                    ev.isCtrlPressed && ev.key == Key.S -> { onSave(); true }
                                    ev.isCtrlPressed && ev.key == Key.Z -> {
                                        if (ev.isShiftPressed) tab.redo() else tab.undo()
                                        true
                                    }
                                    ev.isCtrlPressed && ev.key == Key.Y -> { tab.redo(); true }
                                    else -> false
                                }
                            },
                        textStyle = textStyle,
                        cursorBrush = SolidColor(colors.accent),
                        visualTransformation = transformation,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.None,
                            autoCorrect = false,
                            keyboardType = KeyboardType.Text
                        ),
                        onTextLayout = { layout ->
                            layoutHolder[0] = layout
                            if (settings.lineNumbers) gutter = buildGutter(layout, tab.value.text)
                        }
                    )
                }

                if (settings.wordWrap) {
                    Box(Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        field(Modifier.fillMaxWidth())
                    }
                } else {
                    BoxWithConstraints(Modifier.weight(1f)) {
                        val minW = maxWidth
                        Box(Modifier.horizontalScroll(hScroll).padding(horizontal = 6.dp)) {
                            field(Modifier.widthIn(min = minW - 12.dp))
                        }
                    }
                }
            }
            // Tap area below the text: focuses the editor and moves the caret to the end.
            Spacer(
                Modifier
                    .fillMaxWidth()
                    .height(viewportH * 0.6f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        focusRequester.requestFocus()
                        tab.setSelection(tab.value.text.length, tab.value.text.length)
                    }
            )
        }
    }
}
