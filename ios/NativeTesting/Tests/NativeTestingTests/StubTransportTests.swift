import Foundation
import NativeTesting
import MoldaRuntime
import Testing

/// A body as a generated type would be: snake_case on the wire through its own keys.
struct Profile: Codable, Equatable, Sendable {
    var displayName: String
    var locale: String

    enum CodingKeys: String, CodingKey {
        case displayName = "display_name"
        case locale
    }
}

/// The client a generated API wraps, on the stub.
func client(_ transport: StubTransport, middlewares: [any Middleware] = []) -> HTTPClient {
    HTTPClient(configuration: ClientConfiguration(
        baseURL: URL(string: "https://api.example.test")!,
        transport: transport,
        middlewares: middlewares
    ))
}

/// A middleware that writes a header, to see the stub record the request as the network would.
struct LocaleHeader: Middleware {
    func intercept(_ request: HTTPRequest, next: MiddlewareNext) async throws -> HTTPResponse {
        var request = request
        request.headers["accept-language"] = "pt-BR"
        return try await next(request)
    }
}

@Suite("StubTransport")
struct StubTransportTests {
    @Test("A route answers every request to it, and the stub records each one after the middlewares")
    func routes() async throws {
        let transport = StubTransport()
        transport.answer(.get, "/customer/profile", with: try .json(encoding: Profile(displayName: "Ana", locale: "pt-BR")))
        let client = client(transport, middlewares: [LocaleHeader()])

        var request = HTTPRequest(method: .get, path: "/customer/profile")
        request.appendQuery("include", ["sessions", "workspaces"])
        let first = try await client.send(request, expecting: Profile.self, success: [200])
        let second = try await client.send(request, expecting: Profile.self, success: [200])

        #expect(first == Profile(displayName: "Ana", locale: "pt-BR"))
        #expect(second == first)
        let sent = transport.requests(.get, "/customer/profile")
        #expect(sent.count == 2)
        #expect(sent.first?.headers["accept-language"] == "pt-BR")
        #expect(sent.first?.queryString == "include=sessions&include=workspaces")
        #expect(sent.first?.url?.absoluteString == "https://api.example.test/customer/profile?include=sessions&include=workspaces")
    }

    @Test("Queued answers go to the requests no route answers, once each, in order")
    func queue() async throws {
        let transport = StubTransport()
        transport.enqueue(.networkFailure, .empty())
        let client = client(transport)
        let request = HTTPRequest(method: .post, path: "/customer/sessions/revoke-others")

        await #expect(throws: MoldaError.self) {
            try await client.send(request, success: [204])
        }
        try await client.send(request, success: [204])

        #expect(transport.requests.count == 2)
        #expect(transport.unusedAnswerCount == 0)
    }

    @Test("A route made of a closure reads the request: the body the screen sent")
    func echo() async throws {
        let transport = StubTransport()
        transport.answer(.patch, "/customer/profile") { request in
            .response(HTTPResponse(status: 200, body: request.body ?? Data()))
        }
        let client = client(transport)

        var request = HTTPRequest(method: .patch, path: "/customer/profile")
        try client.encode(Profile(displayName: "Bia", locale: "en"), into: &request)
        let answer = try await client.send(request, expecting: Profile.self, success: [200])

        #expect(answer == Profile(displayName: "Bia", locale: "en"))
        let sent = try #require(transport.requests.first)
        #expect(sent.headers["content-type"] == "application/json")
        let body = try JSONDecoder().decode([String: String].self, from: try #require(sent.body))
        #expect(body == ["display_name": "Bia", "locale": "en"])
    }

    @Test("A route answered again replaces its answer; a route wins over the queue")
    func replace() async throws {
        let transport = StubTransport()
        transport.enqueue(.empty(status: 204))
        transport.answer(.delete, "/customer/sessions/1", with: .empty(status: 204))
        transport.answer(.delete, "/customer/sessions/1", with: .apiFailure(status: 404, code: "session.not_found", message: "Gone"))
        let client = client(transport)

        do {
            try await client.send(HTTPRequest(method: .delete, path: "/customer/sessions/1"), success: [204])
            Issue.record("the route's refusal was expected")
        } catch {
            #expect(error.apiError?.code == "session.not_found")
        }
        #expect(transport.unusedAnswerCount == 1)
    }

    @Test("A request nobody answered fails naming it, as a network failure, and is still recorded")
    func unanswered() async throws {
        let transport = StubTransport()
        let client = client(transport)

        do {
            try await client.send(HTTPRequest(method: .get, path: "/customer/sessions"), success: [200])
            Issue.record("an unanswered request must fail")
        } catch {
            guard case .network(let underlying) = error else {
                Issue.record("expected .network, got \(error)")
                return
            }
            let stubError = try #require(underlying as? StubTransportError)
            #expect(stubError.description == "StubTransport has no answer for GET /customer/sessions: enqueue one or answer the route")
        }
        #expect(transport.requests.map(\.path) == ["/customer/sessions"])

        transport.reset()
        #expect(transport.requests.isEmpty)
    }
}
