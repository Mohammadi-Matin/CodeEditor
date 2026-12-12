package com.codeeditor.editor

import com.codeeditor.core.model.Language

enum class TokenType { KEYWORD, TYPE, STRING, NUMBER, COMMENT, PREPROCESSOR, FUNCTION, BUILTIN, DECORATOR }

class Token(val start: Int, val end: Int, val type: TokenType)

object Keywords {
    val C_KEYWORDS = setOf(
        "auto", "break", "case", "const", "continue", "default", "do", "else", "enum", "extern",
        "for", "goto", "if", "inline", "register", "restrict", "return", "sizeof", "static",
        "struct", "switch", "typedef", "union", "volatile", "while", "NULL", "true", "false"
    )
    val C_TYPES = setOf(
        "void", "char", "short", "int", "long", "float", "double", "signed", "unsigned", "bool",
        "size_t", "ssize_t", "int8_t", "int16_t", "int32_t", "int64_t", "uint8_t", "uint16_t",
        "uint32_t", "uint64_t", "intptr_t", "uintptr_t", "FILE", "wchar_t", "ptrdiff_t"
    )
    val CPP_KEYWORDS = C_KEYWORDS + setOf(
        "alignas", "alignof", "and", "catch", "class", "concept", "consteval", "constexpr",
        "constinit", "co_await", "co_return", "co_yield", "decltype", "delete", "dynamic_cast",
        "explicit", "export", "final", "friend", "mutable", "namespace", "new", "noexcept",
        "not", "nullptr", "operator", "or", "override", "private", "protected", "public",
        "reinterpret_cast", "requires", "static_assert", "static_cast", "template", "this",
        "thread_local", "throw", "try", "typeid", "typename", "using", "virtual", "const_cast"
    )
    val CPP_TYPES = C_TYPES + setOf(
        "string", "vector", "map", "set", "unordered_map", "unordered_set", "array", "pair",
        "tuple", "list", "deque", "queue", "stack", "optional", "variant", "shared_ptr",
        "unique_ptr", "weak_ptr", "wstring", "string_view", "nullptr_t", "char8_t", "char16_t",
        "char32_t"
    )
    val PY_KEYWORDS = setOf(
        "False", "None", "True", "and", "as", "assert", "async", "await", "break", "class",
        "continue", "def", "del", "elif", "else", "except", "finally", "for", "from", "global",
        "if", "import", "in", "is", "lambda", "nonlocal", "not", "or", "pass", "raise", "return",
        "try", "while", "with", "yield"
    )
    val PY_BUILTINS = setOf(
        "print", "len", "range", "int", "str", "float", "bool", "list", "dict", "set", "tuple",
        "input", "open", "type", "isinstance", "enumerate", "zip", "map", "filter", "sorted",
        "sum", "min", "max", "abs", "round", "any", "all", "reversed", "super", "self", "cls",
        "object", "repr", "format", "iter", "next", "hasattr", "getattr", "setattr", "bytes",
        "Exception", "ValueError", "TypeError", "KeyError", "IndexError", "RuntimeError"
    )

    fun completionWords(language: Language): Set<String> = when (language) {
        Language.C -> C_KEYWORDS + C_TYPES + setOf("printf", "scanf", "malloc", "free", "include", "define", "main")
        Language.CPP -> CPP_KEYWORDS + CPP_TYPES + setOf("cout", "cin", "endl", "std", "include", "define", "main", "printf")
        Language.PYTHON -> PY_KEYWORDS + PY_BUILTINS
        else -> emptySet()
    }
}

object SyntaxTokenizer {

    fun tokenize(text: String, language: Language): List<Token> = when (language) {
        Language.C -> tokenizeC(text, false)
        Language.CPP -> tokenizeC(text, true)
        Language.PYTHON -> tokenizePython(text)
        else -> emptyList()
    }

    private fun lineEnd(text: String, from: Int): Int {
        val i = text.indexOf('\n', from)
        return if (i < 0) text.length else i
    }

    private fun isIdentStart(c: Char) = c == '_' || c.isLetter()
    private fun isIdentPart(c: Char) = c == '_' || c.isLetterOrDigit()

    /** Returns the end index (exclusive) of a number literal starting at [start]. */
    private fun scanNumber(text: String, start: Int): Int {
        val n = text.length
        val isHex = start + 1 < n && text[start] == '0' && (text[start + 1] == 'x' || text[start + 1] == 'X')
        var i = start
        while (i < n) {
            val c = text[i]
            if (c.isLetterOrDigit() || c == '_' || c == '.') {
                i++
            } else if (c == '\'' && i + 1 < n && text[i + 1].isLetterOrDigit() && i > start) {
                i++ // C++14 digit separator
            } else if ((c == '+' || c == '-') && i > start && !isHex &&
                (text[i - 1] == 'e' || text[i - 1] == 'E')
            ) {
                i++
            } else {
                break
            }
        }
        return i
    }

    /** End (exclusive) of a quoted string whose opening quote is at [quoteIdx]. */
    private fun scanQuoted(text: String, quoteIdx: Int, allowTriple: Boolean): Int {
        val n = text.length
        val q = text[quoteIdx]
        if (allowTriple && text.startsWith("$q$q$q", quoteIdx)) {
            var j = quoteIdx + 3
            while (j < n) {
                if (text[j] == '\\') j += 2
                else if (text.startsWith("$q$q$q", j)) return j + 3
                else j++
            }
            return n
        }
        var j = quoteIdx + 1
        while (j < n) {
            val ch = text[j]
            if (ch == '\\') j += 2
            else if (ch == q) return j + 1
            else if (ch == '\n') return j
            else j++
        }
        return n
    }

    private fun nextNonSpaceIs(text: String, from: Int, ch: Char): Boolean {
        var i = from
        while (i < text.length && (text[i] == ' ' || text[i] == '\t')) i++
        return i < text.length && text[i] == ch
    }

    private fun tokenizeC(text: String, cpp: Boolean): List<Token> {
        val keywords = if (cpp) Keywords.CPP_KEYWORDS else Keywords.C_KEYWORDS
        val types = if (cpp) Keywords.CPP_TYPES else Keywords.C_TYPES
        val out = ArrayList<Token>()
        val n = text.length
        var i = 0
        var lineStart = true
        while (i < n) {
            val c = text[i]
            val wasLineStart = lineStart
            if (c == '\n') {
                lineStart = true
                i++
                continue
            }
            if (c == ' ' || c == '\t' || c == '\r') {
                i++
                continue
            }
            lineStart = false
            when {
                c == '/' && i + 1 < n && text[i + 1] == '/' -> {
                    val e = lineEnd(text, i)
                    out.add(Token(i, e, TokenType.COMMENT))
                    i = e
                }
                c == '/' && i + 1 < n && text[i + 1] == '*' -> {
                    val close = text.indexOf("*/", i + 2)
                    val e = if (close < 0) n else close + 2
                    out.add(Token(i, e, TokenType.COMMENT))
                    i = e
                }
                c == '#' && wasLineStart -> {
                    var e = i
                    while (true) {
                        val le = lineEnd(text, e)
                        var k = le
                        if (k > e && text[k - 1] == '\r') k--
                        if (le < n && k > e && text[k - 1] == '\\') {
                            e = le + 1
                            if (e >= n) { e = n; break }
                        } else {
                            e = le
                            break
                        }
                    }
                    out.add(Token(i, e, TokenType.PREPROCESSOR))
                    i = e
                }
                c == '"' || c == '\'' -> {
                    val e = scanQuoted(text, i, false)
                    out.add(Token(i, minOf(e, n), TokenType.STRING))
                    i = minOf(e, n)
                }
                c.isDigit() || (c == '.' && i + 1 < n && text[i + 1].isDigit()) -> {
                    val e = scanNumber(text, i)
                    out.add(Token(i, e, TokenType.NUMBER))
                    i = e
                }
                isIdentStart(c) -> {
                    var e = i + 1
                    while (e < n && isIdentPart(text[e])) e++
                    val word = text.substring(i, e)
                    when {
                        word in keywords -> out.add(Token(i, e, TokenType.KEYWORD))
                        word in types -> out.add(Token(i, e, TokenType.TYPE))
                        nextNonSpaceIs(text, e, '(') -> out.add(Token(i, e, TokenType.FUNCTION))
                    }
                    i = e
                }
                else -> i++
            }
        }
        return out
    }

    private fun tokenizePython(text: String): List<Token> {
        val out = ArrayList<Token>()
        val n = text.length
        var i = 0
        var lineStart = true
        var prevWord = ""
        while (i < n) {
            val c = text[i]
            val wasLineStart = lineStart
            if (c == '\n') {
                lineStart = true
                i++
                continue
            }
            if (c == ' ' || c == '\t' || c == '\r') {
                i++
                continue
            }
            lineStart = false
            when {
                c == '#' -> {
                    val e = lineEnd(text, i)
                    out.add(Token(i, e, TokenType.COMMENT))
                    i = e
                }
                c == '"' || c == '\'' -> {
                    val e = minOf(scanQuoted(text, i, true), n)
                    out.add(Token(i, e, TokenType.STRING))
                    i = e
                    prevWord = ""
                }
                c == '@' && wasLineStart && i + 1 < n && isIdentStart(text[i + 1]) -> {
                    var e = i + 1
                    while (e < n && (isIdentPart(text[e]) || text[e] == '.')) e++
                    out.add(Token(i, e, TokenType.DECORATOR))
                    i = e
                }
                c.isDigit() || (c == '.' && i + 1 < n && text[i + 1].isDigit()) -> {
                    val e = scanNumber(text, i)
                    out.add(Token(i, e, TokenType.NUMBER))
                    i = e
                    prevWord = ""
                }
                isIdentStart(c) -> {
                    var e = i + 1
                    while (e < n && isIdentPart(text[e])) e++
                    val word = text.substring(i, e)
                    if (e < n && (text[e] == '"' || text[e] == '\'') && word.length <= 2 &&
                        word.all { it in "rRbBuUfF" }
                    ) {
                        val se = minOf(scanQuoted(text, e, true), n)
                        out.add(Token(i, se, TokenType.STRING))
                        i = se
                        prevWord = ""
                        continue
                    }
                    when {
                        word in Keywords.PY_KEYWORDS -> out.add(Token(i, e, TokenType.KEYWORD))
                        prevWord == "def" -> out.add(Token(i, e, TokenType.FUNCTION))
                        prevWord == "class" -> out.add(Token(i, e, TokenType.TYPE))
                        word in Keywords.PY_BUILTINS -> out.add(Token(i, e, TokenType.BUILTIN))
                        nextNonSpaceIs(text, e, '(') -> out.add(Token(i, e, TokenType.FUNCTION))
                    }
                    prevWord = word
                    i = e
                }
                else -> {
                    i++
                    prevWord = ""
                }
            }
        }
        return out
    }
}
