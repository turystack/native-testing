import Foundation
import NativeTesting
import MoldaRuntime
import Testing

@Suite("apiFailure")
struct ApiFailureTests {
    @Test("The answer carries the API's error body: code, message, status_code and the metadata beside them")
    func body() throws {
        let response = apiFailureResponse(
            status: 403,
            code: "iam.out_of_scope",
            message: "Not in your organization",
            metadata: ["resource_id": "org_1", "code": "never wins"],
            headers: ["x-request-id": "request-1"]
        )

        #expect(response.status == 403)
        #expect(response.headers["content-type"] == "application/json")
        #expect(response.headers["x-request-id"] == "request-1")
        let body = try JSONDecoder().decode([String: JSONValue].self, from: response.body)
        #expect(body == [
            "code": "iam.out_of_scope",
            "message": "Not in your organization",
            "status_code": 403,
            "resource_id": "org_1",
        ])
    }

    @Test("Through a real client the refusal comes back as apiFailure built it: status, code, message, metadata, Retry-After")
    func roundTrip() async throws {
        let transport = StubTransport()
        let metadata: [String: JSONValue] = ["limit": 5, "resource_id": "invoice_9", "nested": ["kind": "seat"]]
        transport.answer(.post, "/billing/invoices", with: .apiFailure(
            status: 429,
            code: "billing.limit_reached",
            message: "Too many invoices",
            metadata: metadata,
            headers: ["retry-after": "30"]
        ))
        let expected = apiFailure(
            status: 429,
            code: "billing.limit_reached",
            message: "Too many invoices",
            metadata: metadata,
            headers: ["retry-after": "30"]
        )

        do {
            try await client(transport).send(HTTPRequest(method: .post, path: "/billing/invoices"), success: [201])
            Issue.record("the refusal was expected")
        } catch {
            let thrown = try #require(error.apiError)
            #expect(thrown == expected.apiError)
            #expect(thrown.status == 429)
            #expect(thrown.code == "billing.limit_reached")
            #expect(thrown.message == "Too many invoices")
            #expect(thrown.metadata == metadata)
            #expect(thrown.retryAfter == .seconds(30))
            #expect(thrown.fieldErrors.isEmpty)
            #expect(error.isUnexpected == false)
        }
    }

    @Test("A 4xx is expected, a 5xx is not, as the client judges the server's own")
    func expectedOrNot() {
        #expect(apiFailure(status: 409, code: "profile.conflict", message: "Changed").isUnexpected == false)
        #expect(apiFailure(status: 503, code: "common.unavailable", message: "Down").isUnexpected == true)
        #expect(apiFailure(status: 409, code: "profile.conflict", message: "Changed").apiError?.metadata == [:])
    }

    @Test("A spec catches it the way the app does: by catalogue code")
    func catchByCode() {
        func load() throws(MoldaError) {
            throw apiFailure(status: 404, code: "pet.not_found", message: "No such pet")
        }
        do {
            try load()
            Issue.record("load must throw")
        } catch let MoldaError.api(error) where error.code == "pet.not_found" {
            #expect(error.status == 404)
        } catch {
            Issue.record("caught as \(error) instead of by code")
        }
    }

    @Test("networkFailure is what the client throws when the transport gets no answer")
    func network() async throws {
        let transport = StubTransport()
        transport.enqueue(.networkFailure)

        do {
            try await client(transport).send(HTTPRequest(method: .get, path: "/customer/profile"), success: [200])
            Issue.record("the failure was expected")
        } catch {
            guard case .network(let underlying) = error, case .network(let built) = networkFailure() else {
                Issue.record("expected .network, got \(error)")
                return
            }
            #expect((underlying as? URLError)?.code == .notConnectedToInternet)
            #expect((built as? URLError)?.code == .notConnectedToInternet)
            #expect(error.isUnexpected)
            #expect(error.apiError == nil)
        }
    }
}
