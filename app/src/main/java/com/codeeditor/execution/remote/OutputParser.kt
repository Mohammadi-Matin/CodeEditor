package com.codeeditor.execution.remote

import com.codeeditor.execution.Diagnostic
import com.codeeditor.execution.Severity

/** Turns compiler / interpreter text into structured problems for the Problems tab. */
object OutputParser {

    private val GCC = Regex("""^(?:[^\s:]+):(\d+):(\d+):\s+(fatal error|error|warning|note):\s+(.*)$""")
    private val GCC_NO_COL = Regex("""^(?:[^\s:]+):(\d+):\s+(fatal error|error|warning|note):\s+(.*)$""")
    private val PY_FRAME = Regex("""^\s*File "([^"]+)", line (\d+)""")

    fun gccDiagnostics(text: String, displayFile: String): List<Diagnostic> {
        val out = ArrayList<Diagnostic>()
        for (raw in text.lines()) {
            val line = raw.trimEnd()
            val m = GCC.find(line)
            if (m != null) {
                out.add(
                    Diagnostic(
                        displayFile, m.groupValues[1].toInt(), m.groupValues[2].toInt(),
                        severity(m.groupValues[3]), m.groupValues[4]
                    )
                )
                continue
            }
            val m2 = GCC_NO_COL.find(line)
            if (m2 != null) {
                out.add(
                    Diagnostic(
                        displayFile, m2.groupValues[1].toInt(), 1,
                        severity(m2.groupValues[2]), m2.groupValues[3]
                    )
                )
            }
        }
        return out
    }

    /** Uses the last frame of the traceback as the location and the last line as the message. */
    fun pythonDiagnostic(stderr: String, displayFile: String): Diagnostic? {
        if (!stderr.contains("Traceback (most recent call last)") && !stderr.contains("SyntaxError")) return null
        var line = -1
        for (l in stderr.lines()) {
            val m = PY_FRAME.find(l) ?: continue
            // Only frames from the user's script (Judge0 runs it as a file such as script.py)
            line = m.groupValues[2].toInt()
        }
        val message = stderr.trimEnd().lines().lastOrNull { it.isNotBlank() } ?: return null
        if (line < 1) return null
        return Diagnostic(displayFile, line, 1, Severity.ERROR, message.trim())
    }

    private fun severity(word: String) = when (word) {
        "warning" -> Severity.WARNING
        "note" -> Severity.INFO
        else -> Severity.ERROR
    }
}
