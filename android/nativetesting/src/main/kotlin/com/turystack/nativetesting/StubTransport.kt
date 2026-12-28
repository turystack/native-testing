package com.turystack.nativetesting

import com.turystack.molda.runtime.HttpMethod
import com.turystack.molda.runtime.HttpRequest
import com.turystack.molda.runtime.HttpResponse
import com.turystack.molda.runtime.HttpTransport
import com.turystack.molda.runtime.JsonValue
import com.turystack.molda.runtime.MoldaJson
import kotlinx.serialization.SerializationStrategy

/**
 * What a [StubTransport] answers a request with: a response (any status: a transport answers 4xx and 5xx too), or an
 * error thrown as a request that got no answer throws.
 */
public sealed interface StubAnswer {
    public class Response(public val response: HttpResponse) : StubAnswer

    public class Failure(public val error: Throwable) : StubAnswer

    public companion object {
        /** [status] with [text] as a JSON body. */
        public fun json(
            text: String,
            status: Int = 200,
            headers: Map<String, String> = emptyMap(),
        ): StubAnswer = Response(HttpResponse(status, jsonHeaders(headers), text.encodeToByteArray()))

        /** [status] with [value] written as the API writes it ([MoldaJson], the generated types' own serial names). */
        public fun <T> json(
            serializer: SerializationStrategy<T>,
            value: T,
            status: Int = 200,
            headers: Map<String, String> = emptyMap(),
        ): StubAnswer = json(MoldaJson.encodeToString(serializer, value), status, headers)

        /** An answer with no content: 204 unless the spec says otherwise. */
        public fun empty(status: Int = 204): StubAnswer = Response(HttpResponse(status))

        /** The API's refusal: [apiFailureResponse], which the client throws as [apiFailure]. */
        public fun apiFailure(
            status: Int,
            code: String,
            message: String,
            metadata: Map<String, JsonValue> = emptyMap(),
            headers: Map<String, String> = emptyMap(),
        ): StubAnswer = Response(apiFailureResponse(status, code, message, metadata, headers))

        /** No answer at all: the client throws it as [networkFailure]. */
        public fun networkFailure(): StubAnswer = Failure(networkFailureError())

        private fun jsonHeaders(headers: Map<String, String>): Map<String, String> =
            mapOf("content-type" to "application/json") + headers.mapKeys { it.key.lowercase() }
    }
}

/**
 * What [StubTransport] throws for a request nobody gave an answer to. The client reports it inside
 * `MoldaException.Network`, so a spec that forgot a stub fails reading this text, not a timeout.
 */
public class StubTransportException(
    public val method: HttpMethod,
    public val path: String,
) : Exception("StubTransport has no answer for ${method.value} $path: enqueue one or answer the route")

/**
 * A molda-runtime [HttpTransport] that answers from memory and remembers every request it was sent, the native
 * counterpart of rejecting an axios call with `apiFailure` on the web. Hand it to a generated client
 * (`ClientConfiguration(baseUrl, transport = …)`) and read what the screen sent.
 *
 * A request is answered by its route ([answer], every time it matches, method and path alike), else by the next queued
 * answer ([enqueue], each used once, in order), else it fails with [StubTransportException]. Every request is
 * recorded, answered or not, after the middlewares ran, as the network would see it.
 *
 * ```
 * val transport = StubTransport()
 * transport.answer(HttpMethod.Get, "/customer/profile", StubAnswer.json(Profile.serializer(), profile))
 * transport.enqueue(StubAnswer.apiFailure(409, "profile.conflict", "Changed elsewhere"))
 * val api = AcmeCustomerApi(ClientConfiguration(baseUrl, transport = transport))
 * …
 * assertEquals(1, transport.requests(HttpMethod.Patch, "/customer/profile").size)
 * ```
 */
public class StubTransport : HttpTransport {
    private class Route(val method: HttpMethod, val path: String, val answer: (HttpRequest) -> StubAnswer)

    private val lock = Any()
    private val routes = mutableListOf<Route>()
    private val queued = ArrayDeque<StubAnswer>()
    private val sent = mutableListOf<HttpRequest>()

    /** Answers every [method] request to [path] (the request's path, without its query) with [answer], replacing what that route answered before. */
    public fun answer(
        method: HttpMethod,
        path: String,
        answer: StubAnswer,
    ) {
        answer(method, path) { _ -> answer }
    }

    /** Answers every [method] request to [path] with what [answer] makes of it: an echo, a page picked from the query. */
    public fun answer(
        method: HttpMethod,
        path: String,
        answer: (HttpRequest) -> StubAnswer,
    ) {
        synchronized(lock) {
            routes.removeAll { it.method == method && it.path == path }
            routes.add(Route(method, path, answer))
        }
    }

    /** Queues answers for the requests no route answers, the first for the first one. */
    public fun enqueue(vararg answers: StubAnswer) {
        synchronized(lock) { queued.addAll(answers) }
    }

    /** Every request sent so far, in order. */
    public val requests: List<HttpRequest>
        get() = synchronized(lock) { sent.toList() }

    /** The requests sent with [method] to [path], in order. */
    public fun requests(
        method: HttpMethod,
        path: String,
    ): List<HttpRequest> = requests.filter { it.method == method && it.path == path }

    /** The queued answers no request has used yet: a spec can check none was left. */
    public val unusedAnswerCount: Int
        get() = synchronized(lock) { queued.size }

    /** Forgets the routes, the queue and the requests. */
    public fun reset() {
        synchronized(lock) {
            routes.clear()
            queued.clear()
            sent.clear()
        }
    }

    override suspend fun send(request: HttpRequest): HttpResponse {
        val (route, next) =
            synchronized(lock) {
                sent.add(request)
                val route = routes.lastOrNull { it.method == request.method && it.path == request.path }
                route to (if (route == null) queued.removeFirstOrNull() else null)
            }
        // The route's lambda runs outside the lock: it may read the transport itself.
        return when (val answer = route?.answer?.invoke(request) ?: next) {
            is StubAnswer.Response -> answer.response
            is StubAnswer.Failure -> throw answer.error
            null -> throw StubTransportException(request.method, request.path)
        }
    }
}
