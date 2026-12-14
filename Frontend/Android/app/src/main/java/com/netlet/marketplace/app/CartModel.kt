package com.netlet.marketplace.app

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.netlet.marketplace.model.Cart
import com.netlet.marketplace.model.Product
import com.netlet.marketplace.model.ProductVariant
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.ApiError
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * The bag. It lives on the server, under a random id kept on this device —
 * the only key to a guest's bag, so it is dropped only when the server says
 * the bag is gone, never because a read failed (`CartContext`'s rule). Every
 * change goes through one lock, in the order pressed, and the server's
 * answer is what is drawn: the bag stores no prices, and every figure here
 * is the server's.
 */
class CartModel(private val client: TrpcClient, private val prefs: SharedPreferences, private val scope: CoroutineScope) {
    var cart by mutableStateOf<Cart?>(null)
        private set
    /** The bag could not be read: drawn as that, never as empty. */
    var unread by mutableStateOf(false)
        private set
    /** A change is on its way to the server. */
    var syncing by mutableStateOf(false)
        private set
    private val lock = Mutex()

    private var cartId: String?
        get() = prefs.getString(KEY, null)
        set(value) = prefs.edit().apply { if (value == null) remove(KEY) else putString(KEY, value) }.apply()

    /**
     * What this checkout leaves out, kept with the bag it is about
     * (`netlet.cartSkip`, the iPhone's key) and sent with every read and write
     * of the bag, so its totals are of the chosen lines alone. Only Buy now
     * leaves anything out (`chooseOnly`); opening the cart chooses it all again.
     */
    var skip by mutableStateOf(storedSkip(prefs.getString(KEY, null)))
        private set

    private fun keepSkip(value: List<String>) {
        skip = value.take(com.netlet.marketplace.model.CartChoice.MAX_SKIPPED)
        val id = cartId
        prefs.edit().apply {
            if (id == null || skip.isEmpty()) remove(SKIP_KEY)
            else putString(SKIP_KEY, kotlinx.serialization.json.Json.encodeToString(StoredSkip.serializer(), StoredSkip(id, skip)))
        }.apply()
    }

    private fun storedSkip(id: String?): List<String> {
        id ?: return emptyList()
        val text = prefs.getString(SKIP_KEY, null) ?: return emptyList()
        val stored = runCatching { kotlinx.serialization.json.Json.decodeFromString(StoredSkip.serializer(), text) }.getOrNull() ?: return emptyList()
        return if (stored.cartId == id) stored.skip.take(com.netlet.marketplace.model.CartChoice.MAX_SKIPPED) else emptyList()
    }

    private val sent: List<String>? get() = skip.takeIf { it.isNotEmpty() }

    val count: Int get() = cart?.itemCount ?: 0

    /** This device's bag, if it has one. */
    val id: String? get() = cartId

    /**
     * The account's bag, which the server answered with at sign-in, becomes
     * this device's. `merged` is a guest's bag that joined it: the guest's
     * lines keep their choice, and a checkout in progress is not added to
     * (`CartChoice.afterMerge`).
     */
    suspend fun adopt(id: String, merged: com.netlet.marketplace.model.MergedCart? = null, atCheckout: Boolean = false) {
        val choice = merged?.takeIf { it.cartId == id }?.let {
            com.netlet.marketplace.model.CartChoice.afterMerge(it.lines, it.all, skip, atCheckout)
        }
        if (id == cartId && cart != null && choice == null) return
        cartId = id
        skip = choice ?: storedSkip(id)
        keepSkip(skip)
        restore()
    }

    /** Signing out leaves the bag with the account: the next person on this phone starts with none. */
    fun forget() {
        cartId = null
        cart = null
        unread = false
        skip = emptyList()
        prefs.edit().remove(SKIP_KEY).apply()
    }

    /**
     * Buy now: only the plain line of this variant chosen, everything else
     * left out of the checkout it opens — "Buy 3 now" buys those three and
     * not the rest of the bag, which stays in it. The bag is read again so
     * its totals are of that line alone.
     */
    suspend fun chooseOnly(variantId: String, addonIds: List<String> = emptyList()) {
        val bag = cart ?: return
        val wanted = addonIds.sorted()
        // The line Buy now made: the plain one, or the one with exactly these extras.
        val line = if (wanted.isEmpty()) bag.plainLine(variantId)
        else bag.items.firstOrNull { item ->
            item.variantId == variantId && item.bundleName == null && item.addons.orEmpty().mapNotNull { it.id }.sorted() == wanted
        }
        keepSkip(com.netlet.marketplace.model.CartChoice.only(com.netlet.marketplace.model.CartChoice.lines(bag.items), listOfNotNull(line?.lineId)))
        restore()
    }

    /**
     * Buy now: the item goes in the bag like any other (leaving checkout
     * finds it waiting), then that line alone is chosen for the checkout it
     * opens. A plain line already in the bag is bought as it stands, the
     * website's rule. Null when it took; otherwise why not, as a message key.
     */
    suspend fun buyNow(variantId: String, quantity: Int, addonIds: List<String> = emptyList()): String? {
        if (addonIds.isNotEmpty() || cart?.plainLine(variantId) == null) {
            val done = add(variantId, quantity, addonIds)
            done.exceptionOrNull()?.let { return (it as? ApiError)?.sayKey?.takeUnless { key -> key == "error.serverProblem" } ?: "cart.buyFailed" }
        }
        chooseOnly(variantId, addonIds)
        return null
    }

    /**
     * Everything chosen again — as the cart opens, which draws no circles, and
     * after an order — so only Buy now ever leaves a line out, and only for the
     * checkout it opened.
     */
    suspend fun forgetChoice() {
        if (skip.isEmpty()) return
        keepSkip(emptyList())
        restore()
    }

    fun quantityOf(variantId: String): Int = cart?.plainLine(variantId)?.quantity ?: 0

    suspend fun restore() = lock.withLock {
        val id = cartId ?: return@withLock
        try {
            val answer = client.call(Api.cart, Api.CartId(id, sent))
            if (answer == null) cartId = null
            keep(answer)
            unread = false
        } catch (failure: ApiError) {
            // A refusal of the request names a bag that is not there; anything else keeps the id.
            if (failure is ApiError.Server && failure.status in 400..499) cartId = null else unread = true
        }
    }

    /** Puts `quantity` of a variant in the bag, making the bag if there is none. */
    suspend fun add(variant: ProductVariant, quantity: Int = 1): Result<Unit> = add(variant.id, quantity)

    /** The same, by the variant's id alone: an order's line bought again from the help centre. With extras, a line of its own the server prices. */
    suspend fun add(variantId: String, quantity: Int = 1, addonIds: List<String> = emptyList()): Result<Unit> = change {
        val line = Api.CartLine(variantId, quantity, addonIds.takeIf { it.isNotEmpty() }?.sorted())
        val id = cartId
        val answer = if (id == null) null else client.call(Api.addToCart, Api.CartAdd(id, listOf(line), sent))
        answer ?: client.call(Api.createCart, Api.CartCreate(listOf(line)))
    }

    /** A set's members together, each line carrying the set (`bundleId`), so it is priced as one. */
    suspend fun addSet(lines: List<Api.CartLine>): Result<Unit> = change {
        val id = cartId
        val answer = if (id == null) null else client.call(Api.addToCart, Api.CartAdd(id, lines, sent))
        answer ?: client.call(Api.createCart, Api.CartCreate(lines))
    }

    /** Sets a line's quantity; nothing takes it out. */
    suspend fun setQuantity(lineId: String, quantity: Int): Result<Unit> = change {
        val id = cartId ?: return@change null
        client.call(Api.updateCart, Api.CartUpdate(id, listOf(Api.CartLineUpdate(lineId, quantity.coerceAtLeast(0))), sent))
    }

    /**
     * Sends one line to a saved address, or back where the order goes with
     * null (the web's `LineDestination`); each store's delivery is then priced
     * per door. Whether it took.
     */
    suspend fun setDestination(lineId: String, addressId: Int?): Boolean {
        val id = cartId ?: return false
        return change { client.call(Api.setLineDestination, Api.lineDestinationInput(id, lineId, addressId, skip)) }.isSuccess
    }

    /**
     * One store's delivery: its type, its door, a day and time (migration
     * 0085), through the same lock as every other change, so the fees, free
     * delivery and the total are the server's again a moment later. Null when
     * it took; otherwise why not, as a message key, the bag read again.
     */
    suspend fun setStoreDelivery(vendorId: Int, change: com.netlet.marketplace.model.StoreDeliveryChange): String? {
        val id = cartId ?: return "delivery.noStore"
        val done = change { client.call(Api.setStoreDelivery, Api.storeDeliveryInput(id, vendorId, change, skip)) }
        return done.exceptionOrNull()?.let { (it as? ApiError)?.sayKey ?: "cart.updateFailed" }
    }

    /**
     * A product's own code on one line, or none (the iPhone's
     * `setLineCode`), through the bag's lock. Null when it took; otherwise
     * why not, as a message key — the server's refusal, or the bag's own
     * "could not be changed". A refused code leaves the line as it was.
     */
    suspend fun setLineCode(lineId: String, code: String?): String? {
        val id = cartId ?: return "voucher.noLine"
        var refusal: String? = null
        val done = change {
            if (code == null) {
                client.call(Api.clearLineCode, Api.LineCodeClear(id, lineId, sent))
            } else {
                val answer = client.call(Api.setLineCode, Api.LineCodeSet(id, lineId, code, sent))
                if (!answer.ok) refusal = answer.reason ?: "voucher.unknown"
                answer.cart
            }
        }
        return done.exceptionOrNull()?.let { (it as? ApiError)?.sayKey ?: "cart.updateFailed" } ?: refusal
    }

    /** Sets the plain line of a variant to a quantity, adding it when there is none. */
    suspend fun setVariantQuantity(product: Product, variant: ProductVariant, quantity: Int): Result<Unit> {
        val line = cart?.plainLine(variant.id)
        return when {
            line != null -> setQuantity(line.lineId, quantity)
            quantity > 0 -> add(variant, quantity)
            else -> Result.success(Unit)
        }
    }

    private suspend fun change(send: suspend () -> Cart?): Result<Unit> = lock.withLock {
        syncing = true
        try {
            val answer = send()
            if (answer != null) {
                cartId = answer.id
                keep(answer)
                unread = false
            }
            Result.success(Unit)
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            // A refused change may have half-happened: read the bag again.
            runCatching { cartId?.let { client.call(Api.cart, Api.CartId(it, sent)) } }.getOrNull()?.let { keep(it) }
            Result.failure(failure.asApiError())
        } finally {
            syncing = false
        }
    }

    /** The server's answer, and the skip list less any line the bag no longer has. */
    private fun keep(answer: Cart?) {
        cart = answer
        if (answer == null || skip.isEmpty()) return
        val pruned = com.netlet.marketplace.model.CartChoice.prune(com.netlet.marketplace.model.CartChoice.lines(answer.items), skip)
        if (pruned != skip) keepSkip(pruned)
    }

    @kotlinx.serialization.Serializable
    private data class StoredSkip(val cartId: String, val skip: List<String>)

    companion object {
        const val KEY = "netlet.cartId"
        const val SKIP_KEY = "netlet.cartSkip"
    }
}
