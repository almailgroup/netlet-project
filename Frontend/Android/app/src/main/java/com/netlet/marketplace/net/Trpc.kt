package com.netlet.marketplace.net

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.IOException
import java.net.URLEncoder

/**
 * A call to NetLet's tRPC API, typed by what it takes and what it answers.
 * The server has no REST routes: every operation is a procedure under
 * `/api/trpc/<name>`, a query read with GET or a mutation sent with POST.
 */
class Procedure<I, O>(
    val path: String,
    val isMutation: Boolean,
    val input: KSerializer<I>,
    val output: KSerializer<O>,
) {
    companion object {
        fun <I, O> query(path: String, input: KSerializer<I>, output: KSerializer<O>) = Procedure(path, false, input, output)
        fun <I, O> mutation(path: String, input: KSerializer<I>, output: KSerializer<O>) = Procedure(path, true, input, output)
        fun <O> query(path: String, output: KSerializer<O>) = Procedure(path, false, Unit.serializer(), output)
        fun <O> mutation(path: String, output: KSerializer<O>) = Procedure(path, true, Unit.serializer(), output)
    }
}

/** What went wrong with a call, said in the shopper's words by its message key. */
sealed class ApiError(message: String) : Exception(message) {
    /** The server refused it: `key` is its message key ("auth.badCredentials"), `status` its HTTP status. */
    class Server(val key: String, val code: String?, val status: Int) : ApiError(key)

    /** The request never reached NetLet, or its answer never came back. */
    class Offline(cause: Throwable?) : ApiError("error.network") { init { cause?.let { initCause(it) } } }

    /** An answer that could not be read as what was asked for. */
    class Unreadable(detail: String) : ApiError("error.serverProblem: $detail")

    /**
     * The password, code or provider was right and the account has two-step
     * sign-in on: the server asks for the authenticator app's code next, by a
     * ticket good for five minutes (`auth.twoStepNeeded`, the iPhone's
     * `APIError.twoStepNeeded`). Nobody is signed in until the code is given.
     */
    class TwoStepNeeded(val ticket: String) : ApiError("auth.twoStepNeeded")

    /** The key to say it by. */
    val sayKey: String
        get() = when (this) {
            is Server -> if (key.contains('.') && !key.contains(' ')) key else "error.serverProblem"
            is Offline -> "error.network"
            is Unreadable -> "error.serverProblem"
            is TwoStepNeeded -> "auth.twoStepNeeded"
        }

    /** Worth one more try: never a refusal, which would say the same twice. */
    val worthAnotherTry: Boolean get() = this is Offline || (this is Server && status >= 500)
}

/**
 * Speaks tRPC over HTTP with the server's transformer, superjson, which wraps
 * a value as `{ "json": … }` in both directions: a query sends
 * `?input={"json":…}`, a mutation posts it, and an answer is
 * `{ "result": { "data": { "json": … } } }` or `{ "error": { "json": { "message", … } } }`.
 * A read that failed in a way another try could change is asked once more
 * after a moment, as the web client does; a mutation never is.
 */
class TrpcClient(
    private val baseUrl: String,
    val transport: Transport,
    private val retryPauseMs: Long = 1500,
    /** This install's device secret, once an administrator has signed in here (`AdminDeviceSecret.header`). */
    private val device: () -> String? = { null },
) {
    /** What every request to NetLet carries beyond itself: the device secret, when there is one to send. */
    private fun extra(): Map<String, String> =
        device()?.let { mapOf(com.netlet.marketplace.core.AdminDeviceSecret.HEADER to it) } ?: emptyMap()

    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
        encodeDefaults = false
        coerceInputValues = true
    }

    suspend fun <O> call(procedure: Procedure<Unit, O>): O = call(procedure, Unit)

    suspend fun <I, O> call(procedure: Procedure<I, O>, input: I): O {
        val request = request(procedure, input)
        return try {
            attempt(request, procedure.output)
        } catch (failure: ApiError) {
            if (procedure.isMutation || !failure.worthAnotherTry) throw failure
            delay(retryPauseMs)
            attempt(request, procedure.output)
        }
    }

    fun <I, O> request(procedure: Procedure<I, O>, input: I): HttpRequest {
        val url = "$baseUrl/api/trpc/${procedure.path}"
        val hasInput = input !is Unit
        val wrapped = if (hasInput) {
            buildJsonObject { put("json", json.encodeToJsonElement(procedure.input, input)) }.toString()
        } else null
        return if (procedure.isMutation) {
            HttpRequest("POST", url, wrapped ?: "{\"json\":null}", extra())
        } else {
            HttpRequest("GET", if (wrapped == null) url else "$url?input=${encode(wrapped)}", headers = extra())
        }
    }

    private suspend fun <O> attempt(request: HttpRequest, output: KSerializer<O>): O {
        val answer = try {
            transport.send(request)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: IOException) {
            throw ApiError.Offline(failure)
        }
        return decode(answer, output)
    }

    /**
     * A photo posted to one of the server's upload routes, its answer read as
     * the iPhone's `send` reads it: 2xx is the stored file, anything else the
     * route's own `{ error }` key, or [fallback] where it gave none.
     */
    suspend fun upload(path: String, contentType: String, bytes: ByteArray, fallback: String): UploadedPhoto =
        postFile(path, contentType, bytes, emptyMap(), fallback, UploadedPhoto.serializer())

    /**
     * A file posted to one of the server's plain routes, with what it is in
     * [headers]; 2xx is the route's own JSON read as [output], anything else
     * the route's `{ error }` key, or [fallback] where it gave none.
     */
    suspend fun <O> postFile(path: String, contentType: String, bytes: ByteArray, headers: Map<String, String>, fallback: String, output: KSerializer<O>): O {
        val answer = try {
            transport.upload("$baseUrl$path", contentType, bytes, headers + extra())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: IOException) {
            throw ApiError.Offline(failure)
        }
        val body = runCatching { json.parseToJsonElement(answer.body).jsonObject }.getOrNull()
        if (answer.status in 200..299) {
            return body?.let { runCatching { json.decodeFromJsonElement(output, it) }.getOrNull() }
                ?: throw ApiError.Unreadable("upload answer")
        }
        throw routeRefusal(answer.status, body, fallback)
    }

    /** A file's bytes from one of the server's plain routes; anything but 2xx is the route's refusal, or [fallback]. */
    suspend fun fetchFile(path: String, fallback: String): HttpBytes {
        val answer = try {
            transport.download("$baseUrl$path", extra())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: IOException) {
            throw ApiError.Offline(failure)
        }
        if (answer.status in 200..299) return answer
        val body = runCatching { json.parseToJsonElement(answer.bytes.decodeToString()).jsonObject }.getOrNull()
        throw routeRefusal(answer.status, body, fallback)
    }

    /** Something posted to a plain route that answers with a file's bytes; anything but 2xx is the route's refusal, or [fallback]. */
    suspend fun exchangeFile(path: String, contentType: String, bytes: ByteArray, fallback: String): ByteArray {
        val answer = try {
            transport.exchange("$baseUrl$path", contentType, bytes, extra())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (failure: IOException) {
            throw ApiError.Offline(failure)
        }
        if (answer.status in 200..299) return answer.bytes
        val body = runCatching { json.parseToJsonElement(answer.bytes.decodeToString()).jsonObject }.getOrNull()
        throw routeRefusal(answer.status, body, fallback)
    }

    private fun routeRefusal(status: Int, body: JsonObject?, fallback: String): ApiError {
        val reason = (body?.get("error") as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull ?: fallback
        val code = when (status) { 401 -> "UNAUTHORIZED"; 403 -> "FORBIDDEN"; 404 -> "NOT_FOUND"; 429 -> "TOO_MANY_REQUESTS"; else -> "BAD_REQUEST" }
        return ApiError.Server(reason, code, status)
    }

    fun <O> decode(answer: HttpResponse, output: KSerializer<O>): O {
        val root = runCatching { json.parseToJsonElement(answer.body).jsonObject }.getOrElse {
            throw if (answer.status >= 500) ApiError.Server("error.serverProblem", null, answer.status) else ApiError.Unreadable("not JSON (${answer.status})")
        }
        root["error"]?.let { error ->
            val body = (error as? JsonObject)?.get("json")?.jsonObject ?: JsonObject(emptyMap())
            val message = body["message"]?.jsonPrimitive?.contentOrNull ?: "error.serverProblem"
            val data = body["data"] as? JsonObject
            val code = data?.get("code")?.jsonPrimitive?.contentOrNull
            val status = data?.get("httpStatus")?.jsonPrimitive?.intOrNull ?: answer.status
            val ticket = data?.get("twoStepTicket")?.jsonPrimitive?.contentOrNull
            if (message == "auth.twoStepNeeded" && !ticket.isNullOrEmpty()) throw ApiError.TwoStepNeeded(ticket)
            throw ApiError.Server(message, code, status)
        }
        val payload: JsonElement = root["result"]?.jsonObject?.get("data")?.jsonObject?.get("json") ?: JsonNull
        return try {
            json.decodeFromJsonElement(output, payload)
        } catch (failure: Exception) {
            throw ApiError.Unreadable(failure.message ?: "decode")
        }
    }

    companion object {
        /** Everything but the unreserved characters, so `&`, `+` and `=` inside the JSON are never separators. */
        fun encode(text: String): String = URLEncoder.encode(text, "UTF-8").replace("+", "%20").replace("*", "%2A").replace("%7E", "~")
    }
}

/** A photo the server stored (`/media/…`) and its size. */
@kotlinx.serialization.Serializable
data class UploadedPhoto(val url: String, val width: Int = 0, val height: Int = 0)

