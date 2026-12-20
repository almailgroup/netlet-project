import Foundation

/// A call to NetLet's tRPC API, typed by what it takes and what it answers.
///
/// The server has no REST routes: every operation is a tRPC procedure under
/// `/api/trpc/<name>`, a query read with GET or a mutation sent with POST.
/// Declaring each one as a value of this type (see `Procedures.swift`) means
/// a call cannot send the wrong shape or read the answer as the wrong type.
struct Procedure<Input: Encodable & Sendable, Output: Decodable & Sendable>: Sendable {
    enum Kind: Sendable {
        case query
        case mutation
    }

    let path: String
    let kind: Kind

    init(query path: String) {
        self.path = path
        kind = .query
    }

    init(mutation path: String) {
        self.path = path
        kind = .mutation
    }
}

/// The input of a procedure that takes none.
struct NoInput: Encodable, Sendable {}

/// Speaks tRPC over HTTP with the server's transformer, superjson.
///
/// superjson wraps a value as `{ "json": … }` (with a `meta` beside it naming
/// which strings are dates), in both directions: a query sends
/// `?input={"json":…}`, a mutation posts the same object, and an answer comes
/// back as `{ "result": { "data": { "json": … } } }` or
/// `{ "error": { "json": { "message", "code", "data": { "code", "httpStatus" } } } }`.
/// Dates arrive as ISO 8601 strings, which the decoder reads.
final class TRPCClient: Sendable {
    let configuration: APIConfiguration
    let transport: HTTPTransport
    /// Where today's public shelves are kept (`ShelfMemory`); none in tests and the demo.
    let memory: ShelfMemory?
    /// How long a read that failed waits before its one more try — the web
    /// client's `retryDelay`.
    let retryPause: Duration
    /// Reads asked in the same moment go as one request (`ReadBatch`); none
    /// in the demo and the tests, which answer one address at a time.
    let batch: ReadBatch?

    init(configuration: APIConfiguration, transport: HTTPTransport, memory: ShelfMemory? = nil, retryPause: Duration = .milliseconds(1500), batching: Bool = false, batchWindow: Duration = ReadBatch.window) {
        self.configuration = configuration
        self.transport = transport
        self.memory = memory
        self.retryPause = retryPause
        batch = batching ? ReadBatch(configuration: configuration, transport: transport, window: batchWindow) : nil
    }

    /// What the server answered today for this call, if it is one whose
    /// answer is kept — drawn while the call is asked again.
    func remembered<Input, Output>(_ procedure: Procedure<Input, Output>, _ input: Input) -> Output? {
        guard let memory, let request = try? makeRequest(procedure, input: input), let data = memory.recall(request) else { return nil }
        return try? TRPCClient.decode(data, status: 200, as: Output.self)
    }

    func remembered<Output>(_ procedure: Procedure<NoInput, Output>) -> Output? {
        guard let memory, let request = try? makeRequest(procedure, input: nil), let data = memory.recall(request) else { return nil }
        return try? TRPCClient.decode(data, status: 200, as: Output.self)
    }

    func call<Input, Output>(_ procedure: Procedure<Input, Output>, _ input: Input) async throws -> Output {
        let request = try makeRequest(procedure, input: input)
        return try await perform(request, as: Output.self)
    }

    func call<Output>(_ procedure: Procedure<NoInput, Output>) async throws -> Output {
        let request = try makeRequest(procedure, input: nil)
        return try await perform(request, as: Output.self)
    }

    // MARK: Requests

    func makeRequest<Input, Output>(_ procedure: Procedure<Input, Output>, input: Input?) throws -> URLRequest {
        let endpoint = configuration.url(path: "/api/trpc/\(procedure.path)")
        var request: URLRequest
        switch procedure.kind {
        case .query:
            if let input, !(input is NoInput) {
                let json = try TRPCClient.encodeInput(input)
                let query = "input=" + TRPCClient.percentEncode(json)
                var components = URLComponents(url: endpoint, resolvingAgainstBaseURL: false)
                components?.percentEncodedQuery = query
                request = URLRequest(url: components?.url ?? endpoint)
            } else {
                request = URLRequest(url: endpoint)
            }
            request.httpMethod = "GET"
        case .mutation:
            request = URLRequest(url: endpoint)
            request.httpMethod = "POST"
            request.setValue("application/json", forHTTPHeaderField: "Content-Type")
            if let input, !(input is NoInput) {
                request.httpBody = Data(try TRPCClient.encodeInput(input).utf8)
            } else {
                request.httpBody = Data(#"{"json":null}"#.utf8)
            }
        }
        request.setValue("application/json", forHTTPHeaderField: "Accept")
        /* This install's device secret, once an administrator has signed in
           here: their rights hold in the app only on an install the owner
           authorised (`AdminDeviceSecret`). A shopper's requests carry none. */
        if AdminDeviceSecret.shared.enabled, let device = AdminDeviceSecret.shared.value {
            request.setValue(device, forHTTPHeaderField: AdminDeviceSecret.header)
        }
        return request
    }

    private struct Wrapped<Value: Encodable>: Encodable {
        let json: Value
    }

    static func encodeInput<Input: Encodable>(_ input: Input) throws -> String {
        let encoder = JSONEncoder()
        encoder.outputFormatting = [.sortedKeys, .withoutEscapingSlashes]
        let data = try encoder.encode(Wrapped(json: input))
        return String(decoding: data, as: UTF8.self)
    }

    /// Everything but the unreserved characters, so `&`, `+` and `=` inside the
    /// JSON cannot be read as separators by the server's query parser.
    static func percentEncode(_ text: String) -> String {
        var allowed = CharacterSet.alphanumerics
        allowed.insert(charactersIn: "-._~")
        return text.addingPercentEncoding(withAllowedCharacters: allowed) ?? text
    }

    // MARK: Answers

    /// A read is asked once more when it failed in a way another try could
    /// change (`APIError.worthAnotherTry`) — a cold start answering 500, a
    /// connection dropped on a lift — as the web client does; a mutation never
    /// is, because the first may have landed and a second would do it twice.
    private func perform<Output: Decodable>(_ request: URLRequest, as type: Output.Type) async throws -> Output {
        do {
            return try await attempt(request, as: type)
        } catch let failure as APIError where request.httpMethod == "GET" && failure.worthAnotherTry {
            do { try await Task.sleep(for: retryPause) } catch { throw APIError.cancelled }
            return try await attempt(request, as: type)
        }
    }

    private func attempt<Output: Decodable>(_ request: URLRequest, as type: Output.Type) async throws -> Output {
        let answer: (Data, HTTPURLResponse)
        do {
            if let batch, request.httpMethod == "GET" {
                answer = try await batch.read(request)
            } else {
                answer = try await transport.send(request)
            }
        } catch {
            throw APIError.from(error)
        }
        let decoded = try TRPCClient.decode(answer.0, status: answer.1.statusCode, as: type)
        // Kept only once it has read as an answer, so a refusal is never drawn tomorrow morning.
        memory?.remember(answer.0, for: request)
        return decoded
    }

    private struct Success<Value: Decodable>: Decodable {
        struct Result: Decodable {
            struct Payload: Decodable {
                let json: Value

                private enum CodingKeys: String, CodingKey { case json }

                /// A procedure that returns nothing answers `null`, and
                /// "it worked" is then all there is to read.
                init(from decoder: Decoder) throws {
                    let container = try decoder.container(keyedBy: CodingKeys.self)
                    if let nothing = Acknowledged() as? Value, (try? container.decodeNil(forKey: .json)) ?? true {
                        json = nothing
                    } else {
                        json = try container.decode(Value.self, forKey: .json)
                    }
                }
            }

            let data: Payload
        }

        let result: Result
    }

    private struct Failure: Decodable {
        struct Wrapper: Decodable {
            struct Body: Decodable {
                struct Details: Decodable {
                    let code: String?
                    let httpStatus: Int?
                    /// The second step's ticket, when the server asks for it.
                    let twoStepTicket: String?
                }

                let message: String
                let data: Details?
            }

            let json: Body
        }

        let error: Wrapper
    }

    static func decode<Output: Decodable>(_ data: Data, status: Int, as type: Output.Type) throws -> Output {
        let decoder = makeDecoder()
        if (200..<300).contains(status) {
            do {
                return try decoder.decode(Success<Output>.self, from: data).result.data.json
            } catch {
                throw APIError.decoding(String(describing: error))
            }
        }
        if let failure = try? decoder.decode(Failure.self, from: data) {
            let body = failure.error.json
            if body.message == "auth.twoStepNeeded", let ticket = body.data?.twoStepTicket, !ticket.isEmpty {
                throw APIError.twoStepNeeded(ticket: ticket)
            }
            throw APIError.server(
                code: body.data?.code ?? "INTERNAL_SERVER_ERROR",
                message: body.message,
                status: body.data?.httpStatus ?? status
            )
        }
        throw APIError.unexpected(status: status)
    }

    static func makeDecoder() -> JSONDecoder {
        let decoder = JSONDecoder()
        decoder.dateDecodingStrategy = .custom { decoder in
            let container = try decoder.singleValueContainer()
            let text = try container.decode(String.self)
            if let date = ISO8601.withFraction.date(from: text) ?? ISO8601.plain.date(from: text) {
                return date
            }
            throw DecodingError.dataCorruptedError(in: container, debugDescription: "Not an ISO 8601 date: \(text)")
        }
        return decoder
    }
}

/// The two shapes a server date takes: with milliseconds, as JavaScript writes
/// them, and without.
enum ISO8601 {
    nonisolated(unsafe) static let withFraction: ISO8601DateFormatter = {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        return formatter
    }()

    nonisolated(unsafe) static let plain: ISO8601DateFormatter = {
        let formatter = ISO8601DateFormatter()
        formatter.formatOptions = [.withInternetDateTime]
        return formatter
    }()
}
