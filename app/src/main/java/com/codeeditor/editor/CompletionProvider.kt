package com.codeeditor.editor

import com.codeeditor.core.model.Language

object CompletionProvider {

    fun currentPrefix(text: String, cursor: Int): String {
        var s = cursor.coerceIn(0, text.length)
        val end = s
        while (s > 0 && (text[s - 1].isLetterOrDigit() || text[s - 1] == '_')) s--
        return text.substring(s, end)
    }

    /** Keyword / identifier suggestions for the word being typed at [cursor]. */
    fun suggestions(text: String, cursor: Int, language: Language, limit: Int = 8): List<String> {
        val prefix = currentPrefix(text, cursor)
        if (prefix.length < 2) return emptyList()
        val result = LinkedHashSet<String>()
        Keywords.completionWords(language).filter { it.startsWith(prefix) && it != prefix }
            .sorted().forEach { result.add(it) }

        val from = maxOf(0, cursor - 60_000)
        val to = minOf(text.length, cursor + 60_000)
        val docWords = HashSet<String>()
        var i = from
        while (i < to) {
            if (text[i].isLetter() || text[i] == '_') {
                var e = i + 1
                while (e < to && (text[e].isLetterOrDigit() || text[e] == '_')) e++
                if (e - i >= 3 && e - i > prefix.length && text.startsWith(prefix, i)) {
                    // skip the word currently being typed
                    if (!(i + prefix.length == cursor && e == cursor)) docWords.add(text.substring(i, e))
                }
                i = e
            } else i++
        }
        docWords.sorted().forEach { result.add(it) }
        return result.take(limit)
    }

    fun apply(state: TextState, completion: String): TextState {
        val prefix = currentPrefix(state.text, state.selEnd)
        val start = state.selEnd - prefix.length
        val t = state.text.substring(0, start) + completion + state.text.substring(state.selEnd)
        val c = start + completion.length
        return TextState(t, c, c)
    }
}
