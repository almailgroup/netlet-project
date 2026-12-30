package com.netlet.marketplace.model

import com.netlet.marketplace.core.SearchRank
import com.netlet.marketplace.core.Subcategory
import kotlinx.serialization.Serializable

/**
 * NetLet Groceries' shelf (`commerce.groceries`): the grocery products, the
 * newest first, and each one's aisle by its id — the grocery department's
 * subcategories, worked out on the server by `subcategoryFor`.
 */
@Serializable
data class GroceryShelf(val products: List<Product> = emptyList(), val aisles: Map<String, String> = emptyMap())

/** One of the grocery department's own categories, and how many products it holds. */
data class GroceryAisle(val slug: String, val count: Int)

/**
 * Which grocery products a page of NetLet Groceries shows: those in the aisle
 * chosen, matching the words typed, in the shelf's order — the iPhone's
 * `GroceryAisles`, tested on the same recorded shelf.
 */
object GroceryAisles {
    /**
     * Every category, in the grocery department's own order, each with how
     * many products it holds. One that holds nothing is there too: they are
     * what NetLet Groceries is made of, as the shop's departments are.
     */
    fun counted(shelf: GroceryShelf, order: List<String>): List<GroceryAisle> {
        val counts = shelf.products.mapNotNull { shelf.aisles[it.id] }.groupingBy { it }.eachCount()
        return order.map { slug -> GroceryAisle(slug, counts[slug] ?: 0) }
    }

    /** The categories the Categories tab's own search finds, by their names and the words their products are called by. */
    fun matching(subs: List<Subcategory>, term: String, search: SearchRank): List<Subcategory> =
        subs.filter { search.textsMatch(listOf(it.name, it.nameAr) + it.words, term) }

    /** What a product is found by: its name, its store and its tags. */
    fun products(shelf: GroceryShelf, aisle: String?, term: String, search: SearchRank): List<Product> =
        shelf.products.filter { product ->
            (aisle == null || shelf.aisles[product.id] == aisle) &&
                search.textsMatch(listOf(product.title, product.vendor) + product.tags, term)
        }
}
