package com.codeeditor.execution.remote

import com.codeeditor.core.model.Language
import com.codeeditor.execution.Availability
import com.codeeditor.execution.ExecutionAdapter
import com.codeeditor.execution.ExecutionEvent
import com.codeeditor.execution.RunRequest
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

object LanguageResolver {
    private val C_RE = Regex("""^C \(GCC (\d+(?:\.\d+)*)\)$""")
    private val CPP_RE = Regex("""^C\+\+ \(GCC (\d+(?:\.\d+)*)\)$""")
    private val PY_RE = Regex("""^Python \((3(?:\.\d+)*)\)$""")

    private fun version(s: String): List<Int> = s.split('.').map { it.toIntOrNull() ?: 0 }

    private fun compare(a: List<Int>, b: List<Int>): Int {
        for (i in 0 until maxOf(a.size, b.size)) {
            val x = a.getOrElse(i) { 0 }
            val y = b.getOrElse(i) { 0 }
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    private fun newest(all: List<RemoteLanguage>, re: Regex): RemoteLanguage? =
        all.mapNotNull { l -> re.find(l.name)?.let { l to version(it.groupValues[1]) } }
            .maxWithOrNull { a, b -> compare(a.second, b.second) }
            ?.first

    /** Picks the newest GCC for C / C++ and the newest CPython 3 from the server's language list. */
    fun resolve(all: List<RemoteLanguage>): Map<Language, RemoteLanguage> {
        val out = LinkedHashMap<Language, RemoteLanguage>()
        newest(all, C_RE)?.let { out[Language.C] = it }
        newest(all, CPP_RE)?.let { out[Language.CPP] = it }
        newest(all, PY_RE)?.let { out[Language.PYTHON] = it }
        return out
    }

    private fun gccMajor(name: String): Int =
        Regex("""GCC (\d+)""").find(name)?.groupValues?.get(1)?.toIntOrNull() ?: 0

    fun compilerOptions(language: Language, rl: RemoteLanguage): String? = when (language) {
        Language.C -> "-Wall -O2"
        Language.CPP -> if (gccMajor(rl.name) >= 11) "-std=c++20 -Wall -O2" else "-std=c++17 -Wall -O2"
        else -> null
    }
}

/** Turns a finished Judge0 submission into execution events. Success only ever comes from a real exit code 0. */
object ResultMapper {

    private fun nl(s: String) = if (s.endsWith("\n")) s else s + "\n"

    fun map(fileName: String, language: Language, languageName: String, host: String, r: JudgeResult): List<ExecutionEvent> {
        val ev = ArrayList<ExecutionEvent>()
        if (r.compileOutput.isNotBlank()) {
            ev += ExecutionEvent.Stderr(nl(r.compileOutput))
            if (language == Language.C || language == Language.CPP) {
                OutputParser.gccDiagnostics(r.compileOutput, fileName).forEach { ev += ExecutionEvent.Problem(it) }
            }
        }
        if (r.stdout.isNotEmpty()) ev += ExecutionEvent.Stdout(r.stdout)
        if (r.stderr.isNotEmpty()) {
            ev += ExecutionEvent.Stderr(nl(r.stderr))
            if (language == Language.PYTHON) {
                OutputParser.pythonDiagnostic(r.stderr, fileName)?.let { ev += ExecutionEvent.Problem(it) }
            }
        }
        val stats = buildList {
            r.timeSeconds?.let { add("$it s") }
            r.memoryKb?.let { add(if (it >= 1024) String.format(java.util.Locale.ROOT, "%.1f MB", it / 1024.0) else "$it KB") }
        }
        ev += ExecutionEvent.Info(
            "Ran remotely on $host · $languageName" + if (stats.isEmpty()) "" else " · " + stats.joinToString(" · ")
        )

        when (r.statusId) {
            3 -> ev += ExecutionEvent.Exited(r.exitCode ?: 0)
            5 -> ev += ExecutionEvent.Failed("Time limit exceeded (the server stops long-running programs).")
            6 -> ev += ExecutionEvent.Failed("Compilation failed.")
            in 7..12 -> {
                val code = r.exitCode
                if (code != null && code != 0) ev += ExecutionEvent.Exited(code)
                else ev += ExecutionEvent.Failed("Runtime error: ${r.statusText.ifBlank { "the program crashed" }}")
            }
            13 -> ev += ExecutionEvent.Failed(
                "The server reported an internal error" + if (r.message.isNotBlank()) ": ${r.message.trim()}" else "."
            )
            14 -> ev += ExecutionEvent.Failed("The server could not execute the program (exec format error).")
            else -> ev += ExecutionEvent.Failed("Unexpected status ${r.statusId}: ${r.statusText}")
        }
        return ev
    }
}

/** Runs C, C++ and Python on a Judge0 server. Everything here is REMOTE execution and is labelled as such. */
class Judge0Adapter(private val configProvider: () -> RemoteConfig) : ExecutionAdapter {

    override val id = "judge0-remote"
    override val displayName = "Remote (Judge0)"

    private val cache = HashMap<String, Map<Language, RemoteLanguage>>()

    override fun supports(language: Language) =
        language == Language.C || language == Language.CPP || language == Language.PYTHON

    private suspend fun languagesFor(cfg: RemoteConfig): Map<Language, RemoteLanguage> {
        val key = cfg.baseUrl.trim() + "|" + cfg.headers.hashCode()
        synchronized(cache) { cache[key] }?.let { return it }
        val resolved = LanguageResolver.resolve(Judge0Client(cfg).languages())
        synchronized(cache) { cache[key] = resolved }
        return resolved
    }

    override suspend fun availability(): Availability {
        val cfg = configProvider()
        if (cfg.baseUrl.isBlank()) return Availability.Missing("No execution server is set. Add one in Settings → Remote execution.")
        return try {
            languagesFor(cfg)
            Availability.Ready
        } catch (e: RemoteException) {
            Availability.Missing(e.message ?: "The execution server is not reachable.")
        }
    }

    override fun run(request: RunRequest): Flow<ExecutionEvent> = flow {
        emit(ExecutionEvent.Started)
        val cfg = configProvider()
        val client = Judge0Client(cfg)
        try {
            val langs = languagesFor(cfg)
            val rl = langs[request.language]
            if (rl == null) {
                emit(ExecutionEvent.Failed("The server at ${cfg.host} has no ${request.language.displayName} runtime."))
                return@flow
            }
            emit(ExecutionEvent.Info("Sending to ${cfg.host} (${rl.name}) — your code leaves this device."))
            val token = client.submit(rl.id, request.source, request.stdin, LanguageResolver.compilerOptions(request.language, rl))

            val deadline = System.currentTimeMillis() + request.timeoutMillis
            var wait = 400L
            while (true) {
                val res = client.fetch(token)
                if (res.statusId >= 3) {
                    for (e in ResultMapper.map(request.fileName, request.language, rl.name, cfg.host, res)) emit(e)
                    return@flow
                }
                if (System.currentTimeMillis() > deadline) {
                    emit(ExecutionEvent.Failed("Gave up waiting for the server after ${request.timeoutMillis / 1000} s."))
                    return@flow
                }
                delay(wait)
                wait = minOf(wait * 3 / 2, 2000L)
            }
        } catch (e: RemoteException) {
            emit(ExecutionEvent.Failed(e.message ?: "Remote execution failed."))
        }
    }

    /** Remote jobs cannot be aborted; cancelling the collector stops waiting for the result. */
    override suspend fun stop(sessionId: String) = Unit
}
