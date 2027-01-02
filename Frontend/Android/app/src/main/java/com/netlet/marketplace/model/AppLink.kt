package com.netlet.marketplace.model

import java.net.URLDecoder

/**
 * The page a link on the site names — a notice's, an answer's, a `netlet://`
 * link from outside — or null for one the app has no page for (the iPhone's
 * `Route.from(link:)`). Nothing opens a browser: a link the app cannot draw
 * goes nowhere.
 */
sealed class AppLink {
    /** A tab's own first screen — the web's `/`, `/account`, `/cart`, `/categories` and the Deals page. */
    data class Tab(val name: String) : AppLink()
    data class Product(val handle: String) : AppLink()
    /** A department, or the whole shop with none; one of its subcategories; narrowed to what is on offer, or newest first. */
    data class Department(val slug: String?, val sub: String? = null, val onOffer: Boolean = false, val newest: Boolean = false) : AppLink()
    /** A search, of one department where the link names it. */
    data class Search(val query: String, val department: String? = null) : AppLink()
    /** A season's or an occasion's page: the whole shop narrowed to it (`/category/all?occasion=`). */
    data class Occasion(val slug: String) : AppLink()
    data object Orders : AppLink()
    data class Order(val reference: String) : AppLink()
    data object Returns : AppLink()
    data object Checkout : AppLink()
    /** Saved items and wishlists, on the Wishlists tab for `?tab=wishlists` and `/account/wishlists`. */
    data class Saved(val wishlists: Boolean = false) : AppLink()
    data object Addresses : AppLink()
    data object Notices : AppLink()
    data object Profile : AppLink()
    data object Preferences : AppLink()
    data object History : AppLink()
    data object Wallet : AppLink()
    data object Payments : AppLink()
    data object Frequent : AppLink()
    data object PriceRequests : AppLink()
    data object Subscriptions : AppLink()
    data object AutoPurchase : AppLink()
    data object Affiliate : AppLink()
    data object Help : AppLink()

    /** The help centre (`/help`): what happened answered from the order, finding an order, the answers. */
    data object HelpCentre : AppLink()
    data object Guides : AppLink()
    data class Guide(val slug: String) : AppLink()
    data class Invoice(val number: String) : AppLink()
    data class VerifyInvoice(val number: String, val code: String) : AppLink()
    /** A page of the seller and admin portal, by its web address (`/admin/...`). */
    data class Portal(val path: String) : AppLink()
    /** The terms, the privacy policy or the seller agreement: `terms`, `privacy` or `sellers`. */
    data class Legal(val document: String) : AppLink()
    /** What happens to a return (`/returns`), apart from the account's own returns. */
    data object ReturnsPolicy : AppLink()
    /** Opening a store: the seller application. */
    data object Sell : AppLink()
    /** Every store with something on sale (`/stores`). */
    data object Stores : AppLink()
    /** One store's page (`/stores/<slug>`). */
    data class Store(val slug: String) : AppLink()
    /** Every brand on the shelf (`/brands`). */
    data object Brands : AppLink()
    /** Products side by side (`/compare?ids=12,40`); none named is this phone's own comparison. */
    data class Compare(val ids: List<String>) : AppLink()
    /** Everything of one brand (`/category/all?brand=<name>`, the web's brand tile). */
    data class Brand(val name: String) : AppLink()
    /** The refurbished section, or one department of it (`/refurbished`, `/refurbished/<department>`). */
    data class Refurbished(val department: String? = null) : AppLink()
    /** Finding somebody's wishlist by their number or name (`/gifts`). */
    data object Gifts : AppLink()
    /** One published list, opened by its link (`/gifts/<token>`). */
    data class Gift(val token: String) : AppLink()

    companion object {
        /**
         * Reads a link however it is written — `/account/orders?order=…`,
         * `netlet:///account/orders?order=…`, `https://netlet.net/…`.
         * [hidden] says which departments the shop does not show (Grocery,
         * waiting for NetLet Groceries), whose address is the whole shop.
         */
        fun parse(link: String, hidden: (String) -> Boolean = { false }): AppLink? {
            val raw = link.trim()
            if (raw.isEmpty()) return null
            val afterScheme = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://[^/?#]*").find(raw)?.let { raw.substring(it.range.last + 1) } ?: raw
            val withoutFragment = afterScheme.substringBefore('#')
            val path = withoutFragment.substringBefore('?').ifEmpty { "/" }
            val rawQuery = withoutFragment.substringAfter('?', "")
            if (!path.startsWith("/")) return null
            val segments = path.split('/').filter { it.isNotEmpty() }.map { decode(it) }
            val query = rawQuery.split('&').filter { it.isNotEmpty() }.associate { pair ->
                word(pair.substringBefore('=')) to word(pair.substringAfter('=', ""))
            }
            val first = segments.firstOrNull()
            val count = segments.size
            return when {
                first == null -> Tab("home")
                first == "cart" && count == 1 -> Tab("cart")
                first == "categories" && count == 1 -> Tab("categories")
                first == "products" && count == 2 -> Product(segments[1])
                first == "category" && count == 2 -> {
                    val slug = segments[1].takeUnless { it == "all" || hidden(it) }
                    val words = query["q"].orEmpty()
                    when {
                        words.isNotEmpty() -> Search(words, slug)
                        slug == null && query["offer"] == "1" && query["occasion"] == null -> Tab("deals")
                        slug != null -> Department(slug, query["sub"]?.ifEmpty { null }, onOffer = query["offer"] == "1", newest = query["sort"] == "newest")
                        !query["occasion"].isNullOrEmpty() -> Occasion(query.getValue("occasion"))
                        names(query["brand"]).isNotEmpty() -> Brand(names(query["brand"]).first())
                        else -> Department(null, newest = query["sort"] == "newest")
                    }
                }
                first == "search" -> Search(query["q"].orEmpty())
                first == "saved" -> Saved(wishlists = query["tab"] == "wishlists")
                first == "checkout" -> Checkout
                first == "help" -> HelpCentre
                first == "returns" -> ReturnsPolicy
                first == "terms" -> Legal("terms")
                first == "privacy" -> Legal("privacy")
                first == "seller-agreement" -> Legal("sellers")
                first == "sell" -> Sell
                first == "stores" && count == 1 -> Stores
                first == "stores" && count == 2 -> Store(segments[1])
                first == "brands" && count == 1 -> Brands
                first == "compare" && count == 1 -> Compare(CompareRules.fromLink(query["ids"]))
                first == "refurbished" && count == 1 -> Refurbished()
                first == "refurbished" && count == 2 -> Refurbished(segments[1].takeUnless { hidden(it) || it == "all" })
                first == "gifts" && count == 1 -> Gifts
                first == "gifts" && count == 2 -> Gift(segments[1])
                first == "guides" && count == 1 -> Guides
                first == "guides" && count == 2 -> Guide(segments[1])
                first == "invoices" && count == 3 && segments[1] == "verify" -> VerifyInvoice(segments[2], query["code"].orEmpty())
                first == "invoices" && count == 2 -> Invoice(segments[1])
                first == "admin" -> Portal(path.trimEnd('/').ifEmpty { "/admin" } + (rawQuery.takeIf { it.isNotEmpty() }?.let { "?$it" } ?: ""))
                first == "account" && count == 1 -> Tab("profile")
                first == "account" -> account(segments[1], query)
                else -> null
            }
        }

        private fun account(section: String, query: Map<String, String>): AppLink? = when (section) {
            "orders" -> query["order"]?.takeIf { it.isNotEmpty() }?.let(::Order)
                ?: if (query["view"] == "returns") Returns else Orders
            "returns" -> Returns
            "frequent" -> Frequent
            // Account security went into "Your profile"; a notice sent before still links to its old address.
            "details", "security" -> Profile
            "addresses" -> Addresses
            "preferences" -> Preferences
            "history" -> History
            "notifications" -> Notices
            "wishlists" -> Saved(wishlists = true)
            "offers" -> PriceRequests
            "help" -> Help
            // NetLet points are the Wallet; a notice sent before still links to the old address.
            "wallet", "rewards" -> Wallet
            "payments" -> Payments
            "affiliate" -> Affiliate
            "subscriptions" -> Subscriptions
            "auto-purchase" -> AutoPurchase
            "selling" -> Portal("/admin")
            else -> null
        }

        /**
         * The names one filter's parameter holds, a comma between them — so a
         * comma inside a name is written `%2C` and a percent sign `%25`
         * (`split` in `browse.ts`): "Acme, Inc." is one brand and not two.
         */
        fun names(parameter: String?): List<String> = parameter.orEmpty().split(',')
            .map { it.replace("%2C", ",", ignoreCase = true).replace("%25", "%").trim() }
            .filter { it.isNotEmpty() }

        /** A word of the query: the website writes a space there as "+", and a plus sign as `%2B`. */
        private fun word(text: String): String = runCatching { URLDecoder.decode(text, "UTF-8") }.getOrDefault(text)

        /** A part of the path, where a plus is itself. */
        private fun decode(text: String): String = runCatching { URLDecoder.decode(text.replace("+", "%2B"), "UTF-8") }.getOrDefault(text)
    }
}
