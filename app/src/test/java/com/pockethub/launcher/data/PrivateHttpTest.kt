package com.pockethub.launcher.data

import kotlinx.coroutines.test.runTest
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.io.ByteArrayInputStream
import java.io.IOException
import kotlin.test.*

/** Every request to the PC, UpSnap and hserver goes through this client: LAN and Tailscale only, no redirects, bounded answers. */
class PrivateHttpTest {
    private val client = PrivateHttp.client(2)
    private fun get(url: String) = Request.Builder().url(url).build()

    @Test fun publicAddressesAreRefusedBeforeConnecting() = runTest {
        for (url in listOf("http://8.8.8.8/", "http://1.1.1.1:8091/api", "http://100.128.0.1/")) {
            assertEquals("Only LAN/Tailscale server addresses are allowed", assertFailsWith<IOException> { PrivateHttp.text(client, get(url)) }.message, url)
        }
    }

    @Test fun redirectsAreNotFollowed() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "http://8.8.8.8/steal"))
            assertEquals("HTTP 302. Server request failed.", assertFailsWith<IOException> { PrivateHttp.text(client, get(server.url("/").toString())) }.message)
            assertEquals(1, server.requestCount)
        }
    }

    @Test fun refusalsAskForASignInWithoutShowingTheBody() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(401).setBody("token=secret"))
            server.enqueue(MockResponse().setResponseCode(403))
            repeat(2) {
                val message = assertFailsWith<IOException> { PrivateHttp.text(client, get(server.url("/").toString())) }.message.orEmpty()
                assertTrue(message.endsWith("Sign in again or check permissions."), message)
                assertFalse(message.contains("secret"))
            }
        }
    }

    @Test fun answersLargerThanTheLimitAreRefused() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("x".repeat(2_000)))
            server.enqueue(MockResponse().setBody("x".repeat(1_000)))
            assertEquals("Response exceeds allowed size", assertFailsWith<IOException> { PrivateHttp.text(client, get(server.url("/").toString()), limit = 1_000) }.message)
            assertEquals(1_000, PrivateHttp.text(client, get(server.url("/").toString()), limit = 1_000).length)
        }
    }

    @Test fun boundedReadsStopAtTheLimit() {
        assertContentEquals(ByteArray(10) { 7 }, ByteArrayInputStream(ByteArray(10) { 7 }).readBytesBounded(10))
        assertFailsWith<IOException> { ByteArrayInputStream(ByteArray(10_000)).readBytesBounded(9_999) }
        assertEquals(0, ByteArrayInputStream(ByteArray(0)).readBytesBounded(0).size)
    }
}
