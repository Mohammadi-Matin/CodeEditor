package com.codeeditor.editor

object BracketMatcher {
    private const val OPEN = "([{"
    private const val CLOSE = ")]}"

    /** Finds a bracket next to [cursor] and returns (openIndex, closeIndex), or null. */
    fun findPair(text: String, cursor: Int, maxScan: Int = 100_000): Pair<Int, Int>? {
        for (idx in intArrayOf(cursor - 1, cursor)) {
            if (idx < 0 || idx >= text.length) continue
            val ch = text[idx]
            val o = OPEN.indexOf(ch)
            if (o >= 0) {
                val m = scanForward(text, idx, ch, CLOSE[o], maxScan)
                if (m >= 0) return idx to m
            }
            val c = CLOSE.indexOf(ch)
            if (c >= 0) {
                val m = scanBackward(text, idx, OPEN[c], ch, maxScan)
                if (m >= 0) return m to idx
            }
        }
        return null
    }

    private fun scanForward(text: String, from: Int, open: Char, close: Char, maxScan: Int): Int {
        var depth = 0
        val end = minOf(text.length, from + maxScan)
        for (j in from until end) {
            val ch = text[j]
            if (ch == open) depth++
            else if (ch == close) {
                depth--
                if (depth == 0) return j
            }
        }
        return -1
    }

    private fun scanBackward(text: String, from: Int, open: Char, close: Char, maxScan: Int): Int {
        var depth = 0
        val stop = maxOf(0, from - maxScan)
        var j = from
        while (j >= stop) {
            val ch = text[j]
            if (ch == close) depth++
            else if (ch == open) {
                depth--
                if (depth == 0) return j
            }
            j--
        }
        return -1
    }
}
