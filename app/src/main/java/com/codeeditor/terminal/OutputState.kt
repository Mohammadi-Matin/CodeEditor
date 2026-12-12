package com.codeeditor.terminal

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.codeeditor.execution.Diagnostic
import com.codeeditor.execution.ExecutionStatus

enum class LineKind { STDOUT, STDERR, SYSTEM }

class OutputLine(val text: String, val kind: LineKind)

enum class PanelTab(val label: String) { OUTPUT("Output"), TERMINAL("Terminal"), PROBLEMS("Problems") }

class OutputState {
    val lines = mutableStateListOf<OutputLine>()
    val problems = mutableStateListOf<Diagnostic>()
    var status by mutableStateOf(ExecutionStatus.IDLE)
    var statusDetail by mutableStateOf("")

    /** Text fed to the program's standard input on the next run. Kept across runs. */
    var stdin by mutableStateOf("")
    var stdinFocused by mutableStateOf(false)

    fun clear() {
        lines.clear()
        problems.clear()
        status = ExecutionStatus.IDLE
        statusDetail = ""
    }

    fun add(text: String, kind: LineKind) {
        while (lines.size >= MAX_LINES) lines.removeAt(0)
        lines.add(OutputLine(text, kind))
    }

    companion object {
        const val MAX_LINES = 5000
    }
}
