package com.netlet.marketplace.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.netlet.marketplace.model.Cart
import com.netlet.marketplace.model.Till
import com.netlet.marketplace.model.VoucherQuote
import com.netlet.marketplace.net.Api
import com.netlet.marketplace.net.TrpcClient
import kotlinx.coroutines.CancellationException

/**
 * What the shopper chose to take off the bag at checkout — a discount code, a
 * gift card and whether to spend points — the iPhone's `SavingsModel` and the
 * web's `lib/bagSavings.ts`. Held by `AppModel`, so leaving checkout and
 * coming back keeps what was chosen; kept for one bag, since a choice made for
 * a bag that has gone is not carried on.
 *
 * **A discount and a gift card are two boxes, and one order may use both.**
 * Each box asks the shop what a code is, so a code typed in the wrong one is
 * moved to the right one and said so; one of each per order.
 */
class SavingsModel(private val client: TrpcClient?, private val filsPerPoint: () -> Int, private val skip: () -> List<String>) {
    enum class Box { DISCOUNT, GIFT }

    /** A line under a box once something was asked: a refusal's key, or where a code went; `good` draws it green. */
    data class Note(val key: String, val good: Boolean)

    var cartId by mutableStateOf<String?>(null)
        private set
    var code by mutableStateOf("")
        private set
    var giftCard by mutableStateOf("")
        private set
    var usePoints by mutableStateOf(false)
    var codeQuote by mutableStateOf<VoucherQuote?>(null)
        private set
    var giftQuote by mutableStateOf<VoucherQuote?>(null)
        private set
    /** The points balance; null until read, zero for a guest. */
    var balance by mutableStateOf<Int?>(null)
        private set
    /** The balance could not be read: said with Try again, never "no points" to an account that has some. */
    var balanceFailed by mutableStateOf(false)
        private set
    val notes = mutableStateMapOf<Box, Note>()
    val asking = mutableStateMapOf<Box, Boolean>()

    /** Starts afresh for another bag: what was chosen was for the last one. */
    fun follow(cartId: String?) {
        if (cartId == this.cartId) return
        this.cartId = cartId
        code = ""
        giftCard = ""
        usePoints = false
        codeQuote = null
        giftQuote = null
        notes.clear()
    }

    /** The balance, for an account; a guest has none to spend. */
    suspend fun loadBalance(signedIn: Boolean) {
        if (!signedIn || client == null) {
            balance = 0
            balanceFailed = false
            usePoints = false
            return
        }
        try {
            balance = client.call(com.netlet.marketplace.net.WishApi.rewards).balance
            balanceFailed = false
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            // A balance already read stays; only one never read says it failed.
            if (balance == null) balanceFailed = true
        }
    }

    /**
     * Asks what `typed` is, on the press — only a code naming nothing counts
     * against the guesses' ceiling, so it is never asked on its own — and puts
     * it in the box it belongs in. Answers whether it took.
     */
    suspend fun apply(typed: String, box: Box, cartId: String): Boolean {
        val words = typed.trim()
        if (words.isEmpty() || client == null || asking[box] == true) return false
        follow(cartId)
        asking[box] = true
        notes.remove(box)
        try {
            val answer = client.call(Api.quoteVoucher, Api.VoucherAsk(cartId, words, skip().ifEmpty { null }))
            if (!answer.ok) {
                notes[box] = Note(answer.reason ?: "voucher.unknown", false)
                return false
            }
            val into = if (answer.kind == "gift") Box.GIFT else Box.DISCOUNT
            val held = if (into == Box.GIFT) giftCard else code
            // One of each per order: a second waits for the first to come off.
            if (held.isNotEmpty() && Till.normalise(held) != Till.normalise(words)) {
                notes[box] = Note("cart.oneEach", false)
                return false
            }
            if (into == Box.GIFT) {
                giftCard = words
                giftQuote = answer
            } else {
                code = words
                codeQuote = answer
            }
            if (into != box) notes[box] = Note(if (into == Box.GIFT) "cart.codeIsGift" else "cart.giftIsCode", true)
            return true
        } catch (failure: Throwable) {
            if (failure is CancellationException) throw failure
            notes[box] = Note(failure.asApiError().sayKey, false)
            return false
        } finally {
            asking.remove(box)
        }
    }

    fun remove(box: Box) {
        if (box == Box.GIFT) {
            giftCard = ""
            giftQuote = null
        } else {
            code = ""
            codeQuote = null
        }
        notes.remove(box)
    }

    /**
     * A percentage and a minimum spend are of the goods, so each held code is
     * asked about again when the goods change. A question that fails keeps the
     * last answer: set to nothing, the bill would drop the code's discount
     * while the order still sent the code.
     */
    suspend fun requote(cartId: String) {
        if (cartId != this.cartId || client == null) return
        if (code.isNotEmpty()) quote(cartId, code)?.let { codeQuote = it }
        if (giftCard.isNotEmpty()) quote(cartId, giftCard)?.let { giftQuote = it }
    }

    private suspend fun quote(cartId: String, words: String): VoucherQuote? = try {
        client?.call(Api.quoteVoucher, Api.VoucherAsk(cartId, words, skip().ifEmpty { null }))
    } catch (failure: Throwable) {
        if (failure is CancellationException) throw failure
        null
    }

    /** What this bag comes to with the code, the card and the points. */
    fun bill(cart: Cart): Till.Bill {
        val mine = cart.id == cartId
        return Till.bill(
            cart,
            if (mine) codeQuote else null,
            if (mine) giftQuote else null,
            balance ?: 0,
            mine && usePoints,
            filsPerPoint(),
        )
    }

    /** The order's fields: only a code not known to be refused, and points only when some are spent. */
    data class OrderFields(val voucherCode: String?, val giftCardCode: String?, val usePoints: Boolean?)

    fun orderFields(cart: Cart): OrderFields {
        if (cart.id != cartId) return OrderFields(null, null, null)
        val discount = code.takeIf { it.isNotEmpty() && codeQuote?.ok != false }
        val gift = giftCard.takeIf { it.isNotEmpty() && giftQuote?.ok != false }
        return OrderFields(discount, gift, if (bill(cart).points.isZero) null else true)
    }
}
