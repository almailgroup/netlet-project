package com.netlet.marketplace.model

import com.netlet.marketplace.core.Money
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.URLDecoder

/** A member of NetLet's team's seat: their role and the areas it opens (`Shared/inventory/team.ts`). */
@Serializable
data class TeamSeat(val roleId: Int, val slug: String? = null, val name: String? = null, val nameAr: String? = null, val areas: List<String> = emptyList())

/**
 * Who is asking, as the portal sees them (`inventory.me`, `resolveActor`): a
 * shopper, a store's member at a rank, a delivery company's person, or one of
 * NetLet's administrators — a full one, or a member of the team holding a role.
 */
@Serializable
data class SellerIdentity(
    val kind: String,
    val userId: Int,
    val vendorId: Int? = null,
    val role: String? = null,
    val courierId: Int? = null,
    /** Capabilities an administrator granted this account on their own (3.3.9). */
    val grants: List<String>? = null,
    /** The shop's owner (`OWNER_EMAIL`). */
    val owner: Boolean? = null,
    /** An administrator's rights held back on a device the owner has not authorised. */
    val adminLocked: Boolean? = null,
    val team: TeamSeat? = null,
) {
    /** Somebody the portal is for: a store's, a delivery company's or NetLet's own. */
    val inPortal: Boolean get() = kind == "vendor" || kind == "courier" || kind == "admin" || !grants.isNullOrEmpty() || adminLocked == true

    /** The store this person acts for, when they act for one. */
    val ownVendor: Int? get() = if (kind == "vendor") vendorId else null
}

/** A store's own name, for the account's seller card (`inventory.myStore`). */
@Serializable
data class OwnStore(val id: Int, val name: String, val nameAr: String? = null, val slug: String? = null)

/**
 * The portal's menu and the permission model it is filtered by — the web's
 * `ADMIN_MENU` and `Shared/inventory/permissions.ts`, read from the exported
 * `portal.json`, so the app offers exactly the pages the website does to the
 * same person. A hidden link is a courtesy, never a control: the server
 * refuses whatever the person may not do.
 */
class PortalRules(
    val menu: List<Group> = emptyList(),
    val ranks: Map<String, Int> = mapOf("staff" to 0, "manager" to 1, "owner" to 2),
    val needs: Map<String, String> = emptyMap(),
    val adminOnly: Set<String> = emptySet(),
    val courier: Set<String> = setOf("delivery.view", "delivery.move"),
    val grantable: Set<String> = emptySet(),
    /** NetLet's team: which capabilities each area opens. */
    val areaCapabilities: Map<String, Set<String>> = emptyMap(),
    /** Where a line may move from each state (`nextStates`). */
    val fulfilment: Map<String, List<String>> = emptyMap(),
) {
    data class Link(val href: String, val label: String, val need: List<String>, val storeOnly: Boolean = false)
    data class Group(val label: String?, val links: List<Link>)

    fun nextStates(state: String): List<String> = fulfilment[state].orEmpty()

    /** `can`: an administrator reaches everything, a delivery company's people their board, a store's people their own store at their rank. */
    fun can(actor: SellerIdentity, capability: String, vendorId: Int? = null): Boolean {
        if (capability == "platform.devices") return actor.kind == "admin" && actor.owner == true && actor.team == null
        if (actor.kind == "admin") {
            val seat = actor.team ?: return true
            return seat.areas.any { areaCapabilities[it]?.contains(capability) == true }
        }
        if (actor.grants?.contains(capability) == true && capability in grantable) return true
        return when (actor.kind) {
            "courier" -> capability in courier
            "vendor" -> {
                if (capability in adminOnly) return false
                if (vendorId != null && vendorId != actor.vendorId) return false
                val needed = needs[capability] ?: return false
                val role = actor.role ?: return false
                (ranks[role] ?: -1) >= (ranks[needed] ?: Int.MAX_VALUE)
            }
            else -> false
        }
    }

    fun canAny(actor: SellerIdentity, capabilities: List<String>): Boolean = capabilities.any { can(actor, it, actor.ownVendor) }

    /** The menu this person may use, keeping only the pages the app draws. */
    fun menu(actor: SellerIdentity): List<Group> = menu.map { group ->
        Group(group.label, group.links.filter { PortalPage.parse(it.href) != null && !(it.storeOnly && actor.kind == "admin") && canAny(actor, it.need) })
    }.filter { it.links.isNotEmpty() }

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        fun read(text: String): PortalRules {
            val root = json.parseToJsonElement(text).jsonObject
            fun strings(element: kotlinx.serialization.json.JsonElement?): List<String> = when (element) {
                is JsonArray -> element.mapNotNull { (it as? JsonPrimitive)?.contentOrNull }
                is JsonPrimitive -> listOfNotNull(element.contentOrNull)
                else -> emptyList()
            }
            val menu = root["menu"]?.jsonArray.orEmpty().map { group ->
                val g = group.jsonObject
                Group(
                    label = (g["label"] as? JsonPrimitive)?.contentOrNull,
                    links = g["links"]?.jsonArray.orEmpty().map { link ->
                        val l = link.jsonObject
                        Link(
                            href = l["href"]!!.jsonPrimitive.content,
                            label = l["label"]!!.jsonPrimitive.content,
                            need = strings(l["need"]),
                            storeOnly = (l["storeOnly"] as? JsonPrimitive)?.booleanOrNull ?: false,
                        )
                    },
                )
            }
            val team = root["team"] as? JsonObject
            return PortalRules(
                menu = menu,
                ranks = (root["ranks"] as? JsonObject)?.mapValues { it.value.jsonPrimitive.intOrNull ?: 0 } ?: mapOf("staff" to 0, "manager" to 1, "owner" to 2),
                needs = (root["needs"] as? JsonObject)?.mapValues { it.value.jsonPrimitive.content }.orEmpty(),
                adminOnly = strings(root["adminOnly"]).toSet(),
                courier = strings(root["courier"]).toSet(),
                grantable = strings(root["grantable"]).toSet(),
                areaCapabilities = (team?.get("capabilities") as? JsonObject)?.mapValues { strings(it.value).toSet() }.orEmpty(),
                fulfilment = (root["fulfilment"] as? JsonObject)?.mapValues { strings(it.value) }.orEmpty(),
            )
        }
    }
}

/**
 * A page of the portal the app draws, read off the web address that names it,
 * so a link, a tile and the menu agree on what opens. An address the app does
 * not draw yet is null, and nothing offers it.
 */
sealed class PortalPage {
    data object Home : PortalPage()
    /** The orders desk; `view` a stage to open on (`?view=toDo`), `query` the search, `open` an order to open. */
    data class Orders(val view: String? = null, val query: String? = null, val open: Int? = null) : PortalPage()

    companion object {
        fun parse(href: String): PortalPage? {
            val path = href.substringBefore('?').trimEnd('/').ifEmpty { "/admin" }
            val query = href.substringAfter('?', "").split('&').filter { it.contains('=') }.associate {
                it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8")
            }
            return when (path) {
                "/admin" -> Home
                "/admin/orders" -> Orders(
                    view = query["view"]?.takeIf { it in DeskStages.views },
                    query = query["q"]?.takeIf { it.isNotBlank() },
                    open = query["open"]?.toIntOrNull(),
                )
                else -> null
            }
        }
    }
}

/** The overview's counts (`inventory.overview`). */
@Serializable
data class PortalCounts(
    val draft: Int = 0,
    val pendingReview: Int = 0,
    val published: Int = 0,
    val archived: Int = 0,
    val outOfStock: Int = 0,
    val lowStock: Int = 0,
    val vendorsPending: Int = 0,
    val vendorsApproved: Int = 0,
    val zeroCommission: List<ZeroCommission> = emptyList(),
) {
    @Serializable data class ZeroCommission(val id: Int)
}

/** An order on the seller's desk (`orders.forSeller`): the reader's own figure, not the basket's. */
@Serializable
data class DeskOrder(
    val id: Int,
    val reference: String,
    val status: String,
    val paymentMethod: String? = null,
    val placedAt: String,
    val vendorCount: Int = 1,
    val orderTotal: Money,
    /** Where it stands on the reader's desk (`sellerDesk.ts`). */
    val stage: String? = null,
    /** How many of the reader's lines are still to be packed. */
    val toPack: Int? = null,
    /** What it was placed at for the reader, whatever became of it since. */
    val placedTotal: Money? = null,
)

@Serializable
data class DeskOrdersPage(val rows: List<DeskOrder>, val total: Int, val page: Int, val pageSize: Int, val counts: Map<String, Int>? = null) {
    val pages: Int get() = maxOf(1, (total + maxOf(pageSize, 1) - 1) / maxOf(pageSize, 1))
}

/** What moving several orders along answered (`orders.moveMany`). */
@Serializable
data class DeskMoveResult(val lines: Int, val orders: Int, val refused: List<Refusal> = emptyList()) {
    @Serializable data class Refusal(val reference: String, val reason: String)
}

/** One order opened on the desk (`orders.forSellerDetail`): where it goes and the lines this person may act on. */
@Serializable
data class DeskOrderDetail(val scope: String? = null, val order: Order, val lines: List<Line>) {
    @Serializable
    data class Order(
        val id: Int,
        val reference: String,
        val status: String,
        val placedAt: String,
        val contactName: String? = null,
        /** The shopper's number: NetLet's, and a store's that carries its own parcels. */
        val contactPhone: String? = null,
        /** Where the receipt went: NetLet's alone. */
        val email: String? = null,
        val paymentMethod: String? = null,
        val addressLine: String? = null,
        val addressNotes: String? = null,
        val deliveryPin: Pin? = null,
        val subscriptionId: Int? = null,
    ) {
        /** `canRecordCollection`: cash is recorded once, for the basket, while it is still owed. */
        val mayRecordCash: Boolean get() = paymentMethod == "cod" && status == "pending_payment"
    }

    @Serializable
    data class Line(
        val id: Int,
        val productTitle: String,
        val variantTitle: String? = null,
        val quantity: Int,
        val unitPrice: Money,
        val lineTotal: Money,
        val fulfilment: String,
        val deliveredAt: String? = null,
        val centreId: Int? = null,
        val addons: List<Addon> = emptyList(),
        val destination: Destination? = null,
    ) {
        @Serializable data class Addon(val id: Int, val label: String, val price: Money)
        @Serializable data class Destination(val label: String, val addressLine: String? = null, val pin: Pin? = null)

        val variantLabel: String? get() = variantTitle?.takeIf { it.isNotBlank() && it != "Default" }
    }
}

@Serializable
data class CashRecorded(val recorded: Boolean)

/** The desk's stages in the web's order (`DESK_VIEWS`) and what each is called (`sellerDesk.ts`). */
object DeskStages {
    val views = listOf("all", "toDo", "onTheWay", "toCollect", "done", "cancelled")
    /** The steps several orders can be moved along to at once (`DESK_MOVES`). */
    val moves = listOf("preparing", "shipped", "delivered")

    fun movable(stage: String?): Boolean = stage == "toDo" || stage == "onTheWay"

    /** What a row says the order is worth (`deskTotal`): once it came to nothing, what it was placed at, struck through. */
    fun total(orderTotal: Money, placed: Money?): Pair<Money, Boolean> =
        if (orderTotal.fils == 0L && placed != null && placed.fils != 0L) placed to true else orderTotal to false

    fun label(view: String): String = when (view) {
        "toDo" -> "admin.deskToDo"
        "onTheWay" -> "admin.deskOnTheWay"
        "toCollect" -> "admin.deskToCollect"
        "done" -> "admin.deskDone"
        "cancelled" -> "admin.deskCancelled"
        else -> "admin.deskAll"
    }

    fun payment(status: String): String = when (status) {
        "paid" -> "admin.orderPaid"
        "cancelled" -> "admin.orderCancelled"
        "refunded" -> "admin.orderRefunded"
        else -> "admin.orderPendingPayment"
    }

    fun fulfilment(state: String): String = when (state) {
        "preparing" -> "admin.fulfilPreparing"
        "shipped" -> "admin.fulfilShipped"
        "delivered" -> "admin.fulfilDelivered"
        "cancelled" -> "admin.fulfilCancelled"
        "returned" -> "admin.fulfilReturned"
        else -> "admin.fulfilPending"
    }

    /** What pressing does, not where the line ends up. */
    fun move(state: String): String = when (state) {
        "preparing" -> "admin.moveToPreparing"
        "shipped" -> "admin.moveToShipped"
        "delivered" -> "admin.moveToDelivered"
        "cancelled" -> "admin.moveToCancelled"
        "returned" -> "admin.fulfilReturned"
        else -> "admin.moveToPending"
    }

    /** The number the shopper gave the driver, as a phone dials it: a Kuwaiti number kept as its eight digits. */
    fun dialable(phone: String?): String? {
        val digits = phone?.filter { it in '0'..'9' } ?: return null
        val full = if (digits.length == 8) "965$digits" else digits
        return full.takeIf { it.length in 10..15 && !it.startsWith("0") }
    }

    /** `+965 5000 1234`, the way a number is read out (`displayNumber`). */
    fun shown(digits: String): String =
        if (digits.length == 11 && digits.startsWith("965")) "+965 ${digits.substring(3, 7)} ${digits.substring(7)}" else "+$digits"
}
