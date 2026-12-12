package com.codeeditor.editor

import com.codeeditor.core.model.Language
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorLogicTest {

    private fun types(src: String, lang: Language) =
        SyntaxTokenizer.tokenize(src, lang).map { src.substring(it.start, it.end) to it.type }

    @Test fun languageFromFileName() {
        assertEquals(Language.C, Language.fromFileName("a.c"))
        assertEquals(Language.CPP, Language.fromFileName("a.HPP"))
        assertEquals(Language.CPP, Language.fromFileName("x.h"))
        assertEquals(Language.PYTHON, Language.fromFileName("m.py"))
        assertEquals(Language.NOTEBOOK, Language.fromFileName("n.ipynb"))
        assertEquals(Language.PLAIN, Language.fromFileName("README"))
    }

    @Test fun tokenizeCBasics() {
        val src = "#include <stdio.h>\nint main() { // hi\n  printf(\"a\\\"b\"); /* x */ return 0x1F; }\n"
        val t = types(src, Language.C)
        assertTrue("#include <stdio.h>" to TokenType.PREPROCESSOR in t)
        assertTrue("int" to TokenType.TYPE in t)
        assertTrue("main" to TokenType.FUNCTION in t)
        assertTrue("// hi" to TokenType.COMMENT in t)
        assertTrue("printf" to TokenType.FUNCTION in t)
        assertTrue("\"a\\\"b\"" to TokenType.STRING in t)
        assertTrue("/* x */" to TokenType.COMMENT in t)
        assertTrue("return" to TokenType.KEYWORD in t)
        assertTrue("0x1F" to TokenType.NUMBER in t)
    }

    @Test fun tokenizeCppKeywordsAndPreprocessorContinuation() {
        val src = "#define X \\\n  1\nclass A { public: virtual void f() override; };"
        val t = types(src, Language.CPP)
        assertEquals("#define X \\\n  1", t.first().first)
        assertTrue("class" to TokenType.KEYWORD in t)
        assertTrue("virtual" to TokenType.KEYWORD in t)
    }

    @Test fun tokenizePython() {
        val src = "@dec.x\ndef foo(a):\n    \"\"\"doc\nstring\"\"\"\n    s = f'a{b}' # c\n    return len(a) + 1_000\nclass Bar: pass\n"
        val t = types(src, Language.PYTHON)
        assertTrue("@dec.x" to TokenType.DECORATOR in t)
        assertTrue("def" to TokenType.KEYWORD in t)
        assertTrue("foo" to TokenType.FUNCTION in t)
        assertTrue("\"\"\"doc\nstring\"\"\"" to TokenType.STRING in t)
        assertTrue("f'a{b}'" to TokenType.STRING in t)
        assertTrue("# c" to TokenType.COMMENT in t)
        assertTrue("len" to TokenType.BUILTIN in t)
        assertTrue("1_000" to TokenType.NUMBER in t)
        assertTrue("Bar" to TokenType.TYPE in t)
    }

    @Test fun tokensAreSortedAndWithinBounds() {
        val srcs = listOf("\"unterminated", "/* open", "'''abc", "x = \"a\\", "#", "", "1e+5 0x1e+5 .5")
        for (s in srcs) for (l in listOf(Language.C, Language.CPP, Language.PYTHON)) {
            var last = 0
            for (tk in SyntaxTokenizer.tokenize(s, l)) {
                assertTrue(tk.start >= last && tk.end >= tk.start && tk.end <= s.length)
                last = tk.end
            }
        }
    }

    @Test fun bracketMatching() {
        val s = "f(a[1], {b})"
        assertEquals(1 to 11, BracketMatcher.findPair(s, 2))
        assertEquals(1 to 11, BracketMatcher.findPair(s, 12))
        assertEquals(3 to 5, BracketMatcher.findPair(s, 4))
        assertNull(BracketMatcher.findPair("(()", 0))
    }

    @Test fun undoRedoAndCoalescing() {
        val h = UndoHistory()
        h.recordBeforeChange(EditSnapshot("", 0, 0), 1000)
        h.recordBeforeChange(EditSnapshot("a", 1, 1), 1100) // coalesced
        h.recordBeforeChange(EditSnapshot("ab", 2, 2), 3000) // new step
        assertTrue(h.canUndo)
        val u1 = h.undo(EditSnapshot("abc", 3, 3))!!
        assertEquals("ab", u1.text)
        val u2 = h.undo(EditSnapshot("ab", 2, 2))!!
        assertEquals("", u2.text)
        assertFalse(h.canUndo)
        assertEquals("ab", h.redo(EditSnapshot("", 0, 0))!!.text)
        assertTrue(h.canRedo)
        h.recordBeforeChange(EditSnapshot("x", 1, 1), 9000)
        assertFalse(h.canRedo)
    }

    @Test fun autoIndentAfterBraceAndBetweenBraces() {
        val cfg = EditConfig(tabSize = 4, language = Language.C)
        val old = TextState("  if (x) {", 10, 10)
        val typed = TextState("  if (x) {\n", 11, 11)
        val r = AutoEdit.process(old, typed, cfg)!!
        assertEquals("  if (x) {\n      ", r.text)
        assertEquals(r.text.length, r.selStart)

        val old2 = TextState("{}", 1, 1)
        val typed2 = TextState("{\n}", 2, 2)
        val r2 = AutoEdit.process(old2, typed2, cfg)!!
        assertEquals("{\n    \n}", r2.text)
        assertEquals(6, r2.selStart)
    }

    @Test fun autoIndentPythonColon() {
        val cfg = EditConfig(tabSize = 4, language = Language.PYTHON)
        val r = AutoEdit.process(TextState("def f():", 8, 8), TextState("def f():\n", 9, 9), cfg)!!
        assertEquals("def f():\n    ", r.text)
        assertNull(AutoEdit.process(TextState("x = 1", 5, 5), TextState("x = 1\n", 6, 6), cfg))
    }

    @Test fun autoCloseAndSkipOver() {
        val cfg = EditConfig(language = Language.C)
        val r = AutoEdit.process(TextState("", 0, 0), TextState("(", 1, 1), cfg)!!
        assertEquals("()", r.text); assertEquals(1, r.selStart)
        val skip = AutoEdit.process(TextState("()", 1, 1), TextState("())", 2, 2), cfg)!!
        assertEquals("()", skip.text); assertEquals(2, skip.selStart)
        val q = AutoEdit.process(TextState("", 0, 0), TextState("\"", 1, 1), cfg)!!
        assertEquals("\"\"", q.text)
        // apostrophe inside a word is not paired
        assertNull(AutoEdit.process(TextState("don", 3, 3), TextState("don'", 4, 4), cfg))
        // no auto close before an identifier
        assertNull(AutoEdit.process(TextState("x", 0, 0), TextState("(x", 1, 1), cfg))
        // disabled
        assertNull(AutoEdit.process(TextState("", 0, 0), TextState("(", 1, 1), cfg.copy(autoClose = false)))
    }

    @Test fun editOps() {
        val s = TextState("a\nb\nc", 0, 5)
        val ind = EditOps.indent(s, 2)
        assertEquals("  a\n  b\n  c", ind.text)
        val out = EditOps.outdent(TextState(ind.text, ind.selStart, ind.selEnd), 2)
        assertEquals("a\nb\nc", out.text)
        assertEquals("    ", EditOps.indent(TextState("x", 0, 0), 4).text.take(4))

        val t = TextState("abc\nde\nfghi", 2, 2)
        assertEquals(6, EditOps.moveCursor(t, Direction.DOWN).selStart)
        assertEquals(2, EditOps.moveCursor(EditOps.moveCursor(t, Direction.DOWN), Direction.UP).selStart)
        assertEquals(1, EditOps.moveCursor(t, Direction.LEFT).selStart)
        assertEquals(3, EditOps.moveCursor(t, Direction.RIGHT).selStart)
        assertEquals(1 to 1, EditOps.lineColumn("abc\nde", 0))
        assertEquals(2 to 2, EditOps.lineColumn("abc\nde", 5))

        val typed = EditOps.typeChar(TextState("f", 1, 1), '(', EditConfig(language = Language.C))
        assertEquals("f()", typed.text)
    }

    @Test fun findAndReplace() {
        val m = FindEngine.findAll("aXaxA", "a", false)
        assertEquals(listOf(0, 2, 4), m)
        assertEquals(listOf(0, 2), FindEngine.findAll("aXaxA", "a", true))
        assertEquals(1, FindEngine.nextMatch(m, 1))
        assertEquals(0, FindEngine.nextMatch(m, 5))
        assertEquals(2, FindEngine.previousMatch(m, 0))
        assertEquals("bXbxb" to 3, FindEngine.replaceAll("aXaxA", "a", "b", false))
        assertTrue(FindEngine.findAll("abc", "", true).isEmpty())
    }

    @Test fun completion() {
        val text = "int counter_value = 0;\nint cou"
        val s = CompletionProvider.suggestions(text, text.length, Language.C)
        assertTrue("cout" in CompletionProvider.suggestions(text, text.length, Language.CPP))
        assertTrue("counter_value" in s)
        assertFalse("cou" in s)
        val applied = CompletionProvider.apply(TextState(text, text.length, text.length), "counter_value")
        assertTrue(applied.text.endsWith("int counter_value"))
        assertNotNull(applied)
    }
}
