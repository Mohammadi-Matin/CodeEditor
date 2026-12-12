package com.codeeditor.execution

import com.codeeditor.core.model.Language
import kotlinx.coroutines.flow.Flow

enum class Severity { ERROR, WARNING, INFO }

data class Diagnostic(
    val file: String,
    val line: Int,
    val column: Int,
    val severity: Severity,
    val message: String
)

data class RunRequest(
    val sessionId: String,
    val fileName: String,
    val language: Language,
    val source: String,
    val stdin: String = "",
    val timeoutMillis: Long = 60_000L
)

sealed interface ExecutionEvent {
    data object Started : ExecutionEvent
    /** A status line (where it runs, timing, memory). Shown as a system message. */
    data class Info(val text: String) : ExecutionEvent
    data class Stdout(val text: String) : ExecutionEvent
    data class Stderr(val text: String) : ExecutionEvent
    data class Problem(val diagnostic: Diagnostic) : ExecutionEvent
    /** Process finished. Only an exit code of 0 counts as success. */
    data class Exited(val code: Int) : ExecutionEvent
    /** The run could not be completed (timeout, crash, backend failure). Never a success. */
    data class Failed(val message: String) : ExecutionEvent
}

sealed interface Availability {
    data object Ready : Availability
    data class Missing(val reason: String) : Availability
}

/** A real execution backend. Implementations must never emit [ExecutionEvent.Exited] with 0 unless the process did. */
interface ExecutionAdapter {
    val id: String
    val displayName: String
    fun supports(language: Language): Boolean
    suspend fun availability(): Availability
    fun run(request: RunRequest): Flow<ExecutionEvent>
    suspend fun stop(sessionId: String)
}

class ExecutionRegistry(private val adapters: List<ExecutionAdapter>) {
    fun adapterFor(language: Language): ExecutionAdapter? = adapters.firstOrNull { it.supports(language) }
}

enum class ExecutionStatus(val label: String) {
    IDLE("Ready"),
    RUNNING("Running…"),
    SUCCEEDED("Finished (exit code 0)"),
    FAILED("Failed"),
    NOT_AVAILABLE("No runtime")
}
