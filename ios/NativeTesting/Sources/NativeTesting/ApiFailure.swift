import Foundation
import MoldaRuntime

/// The answer a Turystack API gives when it refuses: `status` with the error body
/// `{ code, message, status_code, ...metadata }` as JSON (the members of `metadata` first, so they
/// never replace the three the contract names) and `headers` (a `retry-after` among them). A stub
/// answers with it, and the client reads it as it reads the server's.
public func apiFailureResponse(
    status: Int,
    code: String,
    message: String,
    metadata: [String: JSONValue] = [:],
    headers: [String: String] = [:]
) -> HTTPResponse {
    var members = metadata
    members["code"] = .string(code)
    members["message"] = .string(message)
    members["status_code"] = .integer(status)
    // A dictionary of JSON values always encodes; the fallback is never reached.
    let body = (try? MoldaJSON.encoder().encode(members)) ?? Data()

    var responseHeaders = HTTPHeaders()
    responseHeaders["content-type"] = "application/json"
    for (name, value) in headers.sorted(by: { $0.key < $1.key }) {
        responseHeaders[name] = value
    }
    return HTTPResponse(status: status, headers: responseHeaders, body: body)
}

/// A refusal exactly as a generated client throws it: `MoldaError.api` with the `ApiError` the
/// runtime reads from `apiFailureResponse(…)`, so `code`, `message`, `status`, `metadata` and
/// `retryAfter` are what the screen sees in the app. A spec throws it from a fake API instead of
/// shaping the error by hand.
public func apiFailure(
    status: Int,
    code: String,
    message: String,
    metadata: [String: JSONValue] = [:],
    headers: [String: String] = [:]
) -> MoldaError {
    .api(ApiError(response: apiFailureResponse(
        status: status,
        code: code,
        message: message,
        metadata: metadata,
        headers: headers
    )))
}

/// The transport's error for a request that got no answer: the device is offline.
public func networkFailureError() -> URLError {
    URLError(.notConnectedToInternet)
}

/// A request that got no answer at all, as a generated client throws it: `MoldaError.network` with
/// the transport's error (offline). Its `isUnexpected` is true.
public func networkFailure() -> MoldaError {
    .network(networkFailureError())
}
