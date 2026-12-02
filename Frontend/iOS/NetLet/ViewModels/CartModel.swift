import Foundation
import Observation

/// The bag, for the whole app: the badge on its tab, the count on a product
/// page and the cart screen all read this one copy.
///
/// The bag lives on the server; all this device keeps is its id, the way the
/// web keeps it in the browser. The id is a random token rather than a number
/// because it is the only thing separating one shopper's bag from another's.
///
/// **A press changes the bag at once; the server's answer settles it** — the
/// web's `CartContext`. Every change joins one queue and is sent in order, one
/// at a time, so two fast presses on plus cannot land the wrong way round; the
/// bag drawn is the server's last answer with every press still waiting
/// applied over it (`BagOps`). Presses on one line's stepper that have not
/// gone yet are folded into one. A refusal drops that press, is felt as two
/// taps on a stepper, and reads the bag again, since a dropped connection may
/// have half-happened; the caller is still told it failed.
///
/// **What the shopper left out of this checkout is kept here too** (`CartChoice`,
/// on the owner's word): the lines not ticked, stored with the bag's id on
/// this phone and sent with every read and write of the bag, so each answer's
/// totals, delivery and cash rule are already of the chosen lines. A circle
/// pressed is drawn at once and the bag read again with it; Buy now chooses
/// its own line alone, and an order placed forgets the list.
@Observable
@MainActor
final class CartModel {
    /// One change to the bag, as it waits in the queue.
    private enum Change {
        case add(variantId: String, quantity: Int, ghost: CartItem?)
        case lines([API.CartLine])
        case set(lineId: String, quantity: Int)
        case remove(lineId: String)
        case destination(lineId: String, addressId: Int?)
        case speed(lineId: String, fast: Bool)
        /// One store's delivery at once (0085): the trip, the door, the day.
        case store(vendorId: Int, change: API.StoreDeliveryChange)
        /// A product's own discount code on a line (0074), or nil to take it off.
        case code(lineId: String, code: String?)
        /// The lines chosen for checkout changed: the bag is read again with them.
        case choose
        case refresh

        /// What the press draws before the server answers. A line with extras
        /// or a set is priced by the server, so it moves the count and appears
        /// with the answer; where it goes and how fast are the server's to price.
        var guesses: [BagOp] {
            switch self {
            case let .add(variantId, quantity, ghost):
                return [.add(variantId: variantId, quantity: quantity, ghost: ghost)]
            case let .lines(lines):
                return lines.map { BagOp.add(variantId: $0.variantId, quantity: $0.quantity, ghost: nil) }
            case let .set(lineId, quantity):
                return [.set(lineId: lineId, quantity: quantity)]
            case let .remove(lineId):
                return [.remove(lineId: lineId)]
            case .destination, .speed, .store, .code, .choose, .refresh:
                return []
            }
        }

        /// The line a stepper press changes, so the next press on it can fold in.
        var stepped: String? {
            switch self {
            case let .set(lineId, _), let .remove(lineId):
                return lineId
            default:
                return nil
            }
        }

        /// The line whose delivery is being moved, which waits for its answer.
        var routed: String? {
            switch self {
            case let .destination(lineId, _), let .speed(lineId, _):
                return lineId
            default:
                return nil
            }
        }
    }

    private struct Entry {
        let id: Int
        var change: Change
        var sent = false
    }

    /// The bag as the server last answered.
    private var confirmed: Cart?
    /// The bag's lines left out of this checkout, as sent with every call.
    private(set) var skip: [String] = []
    /// Why the last line code did not fit, handed back by `setLineCode`.
    private var codeRefusal: String?
    /// Why the last store delivery change was refused, handed back by `setStoreDelivery`.
    private var storeRefusal: String?
    /// Presses drawn and not yet answered, oldest first.
    private var waiting: [Entry] = []
    @ObservationIgnored private var waiters: [Int: [CheckedContinuation<Bool, Never>]] = [:]
    @ObservationIgnored private var nextEntry = 0
    @ObservationIgnored private var pumping = false
    /// How many answers the queue has kept, so a slower read of the stored bag
    /// never overwrites a newer one.
    @ObservationIgnored private var answers = 0
    private var restoring = false
    /// The stored bag could not be read and nothing of it is drawn: not
    /// empty, so the cart screen says it could not be loaded and offers to
    /// try again — the web's `unread`. The bag's id is kept; only the server
    /// saying it has no such bag forgets it.
    private(set) var unread = false
    private(set) var lastError: APIError?

    private let service: CartServicing
    private let defaults: UserDefaults
    static let storageKey = "netlet.cartId"
    /// What is left out of a bag's checkout, with the bag it is about.
    static let skipKey = "netlet.cartSkip"

    init(service: CartServicing, defaults: UserDefaults = .standard) {
        self.service = service
        self.defaults = defaults
        skip = Self.storedSkip(defaults, for: defaults.string(forKey: Self.storageKey))
    }

    /// The bag drawn: the server's last answer with every press still waiting
    /// applied over it, and the circles as pressed.
    var cart: Cart? {
        let drawn = waiting.reduce(confirmed) { bag, entry in entry.change.guesses.reduce(bag) { BagOps.apply($0, $1) } }
        return waiting.isEmpty && skip.isEmpty ? drawn : BagOps.withChoice(drawn, skip)
    }

    /// The bag's total as the server last answered it, word for word — what
    /// checkout sends back with the order (`expectTotal`), so one whose total
    /// has moved since is refused for the shopper to see the new one. Never
    /// the bag drawn (`cart`): with lines left out of checkout its total is
    /// worked out again from the lines, which agrees with the server's and is
    /// still not the server's.
    var quotedTotal: String? { confirmed?.total.amount }

    /// Whether a press is still on its way: the delivery and the total are the
    /// server's last until it answers, and checkout waits for it.
    var syncing: Bool {
        waiting.contains { entry in
            if case .choose = entry.change { return true }
            return !entry.change.guesses.isEmpty
        }
    }

    /// True while the stored bag is first read or the first item is on its way
    /// with nothing to draw yet, so the cart screen never says "empty" before
    /// it knows — the web's `settling`.
    var settling: Bool { restoring || (syncing && (cart?.isEmpty ?? true)) }

    /// The line whose delivery is being moved, so only its own choices wait.
    var busyLine: String? { waiting.lazy.compactMap { $0.change.routed }.first }

    var cartId: String? { confirmed?.id ?? defaults.string(forKey: Self.storageKey) }

    /// The number on the tab's badge. Zero draws no badge, the web's rule: a
    /// badge reading "0" is an alert that never stops firing.
    var itemCount: Int { cart?.itemCount ?? 0 }

    func quantity(of variantId: String) -> Int {
        cart?.plainLine(for: variantId)?.quantity ?? 0
    }

    /// Reads the bag this device kept. One the server no longer has is forgotten.
    func restore() async {
        guard let id = defaults.string(forKey: Self.storageKey) else { return }
        restoring = true
        defer { restoring = false }
        let before = answers
        do {
            let found = try await service.get(id, skip: skip)
            unread = false
            // A press answered meanwhile is newer than this read.
            guard answers == before, waiting.isEmpty else { return }
            if let found { confirmed = found } else { forget() }
        } catch {
            lastError = APIError.from(error)
            if confirmed == nil { unread = true }
        }
    }

    /// Adds to the plain line for a variant, making the bag first if there is
    /// none. Handed the product, the line is drawn at once from it; without, the
    /// count moves and the line comes with the answer. True once the server has it.
    @discardableResult
    func add(variantId: String, quantity: Int = 1, product: Product? = nil) async -> Bool {
        lastError = nil
        let ghost = product.flatMap { BagOps.ghostLine($0, variantId: variantId, quantity: quantity) }
        return await enqueue(.add(variantId: variantId, quantity: quantity, ghost: ghost))
    }

    /// Adds lines that carry extras or belong to a set — one call, so a set
    /// goes in whole or not at all.
    @discardableResult
    func add(lines: [API.CartLine]) async -> Bool {
        lastError = nil
        return await enqueue(.lines(lines))
    }

    /// Sets a line's quantity; zero takes it out. Drawn at once; false once the
    /// server refused it, which the caller says in words — the line has gone
    /// back to the server's answer, and a press that silently undoes itself
    /// reads as one that did not take.
    @discardableResult
    func setQuantity(lineId: String, to quantity: Int) async -> Bool {
        await enqueue(quantity <= 0 ? .remove(lineId: lineId) : .set(lineId: lineId, quantity: quantity))
    }

    /// Sends one line to a saved address, or back where the order goes —
    /// the web's `ItemDestinations`. Each seller's delivery is then priced
    /// per door.
    @discardableResult
    func setDestination(lineId: String, addressId: Int?) async -> Bool {
        guard cartId != nil else { return false }
        return await enqueue(.destination(lineId: lineId, addressId: addressId))
    }

    /// Fast or regular for one line (3.2.5) — the web's `SpeedChoice`. Fast
    /// from one store to one door is its own parcel with its own fee, which
    /// the summary then shows as its own row.
    @discardableResult
    func setDeliveryChoice(lineId: String, fast: Bool) async -> Bool {
        guard cartId != nil else { return false }
        return await enqueue(.speed(lineId: lineId, fast: fast))
    }

    /// One store's delivery at once (migration 0085) — Standard or Express for
    /// every one of its lines, one door for all of them, a day and a time of
    /// day — the web's `setStoreDelivery`. Nil when it took; otherwise why not,
    /// as a message key the sheet says.
    func setStoreDelivery(vendorId: Int, _ change: API.StoreDeliveryChange) async -> String? {
        guard cartId != nil else { return "delivery.noStore" }
        storeRefusal = nil
        let took = await enqueue(.store(vendorId: vendorId, change: change))
        defer { storeRefusal = nil }
        if took { return nil }
        return storeRefusal ?? "cart.updateFailed"
    }

    /// Puts a store's or a product's discount code on one line (migration
    /// 0074), or takes it off with nil — the web's `setLineCode`. Nil when it
    /// went on; otherwise why not, as a message key, the line keeping its
    /// earlier code.
    func setLineCode(lineId: String, code: String?) async -> String? {
        guard cartId != nil else { return "voucher.noLine" }
        codeRefusal = nil
        let took = await enqueue(.code(lineId: lineId, code: code))
        defer { codeRefusal = nil }
        if !took { return "cart.updateFailed" }
        return codeRefusal
    }

    /// Reads the bag again — after an order, which empties it on the server.
    /// In the queue, so a read cannot overtake a change still on its way.
    func refresh() async {
        guard cartId != nil else { return }
        _ = await enqueue(.refresh)
    }

    /// Takes on the bag the account already has, from another device or an
    /// earlier visit, when the server answers with one that is not this device's.
    ///
    /// `merged` is a guest's bag that joined it at sign-in (`cartMerge.ts`, on
    /// the owner's word): the guest's lines keep their choice, and a checkout
    /// in progress is not added to (`CartChoice.afterMerge`).
    func adopt(cartId: String?, merged: MergedCart? = nil, atCheckout: Bool = false) async {
        guard let cartId else { return }
        if let merged, merged.cartId == cartId {
            Self.store(CartChoice.afterMerge(lines: merged.lines, all: merged.all, guestSkip: skip, atCheckout: atCheckout), for: cartId, in: defaults)
        }
        guard cartId != self.cartId else { return }
        defaults.set(cartId, forKey: Self.storageKey)
        skip = Self.storedSkip(defaults, for: cartId)
        // The bag drawn was another: a read that fails leaves it unread, not drawn.
        confirmed = nil
        await restore()
    }

    /// Leaves the device at sign-out, the web's rule: the next person to use it
    /// saw the last shopper's bag. The account keeps it for the next sign-in.
    func forget() {
        confirmed = nil
        unread = false
        skip = []
        defaults.removeObject(forKey: Self.storageKey)
        defaults.removeObject(forKey: Self.skipKey)
    }

    func clearError() { lastError = nil }

    // MARK: The choice

    /// Choose these lines for checkout, or leave them out; a set moves whole.
    func choose(_ lineIds: [String], chosen: Bool) {
        let real = lineIds.compactMap { BagOps.realLineId(confirmed, $0) }
        setSkip(CartChoice.choose(CartChoice.lines(confirmed?.items ?? []), skip, real, chosen: chosen))
        Task { _ = await enqueue(.choose) }
    }

    /// Only these lines chosen — and the plain line of `variantId`, which a Buy
    /// now press may be about to add to — everything else left out.
    func chooseOnly(_ lineIds: [String], variantId: String? = nil) {
        let plain = variantId.flatMap { confirmed?.plainLine(for: $0)?.lineId }.map { [$0] } ?? []
        let real = lineIds.compactMap { BagOps.realLineId(confirmed, $0) } + plain
        setSkip(CartChoice.only(CartChoice.lines(confirmed?.items ?? []), real))
        Task { _ = await enqueue(.choose) }
    }

    /// Everything in the bag chosen again — after an order, and as the Cart
    /// tab opens, which draws no circles (on the owner's word), so only Buy now
    /// ever leaves a line out, and only for the checkout it opens. The bag is
    /// read again so its totals are all of it.
    func forgetChoice() {
        guard !skip.isEmpty else { return }
        setSkip([])
        Task { _ = await enqueue(.choose) }
    }

    private func setSkip(_ value: [String]) {
        skip = Array(value.prefix(CartChoice.maxSkipped))
        Self.store(skip, for: cartId, in: defaults)
    }

    private static func storedSkip(_ defaults: UserDefaults, for cartId: String?) -> [String] {
        guard let cartId,
              let stored = defaults.dictionary(forKey: skipKey),
              stored["cartId"] as? String == cartId,
              let skip = stored["skip"] as? [String] else { return [] }
        return Array(skip.prefix(CartChoice.maxSkipped))
    }

    private static func store(_ skip: [String], for cartId: String?, in defaults: UserDefaults) {
        if let cartId, !skip.isEmpty {
            defaults.set(["cartId": cartId, "skip": skip], forKey: skipKey)
        } else {
            defaults.removeObject(forKey: skipKey)
        }
    }

    // MARK: The queue

    /// Puts a change in the queue — folded into the last one when both are
    /// presses on one line's stepper and the last has not gone — and answers
    /// whether the server took it.
    private func enqueue(_ change: Change) async -> Bool {
        await withCheckedContinuation { (waiter: CheckedContinuation<Bool, Never>) in
            if let last = waiting.indices.last, !waiting[last].sent, case .choose = waiting[last].change, case .choose = change {
                // Circles pressed before the bag was read again are one read.
                waiters[waiting[last].id, default: []].append(waiter)
            } else if let last = waiting.indices.last, !waiting[last].sent,
               let line = waiting[last].change.stepped, line == change.stepped {
                waiting[last].change = change
                waiters[waiting[last].id, default: []].append(waiter)
            } else {
                nextEntry += 1
                waiting.append(Entry(id: nextEntry, change: change))
                waiters[nextEntry] = [waiter]
            }
            Task { @MainActor in await self.pump() }
        }
    }

    /// Sends what is waiting, one change at a time, in the order pressed.
    private func pump() async {
        guard !pumping else { return }
        pumping = true
        var refused = false
        while let entry = waiting.first {
            waiting[0].sent = true
            let took: Bool
            do {
                took = try await send(entry.change)
            } catch {
                let failure = APIError.from(error)
                if failure != .cancelled { lastError = failure }
                took = false
            }
            if !took {
                refused = true
                // The press was felt; that it did not take is felt too.
                if entry.change.stepped != nil || entry.change.routed != nil { Haptics.refused() }
            }
            waiting.removeFirst()
            for waiter in waiters.removeValue(forKey: entry.id) ?? [] { waiter.resume(returning: took) }
        }
        pumping = false
        // A refusal may have been half done — a dropped connection after the
        // server wrote — so the bag is read again rather than assumed.
        if refused, let id = cartId, let fresh = try? await service.get(id, skip: skip), waiting.isEmpty {
            keep(fresh)
        }
    }

    /// Sends one change and keeps the bag the server answers with; false when
    /// the server could not take it.
    private func send(_ change: Change) async throws -> Bool {
        switch change {
        case let .add(variantId, quantity, _):
            if let id = cartId {
                if let updated = try await service.add(id, variantId: variantId, quantity: quantity, skip: skip) {
                    keep(updated)
                    return true
                }
                // The server no longer has that bag; a new one takes its place.
                forget()
            }
            keep(try await service.create(variantId: variantId, quantity: quantity))
            return true
        case let .lines(lines):
            if let id = cartId, let updated = try await service.addLines(id, lines: lines, skip: skip) {
                keep(updated)
                return true
            }
            if cartId != nil { forget() }
            guard let made = try await service.addLines(nil, lines: lines, skip: []) else { return false }
            keep(made)
            return true
        case let .set(lineId, quantity):
            // A press on a drawn-ahead line goes to the real one; none means the add it followed failed.
            guard let id = cartId, let line = BagOps.realLineId(confirmed, lineId) else { return true }
            if let updated = try await service.setQuantity(id, lineId: line, quantity: quantity, skip: skip) { keep(updated) } else { forget() }
            return true
        case let .remove(lineId):
            guard let id = cartId, let line = BagOps.realLineId(confirmed, lineId) else { return true }
            if let updated = try await service.setQuantity(id, lineId: line, quantity: 0, skip: skip) { keep(updated) } else { forget() }
            return true
        case let .destination(lineId, addressId):
            guard let id = cartId, let line = BagOps.realLineId(confirmed, lineId) else { return false }
            if let found = try await service.setDestination(id, lineId: line, addressId: addressId, skip: skip) { keep(found) }
            return true
        case let .speed(lineId, fast):
            guard let id = cartId, let line = BagOps.realLineId(confirmed, lineId) else { return false }
            if let found = try await service.setDeliveryChoice(id, lineId: line, choice: fast ? "fast" : "regular", skip: skip) { keep(found) }
            return true
        case let .store(vendorId, change):
            guard let id = cartId else { return false }
            do {
                if let found = try await service.setStoreDelivery(id, vendorId: vendorId, change: change, skip: skip) { keep(found) }
            } catch {
                // The server's refusal is a message key the sheet says in words.
                if let message = APIError.from(error).serverMessage { storeRefusal = message }
                throw error
            }
            return true
        case let .code(lineId, code):
            guard let id = cartId, let line = BagOps.realLineId(confirmed, lineId) else { return false }
            let answer = try await service.setLineCode(id, lineId: line, code: code, skip: skip)
            if answer.ok, let cart = answer.cart { keep(cart) }
            if !answer.ok { codeRefusal = answer.reason ?? "voucher.unknown" }
            return true
        case .choose:
            guard let id = cartId else { return true }
            if let found = try await service.get(id, skip: skip) { keep(found) }
            return true
        case .refresh:
            guard let id = cartId else { return true }
            if let found = try await service.get(id, skip: skip), !found.isEmpty { keep(found) } else { forget() }
            return true
        }
    }

    private func keep(_ cart: Cart) {
        // Another bag — a first add, an adopted one — has its own list, or none.
        if cart.id != confirmed?.id && cart.id != defaults.string(forKey: Self.storageKey) {
            skip = Self.storedSkip(defaults, for: cart.id)
        }
        confirmed = cart
        unread = false
        answers += 1
        defaults.set(cart.id, forKey: Self.storageKey)
        // A line that has left the bag leaves the list too.
        let pruned = CartChoice.prune(CartChoice.lines(cart.items), skip)
        if pruned != skip { setSkip(pruned) }
    }
}
