import Foundation
import MoldaRuntime
import Synchronization

/// What a `StubTransport` answers a request with: a response (any status: a transport answers 4xx
/// and 5xx too), or an error thrown as a request that got no answer throws.
public enum StubAnswer: Sendable {
    case response(HTTPResponse)
    case failure(any Error)

    /// `status` with `text` as a JSON body.
    public static func json(status: Int = 200, _ text: String, headers: [String: String] = [:]) -> StubAnswer {
        .response(HTTPResponse(status: status, headers: jsonHeaders(headers), body: Data(text.utf8)))
    }

    /// `status` with `body` encoded as the API writes it (`MoldaJSON.encoder()`: snake_case keys
    /// come from the generated types' own `CodingKeys`).
    public static func json(status: Int = 200, encoding body: some Encodable, headers: [String: String] = [:]) throws -> StubAnswer {
        .response(HTTPResponse(status: status, headers: jsonHeaders(headers), body: try MoldaJSON.encoder().encode(body)))
    }

    /// An answer with no content: 204 unless the spec says otherwise.
    public static func empty(status: Int = 204) -> StubAnswer {
        .response(HTTPResponse(status: status))
    }

    /// The API's refusal: `apiFailureResponse(…)`, which the client throws as `apiFailure(…)`.
    public static func apiFailure(
        status: Int,
        code: String,
        message: String,
        metadata: [String: JSONValue] = [:],
        headers: [String: String] = [:]
    ) -> StubAnswer {
        .response(apiFailureResponse(status: status, code: code, message: message, metadata: metadata, headers: headers))
    }

    /// No answer at all: the client throws it as `networkFailure()`.
    public static var networkFailure: StubAnswer {
        .failure(networkFailureError())
    }

    private static func jsonHeaders(_ headers: [String: String]) -> HTTPHeaders {
        var result = HTTPHeaders()
        result["content-type"] = "application/json"
        for (name, value) in headers.sorted(by: { $0.key < $1.key }) {
            result[name] = value
        }
        return result
    }
}

/// What `StubTransport` throws for a request nobody gave an answer to. The client reports it as
/// `MoldaError.network`, so a spec that forgot a stub fails reading this text, not a timeout.
public struct StubTransportError: Error, CustomStringConvertible, LocalizedError {
    public let method: HTTPMethod
    public let path: String

    public var description: String {
        "StubTransport has no answer for \(method.rawValue) \(path): enqueue one or answer the route"
    }

    public var errorDescription: String? { description }
}

/// A Molda `HTTPTransport` that answers from memory and remembers every request it was sent, the
/// native counterpart of rejecting an axios call with `apiFailure` on the web. Hand it to a
/// generated client (`ClientConfiguration(baseURL:transport:)`) and read what the screen sent.
///
/// A request is answered by its route (`answer(_:_:with:)`, every time it matches, method and path
/// alike), else by the next queued answer (`enqueue`, each used once, in order), else it fails with
/// `StubTransportError`. Every request is recorded, answered or not, after the middlewares ran, as
/// the network would see it.
///
///     let transport = StubTransport()
///     transport.answer(.get, "/customer/profile", with: try .json(encoding: profile))
///     transport.enqueue(.apiFailure(status: 409, code: "profile.conflict", message: "Changed elsewhere"))
///     let api = AcmeCustomerApi(configuration: ClientConfiguration(baseURL: url, transport: transport))
///     …
///     #expect(transport.requests(.patch, "/customer/profile").count == 1)
public final class StubTransport: HTTPTransport {
    private struct Route: Sendable {
        let method: HTTPMethod
        let path: String
        let answer: @Sendable (HTTPRequest) -> StubAnswer
    }

    private struct State: Sendable {
        var routes: [Route] = []
        var queued: [StubAnswer] = []
        var requests: [HTTPRequest] = []
    }

    private let state = Mutex(State())

    public init() {}

    /// Answers every `method` request to `path` (the request's path, without its query) with
    /// `answer`, replacing what that route answered before.
    public func answer(_ method: HTTPMethod, _ path: String, with answer: StubAnswer) {
        self.answer(method, path) { _ in answer }
    }

    /// Answers every `method` request to `path` with what `answer` makes of it: an echo, a page
    /// picked from the query.
    public func answer(_ method: HTTPMethod, _ path: String, with answer: @escaping @Sendable (HTTPRequest) -> StubAnswer) {
        state.withLock { state in
            state.routes.removeAll { $0.method == method && $0.path == path }
            state.routes.append(Route(method: method, path: path, answer: answer))
        }
    }

    /// Queues answers for the requests no route answers, the first for the first one.
    public func enqueue(_ answers: StubAnswer...) {
        state.withLock { $0.queued.append(contentsOf: answers) }
    }

    /// Every request sent so far, in order.
    public var requests: [HTTPRequest] {
        state.withLock { $0.requests }
    }

    /// The requests sent with `method` to `path`, in order.
    public func requests(_ method: HTTPMethod, _ path: String) -> [HTTPRequest] {
        requests.filter { $0.method == method && $0.path == path }
    }

    /// The queued answers no request has used yet: a spec can check none was left.
    public var unusedAnswerCount: Int {
        state.withLock { $0.queued.count }
    }

    /// Forgets the routes, the queue and the requests.
    public func reset() {
        state.withLock { $0 = State() }
    }

    public func send(_ request: HTTPRequest) async throws -> HTTPResponse {
        let (route, queued) = state.withLock { state -> (Route?, StubAnswer?) in
            state.requests.append(request)
            if let route = state.routes.last(where: { $0.method == request.method && $0.path == request.path }) {
                return (route, nil)
            }
            return (nil, state.queued.isEmpty ? nil : state.queued.removeFirst())
        }
        // The route's closure runs outside the lock: it may read the transport itself.
        switch route.map({ $0.answer(request) }) ?? queued {
        case .response(let response): return response
        case .failure(let error): throw error
        case nil: throw StubTransportError(method: request.method, path: request.path)
        }
    }
}
