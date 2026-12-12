package com.codeeditor.editor

object FindEngine {

    /** Start offsets of all non-overlapping matches, capped at [maxResults]. */
    fun findAll(text: String, query: String, caseSensitive: Boolean, maxResults: Int = 20_000): List<Int> {
        if (query.isEmpty()) return emptyList()
        val out = ArrayList<Int>()
        var i = text.indexOf(query, 0, ignoreCase = !caseSensitive)
        while (i >= 0 && out.size < maxResults) {
            out.add(i)
            i = text.indexOf(query, i + query.length, ignoreCase = !caseSensitive)
        }
        return out
    }

    /** Index into [matches] of the first match at/after [from] (wraps), or -1. */
    fun nextMatch(matches: List<Int>, from: Int): Int {
        if (matches.isEmpty()) return -1
        val idx = matches.indexOfFirst { it >= from }
        return if (idx >= 0) idx else 0
    }

    /** Index into [matches] of the last match strictly before [from] (wraps), or -1. */
    fun previousMatch(matches: List<Int>, from: Int): Int {
        if (matches.isEmpty()) return -1
        val idx = matches.indexOfLast { it < from }
        return if (idx >= 0) idx else matches.lastIndex
    }

    fun replaceAll(text: String, query: String, replacement: String, caseSensitive: Boolean): Pair<String, Int> {
        val matches = findAll(text, query, caseSensitive, Int.MAX_VALUE)
        if (matches.isEmpty()) return text to 0
        val sb = StringBuilder(text.length)
        var last = 0
        for (m in matches) {
            sb.append(text, last, m).append(replacement)
            last = m + query.length
        }
        sb.append(text, last, text.length)
        return sb.toString() to matches.size
    }
}
