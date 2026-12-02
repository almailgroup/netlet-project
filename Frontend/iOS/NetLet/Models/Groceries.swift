import Foundation
import Observation

/// NetLet Groceries' shelf (`commerce.groceries`): the grocery products, the
/// newest first, and each one's aisle by its id — the grocery department's
/// subcategories, worked out on the server by `subcategoryFor`.
struct GroceryShelf: Decodable, Sendable {
    let products: [Product]
    let aisles: [String: String]
}

/// An aisle that holds something, and how many products it holds.
struct GroceryAisle: Hashable, Sendable {
    let slug: String
    let count: Int
}

/// Which grocery products a page of NetLet Groceries shows: those in the aisle
/// chosen, matching the words typed, in the shelf's order. Pure, so it is
/// tested on the recorded shelf.
enum GroceryAisles {
    /// The aisles that hold something, in the grocery department's own order,
    /// each with how many it holds.
    static func counted(_ shelf: GroceryShelf, order: [String]) -> [GroceryAisle] {
        var counts: [String: Int] = [:]
        for product in shelf.products {
            if let aisle = shelf.aisles[product.id] { counts[aisle, default: 0] += 1 }
        }
        return order.compactMap { slug in counts[slug].map { GroceryAisle(slug: slug, count: $0) } }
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
            // An aisle that has emptied since is no longer one to stand in.
            if let aisle, !shelf.aisles.values.contains(aisle) { self.aisle = nil }
        } catch {
            // What is drawn stays drawn when asking again fails (`LoadState`).
            if state.value == nil { state = .failed(APIError.from(error)) }
        }
    }
}
