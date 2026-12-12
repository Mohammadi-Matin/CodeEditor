package com.codeeditor.editor

import com.codeeditor.core.model.Language

data class TextState(val text: String, val selStart: Int, val selEnd: Int) {
    val start: Int get() = minOf(selStart, selEnd)
    val end: Int get() = maxOf(selStart, selEnd)
    val isCollapsed: Boolean get() = selStart == selEnd
}

data class EditConfig(
    val tabSize: Int = 4,
    val autoIndent: Boolean = true,
    val autoClose: Boolean = true,
    val language: Language = Language.PLAIN
)

/** Reacts to a single typed character: auto-indent, auto-closing brackets/quotes, skip-over. */
object AutoEdit {

    private fun closerOf(open: Char): Char? = when (open) {
        '(' -> ')'
        '[' -> ']'
        '{' -> '}'
        else -> null
    }

    /** Returns an adjusted state, or null when the plain edit should be kept as is. */
    fun process(old: TextState, new: TextState, cfg: EditConfig): TextState? {
        if (!old.isCollapsed || !new.isCollapsed) return null
        if (new.text.length != old.text.length + 1) return null
        val p = new.selStart - 1
        if (p < 0 || p != old.selStart) return null
        if (!new.text.regionMatches(0, old.text, 0, p)) return null
        if (!new.text.regionMatches(p + 1, old.text, p, old.text.length - p)) return null

        val ch = new.text[p]
        val text = new.text
        val next: Char? = text.getOrNull(p + 1)

        if (ch == '\n') return if (cfg.autoIndent) handleNewline(text, p, cfg) else null
        if (!cfg.autoClose) return null

        if (ch == ')' || ch == ']' || ch == '}') {
            if (next == ch) return TextState(text.removeRange(p, p + 1), p + 1, p + 1)
            return null
        }
        if (ch == '(' || ch == '[' || ch == '{') {
            val closer = closerOf(ch)!!
            if (next == null || next.isWhitespace() || next == ')' || next == ']' || next == '}' || next == ';' || next == ',') {
                val t = text.substring(0, p + 1) + closer + text.substring(p + 1)
                return TextState(t, p + 1, p + 1)
            }
            return null
        }
        if (ch == '"' || ch == '\'') {
            if (next == ch) return TextState(text.removeRange(p, p + 1), p + 1, p + 1)
            val prev: Char? = text.getOrNull(p - 1)
            if (prev == ch) return null // building a triple quote
            if (ch == '\'' && prev != null && (prev.isLetterOrDigit() || prev == '_')) return null // apostrophe
            if (next != null && (next.isLetterOrDigit() || next == '_')) return null
            val t = text.substring(0, p + 1) + ch + text.substring(p + 1)
            return TextState(t, p + 1, p + 1)
        }
        return null
    }

    private fun handleNewline(text: String, p: Int, cfg: EditConfig): TextState? {
        val ls = if (p == 0) 0 else text.lastIndexOf('\n', p - 1) + 1
        val prevLine = text.substring(ls, p)
        val indent = prevLine.takeWhile { it == ' ' || it == '\t' }
        val trimmed = prevLine.trimEnd()
        val unit = " ".repeat(cfg.tabSize)
        val lastChar = trimmed.lastOrNull()
        val opensBlock = lastChar == '{' || lastChar == '(' || lastChar == '[' ||
            (cfg.language == Language.PYTHON && lastChar == ':')
        val extra = if (opensBlock) unit else ""
        val closerNext = lastChar?.let { closerOf(it) }
        val nextCh = text.getOrNull(p + 1)
        if (opensBlock && closerNext != null && nextCh == closerNext) {
            val before = text.substring(0, p + 1)
            val after = text.substring(p + 1)
            val t = before + indent + extra + "\n" + indent + after
            val cursor = p + 1 + indent.length + extra.length
            return TextState(t, cursor, cursor)
        }
        val add = indent + extra
        if (add.isEmpty()) return null
        val t = text.substring(0, p + 1) + add + text.substring(p + 1)
        val cursor = p + 1 + add.length
        return TextState(t, cursor, cursor)
    }
}
