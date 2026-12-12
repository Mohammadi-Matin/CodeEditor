package com.codeeditor.execution

import com.codeeditor.core.model.Language
import com.codeeditor.execution.remote.Judge0Adapter
import com.codeeditor.execution.remote.Judge0Client
import com.codeeditor.execution.remote.JsonLite
import com.codeeditor.execution.remote.LanguageResolver
import com.codeeditor.execution.remote.OutputParser
import com.codeeditor.execution.remote.RemoteConfig
import com.codeeditor.execution.remote.RemoteLanguage
import com.codeeditor.execution.remote.parseHeaders
import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.InetSocketAddress
import java.util.Base64

/** A tiny fake Judge0 server so the real HTTP client, polling and mapping are exercised end to end. */
private class MockJudge0 : AutoCloseable {
    var mode429 = false
    var requiredHeader: Pair<String, String>? = null
    var rejectCompilerOptions = false
    var processingPolls = 0
    var lastCompilerOptions: String? = null
    var lastStdin: String? = null
    var lastLanguageId: Int? = null
    var languages = listOf(
        1 to "Python (2.7.17)", 2 to "Python (3.8.1)", 3 to "Python (3.12.5)", 4 to "Python for ML (3.11.2)",
        5 to "C (GCC 7.4.0)", 6 to "C (GCC 14.1.0)", 7 to "C (Clang 7.0.1)",
        8 to "C++ (GCC 9.2.0)", 9 to "C++ (GCC 14.1.0)", 10 to "C++ Test (GCC 14.1.0)"
    )
    private val polls = HashMap<String, Int>()
    private val sources = HashMap<String, String>()
    private var counter = 0

    private val server: HttpServer = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
        createContext("/") { ex -> handle(ex) }
        start()
    }
    val url: String get() = "http://127.0.0.1:${server.address.port}"

    private fun send(ex: HttpExchange, code: Int, body: String) {
        val bytes = body.toByteArray()
        ex.responseHeaders.add("Content-Type", "application/json")
        ex.sendResponseHeaders(code, bytes.size.toLong())
        ex.responseBody.use { it.write(bytes) }
    }

    private fun b64(s: String): String {
        val raw = Base64.getEncoder().encodeToString(s.toByteArray())
        return raw.chunked(60).joinToString("\n") + "\n" // Judge0 wraps lines
    }

    private fun handle(ex: HttpExchange) {
        try {
            val req = requiredHeader
            if (req != null && ex.requestHeaders.getFirst(req.first) != req.second) {
                send(ex, 403, """{"error":"forbidden"}"""); return
            }
            if (mode429) { send(ex, 429, """{"error":"Too many requests"}"""); return }
            val path = ex.requestURI.path
            if (ex.requestMethod == "GET" && path == "/languages") {
                send(ex, 200, JsonLite.stringify(languages.map { mapOf("id" to it.first, "name" to it.second) })); return
            }
            if (ex.requestMethod == "POST" && path == "/submissions") {
                @Suppress("UNCHECKED_CAST")
                val body = JsonLite.parse(ex.requestBody.readBytes().toString(Charsets.UTF_8)) as Map<String, Any?>
                if (rejectCompilerOptions && body.containsKey("compiler_options")) {
                    send(ex, 422, """{"compiler_options":["setting compiler_options is not allowed"]}"""); return
                }
                lastCompilerOptions = body["compiler_options"] as? String
                lastLanguageId = (body["language_id"] as Double).toInt()
                lastStdin = (body["stdin"] as? String)?.let { String(Base64.getDecoder().decode(it)) }
                val token = "tok${++counter}"
                sources[token] = String(Base64.getDecoder().decode(body["source_code"] as String))
                send(ex, 201, """{"token":"$token"}"""); return
            }
            if (ex.requestMethod == "GET" && path.startsWith("/submissions/")) {
                val token = path.removePrefix("/submissions/")
                val src = sources[token] ?: run { send(ex, 404, """{"error":"nope"}"""); return }
                val n = (polls[token] ?: 0) + 1
                polls[token] = n
                if (src.contains("SLOW") && n <= processingPolls) {
                    send(ex, 200, """{"status":{"id":2,"description":"Processing"}}"""); return
                }
                send(ex, 200, result(src)); return
            }
            send(ex, 404, "{}")
        } catch (t: Throwable) {
            send(ex, 500, """{"error":"${t.message}"}""")
        }
    }

    private fun result(src: String): String {
        fun res(id: Int, desc: String, out: String = "", err: String = "", comp: String = "", msg: String = "",
                exit: Int? = null, time: String = "0.012", mem: Int = 3200): String {
            val m = linkedMapOf<String, Any?>(
                "status" to mapOf("id" to id, "description" to desc),
                "stdout" to if (out.isEmpty()) null else b64(out),
                "stderr" to if (err.isEmpty()) null else b64(err),
                "compile_output" to if (comp.isEmpty()) null else b64(comp),
                "message" to if (msg.isEmpty()) null else b64(msg),
                "time" to time, "memory" to mem, "exit_code" to exit, "exit_signal" to null
            )
            return JsonLite.stringify(m)
        }
        return when {
            src.contains("COMPILE_ERROR") -> res(6, "Compilation Error",
                comp = "main.cpp: In function 'int main()':\nmain.cpp:3:12: error: expected ';' before '}' token\nmain.cpp:2:7: warning: unused variable 'x' [-Wunused-variable]\n")
            src.contains("PY_ERROR") -> res(11, "Runtime Error (NZEC)", err =
                "Traceback (most recent call last):\n  File \"script.py\", line 4, in <module>\n    print(1/0)\nZeroDivisionError: division by zero\n",
                msg = "Exited with error status 1", exit = 1)
            src.contains("SEGV") -> res(7, "Runtime Error (SIGSEGV)", exit = null)
            src.contains("TLE") -> res(5, "Time Limit Exceeded", time = "5.0")
            src.contains("INTERNAL") -> res(13, "Internal Error", msg = "worker offline")
            src.contains("EXIT3") -> res(11, "Runtime Error (NZEC)", exit = 3)
            else -> res(3, "Accepted", out = "héllo wörld ✓\n" + (lastStdin ?: ""), exit = 0)
        }
    }

    override fun close() = server.stop(0)
}

class RemoteExecutionTest {

    private fun req(lang: Language, src: String, stdin: String = "") =
        RunRequest("s1", "main.${if (lang == Language.PYTHON) "py" else "cpp"}", lang, src, stdin, timeoutMillis = 10_000)

    private fun run(server: MockJudge0, lang: Language, src: String, stdin: String = "", headers: Map<String, String> = emptyMap()): List<ExecutionEvent> =
        runBlocking {
            Judge0Adapter { RemoteConfig(server.url, headers, allowInsecure = true) }.run(req(lang, src, stdin)).toList()
        }

    // ---------------- pure pieces ----------------

    @Test fun jsonRoundTripAndEscapes() {
        val m = mapOf("a" to "line1\nline2 \"q\" \\ \t ü ✓", "n" to 5, "b" to true, "z" to null, "l" to listOf(1, "x"))
        val back = JsonLite.parse(JsonLite.stringify(m)) as Map<*, *>
        assertEquals("line1\nline2 \"q\" \\ \t ü ✓", back["a"])
        assertEquals(5.0, back["n"])
        assertEquals(true, back["b"])
        assertNull(back["z"])
        assertEquals(listOf(1.0, "x"), back["l"])
        assertEquals("é😀", JsonLite.parse("\"\\u00e9\\ud83d\\ude00\""))
        for (bad in listOf("{", "[1,", "{\"a\" 1}", "tru", "\"abc", "{} x")) {
            try { JsonLite.parse(bad); throw AssertionError("should fail: $bad") } catch (e: JsonLite.JsonException) { }
        }
    }

    @Test fun headerParsing() {
        val h = parseHeaders("X-Auth-Token: abc:def\n\nbad line\nX-RapidAPI-Host:  judge0-ce.p.rapidapi.com \n: nope\nEmpty:")
        assertEquals(mapOf("X-Auth-Token" to "abc:def", "X-RapidAPI-Host" to "judge0-ce.p.rapidapi.com"), h)
    }

    @Test fun languageResolverPicksNewestRealCompilers() {
        val all = MockJudge0().use { s -> s.languages.map { RemoteLanguage(it.first, it.second) } }
        val r = LanguageResolver.resolve(all)
        assertEquals("C (GCC 14.1.0)", r[Language.C]!!.name)
        assertEquals("C++ (GCC 14.1.0)", r[Language.CPP]!!.name)
        assertEquals("Python (3.12.5)", r[Language.PYTHON]!!.name)
        assertEquals("-std=c++20 -Wall -O2", LanguageResolver.compilerOptions(Language.CPP, r[Language.CPP]!!))
        assertEquals("-std=c++17 -Wall -O2", LanguageResolver.compilerOptions(Language.CPP, RemoteLanguage(1, "C++ (GCC 9.2.0)")))
        assertTrue(LanguageResolver.resolve(listOf(RemoteLanguage(1, "Ruby (2.7.0)"))).isEmpty())
    }

    @Test fun parsesGccAndPythonDiagnostics() {
        val d = OutputParser.gccDiagnostics(
            "main.cpp: In function 'int main()':\nmain.cpp:3:12: error: expected ';' before '}' token\nmain.cpp:2:7: warning: unused variable 'x'\nmain.cpp:9: error: old style\nnoise: here", "a.cpp")
        assertEquals(3, d.size)
        assertEquals(Severity.ERROR, d[0].severity); assertEquals(3, d[0].line); assertEquals(12, d[0].column)
        assertEquals("a.cpp", d[0].file)
        assertEquals(Severity.WARNING, d[1].severity)
        assertEquals(1, d[2].column)
        val p = OutputParser.pythonDiagnostic("Traceback (most recent call last):\n  File \"script.py\", line 4, in <module>\n    x\nNameError: name 'x' is not defined\n", "t.py")!!
        assertEquals(4, p.line); assertEquals("NameError: name 'x' is not defined", p.message)
        assertNull(OutputParser.pythonDiagnostic("just some text", "t.py"))
    }

    // ---------------- end to end against the mock server ----------------

    @Test fun successShowsOutputAndExitZero() {
        MockJudge0().use { s ->
            val ev = run(s, Language.CPP, "int main(){}", stdin = "typed input")
            assertTrue(ev.first() is ExecutionEvent.Started)
            val out = ev.filterIsInstance<ExecutionEvent.Stdout>().joinToString("") { it.text }
            assertEquals("héllo wörld ✓\ntyped input", out)
            assertEquals(ExecutionEvent.Exited(0), ev.last())
            assertTrue(ev.filterIsInstance<ExecutionEvent.Info>().any { it.text.contains("Ran remotely") && it.text.contains("C++ (GCC 14.1.0)") })
            assertEquals(9, s.lastLanguageId)
            assertEquals("-std=c++20 -Wall -O2", s.lastCompilerOptions)
        }
    }

    @Test fun pythonUsesPython3() {
        MockJudge0().use { s ->
            val ev = run(s, Language.PYTHON, "print('x')")
            assertEquals(3, s.lastLanguageId)
            assertNull(s.lastCompilerOptions)
            assertEquals(ExecutionEvent.Exited(0), ev.last())
        }
    }

    @Test fun compileErrorIsAFailureWithProblems() {
        MockJudge0().use { s ->
            val ev = run(s, Language.CPP, "COMPILE_ERROR")
            assertTrue(ev.last() is ExecutionEvent.Failed)
            assertFalse(ev.any { it is ExecutionEvent.Exited })
            val probs = ev.filterIsInstance<ExecutionEvent.Problem>().map { it.diagnostic }
            assertEquals(2, probs.size)
            assertEquals(3, probs[0].line)
            assertTrue(ev.filterIsInstance<ExecutionEvent.Stderr>().any { it.text.contains("expected ';'") })
        }
    }

    @Test fun nonZeroExitAndCrashesAreNeverSuccess() {
        MockJudge0().use { s ->
            val py = run(s, Language.PYTHON, "PY_ERROR")
            assertEquals(ExecutionEvent.Exited(1), py.last())
            assertEquals(4, py.filterIsInstance<ExecutionEvent.Problem>().single().diagnostic.line)
            assertEquals(ExecutionEvent.Exited(3), run(s, Language.C, "EXIT3").last())
            val segv = run(s, Language.C, "SEGV").last()
            assertTrue(segv is ExecutionEvent.Failed && segv.message.contains("SIGSEGV"))
            val tle = run(s, Language.C, "TLE").last()
            assertTrue(tle is ExecutionEvent.Failed && tle.message.contains("Time limit"))
            val internal = run(s, Language.C, "INTERNAL").last()
            assertTrue(internal is ExecutionEvent.Failed && internal.message.contains("worker offline"))
        }
    }

    @Test fun pollsUntilFinished() {
        MockJudge0().use { s ->
            s.processingPolls = 3
            val ev = run(s, Language.PYTHON, "SLOW")
            assertEquals(ExecutionEvent.Exited(0), ev.last())
        }
    }

    @Test fun rateLimitAuthAndOptionRetry() {
        MockJudge0().use { s ->
            s.mode429 = true
            val rl = run(s, Language.PYTHON, "x").last()
            assertTrue(rl is ExecutionEvent.Failed && rl.message.contains("rate limiting"))
            s.mode429 = false

            s.requiredHeader = "X-Auth-Token" to "secret"
            val denied = run(s, Language.PYTHON, "x").last()
            assertTrue(denied is ExecutionEvent.Failed && denied.message.contains("credentials"))
            val ok = run(s, Language.PYTHON, "x", headers = mapOf("X-Auth-Token" to "secret")).last()
            assertEquals(ExecutionEvent.Exited(0), ok)
            s.requiredHeader = null

            s.rejectCompilerOptions = true
            val retried = run(s, Language.CPP, "int main(){}")
            assertEquals(ExecutionEvent.Exited(0), retried.last())
            assertNull(s.lastCompilerOptions)
        }
    }

    @Test fun unreachableServerAndMissingRuntimeAreClearErrors() {
        val dead = MockJudge0().use { it.url } // server is stopped after use
        val ev = runBlocking { Judge0Adapter { RemoteConfig(dead, allowInsecure = true) }.run(req(Language.PYTHON, "x")).toList() }
        val last = ev.last()
        assertTrue(last is ExecutionEvent.Failed && last.message.contains("Cannot reach"))
        assertFalse(ev.any { it is ExecutionEvent.Exited })

        MockJudge0().use { s ->
            s.languages = listOf(1 to "Ruby (2.7.0)")
            val l = run(s, Language.PYTHON, "x").last()
            assertTrue(l is ExecutionEvent.Failed && l.message.contains("no Python runtime"))
        }
        // https is required unless explicitly allowed
        val insecure = runBlocking { Judge0Adapter { RemoteConfig("http://example.com") }.run(req(Language.PYTHON, "x")).toList() }
        assertTrue((insecure.last() as ExecutionEvent.Failed).message.contains("https://"))
    }

    @Test fun availabilityReflectsServer() {
        MockJudge0().use { s ->
            val a = Judge0Adapter { RemoteConfig(s.url, allowInsecure = true) }
            assertEquals(Availability.Ready, runBlocking { a.availability() })
            assertTrue(runBlocking { Judge0Adapter { RemoteConfig("") }.availability() } is Availability.Missing)
        }
        val client = Judge0Client(RemoteConfig("http://127.0.0.1:1", allowInsecure = true))
        assertTrue(runCatching { runBlocking { client.languages() } }.isFailure)
    }
}
