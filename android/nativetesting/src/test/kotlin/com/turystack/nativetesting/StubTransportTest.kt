package com.turystack.nativetesting

import com.turystack.molda.runtime.ClientConfiguration
import com.turystack.molda.runtime.HttpBody
import com.turystack.molda.runtime.HttpClient
import com.turystack.molda.runtime.HttpMethod
import com.turystack.molda.runtime.HttpRequest
import com.turystack.molda.runtime.HttpResponse
import com.turystack.molda.runtime.Middleware
import com.turystack.molda.runtime.MoldaException
import com.turystack.molda.runtime.QueryItem
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

/** The client a generated API wraps, on the stub. */
internal fun client(
    transport: StubTransport,
    middlewares: List<Middleware> = emptyList(),
): HttpClient = HttpClient(ClientConfiguration("https://api.example.test", transport = transport, middlewares = middlewares))

/** A profile as a generated type writes it: snake_case on the wire. */
internal val profile: JsonObject = JsonObject(mapOf("display_name" to JsonPrimitive("Ana"), "locale" to JsonPrimitive("pt-BR")))

class StubTransportTest {
    @Test
    fun `a route answers every request to it, and the stub records each one after the middlewares`() =
        runBlocking {
            val transport = StubTransport()
            transport.answer(HttpMethod.Get, "/customer/profile", StubAnswer.json(JsonObject.serializer(), profile))
            val locale = Middleware { request, next -> next(request.withHeader("Accept-Language", "pt-BR")) }
            val client = client(transport, listOf(locale))
            val request = HttpRequest(HttpMethod.Get, "/customer/profile", query = listOf(QueryItem("include", "sessions"), QueryItem("include", "workspaces")))

            val first = client.send(request, JsonObject.serializer(), setOf(200))
            val second = client.send(request, JsonObject.serializer(), setOf(200))

            assertEquals(profile, first)
            assertEquals(first, second)
            val sent = transport.requests(HttpMethod.Get, "/customer/profile")
            assertEquals(2, sent.size)
            assertEquals("pt-BR", sent.first().header("accept-language"))
            assertEquals("https://api.example.test/customer/profile?include=sessions&include=workspaces", sent.first().url)
        }

    @Test
    fun `queued answers go to the requests no route answers, once each, in order`() =
        runBlocking {
            val transport = StubTransport()
            transport.enqueue(StubAnswer.networkFailure(), StubAnswer.empty())
            val client = client(transport)
            val request = HttpRequest(HttpMethod.Post, "/customer/sessions/revoke-others")

            try {
                client.send(request, setOf(204))
                fail("the queued network failure was expected")
            } catch (failure: MoldaException.Network) {
                assertTrue(failure.cause is java.net.ConnectException)
            }
            client.send(request, setOf(204))

            assertEquals(2, transport.requests.size)
            assertEquals(0, transport.unusedAnswerCount)
        }

    @Test
    fun `a route made of a lambda reads the request - the body the screen sent`() =
        runBlocking {
            val transport = StubTransport()
            transport.answer(HttpMethod.Patch, "/customer/profile") { request ->
                StubAnswer.Response(HttpResponse(200, body = request.body?.bytes() ?: ByteArray(0)))
            }
            val body = JsonObject(mapOf("display_name" to JsonPrimitive("Bia")))
            val request = HttpRequest(HttpMethod.Patch, "/customer/profile", body = HttpBody.Json(body))

            val answer = client(transport).send(request, JsonObject.serializer(), setOf(200))

            assertEquals(body, answer)
            assertEquals(body, (transport.requests.single().body as HttpBody.Json).element)
        }

    @Test
    fun `a route answered again replaces its answer, and a route wins over the queue`() =
        runBlocking {
            val transport = StubTransport()
            transport.enqueue(StubAnswer.empty())
            transport.answer(HttpMethod.Delete, "/customer/sessions/1", StubAnswer.empty())
            transport.answer(HttpMethod.Delete, "/customer/sessions/1", StubAnswer.apiFailure(404, "session.not_found", "Gone"))

            try {
                client(transport).send(HttpRequest(HttpMethod.Delete, "/customer/sessions/1"), setOf(204))
                fail("the route's refusal was expected")
            } catch (failure: com.turystack.molda.runtime.ApiException) {
                assertEquals("session.not_found", failure.code)
            }
            assertEquals(1, transport.unusedAnswerCount)
        }

    @Test
    fun `a request nobody answered fails naming it, as a network failure, and is still recorded`() =
        runBlocking {
            val transport = StubTransport()

            try {
                client(transport).send(HttpRequest(HttpMethod.Get, "/customer/sessions"), JsonObject.serializer(), setOf(200))
                fail("an unanswered request must fail")
            } catch (failure: MoldaException.Network) {
                val cause = failure.cause as StubTransportException
                assertEquals("StubTransport has no answer for GET /customer/sessions: enqueue one or answer the route", cause.message)
            }
            assertEquals(listOf("/customer/sessions"), transport.requests.map { it.path })

            transport.reset()
            assertTrue(transport.requests.isEmpty())
        }

    @Test
    fun `a json answer from text keeps its status and headers`() =
        runBlocking {
            val transport = StubTransport()
            transport.enqueue(StubAnswer.json("""{"display_name":"Ana","locale":"pt-BR"}""", status = 201, headers = mapOf("X-Request-Id" to "request-1")))

            val response = transport.send(HttpRequest(HttpMethod.Post, "/customer/profile"))

            assertEquals(201, response.status)
            assertEquals("application/json", response.header("content-type"))
            assertEquals("request-1", response.headers["x-request-id"])
            assertEquals(profile, com.turystack.molda.runtime.MoldaJson.parseToJsonElement(response.body.decodeToString()))
        }
}
