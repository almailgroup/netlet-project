package com.netlet.marketplace.model

import com.netlet.marketplace.core.SearchRank
import kotlinx.serialization.Serializable

/**
 * NetLet Groceries' shelf (`commerce.groceries`): the grocery products, the
 * newest first, and each one's aisle by its id — the grocery department's
 * subcategories, worked out on the server by `subcategoryFor`.
 */
@Serializable
data class GroceryShelf(val products: List<Product> = emptyList(), val aisles: Map<String, String> = emptyMap())

/** An aisle that holds something, and how many products it holds. */
data class GroceryAisle(val slug: String, val count: Int)

/**
 * Which grocery products a page of NetLet Groceries shows: those in the aisle
 * chosen, matching the words typed, in the shelf's order — the iPhone's
 * `GroceryAisles`, tested on the same recorded shelf.
 */
object GroceryAisles {
    /** The aisles that hold something, in the grocery department's own order, each with how many it holds. */
    fun counted(shelf: GroceryShelf, order: List<String>): List<GroceryAisle> {
        val counts = shelf.products.mapNotNull { shelf.aisles[it.id] }.groupingBy { it }.eachCount()
        return order.mapNotNull { slug -> counts[slug]?.let { GroceryAisle(slug, it) } }
    }

    /** What a product is found by: its name, its store and its tags. */
    fun products(shelf: GroceryShelf, aisle: String?, term: String, search: SearchRank): List<Product> =
        shelf.products.filter { product ->
            (aisle == null || shelf.aisles[product.id] == aisle) &&
                search.textsMatch(listOf(product.title, product.vendor) + product.tags, term)
        }
}
