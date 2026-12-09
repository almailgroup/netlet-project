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

    val count: Int get() = cart?.itemCount ?: 0

    /** This device's bag, if it has one. */
    val id: String? get() = cartId

    /** The account's bag, which the server answered with at sign-in, becomes this device's. */
    suspend fun adopt(id: String) {
        if (id == cartId && cart != null) return
        cartId = id
        restore()
    }

    /** Signing out leaves the bag with the account: the next person on this phone starts with none. */
    fun forget() {
        cartId = null
        cart = null
        unread = false
    }

    fun quantityOf(variantId: String): Int = cart?.plainLine(variantId)?.quantity ?: 0

    suspend fun restore() = lock.withLock {
        val id = cartId ?: return@withLock
        try {
            val answer = client.call(Api.cart, Api.CartId(id))
            if (answer == null) cartId = null
            cart = answer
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
        val answer = if (id == null) null else client.call(Api.addToCart, Api.CartAdd(id, listOf(line)))
        answer ?: client.call(Api.createCart, Api.CartCreate(listOf(line)))
    }

    /** Sets a line's quantity; nothing takes it out. */
    suspend fun setQuantity(lineId: String, quantity: Int): Result<Unit> = change {
        val id = cartId ?: return@change null
        client.call(Api.updateCart, Api.CartUpdate(id, listOf(Api.CartLineUpdate(lineId, quantity.coerceAtLeast(0)))))
    }

    /**
     * Sends one line to a saved address, or back where the order goes with
     * null (the web's `LineDestination`); each store's delivery is then priced
     * per door. Whether it took.
     */
    suspend fun setDestination(lineId: String, addressId: Int?): Boolean {
        val id = cartId ?: return false
        return change { client.call(Api.setLineDestination, Api.lineDestinationInput(id, lineId, addressId)) }.isSuccess
    }

    /**
     * One store's delivery: its type, its door, a day and time (migration
     * 0085), through the same lock as every other change, so the fees, free
     * delivery and the total are the server's again a moment later. Null when
     * it took; otherwise why not, as a message key, the bag read again.
     */
    suspend fun setStoreDelivery(vendorId: Int, change: com.netlet.marketplace.model.StoreDeliveryChange): String? {
        val id = cartId ?: return "delivery.noStore"
        val done = change { client.call(Api.setStoreDelivery, Api.storeDeliveryInput(id, vendorId, change)) }
        return done.exceptionOrNull()?.let { (it as? ApiError)?.sayKey ?: "cart.updateFailed" }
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
                cart = answer
                cartId = answer.id
                unread = false
            }
            Result.success(Unit)
        } catch (failure: Throwable) {
            if (failure is kotlinx.coroutines.CancellationException) throw failure
            // A refused change may have half-happened: read the bag again.
            runCatching { cartId?.let { client.call(Api.cart, Api.CartId(it)) } }.getOrNull()?.let { cart = it }
            Result.failure(failure.asApiError())
        } finally {
            syncing = false
        }
    }

    companion object {
        const val KEY = "netlet.cartId"
    }
}
