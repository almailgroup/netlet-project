package com.netlet.marketplace.net

import com.netlet.marketplace.core.AiRules
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

/** What `ai.available` says to draw: the shop's conversations, and "Generate with AI" for a seller. */
@Serializable
data class AIAvailability(val chat: Boolean = false, val catalog: Boolean = false)

/** A token for the gateway, signed by NetLet's server for five minutes, with the gateway's address beside it — never built into the app. */
@Serializable
data class GatewaySession(val available: Boolean = false, val url: String? = null, val token: String? = null, val expiresAt: Double? = null)

object AIApi {
    val available = Procedure.query("ai.available", AIAvailability.serializer())
    val chatSession = Procedure.mutation("ai.chatSession", GatewaySession.serializer())

    /**
     * Which store a catalogue token is for; signed only for somebody who may create a product there.
     * Never nullable: the client writes no null, so a store left out would be a request the server refuses.
     */
    @Serializable
    data class CatalogScope(val vendorId: Int)

    val catalogSession = Procedure.mutation("ai.catalogSession", CatalogScope.serializer(), GatewaySession.serializer())
}

/** A photo "Generate with AI" looks at: a JPEG's bytes in base64, with no `data:` prefix (`CatalogImage`). */
@Serializable
data class CatalogImage(val mimeType: String, val data: String)

/**
 * What "Generate with AI" sends (`CatalogAssistRequest`): the seller's notes,
 * the department already chosen (written as null rather than left out, as the
 * web does) and up to three photos shrunk on the phone.
 */
@Serializable
data class CatalogAssistBody(val locale: String, val notes: String, val department: String?, val images: List<CatalogImage>)

/**
 * A listing drafted by the model for the seller to read, change and keep —
 * never saved by itself (`CatalogDraft`), already held to the shop's
 * departments and rows by the gateway (`draftFromModel`).
 */
@Serializable
data class CatalogDraft(
    val title: Words = Words(),
    val description: Words = Words(),
    val department: String? = null,
    val tags: List<String> = emptyList(),
    val attributes: List<Row> = emptyList(),
    val missing: List<String> = emptyList(),
    /** Shown and kept nowhere: the search preview is `productMeta`'s rule. */
    val seo: Search = Search(),
) {
    @Serializable
    data class Words(val en: String = "", val ar: String = "")

    @Serializable
    data class Row(val key: String, val value: String)

    @Serializable
    data class Search(val title: String = "", val description: String = "")
}

/** A refusal from the gateway, by its code (`GATEWAY_ERRORS`). */
class GatewayRefusal(val code: String) : Exception(code) {
    /** What a shopper is told — never the code (`gatewayErrorMessage`). */
    val messageKey: String get() = keyFor(code)

    companion object {
        fun keyFor(code: String) = when (code) {
            "rate_limited" -> "ai.error.tooMany"
            "contact_details" -> "ai.error.contact"
            "model_refused" -> "ai.error.refused"
            "too_large" -> "ai.error.tooLarge"
            "bad_request" -> "ai.error.invalid"
            else -> "ai.error.unavailable"
        }
    }
}

/** One thing the gateway says while an answer streams. */
sealed interface ChatEvent {
    data class Delta(val text: String) : ChatEvent
    data class Done(val finish: String) : ChatEvent
    data class Failed(val code: String) : ChatEvent

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        /** One `data:` line of the stream, or null for anything else (`parseChatEvent`). */
        fun parse(line: String): ChatEvent? {
            if (!line.startsWith("data:")) return null
            val body = runCatching { json.parseToJsonElement(line.removePrefix("data:").trimStart(' ')).jsonObject }.getOrNull() ?: return null
            fun field(name: String) = (body[name] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.contentOrNull
            return when (field("type")) {
                "delta" -> field("text")?.let(::Delta)
                "done" -> field("finish")?.takeIf { it in setOf("stop", "length", "blocked") }?.let(::Done)
                "error" -> field("code")?.let(::Failed)
                else -> null
            }
        }
    }
}

/** A turn sent to the gateway: who said it and what. */
@Serializable
data class ChatTurn(val role: String, val text: String)

/** The product a question is about (`briefFor`): the public listing and nothing else — no price, no stock, nothing about the shopper. */
@Serializable
data class ProductBrief(val title: String, val category: String? = null, val vendor: String? = null, val description: String, val specs: List<String>) {
    companion object {
        private fun clip(value: String, limit: Int): String {
            val flat = value.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.joinToString(" ")
            return if (flat.length <= limit) flat else flat.take(limit - 1).trimEnd() + "…"
        }

        fun of(product: com.netlet.marketplace.model.Product, rules: AiRules) = ProductBrief(
            title = clip(product.title, 200),
            category = product.productType?.let { clip(it, 80) },
            vendor = product.vendor?.let { clip(it, 120) },
            description = clip(product.description, rules.maxBriefDescription),
            specs = product.attributes.filter { it.namespace != "reviews" }.take(rules.maxSpecRows).map { "${clip(it.label, 60)}: ${clip(it.value, 160)}" },
        )
    }
}

/** What the chat route is sent; `product` is written as null rather than left out, as the web does. */
@Serializable
data class ChatRequestBody(val locale: String, val messages: List<ChatTurn>, val product: ProductBrief?)

/** How the gateway answered a request that did not stream: its status and, on a refusal, its body. */
data class ChatReply(val status: Int, val body: String?)

/**
 * What posts one chat request and reads its answer a line at a time — OkHttp
 * on a phone, a stand-in under the tests.
 */
fun interface ChatLines {
    suspend fun post(url: String, token: String, json: String, onLine: suspend (String) -> Unit): ChatReply
}

/**
 * The phone's side of the AI gateway (`Backend/gateway/`) — the web's
 * `aiGateway.ts`, the iPhone's `AIGateway`: a token held until it is about to
 * lapse, the chat route called with it, and its Server-Sent Events read as
 * they come. The token is asked for again once if the gateway refuses it, so
 * a server and a gateway whose secrets disagree fail on the second try rather
 * than looping.
 */
class AIGateway(
    private val client: TrpcClient,
    private val rules: () -> AiRules,
    private val lines: ChatLines = OkHttpChatLines(),
    private val now: () -> Long = System::currentTimeMillis,
    /** Where the token comes from: the shop's conversations by default, a store's catalogue for "Generate with AI". */
    private val mint: suspend () -> GatewaySession = { client.call(AIApi.chatSession) },
) {
    private data class Ticket(val url: String, val token: String, val expires: Long)

    private var ticket: Ticket? = null
    private val json = Json { encodeDefaults = true; explicitNulls = true }
    private val reader = Json { ignoreUnknownKeys = true }

    private suspend fun current(fresh: Boolean): Ticket? {
        ticket?.let { if (!fresh && it.expires - now() > 30_000) return it }
        val answer = mint()
        val url = answer.url
        val token = answer.token
        if (!answer.available || url.isNullOrBlank() || token.isNullOrBlank()) {
            ticket = null
            return null
        }
        return Ticket(url.trimEnd('/'), token, answer.expiresAt?.toLong() ?: (now() + 240_000)).also { ticket = it }
    }

    /** Asks the chat route and hands each event to `onEvent` as it arrives. */
    suspend fun chat(body: ChatRequestBody, onEvent: suspend (ChatEvent) -> Unit) {
        val payload = json.encodeToString(ChatRequestBody.serializer(), body)
        val path = rules().chatPath.trimStart('/')
        for (fresh in listOf(false, true)) {
            val held = current(fresh) ?: throw GatewayRefusal("not_configured")
            val reply = lines.post("${held.url}/$path", held.token, payload) { line -> ChatEvent.parse(line)?.let { onEvent(it) } }
            if (reply.status == 200) return
            val code = reply.body?.let { text ->
                runCatching {
                    Json.parseToJsonElement(text).jsonObject["error"]?.jsonObject?.get("code")?.jsonPrimitive?.contentOrNull
                }.getOrNull()
            } ?: "model_unavailable"
            if (code == "unauthorised" && !fresh) {
                ticket = null
                continue
            }
            throw GatewayRefusal(code)
        }
        throw GatewayRefusal("unauthorised")
    }

    /**
     * Asks the catalogue route for a listing draft. Its answer is one JSON
     * body, `{ ok, data }` or `{ ok: false, error: { code } }`, read whole
     * from the lines it arrives in.
     */
    suspend fun catalog(body: CatalogAssistBody): CatalogDraft {
        val payload = json.encodeToString(CatalogAssistBody.serializer(), body)
        val path = rules().catalogPath.trimStart('/')
        for (fresh in listOf(false, true)) {
            val held = current(fresh) ?: throw GatewayRefusal("not_configured")
            val read = StringBuilder()
            val reply = lines.post("${held.url}/$path", held.token, payload) { line -> read.append(line).append('\n') }
            val text = if (reply.status == 200) read.toString() else reply.body.orEmpty()
            val answer = runCatching { reader.parseToJsonElement(text).jsonObject }.getOrNull()
            val ok = (answer?.get("ok") as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull == "true"
            if (reply.status == 200 && ok) {
                val data = answer?.get("data") ?: throw GatewayRefusal("model_unavailable")
                return runCatching { reader.decodeFromJsonElement(CatalogDraft.serializer(), data) }.getOrElse { throw GatewayRefusal("model_unavailable") }
            }
            val code = runCatching { answer?.get("error")?.jsonObject?.get("code")?.jsonPrimitive?.contentOrNull }.getOrNull() ?: "model_unavailable"
            if (code == "unauthorised" && !fresh) {
                ticket = null
                continue
            }
            throw GatewayRefusal(code)
        }
        throw GatewayRefusal("unauthorised")
    }
}

/** The chat route through OkHttp: no cookies and no cache, the token being the whole of what the gateway needs. */
class OkHttpChatLines : ChatLines {
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .build()

    override suspend fun post(url: String, token: String, json: String, onLine: suspend (String) -> Unit): ChatReply {
        val request = Request.Builder().url(url)
            .header("content-type", "application/json")
            .header("authorization", "Bearer $token")
            .post(json.toRequestBody("application/json".toMediaType()))
            .build()
        val call = http.newCall(request)
        // Stopping the answer cancels the request at once, which ends the blocking read below:
        // a read on a socket does not notice its coroutine being cancelled by itself.
        return kotlinx.coroutines.coroutineScope {
            val watcher = launch { try { kotlinx.coroutines.awaitCancellation() } finally { call.cancel() } }
            try {
                withContext(Dispatchers.IO) {
                    call.execute().use { response ->
                        if (response.code != 200) return@use ChatReply(response.code, response.body?.string()?.take(64 * 1024))
                        val source = response.body?.source() ?: return@use ChatReply(200, null)
                        while (true) {
                            val line = source.readUtf8Line() ?: break
                            onLine(line)
                        }
                        ChatReply(200, null)
                    }
                }
            } catch (failure: java.io.IOException) {
                if (!isActive) throw kotlinx.coroutines.CancellationException("stopped")
                throw failure
            } finally {
                watcher.cancel()
            }
        }
    }
}
