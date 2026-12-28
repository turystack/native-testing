package com.turystack.nativetesting

import com.turystack.molda.runtime.ApiException
import com.turystack.molda.runtime.HttpMethod
import com.turystack.molda.runtime.HttpRequest
import com.turystack.molda.runtime.MoldaException
import com.turystack.molda.runtime.MoldaJson
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.net.ConnectException
import java.util.Locale
import kotlin.time.Duration.Companion.seconds

class ApiFailureTest {
    @Test
    fun `the answer carries the API's error body - code, message, status_code and the metadata beside them`() {
        val response =
            apiFailureResponse(
                status = 403,
                code = "iam.out_of_scope",
                message = "Not in your organization",
                metadata = mapOf("resource_id" to JsonPrimitive("org_1"), "code" to JsonPrimitive("never wins")),
                headers = mapOf("X-Request-Id" to "request-1"),
            )

        assertEquals(403, response.status)
        assertEquals("application/json", response.header("content-type"))
        assertEquals("request-1", response.headers["x-request-id"])
        assertEquals(
            JsonObject(
                mapOf(
                    "code" to JsonPrimitive("iam.out_of_scope"),
                    "message" to JsonPrimitive("Not in your organization"),
                    "status_code" to JsonPrimitive(403),
                    "resource_id" to JsonPrimitive("org_1"),
                ),
            ),
            MoldaJson.parseToJsonElement(response.body.decodeToString()),
        )
    }

    @Test
    fun `through a real client the refusal comes back as apiFailure built it`() =
        runBlocking {
            val metadata =
                mapOf(
                    "limit" to JsonPrimitive(5),
                    "resource_id" to JsonPrimitive("invoice_9"),
                    "nested" to JsonObject(mapOf("kind" to JsonPrimitive("seat"))),
                )
            val transport = StubTransport()
            transport.answer(
                HttpMethod.Post,
                "/billing/invoices",
                StubAnswer.apiFailure(429, "billing.limit_reached", "Too many invoices", metadata, mapOf("retry-after" to "30")),
            )
            val expected = apiFailure(429, "billing.limit_reached", "Too many invoices", metadata, mapOf("retry-after" to "30"))

            try {
                client(transport).send(HttpRequest(HttpMethod.Post, "/billing/invoices"), setOf(201))
                fail("the refusal was expected")
            } catch (thrown: ApiException) {
                for (failure in listOf(thrown, expected)) {
                    assertEquals(429, failure.status)
                    assertEquals("billing.limit_reached", failure.code)
                    assertEquals("Too many invoices", failure.message)
                    assertEquals(metadata, failure.metadata)
                    assertEquals(30.seconds, failure.retryAfter)
                    assertTrue(failure.fieldErrors.isEmpty())
                    assertFalse(failure.isUnexpected)
                }
            }
        }

    @Test
    fun `a 4xx is expected, a 5xx is not, as the client judges the server's own`() {
        assertFalse(apiFailure(409, "profile.conflict", "Changed").isUnexpected)
        assertTrue(apiFailure(503, "common.unavailable", "Down").isUnexpected)
        assertEquals(emptyMap<String, JsonElement>(), apiFailure(409, "profile.conflict", "Changed").metadata)
        assertNull(apiFailure(409, "profile.conflict", "Changed").retryAfter)
    }

    @Test
    fun `a spec catches it the way the app does - by catalogue code`() {
        val code =
            try {
                throw apiFailure(404, "pet.not_found", "No such pet")
            } catch (failure: MoldaException) {
                (failure as? ApiException)?.code
            }
        assertEquals("pet.not_found", code)
    }

    @Test
    fun `networkFailure is what the client throws when the transport gets no answer`() =
        runBlocking {
            val transport = StubTransport()
            transport.enqueue(StubAnswer.networkFailure())

            try {
                client(transport).send(HttpRequest(HttpMethod.Get, "/customer/profile"), setOf(200))
                fail("the failure was expected")
            } catch (thrown: MoldaException.Network) {
                val built = networkFailure()
                assertTrue(thrown.cause is ConnectException)
                assertTrue(built.cause is ConnectException)
                assertEquals(built.message, thrown.message)
                assertTrue(thrown.isUnexpected)
            }
        }

    @Test
    fun `a mount's format is the spec's with its locale`() {
        val portuguese = Locale.forLanguageTag("pt-BR")
        val format = com.turystack.nativeui.theme.TuryFormatDefaults(currency = "brl", locale = Locale.US)

        assertEquals(Locale.US, TestProviders.baseLocale)
        assertEquals(portuguese, TestProviders.format(portuguese, format).locale)
        assertEquals("brl", TestProviders.format(portuguese, format).currency)
    }
}
