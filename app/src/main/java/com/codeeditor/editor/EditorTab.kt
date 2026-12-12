package com.codeeditor.editor

import android.net.Uri
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.codeeditor.core.model.Language

/** One open document: text, selection, undo history and save state. */
class EditorTab(
    val id: String,
    name: String,
    uri: Uri?,
    initialText: String,
    savedText: String,
    var crlf: Boolean = false
) {
    var name by mutableStateOf(name)
    var uri by mutableStateOf(uri)

    var value by mutableStateOf(TextFieldValue(initialText))
        private set

    var savedText by mutableStateOf(savedText)
        private set

    var isDirty by mutableStateOf(initialText != savedText)
        private set

    var canUndo by mutableStateOf(false)
        private set

    var canRedo by mutableStateOf(false)
        private set

    private val history = UndoHistory()

    /** Invoked after every text change (used to persist drafts). */
    var onTextChanged: (EditorTab) -> Unit = {}

    val language: Language get() = Language.fromFileName(name)

    fun state(): TextState = TextState(value.text, value.selection.start, value.selection.end)

    private fun snapshot(v: TextFieldValue) = EditSnapshot(v.text, v.selection.start, v.selection.end)

    private fun toValue(s: TextState) =
        TextFieldValue(s.text, TextRange(s.selStart.coerceIn(0, s.text.length), s.selEnd.coerceIn(0, s.text.length)))

    /** Called by the text field for every user edit. */
    fun onUserValueChange(new: TextFieldValue, cfg: EditConfig) {
        val old = value
        if (new.text == old.text) {
            value = new // selection / composition only
            return
        }
        history.recordBeforeChange(snapshot(old), SystemClock.uptimeMillis())
        var result = new
        val adjusted = AutoEdit.process(
            TextState(old.text, old.selection.start, old.selection.end),
            TextState(new.text, new.selection.start, new.selection.end),
            cfg
        )
        if (adjusted != null) result = toValue(adjusted)
        commit(result)
    }

    /** Applies an edit made by toolbar buttons, completion, replace etc. as its own undo step. */
    fun applyEdit(newState: TextState) {
        val old = value
        if (newState.text != old.text) {
            history.recordBeforeChange(snapshot(old), SystemClock.uptimeMillis(), forceNewStep = true)
            commit(toValue(newState))
        } else {
            value = toValue(newState)
        }
    }

    fun setSelection(start: Int, end: Int) {
        val len = value.text.length
        value = value.copy(selection = TextRange(start.coerceIn(0, len), end.coerceIn(0, len)))
    }

    fun undo() {
        val s = history.undo(snapshot(value)) ?: return
        commit(toValue(TextState(s.text, s.selStart, s.selEnd)))
    }

    fun redo() {
        val s = history.redo(snapshot(value)) ?: return
        commit(toValue(TextState(s.text, s.selStart, s.selEnd)))
    }

    fun markSaved(text: String) {
        savedText = text
        isDirty = value.text != text
    }

    /** Detach from disk (file renamed outside / deleted): contents stay as unsaved. */
    fun detach() {
        uri = null
        savedText = ""
        isDirty = value.text.isNotEmpty()
    }

    private fun commit(v: TextFieldValue) {
        value = v
        isDirty = v.text != savedText
        canUndo = history.canUndo
        canRedo = history.canRedo
        onTextChanged(this)
    }
}
