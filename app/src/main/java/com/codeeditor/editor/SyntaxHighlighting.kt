package com.codeeditor.editor

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import com.codeeditor.core.designsystem.EditorColors
import com.codeeditor.core.model.Language

const val MAX_HIGHLIGHT_CHARS = 150_000

/** Remembers the last tokenization so cursor-only changes do not re-tokenize. */
class TokenCache {
    private var text: String? = null
    private var language: Language? = null
    private var tokens: List<Token> = emptyList()

    fun get(s: String, l: Language): List<Token> {
        val t = text
        if (t != null && language == l && (t === s || t == s)) return tokens
        tokens = SyntaxTokenizer.tokenize(s, l)
        text = s
        language = l
        return tokens
    }
}

/** Search matches to paint in the editor. */
class MatchHighlights(val starts: List<Int>, val length: Int, val currentStart: Int) {
    companion object {
        val NONE = MatchHighlights(emptyList(), 0, -1)
    }
}

class HighlightTransformation(
    private val cache: TokenCache,
    private val language: Language,
    private val colors: EditorColors,
    private val syntaxEnabled: Boolean,
    private val bracketPair: Pair<Int, Int>?,
    private val matches: MatchHighlights
) : VisualTransformation {

    private val styles: Map<TokenType, SpanStyle> =
        TokenType.values().associateWith { SpanStyle(color = colors.colorFor(it)) }

    override fun filter(text: AnnotatedString): TransformedText {
        val s = text.text
        val hasMatches = matches.starts.isNotEmpty() && matches.length > 0
        if (!syntaxEnabled && bracketPair == null && !hasMatches) {
            return TransformedText(text, OffsetMapping.Identity)
        }
        val b = AnnotatedString.Builder(s)
        if (syntaxEnabled) {
            for (t in cache.get(s, language)) {
                val style = styles[t.type] ?: continue
                b.addStyle(style, t.start, t.end)
            }
        }
        if (hasMatches) {
            val other = SpanStyle(background = colors.warning.copy(alpha = 0.30f))
            val current = SpanStyle(background = colors.accent.copy(alpha = 0.55f))
            for (m in matches.starts) {
                val end = m + matches.length
                if (m < 0 || end > s.length) continue
                b.addStyle(if (m == matches.currentStart) current else other, m, end)
            }
        }
        if (bracketPair != null) {
            val st = SpanStyle(background = Color.Gray.copy(alpha = 0.40f))
            val (a, c) = bracketPair
            if (a in s.indices) b.addStyle(st, a, a + 1)
            if (c in s.indices) b.addStyle(st, c, c + 1)
        }
        return TransformedText(b.toAnnotatedString(), OffsetMapping.Identity)
    }
}
