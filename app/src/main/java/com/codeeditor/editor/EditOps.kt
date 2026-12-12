package com.codeeditor.editor

enum class Direction { LEFT, RIGHT, UP, DOWN }

/** Pure editing commands used by the symbol toolbar and key shortcuts. */
object EditOps {

    fun replaceSelection(state: TextState, insert: String): TextState {
        val t = state.text.substring(0, state.start) + insert + state.text.substring(state.end)
        val c = state.start + insert.length
        return TextState(t, c, c)
    }

    /** Types one character as if on the keyboard so auto-closing / indentation rules apply. */
    fun typeChar(state: TextState, ch: Char, cfg: EditConfig): TextState {
        val raw = replaceSelection(state, ch.toString())
        if (!state.isCollapsed) return raw
        return AutoEdit.process(state, raw, cfg) ?: raw
    }

    private fun lineStartOf(text: String, index: Int): Int =
        if (index <= 0) 0 else text.lastIndexOf('\n', index - 1) + 1

    fun indent(state: TextState, tabSize: Int): TextState {
        val unit = " ".repeat(tabSize)
        val text = state.text
        val multiLine = !state.isCollapsed && text.substring(state.start, state.end).contains('\n')
        if (!multiLine) return replaceSelection(state, unit)
        val firstLine = lineStartOf(text, state.start)
        val lastIdx = if (text[state.end - 1] == '\n') state.end - 1 else state.end
        val sb = StringBuilder()
        sb.append(text, 0, firstLine)
        var pos = firstLine
        var newStart = state.selStart
        var newEnd = state.selEnd
        while (pos <= lastIdx) {
            val le = text.indexOf('\n', pos).let { if (it < 0) text.length else it }
            sb.append(unit)
            if (state.selStart > pos) newStart += unit.length
            if (state.selEnd > pos) newEnd += unit.length
            sb.append(text, pos, le)
            if (le < text.length) sb.append('\n')
            pos = le + 1
            if (le >= text.length) break
        }
        if (pos <= text.length) sb.append(text, pos, text.length)
        return TextState(sb.toString(), newStart, newEnd)
    }

    fun outdent(state: TextState, tabSize: Int): TextState {
        val text = state.text
        val firstLine = lineStartOf(text, state.start)
        val endForLines = if (state.end > state.start && text[state.end - 1] == '\n') state.end - 1 else state.end
        val sb = StringBuilder()
        sb.append(text, 0, firstLine)
        var pos = firstLine
        var newStart = state.selStart
        var newEnd = state.selEnd
        while (pos <= endForLines) {
            val le = text.indexOf('\n', pos).let { if (it < 0) text.length else it }
            var remove = 0
            if (pos < le && text[pos] == '\t') remove = 1
            else while (remove < tabSize && pos + remove < le && text[pos + remove] == ' ') remove++
            if (remove > 0) {
                if (state.selStart > pos) newStart -= minOf(remove, state.selStart - pos)
                if (state.selEnd > pos) newEnd -= minOf(remove, state.selEnd - pos)
            }
            sb.append(text, pos + remove, le)
            if (le < text.length) sb.append('\n')
            pos = le + 1
            if (le >= text.length) break
        }
        if (pos <= text.length) sb.append(text, pos, text.length)
        return TextState(sb.toString(), newStart.coerceAtLeast(0), newEnd.coerceAtLeast(0))
    }

    fun moveCursor(state: TextState, dir: Direction): TextState {
        val text = state.text
        val pos = when (dir) {
            Direction.LEFT -> if (state.isCollapsed) maxOf(0, state.selStart - 1) else state.start
            Direction.RIGHT -> if (state.isCollapsed) minOf(text.length, state.selEnd + 1) else state.end
            Direction.UP -> {
                val cur = state.selEnd
                val ls = lineStartOf(text, cur)
                if (ls == 0) 0 else {
                    val col = cur - ls
                    val prevStart = lineStartOf(text, ls - 1)
                    minOf(prevStart + col, ls - 1)
                }
            }
            Direction.DOWN -> {
                val cur = state.selEnd
                val ls = lineStartOf(text, cur)
                val le = text.indexOf('\n', cur).let { if (it < 0) text.length else it }
                if (le >= text.length) text.length else {
                    val col = cur - ls
                    val nextStart = le + 1
                    val nextEnd = text.indexOf('\n', nextStart).let { if (it < 0) text.length else it }
                    minOf(nextStart + col, nextEnd)
                }
            }
        }
        return TextState(text, pos, pos)
    }

    /** Line (1-based) and column (1-based) of [offset]. */
    fun lineColumn(text: String, offset: Int): Pair<Int, Int> {
        val o = offset.coerceIn(0, text.length)
        var line = 1
        var last = -1
        var i = text.indexOf('\n')
        while (i in 0 until o) {
            line++
            last = i
            i = text.indexOf('\n', i + 1)
        }
        return line to (o - last)
    }
}
