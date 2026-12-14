package com.netlet.marketplace.model

import com.netlet.marketplace.core.Language
import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable

/**
 * The bag, as the server prices it (`Cart` in `Shared/commerce/types.ts`). A
 * bag stores no prices: every figure here is what the server computed when
 * it was read, which is why the app never adds up a total itself.
 */
@Serializable
data class Cart(
    val id: String,
    val items: List<CartItem> = emptyList(),
    val itemCount: Int = 0,
    val subtotal: Money = Money.ZERO,
    val delivery: CartDelivery = CartDelivery(),
    val total: Money = Money.ZERO,
    val codeDiscount: Money? = null,
    val tax: CartTax? = null,
    /** The account's saved addresses, by id and name, that a line or a store may go to. */
    val addresses: List<CartAddressRef>? = null,
    /** Each store's delivery: its type, door, days and the day chosen (migration 0085). */
    val stores: List<CartStoreDelivery>? = null,
    /** Whether a day and time can be chosen at all: false until 0085 is pasted. */
    val slotsReady: Boolean? = null,
    /** The units chosen for this checkout; the totals are of these alone. Absent from a bag read before the choice: all of it. */
    val chosenCount: Int? = null,
    /** Whether this is a bag somebody forgot, how many things and how long ago (`recoveryFor`): never a total, since the bag is priced again on every read. */
    val recovery: CartRecovery? = null,
) {
    /** The lines this checkout takes: all of them but what Buy now left out (`CartChoice`). */
    val chosenItems: List<CartItem> get() = items.filter { it.chosen != false }

    /** Something in the bag is left out of this checkout: checkout says it stays in the cart. */
    val leftOut: Boolean get() = items.any { it.chosen == false }

    /** The bag as checkout shows it: the chosen lines and their count (the iPhone's `forCheckout`). */
    val forCheckout: Cart get() = if (!leftOut) this else copy(items = chosenItems, itemCount = chosenCount ?: chosenItems.sumOf { it.quantity })

    /** A store's delivery as the server answered it, by the store's id. */
    fun store(vendorId: Int?): CartStoreDelivery? = vendorId?.let { id -> stores?.firstOrNull { it.vendorId == id } }

    /** A chosen day no longer offered, on a store with something in the bag: said in red, and checkout waits. */
    val slotGone: Boolean get() = slotsReady == true && stores.orEmpty().any { store -> store.slotGone && items.any { it.vendor?.id == store.vendorId } }

    val isEmpty: Boolean get() = items.isEmpty()

    /** A product's code that no longer applies: Place order waits until it is removed (`checkout.codeProblem`). */
    val codeProblem: Boolean get() = items.any { it.codeProblem != null }

    /** The plain line for a variant — no extras, no set — which a card adds to and counts. */
    fun plainLine(variantId: String): CartItem? = items.firstOrNull { it.variantId == variantId && it.addons.isNullOrEmpty() && it.bundleName == null }

    /**
     * What the bag saves, from figures the server sent and each line already
     * shows, only added up (the iPhone's `Cart.savings`): each line's own price
     * below the shelf's — `agreedFrom` is per unit, so times its quantity — the
     * lines' codes, and a member's free delivery. Never a struck-through price
     * or a percentage, the advertised claim a permit governs.
     */
    val savings: Money
        get() {
            val lines = chosenItems.sumOf { item ->
                val listed = item.agreedFrom ?: return@sumOf 0L
                if (listed.fils > item.unitPrice.fils) (listed.fils - item.unitPrice.fils) * item.quantity else 0L
            }
            val codes = (codeDiscount?.fils ?: 0L).coerceAtLeast(0L)
            val waived = (delivery.memberWaived?.fils ?: 0L).coerceAtLeast(0L)
            return Money(lines + codes + waived, total.currencyCode)
        }
}

/**
 * One store's part of the bag: its lines, and the parcels the server priced
 * for it — the web's `bagGroups`, the iPhone's `BagGroup`.
 */
data class BagGroup(val store: CartStore, val items: List<CartItem>, val delivery: List<CartDeliveryLine>) {
    companion object {
        /**
         * Each store's lines together, in the order the first of them was
         * added, with its parcels regular first; null when any line names no
         * store, and the bag is then drawn as one list.
         */
        fun groups(cart: Cart): List<BagGroup>? {
            if (cart.items.isEmpty() || cart.items.any { it.vendor == null }) return null
            val order = mutableListOf<String>()
            val stores = mutableMapOf<String, CartStore>()
            val lines = mutableMapOf<String, MutableList<CartItem>>()
            for (item in cart.items) {
                val store = item.vendor ?: continue
                if (store.slug !in stores) { order += store.slug; stores[store.slug] = store }
                if (stores[store.slug]?.id == null && store.id != null) stores[store.slug] = store
                lines.getOrPut(store.slug) { mutableListOf() } += item
            }
            return order.mapNotNull { slug ->
                val store = stores[slug] ?: return@mapNotNull null
                val parcels = cart.delivery.perVendor.filter { it.vendorId != null && it.vendorId == store.id }
                BagGroup(store, lines[slug].orEmpty(), parcels.filter { it.choice != "fast" } + parcels.filter { it.choice == "fast" })
            }
        }

        /** How far a parcel is toward free delivery, 0 to 1, from the server's own figures; null with no threshold left. */
        fun freeProgress(line: CartDeliveryLine): Float? {
            val toFree = line.toFree?.takeIf { !it.isZero } ?: return null
            val goods = line.goods ?: return null
            val threshold = goods.fils + toFree.fils
            if (threshold <= 0) return null
            return (goods.fils.toFloat() / threshold).coerceIn(0f, 1f)
        }
    }
}

/**
 * A bag left alone from six hours to a fortnight (`ABANDON_AFTER_HOURS`,
 * `STALE_AFTER_DAYS`), resolved on the read rather than by a job that might
 * not run: said in the cart where it is seen, the iPhone's and the web's.
 */
@Serializable
data class CartRecovery(val remind: Boolean = false, val itemCount: Int? = null, val hours: Int? = null) {
    /** The two lines it is said in, as message keys with their counts; null when there is nothing to say. */
    fun words(): Pair<Pair<String, Int>, Pair<String, Int>>? {
        val count = itemCount ?: return null
        val age = hours ?: return null
        if (!remind || count <= 0) return null
        val title = if (count == 1) "cart.recoveryTitleOne" to count else "cart.recoveryTitle" to count
        val note = if (age >= 48) "cart.recoveryNoteDays" to age / 24 else "cart.recoveryNote" to age
        return title to note
    }
}

@Serializable
data class CartTax(val amount: Money, val ratePercent: String)

@Serializable
data class CartDelivery(
    val total: Money = Money.ZERO,
    val perVendor: List<CartDeliveryLine> = emptyList(),
    val memberWaived: Money? = null,
    /** A member's every delivery is free, Express included. */
    val memberFree: Boolean = false,
)

/**
 * What a press in a store's delivery sheet changes; a part left null is left
 * as it is. `setsSlot` with no `slot` takes the day off ("Any day").
 */
data class StoreDeliveryChange(
    val choice: String? = null,
    val door: Door? = null,
    val setsSlot: Boolean = false,
    val slot: DeliverySlot? = null,
) {
    sealed class Door {
        data object Order : Door()
        data class Saved(val id: Int) : Door()
    }

    /** This change laid over one sent before it, as the sheet draws it ahead of the bag's answer. */
    fun over(earlier: StoreDeliveryChange): StoreDeliveryChange = StoreDeliveryChange(
        choice = choice ?: earlier.choice,
        door = door ?: earlier.door,
        setsSlot = setsSlot || earlier.setsSlot,
        slot = if (setsSlot) slot else earlier.slot,
    )
}

@Serializable
data class CartAddressRef(val id: Int, val label: String = "")

/** A day and a time of day a shopper would like a store's parcels: a preference, never a promise. */
@Serializable
data class DeliverySlot(val date: String, val window: String)

/**
 * One store's delivery in the bag, for the row under its lines (migration
 * 0085, `CartStoreDelivery` on the web, the iPhone's of the same name). Every
 * figure is the server's: which days and times may be chosen is
 * `Shared/commerce/deliverySlots.ts`'s answer.
 */
@Serializable
data class CartStoreDelivery(
    val vendorId: Int,
    /** "regular", "fast", or "mixed" while its lines were chosen one by one and differ. */
    val choice: String = "regular",
    val fast: Fast? = null,
    val standard: Standard = Standard(),
    /** A saved address's id, "mixed" for more than one, or null for the order's own. */
    val addressId: kotlinx.serialization.json.JsonElement? = null,
    val days: List<Day> = emptyList(),
    val slot: DeliverySlot? = null,
    /** "unset", "kept" or "gone". */
    val slotState: String = "unset",
) {
    @Serializable data class Fast(val fee: Money, val speed: String? = null)
    @Serializable data class Standard(val fee: Money? = null, val freeOver: Money? = null)
    @Serializable data class Day(val date: String, val windows: List<String> = emptyList())

    sealed class Door {
        data object Order : Door()
        data class Saved(val id: Int) : Door()
        data object Mixed : Door()
    }

    val door: Door
        get() {
            val value = addressId as? kotlinx.serialization.json.JsonPrimitive ?: return Door.Order
            value.content.toIntOrNull()?.takeIf { !value.isString }?.let { return Door.Saved(it) }
            return if (value.isString && value.content == "mixed") Door.Mixed else Door.Order
        }

    val slotGone: Boolean get() = slotState == "gone"
}

@Serializable
data class CartDeliveryLine(
    val vendorId: Int? = null,
    val vendorName: String? = null,
    val vendorNameAr: String? = null,
    val fee: Money = Money.ZERO,
    /** Free by the store's threshold, or waived for a member. */
    val free: Boolean = false,
    val goods: Money? = null,
    val toFree: Money? = null,
    /** "fast" on a fast parcel, which is charged its own fee. */
    val choice: String? = null,
    /** The door this delivery goes to, when a line was sent elsewhere. */
    val destinationLabel: String? = null,
)

@Serializable
data class CartDestination(val id: Int? = null, val label: String = "")

@Serializable
data class CartAddon(val id: String? = null, val label: String = "", val labelAr: String? = null, val price: Money? = null)

@Serializable
data class CartStore(val id: Int? = null, val name: String, val nameAr: String? = null, val slug: String) {
    fun name(language: Language): String = if (language == Language.AR && !nameAr.isNullOrBlank()) nameAr else name
}

@Serializable
data class CartItem(
    val lineId: String,
    val variantId: String,
    val productHandle: String,
    val productTitle: String,
    val productTitleAr: String? = null,
    val variantTitle: String = "",
    val image: ProductImage? = null,
    val unitPrice: Money,
    val quantity: Int,
    val lineTotal: Money,
    val bundleName: String? = null,
    /** The set this line belongs to: a set is chosen or left out whole. */
    val bundleId: String? = null,
    /** Whether this checkout takes the line; null from a bag read before the choice. */
    val chosen: Boolean? = null,
    val addons: List<CartAddon>? = null,
    val vendor: CartStore? = null,
    val productId: String? = null,
    val maxQuantity: Int? = null,
    /** The list price, when something lowered this line's: an agreed price, a subscriber's or a member's, which `priceReason` names. */
    val agreedFrom: Money? = null,
    val priceReason: String? = null,
    /** The agreed price was one the store sent to this cart unasked (0094). */
    val agreedByStore: Boolean? = null,
    /** The saved address this line goes to, when not where the order goes. */
    val destination: CartDestination? = null,
    /** The seller's band for this line ("next_day"), and for a line sent Express its own. */
    val deliverySpeed: String? = null,
    val deliveryChoice: String? = null,
    /** The line's own discount code (migration 0074) and what it takes off this line. */
    val code: LineCode? = null,
    /** A code on this line that no longer takes anything off, and why (a key). */
    val codeProblem: LineCodeProblem? = null,
) {
    fun title(language: Language): String = if (language == Language.AR && !productTitleAr.isNullOrBlank()) productTitleAr else productTitle

    /** What the shopper pays for this line: less its own code. */
    val finalTotal: Money get() = code?.let { lineTotal - it.amount } ?: lineTotal

    /** A lone "Default" names nothing a shopper chose. */
    val variantLabel: String? get() = variantTitle.takeUnless { it.isBlank() || it == "Default" }
}

/** A store's or a product's discount code on one line (0074): the code, what it takes off and who pays it. */
@Serializable
data class LineCode(val code: String, val amount: Money, val fundedBy: String? = null)

/** A code still on a line that no longer applies, and why, as a message key; Place order waits on it. */
@Serializable
data class LineCodeProblem(val code: String, val reason: String)
