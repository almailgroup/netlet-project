package com.netlet.marketplace.net

import android.content.Context
import android.content.res.AssetManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * A request as the client makes it, apart from any one HTTP library; its
 * [headers] are the install's device secret once an administrator has signed
 * in here (`AdminDeviceSecret`), and nothing else.
 */
data class HttpRequest(val method: String, val url: String, val body: String? = null, val headers: Map<String, String> = emptyMap())

/** An answer: its status and its body. */
data class HttpResponse(val status: Int, val body: String)

/** A file's answer: its status, its bytes, and what the server says it is. */
class HttpBytes(val status: Int, val bytes: ByteArray, val contentType: String?)

/** Sends a request and answers it — the network, or the recorded demo. */
interface Transport {
    suspend fun send(request: HttpRequest): HttpResponse

    /**
     * A file's bytes posted as they are (`POST /api/media/review`): the
     * upload routes are plain Express routes, not tRPC, and take the image
     * whole. A transport that cannot send one answers the server's "not found".
     */
    suspend fun upload(url: String, contentType: String, bytes: ByteArray, headers: Map<String, String> = emptyMap()): HttpResponse =
        HttpResponse(404, """{"error":"error.serverProblem"}""")

    /** A file's bytes fetched as they are (`GET /api/vendors/documents/:id`). A transport that cannot answers "not found". */
    suspend fun download(url: String, headers: Map<String, String> = emptyMap()): HttpBytes = HttpBytes(404, ByteArray(0), null)

    /**
     * Something posted to a plain route that answers with a file's bytes: a
     * maker's image fetched through NetLet (`POST /api/media/remote`), a photo
     * made square by NetLet AI (`POST /api/media/ai-clean`). A transport that
     * cannot answers "not found".
     */
    suspend fun exchange(url: String, contentType: String, bytes: ByteArray, headers: Map<String, String> = emptyMap()): HttpBytes =
        HttpBytes(404, ByteArray(0), null)
}

/**
 * The network, by OkHttp, carrying NetLet's own session cookie as the
 * browser and the iPhone app do: the server signs it, it is httpOnly, and the
 * app never holds a token of its own. The cookie is kept in the app's
 * private storage, so a session survives the app being closed.
 */
/** What the app calls itself to NetLet: `NetLet/<version> (Android <release>; <model>)` (`deviceNameFrom`). */
internal val USER_AGENT: String =
    "NetLet/${com.netlet.marketplace.BuildConfig.VERSION_NAME} (Android ${android.os.Build.VERSION.RELEASE}; ${android.os.Build.MODEL.filter { it.code in 0x20..0x7e }})"

class OkHttpTransport(context: Context) : Transport {
    private val cookies = KeptCookies(context)

    val client: OkHttpClient = OkHttpClient.Builder()
        .cookieJar(cookies)
        /* The app names itself, so the owner's Devices page reads "NetLet app on Android". */
        .addInterceptor { chain -> chain.proceed(chain.request().newBuilder().header("User-Agent", USER_AGENT).build()) }
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()

    fun hasSession(): Boolean = cookies.any()

    fun forgetSession() = cookies.clear()

    override suspend fun send(request: HttpRequest): HttpResponse {
        val builder = Request.Builder().url(request.url).header("Accept", "application/json")
        request.headers.forEach { (name, value) -> builder.header(name, value) }
        if (request.method == "POST") {
            builder.post((request.body ?: "{\"json\":null}").toRequestBody("application/json".toMediaType()))
        } else {
            builder.get()
        }
        return client.newCall(builder.build()).await()
    }

    override suspend fun upload(url: String, contentType: String, bytes: ByteArray, headers: Map<String, String>): HttpResponse {
        val builder = Request.Builder().url(url).header("Accept", "application/json")
        headers.forEach { (name, value) -> builder.header(name, value) }
        return client.newCall(builder.post(bytes.toRequestBody(contentType.toMediaType())).build()).await()
    }

    override suspend fun download(url: String, headers: Map<String, String>): HttpBytes = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url).get()
        headers.forEach { (name, value) -> builder.header(name, value) }
        client.newCall(builder.build()).execute().use { response ->
            HttpBytes(response.code, response.body?.bytes() ?: ByteArray(0), response.header("Content-Type"))
        }
    }

    override suspend fun exchange(url: String, contentType: String, bytes: ByteArray, headers: Map<String, String>): HttpBytes = withContext(Dispatchers.IO) {
        val builder = Request.Builder().url(url)
        headers.forEach { (name, value) -> builder.header(name, value) }
        client.newCall(builder.post(bytes.toRequestBody(contentType.toMediaType())).build()).execute().use { response ->
            HttpBytes(response.code, response.body?.bytes() ?: ByteArray(0), response.header("Content-Type"))
        }
    }
}

private suspend fun Call.await(): HttpResponse = suspendCancellableCoroutine { continuation ->
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWithException(e)
        }

        override fun onResponse(call: Call, response: Response) {
            response.use { continuation.resume(HttpResponse(it.code, it.body?.string().orEmpty())) }
        }
    })
    continuation.invokeOnCancellation { runCatching { cancel() } }
}

/** Whether this install holds a session cookie from an earlier launch — an update, not a new shopper. */
fun keptSession(context: Context): Boolean = KeptCookies(context).any()

/**
 * The server's cookies, kept between launches in the app's own preferences,
 * each sealed under the Keystore's key (`CookieSeal`), so the file holds
 * nothing that signs anybody in. A cookie kept before sealing is read once and
 * written back sealed; one that will not open is dropped. On a phone whose
 * Keystore cannot be used the cookies are kept as they were before sealing,
 * which the app's private storage and its excluded backups still guard.
 */
internal class KeptCookies(context: Context, sealFor: () -> CookieSeal? = KeystoreCookieSeal::orNull) : CookieJar {
    private val store = context.getSharedPreferences("netlet.cookies", Context.MODE_PRIVATE)
    private val seal by lazy(sealFor)

    @Synchronized
    override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) {
        val kept = load(url).associateBy { it.name }.toMutableMap()
        for (cookie in cookies) {
            if (cookie.expiresAt < System.currentTimeMillis()) kept.remove(cookie.name) else kept[cookie.name] = cookie
        }
        write(url.host, kept.values)
    }

    @Synchronized
    override fun loadForRequest(url: HttpUrl): List<Cookie> = load(url).filter { it.expiresAt >= System.currentTimeMillis() }

    private fun load(url: HttpUrl): List<Cookie> {
        var rewrite = false
        val cookies = store.getStringSet(url.host, emptySet()).orEmpty().mapNotNull { value ->
            val plain = if (CookieSeal.isSealed(value)) {
                seal?.open(value)
            } else {
                // Kept before sealing: read it, and write it back sealed.
                if (seal != null) rewrite = true
                value
            }
            if (plain == null) rewrite = true
            plain?.let { Cookie.parse(url, it) }
        }
        if (rewrite) write(url.host, cookies)
        return cookies
    }

    private fun write(host: String, cookies: Collection<Cookie>) {
        store.edit().putStringSet(host, cookies.map { cookie -> cookie.toString().let { seal?.seal(it) ?: it } }.toSet()).apply()
    }

    fun any(): Boolean = store.all.values.any { (it as? Set<*>)?.isNotEmpty() == true }

    fun clear() = store.edit().clear().apply()
}

/**
 * Answers every call from responses recorded off a real NetLet server — the
 * iPhone app's own `demo.<procedure>.json`, bundled with debug builds and the
 * tests — so the screens can be drawn and tested with nothing on the
 * network. A procedure with no recording answers the server's own "not
 * found", so a screen draws its failure rather than inventing data. A
 * `variant` picks `demo.<procedure>.<variant>.json` where one exists.
 */
class DemoTransport(private val assets: AssetManager, private val variant: String? = null) : Transport {
    override suspend fun send(request: HttpRequest): HttpResponse = withContext(Dispatchers.IO) {
        val path = request.url.substringAfter("://").substringAfter('/').let { "/" + it.substringBefore('?') }
        val procedure = path.removePrefix("/api/trpc/")
        val input = request.url.substringAfter("input=", "")
        val body = when {
            input.contains("condition%22%3A%22refurbished") ->
                variant?.let { read("demo.$procedure.refurbished.$it.json") } ?: read("demo.$procedure.refurbished.json")
            // The phones' own shelf, ten of them with their facts, so a subcategory's filters have something to narrow.
            input.contains("subcategory%22%3A%22phones%22") && read("demo.$procedure.phones.json") != null -> read("demo.$procedure.phones.json")
            // The review queue asks the products list for what waits on NetLet.
            input.contains("status%22%3A%22pending_review") && read("demo.$procedure.review.json") != null -> read("demo.$procedure.review.json")
            // A department's paid strip is its own recording (`demo.ads.sponsored.paid-department.json`),
            // never the home page's placements read again; none recorded is none running.
            procedure == "ads.sponsored" && input.contains("slot%22%3A%22department") ->
                variant?.let { read("demo.$procedure.$it-department.json") } ?: """{"result":{"data":{"json":[]}}}"""
            // "Deals picked for you" asks the same procedure as "Picked for you", over what is on offer.
            input.contains("onOffer%22%3Atrue") && read("demo.$procedure.deals.json") != null -> read("demo.$procedure.deals.json")
            // Paid placements ask the same list for the banners waiting on NetLet.
            input.contains("waiting%22%3Atrue") && read("demo.$procedure.waiting.json") != null -> read("demo.$procedure.waiting.json")
            // My orders narrowed: a search, else a status (`demo.orders.list.delivered.json`), where one was recorded.
            procedure == "orders.list" && Regex("q%22%3A%22[^%]").containsMatchIn(input) && read("demo.$procedure.search.json") != null -> read("demo.$procedure.search.json")
            procedure == "orders.list" && Regex("view%22%3A%22([A-Za-z]+)").find(input)?.groupValues?.get(1)?.let { read("demo.$procedure.$it.json") } != null ->
                read("demo.$procedure.${Regex("view%22%3A%22([A-Za-z]+)").find(input)!!.groupValues[1]}.json")
            // A code at checkout answers by the code typed, as the shop reads it
            // (`demo.orders.quoteVoucher.save10.json`); one nobody recorded is unknown.
            procedure == "orders.quoteVoucher" -> {
                val typed = java.net.URLDecoder.decode(Regex("code%22%3A%22(.*?)%22").find(input)?.groupValues?.get(1).orEmpty(), "UTF-8")
                read("demo.$procedure.${typed.uppercase().filter { it.isLetterOrDigit() }.lowercase()}.json") ?: read("demo.$procedure.nope.json")
            }
            // A line's own code answers by the code typed, as the shop reads it
            // (`demo.commerce.cart.setLineCode.cushion10.json`); one nobody recorded is unknown.
            procedure == "commerce.cart.setLineCode" -> {
                val typed = Regex("\"code\":\"(.*?)\"").find(request.body.orEmpty())?.groupValues?.get(1).orEmpty()
                read("demo.$procedure.${typed.uppercase().filter { it.isLetterOrDigit() }.lowercase()}.json") ?: read("demo.$procedure.nope.json")
            }
            // A product's own views, for its editor's card (`demo.inventory.views.product.json`).
            procedure == "inventory.views" && input.contains("productId") && read("demo.$procedure.product.json") != null -> read("demo.$procedure.product.json")
            // A product opened in the editor by its id, where that product was recorded (`demo.inventory.products.get.12.json`).
            procedure == "inventory.products.get" && Regex("id%22%3A(\\d+)").find(input)?.groupValues?.get(1)?.let { read("demo.$procedure.$it.json") } != null ->
                read("demo.$procedure.${Regex("id%22%3A(\\d+)").find(input)!!.groupValues[1]}.json")
            else -> variant?.let { read("demo.$procedure.$it.json") } ?: read("demo.$procedure.json")
        }
        if (body == null) {
            HttpResponse(404, """{"error":{"json":{"message":"ios.error.notFound","code":-32004,"data":{"code":"NOT_FOUND","httpStatus":404}}}}""")
        } else {
            HttpResponse(200, body)
        }
    }

    /** An upload answers from `demo.<route>.json`, `/api/media/review` reading `demo.media.review.json`. */
    override suspend fun upload(url: String, contentType: String, bytes: ByteArray, headers: Map<String, String>): HttpResponse = withContext(Dispatchers.IO) {
        val route = url.substringAfter("/api/").substringBefore('?').replace('/', '.')
        read("demo.$route.json")?.let { HttpResponse(201, it) } ?: HttpResponse(404, """{"error":"error.serverProblem"}""")
    }

    /**
     * A product's catalogue is a file, not a procedure: the demo answers every
     * one with the same two-page manual, whole in the first part, so a
     * catalogue read in parts adds up to it too — the iPhone's demo's rule.
     */
    override suspend fun download(url: String, headers: Map<String, String>): HttpBytes = withContext(Dispatchers.IO) {
        val path = url.substringAfter("://").substringAfter('/').let { "/" + it.substringBefore('?') }
        if (!path.startsWith("/api/catalogues/")) return@withContext HttpBytes(404, ByteArray(0), null)
        val part = url.substringAfter("part=", "").takeIf { '?' in url && it.isNotEmpty() }
        val pdf = if (part == null || part == "0") runCatching { assets.open("demo.catalogue.pdf").use { it.readBytes() } }.getOrNull() else ByteArray(0)
        if (pdf == null) HttpBytes(404, ByteArray(0), null) else HttpBytes(200, pdf, "application/pdf")
    }

    /**
     * A maker's image answers with the demo's own picture of a product, and
     * NetLet AI's square copy with the photo that was sent: the demo has no
     * maker to reach and no model to ask.
     */
    override suspend fun exchange(url: String, contentType: String, bytes: ByteArray, headers: Map<String, String>): HttpBytes = withContext(Dispatchers.IO) {
        val path = url.substringAfter("://").substringAfter('/').let { "/" + it.substringBefore('?') }
        when (path) {
            "/api/media/remote" -> runCatching { assets.open("demo.maker.jpg").use { it.readBytes() } }.getOrNull()
                ?.let { HttpBytes(200, it, "image/jpeg") } ?: HttpBytes(502, """{"error":"manufacturer.unreachable"}""".toByteArray(), "application/json")
            "/api/media/ai-clean" -> HttpBytes(200, bytes, contentType)
            else -> HttpBytes(404, ByteArray(0), null)
        }
    }

    private fun read(name: String): String? = runCatching { assets.open(name).bufferedReader().use { it.readText() } }.getOrNull()
}
