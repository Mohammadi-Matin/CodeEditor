package com.codeeditor.execution.remote

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.util.Base64

class RemoteConfig(
    val baseUrl: String,
    val headers: Map<String, String> = emptyMap(),
    /** Only for tests / local servers. Android itself blocks cleartext HTTP. */
    val allowInsecure: Boolean = false
) {
    val host: String
        get() = runCatching { URL(baseUrl.trim()).host }.getOrDefault(baseUrl)
}

/** Parses "Name: value" lines (one per line). */
fun parseHeaders(text: String): Map<String, String> {
    val out = LinkedHashMap<String, String>()
    for (line in text.lines()) {
        val i = line.indexOf(':')
        if (i <= 0) continue
        val name = line.substring(0, i).trim()
        val value = line.substring(i + 1).trim()
        if (name.isNotEmpty() && value.isNotEmpty()) out[name] = value
    }
    return out
}

class RemoteException(val kind: Kind, message: String) : Exception(message) {
    enum class Kind { NETWORK, RATE_LIMIT, AUTH, BAD_REQUEST, SERVER, PROTOCOL }
}

data class RemoteLanguage(val id: Int, val name: String)

class JudgeResult(
    val statusId: Int,
    val statusText: String,
    val stdout: String,
    val stderr: String,
    val compileOutput: String,
    val message: String,
    val timeSeconds: String?,
    val memoryKb: Int?,
    val exitCode: Int?,
    val exitSignal: Int?
)

/** Client for the Judge0 CE REST API (https://ce.judge0.com is the public community instance). */
class Judge0Client(private val config: RemoteConfig) {

    private fun base(): String = config.baseUrl.trim().trimEnd('/')

    private suspend fun request(method: String, path: String, body: String? = null): Pair<Int, String> =
        withContext(Dispatchers.IO) {
            val baseUrl = base()
            if (baseUrl.isEmpty()) throw RemoteException(RemoteException.Kind.BAD_REQUEST, "No server URL is set.")
            if (!config.allowInsecure && !baseUrl.startsWith("https://")) {
                throw RemoteException(RemoteException.Kind.BAD_REQUEST, "The server URL must start with https://")
            }
            val conn = try {
                URL(baseUrl + path).openConnection() as HttpURLConnection
            } catch (e: Exception) {
                throw RemoteException(RemoteException.Kind.BAD_REQUEST, "Invalid server URL: ${e.message}")
            }
            try {
                conn.requestMethod = method
                conn.connectTimeout = 10_000
                conn.readTimeout = 25_000
                conn.setRequestProperty("Accept", "application/json")
                conn.setRequestProperty("User-Agent", "CodeEditor-Android")
                for ((k, v) in config.headers) {
                    try {
                        conn.setRequestProperty(k, v)
                    } catch (e: IllegalArgumentException) {
                        throw RemoteException(RemoteException.Kind.BAD_REQUEST, "Invalid HTTP header \"$k\".")
                    }
                }
                if (body != null) {
                    conn.doOutput = true
                    conn.setRequestProperty("Content-Type", "application/json")
                    conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
                }
                val code = conn.responseCode
                val stream = if (code in 200..299) conn.inputStream else conn.errorStream
                val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
                code to text
            } catch (e: RemoteException) {
                throw e
            } catch (e: IOException) {
                throw RemoteException(
                    RemoteException.Kind.NETWORK,
                    "Cannot reach ${config.host}. Check your internet connection. (${e.message ?: e.javaClass.simpleName})"
                )
            } finally {
                conn.disconnect()
            }
        }

    private fun fail(code: Int, body: String): Nothing {
        val detail = body.take(300).trim()
        when {
            code == 429 -> throw RemoteException(
                RemoteException.Kind.RATE_LIMIT,
                "The server is rate limiting requests (HTTP 429). Wait a moment and run again."
            )
            code == 401 || code == 403 -> throw RemoteException(
                RemoteException.Kind.AUTH,
                "The server rejected the request (HTTP $code). Check the credentials in Settings."
            )
            code == 422 || code == 400 -> throw RemoteException(RemoteException.Kind.BAD_REQUEST, "The server refused the request: $detail")
            code >= 500 -> throw RemoteException(RemoteException.Kind.SERVER, "The server had an error (HTTP $code). Try again later.")
            else -> throw RemoteException(RemoteException.Kind.PROTOCOL, "Unexpected response (HTTP $code): $detail")
        }
    }

    private fun parseObject(text: String): Map<String, Any?> {
        val v = try {
            JsonLite.parse(text)
        } catch (e: JsonLite.JsonException) {
            throw RemoteException(RemoteException.Kind.PROTOCOL, "The server sent an unreadable response. Is this a Judge0 server?")
        }
        @Suppress("UNCHECKED_CAST")
        return (v as? Map<String, Any?>)
            ?: throw RemoteException(RemoteException.Kind.PROTOCOL, "The server sent an unexpected response.")
    }

    suspend fun languages(): List<RemoteLanguage> {
        val (code, body) = request("GET", "/languages")
        if (code !in 200..299) fail(code, body)
        val v = try {
            JsonLite.parse(body)
        } catch (e: JsonLite.JsonException) {
            throw RemoteException(RemoteException.Kind.PROTOCOL, "The server sent an unreadable language list. Is this a Judge0 server?")
        }
        val list = v as? List<*>
            ?: throw RemoteException(RemoteException.Kind.PROTOCOL, "The server sent an unexpected language list.")
        return list.mapNotNull { item ->
            val m = item as? Map<*, *> ?: return@mapNotNull null
            val id = (m["id"] as? Double)?.toInt() ?: return@mapNotNull null
            val name = m["name"] as? String ?: return@mapNotNull null
            RemoteLanguage(id, name)
        }
    }

    /** Creates a submission and returns its token. */
    suspend fun submit(languageId: Int, source: String, stdin: String, compilerOptions: String?): String {
        suspend fun post(withOptions: Boolean): String {
            val payload = LinkedHashMap<String, Any?>()
            payload["language_id"] = languageId
            payload["source_code"] = b64(source)
            if (stdin.isNotEmpty()) payload["stdin"] = b64(stdin)
            if (withOptions && !compilerOptions.isNullOrBlank()) payload["compiler_options"] = compilerOptions
            val (code, body) = request("POST", "/submissions?base64_encoded=true&wait=false", JsonLite.stringify(payload))
            if (code !in 200..299) fail(code, body)
            return (parseObject(body)["token"] as? String)
                ?: throw RemoteException(RemoteException.Kind.PROTOCOL, "The server did not return a submission token.")
        }
        return try {
            post(withOptions = true)
        } catch (e: RemoteException) {
            // Some servers do not allow compiler options; retry without them.
            if (e.kind == RemoteException.Kind.BAD_REQUEST && e.message?.contains("compiler_options") == true) post(false) else throw e
        }
    }

    suspend fun fetch(token: String): JudgeResult {
        val fields = "status,stdout,stderr,compile_output,message,time,memory,exit_code,exit_signal"
        val (code, body) = request("GET", "/submissions/$token?base64_encoded=true&fields=$fields")
        if (code !in 200..299) fail(code, body)
        val o = parseObject(body)
        val status = o["status"] as? Map<*, *>
            ?: throw RemoteException(RemoteException.Kind.PROTOCOL, "The server response had no status.")
        val statusId = (status["id"] as? Double)?.toInt()
            ?: throw RemoteException(RemoteException.Kind.PROTOCOL, "The server response had no status id.")
        return JudgeResult(
            statusId = statusId,
            statusText = status["description"] as? String ?: "",
            stdout = unb64(o["stdout"] as? String),
            stderr = unb64(o["stderr"] as? String),
            compileOutput = unb64(o["compile_output"] as? String),
            message = unb64(o["message"] as? String),
            timeSeconds = o["time"] as? String,
            memoryKb = (o["memory"] as? Double)?.toInt(),
            exitCode = (o["exit_code"] as? Double)?.toInt(),
            exitSignal = (o["exit_signal"] as? Double)?.toInt()
        )
    }

    companion object {
        fun b64(s: String): String = Base64.getEncoder().encodeToString(s.toByteArray(Charsets.UTF_8))

        /** Judge0 wraps base64 with newlines, so the MIME decoder is required. */
        fun unb64(s: String?): String {
            if (s.isNullOrEmpty()) return ""
            return try {
                String(Base64.getMimeDecoder().decode(s), Charsets.UTF_8)
            } catch (e: IllegalArgumentException) {
                s
            }
        }
    }
}
