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
import kotlinx.serialization.json.doubleOrNull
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
    /**
     * Two-step sign-in is required of this account and not set up yet, so it
     * is a shopper until it is: "admin" for NetLet's people, "vendor" for a
     * store's owner or manager (`twoStepGate` on the server).
     */
    val twoStepNeeded: String? = null,
) {
    /** Somebody the portal is for: a store's, a delivery company's or NetLet's own. */
    val inPortal: Boolean get() = kind == "vendor" || kind == "courier" || kind == "admin" || !grants.isNullOrEmpty() || adminLocked == true || twoStepNeeded != null

    /** Somebody the portal is for whose rights are held back: an install the owner has not authorised, or two-step not set up. */
    val heldBack: Boolean get() = adminLocked == true || twoStepNeeded != null

    /** The store this person acts for, when they act for one. */
    val ownVendor: Int? get() = if (kind == "vendor") vendorId else null
}

/** A store's own name, for the account's seller card (`inventory.myStore`). */
@Serializable
data class OwnStore(val id: Int, val name: String, val nameAr: String? = null, val slug: String? = null, val autoPublish: Boolean = false)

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
    /** NetLet's team's areas in the menu's order, and the longest a role's name may be (`TEAM_AREAS`, `ROLE_NAME_MAX`). */
    val teamAreas: List<String> = emptyList(),
    val roleNameMax: Int = 40,
    /** The longest name a full administrator gives a team member (`TEAM_MEMBER_NAME_MAX`). */
    val memberNameMax: Int = 120,
    /** Where a line may move from each state (`nextStates`). */
    val fulfilment: Map<String, List<String>> = emptyMap(),
    /** How many requests the returns desk reads at once (`RETURN_DESK_PAGE`). */
    val returnDeskPage: Int = 100,
    /** When a seller is paid: days after a cash order is collected, and the window after a card one (`payoutSchedule.ts`). */
    val settlementCod: Int = 14,
    val settlementCardMin: Int = 1,
    val settlementCardMax: Int = 3,
    /** The longest bank reference a transfer takes. */
    val maxBankReference: Int = 80,
    /** How long a store's payouts wait after its payout account changes (`PAYOUT_HOLD_HOURS`). */
    val payoutHoldHours: Int = 72,
    /** How many claims the warranty desk reads at once (`WARRANTY_DESK_PAGE`). */
    val warrantyDeskPage: Int = 100,
    /** The longest words a store gives with its answer to a set (`BUNDLE_NOTE_MAX`). */
    val bundleNoteMax: Int = 500,
    /** A shipment to NetLet's centre: at most this many lines, each of at most this many units (`portal.json`'s `inbound`). */
    val inboundMaxLines: Int = 50,
    val inboundMaxUnits: Int = 10_000,
    /** Paid placements' places, rates, room and banner shape (`portal.json`'s `ads`). */
    val ads: AdsRules = AdsRules(),
    /** Sponsored products' lengths, highest day rate and days to pay (`portal.json`'s `sponsor`). */
    val sponsor: SponsorLimits = SponsorLimits(),
    /** The home page's banner: how many pictures, their shape and the longest link and name (`portal.json`'s `homeBanner`). */
    val frontBanner: FrontBannerRules = FrontBannerRules(),
    /** How many claims the damage desk reads at once (`CLAIM_PAGE`), and a company's longest answer to one. */
    val claimPage: Int = 100,
    val maxClaimResponse: Int = 2000,
    /** The spreadsheet import's columns, department words, limits and template. */
    val upload: UploadRules = UploadRules(),
    /** The kinds of act the audit trail is narrowed by (`AUDIT_AREAS`). */
    val auditAreas: List<String> = listOf("products", "stores", "orders", "money", "people", "settings"),
    /** The most months one grant of membership gives, and its note's longest (`MAX_GRANT_MONTHS`, `MAX_GRANT_NOTE`). */
    val maxGrantMonths: Int = 12,
    val maxGrantNote: Int = 300,
    /** The most a store may offer affiliates on a product (`MAX_AFFILIATE_PERCENT`). */
    val maxAffiliatePercent: Double = 20.0,
    /** The badge a person awards and the floors the measured ones are earned by (`vendorHealth.ts`). */
    val badges: BadgeRules = BadgeRules(),
    /** The occasions desk's limits (`portal.json`'s `occasions`). */
    val occasions: OccasionRules.Limits = OccasionRules.Limits(),
    /** The guide editor's lengths (`portal.json`'s `guides`). */
    val guides: GuideRules.Limits = GuideRules.Limits(),
    /** The portal search's kinds in their order, what each asks of whoever opens it, and the words it takes (`portal.json`'s `search`). */
    val searchKinds: List<String> = listOf("product", "order", "store", "person", "return", "code"),
    val searchNeeds: Map<String, List<String>> = emptyMap(),
    val searchMin: Int = 2,
    val searchMax: Int = 120,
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

    /** The kinds this person's search finds, in the order they are drawn (`searchableKinds`). */
    fun searchableKinds(actor: SellerIdentity): List<String> = searchKinds.filter { kind -> canAny(actor, searchNeeds[kind].orEmpty()) }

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
                teamAreas = strings(team?.get("areas")),
                roleNameMax = (team?.get("nameMax") as? JsonPrimitive)?.intOrNull ?: 40,
                memberNameMax = (team?.get("memberNameMax") as? JsonPrimitive)?.intOrNull ?: 120,
                fulfilment = (root["fulfilment"] as? JsonObject)?.mapValues { strings(it.value) }.orEmpty(),
                returnDeskPage = (root["returnDeskPage"] as? JsonPrimitive)?.intOrNull ?: 100,
                settlementCod = ((root["settlement"] as? JsonObject)?.get("cod") as? JsonPrimitive)?.intOrNull ?: 14,
                settlementCardMin = ((root["settlement"] as? JsonObject)?.get("cardMin") as? JsonPrimitive)?.intOrNull ?: 1,
                settlementCardMax = ((root["settlement"] as? JsonObject)?.get("cardMax") as? JsonPrimitive)?.intOrNull ?: 3,
                maxBankReference = (root["maxBankReference"] as? JsonPrimitive)?.intOrNull ?: 80,
                payoutHoldHours = (root["payoutHoldHours"] as? JsonPrimitive)?.intOrNull ?: 72,
                warrantyDeskPage = (root["warrantyDeskPage"] as? JsonPrimitive)?.intOrNull ?: 100,
                bundleNoteMax = ((root["bundles"] as? JsonObject)?.get("noteMax") as? JsonPrimitive)?.intOrNull ?: 500,
                inboundMaxLines = ((root["inbound"] as? JsonObject)?.get("maxLines") as? JsonPrimitive)?.intOrNull ?: 50,
                inboundMaxUnits = ((root["inbound"] as? JsonObject)?.get("maxUnits") as? JsonPrimitive)?.intOrNull ?: 10_000,
                ads = (root["ads"] as? JsonObject)?.let { ads ->
                    fun int(key: String, fallback: Int) = (ads[key] as? JsonPrimitive)?.intOrNull ?: fallback
                    AdsRules(
                        slots = strings(ads["slots"]).ifEmpty { AdsRules().slots },
                        rates = (ads["rates"] as? JsonObject)?.mapValues { it.value.jsonPrimitive.content }.orEmpty(),
                        capacity = (ads["capacity"] as? JsonObject)?.mapValues { it.value.jsonPrimitive.intOrNull ?: 0 }.orEmpty(),
                        maxDays = int("maxDays", 30), maxLeadDays = int("maxLeadDays", 90), headlineMax = int("headlineMax", 80),
                        noteMax = int("noteMax", 400), bannerAspect = (ads["bannerAspect"] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: 3.0,
                        bannerMinWidth = int("bannerMinWidth", 900), bannerMaxWidth = int("bannerMaxWidth", 2400),
                    )
                } ?: AdsRules(),
                sponsor = (root["sponsor"] as? JsonObject)?.let { sponsor ->
                    fun int(key: String, fallback: Int) = (sponsor[key] as? JsonPrimitive)?.intOrNull ?: fallback
                    SponsorLimits(
                        noteMax = int("noteMax", 400), referenceMax = int("referenceMax", 80),
                        maxRate = (sponsor["maxRate"] as? JsonPrimitive)?.content ?: "999.000", payWithinDays = int("payWithinDays", 3),
                    )
                } ?: SponsorLimits(),
                frontBanner = (root["homeBanner"] as? JsonObject)?.let { banner ->
                    fun int(key: String, fallback: Int) = (banner[key] as? JsonPrimitive)?.intOrNull ?: fallback
                    FrontBannerRules(
                        max = int("max", 6), aspect = (banner["aspect"] as? JsonPrimitive)?.doubleOrNull ?: 1.6,
                        maxWidth = int("maxWidth", 1600), minWidth = int("minWidth", 960), linkMax = int("linkMax", 180),
                        nameMax = int("nameMax", 120), defaultLink = (banner["defaultLink"] as? JsonPrimitive)?.content ?: "/categories",
                        host = (banner["host"] as? JsonPrimitive)?.content ?: "netlet.net",
                    )
                } ?: FrontBannerRules(),
                claimPage = (root["claimPage"] as? JsonPrimitive)?.intOrNull ?: 100,
                maxClaimResponse = (root["maxClaimResponse"] as? JsonPrimitive)?.intOrNull ?: 2000,
                auditAreas = strings(root["auditAreas"]).ifEmpty { listOf("products", "stores", "orders", "money", "people", "settings") },
                maxGrantMonths = ((root["money"] as? JsonObject)?.get("maxGrantMonths") as? JsonPrimitive)?.intOrNull ?: 12,
                maxGrantNote = ((root["money"] as? JsonObject)?.get("maxGrantNote") as? JsonPrimitive)?.intOrNull ?: 300,
                maxAffiliatePercent = ((root["money"] as? JsonObject)?.get("maxAffiliatePercent") as? JsonPrimitive)?.doubleOrNull ?: 20.0,
                badges = (root["badges"] as? JsonObject)?.let { badges ->
                    fun number(name: String) = (badges[name] as? JsonPrimitive)?.doubleOrNull
                    BadgeRules(
                        awarded = strings(badges["awarded"]).ifEmpty { listOf("verified") },
                        highRatingFloor = number("highRatingFloor") ?: 4.5,
                        highRatingMinReviews = number("highRatingMinReviews")?.toInt() ?: 5,
                        fastShare = number("fastShare") ?: 0.8,
                        fastHours = number("fastHours")?.toInt() ?: 72,
                        fastWindowDays = number("fastWindowDays")?.toInt() ?: 90,
                        fastMinDeliveries = number("fastMinDeliveries")?.toInt() ?: 5,
                    )
                } ?: BadgeRules(),
                occasions = (root["occasions"] as? JsonObject)?.let { o ->
                    fun int(key: String, fallback: Int) = (o[key] as? JsonPrimitive)?.intOrNull ?: fallback
                    OccasionRules.Limits(titleMax = int("titleMax", 80), slugMax = int("slugMax", 40), maxProducts = int("maxProducts", 60), maxDays = int("maxDays", 366))
                } ?: OccasionRules.Limits(),
                guides = (root["guides"] as? JsonObject)?.let { g ->
                    fun int(key: String, fallback: Int) = (g[key] as? JsonPrimitive)?.intOrNull ?: fallback
                    GuideRules.Limits(
                        titleMax = int("titleMax", 140), summaryMax = int("summaryMax", 400), stepTitleMax = int("stepTitleMax", 120),
                        stepBodyMax = int("stepBodyMax", 1000), maxSteps = int("maxSteps", 10), topicMax = int("topicMax", 200),
                    )
                } ?: GuideRules.Limits(),
                searchKinds = strings((root["search"] as? JsonObject)?.get("kinds")).ifEmpty { listOf("product", "order", "store", "person", "return", "code") },
                searchNeeds = ((root["search"] as? JsonObject)?.get("needs") as? JsonObject)?.mapValues { strings(it.value) }.orEmpty(),
                searchMin = ((root["search"] as? JsonObject)?.get("minimum") as? JsonPrimitive)?.intOrNull ?: 2,
                searchMax = ((root["search"] as? JsonObject)?.get("maximum") as? JsonPrimitive)?.intOrNull ?: 120,
                upload = (root["upload"] as? JsonObject)?.let { upload ->
                    val limits = upload["limits"] as? JsonObject
                    fun limit(name: String, fallback: Int) = (limits?.get(name) as? JsonPrimitive)?.intOrNull ?: fallback
                    UploadRules(
                        columns = (upload["columns"] as? JsonObject)?.mapValues { strings(it.value) }.orEmpty(),
                        departmentWords = (upload["departmentWords"] as? JsonObject)?.mapValues { strings(it.value) }.orEmpty(),
                        limit = (upload["limit"] as? JsonPrimitive)?.intOrNull ?: 1000,
                        limits = UploadRules.Limits(
                            title = limit("title", 255), sku = limit("sku", 64), description = limit("description", 20_000),
                            imageUrl = limit("imageUrl", 2000), category = limit("category", 120), stock = limit("stock", 1_000_000),
                        ),
                        categoriseBatch = (upload["categoriseBatch"] as? JsonPrimitive)?.intOrNull ?: 100,
                        template = (upload["template"] as? JsonPrimitive)?.contentOrNull.orEmpty(),
                    )
                } ?: UploadRules(),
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
    /** The store's products; `vendorId` a store an administrator came from, `query` the search. */
    data class Products(val vendorId: Int? = null, val query: String? = null) : PortalPage()
    /** What has run out or is running low, and what came in. */
    data object Stock : PortalPage()
    /** One product's editor (`/admin/products/:id`). */
    data class Editor(val productId: Int) : PortalPage()
    /** Adding a product (`/admin/products/new`), in the store an administrator came from. */
    data class NewProduct(val vendorId: Int? = null) : PortalPage()
    /** Returns and exchanges (`/admin/returns`); `query` a search the portal's search pointed at. */
    data class Returns(val query: String? = null) : PortalPage()
    /** Price requests (`/admin/offers`); `?view=carts` opens on the store's products in shoppers' carts. */
    data class Offers(val inCarts: Boolean = false) : PortalPage()
    /** What each store is owed and when (`/admin/payouts`); NetLet also prepares, files and records. */
    data object Payouts : PortalPage()
    /** Discount codes and gift cards (`/admin/promotions`); `query` a search the portal's search pointed at. */
    data class Promotions(val query: String? = null) : PortalPage()

    /** The store's team: who can sign in, at which rank. */
    data object Team : PortalPage()

    /** The ways the store lets its shoppers pay. */
    data object PaymentMethods : PortalPage()

    /** The store's own papers. */
    data object StoreDocuments : PortalPage()

    /** How often the store's products were opened, and whether people bought. */
    data object Views : PortalPage()
    data object Bundles : PortalPage()
    data object Import : PortalPage()
    data class Warranty(val query: String? = null) : PortalPage()
    data object Claims : PortalPage()
    data object Review : PortalPage()
    data object Commission : PortalPage()
    /** NetLet's help inbox (`/admin/support`), and one conversation in it (`/admin/support/:id`). */
    data object Support : PortalPage()
    data class SupportThread(val id: Int) : PortalPage()
    /** What the orders froze, reported, and the cash-outs waiting (`/admin/finance`). */
    data object Finance : PortalPage()
    /** Every invoice and credit note NetLet has issued (`/admin/invoices`). */
    data object Invoices : PortalPage()
    /** The audit trail (`/admin/audit`), a store's own history from its page (`?vendor=`). */
    data class Audit(val vendorId: Int? = null) : PortalPage()
    /** The switchboard and the numbers set without a deploy (`/admin/features`). */
    data object Features : PortalPage()
    /** NetLet's standing orders: Subscribe & Save and Auto purchase, counted and run by hand (`/admin/subscriptions`). */
    data object Subscriptions : PortalPage()
    /** Everybody with an account (`/admin/people`), `?q=` the one a press in the portal's search pointed at. */
    data class People(val query: String? = null) : PortalPage()
    /** NetLet's membership desk (`/admin/membership`). */
    data object Membership : PortalPage()
    /** The affiliate programme's members (`/admin/affiliates`), `?view=` a state and `?q=` the words. */
    data class Affiliates(val view: String = "", val query: String? = null) : PortalPage()
    /** Fraud watch (`/admin/fraud`): the reviews waiting for a person, and reviews and referrals judged. */
    data object Fraud : PortalPage()
    /** Seller applications (`/admin/applications`), by where they stand (`?view=`) and the words typed (`?q=`). */
    data class Applications(val view: String = "submitted", val query: String? = null) : PortalPage()
    /** Every store (`/admin/vendors`), searched by `?q=`. */
    data class Stores(val query: String? = null) : PortalPage()
    /** Opening a store with its first login (`/admin/vendors/new`). */
    data object NewStore : PortalPage()
    /** One store's page (`/admin/vendors/:id`). */
    data class Store(val vendorId: Int) : PortalPage()
    /** Fulfilled by NetLet (`/admin/fulfilment`): a store announces stock; NetLet packs, counts in and runs its centres. */
    data object Fulfilment : PortalPage()
    /** Paid placements (`/admin/ads`): a store books a department's top or a home banner; NetLet reads the banners. */
    data object Ads : PortalPage()
    /** Sponsored products (`/admin/sponsored`): a store asks for the home page's first products and pays once NetLet approves. */
    data object Sponsored : PortalPage()
    /** The dispatch board (`/admin/dispatch`), and the check at the door (`/admin/dispatch/scan`) opened at once. */
    data class Dispatch(val scan: Boolean = false) : PortalPage()
    /** The owner's devices that may open NetLet Admin. */
    data object Devices : PortalPage()
    /** NetLet's team: who holds which role, and what each role opens. */
    data object Staff : PortalPage()
    /** The picture beside each subcategory on the Categories page. */
    data object SubcategoryPictures : PortalPage()
    /** The home page's banner pictures (`/admin/home-banner`). */
    data object FrontBanner : PortalPage()
    /** NetLet's occasions (`/admin/occasions`): its own, and the calendar's with what stands over each. */
    data object Occasions : PortalPage()
    /** One occasion's editor (`/admin/occasions/:id`), or a new one (`/admin/occasions/new`), `?from=` the calendar occasion it customises. */
    data class OccasionEditor(val id: Int? = null, val from: String? = null) : PortalPage()
    /** NetLet's how-to guides (`/admin/guides`), drafts and published. */
    data object Guides : PortalPage()
    /** One guide's editor (`/admin/guides/:id`), or a new one (`/admin/guides/new`). */
    data class GuideEditor(val id: Int? = null) : PortalPage()
    /** The delivery companies NetLet works with, their details and their drivers' logins. */
    data object Couriers : PortalPage()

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
                "/admin/products" -> Products(vendorId = query["vendor"]?.toIntOrNull(), query = query["q"]?.takeIf { it.isNotBlank() })
                "/admin/stock" -> Stock
                "/admin/products/new" -> NewProduct(vendorId = query["vendor"]?.toIntOrNull())
                "/admin/returns" -> Returns(query = query["q"]?.takeIf { it.isNotBlank() })
                "/admin/offers" -> Offers(inCarts = query["view"] == "carts")
                "/admin/payouts" -> Payouts
                "/admin/fulfilment" -> Fulfilment
                "/admin/ads" -> Ads
                "/admin/sponsored" -> Sponsored
                "/admin/devices" -> Devices
                "/admin/staff" -> Staff
                "/admin/subcategory-pictures" -> SubcategoryPictures
                "/admin/home-banner" -> FrontBanner
                "/admin/occasions" -> Occasions
                "/admin/guides" -> Guides
                "/admin/guides/new" -> GuideEditor()
                "/admin/couriers" -> Couriers
                "/admin/occasions/new" -> OccasionEditor(from = query["from"]?.takeIf { Regex("^[a-z0-9-]{1,40}$").matches(it) })
                "/admin/dispatch" -> Dispatch()
                "/admin/dispatch/scan" -> Dispatch(scan = true)
                "/admin/promotions" -> Promotions(query = query["q"]?.takeIf { it.isNotBlank() })
                "/admin/team" -> Team
                "/admin/payment-methods" -> PaymentMethods
                "/admin/store-documents" -> StoreDocuments
                "/admin/views" -> Views
                "/admin/bundles" -> Bundles
                "/admin/import" -> Import
                "/admin/warranty" -> Warranty(query = query["q"]?.takeIf { it.isNotBlank() })
                "/admin/claims" -> Claims
                "/admin/review" -> Review
                "/admin/commission" -> Commission
                "/admin/support" -> Support
                "/admin/finance" -> Finance
                "/admin/invoices" -> Invoices
                "/admin/audit" -> Audit(query["vendor"]?.toIntOrNull()?.takeIf { it > 0 })
                "/admin/features" -> Features
                "/admin/subscriptions" -> Subscriptions
                "/admin/people" -> People(query = query["q"]?.takeIf { it.isNotBlank() })
                "/admin/membership" -> Membership
                "/admin/affiliates" -> Affiliates(view = query["view"]?.takeIf { it in setOf("active", "suspended", "pending") }.orEmpty(), query = query["q"]?.takeIf { it.isNotBlank() })
                "/admin/fraud" -> Fraud
                "/admin/vendors" -> Stores(query = query["q"]?.takeIf { it.isNotBlank() })
                "/admin/vendors/new" -> NewStore
                "/admin/applications" -> Applications(
                    view = query["view"]?.takeIf { it in ApplicationDesk.views } ?: "submitted",
                    query = query["q"]?.takeIf { it.isNotBlank() },
                )
                else -> Regex("^/admin/products/(\\d{1,9})$").find(path)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }?.let { Editor(it) }
                    ?: Regex("^/admin/support/(\\d{1,9})$").find(path)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }?.let { SupportThread(it) }
                    ?: Regex("^/admin/vendors/(\\d{1,9})$").find(path)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }?.let { Store(it) }
                    ?: Regex("^/admin/occasions/(\\d{1,9})$").find(path)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }?.let { OccasionEditor(id = it) }
                    ?: Regex("^/admin/guides/(\\d{1,9})$").find(path)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }?.let { GuideEditor(id = it) }
            }
        }
    }
}

/**
 * A store as the stores list shows it (`inventory.vendors.list`): an
 * administrator chooses where a product goes from these, and the stores desk
 * reads each one's shelf, team, rate and what it still lacks.
 */
@Serializable
data class StoreListRow(
    val id: Int,
    val slug: String,
    val name: String,
    val nameAr: String? = null,
    val status: String = "approved",
    val commissionPercent: String = "",
    val logoUrl: String? = null,
    val contactEmail: String? = null,
    val contactPhone: String? = null,
    val governorate: String? = null,
    val addressLine: String? = null,
    val licenceNumber: String? = null,
    val payoutIban: String? = null,
    val productCount: Int = 0,
    val liveCount: Int = 0,
    val memberCount: Int = 0,
) {
    val missing: List<String> get() = StoreRules.missing(contactEmail, contactPhone, governorate, addressLine, licenceNumber, payoutIban)
}

@Serializable
data class StoreListPage(
    val rows: List<StoreListRow> = emptyList(),
    val total: Int = 0,
    val page: Int = 1,
    val pageSize: Int = 50,
    /** How many stores each status holds, before it is pressed. */
    val counts: Map<String, Int> = emptyMap(),
)

/** What Create answers: where the product was left. */
@Serializable
data class CreatedListing(val id: Int, val handle: String, val status: String)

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
    /**
     * The first few things in it the reader may see (`deskPreview`): a store
     * its own goods alone, what is still to pack first. Null from a server
     * before it, when the row is the reference and the figure alone.
     */
    val preview: List<Item>? = null,
    /** How many more items there are than [preview] names. */
    val moreItems: Int? = null,
    /** How many units the reader's items come to. */
    val units: Int? = null,
    /** The name it goes to. */
    val deliverTo: String? = null,
) {
    /** One thing in the order, as the order froze its name; today's first photo of the product, or none. */
    @Serializable
    data class Item(val title: String, val quantity: Int = 1, val photoUrl: String? = null)

    /**
     * What a desk row names of the order: each item with how many past one,
     * then how many more there are (`more`, said by the caller's words). A
     * seller's titles take their own direction, so each is isolated inside
     * the page's line, and a count reads left to right.
     */
    fun itemsLine(more: (Int) -> String, join: (List<String>) -> String): String? {
        val items = preview?.takeIf { it.isNotEmpty() } ?: return null
        val parts = items.map { item ->
            val title = "\u2068${item.title}\u2069"
            if (item.quantity > 1) "$title \u2066×${item.quantity}\u2069" else title
        }
        val rest = moreItems ?: 0
        return join(if (rest > 0) parts + more(rest) else parts)
    }

    /** How many items the row's picture does not show: the rest of the preview and those past it. */
    val morePictured: Int get() = maxOf(0, (preview?.size ?: 0) - 1) + (moreItems ?: 0)
}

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

/** A product on the seller's list (`inventory.products.list`): the status a shopper never sees, and its options' prices and stock. */
@Serializable
data class SellerProduct(
    val id: Int,
    val handle: String,
    val title: String,
    val titleAr: String? = null,
    val status: String,
    val reviewNote: String? = null,
    val variants: List<Variant> = emptyList(),
    val vendorId: Int? = null,
    val vendorName: String? = null,
    val categoryName: String? = null,
    val images: List<Image> = emptyList(),
    /** When it last changed: the review queue says it beside the store. */
    val updatedAt: String? = null,
) {
    @Serializable data class Variant(val id: Int, val price: Money, val stock: Int, val sku: String? = null, val title: String? = null)
    @Serializable data class Image(val url: String, val kind: String? = null)

    /** The first still photograph: a video is no thumbnail. */
    val cover: String? get() = images.firstOrNull { it.kind != "video" }?.url
    val cheapest: Money? get() = variants.minByOrNull { it.price.fils }?.price
    val stock: Int get() = variants.sumOf { it.stock }
    fun shownTitle(arabic: Boolean): String = if (arabic) titleAr?.takeIf { it.isNotBlank() } ?: title else title
}

@Serializable
data class SellerProductPage(val rows: List<SellerProduct>, val total: Int, val page: Int, val pageSize: Int)

/** What a bulk action did: how many changed, and each refused with why. */
@Serializable
data class BulkResult(val done: Int, val refused: List<Refusal> = emptyList()) {
    @Serializable data class Refusal(val id: Int, val reason: String)
}

/** A department as the portal files products under it (`inventory.categories`). */
@Serializable
data class PortalCategory(val id: Int, val slug: String, val name: String, val nameAr: String? = null)

/** Where a shelf stands (`stockState`): sold out, pre-order only, running low at or under its reorder point, or in stock. */
enum class ShelfState(val label: String) {
    HEALTHY("dashboard.stockHealthy"), LOW("dashboard.stockLow"), OUT("dashboard.stockOut"), PREORDER("dashboard.stockPreorder");

    /** As the server names it in a filter (`ATTENTION_STATES`). */
    val key: String get() = name.lowercase()

    companion object {
        /** The states the stock page's list holds, in the order its filter offers them. */
        val attention = listOf(OUT, PREORDER, LOW)

        fun of(stock: Int, reorderAt: Int?, preorderStock: Int): ShelfState = when {
            stock <= 0 -> if (preorderStock > 0) PREORDER else OUT
            reorderAt != null && stock <= reorderAt -> LOW
            else -> HEALTHY
        }
    }
}

/** The stock page's small rules, the TypeScript's own (`Shared/commerce/dashboard.ts`). */
object StockRules {
    /** The reorder point suggested covers this many days. */
    const val REORDER_COVER_DAYS = 14
    const val MAX_REORDER_POINT = 100_000

    /** How many days a shelf lasts at the last four weeks' pace; null with nothing on it or no sales. */
    fun daysOfCover(stock: Int, soldLast28: Int): Int? = if (stock > 0 && soldLast28 > 0) stock * 28 / soldLast28 else null

    /** Two weeks of sales at the last four weeks' pace; null with no sales. */
    fun reorderFor(soldLast28: Int): Int? {
        if (soldLast28 <= 0) return null
        val level = (soldLast28 * REORDER_COVER_DAYS + 27) / 28
        return level.coerceIn(1, MAX_REORDER_POINT)
    }
}

/** A shelf at or under its own reorder point (`inventory.lowStock`). */
@Serializable
data class LowStockRow(
    val variantId: Int,
    val variantTitle: String,
    val stock: Int,
    val lowStockAt: Int? = null,
    val productId: Int,
    val productTitle: String,
    val vendorName: String? = null,
    val waiting: Int = 0,
    val preorderStock: Int? = null,
    /** Units sold over the last four weeks, which gives the shelf its pace. */
    val soldLately: Int? = null,
    val photoUrl: String? = null,
) {
    val state: ShelfState get() = ShelfState.of(stock, lowStockAt, preorderStock ?: 0)
    val daysOfCover: Int? get() = StockRules.daysOfCover(stock, soldLately ?: 0)
    val suggestedReorderAt: Int? get() = StockRules.reorderFor(soldLately ?: 0)
    /** The product, and its option when it has one worth naming. */
    val name: String get() = if (variantTitle == "Default") productTitle else "$productTitle — $variantTitle"
}

@Serializable
data class LowStockPage(val rows: List<LowStockRow>, val total: Int, val page: Int, val pageSize: Int, val counts: AttentionCounts? = null)

/** How many of the list's shelves are in each state, over the words typed. */
@Serializable
data class AttentionCounts(val out: Int = 0, val preorder: Int = 0, val low: Int = 0) {
    val all: Int get() = out + preorder + low
    fun count(state: ShelfState): Int = when (state) { ShelfState.OUT -> out; ShelfState.PREORDER -> preorder; ShelfState.LOW -> low; else -> 0 }
}

/** The shelf's four states, counted (`inventory.stockHealth`). */
@Serializable
data class ShelfHealth(val healthy: Int = 0, val low: Int = 0, val out: Int = 0, val preorder: Int = 0) {
    fun count(state: ShelfState): Int = when (state) { ShelfState.HEALTHY -> healthy; ShelfState.LOW -> low; ShelfState.OUT -> out; ShelfState.PREORDER -> preorder }
}

/** A stock movement, as the trail records it (`inventory.stockHistory`). */
@Serializable
data class StockMove(
    val id: Int,
    val delta: Int,
    val resulting: Int,
    val reason: String,
    val createdAt: String,
    val variantTitle: String,
    val productId: Int,
    val productTitle: String,
    val actorEmail: String? = null,
    val actorName: String? = null,
    val photoUrl: String? = null,
) {
    companion object {
        fun reasonKey(reason: String): String? = when (reason) {
            "received", "sold", "returned", "damaged", "correction", "netletReceived", "netletHandedOver", "netletReturned" -> "reason.$reason"
            else -> null
        }
    }
}

@Serializable
data class ReorderSaved(val variantId: Int, val lowStockAt: Int? = null)

/** The badge a person awards ("verified") and the floors the two measured ones are earned by. */
data class BadgeRules(
    val awarded: List<String> = listOf("verified"),
    val highRatingFloor: Double = 4.5,
    val highRatingMinReviews: Int = 5,
    val fastShare: Double = 0.8,
    val fastHours: Int = 72,
    val fastWindowDays: Int = 90,
    val fastMinDeliveries: Int = 5,
)
