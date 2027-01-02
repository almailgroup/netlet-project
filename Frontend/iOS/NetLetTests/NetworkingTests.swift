import UIKit
import XCTest
@testable import NetLet

/// The wire format: tRPC over HTTP with superjson, as the server speaks it.
final class TRPCClientTests: XCTestCase {
    let configuration = APIConfiguration(baseURL: URL(string: "https://shop.example")!)

    func testAQuerySendsItsInputInTheAddressPercentEncoded() async throws {
        let transport = StubTransport { _ in (200, #"{"result":{"data":{"json":{"products":[],"total":0,"correctedTo":null}}}}"#) }
        let client = TRPCClient(configuration: configuration, transport: transport)
        _ = try await client.call(API.search, .init(q: "tea & cups", locale: "en"))
        let request = try XCTUnwrap(transport.sent.first)
        XCTAssertEqual(request.httpMethod, "GET")
        XCTAssertEqual(request.url?.path, "/api/trpc/search.products")
        let url = try XCTUnwrap(request.url)
        let query = try XCTUnwrap(URLComponents(url: url, resolvingAgainstBaseURL: false)?.percentEncodedQuery)
        XCTAssertTrue(query.hasPrefix("input="))
        XCTAssertFalse(query.dropFirst(6).contains("&"), "an & inside the JSON must not read as a separator")
        let json = try XCTUnwrap(query.dropFirst(6).removingPercentEncoding)
        XCTAssertEqual(json, #"{"json":{"locale":"en","q":"tea & cups"}}"#)
    }

    func testAMutationPostsItsInputWrapped() async throws {
        let transport = StubTransport { _ in (200, #"{"result":{"data":{"json":{"sent":true}}}}"#) }
        let client = TRPCClient(configuration: configuration, transport: transport)
        try await AccountService(client: client).resendCode(email: "noura@shop.test")
        let request = try XCTUnwrap(transport.sent.first)
        XCTAssertEqual(request.httpMethod, "POST")
        XCTAssertEqual(request.value(forHTTPHeaderField: "Content-Type"), "application/json")
        XCTAssertEqual(String(decoding: request.httpBody ?? Data(), as: UTF8.self), #"{"json":{"email":"noura@shop.test"}}"#)
    }

    func testAMutationWithNoInputStillSendsAnObject() async throws {
        let transport = StubTransport { _ in (200, #"{"result":{"data":{"json":{"success":true}}}}"#) }
        try await AccountService(client: TRPCClient(configuration: configuration, transport: transport)).signOut()
        XCTAssertEqual(String(decoding: transport.sent.first?.httpBody ?? Data(), as: UTF8.self), #"{"json":null}"#)
    }

    func testARefusalCarriesTheServersMessageKey() async throws {
        let transport = StubTransport { _ in
            (401, #"{"error":{"json":{"message":"auth.invalidCredentials","code":-32001,"data":{"code":"UNAUTHORIZED","httpStatus":401,"path":"auth.login"}}}}"#)
        }
        let client = TRPCClient(configuration: configuration, transport: transport)
        do {
            _ = try await AccountService(client: client).signIn(email: "a@b.co", password: "x")
            XCTFail("a refusal must throw")
        } catch let error as APIError {
            XCTAssertEqual(error, .server(code: "UNAUTHORIZED", message: "auth.invalidCredentials", status: 401))
            XCTAssertEqual(error.messageKey(knownKey: Phrasebook.shared.has), "auth.invalidCredentials")
        }
    }

    /// An account with two-step sign-in on is answered with a ticket, not a
    /// session: the app reads it as the second step, never as "sign in again".
    func testTheSecondStepsAskCarriesItsTicket() async throws {
        let transport = StubTransport { request in
            if request.url?.path.hasSuffix("auth.twoStepVerify") == true {
                return (200, #"{"result":{"data":{"json":{"id":2,"email":"noura@shop.test","name":"Noura Al-Sabah","role":"user","createdAt":null,"portal":null,"usedBackupCode":true}}}}"#)
            }
            return (401, #"{"error":{"json":{"message":"auth.twoStepNeeded","code":-32001,"data":{"code":"UNAUTHORIZED","httpStatus":401,"path":"auth.login","twoStepTicket":"t.ticket-from-the-server"}}}}"#)
        }
        let service = AccountService(client: TRPCClient(configuration: configuration, transport: transport))
        do {
            _ = try await service.signIn(email: "noura@shop.test", password: "right")
            XCTFail("the second step must throw")
        } catch let error as APIError {
            XCTAssertEqual(error, .twoStepNeeded(ticket: "t.ticket-from-the-server"))
            XCTAssertFalse(error.worthAnotherTry)
            XCTAssertEqual(error.messageKey(knownKey: Phrasebook.shared.has), "auth.twoStepNeeded")
        }
        let signedIn = try await service.twoStepVerify(ticket: "t.ticket-from-the-server", code: "123456")
        XCTAssertEqual(signedIn.user.id, 2)
        XCTAssertTrue(signedIn.usedBackupCode)
        let body = try XCTUnwrap(transport.sent.last?.httpBody.flatMap { String(data: $0, encoding: .utf8) })
        XCTAssertTrue(body.contains("t.ticket-from-the-server") && body.contains("123456"), body)

        // Without a ticket it is an ordinary refusal.
        let bare = StubTransport { _ in
            (401, #"{"error":{"json":{"message":"auth.twoStepNeeded","code":-32001,"data":{"code":"UNAUTHORIZED","httpStatus":401}}}}"#)
        }
        do {
            _ = try await AccountService(client: TRPCClient(configuration: configuration, transport: bare)).signIn(email: "a@b.co", password: "x")
            XCTFail("a refusal must throw")
        } catch let error as APIError {
            XCTAssertEqual(error, .server(code: "UNAUTHORIZED", message: "auth.twoStepNeeded", status: 401))
        }
    }

    /// A store's owner who has not set up two-step sign-in is a shopper to the
    /// server until they do; the app's portal says where to set it up.
    func testAnAccountWaitingOnTwoStepHasAPortalThatIsHeldBack() throws {
        let held = try JSONDecoder().decode(SellerIdentity.self, from: Data(#"{"kind":"customer","userId":5,"twoStepNeeded":"vendor"}"#.utf8))
        XCTAssertEqual(held.twoStepNeeded, "vendor")
        XCTAssertTrue(held.inPortal)
        XCTAssertTrue(held.heldBack)
        let shopper = try JSONDecoder().decode(SellerIdentity.self, from: Data(#"{"kind":"customer","userId":6}"#.utf8))
        XCTAssertFalse(shopper.inPortal)
        XCTAssertFalse(shopper.heldBack)
    }

    func testAMessageThatIsNotAKeyIsDescribedByItsCode() {
        let known = Phrasebook.shared.has
        XCTAssertEqual(APIError.server(code: "INTERNAL_SERVER_ERROR", message: "column x does not exist", status: 500).messageKey(knownKey: known), "error.serverProblem")
        XCTAssertEqual(APIError.server(code: "UNAUTHORIZED", message: "UNAUTHORIZED", status: 401).messageKey(knownKey: known), "ios.error.signIn")
        XCTAssertEqual(APIError.offline.messageKey(knownKey: known), "ios.error.offline")
        XCTAssertEqual(APIError.from(URLError(.notConnectedToInternet)), .offline)
        XCTAssertEqual(APIError.from(CancellationError()), .cancelled)
    }

    /// Another store's product opened from an old link was "could not load"
    /// over a Try again refused the same way; it is "not found" now.
    func testAThingThisAccountMayNotOpenNamesNothingHere() {
        XCTAssertTrue(APIError.server(code: "FORBIDDEN", message: "product.view", status: 403).namesNothingHere)
        XCTAssertTrue(APIError.server(code: "BAD_REQUEST", message: "error.invalidInput", status: 400).namesNothingHere)
        XCTAssertFalse(APIError.server(code: "INTERNAL_SERVER_ERROR", message: "x", status: 500).namesNothingHere)
        XCTAssertFalse(APIError.offline.namesNothingHere)
        XCTAssertFalse(APIError.timedOut.namesNothingHere)
    }

    func testAProcedureThatReturnsNothingIsReadAsDone() async throws {
        // superjson writes a void result as `null` with a note that it was undefined.
        let transport = StubTransport { _ in (200, #"{"result":{"data":{"json":null,"meta":{"values":["undefined"]}}}}"#) }
        let client = TRPCClient(configuration: configuration, transport: transport)
        _ = try await client.call(API.rejectApplication, .init(id: 2, reason: "No licence"))
        _ = try await client.call(API.markAuditSeen)
        XCTAssertEqual(transport.sent.count, 2)
    }

    func testANullAnswerIsNil() async throws {
        let transport = StubTransport { _ in (200, #"{"result":{"data":{"json":null}}}"#) }
        let user = try await AccountService(client: TRPCClient(configuration: configuration, transport: transport)).currentUser()
        XCTAssertNil(user)
    }

    /// The web client's rule: a read that met the server's own trouble is
    /// asked once more, and a refusal or a mutation never is.
    func testAReadThatMetTheServersTroubleIsAskedOnceMore() async throws {
        var calls = 0
        let transport = StubTransport { _ in
            calls += 1
            return calls == 1
                ? (500, #"{"error":{"json":{"message":"error.serverProblem","code":-32603,"data":{"code":"INTERNAL_SERVER_ERROR","httpStatus":500}}}}"#)
                : (200, #"{"result":{"data":{"json":{"beauty":27}}}}"#)
        }
        let client = TRPCClient(configuration: configuration, transport: transport, retryPause: .zero)
        let counts = try await client.call(API.departmentCounts)
        XCTAssertEqual(counts, ["beauty": 27])
        XCTAssertEqual(transport.sent.count, 2)
    }

    func testARefusalAndAMutationAreAskedOnce() async {
        let refused = StubTransport { _ in
            (404, #"{"error":{"json":{"message":"ios.error.notFound","code":-32004,"data":{"code":"NOT_FOUND","httpStatus":404}}}}"#)
        }
        _ = try? await TRPCClient(configuration: configuration, transport: refused, retryPause: .zero).call(API.departmentCounts)
        XCTAssertEqual(refused.sent.count, 1)

        let broken = StubTransport { _ in
            (500, #"{"error":{"json":{"message":"error.serverProblem","code":-32603,"data":{"code":"INTERNAL_SERVER_ERROR","httpStatus":500}}}}"#)
        }
        _ = try? await AccountService(client: TRPCClient(configuration: configuration, transport: broken, retryPause: .zero)).signOut()
        XCTAssertEqual(broken.sent.count, 1, "a mutation may have landed; a second would do it twice")
        _ = try? await TRPCClient(configuration: configuration, transport: broken, retryPause: .zero).call(API.departmentCounts)
        XCTAssertEqual(broken.sent.count, 3, "a read is asked twice and no more")
    }

    /// Reads asked in the same moment go as one request (`ReadBatch`), the
    /// web client's batch: one address naming each procedure, the inputs by
    /// their number with none for a procedure that takes nothing, and each
    /// answer — a refusal included — handed back as that read's own.
    func testReadsAskedTogetherGoAsOneBatch() async throws {
        let transport = StubTransport { request in
            let names = (request.url?.path ?? "").replacingOccurrences(of: "/api/trpc/", with: "").split(separator: ",").map(String.init)
            let answers = names.map { name -> String in
                switch name {
                case "commerce.departmentCounts": return #"{"result":{"data":{"json":{"beauty":2}}}}"#
                case "search.products": return #"{"result":{"data":{"json":{"products":[],"total":0,"correctedTo":null}}}}"#
                default: return #"{"error":{"json":{"message":"ios.error.notFound","code":-32004,"data":{"code":"NOT_FOUND","httpStatus":404}}}}"#
                }
            }
            return (207, "[" + answers.joined(separator: ",") + "]")
        }
        let client = TRPCClient(configuration: configuration, transport: transport, retryPause: .zero, batching: true, batchWindow: .milliseconds(300))
        async let counted = client.call(API.departmentCounts)
        async let searched = client.call(API.search, .init(q: "tea", locale: "en"))
        let refusal = Task { () -> Bool in
            do {
                _ = try await client.call(API.subcategoryCounts)
                return false
            } catch let error as APIError {
                return error == .server(code: "NOT_FOUND", message: "ios.error.notFound", status: 404)
            } catch {
                return false
            }
        }
        let counts = try await counted
        let found = try await searched
        let refused = await refusal.value
        XCTAssertEqual(counts, ["beauty": 2])
        XCTAssertEqual(found.total, 0)
        XCTAssertTrue(refused, "a refusal in the batch is that read's own")
        XCTAssertEqual(transport.sent.count, 1, "three reads in one moment are one request")
        let request = try XCTUnwrap(transport.sent.first)
        let path = try XCTUnwrap(request.url?.path)
        let names = Set(path.replacingOccurrences(of: "/api/trpc/", with: "").split(separator: ",").map(String.init))
        XCTAssertEqual(names, ["commerce.departmentCounts", "search.products", "commerce.subcategoryCounts"])
        let url = try XCTUnwrap(request.url)
        let query = try XCTUnwrap(URLComponents(url: url, resolvingAgainstBaseURL: false)?.percentEncodedQuery)
        XCTAssertTrue(query.hasPrefix("batch=1&input="))
        let json = try XCTUnwrap(String(query.dropFirst("batch=1&input=".count)).removingPercentEncoding)
        let inputs = try XCTUnwrap(try JSONSerialization.jsonObject(with: Data(json.utf8)) as? [String: Any])
        XCTAssertEqual(inputs.count, 1, "a procedure that takes nothing leaves its number out")
        let search = try XCTUnwrap((inputs.values.first as? [String: Any])?["json"] as? [String: Any])
        XCTAssertEqual(search["q"] as? String, "tea")
    }

    /// A read alone in its moment goes to its own address, as it always did.
    func testAReadAloneIsSentAsItself() async throws {
        let transport = StubTransport { _ in (200, #"{"result":{"data":{"json":{"beauty":27}}}}"#) }
        let client = TRPCClient(configuration: configuration, transport: transport, batching: true, batchWindow: .milliseconds(20))
        let counts = try await client.call(API.departmentCounts)
        XCTAssertEqual(counts, ["beauty": 27])
        XCTAssertEqual(transport.sent.first?.url?.path, "/api/trpc/commerce.departmentCounts")
        XCTAssertNil(transport.sent.first?.url?.query)
    }

    func testResolvesPicturesOnTheSiteAndLeavesFullAddressesAlone() {
        XCTAssertEqual(configuration.resolve("/departments/grocery.webp")?.absoluteString, "https://shop.example/departments/grocery.webp")
        XCTAssertEqual(configuration.resolve("https://cdn.example/a.jpg")?.absoluteString, "https://cdn.example/a.jpg")
        XCTAssertNil(configuration.resolve("javascript:alert(1)"))
        XCTAssertNil(configuration.resolve(nil))
    }
}

/// Every recorded answer the demo serves decodes into the app's models — the
/// shapes were captured off a real NetLet server, so this is the contract test.
final class FixtureDecodingTests: XCTestCase {
    let client = Fixtures.client

    func testTheCatalogue() async throws {
        let products = try await client.call(API.products, .init(first: 24))
        XCTAssertFalse(products.isEmpty)
        XCTAssertTrue(products.allSatisfy { !$0.variants.isEmpty })
        // A card's stars are the shop's own reviews (`reviewSummary`), and a
        // product nobody has reviewed draws none.
        let rice = try XCTUnwrap(products.first { $0.handle == "basmati-rice-5kg" })
        XCTAssertEqual(rice.rating, Product.Rating(value: 4.6, scaleMax: 5, count: 128))
        let sandals = try XCTUnwrap(products.first { $0.handle == "leather-sandals" })
        XCTAssertNil(sandals.reviewSummary)
        // Filed by the server: what the Categories page counts and a subcategory page narrows to.
        XCTAssertEqual(sandals.subcategory, "shoes")
        var shoes = BrowseFilters()
        shoes.sub = "shoes"
        XCTAssertEqual(products.filter(shoes.admits).map(\.handle), ["leather-sandals"])
        XCTAssertEqual(shoes.activeCount, 0)
        // Grocery is not one of the shop's departments, on the owner's word:
        // rice is on sale under none, and its rows still follow Grocery's.
        XCTAssertNil(rice.productType)
        XCTAssertNil(rice.subcategory)
        XCTAssertEqual(rice.specsFrom, "grocery")
        let subCounts = try await client.call(API.subcategoryCounts)
        XCTAssertEqual(subCounts["style"]?["shoes"], 1)
        XCTAssertNil(subCounts["grocery"], "the shop counts nothing under Grocery")
        let product = try await client.call(API.product, .init(handle: products[0].handle, locale: "en"))
        XCTAssertNotNil(product)
        let counts = try await client.call(API.departmentCounts)
        XCTAssertFalse(counts.isEmpty)
        let found = try await client.call(API.search, .init(q: "rice", locale: "en"))
        XCTAssertGreaterThanOrEqual(found.total, found.products.count)
    }

    /// The stores that sell what a search found, or what a department holds,
    /// lead the page — the one selling the most first, each with how many it
    /// sells, named in the other language too so the page's own search finds
    /// it by either name.
    func testTheStoresThatSellItLeadThePage() async throws {
        let found = try await client.call(API.search, .init(q: "watch", locale: "en", stores: true))
        let stores = try XCTUnwrap(found.stores)
        XCTAssertFalse(stores.isEmpty)
        XCTAssertTrue(stores.allSatisfy { ($0.matching ?? 0) > 0 })
        // The same words inside a department, and an answer from before there were any.
        let within = #"{"products":[],"total":9,"correctedTo":null,"stores":[],"departments":[{"slug":"electronics","count":6},{"slug":"toys-and-games","count":3}]}"#
        let answer = try JSONDecoder().decode(SearchResult.self, from: Data(within.utf8))
        XCTAssertEqual(answer.departments?.map(\.slug), ["electronics", "toys-and-games"])
        XCTAssertEqual(answer.departments?.first?.count, 6)
        let older = try JSONDecoder().decode(SearchResult.self, from: Data(#"{"products":[],"total":0,"correctedTo":null}"#.utf8))
        XCTAssertNil(older.departments)
        let selling = try await client.call(API.storesSelling, .init(department: "Electronics", sub: nil, locale: "en"))
        XCTAssertFalse(selling.isEmpty)
        XCTAssertEqual(selling.compactMap(\.matching), selling.compactMap(\.matching).sorted(by: >), "the store selling the most first")
        let all = try await client.call(API.stores, .init(locale: "en", limit: 200))
        XCTAssertTrue(all.contains { $0.otherName != nil && SearchRank.textsMatch([$0.name, $0.otherName], "غادجت") })
    }

    /// The Deals page's shelves are the web's `dealShelves`: every deal on one
    /// shelf, a kind standing alone only with two or more, the fullest shelf
    /// first, the deepest saving leading each, cut to the shelf's size.
    func testTheDealsShelvesFollowTheWebRule() async throws {
        let products = try await client.call(API.products, .init(first: 24))
        let deals = products.filter(\.isOnOffer)
        XCTAssertFalse(deals.isEmpty, "the recorded catalogue has deals")
        let shelves = DealShelves.of(deals, deepestFirst: true)
        XCTAssertEqual(shelves.reduce(0) { $0 + $1.total }, deals.count, "every deal is on one shelf")
        XCTAssertEqual(Set(shelves.map(\.key)).count, shelves.count)
        XCTAssertEqual(shelves.map(\.total), shelves.map(\.total).sorted(by: >), "the fullest shelf first")
        for shelf in shelves {
            if shelf.subcategory != nil { XCTAssertGreaterThanOrEqual(shelf.total, DealShelves.minKind, shelf.key) }
            XCTAssertLessThanOrEqual(shelf.products.count, DealShelves.size)
            let savings = shelf.products.map(\.bestSaving)
            XCTAssertEqual(savings, savings.sorted(by: >), "\(shelf.key) leads with the deepest saving")
        }
        // A chosen order is kept as given.
        let kept = DealShelves.of(deals, deepestFirst: false)
        XCTAssertEqual(kept.reduce(0) { $0 + $1.total }, deals.count)
    }

    /// The chip row's groups are the web's `filterGroups`: each one that can
    /// narrow the shelf, with how many are ticked; a ticked group stays
    /// whatever the shelf holds; Clear takes off that group alone.
    func testTheFilterChipsFollowTheWebRule() async throws {
        let products = try await client.call(API.products, .init(first: 24))
        let facets = Facets(products)
        let groups = FilterGroups.of(facets, BrowseFilters())
        XCTAssertFalse(groups.isEmpty)
        XCTAssertTrue(groups.allSatisfy { $0.active == 0 })
        XCTAssertEqual(groups.first { $0.key == .price }?.active, 0, "a priced shelf can be narrowed by price")
        let order: [FilterGroupKey] = [.offers, .brand, .price, .rating, .seller, .speed]
        let fixed = groups.map(\.key).filter { order.contains($0) }
        XCTAssertEqual(fixed, order.filter { fixed.contains($0) }, "offers, brand and price lead, as the owner's reference has them")

        var filters = BrowseFilters()
        filters.onOffer = true
        filters.express = true
        filters.sellers = ["Nobody here"]
        filters.options["Size"] = ["M"]
        filters.minPrice = 2
        let ticked = FilterGroups.of(Facets([products[0]]), filters)
        XCTAssertEqual(ticked.first { $0.key == .offers }?.active, 2)
        XCTAssertEqual(ticked.first { $0.key == .seller }?.active, 1, "a ticked group stays, though one product cannot be narrowed")
        XCTAssertEqual(ticked.first { $0.key == .option("Size") }?.active, 1)
        XCTAssertEqual(ticked.first { $0.key == .price }?.active, 1)

        FilterGroups.clear(.offers, in: &filters)
        XCTAssertFalse(filters.onOffer || filters.express)
        XCTAssertEqual(filters.sellers, ["Nobody here"], "Clear takes off its own group alone")
        FilterGroups.clear(.option("Size"), in: &filters)
        XCTAssertNil(filters.options["Size"])
        XCTAssertEqual(filters.activeCount, 2)
    }

    /// A subcategory's own filters and the two rows of chips — `facetsFor`,
    /// `filterGroups` and `chipRows` on the ten recorded phones, whose
    /// answers the shared rule gives: every filter there, the ones that can
    /// narrow the page first, and Store, Brand and Price always below.
    func testASubcategoryHasItsOwnFiltersAndTheThreeBelow() async throws {
        let fields = FilterTable.shared.page("electronics", "phones")
        let keys = fields.map(\.key)
        XCTAssertEqual(Array(keys.prefix(5)), ["storage", "ram", "screen", "network", "colour"])
        XCTAssertGreaterThanOrEqual(keys.count, 12, "a phone is chosen by more than its storage")
        XCTAssertTrue(FilterTable.shared.page(nil, "phones").isEmpty, "outside a subcategory there are none")
        // The editor's rows are the same table's, by its own reader.
        XCTAssertEqual(ListingRules.shared.subOfType("electronics", "Mobile phones"), "phones")
        XCTAssertEqual(ListingRules.shared.subOfType("electronics", "الهواتف"), "phones")
        XCTAssertTrue(ListingRules.shared.fields("electronics", sub: "phones").contains { $0.key == "screen" })
        XCTAssertFalse(ListingRules.shared.fields("electronics").contains { $0.key == "screen" })

        let phones = try await client.call(API.products, .init(first: 100, subcategory: "phones"))
        XCTAssertEqual(phones.count, 10)
        let facets = Facets(phones, fields: fields)
        let narrowing = ["storage", "ram", "screen", "network", "colour", "os", "processor"]
        XCTAssertEqual(facets.specs.filter(\.narrows).map(\.id), narrowing)
        XCTAssertEqual(facets.specs.map(\.id), narrowing + keys.filter { !narrowing.contains($0) }, "the quiet ones keep the table's order after them")
        XCTAssertTrue(facets.options.isEmpty, "a phone's Storage and Colour options are those filters, not chips of their own")
        let storage = try XCTUnwrap(facets.specs.first { $0.id == "storage" })
        XCTAssertEqual(storage.values.map { "\($0.value):\($0.count)" }, ["64:0", "128:4", "256:6", "512:4", "1024:1"], "every size is offered, with how many here are each")

        // Even with nothing on the shelf, every filter is there.
        XCTAssertEqual(Facets([], fields: fields).specs.map(\.id), keys)
        let groups = FilterGroups.of(facets, BrowseFilters())
        let rows = FilterGroups.rows(groups, BrowseFilters(), page: .subcategory)
        XCTAssertEqual(rows.top.map(\.id), facets.specs.map { "spec:" + $0.id })
        XCTAssertEqual(rows.main.map(\.key), [.seller, .brand, .price], "Store, Brand and Price, always")

        let products = try await client.call(API.products, .init(first: 24))
        let shelf = FilterGroups.of(Facets(products), BrowseFilters())
        XCTAssertEqual(FilterGroups.rows(shelf, BrowseFilters(), page: .department).top, [], "a department's row is its subcategories")
        let alwaysBelow: [FilterGroupKey] = [.seller, .brand, .price]
        XCTAssertFalse(FilterGroups.rows(shelf, BrowseFilters(), page: .other).top.contains { alwaysBelow.contains($0.key) })

        // One ticked stays among the first, so its chip is not carried off by the tick.
        var filters = BrowseFilters()
        filters.specs["sim"] = ["eSIM"]
        filters.sellers = ["Acme Home"]
        let ticked = FilterGroups.of(facets, filters)
        let sim = try XCTUnwrap(ticked.first { $0.key == .spec("sim") })
        XCTAssertEqual(sim.active, 1)
        let specs = ticked.map(\.id).filter { $0.hasPrefix("spec:") }
        XCTAssertLessThan(try XCTUnwrap(specs.firstIndex(of: "spec:sim")), 8)
        XCTAssertEqual(FilterGroups.rows(ticked, filters, page: .subcategory).main.first?.active, 1)
        XCTAssertEqual(filters.activeCount, 2)
        FilterGroups.clear(.spec("sim"), in: &filters)
        XCTAssertNil(filters.specs["sim"])
        XCTAssertEqual(FilterGroupKey(id: "spec:storage"), .spec("storage"))
    }

    /// The number beside an answer is what ticking it would leave with the
    /// other filters as they are, its own group aside — `facetCounts`, on the
    /// recorded phones and the shared rule's own answers for them.
    func testAnAnswerSaysHowManyItWouldLeave() async throws {
        let phones = try await client.call(API.products, .init(first: 100, subcategory: "phones"))
        var filters = BrowseFilters()
        filters.sellers = ["Acme Home"]
        filters.specs["storage"] = ["256"]
        let counts = FacetCounts(products: phones, filters: filters)
        let storage = counts.of(.spec("storage"))
        XCTAssertEqual(["64", "128", "256", "512", "1024"].map { storage[$0] ?? 0 }, [0, 1, 3, 3, 1])
        let system = counts.of(.spec("os"))
        XCTAssertEqual(system, ["iOS": 1, "Android": 2])
        XCTAssertEqual(counts.of(.seller), ["Acme Home": 3, "Gadget Hub": 2, "NetLet": 1], "its own group does not narrow it")
        XCTAssertEqual(phones.filter(filters.admits).count, 3)

        // A filter nothing answers narrows to nothing, never to everything.
        filters.specs = ["nosuchrow": ["1"]]
        XCTAssertTrue(phones.filter(filters.admits).isEmpty)

        // The offers are asked together, and a band counts what its two boxes would show.
        var stocked = BrowseFilters()
        stocked.inStock = true
        let offers = FacetCounts(products: phones, filters: stocked).of(.offers)
        XCTAssertEqual(offers["stock"], phones.filter(\.isAvailable).count)
        XCTAssertEqual(offers["offer"], phones.filter { $0.isAvailable && $0.isOnOffer }.count)
        let bands = PriceBand.of(phones)
        let priced = FacetCounts(products: phones, filters: BrowseFilters()).of(.price, bands: bands)
        for band in bands {
            var asked = BrowseFilters()
            asked.minPrice = band.min
            asked.maxPrice = band.max
            XCTAssertEqual(priced[band.id], phones.filter(asked.admits).count, band.id)
        }
    }

    /// `priceBandsOf`, on its own cases: cut at round numbers where the
    /// shelf's prices are, and none for a handful or a shelf at one price.
    func testThePriceBandsAreCutWhereThePricesAre() async throws {
        func bands(_ prices: [Double]) throws -> [String] { PriceBand.of(try prices.map(priced)).map(\.id) }
        XCTAssertEqual(try bands([140, 180, 210, 240, 280, 320, 390, 450, 620, 780]), ["-200", "200-300", "300-500", "500-"])
        XCTAssertEqual(try bands([1.5, 2, 2.5, 3.9, 4.5, 6, 9.9]), ["-2", "2-5", "5-"])
        XCTAssertEqual(try bands([5, 10, 20]), [])
        XCTAssertEqual(try bands([9, 9, 9, 9, 9, 9]), [])
        let phones = try await client.call(API.products, .init(first: 100, subcategory: "phones"))
        XCTAssertEqual(PriceBand.of(phones).map(\.id), ["-75", "75-100", "100-200", "200-300", "300-"])
    }

    private func priced(_ price: Double) throws -> Product {
        let amount = String(format: "%.3f", price)
        let json = """
        {"id":"p\(amount)","handle":"p\(amount)","title":"p","description":"","vendorBadges":[],"tags":[],"attributes":[],"images":[],"options":[],"variants":[],
         "priceRange":{"min":{"amount":"\(amount)","currencyCode":"KWD"},"max":{"amount":"\(amount)","currencyCode":"KWD"}}}
        """
        return try JSONDecoder().decode(Product.self, from: Data(json.utf8))
    }

    /// The Filter sheet's list — `panelGroups`: the brand and the price, then
    /// what this page answers, then the store and the rest, and last the
    /// filters nothing here answers. Nothing is left out or said twice.
    func testTheFilterSheetListsWhatNarrowsFirst() async throws {
        let phones = try await client.call(API.products, .init(first: 100, subcategory: "phones"))
        let facets = Facets(phones, fields: FilterTable.shared.page("electronics", "phones"))
        let groups = FilterGroups.of(facets, BrowseFilters())
        XCTAssertEqual(FilterGroups.panel(groups, facets).map(\.id), [
            "brand", "price", "spec:storage", "spec:ram", "spec:screen", "spec:network", "spec:colour", "spec:os", "spec:processor",
            "seller", "speed", "spec:batterycapacity", "spec:maincamera", "spec:refreshrate", "spec:sim", "spec:waterresistant",
        ])
        XCTAssertEqual(FilterGroups.panel(groups, facets).map(\.id).sorted(), groups.map(\.id).sorted())
        // A ticked filter is never among the quiet ones.
        var ticked = BrowseFilters()
        ticked.specs["waterresistant"] = ["Yes"]
        let order = FilterGroups.panel(FilterGroups.of(facets, ticked), facets).map(\.id)
        XCTAssertLessThan(try XCTUnwrap(order.firstIndex(of: "spec:waterresistant")), try XCTUnwrap(order.firstIndex(of: "seller")))
    }

    /// An answer in words — `answerLabel`: the table's own in both
    /// languages, a size said in its larger unit, a seller's own number with
    /// the row's unit, and a filter that is one tick.
    func testAFiltersAnswersAreSaidInWords() throws {
        let table = FilterTable.shared
        let fields = table.page("electronics", "phones")
        let storage = try XCTUnwrap(fields.first { $0.key == "storage" })
        XCTAssertEqual(table.label(storage, "256", .en), "256 GB")
        XCTAssertEqual(table.label(storage, "256", .ar), "256 جيجابايت")
        XCTAssertEqual(table.label(storage, "1024", .en), "1 TB")
        XCTAssertEqual(table.label(storage, "1024", .ar), "1 تيرابايت")
        XCTAssertEqual(table.label(storage, "48", .en), "48 GB", "a seller's own size takes the row's unit")
        XCTAssertEqual(storage.look, .tiles)
        XCTAssertTrue(storage.names.contains("capacity"), "an option called Capacity is the storage")
        let colour = try XCTUnwrap(fields.first { $0.key == "colour" })
        XCTAssertEqual(colour.look, .swatches)
        XCTAssertGreaterThan(colour.answers.count, 12)
        for answer in colour.answers {
            let swatch = try XCTUnwrap(answer.swatch, answer.value)
            XCTAssertTrue(["clear", "multi"].contains(swatch) || WebAssets.colour(swatch) != nil, "\(answer.value) has no dot")
        }
        XCTAssertTrue(try XCTUnwrap(fields.first { $0.key == "waterresistant" }).isTick)
        XCTAssertFalse(storage.isTick)
        XCTAssertEqual(FilterTable.said(5000), "5,000")
        XCTAssertEqual(FilterTable.said(6.5), "6.5")

        // Every subcategory's page has filters, each answer said in both languages.
        for (department, pages) in table.pages {
            for (sub, places) in pages {
                XCTAssertFalse(places.isEmpty, "\(department)/\(sub)")
                for field in table.page(department, sub) {
                    XCTAssertFalse(field.answers.isEmpty && field.label.isEmpty, "\(department)/\(sub) \(field.key)")
                    XCTAssertTrue(field.answers.allSatisfy { !$0.label.isEmpty && !$0.labelAr.isEmpty }, "\(department)/\(sub) \(field.key)")
                }
            }
        }
    }

    /// The pieces the PDF audit added: fraud watch, the placement calendar,
    /// the model's import filing, past sizes and "Find similar".
    /// The applications desk's views, in the web's order, each counted by
    /// the server over the words typed — and a page from a server that sent
    /// no counts still decodes.
    /// An account made with a phone alone has no email (0077): the portal's
    /// rows printed a blank where the address goes. Its number says who it is.
    func testAnAccountMadeWithAPhoneIsNamedByItsNumber() {
        XCTAssertEqual(AccountNaming.contact(email: nil, phone: "+96599887766"), "+965 9988 7766")
        XCTAssertEqual(AccountNaming.contact(email: "noura@shop.test", phone: "+96599887766"), "noura@shop.test")
        XCTAssertNil(AccountNaming.contact(email: "", phone: nil))
        XCTAssertEqual(AccountNaming.name("", email: nil, phone: "+96599887766"), "+965 9988 7766")
        XCTAssertEqual(AccountNaming.name("Bader", email: nil, phone: "+96599887766"), "Bader")
        let member = StoreMember(id: 1, userId: 7, role: "staff", email: nil, name: nil, phone: "+96599887766")
        XCTAssertEqual(member.shownName, "+965 9988 7766")
        XCTAssertEqual(member.contact, "+965 9988 7766")
        XCTAssertEqual(AccountNaming.readable("+96550001111"), "+965 5000 1111", "a company's number as it is read out")
        XCTAssertEqual(AccountNaming.readable("ext. 12"), "ext. 12")
    }

    func testTheApplicationsDeskCountsEachView() throws {
        XCTAssertEqual(ApplicationDesk.views, ["submitted", "more_needed", "approved", "rejected"])
        let json = #"{"rows":[],"total":0,"page":1,"pageSize":20,"counts":{"submitted":1,"more_needed":2,"approved":3,"rejected":4}}"#
        let page = try JSONDecoder().decode(ApplicationPage.self, from: Data(json.utf8))
        XCTAssertEqual(ApplicationDesk.views.map { page.counts?[$0] ?? -1 }, [1, 2, 3, 4])
        let older = try JSONDecoder().decode(ApplicationPage.self, from: Data(#"{"rows":[],"total":0,"page":1,"pageSize":20}"#.utf8))
        XCTAssertNil(older.counts)
        XCTAssertEqual(ApplicationDesk.label("more_needed"), "admin.applicationStatusMoreNeeded")
    }

    func testTheRequirementFixesDecode() async throws {
        let reviews = try await client.call(API.reviewWatch)
        XCTAssertFalse(reviews.isEmpty)
        XCTAssertTrue(reviews.flatMap(\.flags).allSatisfy { Phrasebook.shared.has("fraud.\($0.signal)") }, "every flag the server raises has its words")
        _ = try await client.call(API.referralWatch)
        let calendar = try await client.call(API.adCalendar, .init(productId: 1, slot: "home"))
        XCTAssertEqual(calendar.days.count, WarehouseRules.shared.ads.maxLeadDays + WarehouseRules.shared.ads.maxDays, "every day a run may start on, and the last run's tail")
        XCTAssertTrue(calendar.days.allSatisfy { $0.free + $0.taken == calendar.capacity })
        let filed = try await client.call(API.categoriseImport, .init(rows: [.init(line: 2, text: "Mystery widget")]))
        XCTAssertFalse(filed.available)
        let past = try await client.call(API.mySizes, .init(productId: "10"))
        XCTAssertFalse(past.isEmpty)
        let similar = try await client.call(API.findSimilar, .init(productId: "10", locale: "en"))
        XCTAssertEqual(similar.route, .department(slug: "style"))
        // The second round: fraud alerts per desk, and whether tracking asks Apple.
        let alerts = try await client.call(API.fraudUnseen)
        XCTAssertEqual(alerts.orders + alerts.watch, 3)
        let maps = try await client.call(API.mapAvailability)
        XCTAssertEqual(maps.drivingTimes, false)
        // Reviews the automatic check left for a person, recorded off a real server.
        let waiting = try await client.call(API.waitingReviews)
        XCTAssertEqual(waiting.total, waiting.items.count)
        XCTAssertEqual(waiting.items.first?.reason, "photos")
        XCTAssertFalse(waiting.items.first?.photos.isEmpty ?? true)
        XCTAssertTrue(Phrasebook.shared.has(WaitingReview.reasonKey(waiting.items.first?.reason ?? "")))
        let held = try await client.call(API.waitingReviewCount)
        XCTAssertEqual(held, waiting.total)
    }

    /// The approved round (A–H): the commission desk and its proposals, a
    /// store's warnings, the referral rates, the affiliates' products and a
    /// return's reading — each as the server answered it.
    func testTheApprovedRoundDecodes() async throws {
        let proposals = try await client.call(API.commissionProposals, .init(status: "pending"))
        XCTAssertEqual(proposals.rows.first?.status, "pending")
        let waiting = try await client.call(API.proposalsWaiting)
        XCTAssertEqual(waiting, proposals.total)
        let stores = try await client.call(API.commissionStores, .init())
        XCTAssertFalse(stores.rows.isEmpty)
        let warnings = try await client.call(API.storeWarnings, .init(vendorId: 2))
        XCTAssertEqual(warnings.standing, warnings.rows.filter { $0.state == "standing" }.count)
        XCTAssertEqual(warnings.suspendAt, WarningRules().suspendAt)
        let settings = try await client.call(API.platformSettings)
        XCTAssertEqual(settings.map(\.key), ["referral.productPercent", "referral.invitePercent", "returns.windowDays"])
        XCTAssertTrue(settings.allSatisfy { $0.normalise($0.value) == $0.value })
        _ = try await client.call(API.affiliateProducts, .init())
        let reading = try await client.call(API.returnReadAvailable)
        XCTAssertFalse(reading)
        let rewards = try await client.call(API.rewards)
        // What is held is the entries still waiting on their return window,
        // and the next to free is the earliest of them.
        let stillHeld = rewards.entries.filter { $0.availableAt != nil }
        let heldPoints: Int = stillHeld.reduce(0) { $0 + $1.points }
        let firstRelease: Date? = stillHeld.compactMap { $0.availableAt }.min()
        XCTAssertEqual(rewards.held, heldPoints)
        XCTAssertEqual(rewards.nextRelease, firstRelease)
    }

    func testTheFootersContact() async throws {
        let contact = try await client.call(API.contact)
        XCTAssertEqual(contact.phone, "96550808606")
        XCTAssertEqual(ShopContact.display(contact.phone ?? ""), "+965 5080 8606")
        XCTAssertNotNil(contact.visit)
        // The shop's own defaults say the same before the server answers.
        XCTAssertEqual(ShopContact.fallback.phone, contact.phone)
    }

    func testTheBag() async throws {
        let cart = try await Fixtures.cart()
        XCTAssertFalse(cart.isEmpty)
        XCTAssertEqual(cart.itemCount, cart.items.reduce(0) { $0 + $1.quantity })
        // The lines' own codes (0074) come off after the goods and the delivery.
        let codes = cart.items.reduce(0) { $0 + ($1.code?.amount.fils ?? 0) }
        XCTAssertEqual(cart.codeDiscount?.fils ?? 0, codes, "what the codes take is the sum of the lines'")
        XCTAssertEqual(cart.subtotal.fils + cart.delivery.total.fils - codes, cart.total.fils)
    }

    func testTheAccount() async throws {
        let signedOut = try await client.call(API.me)
        XCTAssertNil(signedOut)
        let user = try await client.call(API.signIn, .init(email: "noura@shop.test", password: "x", remember: true))
        XCTAssertEqual(user.firstName, "Noura")
        XCTAssertNotNil(user.createdAt)
        let book = try await client.call(API.addresses)
        XCTAssertEqual(book.first?.parts?.area, "Salmiya")
        let profile = try await client.call(API.profile)
        XCTAssertEqual(profile.deliveryZoneId, "hawalli")
    }

    func testOrders() async throws {
        let page = try await client.call(API.orders, .init(page: 1, pageSize: 20))
        XCTAssertFalse(page.rows.isEmpty)
        // The list says which orders have something to refund, for its row's button.
        XCTAssertEqual(page.rows.filter { ($0.summary.refundable ?? 0) > 0 }.map(\.reference), ["NL-20261001-J7MWY"])
        // And which have something to rate, for "Rate your items".
        XCTAssertEqual(page.rows.filter { ($0.summary.reviewable ?? 0) > 0 }.map(\.reference), ["NL-20261001-J7MWY"])
        let found = try await client.call(API.order, .init(reference: page.rows[0].reference))
        let detail = try XCTUnwrap(found)
        XCTAssertFalse(detail.lines.isEmpty)
        XCTAssertEqual(detail.lines.reduce(Money.zero) { $0 + $1.lineTotal }, detail.order.itemsTotal)
        XCTAssertTrue(detail.lines.contains(where: \.mayRate), "a delivered, paid line nobody has rated offers Rate this item")
        let placed = try await client.call(API.placeOrder, .init(cartId: "x", paymentMethod: "cod"))
        XCTAssertTrue(placed.reference.hasPrefix("NL-"))
    }

    /// The account's Returns page: every return, newest first, with the
    /// order it came from and the money where there is some.
    /// A return's money, and what went back to the gift card and points, are two
    /// figures (`refundSaid` and the desk's question), and an answer from before
    /// the split reads as all money.
    @MainActor
    func testARefundSaysWhatWentBackWhere() throws {
        func said(_ amount: Int?, _ stored: Int?) -> [Int?] {
            let parts = RefundSaid.parts(amount: amount.map { Money(fils: $0) }, storedBack: stored.map { Money(fils: $0) })
            return [parts.cash?.fils, parts.stored?.fils]
        }
        XCTAssertEqual(said(8_000, 0), [8_000, nil])
        XCTAssertEqual(said(0, 8_000), [nil, 8_000])
        XCTAssertEqual(said(3_000, 5_000), [3_000, 5_000])
        XCTAssertEqual(said(10_000, nil), [10_000, nil])

        func notes(_ cash: Int, _ stored: Int) -> [String] {
            RefundSaid.deskNote(price: Money(fils: 10_000), back: ReturnBack(cash: Money(fils: cash), stored: Money(fils: stored))).map(\.key)
        }
        XCTAssertEqual(notes(10_000, 0), [])
        XCTAssertEqual(notes(8_000, 0), ["admin.returnsLessCode"])
        XCTAssertEqual(notes(0, 10_000), ["admin.returnsAllStored"])
        XCTAssertEqual(notes(3_000, 5_000), ["admin.returnsLessCode", "admin.returnsSplit"])
        let back = try JSONDecoder().decode(ReturnBack.self, from: Data(#"{"cash":"3.000","stored":"5.000"}"#.utf8))
        XCTAssertEqual(back.total, Money(fils: 8_000))
        XCTAssertEqual(WalletView.reason("item_returned"), "rewards.reasonItemReturned")
    }

    func testTheShoppersReturnsDecode() async throws {
        let returns = try await client.call(API.shopperReturns)
        XCTAssertEqual(returns.map(\.status), ["approved", "refunded"])
        XCTAssertEqual(returns.first?.orderReference, "NL-20261001-J7MWY")
        XCTAssertNil(returns.first?.refundAmount)
        XCTAssertEqual(returns.last?.refundAmount, Money(fils: 12_500))
        XCTAssertNotNil(returns.last?.refundPaidAt)
        XCTAssertNil(returns.last?.photo)
        XCTAssertEqual(LineReturnPanel.statusKey(returns[1].status), "returns.statusRefunded")
    }

    func testWhatCanBeDoneAboutAnOrder() async throws {
        let found = try await client.call(API.order, .init(reference: "NL-20261001-J7MWY"))
        let detail = try XCTUnwrap(found)
        let line = try XCTUnwrap(detail.lines.first)
        XCTAssertEqual(line.returnState?.returnable, true)
        XCTAssertTrue(detail.mayAskReturn(for: line), "a delivered line in its window with nothing asked may be sent back")
        XCTAssertEqual(detail.windowDays, ReferenceData.shared.rules.returnWindowDays)
        /* Track, cancel and refund: the server's answers, drawn. */
        XCTAssertEqual(detail.refundable.map(\.id), [line.id], "a refund is offered on what may go back")
        XCTAssertFalse(detail.cancel.cancellable)
        XCTAssertEqual(detail.cancel.reason, "orders.cancelPaid")
        XCTAssertNil(detail.cancelRefusal, "nothing still coming, so nothing to explain")
        let steps = try XCTUnwrap(detail.steps)
        XCTAssertFalse(steps.cancelled)
        let tracked = try XCTUnwrap(steps.parcels.first)
        XCTAssertEqual(tracked.step, "delivered")
        XCTAssertEqual(tracked.reached, 3)
        XCTAssertEqual(tracked.lineIds, [line.id])
        XCTAssertNotNil(tracked.deliveredAt)
        XCTAssertNil(tracked.promise, "a delivered parcel is promised nothing more")
        let parcel = try XCTUnwrap(detail.caredFor.first, "an arrived parcel has a card")
        XCTAssertTrue(parcel.ratingState.allowed)
        XCTAssertEqual(parcel.ceiling([line.id]), line.lineTotal, "a claim is capped by what the lines were sold for")
        XCTAssertEqual(parcel.ceiling([]), .zero)
        XCTAssertEqual(detail.documents.first?.isCredit, false)

        let invoice = try await client.call(API.invoice, .init(number: try XCTUnwrap(detail.documents.first).number))
        XCTAssertEqual(invoice.document.orderReference, detail.order.reference)
        XCTAssertEqual(invoice.document.sellers.flatMap(\.lines).reduce(Money.zero) { $0 + $1.lineTotal }, invoice.document.goods)
        XCTAssertEqual(invoice.document.paidWith.cash, invoice.document.total)
        let checked = try await client.call(API.verifyInvoice, .init(number: invoice.document.number, code: invoice.verifyCode))
        XCTAssertEqual(checked?.total, invoice.document.total)
        _ = try await client.call(API.tracking, .init(reference: detail.order.reference))

        // A line that has had its refund is not offered a second.
        let refunded = ReturnRequest(id: 1, orderItemId: line.id, kind: "refund", reason: "damaged", status: "refunded", decidedBy: "auto",
                                     declineReason: nil, refundAmount: line.lineTotal, refundPaidAt: Date(), replacementReference: nil, createdAt: Date())
        XCTAssertFalse(refunded.isOpen)
        XCTAssertFalse(refunded.mayWithdraw)
        let data = Data(#"{"order":{},"lines":[]}"#.utf8)
        XCTAssertThrowsError(try JSONDecoder().decode(OrderDetail.self, from: data), "an order without its record is not an order")
    }

    /// The opened order as an after-sales centre (the web's `OrderActions`):
    /// each action is drawn from the server's own answer. A paid, delivered
    /// order can be claimed on and bought again and changes nothing else; a
    /// pending one can be modified, re-addressed and cancelled; a claim says
    /// where it stands.
    func testTheAfterSalesCentreIsTheServersAnswers() async throws {
        let paidAnswer = try await client.call(API.order, .init(reference: "NL-20261001-J7MWY"))
        let paid = try XCTUnwrap(paidAnswer)
        XCTAssertFalse(paid.change.changeable)
        XCTAssertEqual(paid.change.reason, "orders.changePaid")
        XCTAssertFalse(paid.changeAddress.changeable)
        XCTAssertFalse(paid.mayModify, "a paid order has been to the door")
        XCTAssertFalse(paid.paymentChange.open, "how a paid order is paid is settled")
        XCTAssertEqual(paid.warrantyClaimable.map(\.id), paid.lines.map(\.id), "what arrived can be claimed on")
        XCTAssertTrue(paid.mayBuyAgain)
        XCTAssertTrue(paid.warranty.isEmpty)

        let waiting = TRPCClient(configuration: APIConfiguration(baseURL: URL(string: "https://demo.invalid")!), transport: DemoTransport(variant: "pending"))
        let pendingAnswer = try await waiting.call(API.order, .init(reference: "NL-AS-PENDING"))
        let pending = try XCTUnwrap(pendingAnswer)
        XCTAssertTrue(pending.change.changeable)
        XCTAssertTrue(pending.changeAddress.changeable)
        XCTAssertTrue(pending.cancel.cancellable, "a line being prepared still cancels")
        XCTAssertTrue(pending.paymentChange.open, "nothing is with a driver, so how it is paid may still change")
        XCTAssertEqual(pending.paymentChange.method, "cod")
        XCTAssertEqual(pending.changeableLines.count, 2)
        XCTAssertTrue(pending.mayModify)
        XCTAssertTrue(pending.warrantyClaimable.isEmpty, "nothing has arrived to claim on")
        XCTAssertEqual(pending.lines.first?.warrantyEligibility?.reason, "warranty.notDelivered")

        let filed = TRPCClient(configuration: APIConfiguration(baseURL: URL(string: "https://demo.invalid")!), transport: DemoTransport(variant: "claimed"))
        let claimedAnswer = try await filed.call(API.order, .init(reference: "NL-WALK-001"))
        let claimed = try XCTUnwrap(claimedAnswer)
        let claim = try XCTUnwrap(claimed.warranty.first)
        XCTAssertEqual(claim.stage, "waiting")
        XCTAssertTrue(claim.mayWithdraw, "nobody has answered it yet")
        XCTAssertEqual(WarrantyClaim.stageKey(claim.stage), "warranty.stageWaiting")
        XCTAssertEqual(claimed.lines.first { $0.id == claim.orderItemId }?.warrantyEligibility?.reason, "warranty.openClaim")
        XCTAssertEqual(claimed.warrantyClaimable.count, claimed.lines.count - 1, "one claim open per item")

        // Quote then apply: the figure the driver collects before and after.
        let quote = try await client.call(API.changeQuote, .init(reference: "NL-AS-PENDING", changes: [.init(lineId: 27, quantity: 2)]))
        XCTAssertEqual(quote.lines.first?.from, 3)
        XCTAssertEqual(quote.lines.first?.to, 2)
        XCTAssertEqual(quote.owedBefore - quote.owedAfter, Money(fils: 24_375), "one lamp fewer to pay for")
        XCTAssertTrue(quote.addedFees.isEmpty)
        XCTAssertFalse(quote.codeLost)
        _ = try await client.call(API.changeOrder, .init(reference: "NL-AS-PENDING", changes: [.init(lineId: 27, quantity: 2)], expectOwed: quote.owedAfter.amount))
        let moved = try await client.call(API.changeOrderAddress, .init(reference: "NL-AS-PENDING", addressId: 2))
        XCTAssertEqual(moved.owed, quote.owedAfter, "a store charges the same anywhere in Kuwait")
        let again = try await client.call(API.buyAgain, .init(reference: "NL-WALK-001", cartId: nil))
        XCTAssertEqual(again.added, 2)
        XCTAssertNotNil(again.cartId)
        let policy = try await client.call(API.returnPolicy)
        XCTAssertEqual(policy.returnWindowDays, 14)

        // Get help: no gateway here, so straight to a person.
        let helpOn = try await client.call(API.orderHelpAvailable)
        XCTAssertFalse(helpOn)
        let help = try await client.call(API.orderHelp, .init(reference: "NL-AS-PENDING", locale: "en", turns: [.init(role: "shopper", text: "Where is my order?")]))
        XCTAssertEqual(help.kind, "unavailable")

        // The help centre: an issue answered from the order, with the act it offers.
        let selfHelp = try await client.call(API.selfHelp, .init(issue: "damaged", reference: "NL-20261001-J7MWY", lineId: 2, locale: "en"))
        XCTAssertEqual(selfHelp.say.first?.key, "help.damaged.return")
        XCTAssertEqual(selfHelp.offers.first?.kind, "return")
        XCTAssertEqual(selfHelp.offers.first?.returnKinds, ["refund", "exchange"])
        XCTAssertTrue(selfHelp.offers.first?.isAct == true)
        XCTAssertFalse(selfHelp.picksItem)
        XCTAssertEqual(selfHelp.items.first?.title, "USB-C charger 65W")
        // The handover's nullable fields are sent as null, never left out.
        let handover = API.Handover(issue: nil, lineId: nil, done: [.init(act: "cancelOrder", lineId: nil)])
        let written = String(decoding: try JSONEncoder().encode(handover), as: UTF8.self)
        XCTAssertTrue(written.contains("\"issue\":null"), written)
        XCTAssertTrue(written.contains("\"lineId\":null"), written)
        XCTAssertEqual(HelpIssues.doneForReturn(kind: "exchange", status: "requested"), "exchangeWaiting")
        XCTAssertEqual(HelpIssues.topic("late"), "delivery")

        // The warranty desk: the shopper by first name alone, and what may be done.
        _ = try await client.call(API.fileWarranty, .init(reference: "NL-WALK-001", orderItemId: 7, problem: "The screen flickers and goes black.", photos: []))
        let desk = try await client.call(API.warrantyDesk, .init(waiting: true))
        XCTAssertEqual(desk.first?.actions, ["accept", "decline"])
        XCTAssertEqual(desk.first?.shopper, "Noura")
        let waitingCount = try await client.call(API.warrantyWaiting)
        XCTAssertEqual(waitingCount, 1)
        _ = try await client.call(API.decideWarranty, .init(id: 2, accept: true, remedy: "repair", response: ""))
        _ = try await client.call(API.completeWarranty, .init(id: 2, note: ""))
        _ = try await client.call(API.withdrawWarranty, .init(id: 3))

        // The return window is a setting of whole days beside the referral rates.
        let settings = try await client.call(API.platformSettings)
        let window = try XCTUnwrap(settings.first { $0.key == "returns.windowDays" })
        XCTAssertTrue(window.isDays)
        XCTAssertEqual(window.normalise("21"), "21")
        XCTAssertNil(window.normalise("21.5"), "a window is whole days")
        XCTAssertNil(window.normalise("0"))
        XCTAssertNil(window.normalise("91"))
        XCTAssertEqual(settings.first { $0.key == "referral.productPercent" }?.normalise("15"), "15.00")
    }

    /// The reset mail's code and a new password sign in (`auth.resetWithCode`).
    func testAResetByCodeSignsIn() async throws {
        let answer = try await client.call(API.resetWithCode, .init(email: "noura@example.test", code: "123456", password: "a-new-password", remember: true))
        guard case .signedIn(let user) = answer else { return XCTFail("the reset signs in") }
        XCTAssertEqual(user.email, "noura@example.test")
    }

    func testTheAssistantIsDrawnOnlyWithAGatewayBehindIt() async throws {
        let available = try await client.call(API.aiAvailable)
        XCTAssertTrue(available.chat)
        let session = try await client.call(API.chatSession)
        XCTAssertFalse(session.available, "the demo has no gateway, so a question says it could not be answered")
        let photo = try await client.call(API.photoAvailable)
        XCTAssertFalse(photo.available)
    }

    func testAnInvoiceIsCheckableAndDatedInBothCalendars() throws {
        XCTAssertTrue(InvoiceWording.isNumber("INV-2026-000002"))
        XCTAssertTrue(InvoiceWording.isNumber("CRN-2026-000010"))
        XCTAssertFalse(InvoiceWording.isNumber("INV-26-2"))
        let url = InvoiceWording.verifyURL(base: try XCTUnwrap(URL(string: "https://netlet.example/")), number: "INV-2026-000002", code: "ABC123")
        XCTAssertEqual(url.absoluteString, "https://netlet.example/invoices/verify/INV-2026-000002?code=ABC123")
        XCTAssertEqual(Route.from(link: url.absoluteString), .verifyInvoice(number: "INV-2026-000002", code: "ABC123"))
        XCTAssertEqual(Route.from(link: "/invoices/INV-2026-000002"), .invoice(number: "INV-2026-000002"))
        XCTAssertNotNil(InvoiceWording.qr(url.absoluteString))
        // October 2026 falls in 1448 by Umm al-Qura.
        let issued = try XCTUnwrap(ISO8601.withFraction.date(from: "2026-10-02T11:49:17.598Z"))
        XCTAssertTrue(InvoiceWording.gregorian(issued, .en).contains("2026"))
        XCTAssertTrue(InvoiceWording.hijri(issued, .en).contains("1448"))
        XCTAssertFalse(InvoiceWording.hijri(issued, .ar).contains("٤"), "Latin digits on the Arabic page, as the web writes them")
    }

    func testSelling() async throws {
        let identity = try await client.call(API.sellerIdentity)
        XCTAssertTrue(identity.isStoreMember)
        let categories = try await client.call(API.categories)
        XCTAssertTrue(categories.contains { $0.slug == "electronics" })
        let listings = try await client.call(API.sellerProducts, .init(vendorId: identity.vendorId, page: 1))
        XCTAssertFalse(listings.rows.isEmpty)
    }

    /// "Continue with phone number": the texted code's answers decode — an
    /// account with no email, which asks for one — and the number rule is
    /// `Shared/auth/phone.ts`'s, on its test's own cases.
    /// Signing in with an emailed code: the same answer for any address, and
    /// the account once the code comes back.
    func testSignInWithAnEmailedCode() async throws {
        let started = try await client.call(API.codeStart, .init(email: "noura@shop.test"))
        XCTAssertTrue(started.sent)
        XCTAssertEqual(started.email, "noura@shop.test")
        let user = try await client.call(API.codeSignIn, .init(email: "noura@shop.test", code: "123456", remember: true))
        XCTAssertEqual(user.id, 2)
        XCTAssertEqual(user.email, "noura@shop.test")
        let sent = String(decoding: try JSONEncoder().encode(API.CodeSignIn(email: "noura@shop.test", code: "123456", remember: true)), as: UTF8.self)
        XCTAssertTrue(sent.contains(#""code":"123456""#))
    }

    /// Face ID: the phones the account has it on, their dates read as dates,
    /// and a challenge that says whether NetLet still holds the key; a phone
    /// with no name sends none rather than a null the server refuses.
    func testFaceIDAnswersDecode() async throws {
        let list = try await client.call(API.biometricKeys)
        XCTAssertTrue(list.ready)
        XCTAssertEqual(list.keys.count, 2)
        XCTAssertEqual(list.keys[1].keyId, DemoKeychain.keyId)
        XCTAssertNotNil(list.keys[0].lastUsedAt)
        let challenge = try await client.call(API.biometricChallenge, .init(keyId: DemoKeychain.keyId))
        XCTAssertTrue(challenge.active)
        let sent = String(decoding: try JSONEncoder().encode(API.BiometricRegister(keyId: "k", publicKey: "p", deviceName: nil)), as: UTF8.self)
        XCTAssertFalse(sent.contains("deviceName"))
        XCTAssertNotNil(DemoKeychain.keyId.range(of: "^[A-Za-z0-9_-]{22,64}$", options: .regularExpression))
    }

    /// Authorised devices: where this install stands, the owner's desk with its
    /// dates read as dates, and an install the owner has not authorised read
    /// as held back — `Shared/auth/adminDevice.ts`.
    func testAdminDevicesDecode() async throws {
        let access = try await client.call(API.deviceAccess)
        XCTAssertEqual(access.access, "trusted")
        XCTAssertFalse(access.heldBack)
        let desk = try await client.call(API.deviceDesk)
        XCTAssertTrue(desk.ready)
        let waiting = try await client.call(API.devicesWaiting)
        XCTAssertEqual(desk.devices.filter { $0.status == "pending" }.count, waiting)
        XCTAssertEqual(desk.devices.filter(\.current).count, 1, "exactly one row is the install the page is read on")
        XCTAssertNotNil(desk.devices.first { $0.status == "approved" }?.decidedAt)
        XCTAssertEqual(Set(desk.signIns.map(\.outcome)), ["waiting", "authorised", "refused"])
        XCTAssertNil(desk.signInsClearedAt, "a list nobody cleared says so")
        // Clearing hides the sign-ins from the list alone; the desk then says when.
        let hidden = try await client.call(API.clearDeviceSignIns)
        XCTAssertEqual(hidden.hidden, 4)
        let cleared = try await TRPCClient(configuration: client.configuration, transport: DemoTransport(variant: "cleared")).call(API.deviceDesk)
        XCTAssertTrue(cleared.signIns.isEmpty)
        XCTAssertNotNil(cleared.signInsClearedAt)

        let newDevice = TRPCClient(configuration: client.configuration, transport: DemoTransport(variant: "newdevice"))
        let held = try await newDevice.call(API.deviceAccess)
        XCTAssertTrue(held.heldBack)
        XCTAssertEqual(held.owner, true)
        let who = try await newDevice.call(API.portalIdentity, .init())
        XCTAssertEqual(who.adminLocked, true)
        XCTAssertTrue(who.inPortal, "the portal is where an install asks to be authorised")
        XCTAssertFalse(who.can("finance.view"))
    }

    /// The install's secret: made once, the same every time it is asked for,
    /// and the shape the server takes.
    func testTheDeviceSecretIsLongRandomAndKept() {
        let secret = AdminDeviceSecret.shared.value
        XCTAssertNotNil(secret)
        XCTAssertEqual(AdminDeviceSecret.shared.value, secret)
        XCTAssertNotNil(secret?.range(of: "^[A-Za-z0-9_-]{43,128}$", options: .regularExpression))
        XCTAssertNotEqual(AdminDeviceSecret.make(), AdminDeviceSecret.make())
    }

    func testSignInWithPhone() async throws {
        let ways = try await client.call(API.signInWays)
        XCTAssertEqual(ways.phone, true)
        let started = try await client.call(API.phoneStart, .init(phone: "+96550123456"))
        XCTAssertEqual(started.phone, "+96550123456")
        let verified = try await client.call(API.phoneVerify, .init(phone: "+96550123456", code: "123456", remember: true))
        XCTAssertNil(verified.user.email)
        XCTAssertEqual(verified.user.phone, "+96550123456")
        XCTAssertTrue(verified.created)
        XCTAssertTrue(verified.needsEmail)
        let added = try await client.call(API.addEmailVerify, .init(email: "noura@shop.test", code: "123456"))
        XCTAssertEqual(added.email, "noura@shop.test")
        let withCode = String(decoding: try JSONEncoder().encode(API.DeleteAccount(phoneCode: "123456")), as: UTF8.self)
        XCTAssertEqual(withCode, #"{"phoneCode":"123456"}"#)

        for (typed, phone) in [("50808606", "+96550808606"), ("+965 5080 8606", "+96550808606"), ("0096550808606", "+96550808606"),
                               ("٥٠٨٠٨٦٠٦", "+96550808606"), ("9988-7766", "+96599887766"), ("41234567", "+96541234567"), ("6 123 4567", "+96561234567")] {
            XCTAssertEqual(PhoneNumber.kuwaitMobile(typed), phone, typed)
        }
        for typed in ["22345678", "1234567", "+966501234567", "+447700900123", ""] {
            XCTAssertNil(PhoneNumber.kuwaitMobile(typed), typed)
        }
        XCTAssertEqual(PhoneNumber.signInProblem(""), "auth.phoneRequired")
        XCTAssertEqual(PhoneNumber.signInProblem("2234 5678"), "auth.phoneInvalid")
        XCTAssertNil(PhoneNumber.signInProblem("5080 8606"))
        XCTAssertEqual(AccountView.shownPhone("+96550808606"), "+965 5080 8606")
    }

    /// Sign in with Apple's answers decode, and the delete sends the one
    /// confirmation it was given and nothing for the other.
    func testSignInWithApple() async throws {
        let ways = try await client.call(API.signInWays)
        XCTAssertTrue(ways.apple.app)
        XCTAssertEqual(ways.google?.ios, "000000000000-netletios.apps.googleusercontent.com")
        let mine = try await client.call(API.accountSignInWays)
        XCTAssertEqual(mine, AccountSignInWays(password: true, apple: false, google: false, phone: false))

        // Google calls an iOS client back on its reversed id, and a code is
        // traded with a form body percent-encoded as a form's is.
        XCTAssertEqual(GoogleSignIn.scheme(for: "123-abc.apps.googleusercontent.com"), "com.googleusercontent.apps.123-abc")
        XCTAssertNil(GoogleSignIn.scheme(for: "net.netlet.web"))
        XCTAssertEqual(GoogleSignIn.form([("redirect_uri", "a.b:/c d"), ("code", "4/0x+y")]), "redirect_uri=a.b%3A%2Fc%20d&code=4%2F0x%2By")
        XCTAssertEqual(GoogleSignIn.base64url([0xfb, 0xff]), "-_8")
        let withGoogle = String(decoding: try JSONEncoder().encode(API.DeleteAccount(google: GoogleProof(idToken: "t", nonce: "n"))), as: UTF8.self)
        XCTAssertTrue(withGoogle.contains(#""google":{"#) && !withGoogle.contains("currentPassword"))

        let encoder = JSONEncoder()
        encoder.outputFormatting = .sortedKeys
        let withApple = String(decoding: try encoder.encode(API.DeleteAccount(apple: AppleProof(idToken: "token", nonce: "nonce", code: "code"))), as: UTF8.self)
        XCTAssertEqual(withApple, #"{"apple":{"code":"code","idToken":"token","nonce":"nonce"}}"#)
        let withPassword = String(decoding: try encoder.encode(API.DeleteAccount(currentPassword: "secret")), as: UTF8.self)
        XCTAssertEqual(withPassword, #"{"currentPassword":"secret"}"#)

        // The nonce Apple is handed is the SHA-256 of the one the server is sent.
        XCTAssertEqual(AppleSignIn.sha256("abc"), "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
        let nonce = AppleSignIn.randomNonce()
        XCTAssertEqual(nonce.count, 64)
        XCTAssertNotEqual(nonce, AppleSignIn.randomNonce())
    }

    func testTheAccountSections() async throws {
        let features = try await client.call(API.features)
        XCTAssertTrue(features.isOn("wishlists"))
        XCTAssertFalse(features.isOn("subscriptions"))
        XCTAssertTrue(features.isOn("a switch the server never named"), "an unnamed switch reads as on")

        let inbox = try await client.call(API.notices, .init(page: 1))
        XCTAssertEqual(inbox.entries.count, inbox.total)
        let offer = try XCTUnwrap(inbox.entries.first { $0.kind == "offer_answered" })
        XCTAssertEqual(offer.values(.ar)["store"], "أكمي للإلكترونيات", "an Arabic twin is used on the Arabic page")
        XCTAssertEqual(offer.values(.en)["store"], "Acme Electronics")
        XCTAssertNil(offer.values(.en)["storeAr"])
        XCTAssertNotNil(Route.from(link: inbox.entries[0].link ?? ""))
        _ = try await client.call(API.noticeChannels)
        _ = try await client.call(API.noticePreferences)
        _ = try await client.call(API.unreadNotices)
        _ = try await client.call(API.onTheWay)
        // Your profile says what stands in the way of deleting, before the press.
        let deletion = try await client.call(API.accountDeletionCheck)
        XCTAssertTrue(deletion.blockers.isEmpty)
        XCTAssertGreaterThan(deletion.points, 0)

        let lists = try await client.call(API.wishlists)
        let list = try XCTUnwrap(lists.first)
        let detail = try await client.call(API.wishlist, .init(listId: list.id))
        XCTAssertEqual(detail.items.count, list.itemCount)
        let products = try await client.call(API.productsByIds, .init(ids: detail.items.map(\.productId), locale: "en"))
        XCTAssertTrue(detail.items.allSatisfy { item in products.contains { $0.id == item.productId } })
        let token = try await client.call(API.wishlistShareToken, .init(listId: list.id))
        XCTAssertNotNil(token)
        let phone = try await client.call(API.wishlistPhone)
        XCTAssertEqual(phone.map(PhoneNumber.display), "5500 1122")

        let offers = try await client.call(API.priceRequests)
        XCTAssertEqual(offers.first?.state, "offered")
        XCTAssertLessThan(try XCTUnwrap(offers.first?.offeredPrice), try XCTUnwrap(offers.first?.listPrice))

        let reviewable = try await client.call(API.reviewableLines)
        XCTAssertFalse(reviewable.isEmpty)
        // A line already reviewed carries the whole review, so editing starts from it.
        XCTAssertTrue(reviewable.filter { $0.reviewId != nil }.allSatisfy { $0.review?.id == $0.reviewId })

        let help = try await client.call(API.supportConversations)
        let opened = try await client.call(API.supportThread, .init(id: try XCTUnwrap(help.first).id))
        let automatic = try XCTUnwrap(opened.messages.first { $0.author == "automatic" })
        XCTAssertEqual(automatic.answer?.first?.params["reference"], opened.orderReference, "a number param is read as text")

        let rewards = try await client.call(API.rewards)
        XCTAssertFalse(rewards.code.isEmpty)
        let affiliate = try await client.call(API.affiliate)
        XCTAssertEqual(affiliate?.status, "active")
        // A member's links earn NetLet points (3.7): the sales add up to what
        // was earned, the held part is the points page's held, and the code a
        // member's Share carries is the dashboard's own.
        let sales = try XCTUnwrap(affiliate?.sales)
        XCTAssertFalse(sales.isEmpty)
        XCTAssertEqual(affiliate?.earnedPoints, sales.filter { !$0.reversed }.reduce(0) { $0 + $1.points })
        XCTAssertEqual(affiliate?.heldPoints, rewards.held)
        XCTAssertNil(affiliate?.earlier)
        let code = try await client.call(API.memberCode)
        XCTAssertEqual(code?.code, affiliate?.code)
        XCTAssertEqual(code?.joined, true)
        XCTAssertEqual(ReferralCode.productPath(handle: "linen-cushion-pair", code: code?.code), "/products/linen-cushion-pair?ref=\(rewards.code)")
        XCTAssertEqual(ReferralCode.productPath(handle: "linen-cushion-pair", code: nil), "/products/linen-cushion-pair")
        let standing = try await client.call(API.standingOrders)
        XCTAssertTrue(standing.isEmpty)
    }

    func testTheFootersPages() async throws {
        let content = try XCTUnwrap(SiteContent.shared, "content.json is bundled")
        XCTAssertFalse(content.help.groups.isEmpty)
        XCTAssertEqual(content.legal.figures["days"], "\(ReferenceData.shared.rules.returnWindowDays)")
        XCTAssertNotNil(content.legal.documents["terms"])
        XCTAssertNotNil(content.legal.documents["sellers"])
        XCTAssertTrue(content.selling.documentTypes.contains("application/pdf"))

        let guides = try await client.call(API.guides)
        let guide = try await client.call(API.guide, .init(slug: try XCTUnwrap(guides.first { $0.audience == "shopper" }).slug))
        XCTAssertEqual(guide?.steps.count, guides.first { $0.slug == guide?.slug }?.stepCount)
        XCTAssertEqual(pickGuideText(.ar, en: "Return", ar: "").language, .en, "an Arabic page falls back to the English that was written")

        let list = try await client.call(API.giftList, .init(token: "3Uw_z-D7MEV5zRx9dULTA3MyjvZLZnm9"))
        XCTAssertEqual(list?.items.first?.state, "available")
        let byPhone = try await client.call(API.giftListsByPhone, .init(phone: "+96555001122"))
        XCTAssertEqual(byPhone.first?.token, list?.token)

        let found = try await client.call(API.lookupOrder, .init(reference: "NL-20261019-GNVRV", email: "noura@shop.test"))
        XCTAssertFalse(try XCTUnwrap(found).lines.isEmpty)

        let application = try await client.call(API.myApplication)
        XCTAssertNil(application)
        _ = try await client.call(API.applicationDocuments)
    }

    func testTheProductPagesPanels() async throws {
        let reviews = try await client.call(API.productReviews, .init(productId: "1", limit: 20))
        XCTAssertEqual(reviews.summary?.distribution["5"], reviews.total)
        XCTAssertTrue(reviews.items.allSatisfy { $0.photos != nil }, "the server says each review's photos, none included")
        let together = try await client.call(API.boughtTogether, .init(productId: "2", limit: 4, locale: "en"))
        XCTAssertFalse(together.isEmpty)
        let open = try await client.call(API.priceRequestsOpen, .init(variantIds: [2]))
        XCTAssertEqual(open, [2])
        let held = try await client.call(API.myPriceRequest, .init(variantId: 2))
        XCTAssertEqual(held?.state, "offered")
        _ = try await client.call(API.follows)
        _ = try await client.call(API.followers, .init(productId: "2"))
        _ = try await client.call(API.followReach)
        _ = try await client.call(API.subcategoryPictures)
        _ = try await client.call(API.subcategoryPicturesDrawable)
        _ = try await client.call(API.bundles, .init(variantId: "2"))
        let fit = try await client.call(API.fit, .init(productId: "10"))
        XCTAssertEqual(fit.tendency, "runsSmall", "four returns all too small is a tendency")
    }

    func testTheSizeGuideShowsItsWorking() {
        let chart = SizeChart(axis: "Size", measures: ["chest"], rows: [
            .init(size: "S", ranges: ["chest": [86, 91]]),
            .init(size: "M", ranges: ["chest": [92, 97]]),
            .init(size: "L", ranges: ["chest": [98, 104]]),
        ])
        XCTAssertEqual(SizeAnswer.recommend(chart, measurements: ["chest": 94]).size, "M")
        XCTAssertEqual(SizeAnswer.recommend(chart, measurements: [:]), .nothingToCompare)
        XCTAssertEqual(SizeAnswer.recommend(chart, measurements: ["chest": 70]), .belowChart)
        XCTAssertEqual(SizeAnswer.recommend(chart, measurements: ["chest": 120]), .aboveChart)
        // Between sizes it takes the nearer, and on a tie the larger: a little loose is worn.
        XCTAssertEqual(SizeAnswer.recommend(chart, measurements: ["chest": 91.5]).size, "M")
        let runsSmall = FitFeedback(tooSmall: 4, tooLarge: 0)
        XCTAssertEqual(runsSmall.advice(chart, answer: SizeAnswer.recommend(chart, measurements: ["chest": 96])), "L")
        XCTAssertNil(runsSmall.advice(chart, answer: SizeAnswer.recommend(chart, measurements: ["chest": 92])))
    }

    /// `sizeFromPurchases` and `sizeOnChart`, the TypeScript's own cases.
    func testTheShoppersOwnPurchasesSuggestASize() {
        let shirts = SizeChart(axis: "Size", measures: ["chest"], rows: [
            .init(size: "S", ranges: ["chest": [86, 91]]),
            .init(size: "M", ranges: ["chest": [92, 97]]),
            .init(size: "L", ranges: ["chest": [98, 103]]),
            .init(size: "XL", ranges: ["chest": [104, 109]]),
        ])
        func day(_ text: String) -> Date { ISO8601DateFormatter().date(from: text + "T00:00:00Z")! }
        XCTAssertEqual(shirts.size(named: "M"), "M")
        XCTAssertEqual(shirts.size(named: "Navy / xl"), "XL")
        XCTAssertNil(shirts.size(named: "Large"))
        XCTAssertNil(shirts.size(named: nil))
        XCTAssertEqual(shirts.fromPurchases([
            .init(variantTitle: "M", outcome: "kept", at: day("2026-05-01")),
            .init(variantTitle: "White / M", outcome: "kept", at: day("2026-07-01")),
            .init(variantTitle: "L", outcome: "kept", at: day("2026-02-01")),
        ]), PurchaseSuggestion(size: "M", kept: 2, tooSmall: 0, tooLarge: 0))
        XCTAssertEqual(shirts.fromPurchases([.init(variantTitle: "S", outcome: "tooSmall", at: day("2026-05-01"))]),
                       PurchaseSuggestion(size: "M", kept: 0, tooSmall: 1, tooLarge: 0))
        XCTAssertEqual(shirts.fromPurchases([.init(variantTitle: "XL", outcome: "tooLarge", at: day("2026-05-01"))]),
                       PurchaseSuggestion(size: "L", kept: 0, tooSmall: 0, tooLarge: 1))
        XCTAssertNil(shirts.fromPurchases([.init(variantTitle: "XL", outcome: "tooSmall", at: day("2026-05-01"))]), "nothing above the largest")
        XCTAssertEqual(shirts.fromPurchases([
            .init(variantTitle: "M", outcome: "kept", at: day("2026-01-01")),
            .init(variantTitle: "L", outcome: "kept", at: day("2026-09-01")),
        ])?.size, "L", "a tie goes to the most recent")
        XCTAssertNil(shirts.fromPurchases([.init(variantTitle: "42", outcome: "kept", at: day("2026-01-01"))]))
        XCTAssertNil(shirts.fromPurchases([]))
    }

    func testALinkOnTheSiteOpensItsScreen() {
        XCTAssertEqual(Route.from(link: "/help"), .helpCentre)
        XCTAssertEqual(Route.from(link: "/seller-agreement"), .legal(.sellers))
        XCTAssertEqual(Route.from(link: "/guides/how-to-return-an-item"), .guide(slug: "how-to-return-an-item"))
        XCTAssertEqual(Route.from(link: "/gifts/abc12345"), .gift(token: "abc12345"))
        XCTAssertEqual(Route.from(link: "/account/orders?order=NL-1"), .order(reference: "NL-1"))
        // NetLet points are the Wallet, and their old address opens it; Payment
        // methods is a page of its own again, under Addresses (on the owner's word).
        XCTAssertEqual(Route.from(link: "/account/wallet"), .wallet)
        XCTAssertEqual(Route.from(link: "/account/rewards"), .wallet)
        XCTAssertEqual(Route.from(link: "/account/payments"), .payments)
        // Saved items and wishlists are one page: the wishlists are its second tab.
        XCTAssertEqual(Route.from(link: "/saved"), .saved)
        XCTAssertEqual(Route.from(link: "/saved?tab=wishlists"), .wishlists)
        XCTAssertEqual(Route.from(link: "/account/wishlists"), .wishlists)
        // The bag reminder's link: a notice the app drew as a card that did nothing.
        XCTAssertEqual(Route.from(link: "/cart"), .tab(.cart))
        XCTAssertEqual(Route.from(link: "/categories"), .tab(.categories))
        XCTAssertEqual(Route.from(link: "/"), .tab(.home))
        XCTAssertEqual(Route.from(link: "/account"), .tab(.account))
        // The shopper–store messages went on the owner's word; an old link opens nothing.
        XCTAssertNil(Route.from(link: "/account/messages"))
        XCTAssertEqual(Route.from(link: "/products/basmati-rice-5kg"), .product(handle: "basmati-rice-5kg"))
        XCTAssertEqual(Route.from(link: "/category/all"), .department(slug: nil))
        XCTAssertEqual(Route.from(link: "/category/style?q=shirt"), .search(query: "shirt", department: "style"))
        // A subcategory is its department narrowed — the Categories page's chips.
        XCTAssertEqual(Route.from(link: "/category/electronics?sub=audio"), .subcategory(department: "electronics", sub: "audio"))
        // Grocery's old address is the whole shop: no Grocery page in the app.
        XCTAssertEqual(Route.from(link: "/category/grocery"), .department(slug: nil))
        XCTAssertEqual(Route.from(link: "/category/grocery?sub=pantry"), .department(slug: nil))
        XCTAssertEqual(Route.from(link: "/category/all?sub=pantry"), .department(slug: nil))
        XCTAssertEqual(Route.from(link: "/search?q=kettle"), .search(query: "kettle"))
        XCTAssertNil(Route.from(link: "/somewhere/else"))
    }

    func testThePortal() async throws {
        let actor = try await client.call(API.portalIdentity, .init())
        XCTAssertEqual(actor.kind, "vendor")
        XCTAssertTrue(actor.inPortal)
        let counts = try await client.call(API.portalCounts, .init())
        XCTAssertGreaterThan(counts.published, 0)
        let health = try await client.call(API.storeHealth, .init())
        XCTAssertEqual(health?.components.map(\.key), ["catalog", "stock", "compliance", "rating"])
        let sales = try await client.call(API.sales)
        XCTAssertEqual(sales.daily.count, 30, "a bar for each of the last thirty Kuwaiti days")
        XCTAssertNotNil(sales.periods["week"])
        let waiting = try await client.call(API.offersWaiting, .init(vendorId: actor.vendorId))
        XCTAssertEqual(waiting, 0)
        let page = try await client.call(API.sellerProducts, .init(vendorId: actor.vendorId, page: 1, pageSize: 30))
        XCTAssertGreaterThanOrEqual(page.total, page.rows.count)
        XCTAssertNotNil(page.rows.first?.vendorName)
        XCTAssertNotNil(page.rows.first?.cover, "a row is drawn with its first still picture")
        let check = try await client.call(API.deletionCheck, .init(id: page.rows[0].id))
        XCTAssertEqual(check.id, page.rows[0].id)
        XCTAssertTrue(check.blockers.isEmpty)
    }

    func testTheSellersDesk() async throws {
        let orders = try await client.call(API.deskOrders, .init(page: 1))
        XCTAssertFalse(orders.rows.isEmpty)
        // Where each order stands, and how many are in each stage (`sellerDesk.ts`).
        XCTAssertEqual(orders.counts?["all"], orders.total)
        XCTAssertEqual(orders.rows.first?.stage, "toDo")
        XCTAssertEqual(orders.rows.first?.toPack, 2)
        // What is in it (`deskPreview`): the items by the names the order
        // froze, and the name it goes to. Only the order whose lines were
        // recorded carries them; a row from before the preview has none.
        XCTAssertEqual(orders.rows.first?.preview?.map(\.title), ["Linen shirt", "Wireless earbuds"])
        XCTAssertEqual(orders.rows.first?.preview?.map(\.quantity), [1, 1])
        XCTAssertEqual(orders.rows.first?.moreItems, 0)
        XCTAssertEqual(orders.rows.first?.units, 2)
        XCTAssertEqual(orders.rows.first?.deliverTo, "Fahad")
        XCTAssertNil(orders.rows.last?.preview)
        let tiles = try await client.call(API.deskCounts)
        XCTAssertEqual(tiles["toDo"], orders.counts?["toDo"])
        XCTAssertEqual(PortalPage("/admin/orders?view=toDo"), .orders(view: "toDo"))
        XCTAssertEqual(PortalPage("/admin/orders"), .orders(view: nil))
        XCTAssertEqual(PortalPage("/admin/orders?q=NL-20261129-GDW82&open=4"), .orders(view: nil, query: "NL-20261129-GDW82", open: 4))
        XCTAssertEqual(DeskStages.dialable("50001234"), "96550001234")
        XCTAssertEqual(DeskStages.dialable("+965 5000 1234"), "96550001234")
        XCTAssertNil(DeskStages.dialable("1234"))
        XCTAssertEqual(DeskStages.shown("96550001234"), "+965 5000 1234")
        // Several orders moved along at once: recorded off the server, two orders' items.
        let moved = try await client.call(API.moveOrders, .init(orderIds: [43, 42], to: "preparing"))
        XCTAssertEqual(moved.lines, 2)
        XCTAssertEqual(moved.orders, 2)
        XCTAssertTrue(moved.refused.isEmpty)
        XCTAssertTrue(DeskStages.movable("toDo") && DeskStages.movable("onTheWay"))
        XCTAssertFalse(DeskStages.movable("toCollect") || DeskStages.movable("done") || DeskStages.movable(nil))
        // A row's total, `deskTotal`'s cases: struck once an order came to nothing.
        let twelve = try XCTUnwrap(Money(amount: "12.500")), zero = try XCTUnwrap(Money(amount: "0.000")), placed = try XCTUnwrap(Money(amount: "17.500"))
        XCTAssertEqual(DeskStages.total(twelve, placed: placed).amount, twelve)
        XCTAssertFalse(DeskStages.total(twelve, placed: placed).struck)
        XCTAssertEqual(DeskStages.total(zero, placed: placed).amount, placed)
        XCTAssertTrue(DeskStages.total(zero, placed: placed).struck)
        XCTAssertFalse(DeskStages.total(zero, placed: zero).struck, "an exchange's replacement says nothing")
        XCTAssertFalse(DeskStages.total(zero, placed: nil).struck, "a server before placedTotal strikes nothing")
        let detail = try await client.call(API.deskOrder, .init(orderId: orders.rows[0].id))
        XCTAssertEqual(detail?.order.reference, orders.rows[0].reference)
        XCTAssertTrue(detail?.order.mayRecordCash == true, "a cash order still owed records its cash once")
        let risk = try await client.call(API.orderRisk, .init(ids: [41]))
        XCTAssertTrue(risk.contains { $0.flags.contains { $0.signal == "highValueCash" } })
        let moves = try await client.call(API.stockHistory, .init(limit: 30))
        XCTAssertFalse(moves.isEmpty)
        let low = try await client.call(API.lowStock, .init(page: 1))
        XCTAssertGreaterThanOrEqual(low.total, low.rows.count)
        let asks = try await client.call(API.askInbox, .init(page: 1, open: false))
        XCTAssertEqual(asks.rows.first?.askedPrice, Money(fils: 7500))
        XCTAssertEqual(asks.counts?.all, asks.total)
        XCTAssertEqual(asks.counts?.open, 0)
        let returns = try await client.call(API.deskReturns, .init(open: false))
        XCTAssertFalse(returns.isEmpty)
        let members = try await client.call(API.storeMembers, .init(vendorId: 2))
        XCTAssertEqual(members.first?.role, "owner")
        let batches = try await client.call(API.payoutBatches)
        XCTAssertTrue(batches.first?.lines.contains { $0.kind == "fee" && $0.amount.fils < 0 } == true, "a placement fee comes off the batch")
        let files = try await client.call(API.payoutFiles, .init())
        XCTAssertNotNil(files.pain001)
        let prepared = try await client.call(API.preparedPayouts, .init())
        XCTAssertEqual(prepared.unfiled, 0)
        let due = try await client.call(API.payoutsDue, .init())
        XCTAssertTrue(due.contains { $0.due.state == "due" && $0.due.window != nil })
        let history = try await client.call(API.payoutHistory, .init(page: 1))
        XCTAssertFalse(history.rows.isEmpty)
    }

    func testTheProductEditorReadsTheWholeProduct() async throws {
        let product = try await client.call(API.editableProduct, .init(id: 10))
        XCTAssertEqual(product?.variants.first?.options?["Size"], "S")
        XCTAssertEqual(product?.sizeChart?.measures, ["chest", "waist"])
        XCTAssertEqual(product?.variants.first?.step, 1)
    }

    func testTheEditorsRulesAreTheShopsOwn() throws {
        let rules = ListingRules.shared
        XCTAssertEqual(rules.fields("electronics").map(\.key), ["type", "brand", "model", "ram", "storage", "warranty"])
        let type = try XCTUnwrap(rules.fields("electronics").first)
        XCTAssertEqual(type.optionsAr?.count, type.options?.count, "the Type row offers each subcategory in both languages")
        XCTAssertEqual(type.shownOption("Mobile phones", .ar), "الهواتف")
        let existing = [
            ProductAttribute(namespace: "spec", key: "brand", label: "Brand", value: "Old"),
            ProductAttribute(namespace: "spec", key: "colourway", label: "Colourway", value: "Teal"),
            ProductAttribute(namespace: "reviews", key: "score", label: "Score", value: "4.5"),
        ]
        let merged = rules.mergeAttributes(existing, departmentSlug: "electronics", values: ["brand": "Acme", "ram": " "])
        XCTAssertEqual(merged.first?.namespace, "reviews", "the review score stays where it was")
        XCTAssertTrue(merged.contains { $0.key == "brand" && $0.value == "Acme" })
        XCTAssertFalse(merged.contains { $0.key == "ram" }, "a blank clears its row rather than storing nothing")
        XCTAssertTrue(merged.contains { $0.key == "colourway" }, "a row the schema does not know is kept")
        // The condition is its own control's (`Shared/commerce/condition.ts`):
        // a spec save keeps it, the free-form rows never list it, and no
        // shopper reads it as a specification.
        let refurbished = existing + [ProductAttribute.refurbished]
        XCTAssertFalse(rules.freeFormRows(refurbished, departmentSlug: "electronics").contains(where: \.isConditionRow))
        let kept = rules.mergeAttributes(refurbished, departmentSlug: "electronics", values: ["brand": "Acme"])
        XCTAssertEqual(kept.filter(\.isConditionRow).count, 1, "a spec save keeps the condition, once")

        XCTAssertEqual(rules.optionProblem([.init(name: "Size", value: "")]), "admin.optionHalf")
        XCTAssertEqual(rules.optionProblem([.init(name: "Colour", value: "Red"), .init(name: "colour", value: "Blue")]), "admin.optionDuplicate")
        XCTAssertNil(rules.optionProblem([.init(name: "", value: ""), .init(name: "Size", value: "M")]))
        XCTAssertEqual(rules.optionsRecord([.init(name: " Size ", value: "M "), .init(name: "", value: "")]), ["Size": "M"])
        XCTAssertTrue(ListingRules.optionsDistinguish([["Size": "S"], ["Size": "M"]]))
        XCTAssertFalse(ListingRules.optionsDistinguish([["Size": "S"], ["Size": "S"]]))

        // The gallery's own rule (`galleryProblems`), on the TypeScript's cases.
        XCTAssertNil(ListingRules.photoUrlProblem("https://example.test/a.jpg"))
        XCTAssertNil(ListingRules.photoUrlProblem("/media/abcdefghijklmnop.webp"))
        XCTAssertEqual(ListingRules.photoUrlProblem("javascript:alert(1)"), "admin.newPhotoUrl")
        XCTAssertEqual(ListingRules.photoUrlProblem("ftp://example.test/a.jpg"), "admin.newPhotoUrl")
        let gallery = ListingRules.galleryProblems([
            (url: "https://example.test/a.jpg", kind: "image", posterUrl: ""), (url: "ftp://example.test/b.jpg", kind: "image", posterUrl: ""),
            (url: "  ", kind: "image", posterUrl: ""), (url: "/media/abcdefghijklmnop.webp", kind: "video", posterUrl: "javascript:alert(1)"),
        ], maxPhotos: 12)
        XCTAssertEqual(gallery.url, [nil, "admin.newPhotoUrl", nil, nil])
        XCTAssertEqual(gallery.poster, [nil, nil, nil, "admin.newPhotoUrl"])
        XCTAssertNil(gallery.count)
        let thirteen: [(url: String, kind: String, posterUrl: String)] = (0...12).map { (url: "https://example.test/\($0).jpg", kind: "image", posterUrl: "") }
        XCTAssertEqual(ListingRules.galleryProblems(thirteen, maxPhotos: 12).count, "admin.galleryTooMany")
        var twelveAndABlank: [(url: String, kind: String, posterUrl: String)] = Array(thirteen.prefix(12))
        twelveAndABlank.append((url: "", kind: "image", posterUrl: ""))
        XCTAssertNil(ListingRules.galleryProblems(twelveAndABlank, maxPhotos: 12).count)

        // A box holds what the server takes, counted as the server counts it.
        XCTAssertEqual(TextLimit.held("lamp", to: 10), "lamp")
        XCTAssertEqual(TextLimit.held(String(repeating: "x", count: 300), to: 255).count, 255)
        XCTAssertEqual(TextLimit.held("ab😀", to: 3), "ab", "an emoji is two units, and is never cut in half")
        XCTAssertEqual(TextLimit.held("ab😀", to: 4), "ab😀")

        // A number pad's box takes an Arabic keyboard's digits (`typedDigits` on the web).
        XCTAssertEqual(NumberPad.latin("١٢٫٥٠٠"), "12.500")
        XCTAssertEqual(NumberPad.latin("۴۵"), "45")
        XCTAssertEqual(NumberPad.latin("12.5"), "12.5")

        // Tags (`tagsProblem`), on the TypeScript's cases.
        XCTAssertNil(ListingRules.tagsProblem("lamp, brass"))
        XCTAssertNil(ListingRules.tagsProblem(String(repeating: "x", count: 60)))
        XCTAssertEqual(ListingRules.tagsProblem(String(repeating: "x", count: 61))?.key, "admin.tagTooLong")
        XCTAssertNil(ListingRules.tagsProblem((0..<40).map { "t\($0)" }.joined(separator: ",")))
        XCTAssertEqual(ListingRules.tagsProblem((0..<41).map { "t\($0)" }.joined(separator: ","))?.key, "admin.tooManyTags")

        // A variant's Save (`variantProblems`), on the TypeScript's cases.
        func variant(title: String = "Black", sku: String = "LMP-1", price: String = "12.500", was: String = "", preorder: String = "0", held: Bool = false) -> [String: String] {
            ListingRules.variantProblems(title: title, sku: sku, price: price, compareAt: was, preorder: preorder, held: held)
        }
        XCTAssertEqual(variant(), [:])
        XCTAssertEqual(variant(title: "  ")["title"], "admin.variantNeedName")
        XCTAssertEqual(variant(sku: String(repeating: "x", count: 121))["sku"], "admin.newTooLong")
        XCTAssertEqual(variant(price: "")["price"], "admin.newPriceRequired")
        XCTAssertEqual(variant(price: "12,5")["price"], "admin.newPriceShape")
        XCTAssertNil(variant(price: "0.000")["price"], "zero is a draft's price; publishing refuses it")
        XCTAssertEqual(variant(was: "abc")["compareAtPrice"], "admin.newPriceShape")
        XCTAssertEqual(variant(preorder: "1.5")["preorderStock"], "admin.newStockShape")
        XCTAssertEqual(variant(preorder: "")["preorderStock"], "admin.newStockShape")
        XCTAssertEqual(variant(preorder: "3", held: true)["preorderStock"], "fulfilment.noPreorder")

        XCTAssertEqual(ListingRules.stockMoveProblem(0, reason: "correction"), "stock.zeroChange")
        XCTAssertEqual(ListingRules.stockMoveProblem(-1, reason: "received"), "stock.wrongDirection")
        XCTAssertNil(ListingRules.stockMoveProblem(-2, reason: "correction"))

        XCTAssertTrue(rules.isValidMeasure(unit: "g", step: 250))
        XCTAssertFalse(rules.isValidMeasure(unit: "g", step: 0.5), "half a gram would put the float back in")
        XCTAssertFalse(rules.isValidMeasure(unit: "each", step: 2))
        let perKilo = rules.unitPrice(Money(fils: 600), unit: "g", step: 250)
        XCTAssertEqual(perKilo?.price, Money(fils: 2400))
        XCTAssertEqual(perKilo?.unit, "kg")
        XCTAssertNil(rules.unitPrice(Money(fils: 600), unit: "each", step: 1), "a counted product's unit price is just its price")
        // `measureOf`: grams under a kilo, kilos from one up, never a float in the label.
        XCTAssertEqual(rules.measureOf(unit: "g", step: 250, quantity: 3)?.value, 750)
        XCTAssertEqual(rules.measureOf(unit: "g", step: 250, quantity: 3)?.unit, "g")
        XCTAssertEqual(rules.measureOf(unit: "g", step: 250, quantity: 6)?.value, 1.5)
        XCTAssertEqual(rules.measureOf(unit: "g", step: 250, quantity: 6)?.unit, "kg")
        XCTAssertNil(rules.measureOf(unit: "each", step: 1, quantity: 4), "a count says itself")
        XCTAssertEqual(UnitWording.number(1.5), "1.5")
        XCTAssertEqual(UnitWording.number(800), "800")
        XCTAssertEqual(UnitWording.number(1.25), "1.25")

        XCTAssertEqual(rules.vehicle(forSizeClass: "large"), "van")
        XCTAssertEqual(memberPriceProblem(list: Money(fils: 10_000), member: "10.000"), "membership.priceNotBelow")
        XCTAssertEqual(memberPriceProblem(list: Money(fils: 10_000), member: "0"), "membership.priceZero")
        XCTAssertNil(memberPriceProblem(list: Money(fils: 10_000), member: ""))

        let good = SizeChart(axis: "Size", measures: ["chest"], rows: [.init(size: "S", ranges: ["chest": [86, 91]])])
        XCTAssertNil(rules.chartProblem(good))
        let backwards = SizeChart(axis: "Size", measures: ["chest"], rows: [.init(size: "S", ranges: ["chest": [91, 86]])])
        XCTAssertEqual(rules.chartProblem(backwards), "sizeGuide.badRange")
        XCTAssertEqual(PortalPage("/admin/products/12"), .product(12))
        XCTAssertEqual(PortalPage("/admin/products/new?vendor=3"), .newProduct(vendorId: 3))
    }

    func testAnEmptiedBoxIsSentAsNull() throws {
        let input = API.ProductSpeed(productId: 4, speed: OrNull(nil))
        XCTAssertEqual(try TRPCClient.encodeInput(input), #"{"json":{"productId":4,"speed":null}}"#)
        let untouched = API.VariantInput(productId: 4, title: "M", price: "1.000")
        XCTAssertFalse(try TRPCClient.encodeInput(untouched).contains("sku"), "a field not given is left alone")
    }

    func testTheWarehouseAndPlacementsDecode() async throws {
        let board = try await client.call(API.dispatchBoard, .init(state: "waiting"))
        XCTAssertFalse(board.parcels.isEmpty)
        XCTAssertEqual(board.parcels.first?.courierMoves, ["shipped"], "a parcel being prepared is collected next")
        XCTAssertNotNil(board.parcels.first?.collectFrom, "NetLet's shelf names the centre to collect from")
        let companies = try await client.call(API.deliveryCompanies)
        XCTAssertEqual(companies.map(\.name), ["Desert Express", "Fast Riders", "Gulf Couriers"], "the companies in the order the server lists them")
        _ = try await client.call(API.deliveryScores)
        _ = try await client.call(API.claimLedger)
        _ = try await client.call(API.damageClaims, .init(status: "open"))
        let open = try await client.call(API.fulfilmentOpen)
        XCTAssertTrue(open)
        let centres = try await client.call(API.centres)
        XCTAssertEqual(centres.first?.packFeePerUnit, "0.250")
        _ = try await client.call(API.sendable, .init(query: ""))
        let held = try await client.call(API.heldStock, .init(page: 1))
        XCTAssertEqual(held.rows.first?.centreName, "Shuwaikh centre")
        let shipments = try await client.call(API.shipments, .init(page: 1))
        XCTAssertNil(shipments.rows.first?.note, "a note that was never written is no note")
        _ = try await client.call(API.packingCharges, .init(page: 1))
        let picks = try await client.call(API.pickList)
        XCTAssertFalse(picks.orders.isEmpty)
        let ads = try await client.call(API.adBookings, .init(page: 1))
        XCTAssertEqual(ads.rows.first?.banner?.permit, "valid")
        let bundles = try await client.call(API.bundleRows)
        XCTAssertEqual(bundles.count, 0)
    }

    func testASpreadsheetIsReadOnThePhoneFirst() {
        let csv = "\u{FEFF}Name,Price,Qty,SKU,Description\r\n"
            + "Brass lamp,24.500,12,LAMP-01,\"A warm lamp, for a side table\"\r\n"
            + ",3.000,1,,\r\n"
            + "Kettle,free,1,,\r\n"
            + "Second lamp,20,2,lamp-01,\r\n"
            + "Basmati rice 5kg,4.750,,,\r\n"
        let plan = UploadPlan.plan(csv)
        XCTAssertEqual(plan.products.map(\.title), ["Brass lamp", "Basmati rice 5kg"])
        XCTAssertEqual(plan.products.first?.description, "A warm lamp, for a side table", "a quoted comma is part of the field")
        XCTAssertEqual(plan.problems.map(\.reason), ["bulk.noTitle", "bulk.badPrice", "bulk.duplicateSku"])
        XCTAssertEqual(plan.problems.map(\.line), [3, 4, 5])
        XCTAssertEqual(plan.products.last?.category, "Grocery", "rice is guessed into the grocery department")
        XCTAssertTrue(plan.products.last?.categoryGuessed == true)
        XCTAssertEqual(plan.products.last?.stock, 0, "an empty stock is none")
        XCTAssertEqual(UploadPlan.plan("title\nOnly a title").problems.first?.reason, "bulk.missingColumns")
        XCTAssertFalse(WarehouseRules.shared.upload.template.isEmpty)
    }

    /// The files `bulkUpload.test.ts` reads as "an awkward file", read the same
    /// way on the phone: each failed on the parser before them.
    func testAnAwkwardSpreadsheetIsReadAsTheWebsiteReadsIt() {
        // An inch mark nobody quoted no longer swallows every row after it.
        let inches = UploadPlan.plan("title,price,stock\nSamsung 27\" monitor,49.900,5\nDesk lamp,12.500,3\nKettle,8.000,2\n")
        XCTAssertEqual(inches.problems, [])
        XCTAssertEqual(inches.products.map(\.title), ["Samsung 27\" monitor", "Desk lamp", "Kettle"])
        XCTAssertEqual(UploadPlan.parseCsv("title,description\nLamp, \"Warm, brass\"")[1], ["Lamp", "Warm, brass"])
        // A row keeps the spreadsheet's number after a blank row.
        let gap = UploadPlan.plan("title,price\nLamp,12.500\n\nKettle,\n")
        XCTAssertEqual(gap.problems, [UploadPlan.Problem(line: 4, reason: "bulk.badPrice")])
        // Semicolons and tabs, and a semicolon inside a comma file's name.
        let semicolons = UploadPlan.plan("title;price;description\nDesk lamp;12.500;\"Warm; brass\"\n")
        XCTAssertEqual(semicolons.products.first?.description, "Warm; brass")
        XCTAssertEqual(UploadPlan.plan("title\tprice\tstock\nDesk lamp\t12.500\t3\n").products.first?.stock, 3)
        XCTAssertEqual(UploadPlan.plan("title,price\nLamp; brass,12.500\n").products.first?.title, "Lamp; brass")
        // Digits typed on an Arabic keyboard.
        let arabic = UploadPlan.plan("title,price,compareAtPrice,stock\nمصباح,١٢٫٥٠٠,۱۵٫۰۰۰,٣\n")
        XCTAssertEqual(arabic.products.first?.price, "12.500")
        XCTAssertEqual(arabic.products.first?.compareAtPrice, "15.000")
        XCTAssertEqual(arabic.products.first?.stock, 3)
        // A row over the server's limits is named, not sent.
        let limits = WarehouseRules.shared.upload.limits
        XCTAssertEqual(limits.title, 255, "portal.json carries BULK_LIMITS")
        let long = { (count: Int) in String(repeating: "x", count: count) }
        let big = UploadPlan.plan([
            "title,sku,price,stock,description,imageUrl",
            "\(long(limits.title + 1)),,1.000,1,,",
            "Lamp,\(long(limits.sku + 1)),1.000,1,,",
            "Lamp 2,,1.000,\(limits.stock + 1),,",
            "Lamp 3,,1.000,1,\(long(limits.description + 1)),",
            "Lamp 4,,1.000,1,,https://example.test/\(long(limits.imageUrl))",
            "\(long(limits.title)),\(long(limits.sku)),1.000,\(limits.stock),\(long(limits.description)),",
        ].joined(separator: "\n"))
        XCTAssertEqual(big.problems.map(\.reason), ["bulk.longTitle", "bulk.longSku", "bulk.stockTooHigh", "bulk.longDescription", "bulk.longImage"])
        XCTAssertEqual(big.problems.map(\.line), [2, 3, 4, 5, 6])
        XCTAssertEqual(big.products.map(\.line), [7])
        let department = UploadPlan.plan("title,price,category\nWireless Headphones,10.000,\(long(limits.category + 1))\n")
        XCTAssertEqual(department.products.first?.category, "Electronics")
        XCTAssertEqual(department.products.first?.categoryGuessed, true)
    }

    func testWarehouseAndBannerRules() {
        let rules = WarehouseRules.shared
        XCTAssertEqual(rules.inboundProblem([]), "fulfilment.noLines")
        XCTAssertEqual(rules.inboundProblem([(variantId: 1, quantity: 0)]), "fulfilment.badQuantity")
        XCTAssertEqual(rules.inboundProblem([(variantId: 1, quantity: 2), (variantId: 1, quantity: 3)]), "fulfilment.duplicateLine")
        XCTAssertNil(rules.inboundProblem([(variantId: 1, quantity: 2)]))
        XCTAssertEqual(rules.headlineProblem("  ", required: true), "ads.bannerNeedsHeadline")
        XCTAssertNil(rules.headlineProblem("", required: false))
        XCTAssertEqual(rules.headlineProblem("Call 99887766 today", required: true), "ads.bannerContact", "a phone number on the front page is refused")
        XCTAssertEqual(AdWords.approvalStart("2026-10-01", today: "2026-10-05"), "2026-10-05")
        XCTAssertEqual(AdWords.addDays("2026-10-30", 3), "2026-11-02")
        XCTAssertEqual(PortalPage("/admin/import"), .importProducts)
        XCTAssertEqual(PortalPage("/admin/fulfilment"), .fulfilment)
    }

    /// A placement's run is counted in whole days whatever zone the phone is
    /// set to. New York keeps summer time: it began on 8 March 2026 and ended
    /// on 1 November, and a calendar in the phone's zone made the first run
    /// end a day early and counted the second a day short.
    func testARunIsCountedInWholeDaysOnAPhoneThatKeepsSummerTime() {
        let before = NSTimeZone.default
        NSTimeZone.default = TimeZone(identifier: "America/New_York")!
        defer { NSTimeZone.default = before }
        let took = Calendar(identifier: .gregorian).timeZone.identifier == "America/New_York"
        print("TEST-NOTE summer time: the phone's zone was taken by a new calendar: \(took)")
        XCTAssertEqual(AdWords.addDays("2026-03-07", 2), "2026-03-09")
        XCTAssertEqual(AdWords.addDays("2026-03-09", -2), "2026-03-07")
        XCTAssertEqual(AdWords.daysInclusive("2026-10-31", "2026-11-02"), 3)
        XCTAssertEqual(AdWords.daysInclusive("2026-03-07", "2026-03-09"), 3)
        XCTAssertEqual(AdWords.addDays("2026-10-30", 3), "2026-11-02")
    }

    func testALineMovesOnlyWhereTheServerWouldTakeIt() {
        let rules = PortalRules.shared
        XCTAssertEqual(rules.nextStates("returned"), [], "a returned line is over")
        XCTAssertEqual(rules.nextStates("cancelled"), ["pending"], "a cancelled line can only be restored")
        XCTAssertFalse(rules.nextStates("pending").contains("returned"), "returning is the return's, never a button")
        XCTAssertEqual(PortalPage("/admin/support/3"), .supportThread(3))
        XCTAssertEqual(PortalPage("/admin/payouts"), .payouts)
    }

    func testThePortalOffersWhatThePersonMayUse() {
        let rules = PortalRules.shared
        let owner = SellerIdentity(kind: "vendor", userId: 5, vendorId: 2, role: "owner")
        let staff = SellerIdentity(kind: "vendor", userId: 6, vendorId: 2, role: "staff")
        let admin = SellerIdentity(kind: "admin", userId: 1, vendorId: nil, role: nil)
        let courier = SellerIdentity(kind: "courier", userId: 7, vendorId: nil, role: nil, courierId: 1)
        XCTAssertTrue(rules.can(owner, "product.edit", vendorId: 2))
        XCTAssertFalse(rules.can(owner, "product.edit", vendorId: 3), "a store's people reach their own store and nothing else")
        XCTAssertFalse(rules.can(owner, "vendor.setCommission", vendorId: 2), "commission is outside a vendor's control at any rank")
        XCTAssertTrue(rules.can(staff, "stock.adjust", vendorId: 2))
        XCTAssertFalse(rules.can(staff, "product.publish", vendorId: 2), "staff move stock and publish nothing")
        XCTAssertTrue(rules.can(admin, "platform.manageUsers"))
        // Which devices carry an administrator's rights is the owner's alone.
        XCTAssertFalse(rules.can(admin, "platform.devices"))
        XCTAssertTrue(rules.can(SellerIdentity(kind: "admin", userId: 1, vendorId: nil, role: nil, owner: true), "platform.devices"))
        XCTAssertEqual(PortalPage("/admin/devices"), .devices)
        // A member of NetLet's team reaches what their role's areas open (`areasAllow`).
        let hr = SellerIdentity(kind: "admin", userId: 3, vendorId: nil, role: nil,
                                team: TeamSeat(roleId: 3, slug: "hr", name: nil, nameAr: nil, areas: ["team"]))
        let finance = SellerIdentity(kind: "admin", userId: 4, vendorId: nil, role: nil,
                                     team: TeamSeat(roleId: 2, slug: "finance", name: nil, nameAr: nil, areas: ["money", "orders"]))
        XCTAssertTrue(rules.can(hr, "team.manage"))
        XCTAssertFalse(rules.can(hr, "finance.view"))
        XCTAssertFalse(rules.can(hr, "platform.manageUsers"), "making a full administrator is a full administrator's alone")
        XCTAssertTrue(rules.can(finance, "finance.view"))
        XCTAssertTrue(rules.can(finance, "orders.view"))
        XCTAssertFalse(rules.can(finance, "product.edit"))
        XCTAssertFalse(rules.can(SellerIdentity(kind: "admin", userId: 1, vendorId: nil, role: nil, owner: true,
                                                team: TeamSeat(roleId: 1, slug: "manager", name: nil, nameAr: nil, areas: ["catalogue"])),
                                 "platform.devices"), "the owner's Devices page is never a team member's")
        XCTAssertEqual(PortalPage("/admin/staff"), .staff)
        XCTAssertEqual(rules.team?.readyOrder.first, "manager")
        XCTAssertEqual(rules.team?.ready["hr"], ["team"])
        XCTAssertTrue(rules.can(courier, "delivery.view"))
        XCTAssertFalse(rules.can(courier, "product.view"))
        XCTAssertTrue(rules.menu(for: owner).flatMap(\.links).contains { $0.href == "/admin/products" })
        XCTAssertFalse(rules.menu(for: courier).flatMap(\.links).contains { $0.href == "/admin/products" })
        XCTAssertTrue(rules.menu(for: admin).flatMap(\.links).allSatisfy { PortalPage.draws($0.href) }, "the menu offers only pages the app draws")
        /* A store's own team and papers are for its people; an administrator
           works them on the store's page (`storeOnly`, the owner's word). */
        let adminLinks = rules.menu(for: admin).flatMap(\.links).map(\.href)
        XCTAssertFalse(adminLinks.contains("/admin/team"))
        XCTAssertFalse(adminLinks.contains("/admin/store-documents"))
        XCTAssertTrue(adminLinks.contains("/admin/vendors"))
        XCTAssertTrue(rules.menu(for: owner).flatMap(\.links).contains { $0.href == "/admin/team" })
        XCTAssertTrue(rules.menu(for: owner).flatMap(\.links).contains { $0.href == "/admin/store-documents" })
        XCTAssertEqual(PortalPage("/admin/products?vendor=4"), .products(vendorId: 4))
        XCTAssertEqual(PortalPage("/admin/products/new"), .newProduct(vendorId: nil))
        XCTAssertNil(PortalPage("/account"))
        XCTAssertEqual(Route.from(link: "/admin/products?vendor=4"), .portal("/admin/products?vendor=4"))
    }

    func testTheShopperVariantIsSignedInAndFallsBackElsewhere() async throws {
        let shopper = TRPCClient(configuration: client.configuration, transport: DemoTransport(variant: "shopper"))
        let user = try await shopper.call(API.me)
        XCTAssertEqual(user?.firstName, "Noura")
        let products = try await shopper.call(API.products, .init(first: 24))
        XCTAssertFalse(products.isEmpty, "a procedure with no variant answers from the shared recording")
    }

    func testNetLetsOwnDesksDecode() async throws {
        let overview = try await client.call(API.subscriptionOverview)
        XCTAssertFalse(overview.scheduled)
        let trail = try await client.call(API.auditTrail, .init(limit: 100))
        XCTAssertFalse(trail.isEmpty)
        XCTAssertEqual(trail.first { $0.action == "guide.delete" }?.change?.field, "status", "a deleted guide says what it was")
        /* The trail a page at a time, counted, and its values in the page's
           words: "draft → published" read in English on the Arabic trail. */
        let paged = try await client.call(API.auditPage, .init(area: "settings", page: 1))
        XCTAssertFalse(paged.rows.isEmpty)
        XCTAssertGreaterThanOrEqual(paged.total, paged.rows.count)
        XCTAssertEqual(PortalRules.shared.auditAreas, ["products", "stores", "orders", "money", "people", "settings"])
        /* The products list's orders, the first the server's default, each with its words. */
        let sorts = try XCTUnwrap(PortalRules.shared.productSorts)
        XCTAssertEqual(sorts.first, "updated")
        XCTAssertTrue(sorts.contains("priceLow") && sorts.contains("stockLow"))
        XCTAssertTrue(sorts.allSatisfy { Phrasebook.shared.has("admin.productSort.\($0)") })
        func words(_ language: Language, _ field: String, _ value: AuditValue?, _ action: String, _ subject: String?) -> String {
            AuditWords.shown(field, value, action: action, subjectType: subject, language: language,
                             has: { Phrasebook.shared.has($0) }, t: { Phrasebook.shared.text($0, language: language) })
        }
        XCTAssertEqual(words(.ar, "status", .text("published"), "guide.setStatus", "guide"), Phrasebook.shared.text("status.published", language: .ar))
        XCTAssertEqual(words(.en, "status", .text("suspended"), "vendor.setStatus", "vendor"), Phrasebook.shared.text("vendorStatus.suspended", language: .en))
        XCTAssertEqual(words(.ar, "status", .text("live"), "product.catalogue.add", "product"), Phrasebook.shared.text("catalogue.statusLive", language: .ar))
        XCTAssertEqual(words(.en, "status", .text("payment"), "sponsor.approve", "placement"), Phrasebook.shared.text("sponsor.statePayment", language: .en))
        XCTAssertEqual(words(.ar, "status", .text("hidden"), "occasion.setStatus", "occasion"), Phrasebook.shared.text("occasions.status.hidden", language: .ar))
        XCTAssertEqual(words(.ar, "role", .text("user"), "user.setAdmin", "user"), Phrasebook.shared.text("admin.auditRoleShopper", language: .ar))
        XCTAssertEqual(words(.en, "commissionPercent", .text("12.50"), "vendor.setCommission", "vendor"), "12.5%")
        XCTAssertEqual(words(.en, "status", .nothing, "guide.setStatus", "guide"), "—")
        XCTAssertEqual(words(.en, "status", .text("mystery"), "product.setStatus", "product"), "mystery")
        XCTAssertTrue(words(.en, "price", .text("12.5"), "product.priceChange", "product").contains("12.500"))
        XCTAssertEqual(PortalPage("/admin/audit?vendor=3"), .audit(vendorId: 3))
        let changes = try await client.call(API.sellerChanges, .init(limit: 100))
        XCTAssertEqual(changes.rows.first?.actorRole, "owner")
        let switches = try await client.call(API.featureSwitches)
        XCTAssertTrue(switches.contains { $0.key == "ai" })
        XCTAssertTrue(switches.allSatisfy { Phrasebook.shared.has(FeatureWords.name($0.key)) && Phrasebook.shared.has(FeatureWords.whenOff($0.key)) },
                      "every switch the server lists has its words")
        XCTAssertNotNil(switches.first { $0.why != nil }?.why?.reason)
        let people = try await client.call(API.people, .init())
        XCTAssertEqual(people.total, people.rows.count)
        XCTAssertTrue(people.rows.contains { $0.role == "admin" })
        XCTAssertTrue(people.rows.contains { !$0.vendors.isEmpty })
        let applications = try await client.call(API.pendingApplications, .init(status: "submitted"))
        let application = try XCTUnwrap(applications.rows.first)
        XCTAssertEqual(application.missing(currentAgreement: application.agreementVersion ?? ""), [], "a complete application lacks nothing")
        let papers = try await client.call(API.reviewerDocuments, .init(applicationId: application.id))
        XCTAssertFalse(papers.isEmpty)
        let flags = try await client.call(API.reviewFlags, .init(ids: [1, 2, 3, 4, 5]))
        XCTAssertTrue(flags.contains { !$0.flags.isEmpty })
        XCTAssertTrue(flags.flatMap(\.flags).allSatisfy { Phrasebook.shared.has($0.label) })
        _ = try await client.call(API.modelReviewAvailable)
        let admin = TRPCClient(configuration: client.configuration, transport: DemoTransport(variant: "admin"))
        let identity = try await admin.call(API.sellerIdentity)
        XCTAssertEqual(identity.kind, "admin")
        XCTAssertTrue(identity.can("platform.manageUsers"))
    }

    func testTheDesksRulesAreTheWebs() throws {
        let data = Data(#"{"id":1,"action":"product.setStatus","before":{"status":"published","price":"12.500"},"after":{"status":"draft","price":"12.500"},"createdAt":"2026-10-11T20:37:36.630Z"}"#.utf8)
        let decoder = TRPCClient.makeDecoder()
        let entry = try decoder.decode(AuditEntry.self, from: data)
        XCTAssertEqual(entry.change?.from?.shown, "published")
        XCTAssertEqual(entry.change?.to?.shown, "draft")
        XCTAssertFalse(entry.automatic)
        let odd = try decoder.decode(AuditEntry.self, from: Data(#"{"id":2,"action":"x","before":[1,2],"after":{"automatic":true,"commissionPercent":10},"createdAt":"2026-10-11T20:37:36Z"}"#.utf8))
        XCTAssertNil(odd.before, "an act that wrote a list is simply not summarised")
        XCTAssertEqual(odd.change?.to?.shown, "10")
        XCTAssertTrue(odd.automatic)
        XCTAssertEqual(FeatureWords.group("tryOn"), "shopping")
        XCTAssertEqual(FeatureWords.group("articles"), "content")
        XCTAssertNil(PendingApplication.webAddress("javascript:alert(1)"))
        XCTAssertNotNil(PendingApplication.webAddress("https://example.com/licence.pdf"))
    }

    func testTheStoresDecode() async throws {
        let list = try await client.call(API.storeList, .init())
        XCTAssertFalse(list.rows.isEmpty)
        XCTAssertEqual(list.counts["all"], list.total)
        XCTAssertTrue(list.rows.contains { $0.productCount > 0 && $0.liveCount <= $0.productCount })
        let names = try await client.call(API.vendorRows, .init(pageSize: 200))
        XCTAssertEqual(names.rows.count, list.rows.count, "the store picker reads the same recording")
        let found = try await client.call(API.storeDetail, .init(vendorId: 2))
        let store = try XCTUnwrap(found)
        XCTAssertEqual(store.slug, "acme")
        XCTAssertGreaterThanOrEqual(store.stats.products, store.stats.live)
        XCTAssertNotNil(store.discountLicenceExpiresAt)
        XCTAssertEqual(store.missing, ["admin.addressLine"], "a store with no street is told so")
        XCTAssertNotNil(PortalRules.shared.badges, "the badge floors come from the shop")
    }

    func testTheStoresRulesAreTheWebs() {
        XCTAssertEqual(StoreRules.slug("Fahad's Lighting & Co."), "fahad-s-lighting-and-co")
        XCTAssertEqual(StoreRules.slug("متجر"), "", "a name with nothing to spell an address with gives none")
        // A logo is the gallery's rule (`logoUrlProblem`): "javascript:alert(1)" was saved.
        XCTAssertNil(StoreRules.logoUrlProblem(""))
        XCTAssertNil(StoreRules.logoUrlProblem("https://example.test/logo.png"))
        XCTAssertNil(StoreRules.logoUrlProblem("/media/abcdefghijklmnop.webp"))
        XCTAssertEqual(StoreRules.logoUrlProblem("javascript:alert(1)"), "admin.logoUrlShape")
        XCTAssertEqual(StoreRules.logoUrlProblem("not a url"), "admin.logoUrlShape")
        XCTAssertTrue(StoreRules.isValidIban("KW81 CBKU 0000 0000 0000 1234 5601 01"))
        XCTAssertFalse(StoreRules.isValidIban("KW81CBKU0000000000001234560110"), "a transposed pair is caught")
        XCTAssertTrue(StoreRules.isValidIban("KW09 NB0K 0000 0000 0000 1234 5678 90"), "a 0 in the bank code is its O")
        XCTAssertEqual(StoreRules.normaliseIban("kw57 kfh0 0000 0000 0000 9876 5432 10"), "KW57KFHO0000000000009876543210")
        XCTAssertEqual(StoreRules.normaliseIban("DE89 3704 0044 0532 0130 00"), "DE89370400440532013000", "only a Kuwaiti bank code is read")
        XCTAssertEqual(StoreRules.ibanReadAs("KW09NB0K0000000000001234567890"), "KW09NBOK0000000000001234567890")
        XCTAssertNil(StoreRules.ibanReadAs("kw09 nbok 0000 0000 0000 1234 5678 90"), "spaces and case are not a change")
        XCTAssertTrue(StoreRules.isValidKuwaitPhone("+965 5000 1111"))
        XCTAssertFalse(StoreRules.isValidKuwaitPhone("5000111"))
        let now = Date()
        XCTAssertEqual(StoreRules.permit(number: " ", expiresAt: nil, now: now), .missing)
        XCTAssertEqual(StoreRules.permit(number: "MOCI-1", expiresAt: nil, now: now), .noExpiry)
        XCTAssertEqual(StoreRules.permit(number: "MOCI-1", expiresAt: now.addingTimeInterval(-60), now: now), .expired(now.addingTimeInterval(-60)))
        XCTAssertEqual(StoreRules.kuwaitDay(Date(timeIntervalSince1970: 1_791_493_260)), "2026-10-09", "21:00 UTC is already the next day in Kuwait")
    }

    func testTheMoneyDesksDecode() async throws {
        let report = try await client.call(API.financeReport)
        let totals = report.totals
        XCTAssertEqual(totals.commission.fils + totals.vendorNet.fils, totals.net.fils, "commission and what the sellers are owed add up to the net")
        XCTAssertEqual(totals.gross.fils - totals.refunded.fils, totals.net.fils, "sales less refunds is the net")
        XCTAssertEqual(totals.takeRate, "11.9")
        XCTAssertFalse(report.vendors.isEmpty)
        XCTAssertFalse(report.months.isEmpty)
        let weekly = try await client.call(API.weeklyPayouts)
        let seller = try XCTUnwrap(weekly.vendors.first)
        XCTAssertEqual(seller.weeks.reduce(0) { $0 + $1.owed.fils }, seller.owed.fils, "a seller's weeks add up to what they are owed")
        let cashOuts = try await client.call(API.pendingCashOuts)
        XCTAssertEqual(cashOuts.first?.value, Money(fils: 120))
        let invoices = try await client.call(API.invoiceList, .init())
        XCTAssertTrue(invoices.rows.contains { $0.kind == "credit_note" })
        let vouchers = try await client.call(API.vouchers, .init())
        XCTAssertEqual(vouchers.codes.first?.code, "WELCOME10")
        XCTAssertEqual(vouchers.cards.count, 2)
        let affiliates = try await client.call(API.affiliateList, .init())
        XCTAssertFalse(affiliates.rows.isEmpty)
        XCTAssertTrue(affiliates.rows.contains { $0.points > 0 }, "a member's links earned points")
        let byStatus = try XCTUnwrap(affiliates.counts, "the desk counts each state")
        XCTAssertEqual(byStatus.values.reduce(0, +), affiliates.total)
        XCTAssertEqual(byStatus["pending"], affiliates.rows.filter { $0.status == "pending" }.count)
        let grants = try await client.call(API.membershipList, .init(current: false))
        XCTAssertEqual(grants.rows.first?.state(), "ended", "a cancelled grant reads as ended whatever its dates")
        XCTAssertEqual(grants.counts?.all, grants.total, "the desk counts each view")
        XCTAssertEqual(grants.rows.first?.who, "noura@shop.test")
        let phoned = MembershipGrant(id: 9, email: nil, name: "Dalal", phone: "+96566112233", startsAt: Date(), endsAt: Date(), active: true)
        XCTAssertEqual(phoned.who, "+965 6611 2233", "an account made with a phone is named by its number")
        XCTAssertNil(Validation.accountProblem("noura@shop.test"))
        XCTAssertNil(Validation.accountProblem("٦٦١١ ٢٢٣٣"))
        XCTAssertEqual(Validation.accountProblem("2222 3333"), "admin.accountInvalid", "a landline cannot be an account")
        XCTAssertEqual(Validation.accountProblem(" "), "admin.accountRequired")
        let terms = try await client.call(API.membershipTerms)
        XCTAssertNil(terms.freeDeliveryOver)
        _ = try await client.call(API.membershipReport)
        XCTAssertEqual(PortalRules.shared.money?.voucherKinds, ["percent", "fixed"])
    }

    func testTheHelpDeskGuidesAndCouriersDecode() async throws {
        let inbox = try await client.call(API.staffInbox, .init())
        XCTAssertEqual(inbox.rows.first?.status, "open", "the conversations waiting on NetLet come first")
        let thread = try await client.call(API.staffThread, .init(id: 5))
        XCTAssertEqual(Set(thread.messages.map(\.author)), ["shopper", "automatic", "staff"])
        XCTAssertNotNil(thread.messages.first { $0.author == "automatic" }?.answer, "the automatic answer is message keys")
        let guides = try await client.call(API.guideList, .init())
        XCTAssertEqual(guides.total, guides.rows.count)
        let guide = try await client.call(API.guideGet, .init(id: 1))
        XCTAssertEqual(guide.status, "published")
        XCTAssertEqual(GuideRules.problems(guide.content), [], "a published guide passes the rules it was published under")
        let couriers = try await client.call(API.deliveryCompanies)
        XCTAssertTrue(couriers.contains { $0.status == "suspended" })
        let members = try await client.call(API.courierMembers, .init(courierId: 1))
        XCTAssertEqual(members.first?.email, "rider@courier.test")
    }

    func testTheGuideAndReplyRulesAreTheWebs() throws {
        var guide = GuideContent.empty
        XCTAssertEqual(GuideRules.problems(guide), ["guides.needTitle", "guides.stepIncomplete"])
        guide.title = "Paying"
        guide.titleAr = "الدفع"
        guide.steps = [.init(title: "Order", titleAr: "اطلب", body: "Place it.", bodyAr: "ضعه.", imageUrl: "/media/LbtfvtL9lnOShrXz_N_cCXYF.webp")]
        XCTAssertEqual(GuideRules.problems(guide), [])
        guide.steps[0].imageUrl = "https://elsewhere.example/a.jpg"
        XCTAssertEqual(GuideRules.problems(guide), ["guides.badPicture"], "a guide's pictures are NetLet's own uploads only")
        guide.steps[0].imageUrl = nil
        guide.summary = "Call 99887766 to pay"
        XCTAssertEqual(GuideRules.problems(guide), ["guides.contactDetails"], "a guide is NetLet talking, under the contact filter")
        guide.steps = []
        XCTAssertTrue(GuideRules.problems(guide).contains("guides.needSteps"))
        let body = try JSONSerialization.jsonObject(with: JSONEncoder().encode(API.GuideSave(id: OrNull(nil), guide: .empty))) as? [String: Any]
        XCTAssertTrue(body?["id"] is NSNull, "a new guide is saved with a null id")
        let step = ((body?["guide"] as? [String: Any])?["steps"] as? [[String: Any]])?.first
        XCTAssertTrue(step?["imageUrl"] is NSNull, "a step without a picture says so rather than leaving the key out")
        XCTAssertEqual(SupportRules.problem("   ", limit: 10), "support.empty")
        XCTAssertEqual(SupportRules.problem(String(repeating: "a", count: 11), limit: 10), "support.tooLong")
        XCTAssertNil(SupportRules.problem("On its way", limit: 10))
    }

    func testEveryPageOfThePortalIsDrawnInTheApp() {
        let links = PortalRules.shared.menu.flatMap(\.links)
        XCTAssertFalse(links.isEmpty)
        XCTAssertEqual(links.filter { !PortalPage.draws($0.href) }.map(\.href), [], "no page of the web's portal opens a browser")
        XCTAssertEqual(PortalPage("/admin/support/5"), .supportThread(5))
        XCTAssertEqual(PortalPage("/admin/guides/new"), .guide(nil))
        XCTAssertEqual(PortalPage("/admin/guides/2"), .guide(2))
        XCTAssertEqual(PortalPage("/admin/couriers"), .couriers)
        XCTAssertEqual(PortalPage("/admin/store-documents"), .storeDocuments)
        XCTAssertEqual(PortalPage("/admin/sponsored"), .sponsored)
    }

    /// NetLet's team (migration 0090), as a real server answered the owner and
    /// an HR member: every person on the admin side with what the reader may do
    /// to them, the seven ready-made roles and one NetLet made, and a member's
    /// seat on their identity, which is what `can` narrows them by.
    func testTheTeamDeskDecodes() async throws {
        let owner = TRPCClient(configuration: client.configuration, transport: DemoTransport(variant: "admin"))
        let desk = try await owner.call(API.teamDesk)
        XCTAssertTrue(desk.ready)
        XCTAssertTrue(desk.mayEditRoles)
        XCTAssertEqual(Set(desk.roles.compactMap(\.slug)), ["manager", "finance", "hr", "customerService", "catalogue", "operations", "marketing"])
        XCTAssertTrue(desk.roles.contains { $0.slug == nil && $0.deletable }, "a role NetLet made that nobody holds can be deleted")
        let me = try XCTUnwrap(desk.members.first { $0.you })
        XCTAssertTrue(me.owner)
        XCTAssertFalse(me.mayChange, "nobody changes their own place on the team")
        XCTAssertTrue(desk.members.contains { $0.roleId == nil && !$0.owner && $0.mayRemove }, "the owner may take another full administrator off")
        for role in desk.roles { XCTAssertTrue(role.areas.allSatisfy { PortalRules.shared.team?.areas.contains($0) == true }) }
        XCTAssertEqual(desk.twoStep, TeamTwoStep(ready: true, teamRequired: true, mayChange: true), "a full administrator changes the team's two-step")
        XCTAssertFalse(me.editable, "nobody changes their own details on the team page")
        XCTAssertTrue(desk.members.filter { !$0.you && !$0.owner }.allSatisfy(\.editable), "a full administrator edits every other member")
        XCTAssertTrue(desk.members.allSatisfy { $0.twoStepOn != nil }, "each member says whether two-step is on")

        let hrClient = TRPCClient(configuration: client.configuration, transport: DemoTransport(variant: "hr"))
        let hrDesk = try await hrClient.call(API.teamDesk)
        XCTAssertFalse(hrDesk.mayEditRoles)
        XCTAssertFalse(hrDesk.mayMakeFull)
        XCTAssertTrue(hrDesk.members.filter { $0.roleId == nil }.allSatisfy { !$0.mayChange && !$0.mayRemove }, "HR never moves a full administrator")
        XCTAssertEqual(hrDesk.twoStep?.mayChange, false, "HR reads the team's two-step and never changes it")
        XCTAssertFalse(hrDesk.members.contains(where: \.editable), "only a full administrator changes a member's details")
        let who = try await hrClient.call(API.portalIdentity, .init())
        XCTAssertEqual(who.team?.slug, "hr")
        XCTAssertTrue(who.can("team.manage"))
        XCTAssertFalse(who.can("finance.view"))
        XCTAssertEqual(PortalRules.shared.menu(for: who).flatMap(\.links).map(\.href).filter { $0 != "/admin" }, ["/admin/staff"])
        var keys: [String] = ["team.title", "team.fullAdmin", "team.addTitle", "team.changeRoleTitle", "team.removeTitle", "team.saveRole",
                              "team.twoStepTitle", "team.twoStepOptionalBody", "team.editDetails", "team.saveDetails", "team.confirmNeeded"]
        for area in PortalRules.shared.team?.areas ?? [] { keys += ["team.area.\(area)", "team.area.\(area)Note"] }
        for slug in PortalRules.shared.team?.readyOrder ?? [] { keys.append("team.role.\(slug)") }
        for key in keys { XCTAssertTrue(Phrasebook.shared.has(key), key) }
    }

    /// A member's details are sent only where they changed: an email left as
    /// it was is not sent, and a name emptied is sent as null.
    func testAMembersDetailsSendOnlyWhatChanged() throws {
        let encoder = JSONEncoder()
        encoder.outputFormatting = .sortedKeys
        let nameOnly = try encoder.encode(API.TeamEditMember(userId: 7, name: OrNull("Sara"), email: nil, password: nil, confirm: nil))
        XCTAssertEqual(String(decoding: nameOnly, as: UTF8.self), #"{"name":"Sara","userId":7}"#)
        let cleared = try encoder.encode(API.TeamEditMember(userId: 7, name: OrNull<String>(nil), email: "sara@netlet.net", password: nil, confirm: "secret"))
        XCTAssertEqual(String(decoding: cleared, as: UTF8.self), #"{"confirm":"secret","email":"sara@netlet.net","name":null,"userId":7}"#)
    }

    /// Sponsored products (migration 0089), as a real server answered a store
    /// with a request in every state and NetLet reading the same five: each
    /// side is sent only the buttons it may press, the transfer's details and
    /// a running placement's results, and every state has words here.

    func testSponsoredRequestsDecode() async throws {
        let mine = try await client.call(API.sponsorList, .init(view: "all", page: 1))
        XCTAssertTrue(mine.ready)
        XCTAssertEqual(Set(mine.rows.map(\.state)), ["review", "payment", "sent", "paid", "declined"])
        XCTAssertNotNil(mine.transfer, "a store paying by transfer is told where to send it")
        XCTAssertNotNil(mine.room)
        XCTAssertEqual(mine.counts.all, mine.rows.count)
        let owing = try XCTUnwrap(mine.rows.first { $0.state == "payment" })
        XCTAssertTrue(owing.actions.payFromEarnings && owing.actions.sendTransfer && owing.actions.withdraw)
        XCTAssertFalse(owing.actions.approve || owing.actions.confirmPayment, "a store never approves or confirms its own")
        XCTAssertNotNil(owing.payBy)
        XCTAssertEqual(owing.transferReference, "SP-\(owing.id)")
        let live = try XCTUnwrap(mine.rows.first { $0.state == "paid" })
        XCTAssertEqual(live.placement?.state, "running")
        XCTAssertEqual(live.paidWith, "transfer")
        XCTAssertFalse(live.actions.stop, "a run paid by transfer is NetLet's to take down")
        let results = try XCTUnwrap(live.results)
        XCTAssertGreaterThan(results.daysShown, 0)
        XCTAssertGreaterThan(results.homeViews, results.viewsBefore)
        XCTAssertNotNil(results.lift)

        let admin = TRPCClient(configuration: client.configuration, transport: DemoTransport(variant: "admin"))
        let theirs = try await admin.call(API.sponsorList, .init(view: "all", page: 1))
        XCTAssertEqual(theirs.rows.count, mine.rows.count)
        XCTAssertNil(theirs.room, "NetLet has no earnings of its own")
        let waiting = try XCTUnwrap(theirs.rows.first { $0.state == "review" })
        XCTAssertTrue(waiting.actions.approve && waiting.actions.decline)
        XCTAssertNotNil(waiting.storeRoom, "NetLet sees what the store could pay from its earnings")
        let sent = try XCTUnwrap(theirs.rows.first { $0.state == "sent" })
        XCTAssertTrue(sent.actions.confirmPayment && sent.actions.notReceived)
        XCTAssertNotNil(sent.paymentReference)
        XCTAssertTrue(try XCTUnwrap(theirs.rows.first { $0.state == "paid" }).actions.stop)
        XCTAssertNotNil(try XCTUnwrap(theirs.rows.first { $0.state == "paid" }).refundIfStopped)

        let quote = try await client.call(API.sponsorQuote, .init(productId: 13, startsOn: "2026-12-04", days: 5))
        XCTAssertTrue(quote.ready)
        XCTAssertNil(quote.problem)
        XCTAssertEqual(quote.cost, Money(fils: quote.dailyRate.fils * 5))
        let counts = try await client.call(API.sponsorWaiting)
        XCTAssertEqual(counts.toPay, 1)
        let netlet = try await admin.call(API.sponsorWaiting)
        XCTAssertEqual(netlet.forNetLet, 2, "waiting for an answer, and a transfer to confirm")

        // Every state and step the server sends has words here.
        for key in ["sponsor.stateReview", "sponsor.statePayment", "sponsor.stateSent", "sponsor.statePaid", "sponsor.stateDeclined",
                    "sponsor.stateWithdrawn", "sponsor.stateLapsed", "sponsor.stepRequested", "sponsor.stepPayment", "sponsor.stepLive",
                    "sponsor.stepEnded", "admin.sponsored", "admin.sponsorsWaiting", "admin.sponsorsToPay"] {
            XCTAssertTrue(Phrasebook.shared.has(key), key)
        }
        XCTAssertTrue(mine.rows.allSatisfy { SponsorRow.steps.contains($0.step) })
    }

    /// The rules a sponsored request is checked by before it is sent, on
    /// `Shared/commerce/sponsorRequests.test.ts`'s own cases.
    func testSponsorRulesMatchTheServers() {
        let rules = SponsorRules.shared
        XCTAssertEqual(rules.sponsor.referenceMax, 80)
        XCTAssertNil(rules.rateProblem("10.000"))
        XCTAssertNil(rules.rateProblem("7.5"))
        XCTAssertEqual(rules.rateProblem("0"), "sponsor.rateBad")
        XCTAssertEqual(rules.rateProblem("-3"), "sponsor.rateBad")
        XCTAssertEqual(rules.rateProblem("1.2345"), "sponsor.rateBad")
        XCTAssertEqual(rules.rateProblem("ten"), "sponsor.rateBad")
        XCTAssertEqual(rules.rateProblem("1000"), "sponsor.rateTooHigh")

        XCTAssertNil(rules.payByProblem("2026-12-05", startsOn: "2026-12-10", today: "2026-12-01"))
        XCTAssertEqual(rules.payByProblem("2026-11-30", startsOn: "2026-12-10", today: "2026-12-01"), "sponsor.payByPast")
        XCTAssertEqual(rules.payByProblem("2026-12-11", startsOn: "2026-12-10", today: "2026-12-01"), "sponsor.payByLate")
        XCTAssertEqual(rules.payByProblem("2026-02-31", startsOn: "2026-12-10", today: "2026-12-01"), "sponsor.payByBad")
        XCTAssertNil(rules.payByProblem("2026-12-13", startsOn: "2026-12-10", today: "2026-12-13"))

        XCTAssertEqual(rules.referenceProblem("  "), "sponsor.referenceNeeded")
        XCTAssertNil(rules.referenceProblem("FT2611"))
        XCTAssertEqual(rules.referenceProblem(String(repeating: "x", count: 81)), "sponsor.referenceTooLong")

        XCTAssertEqual(rules.defaultPayBy(startsOn: "2026-12-10", today: "2026-12-01"), "2026-12-04")
        XCTAssertEqual(rules.defaultPayBy(startsOn: "2026-12-03", today: "2026-12-01"), "2026-12-03")
        XCTAssertEqual(rules.defaultPayBy(startsOn: "2026-12-01", today: "2026-12-01"), "2026-12-01")
        XCTAssertEqual(rules.defaultPayBy(startsOn: "2026-11-28", today: "2026-12-01"), "2026-12-01")

        let asAsked = rules.approvedRun(startsOn: "2026-12-10", endsOn: "2026-12-16", today: "2026-12-01", rate: "10.000")
        XCTAssertEqual(asAsked?.startsOn, "2026-12-10")
        XCTAssertEqual(asAsked?.days, 7)
        XCTAssertEqual(asAsked?.total, Money(amount: "70.000"))
        let late = rules.approvedRun(startsOn: "2026-12-10", endsOn: "2026-12-16", today: "2026-12-13", rate: "8.500")
        XCTAssertEqual(late?.startsOn, "2026-12-13")
        XCTAssertEqual(late?.days, 4)
        XCTAssertEqual(late?.total, Money(amount: "34.000"))
        XCTAssertNil(rules.approvedRun(startsOn: "2026-12-10", endsOn: "2026-12-16", today: "2026-12-01", rate: "0"))
    }

    /// A product's catalogues, as a real server answered them: the product
    /// page's live ones, the store's editor with each state (a store that
    /// publishes under review waits for NetLet, and NetLet's own goes live),
    /// and NetLet's queue with its count.
    /// The store's products in shoppers' carts (`offers.cartInterest`), recorded
    /// off the real service: naming nobody, each with what the store may do.
    func testTheStoresProductsInCartsDecode() async throws {
        let page = try await client.call(API.cartInterest, .init(page: 1))
        XCTAssertTrue(page.ready)
        XCTAssertEqual(page.rows.count, 2)
        let held = try XCTUnwrap(page.rows.first)
        XCTAssertEqual(held.action, "held")
        XCTAssertEqual(held.offer?.startedBy, "store")
        XCTAssertEqual(held.offer?.price, Money(fils: 21_500))
        XCTAssertEqual(held.title(.ar), "سماعات لاسلكية")
        XCTAssertEqual(held.variantLabel, "Black")
        let open = try XCTUnwrap(page.rows.last)
        XCTAssertEqual(open.action, "send")
        XCTAssertNil(open.offer)
        XCTAssertNil(open.variantLabel, "a lone Default says nothing")
        XCTAssertEqual(open.listPrice, Money(fils: 8_750))
        let count = try await client.call(API.cartInterestCount, .init())
        XCTAssertEqual(count, 2)
        let sent = try await client.call(API.sendCartPrice, .init(lineId: open.lineId, price: "8.000", note: nil, vendorId: nil))
        XCTAssertGreaterThan(sent.offerId, 0)
    }

    /// The store's price is below the listed price and above nothing, in whole
    /// fils — `acceptableStorePrice`, on its own cases.
    func testAStoresPriceForACartIsBelowTheShelfAndAboveNothing() {
        let listed = Money(fils: 100_000)
        XCTAssertTrue(CartInterestRules.acceptable("85.000", below: listed))
        XCTAssertTrue(CartInterestRules.acceptable("99.999", below: listed))
        XCTAssertFalse(CartInterestRules.acceptable("100.000", below: listed), "at the shelf price tells the shopper nothing")
        XCTAssertFalse(CartInterestRules.acceptable("120", below: listed))
        XCTAssertFalse(CartInterestRules.acceptable("0", below: listed))
        XCTAssertFalse(CartInterestRules.acceptable("8.5000", below: listed), "no more than three places")
        XCTAssertFalse(CartInterestRules.acceptable("abc", below: listed))
        XCTAssertEqual(CartInterestRules.windowDays, 14)
        XCTAssertEqual(CartInterestRules.offerDays, 3)
    }

    func testAProductsCataloguesDecode() async throws {
        let shown = try await client.call(API.cataloguesForProduct, .init(productId: "2"))
        XCTAssertEqual(shown.count, 2)
        XCTAssertEqual(shown.first?.name(.en), "User manual")
        XCTAssertEqual(shown.first?.name(.ar), "دليل الاستخدام")
        XCTAssertTrue(shown.allSatisfy { $0.sizeBytes > 0 })

        let editor = try await client.call(API.catalogueEditor, .init(productId: 2))
        XCTAssertTrue(editor.ready)
        XCTAssertFalse(editor.goesLive, "a store that publishes under review waits for NetLet")
        XCTAssertEqual(Set(editor.items.map(\.status)), ["live", "pending", "declined"])
        XCTAssertNotNil(editor.items.first { $0.status == "declined" }?.reviewNote)
        XCTAssertEqual(editor.room, CatalogueRules.shared.perProduct - editor.items.count)

        let admin = TRPCClient(configuration: client.configuration, transport: DemoTransport(variant: "admin"))
        let theirs = try await admin.call(API.catalogueEditor, .init(productId: 2))
        XCTAssertTrue(theirs.goesLive, "NetLet's own goes on the page at once")
        let waiting = try await admin.call(API.waitingCatalogues)
        let count = try await admin.call(API.waitingCatalogueCount)
        XCTAssertEqual(waiting.count, count)
        XCTAssertEqual(waiting.first?.productHandle, "lamp")
        XCTAssertFalse(waiting.first?.store.isEmpty ?? true)

        // The rules came across from the shared file: 5 MB, sent in parts a server takes.
        let rules = CatalogueRules.shared
        XCTAssertEqual(rules.maxBytes, 5 * 1024 * 1024)
        XCTAssertLessThan(rules.partBytes, 4_500_000)
        XCTAssertEqual(rules.parts(rules.maxBytes), 2)
        XCTAssertEqual(rules.parts(1), 1)
        XCTAssertTrue(CataloguePDF.isPDF(Data("%PDF-1.7\n".utf8)))
        XCTAssertFalse(CataloguePDF.isPDF(Data("<html>".utf8)))
        let bare = CatalogueCard(id: 1, title: nil, titleAr: nil, fileName: "Lamp manual.PDF", sizeBytes: 1, createdAt: Date())
        XCTAssertEqual(bare.name(.en), "Lamp manual")
    }

    /// A store's documents, as a real server listed them for the store's
    /// owner and for NetLet: the owner is never sent a file kept for NetLet
    /// alone, may remove only the store's own, and NetLet may remove any.
    /// The portal's search (`portal.search`), as a real server answered a store
    /// and NetLet: every section a kind the person may search, every address
    /// one the app draws, and a press on an order opening it on the desk.
    /// What to do first, as a new store and NetLet before its shop opens are
    /// told it: the next step is the first neither done nor waiting, every
    /// page a step opens is one the app draws, and every step has its words.
    func testWhatToDoFirstDecodes() async throws {
        let store = try await TRPCClient(configuration: client.configuration, transport: DemoTransport(variant: "fresh")).call(API.launchList)
        XCTAssertEqual(store.audience, "store")
        XCTAssertEqual(store.steps.map(\.key), ["addProduct", "goLive", "documents"])
        XCTAssertTrue(store.isLeft)
        XCTAssertEqual(store.next?.key, "documents", "a product waiting on NetLet is not asked for again")

        let netlet = try await TRPCClient(configuration: client.configuration, transport: DemoTransport(variant: "opening")).call(API.launchList)
        XCTAssertEqual(netlet.audience, "netlet")
        XCTAssertEqual(netlet.doneCount, 2)
        XCTAssertEqual(netlet.next?.key, "firstProduct")
        XCTAssertFalse(try XCTUnwrap(netlet.steps.last).opens, "email is set up outside NetLet")
        for step in store.steps + netlet.steps {
            XCTAssertTrue(Phrasebook.shared.has("launch.step.\(step.key)"))
            XCTAssertTrue(Phrasebook.shared.has("launch.note.\(step.key)"))
            if let href = step.href {
                XCTAssertTrue(PortalPage.draws(href), "\(step.key) opens \(href), which the app does not draw")
                XCTAssertTrue(Phrasebook.shared.has("launch.act.\(step.key)"))
            }
        }
        let done = LaunchList(audience: "store", steps: store.steps.map { LaunchList.Step(key: $0.key, done: true, href: $0.href, waiting: false) })
        XCTAssertFalse(done.isLeft)
        XCTAssertNil(done.next)
    }

    /// A shop holding nothing says so only once the server has: its shelf and
    /// its refurbished section both answered empty.
    @MainActor
    func testAnEmptyShopIsToldFromOneNotYetRead() async throws {
        let empty = TRPCClient(configuration: client.configuration, transport: DemoTransport(variant: "empty"))
        let shelf = HomeShelf(catalog: CatalogService(client: empty))
        XCTAssertFalse(shelf.shopEmpty, "nothing has been asked yet")
        await shelf.load(language: .en)
        XCTAssertTrue(shelf.shopEmpty)
        let page = BrowseModel(source: .shelf(slug: "electronics", view: .all), catalog: CatalogService(client: empty))
        XCTAssertFalse(page.bare, "the page is not bare while it is being read")
        await page.load(language: .en)
        XCTAssertTrue(page.bare)

        let full = HomeShelf(catalog: CatalogService(client: client))
        await full.load(language: .en)
        XCTAssertFalse(full.shopEmpty)
    }

    func testThePortalSearchDecodesAndOpensWhatItFound() async throws {
        let mine = try await client.call(API.portalSearch, .init(q: "baby"))
        XCTAssertEqual(mine.sections.map(\.kind), ["product", "order"])
        let product = try XCTUnwrap(mine.sections.first?.hits.first)
        XCTAssertEqual(product.titleAr, "عربة أطفال")
        XCTAssertEqual(PortalPage(product.path), .product(product.id))

        let admin = TRPCClient(configuration: client.configuration, transport: DemoTransport(variant: "admin"))
        let theirs = try await admin.call(API.portalSearch, .init(q: "example"))
        XCTAssertEqual(theirs.sections.map(\.kind), ["order", "store", "person"])
        for section in theirs.sections {
            XCTAssertTrue(PortalPage.draws(section.seeAll), "See all opens \(section.seeAll), which the app does not draw")
            XCTAssertTrue(section.hits.allSatisfy { PortalPage.draws($0.path) })
            XCTAssertTrue(section.hits.allSatisfy { PortalSearchWords.status($0) != nil }, "every status has words")
            XCTAssertTrue(section.hits.compactMap { PortalSearchWords.status($0)?.key }.allSatisfy { Phrasebook.shared.has($0) })
        }
        let order = try XCTUnwrap(theirs.sections.first { $0.kind == "order" }?.hits.first)
        XCTAssertNotNil(order.date)
        XCTAssertEqual(PortalPage(order.path), .orders(view: nil, query: order.title, open: order.id))
        let people = try XCTUnwrap(theirs.sections.first { $0.kind == "person" })
        XCTAssertEqual(people.total, 6)
        XCTAssertEqual(PortalPage(people.seeAll), .people(query: "example"))
        XCTAssertEqual(PortalPage(people.hits[0].path), .people(query: people.hits[0].detail))
        XCTAssertEqual(PortalPage("/admin/vendors?q=acme+home"), .vendors(query: "acme home"))
        XCTAssertEqual(PortalPage("/admin/returns?q=NL-1"), .returns(query: "NL-1"))
        XCTAssertEqual(PortalPage("/admin/promotions"), .promotions(query: nil))
        XCTAssertEqual(PortalPage("/admin/products?q=%20lamp%20"), .products(vendorId: nil, query: "lamp"))

        // What each person searches: what their desks open (`searchableKinds`).
        let rules = PortalRules.shared
        XCTAssertEqual(rules.searchableKinds(SellerIdentity(kind: "admin", userId: 1, vendorId: nil, role: nil)),
                       ["product", "order", "store", "person", "return", "code"])
        XCTAssertEqual(rules.searchableKinds(SellerIdentity(kind: "vendor", userId: 5, vendorId: 2, role: "owner")),
                       ["product", "order", "return", "code"])
        XCTAssertFalse(rules.searchableKinds(SellerIdentity(kind: "vendor", userId: 6, vendorId: 2, role: "staff")).contains("code"))
        XCTAssertTrue(rules.searchableKinds(SellerIdentity(kind: "admin", userId: 1, vendorId: nil, role: nil)).allSatisfy {
            Phrasebook.shared.has("portalSearch.thing.\($0)") && Phrasebook.shared.has("portalSearch.section.\($0)")
        })
        // What is typed: inner spaces made one, and two letters at least.
        XCTAssertEqual(PortalSearchRules.term("  brass   lamp "), "brass lamp")
        XCTAssertFalse(PortalSearchRules.asksServer(" l "))
        XCTAssertTrue(PortalSearchRules.asksServer("la"))
        XCTAssertEqual(PortalSearchRules.term(String(repeating: "x", count: 400)).count, PortalSearchRules.maximum)
    }

    func testAStoresDocumentsDecode() async throws {
        let mine = try await client.call(API.storeDocuments, .init(vendorId: 2))
        XCTAssertTrue(mine.ready)
        XCTAssertFalse(mine.netlet)
        XCTAssertFalse(mine.documents.isEmpty)
        XCTAssertFalse(mine.documents.contains { $0.netletOnly }, "a store is never sent a file kept for NetLet")
        XCTAssertTrue(mine.documents.allSatisfy { $0.mayRemove == ($0.by == "store") }, "a store removes its own and never NetLet's")
        XCTAssertTrue(mine.documents.filter { $0.by == "netlet" }.allSatisfy { $0.uploader == nil }, "a store is told NetLet added it, not who")
        XCTAssertEqual(mine.documents.first { $0.expiry.kind == "expired" }?.needsAttention, true)
        XCTAssertEqual(mine.documents.first { $0.expiry.kind == "valid" }?.needsAttention, false)

        let admin = TRPCClient(configuration: client.configuration, transport: DemoTransport(variant: "admin"))
        let theirs = try await admin.call(API.storeDocuments, .init(vendorId: 2))
        XCTAssertTrue(theirs.netlet)
        XCTAssertEqual(theirs.documents.count, mine.documents.count + 1)
        XCTAssertEqual(theirs.documents.filter { $0.netletOnly }.count, 1)
        XCTAssertTrue(theirs.documents.allSatisfy { $0.mayRemove })
        XCTAssertEqual(theirs.room, mine.room, "a file the store cannot see still takes one of its places")

        // Every kind the server sends has a name here, and every name is a key.
        let rules = StoreDocumentRules.shared
        XCTAssertFalse(rules.kinds.isEmpty)
        XCTAssertTrue(rules.kinds.allSatisfy { Phrasebook.shared.has($0.label) })
        XCTAssertTrue(theirs.documents.allSatisfy { document in rules.kinds.contains { $0.kind == document.kind } })
        XCTAssertEqual(rules.label("trade_licence"), "documents.kindTradeLicence")
        XCTAssertGreaterThan(rules.titleMax, 0)

        let removed = try await client.call(API.removeStoreDocument, .init(id: mine.documents[0].id))
        XCTAssertEqual(removed.vendorId, 2)
    }

    /// Product views (migration 0084), as a real server reported a store's
    /// two months of views to its owner and to NetLet: every channel in its
    /// order, the shares adding up, a reading of demand per product the app has
    /// words for, and the store's name only on NetLet's list across stores.
    func testAProductViewsReportDecodes() async throws {
        let mine = try await client.call(API.productViews, .init(range: 30))
        XCTAssertTrue(mine.ready)
        XCTAssertEqual(mine.range, 30)
        XCTAssertEqual(mine.days.count, 30)
        XCTAssertEqual(mine.channels.map(\.channel), ViewsWords.channels)
        XCTAssertEqual(mine.channels.reduce(0) { $0 + $1.percent }, 100)
        XCTAssertGreaterThan(mine.totals.views.current, 0)
        XCTAssertEqual(mine.days.reduce(0) { $0 + $1.views }, mine.totals.views.current)
        XCTAssertFalse(mine.products.isEmpty)
        XCTAssertTrue(mine.products.allSatisfy { $0.vendorName == nil }, "a store's own list names no store")
        XCTAssertTrue(mine.products.allSatisfy { Phrasebook.shared.has(ViewsWords.demand($0.demand)) && Phrasebook.shared.has(ViewsWords.explain($0.demand)) })
        XCTAssertTrue(mine.sources.allSatisfy { Phrasebook.shared.has(ViewsWords.source($0.source)) })
        let row = try XCTUnwrap(mine.products.first)
        XCTAssertEqual(row.channels.app + row.channels.webPhone + row.channels.webComputer, row.views)

        let admin = TRPCClient(configuration: client.configuration, transport: DemoTransport(variant: "admin"))
        let all = try await admin.call(API.productViews, .init(range: 30))
        XCTAssertTrue(all.products.contains { $0.vendorName != nil }, "NetLet's list says whose each product is")
        XCTAssertEqual(try TRPCClient.encodeInput(API.ViewsQuery(range: 7)), #"{"json":{"range":7}}"#, "no store, no product, nothing sent")
    }

    /// The refurbished section, recorded off a server with four products
    /// refurbished: its own shelf, every one of them refurbished, and its
    /// departments counted — and the new shop's list holds none of them.
    func testTheRefurbishedSectionIsAShopOfItsOwn() async throws {
        let summary = try await client.call(API.refurbishedSummary)
        XCTAssertEqual(summary.total, 4)
        XCTAssertEqual(summary.departments["electronics"], 3)
        let shelf = try await client.call(API.products, .init(first: 24, locale: "en", condition: "refurbished"))
        XCTAssertEqual(shelf.count, summary.total)
        XCTAssertTrue(shelf.allSatisfy(\.isRefurbished), "the section's shelf is refurbished products alone")
        XCTAssertTrue(shelf.allSatisfy { !$0.specifications.contains(where: \.isConditionRow) }, "the condition is never a specification row")
        let fresh = try await client.call(API.products, .init(first: 24, locale: "en"))
        XCTAssertFalse(fresh.contains(where: \.isRefurbished), "the new shop's shelf holds nothing refurbished")
    }

    /// The phone's own list of products counted today: a second look is a view and not a visitor.
    func testAPhoneCountsAProductOnceADay() {
        let first = ViewCounting.countToday(nil, id: "12", day: "2026-11-15")
        XCTAssertTrue(first.first)
        XCTAssertFalse(ViewCounting.countToday(first.next, id: "12", day: "2026-11-15").first)
        XCTAssertTrue(ViewCounting.countToday(first.next, id: "12", day: "2026-11-16").first, "a new Kuwaiti day starts afresh")
        XCTAssertEqual(ViewCounting.kuwaitDay(Date(timeIntervalSince1970: 1_794_776_400)), "2026-11-16", "21:00 UTC is the next day in Kuwait")
        let sources = ViewSources()
        sources.appeared("store")
        sources.note("search")
        XCTAssertEqual(sources.take(), "search")
        XCTAssertEqual(sources.take(), "store", "a hint is spent once")
        sources.note("other", now: Date(timeIntervalSinceNow: -60))
        XCTAssertEqual(sources.take(), "store", "a stale hint is let go")
    }

    /// "Your profile"'s details, as the server answered the demo shopper.
    func testTheProfilesDetailsDecode() async throws {
        let shopper = TRPCClient(configuration: client.configuration, transport: DemoTransport(variant: "shopper"))
        let details = try await shopper.call(API.profileDetails)
        XCTAssertEqual(details.firstName, "Noura")
        XCTAssertEqual(details.phone, "+96555001122")
        XCTAssertEqual(details.birthday, "1994-03-12")
        let saved = try await shopper.call(API.saveProfileDetails, .init(gender: OrNull("female")))
        XCTAssertEqual(saved.gender, "female")
        let named = try await shopper.call(API.updateNameParts, .init(firstName: "Noura", lastName: "Al-Sabah"))
        XCTAssertEqual(named.name, "Noura Al-Sabah")
        XCTAssertEqual(try TRPCClient.encodeInput(API.DetailsPatch()), #"{"json":{}}"#, "nothing set, nothing sent")
        // The profile photo: the shop keeps one, and the demo shopper has none yet.
        let photo = try await shopper.call(API.profilePhoto)
        XCTAssertEqual(photo, ProfilePhotoInfo(ready: true, url: nil))
        // An account made with a phone number: the proven number is the
        // driver's (`rememberDriverPhone`), and nothing else is known yet. With
        // no recording, the picture of its profile said the details could not
        // be loaded.
        let phone = TRPCClient(configuration: client.configuration, transport: DemoTransport(variant: "phone"))
        let byPhone = try await phone.call(API.profileDetails)
        XCTAssertEqual(byPhone.phone, "+96550123456")
        XCTAssertNil(byPhone.firstName)
        XCTAssertNil(byPhone.gender)
    }

    func testAProcedureWithNoRecordingIsNotFoundRatherThanInvented() async {
        do {
            _ = try await client.call(API.changeEmail, .init(email: "a@b.co", currentPassword: "x"))
            XCTFail("expected not found")
        } catch let error as APIError {
            XCTAssertEqual(error.messageKey(knownKey: Phrasebook.shared.has), "ios.error.notFound")
        } catch {
            XCTFail("unexpected \(error)")
        }
    }
}

/// The app's one image pipeline: what made 23 of 24 live photos never appear
/// under `AsyncImage`, each answered here.
final class ImagePipelineTests: XCTestCase {
    let photo = URL(string: "https://photos.example/serum.jpg")!

    /// A photo of a given size, as a seller's server would send it.
    func jpeg(width: Int, height: Int) -> Data {
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1
        let image = UIGraphicsImageRenderer(size: CGSize(width: width, height: height), format: format).image { context in
            UIColor.orange.setFill()
            context.fill(CGRect(x: 0, y: 0, width: width, height: height))
        }
        return image.jpegData(compressionQuality: 0.8)!
    }

    func answer(_ data: Data, status: Int = 200) -> (Data, URLResponse) {
        (data, HTTPURLResponse(url: photo, statusCode: status, httpVersion: nil, headerFields: ["Content-Type": "image/jpeg"])!)
    }

    func testAPictureIsDecodedAtTheSizeItIsDrawnAt() throws {
        let decoded = try XCTUnwrap(ImagePipeline.decode(jpeg(width: 2400, height: 1800), pixels: 512))
        XCTAssertEqual(max(decoded.size.width * decoded.scale, decoded.size.height * decoded.scale), 512, accuracy: 1)
        XCTAssertNil(ImagePipeline.decode(Data("<svg/>".utf8), pixels: 512))
    }

    func testTheSizeRoundsUpToAFewSteps() {
        XCTAssertEqual(ImagePipeline.pixels(for: CGSize(width: 48, height: 48), scale: 3), 256)
        XCTAssertEqual(ImagePipeline.pixels(for: CGSize(width: 173, height: 216), scale: 3), 1024)
        XCTAssertEqual(ImagePipeline.pixels(for: CGSize(width: 390, height: 390), scale: 3), 1536)
        XCTAssertEqual(ImagePipeline.pixels(for: CGSize(width: 2000, height: 2000), scale: 3), 3072)
    }

    /// A slow seller's server drops a connection: tried again, not given up on.
    func testADroppedConnectionIsTriedAgain() async {
        let calls = CallCounter()
        let data = jpeg(width: 800, height: 800)
        let pipeline = ImagePipeline(fetch: { _ in
            if await calls.next() < 3 { throw URLError(.networkConnectionLost) }
            return self.answer(data)
        }, disk: nil, pauses: [.milliseconds(1), .milliseconds(1)])
        let image = await pipeline.image(photo, pixels: 256)
        XCTAssertNotNil(image)
        let count = await calls.value
        XCTAssertEqual(count, 3)
    }

    /// A box that scrolls off and back, or two boxes showing one photo: one fetch.
    func testEveryoneAskingForOnePictureSharesOneFetch() async {
        let calls = CallCounter()
        let data = jpeg(width: 600, height: 600)
        let pipeline = ImagePipeline(fetch: { _ in
            _ = await calls.next()
            try await Task.sleep(for: .milliseconds(50))
            return self.answer(data)
        }, disk: nil)
        async let first = pipeline.image(photo, pixels: 256)
        async let second = pipeline.image(photo, pixels: 256)
        let (a, b) = await (first, second)
        XCTAssertNotNil(a)
        XCTAssertNotNil(b)
        XCTAssertNotNil(pipeline.cached(photo, pixels: 256), "kept for the next frame that asks")
        let count = await calls.value
        XCTAssertEqual(count, 1)
    }

    /// A view that stops waiting does not stop the fetch: the picture is kept
    /// for when the box comes back.
    func testAViewGoingAwayDoesNotStopThePicture() async throws {
        let data = jpeg(width: 600, height: 600)
        let pipeline = ImagePipeline(fetch: { _ in
            try await Task.sleep(for: .milliseconds(80))
            return self.answer(data)
        }, disk: nil)
        let waiting = Task { await pipeline.image(photo, pixels: 256) }
        try await Task.sleep(for: .milliseconds(10))
        waiting.cancel()
        try await Task.sleep(for: .milliseconds(200))
        XCTAssertNotNil(pipeline.cached(photo, pixels: 256))
    }

    func testAMissingPictureIsNotAskedForAgainAndAgain() async {
        let calls = CallCounter()
        let pipeline = ImagePipeline(fetch: { _ in
            _ = await calls.next()
            return self.answer(Data("gone".utf8), status: 404)
        }, disk: nil, pauses: [.milliseconds(1)])
        let first = await pipeline.image(photo, pixels: 256)
        let second = await pipeline.image(photo, pixels: 256)
        XCTAssertNil(first)
        XCTAssertNil(second)
        let count = await calls.value
        XCTAssertEqual(count, 1, "a 404 is final, and asked again only after a while")
    }

    /// The bytes outlive the app: a second launch draws from the disk.
    func testTheBytesAreKeptOnDisk() async {
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("images-\(UUID().uuidString)")
        let disk = URLCache(memoryCapacity: 4 * 1024 * 1024, diskCapacity: 16 * 1024 * 1024, directory: folder)
        let data = jpeg(width: 400, height: 400)
        let first = ImagePipeline(fetch: { _ in self.answer(data) }, disk: disk)
        _ = await first.image(photo, pixels: 256)
        let offline = ImagePipeline(fetch: { _ in throw URLError(.notConnectedToInternet) }, disk: disk, pauses: [])
        let again = await offline.image(photo, pixels: 512)
        XCTAssertNotNil(again)
    }
}

/// A count several tasks can add to.
actor CallCounter {
    private(set) var value = 0
    func next() -> Int {
        value += 1
        return value
    }
}

/// Today's public shelves, kept on the phone so the home page opens on them.
final class ShelfMemoryTests: XCTestCase {
    let configuration = APIConfiguration(baseURL: URL(string: "https://shop.example")!)
    let catalogue = #"{"result":{"data":{"json":{"recorded":true}}}}"#

    func memory(at date: Date) -> ShelfMemory {
        ShelfMemory(folder: FileManager.default.temporaryDirectory.appendingPathComponent("shelves-\(UUID().uuidString)"), now: { date })
    }

    func request(_ path: String, method: String = "GET") -> URLRequest {
        var request = URLRequest(url: URL(string: "https://shop.example/api/trpc/\(path)?input=%7B%7D")!)
        request.httpMethod = method
        return request
    }

    /// Kuwait is UTC+3: nine in the evening UTC is already tomorrow there.
    func testTheDayIsKuwaits() {
        let evening = ISO8601DateFormatter().date(from: "2026-10-27T21:00:00Z")!
        XCTAssertEqual(ShelfMemory.kuwaitDay(evening), "2026-10-28")
        XCTAssertEqual(ShelfMemory.kuwaitDay(evening.addingTimeInterval(-1)), "2026-10-27")
    }

    /// A saving is permitted for a day; a remembered one never outlives it.
    func testAnAnswerIsKeptForTheDayItWasReadOn() {
        let morning = ISO8601DateFormatter().date(from: "2026-10-27T06:00:00Z")!
        let folder = FileManager.default.temporaryDirectory.appendingPathComponent("shelves-\(UUID().uuidString)")
        ShelfMemory(folder: folder, now: { morning }).remember(Data(catalogue.utf8), for: request("commerce.products.list"))
        XCTAssertNotNil(ShelfMemory(folder: folder, now: { morning.addingTimeInterval(8 * 3600) }).recall(request("commerce.products.list")))
        XCTAssertNil(ShelfMemory(folder: folder, now: { morning.addingTimeInterval(20 * 3600) }).recall(request("commerce.products.list")))
    }

    /// Nothing about the shopper is kept: the bag, the account, a search, a write.
    func testOnlyThePublicShelvesAreKept() {
        let memory = memory(at: Date())
        for path in ["commerce.cart.get", "auth.me", "search.products", "orders.list"] {
            memory.remember(Data(catalogue.utf8), for: request(path))
            XCTAssertNil(memory.recall(request(path)), path)
        }
        memory.remember(Data(catalogue.utf8), for: request("commerce.products.list", method: "POST"))
        XCTAssertNil(memory.recall(request("commerce.products.list", method: "POST")))
    }

    /// Through the client: an answer read today comes back without a round trip.
    func testTheClientRemembersTheCatalogue() async throws {
        let body = #"{"result":{"data":{"json":{"beauty":27,"electronics":2}}}}"#
        let transport = StubTransport { _ in (200, body) }
        let client = TRPCClient(configuration: configuration, transport: transport, memory: memory(at: Date()))
        XCTAssertNil(client.remembered(API.departmentCounts))
        _ = try await client.call(API.departmentCounts)
        XCTAssertEqual(client.remembered(API.departmentCounts), ["beauty": 27, "electronics": 2])
    }

    /// A refusal is never drawn tomorrow morning as if it were the shelf.
    func testARefusalIsNotKept() async {
        let transport = StubTransport { _ in (500, #"{"error":{"json":{"message":"error.serverProblem","code":-32603,"data":{"code":"INTERNAL_SERVER_ERROR","httpStatus":500}}}}"#) }
        let client = TRPCClient(configuration: configuration, transport: transport, memory: memory(at: Date()), retryPause: .zero)
        _ = try? await client.call(API.departmentCounts)
        XCTAssertNil(client.remembered(API.departmentCounts))
    }
}

/// A catalogue that remembers this morning's shelf and cannot reach the server now.
final class RememberingCatalog: CatalogServicing, @unchecked Sendable {
    let kept: [Product]
    init(kept: [Product]) { self.kept = kept }

    func products(first: Int, department: String?, language: Language) async throws -> [Product] { throw URLError(.notConnectedToInternet) }
    func product(handle: String, language: Language) async throws -> Product? { nil }
    func departmentCounts() async throws -> [String: Int] { throw URLError(.notConnectedToInternet) }
    func bestsellers(language: Language) async throws -> [Product] { throw URLError(.notConnectedToInternet) }
    func trending(language: Language) async throws -> [Product] { throw URLError(.notConnectedToInternet) }
    func stores(language: Language) async throws -> [StoreCard] { throw URLError(.notConnectedToInternet) }
    func store(slug: String, language: Language) async throws -> StorePage? { nil }
    func brands() async throws -> [BrandCount] { throw URLError(.notConnectedToInternet) }
    func contact() async throws -> ShopContact { ShopContact.fallback }
    func search(_ query: String, department: String?, limit: Int, language: Language) async throws -> SearchResult {
        SearchResult(products: [], total: 0, correctedTo: nil)
    }
    func rememberedProducts(first: Int, department: String?, language: Language) -> [Product]? { kept }
}

final class HomeShelfMemoryTests: XCTestCase {
    /// Offline at launch, the home page is this morning's shelf rather than "slow".
    @MainActor
    func testTheHomePageOpensOnTodaysShelfWhenTheServerIsSlow() async throws {
        let products = try await Fixtures.products()
        var warmed: [Product] = []
        let shelf = HomeShelf(catalog: RememberingCatalog(kept: products), warm: { warmed += $0 })
        await shelf.load(language: .en)
        XCTAssertEqual(shelf.catalogue.value?.count, products.count)
        XCTAssertFalse(warmed.isEmpty, "the remembered shelf's photos are fetched ahead too")
        XCTAssertTrue(shelf.showingEarlier, "the page says the shelf is this morning's")
    }
}

/// The home page's shelves follow the web's `shelvesFor`: the owner's order,
/// never a product twice, the deep savings on Mega deals, and a row of
/// department tabs only where it could change something.
final class HomeShelfRuleTests: XCTestCase {
    func testTheShelvesFollowTheWebRule() async throws {
        let products = try await Fixtures.products()
        let sold = Array(products.prefix(6))
        let hot = Array(products.suffix(6))
        let shelves = HomeShelf.shelves(products, bestsellers: sold, trending: hot)

        let drawn = [shelves.mega, shelves.deals, shelves.trending, shelves.bestsellers, shelves.newest].flatMap { $0.map(\.id) }
        XCTAssertEqual(drawn.count, Set(drawn).count, "a product is on one shelf at most")
        XCTAssertEqual(Set(drawn), Set(products.map(\.id)), "every live product is on the home page somewhere")
        for product in shelves.mega { XCTAssertGreaterThanOrEqual(product.bestSaving, HomeShelf.megaPercent) }
        for product in shelves.deals { XCTAssertTrue(product.isOnOffer) }
        XCTAssertLessThanOrEqual(shelves.mega.count, HomeShelf.most)
        for shelf in [shelves.deals, shelves.trending, shelves.bestsellers, shelves.newest] {
            XCTAssertLessThanOrEqual(shelf.count, HomeShelf.tabbed)
            XCTAssertTrue(shelf.isEmpty || shelf.count >= HomeShelf.floor || shelf == shelves.newest)
        }
        // Trending picks before Bestsellers, so what is hot is not a bestseller too.
        XCTAssertTrue(Set(shelves.trending.map(\.id)).isDisjoint(with: shelves.bestsellers.map(\.id)))
    }

    func testTheDepartmentTabsNarrowOrAreNotOffered() async throws {
        let products = try await Fixtures.products()
        let tabs = HomeShelf.departmentTabs(products)
        for tab in tabs {
            XCTAssertGreaterThanOrEqual(tab.products.count, HomeShelf.minTab)
            let name = ReferenceData.shared.departments.first { $0.slug == tab.slug }?.name ?? ""
            XCTAssertTrue(tab.products.allSatisfy { $0.productType == name || $0.tags.contains(name) })
        }
        // One department holding the whole shelf is "All" said twice: no row.
        if let first = tabs.first {
            XCTAssertEqual(HomeShelf.departmentTabs(first.products), [])
        }
        XCTAssertEqual(HomeShelf.departmentTabs([]), [])
    }
}

/// What this phone looked at lately, kept on the phone: the web's
/// `recentlyViewed` rule — newest first, once, two dozen at most, nothing
/// older than the window, and Clear forgetting it all.
final class RecentlyViewedTests: XCTestCase {
    @MainActor
    func testRemembersNewestFirstOnceAndForgetsOnClear() {
        let defaults = UserDefaults(suiteName: "RecentlyViewedTests-\(UUID().uuidString)")!
        var clock = Date(timeIntervalSince1970: 1_000_000)
        let viewed = RecentlyViewed(defaults: defaults, now: { clock })
        XCTAssertEqual(viewed.ids, [])
        viewed.remember("1")
        clock = clock.addingTimeInterval(60)
        viewed.remember("2")
        clock = clock.addingTimeInterval(60)
        viewed.remember("1")
        XCTAssertEqual(viewed.ids, ["1", "2"])
        viewed.remember("")
        viewed.remember(String(repeating: "x", count: 300))
        XCTAssertEqual(viewed.ids, ["1", "2"])

        // Kept across a launch, and read back newest first.
        let again = RecentlyViewed(defaults: defaults, now: { clock })
        XCTAssertEqual(again.ids, ["1", "2"])

        // Older than the window, it is gone.
        let later = RecentlyViewed(defaults: defaults, now: { clock.addingTimeInterval((RecentlyViewed.days + 1) * 24 * 60 * 60) })
        XCTAssertEqual(later.ids, [])

        for index in 0..<(RecentlyViewed.most + 5) {
            clock = clock.addingTimeInterval(1)
            viewed.remember("p\(index)")
        }
        XCTAssertEqual(viewed.ids.count, RecentlyViewed.most)
        XCTAssertEqual(viewed.ids.first, "p\(RecentlyViewed.most + 4)")

        // One off with its cross; several, or all, with Delete (n) — kept across a launch.
        viewed.forget("p\(RecentlyViewed.most + 4)")
        XCTAssertEqual(viewed.ids.first, "p\(RecentlyViewed.most + 3)")
        viewed.forget(["p\(RecentlyViewed.most + 3)", "p\(RecentlyViewed.most + 1)", "never-viewed"])
        XCTAssertEqual(Array(viewed.ids.prefix(2)), ["p\(RecentlyViewed.most + 2)", "p\(RecentlyViewed.most)"])
        XCTAssertEqual(RecentlyViewed(defaults: defaults, now: { clock }).ids, viewed.ids)
        viewed.forget(viewed.ids)
        XCTAssertEqual(viewed.ids, [])
        XCTAssertEqual(RecentlyViewed(defaults: defaults, now: { clock }).ids, [])

        viewed.remember("again")
        viewed.clear()
        XCTAssertEqual(viewed.ids, [])
        XCTAssertEqual(RecentlyViewed(defaults: defaults, now: { clock }).ids, [])
    }
}

/// The seasons and the occasions follow the web's `occasions.ts`, from the
/// same exported table: the fixed dates and the Hijri ones, Kuwait's day, and
/// a store's tag in either language however it was typed.
final class OccasionTests: XCTestCase {
    private func on(_ iso: String) -> [String] {
        let date = ISO8601DateFormatter().date(from: iso)!
        return ReferenceData.shared.occasionsOn(date).map(\.slug)
    }

    @MainActor
    func testTheCalendarIsExportedWholeAndNamedInBothLanguages() {
        let occasions = ReferenceData.shared.occasions
        XCTAssertEqual(occasions.map(\.slug), ["ramadan", "eid-al-fitr", "eid-al-adha", "national-day", "mothers-day", "summer", "back-to-school", "halloween", "winter", "new-year"])
        let english = LanguageSettings(defaults: UserDefaults(suiteName: "OccasionTests-en")!)
        english.set(.en)
        let arabic = LanguageSettings(defaults: UserDefaults(suiteName: "OccasionTests-ar")!)
        arabic.set(.ar)
        for occasion in occasions {
            XCTAssertNotEqual(english.t(occasion.label), occasion.label)
            XCTAssertNotEqual(arabic.t(occasion.label), occasion.label)
        }
    }

    func testTheWindowsFollowTheWebsOnTheSameDates() {
        XCTAssertEqual(on("2026-08-20T09:00:00Z"), ["back-to-school"])
        XCTAssertEqual(on("2026-07-01T09:00:00Z"), ["summer"])
        XCTAssertEqual(on("2026-10-20T09:00:00Z"), ["halloween"])
        XCTAssertEqual(on("2026-12-25T09:00:00Z"), ["winter", "new-year"])
        XCTAssertEqual(on("2026-01-20T09:00:00Z"), ["winter"])
        XCTAssertEqual(on("2026-11-02T09:00:00Z"), [])
        // Ramadan 1447 begins 18 February 2026; Shawwal 20 March; Dhu al-Hijja 18 May.
        XCTAssertEqual(on("2026-02-20T09:00:00Z"), ["ramadan", "national-day"])
        XCTAssertEqual(on("2026-03-01T09:00:00Z"), ["ramadan"])
        XCTAssertEqual(on("2026-03-22T09:00:00Z"), ["eid-al-fitr"])
        XCTAssertEqual(on("2026-05-24T09:00:00Z"), ["eid-al-adha"])
        // At 01:00 in Kuwait the window has opened, though it is still the day before in UTC.
        XCTAssertEqual(on("2026-08-10T22:00:00Z"), ["back-to-school"])
        XCTAssertEqual(on("2026-08-10T20:00:00Z"), ["summer"])
        XCTAssertTrue(Occasion.inWindow(month: 12, day: 20, from: [12, 15], to: [1, 7]))
        XCTAssertFalse(Occasion.inWindow(month: 1, day: 8, from: [12, 15], to: [1, 7]))
    }

    func testAStoresTagPutsAProductOnTheOccasion() async throws {
        let school = try XCTUnwrap(ReferenceData.shared.occasion(slug: "back-to-school"))
        for tag in ["Back to School", "back-to-school", "BACK_TO_SCHOOL", "school", "العودة إلى المدارس", "العودة الى المدارس", "مدرسة", "المدرسه"] {
            XCTAssertTrue(school.matches(tags: ["sale", tag]), tag)
        }
        XCTAssertFalse(school.matches(tags: ["summer", "sale"]))
        XCTAssertFalse(school.matches(tags: []))
        XCTAssertEqual(Occasion.fold("Back-to-School!"), "backtoschool")
        XCTAssertEqual(Occasion.fold("العودة إلى المدارس"), Occasion.fold("العودة الى المدارس"))
        XCTAssertEqual(Occasion.fold("رَمَضان"), "رمضان")
    }

    /// On the home page an occasion's shelf is the tagged products the deals
    /// did not take, from four, only while its shopping is on — checked with
    /// a calendar of the test's own over the recorded catalogue.
    func testTheHomePageDrawsAnOccasionFromTheTagsWhileItIsOn() async throws {
        let products = try await Fixtures.products()
        // The recorded catalogue carries no tags, so the shelf is empty there; a catalogue with some proves the rest.
        let tag = products.flatMap(\.tags).first ?? "nothing-is-tagged-with-this"
        let always = Occasion(slug: "test-season", label: "occasion.summer", tags: [tag], window: .init(calendar: "gregorian", from: [1, 1], to: [12, 31]))
        let never = Occasion(slug: "never", label: "occasion.winter", tags: [tag], window: .init(calendar: "gregorian", from: [2, 30], to: [2, 31]))
        let shelves = HomeShelf.shelves(products, bestsellers: [], now: Date(), occasions: [always, never])
        let plain = HomeShelf.shelves(products, bestsellers: [], now: Date(), occasions: [])
        let tagged = products.filter { always.matches($0) && !plain.mega.contains($0) && !plain.deals.contains($0) }
        if tagged.count >= HomeShelf.floor {
            XCTAssertEqual(shelves.occasions.map(\.slug), ["test-season"])
            XCTAssertEqual(Set(shelves.occasions[0].products.map(\.id)), Set(tagged.prefix(HomeShelf.most).map(\.id)))
            XCTAssertTrue(Set(shelves.trending.map(\.id) + shelves.bestsellers.map(\.id) + shelves.newest.map(\.id)).isDisjoint(with: shelves.occasions[0].products.map(\.id)))
        } else {
            XCTAssertEqual(shelves.occasions, [])
        }
        XCTAssertEqual(HomeShelf.shelves(products, bestsellers: [], now: Date(), occasions: [never]).occasions, [])
    }
}

/// NetLet's own occasions (`Shared/commerce/occasionDesk.ts`): the desk's
/// rules on the TypeScript's own cases, what a curated occasion shows, the
/// home page's merge with the calendar, and the desk's answers as a real
/// server recorded them for an administrator.
final class CuratedOccasionTests: XCTestCase {
    private func draft(_ change: (inout OccasionDraft) -> Void = { _ in }) -> OccasionDraft {
        var draft = OccasionDraft(slug: "white-friday", title: "White Friday", titleAr: "الجمعة البيضاء", imageUrl: nil,
                                  startsOn: "2026-11-20", endsOn: "2026-11-30")
        change(&draft)
        return draft
    }

    private func day(_ iso: String) -> Date {
        ISO8601DateFormatter().date(from: "\(iso)T06:00:00Z")!
    }

    /// A product from the recording, under another id and with the tags given.
    private func product(_ id: String, _ tags: [String] = []) throws -> Product {
        let data = Bundle.main.resource("demo.occasions.live.curated", "json")
        let root = try XCTUnwrap(try JSONSerialization.jsonObject(with: data) as? [String: Any])
        let result = try XCTUnwrap(root["result"] as? [String: Any])
        let answer = try XCTUnwrap((result["data"] as? [String: Any])?["json"] as? [String: Any])
        let occasions = try XCTUnwrap(answer["occasions"] as? [[String: Any]])
        var template = try XCTUnwrap((occasions.first?["products"] as? [[String: Any]])?.first)
        template["id"] = id
        template["handle"] = "product-\(id)"
        template["tags"] = tags
        return try TRPCClient.makeDecoder().decode(Product.self, from: JSONSerialization.data(withJSONObject: template))
    }

    func testAnAddressIsLowerCaseLettersDigitsAndSingleHyphens() {
        for good in ["white-friday", "eid2027", "a", "back-to-school"] { XCTAssertTrue(OccasionRules.isSlug(good), good) }
        for bad in ["", "White-Friday", "white friday", "-white", "white-", "white--friday", "عيد", String(repeating: "a", count: 41)] {
            XCTAssertFalse(OccasionRules.isSlug(bad), bad)
        }
        XCTAssertEqual(OccasionRules.slug("White Friday 2026!"), "white-friday-2026")
        XCTAssertEqual(OccasionRules.slug("  Mother's   Day "), "mother-s-day")
        XCTAssertEqual(OccasionRules.slug("الجمعة البيضاء"), "occasion")
        XCTAssertTrue(OccasionRules.isSlug(OccasionRules.slug("A very long name for an occasion that goes on and on and on")))
    }

    func testWhatIsWrongIsNamedByItsBoxAndEveryProblemIsASentence() {
        XCTAssertEqual(OccasionRules.problems(draft()), [:])
        XCTAssertNil(OccasionRules.first([:]))
        let problems = OccasionRules.problems(draft {
            $0.title = " "
            $0.titleAr = ""
            $0.slug = "White Friday"
            $0.imageUrl = "https://example.com/a.jpg"
            $0.startsOn = "2026-11-30"
            $0.endsOn = "2026-11-20"
        })
        XCTAssertEqual(problems, [
            .title: "occasions.needTitle",
            .titleAr: "occasions.needTitleAr",
            .slug: "occasions.badSlug",
            .imageUrl: "occasions.badPicture",
            .endsOn: "occasions.endsBeforeStart",
        ])
        for key in problems.values { XCTAssertTrue(Phrasebook.shared.has(key), key) }
        XCTAssertEqual(OccasionRules.first(problems)?.field, .title)
        XCTAssertEqual(OccasionRules.first(problems)?.problem, "occasions.needTitle")
        XCTAssertEqual(OccasionRules.problems(draft { $0.title = String(repeating: "x", count: 81) })[.title], "occasions.titleTooLong")
        XCTAssertEqual(OccasionRules.problems(draft { $0.titleAr = "اتصل 99887766" })[.titleAr], "occasions.contactDetails")
    }

    func testOneOfNetLetsOwnWantsBothDaysAndACalendarOccasionMayKeepTheCalendars() {
        XCTAssertEqual(OccasionRules.problems(draft { $0.startsOn = nil; $0.endsOn = nil }), [.startsOn: "occasions.needDates"])
        XCTAssertEqual(OccasionRules.problems(draft { $0.slug = "winter"; $0.startsOn = nil; $0.endsOn = nil }), [:])
        XCTAssertEqual(OccasionRules.problems(draft { $0.endsOn = nil }), [.endsOn: "occasions.needBothDates"])
        XCTAssertEqual(OccasionRules.problems(draft { $0.startsOn = "" }), [.startsOn: "occasions.needBothDates"])
        XCTAssertEqual(OccasionRules.problems(draft { $0.startsOn = "2026-02-30" })[.startsOn], "occasions.badDate")
        XCTAssertEqual(OccasionRules.problems(draft { $0.endsOn = "soon" })[.endsOn], "occasions.badDate")
        XCTAssertEqual(OccasionRules.problems(draft { $0.startsOn = "2026-01-01"; $0.endsOn = "2027-01-01" }), [:])
        XCTAssertEqual(OccasionRules.problems(draft { $0.startsOn = "2026-01-01"; $0.endsOn = "2027-01-02" })[.endsOn], "occasions.tooLong")
        XCTAssertEqual(OccasionRules.problems(draft { $0.startsOn = "2026-11-20"; $0.endsOn = "2026-11-20" }), [:])
        XCTAssertEqual(OccasionRules.problems(draft { $0.imageUrl = "/media/abcdefghijklmnop.webp" }), [:])
        XCTAssertTrue(OccasionRules.isCalendar("halloween"))
        XCTAssertFalse(OccasionRules.isCalendar("white-friday"))
    }

    func testAStoresTagCountsByTheAddressOrEitherNameFolded() throws {
        let friday = CuratedOccasion(slug: "white-friday", title: "White Friday", titleAr: "الجمعة البيضاء", imageUrl: nil, includeTagged: true)
        for tag in ["white-friday", "White Friday", "WHITEFRIDAY", "الجمعة البيضاء", "الجمعه البيضاء"] {
            XCTAssertEqual(friday.products(chosen: [], catalogue: [try product("1", [tag])]).count, 1, tag)
        }
        XCTAssertFalse(friday.keys().contains("blackfriday"))

        // Taken over under another name, the calendar's own words still count.
        let school = CuratedOccasion(slug: "back-to-school", title: "School season 2027", titleAr: "موسم المدارس", imageUrl: nil, includeTagged: true)
        let catalogue = [try product("1", ["Back to School"]), try product("2", ["مدرسة"]), try product("3", ["school season 2027"]), try product("4", ["winter"])]
        XCTAssertEqual(school.products(chosen: [], catalogue: catalogue).map(\.id), ["1", "2", "3"])
    }

    func testTheChosenComeFirstInTheirOrderThenTheTaggedEachOnce() throws {
        let friday = CuratedOccasion(slug: "white-friday", title: "White Friday", titleAr: "الجمعة البيضاء", imageUrl: nil, includeTagged: true)
        let chosen = [try product("9"), try product("3", ["white friday"]), try product("9")]
        let catalogue = [try product("1", ["white friday"]), try product("3", ["white friday"]), try product("2"), try product("4", ["White-Friday"])]
        XCTAssertEqual(friday.products(chosen: chosen, catalogue: catalogue).map(\.id), ["9", "3", "1", "4"])
        let chosenAlone = CuratedOccasion(slug: friday.slug, title: friday.title, titleAr: friday.titleAr, imageUrl: nil, includeTagged: false)
        XCTAssertEqual(chosenAlone.products(chosen: chosen, catalogue: catalogue).map(\.id), ["9", "3"])
        XCTAssertEqual(friday.name(.ar), "الجمعة البيضاء")
        XCTAssertEqual(friday.name(.en), "White Friday")
        XCTAssertEqual(CuratedOccasion(slug: "x", title: "White Friday", titleAr: " ", imageUrl: nil, includeTagged: true).name(.ar), "White Friday")
    }

    /// The home page draws NetLet's own first — what was chosen whole and in its
    /// order — and the calendar's after, but for one NetLet took over or switched off.
    func testTheHomePageDrawsNetLetsOwnFirstAndTheCalendarAfter() async throws {
        let curatedClient = TRPCClient(configuration: Fixtures.client.configuration, transport: DemoTransport(variant: "curated"))
        let live = try await curatedClient.call(API.liveOccasions, .init(locale: "en"))
        XCTAssertTrue(live.ready)
        XCTAssertEqual(live.occasions.map(\.occasion.slug), ["winter", "white-friday"])
        XCTAssertEqual(live.replaced, ["winter", "halloween"])

        let products = try await Fixtures.products()
        let shelves = HomeShelf.shelves(products, bestsellers: [], now: day("2026-11-12"), curated: live)
        // Winter has one product chosen and nothing tagged in this catalogue: under four, so not drawn.
        XCTAssertEqual(shelves.occasions.map(\.slug), ["white-friday"])
        let friday = try XCTUnwrap(shelves.occasions.first)
        XCTAssertEqual(friday.products.map(\.id), ["11", "12", "14", "20"])
        XCTAssertNil(friday.occasion)
        XCTAssertEqual(friday.curated?.imageUrl, live.occasions[1].occasion.imageUrl)
        XCTAssertEqual(HomeShelf.shelves(products, bestsellers: [], now: day("2026-11-12"), curated: live, occasionsDrawn: false).occasions, [])

        // Four products the stores tagged for winter, and a winter that is always on.
        let tagged = try (1...4).map { try product("t\($0)", ["winter"]) }
        let always = Occasion(slug: "winter", label: "occasion.winter", tags: ["winter"], window: .init(calendar: "gregorian", from: [1, 1], to: [12, 31]))
        let plain = HomeShelf.shelves(tagged, bestsellers: [], now: day("2026-11-12"), occasions: [always], curated: .empty)
        XCTAssertEqual(plain.occasions.map(\.slug), ["winter"])
        XCTAssertNotNil(plain.occasions.first?.occasion, "the calendar's own")
        let taken = LiveOccasions(ready: true, occasions: [], replaced: ["winter"])
        XCTAssertEqual(HomeShelf.shelves(tagged, bestsellers: [], now: day("2026-11-12"), occasions: [always], curated: taken).occasions, [],
                       "taken over or switched off, the calendar does not draw it")
        // NetLet's winter takes the stores' winter tags as well as its own pick.
        let mine = HomeShelf.shelves(tagged, bestsellers: [], now: day("2026-11-12"), occasions: [always], curated: live)
        XCTAssertEqual(mine.occasions.map(\.slug), ["winter", "white-friday"])
        XCTAssertEqual(mine.occasions.first?.products.map(\.id), ["19", "t1", "t2", "t3", "t4"])
        XCTAssertNotNil(mine.occasions.first?.curated)
    }

    func testAnOccasionsPageDecodes() async throws {
        let curatedClient = TRPCClient(configuration: Fixtures.client.configuration, transport: DemoTransport(variant: "curated"))
        let page = try await curatedClient.call(API.occasionPage, .init(slug: "white-friday", locale: "en"))
        XCTAssertEqual(page.occasion?.slug, "white-friday")
        XCTAssertFalse(page.hidden)
        XCTAssertEqual(page.products.map(\.id), ["11", "12", "14", "20"])
        let none = try await Fixtures.client.call(API.occasionPage, .init(slug: "halloween", locale: "en"))
        XCTAssertNil(none.occasion)
        let calendarOnly = try await Fixtures.client.call(API.liveOccasions, .init(locale: "en"))
        XCTAssertTrue(calendarOnly.occasions.isEmpty)
    }

    /// The desk as a real server listed it for an administrator.
    func testTheDeskDecodes() async throws {
        let admin = TRPCClient(configuration: Fixtures.client.configuration, transport: DemoTransport(variant: "admin"))
        let desk = try await admin.call(API.occasionDesk)
        XCTAssertTrue(desk.ready)
        XCTAssertEqual(desk.rows.map(\.slug), ["halloween", "winter", "white-friday"])
        XCTAssertEqual(desk.rows.map(\.status), ["hidden", "published", "published"])
        XCTAssertEqual(desk.rows.first { $0.slug == "white-friday" }?.season, OccasionSeason(state: "on", daysLeft: 6))
        XCTAssertEqual(desk.calendar.map(\.slug), ReferenceData.shared.occasions.map(\.slug))
        XCTAssertEqual(desk.calendar.first { $0.slug == "halloween" }?.row?.status, "hidden")
        for row in desk.rows {
            XCTAssertTrue(Phrasebook.shared.has(OccasionRules.statusKey(row.status)), row.status)
            XCTAssertEqual(row.calendar, OccasionRules.isCalendar(row.slug))
        }

        let detail = try await admin.call(API.occasionGet, .init(id: 3))
        XCTAssertEqual(detail.occasion.slug, "white-friday")
        XCTAssertEqual(detail.products.map(\.id), [11, 12, 14, 20])
        XCTAssertTrue(detail.products.allSatisfy(\.live))
        XCTAssertEqual(OccasionRules.problems(OccasionDraft(slug: detail.occasion.slug, title: detail.occasion.title, titleAr: detail.occasion.titleAr,
                                                           imageUrl: detail.occasion.imageUrl, startsOn: detail.occasion.startsOn, endsOn: detail.occasion.endsOn)), [:],
                       "what the server saved, the rules accept")

        let sent = try TRPCClient.encodeInput(API.OccasionSave(id: OrNull<Int>(nil), occasion: OccasionDraft(slug: "winter", title: "Winter", titleAr: "الشتاء")))
        XCTAssertTrue(sent.contains(#""id":null"#), sent)
        XCTAssertTrue(sent.contains(#""startsOn":null"#), sent)
        XCTAssertTrue(sent.contains(#""productIds":[]"#), sent)
    }

    func testTheDeskHasPagesOfItsOwn() {
        XCTAssertEqual(PortalPage("/admin/occasions"), .occasions)
        XCTAssertEqual(PortalPage("/admin/occasions/new"), .occasion(nil, from: nil))
        XCTAssertEqual(PortalPage("/admin/occasions/new?from=winter"), .occasion(nil, from: "winter"))
        XCTAssertEqual(PortalPage("/admin/occasions/3"), .occasion(3, from: nil))
        XCTAssertNil(PortalPage("/admin/occasions/x"))
        XCTAssertEqual(OccasionRules.limits.titleMax, 80)
        XCTAssertEqual(OccasionRules.limits.maxProducts, 60)
    }
}

/// Each store's delivery in the bag (migration 0085): what the row beside the
/// car reads, what a change sends, and the words for a day and a window.
final class StoreDeliveryTests: XCTestCase {
    func testTheRecordedBagSaysEachStoresDelivery() async throws {
        let cart = try await Fixtures.cart()
        let stores = try XCTUnwrap(cart.stores, "the bag says each store's delivery")
        XCTAssertEqual(cart.slotsReady, true)
        // One store per store with a line in the bag, named as its lines name it.
        let ids = Set(cart.items.compactMap { $0.vendor?.id })
        XCTAssertEqual(Set(stores.map(\.vendorId)), ids)
        let grocer = try XCTUnwrap(stores.first)
        XCTAssertEqual(grocer.choice, "regular")
        XCTAssertFalse(grocer.isFast)
        XCTAssertNil(grocer.fast, "Gulf Grocers offers no Express")
        XCTAssertEqual(grocer.door, .order)
        XCTAssertEqual(grocer.days.count, 7, "seven working days from the store's earliest")
        XCTAssertTrue(grocer.days.allSatisfy { !$0.windows.isEmpty })
        XCTAssertNil(grocer.slot)
        XCTAssertFalse(grocer.slotGone)
        // The standard fee is the parcel's own.
        XCTAssertEqual(grocer.standard.fee?.fils, cart.delivery.perVendor.first { $0.vendorId == grocer.vendorId }?.fee.fils)
    }

    func testTheDoorIsTheOrdersASavedAddressOrSeveral() throws {
        func door(_ value: String) throws -> CartStoreDelivery.Door {
            let json = #"{"vendorId":2,"choice":"mixed","fast":{"fee":{"amount":"3.000","currencyCode":"KWD"},"speed":"same_day"},"standard":{"fee":null,"freeOver":null},"addressId":"# + value + #","days":[],"slot":{"date":"2020-01-05","window":"evening"},"slotState":"gone"}"#
            return try JSONDecoder().decode(CartStoreDelivery.self, from: Data(json.utf8)).door
        }
        XCTAssertEqual(try door("null"), .order)
        XCTAssertEqual(try door("12"), .saved(12))
        XCTAssertEqual(try door(#""mixed""#), .mixed)
        let gone = try JSONDecoder().decode(CartStoreDelivery.self, from: Data(#"{"vendorId":2,"choice":"fast","standard":{"fee":null,"freeOver":null},"addressId":null,"slot":{"date":"2020-01-05","window":"evening"},"slotState":"gone"}"#.utf8))
        XCTAssertTrue(gone.isFast)
        XCTAssertTrue(gone.slotGone)
        XCTAssertEqual(gone.slot, DeliverySlot(date: "2020-01-05", window: "evening"))
        XCTAssertEqual(gone.days, [], "a store answering no days offers none")
    }

    func testAChangeSendsOnlyWhatChanged() throws {
        func sent(_ change: API.StoreDeliveryChange) throws -> [String: Any] {
            let data = try JSONEncoder().encode(API.StoreDeliveryInput(cartId: "c", vendorId: 2, change: change))
            return try XCTUnwrap(JSONSerialization.jsonObject(with: data) as? [String: Any])
        }
        let express = try sent(.init(choice: "fast"))
        XCTAssertEqual(express["choice"] as? String, "fast")
        XCTAssertNil(express["addressId"], "the door is left alone")
        XCTAssertNil(express["slot"], "the day is left alone")
        // The order's own door and no preferred day are both a null, sent.
        let cleared = try sent(.init(door: .order, slot: .some(nil)))
        XCTAssertTrue(cleared["addressId"] is NSNull)
        XCTAssertTrue(cleared["slot"] is NSNull)
        let chosen = try sent(.init(door: .saved(7), slot: DeliverySlot(date: "2026-11-18", window: "evening")))
        XCTAssertEqual(chosen["addressId"] as? Int, 7)
        XCTAssertEqual((chosen["slot"] as? [String: String])?["window"], "evening")
    }

    @MainActor
    func testADayIsTodayTomorrowOrItsDateAndAWindowItsHours() {
        let english = LanguageSettings(defaults: UserDefaults(suiteName: "StoreDeliveryTests-en")!)
        english.set(.en)
        let now = Date()
        XCTAssertEqual(SlotWords.day(StoreRules.kuwaitDay(now), english, now: now), "Today")
        XCTAssertEqual(SlotWords.day(StoreRules.kuwaitDay(now.addingTimeInterval(86_400)), english, now: now), "Tomorrow")
        let later = SlotWords.day("2030-03-05", english, now: now)
        XCTAssertNotEqual(later, "2030-03-05", "a later day is said as a date")
        let line = SlotWords.slot(DeliverySlot(date: StoreRules.kuwaitDay(now), window: "evening"), english)
        XCTAssertTrue(line.hasPrefix("Today"), line)
        XCTAssertTrue(line.contains("Evening"), line)
        XCTAssertTrue(line.contains("4 – 9pm"), line)
    }
}

/// Paying a cash order online instead, and the code at the door (0086).
final class OnlinePaymentTests: XCTestCase {
    let client = Fixtures.client

    private func recorded(_ variant: String) -> TRPCClient {
        TRPCClient(configuration: client.configuration, transport: DemoTransport(variant: variant))
    }

    /// The payable order offers NetLet's test page, the figure sent is the one
    /// shown, and the page's answers decode.
    func testACashOrderPaysOnlineAtTheFigureShown() async throws {
        let read = try await recorded("payable").call(API.order, .init(reference: "NL-20261112-FQ3FX"))
        let order = try XCTUnwrap(read)
        XCTAssertTrue(order.paymentChange.open, "nothing has been handed over")
        XCTAssertTrue(order.paymentChange.live, "the test page is switched on")
        XCTAssertEqual(order.paymentChange.method, "cod")
        XCTAssertNil(order.paymentChange.paidOnline)
        XCTAssertNil(order.handover, "nothing is on its way, so there is nothing to scan")
        let owed = order.owedNow ?? order.order.grandTotal
        let started = try await client.call(API.paymentStart, .init(reference: order.order.reference, method: "knet", expectOwed: owed.amount))
        XCTAssertEqual(started.amount, owed)
        XCTAssertEqual(started.reference, order.order.reference)
        let pageRead = try await client.call(API.paymentGet, .init(paymentId: started.paymentId))
        let page = try XCTUnwrap(pageRead)
        XCTAssertEqual(page.status, "started")
        XCTAssertTrue(page.test, "the page says it takes no money")
        let paid = try await client.call(API.paymentTest, .init(paymentId: started.paymentId, outcome: "paid"))
        XCTAssertEqual(paid.status, "paid")
        XCTAssertEqual(OnlineMethodWords.title(paid.method), "checkout.payKnet")
    }

    /// On its way, the order carries the QR and the code; the QR is the
    /// portal's scan address, and both come back to the same token.
    @MainActor
    func testAnOrderOnItsWayCarriesTheCodeTheDriverScans() async throws {
        let read = try await recorded("ontheway").call(API.order, .init(reference: "NL-20261104-HMGQQ"))
        let order = try XCTUnwrap(read)
        let paid = try XCTUnwrap(order.paymentChange.paidOnline)
        XCTAssertEqual(paid.method, "knet")
        XCTAssertTrue(paid.test)
        XCTAssertFalse(order.paymentChange.open, "paid once is paid")
        let handover = try XCTUnwrap(order.handover)
        XCTAssertEqual(handover.code.count, HandoverRules.codeLength)
        XCTAssertEqual(HandoverRules.normalise(handover.spacedCode.lowercased()), handover.code, "read out with a space, typed in lower case")
        XCTAssertEqual(HandoverRules.token(fromScan: try XCTUnwrap(handover.url)), handover.token)
        XCTAssertEqual(HandoverRules.token(fromScan: handover.token), handover.token)
        XCTAssertNotNil(HandoverCard.qr(try XCTUnwrap(handover.url)), "the QR draws")
        let english = LanguageSettings(defaults: UserDefaults(suiteName: "OnlinePaymentTests-en")!)
        english.set(.en)
        XCTAssertEqual(OrderWording.payment(status: order.order.status, method: order.order.paymentMethod, language: english), "Paid online")
        XCTAssertEqual(OrderWording.payment(status: "pending_payment", method: "cod", language: english), "Pay on delivery")
    }

    /// The board says which parcels were paid online, and the scan hands one over.
    func testTheBoardAndTheScanSayPaidOnline() async throws {
        let board = try await recorded("admin").call(API.dispatchBoard, .init(state: "transit"))
        let online = try XCTUnwrap(board.parcels.first { $0.paidOnline != nil })
        XCTAssertEqual(online.paidOnline?.method, "knet")
        XCTAssertTrue(board.parcels.contains { $0.paidOnline == nil && $0.paymentMethod == "cod" }, "a cash parcel beside it")
        let answer = try await client.call(API.handOver, HandoverAsk(token: "h1.2.T99SFSGNpkzWt8ByPk6yn6CF"))
        XCTAssertEqual(answer.payment.kind, "online")
        XCTAssertTrue(answer.done, "paid online is one step")
        XCTAssertFalse(answer.parcels.isEmpty)
    }

    /// `normaliseHandoverCode` and `tokenFromScan`, on the TypeScript's cases.
    func testTheCodeAndTheTokenFollowTheSharedRule() {
        XCTAssertEqual(HandoverRules.normalise(" abcd-efgh "), "ABCDEFGH")
        XCTAssertEqual(HandoverRules.normalise("ab cd ٢٣٤٦"), "ABCD2346")
        XCTAssertNil(HandoverRules.normalise("ABCDEFG0"), "a letter the alphabet left out is not guessed at")
        XCTAssertNil(HandoverRules.normalise("ABCDEFG"))
        let signature = "AbCdEfGhIjKlMnOpQrStUvWx"
        let token = "h1.42.\(signature)"
        XCTAssertTrue(HandoverRules.isToken(token))
        XCTAssertFalse(HandoverRules.isToken("h1.0.\(signature)"))
        XCTAssertFalse(HandoverRules.isToken("h1.99999999999.\(signature)"))
        XCTAssertFalse(HandoverRules.isToken("h1.9999999999.\(signature)"), "past what a Postgres integer holds")
        XCTAssertFalse(HandoverRules.isToken("h1.42.short"))
        XCTAssertFalse(HandoverRules.isToken("h2.42.\(signature)"))
        XCTAssertEqual(HandoverRules.token(fromScan: "https://vendor.netlet.net/dispatch/scan#h=\(token)"), token)
        XCTAssertEqual(HandoverRules.token(fromScan: token), token)
        XCTAssertNil(HandoverRules.token(fromScan: "https://example.com/"))
    }

    func testANewPayoutAccountSendsItsConfirmationAndHoldsThePayouts() throws {
        // Saving only the percent sends no confirmation at all: the server
        // asks for one only when the account moves (`services/reconfirm.ts`).
        let plain = String(decoding: try JSONEncoder().encode(API.StorePatch(vendorId: 3, subscriptionPercent: .text("5"))), as: UTF8.self)
        XCTAssertFalse(plain.contains("confirm"), plain)
        let moved = String(decoding: try JSONEncoder().encode(API.StorePatch(vendorId: 3, payoutIban: .text("KW81CBKU0000000000001234560101"), confirm: "123456")), as: UTF8.self)
        XCTAssertTrue(moved.contains(#""confirm":"123456""#), moved)

        let decoder = TRPCClient.makeDecoder()
        let held = try decoder.decode(PayoutBatch.self, from: Data(#"""
        {"vendorId":3,"vendorName":"Acme","iban":"KW81CBKU0000000000001234560101","total":"12.500","payable":true,
         "heldUntil":"2026-12-23T10:00:00.000Z","lines":[]}
        """#.utf8))
        XCTAssertNotNil(held.heldUntil)
        XCTAssertFalse(held.preparable, "a store whose account just changed is not prepared")
        // A server before 0098 sends no hold, and the batch is ready as before.
        let before = try decoder.decode(PayoutBatch.self, from: Data(#"""
        {"vendorId":3,"vendorName":"Acme","iban":null,"total":"12.500","payable":true,"lines":[]}
        """#.utf8))
        XCTAssertNil(before.heldUntil)
        XCTAssertTrue(before.preparable)
    }

    /// Where the account is signed in (`auth.sessions`, recorded off the local
    /// server): this phone first and marked, each device named by the
    /// server, its dates read as dates; ending one and ending the rest
    /// answer as the server does, and the id sent is the one it listed.
    func testWhereTheAccountIsSignedInDecodes() async throws {
        let list = try await client.call(API.signedInSessions)
        XCTAssertTrue(list.ready)
        XCTAssertEqual(list.sessions.count, 3)
        XCTAssertTrue(list.sessions[0].current)
        XCTAssertEqual(list.sessions.filter(\.current).count, 1)
        XCTAssertEqual(list.sessions[0].device, "NetLet app on iPhone")
        XCTAssertTrue(list.sessions.contains { $0.device == "Chrome on Windows" })
        XCTAssertTrue(SignedInDevicesCard.onPhone("Safari on iPhone"))
        XCTAssertTrue(SignedInDevicesCard.onPhone("NetLet app on iPhone"))
        XCTAssertFalse(SignedInDevicesCard.onPhone("Chrome on Windows"))
        XCTAssertFalse(SignedInDevicesCard.onPhone(nil))
        let other = try XCTUnwrap(list.sessions.first { !$0.current })
        let sent = String(decoding: try JSONEncoder().encode(API.SessionInput(id: other.id)), as: UTF8.self)
        XCTAssertEqual(sent, #"{"id":"\#(other.id)"}"#)
        let ended = try await client.call(API.endSession, .init(id: other.id))
        XCTAssertTrue(ended.ended)
        XCTAssertFalse(ended.signedOut)
        let rest = try await client.call(API.endOtherSessions)
        XCTAssertEqual(rest.ended, 1)
    }
}
