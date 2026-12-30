import Foundation
import Observation

/// NetLet Groceries' shelf (`commerce.groceries`): the grocery products, the
/// newest first, and each one's aisle by its id — the grocery department's
/// subcategories, worked out on the server by `subcategoryFor`.
struct GroceryShelf: Decodable, Sendable {
    let products: [Product]
    let aisles: [String: String]
}

/// One of the grocery department's own categories, and how many products it holds.
struct GroceryAisle: Hashable, Sendable {
    let slug: String
    let count: Int
}

/// Which grocery products a page of NetLet Groceries shows: those in the aisle
/// chosen, matching the words typed, in the shelf's order. Pure, so it is
/// tested on the recorded shelf.
enum GroceryAisles {
    /// Every category, in the grocery department's own order, each with how
    /// many products it holds. One that holds nothing is there too: they are
    /// what NetLet Groceries is made of, as the shop's departments are.
    static func counted(_ shelf: GroceryShelf, order: [String]) -> [GroceryAisle] {
        var counts: [String: Int] = [:]
        for product in shelf.products {
            if let aisle = shelf.aisles[product.id] { counts[aisle, default: 0] += 1 }
        }
        return order.map { slug in GroceryAisle(slug: slug, count: counts[slug] ?? 0) }
    }

    /// The categories the Categories tab's own search finds, by their names
    /// and the words their products are called by; all of them with no words.
    static func matching(_ subs: [Department.Subcategory], term: String) -> [Department.Subcategory] {
        subs.filter { sub in
            let names: [String?] = [sub.name, sub.nameAr]
            return SearchRank.textsMatch(names + (sub.words ?? []).map { Optional($0) }, term)
        }
    }

    /// What a product is found by: its name, its store and its tags.
    static func products(_ shelf: GroceryShelf, aisle: String?, term: String) -> [Product] {
        shelf.products.filter { product in
            let texts: [String?] = [product.title, product.vendor] + product.tags.map { Optional($0) }
            return (aisle == nil || shelf.aisles[product.id] == aisle) && SearchRank.textsMatch(texts, term)
        }
    }
}

/// NetLet Groceries, on the owner's word ("add a grocery icon to the bottom
/// left of the app in the homepage; when you tap on it, it would switch to
/// NetLet Groceries, and will only show the grocery products"). The home tab
/// shows it while `AppModel.inGroceries` holds; the shelf is asked for the
/// first time it opens, and again in another language or when pulled.
@Observable @MainActor
final class GroceriesModel {
    private(set) var state: LoadState<GroceryShelf> = .idle
    /// The aisle chosen, nil for every aisle.
    var aisle: String?
    /// The words typed into the page's own search.
    var term = ""

    private let api: APICalling
    private var readIn: Language?

    init(api: APICalling) {
        self.api = api
    }

    func load(language: Language, force: Bool = false) async {
        if !force, readIn == language, state.value != nil { return }
        if state.value == nil || readIn != language { state = .loading }
        do {
            let shelf = try await api.call(API.groceries, .init(locale: language.rawValue))
            readIn = language
            state = .loaded(shelf)
        } catch {
            // What is drawn stays drawn when asking again fails (`LoadState`).
            if state.value == nil { state = .failed(APIError.from(error)) }
        }
    }
}
