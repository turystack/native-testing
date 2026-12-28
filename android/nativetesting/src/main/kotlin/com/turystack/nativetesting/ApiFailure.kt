package com.turystack.nativetesting

import com.turystack.molda.runtime.ApiException
import com.turystack.molda.runtime.ErrorBody
import com.turystack.molda.runtime.HttpResponse
import com.turystack.molda.runtime.JsonValue
import com.turystack.molda.runtime.MoldaException
import com.turystack.molda.runtime.MoldaJson
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.net.ConnectException

/**
 * The answer a Turystack API gives when it refuses: [status] with the error body `{ code, message, status_code,
 * ...metadata }` as JSON (the members of [metadata] first, so they never replace the three the contract names) and
 * [headers] (a `retry-after` among them), names in lowercase as the transport keeps them. A stub answers with it, and
 * the client reads it as it reads the server's.
 */
public fun apiFailureResponse(
    status: Int,
    code: String,
    message: String,
    metadata: Map<String, JsonValue> = emptyMap(),
    headers: Map<String, String> = emptyMap(),
): HttpResponse {
    val body =
        JsonObject(
            metadata +
                mapOf(
                    "code" to JsonPrimitive(code),
                    "message" to JsonPrimitive(message),
                    "status_code" to JsonPrimitive(status),
                ),
        )
    return HttpResponse(
        status = status,
        headers = mapOf("content-type" to "application/json") + headers.mapKeys { it.key.lowercase() },
        body = MoldaJson.encodeToString(JsonObject.serializer(), body).encodeToByteArray(),
    )
}

/**
 * A refusal exactly as a generated client throws it: the [ApiException] molda-runtime reads from
 * [apiFailureResponse] (`ErrorBody.exception`), so `code`, `message`, `status`, `metadata` and `retryAfter` are what
 * the screen sees in the app. A spec throws it from a fake API instead of shaping the error by hand.
 */
public fun apiFailure(
    status: Int,
    code: String,
    message: String,
    metadata: Map<String, JsonValue> = emptyMap(),
    headers: Map<String, String> = emptyMap(),
): ApiException = ErrorBody.exception(apiFailureResponse(status, code, message, metadata, headers))

/** The transport's error for a request that got no answer: the device is offline. */
public fun networkFailureError(): ConnectException = ConnectException("Network Error")

/**
 * A request that got no answer at all, as a generated client throws it: [MoldaException.Network] around the
 * transport's error (offline). Its `isUnexpected` is true.
 */
public fun networkFailure(): MoldaException.Network = MoldaException.Network(networkFailureError())
