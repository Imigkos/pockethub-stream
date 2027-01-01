package com.pockethub.launcher.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.json.JSONObject
import java.io.IOException
import kotlin.test.*

/** UpSnap's API as PocketHub uses it: sign-in, the device list, Wake, Sleep and the read-only power status. */
class UpSnapApiTest {
    private fun MockWebServer.base() = url("/").toString().trimEnd('/')

    @Test fun signInPostsTheCredentialsOnceAndReturnsTheToken() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"token":"session-token","record":{"id":"u1"}}"""))
            assertEquals("session-token", UpSnapApi(server.base(), "").login("me@example.com", "secret"))
            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/api/collections/users/auth-with-password", request.path)
            val body = JSONObject(request.body.readUtf8())
            assertEquals("me@example.com", body.getString("identity"))
            assertEquals("secret", body.getString("password"))
            assertEquals(1, server.requestCount)
        }
    }

    @Test fun anEmptyTokenOrARejectedSignInFailsWithoutEchoingThePassword() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"token":""}"""))
            server.enqueue(MockResponse().setResponseCode(400).setBody("""{"message":"Failed to authenticate.","password":"hunter2"}"""))
            assertFailsWith<IllegalArgumentException> { UpSnapApi(server.base(), "").login("me", "secret") }
            val rejected = assertFailsWith<IOException> { UpSnapApi(server.base(), "").login("me", "hunter2") }
            assertFalse(rejected.message.orEmpty().contains("hunter2"))
        }
    }

    @Test fun devicesFollowsEveryPageWithTheTokenAndStopsAtTheLast() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"page":1,"totalPages":2,"items":[{"id":"apollo1","name":"Gaming PC"}]}"""))
            server.enqueue(MockResponse().setBody("""{"page":2,"totalPages":2,"items":[{"id":"nas"}]}"""))
            assertEquals(listOf(UpSnapDevice("apollo1", "Gaming PC"), UpSnapDevice("nas", "PC")), UpSnapApi(server.base(), "tok").devices())
            assertEquals("/api/collections/devices/records?page=1&perPage=100", server.takeRequest().path)
            val second = server.takeRequest()
            assertEquals("/api/collections/devices/records?page=2&perPage=100", second.path)
            assertEquals("Bearer tok", second.getHeader("Authorization"))
            assertEquals(2, server.requestCount)
        }
    }

    @Test fun devicesNeverReadsMoreThanTenPages() = runTest {
        MockWebServer().use { server ->
            repeat(12) { server.enqueue(MockResponse().setBody("""{"totalPages":500,"items":[{"id":"d$it","name":"D"}]}""")) }
            assertEquals(10, UpSnapApi(server.base(), "tok").devices().size)
            assertEquals(10, server.requestCount)
        }
    }

    @Test fun wakeIsOneAsynchronousRequestForTheSelectedDevice() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("{}"))
            UpSnapApi(server.base(), "tok").wake("apollo1")
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/upsnap/wake/apollo1?async=true", request.path)
            assertEquals("Bearer tok", request.getHeader("Authorization"))
            assertEquals("no-store", request.getHeader("Cache-Control"))
            assertEquals(1, server.requestCount)
        }
    }

    @Test fun aWakeWithAnExpiredSignInSaysWhereToSignInAgain() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(401))
            val error = assertFailsWith<IOException> { UpSnapApi(server.base(), "old").wake("apollo1") }
            assertEquals("UpSnap sign-in expired. Sign in again under Settings > Advanced > UpSnap account.", error.message)
            assertEquals(1, server.requestCount)
        }
    }

    @Test fun wakeAndSleepCheckTheDeviceAndSignInBeforeSendingAnything() = runTest {
        MockWebServer().use { server ->
            assertFailsWith<IllegalArgumentException> { UpSnapApi(server.base(), "tok").wake("../admin") }
            assertFailsWith<IllegalArgumentException> { UpSnapApi(server.base(), "").wake("apollo1") }
            assertFailsWith<IllegalArgumentException> { UpSnapApi(server.base(), "tok").sleep("") }
            assertFailsWith<IllegalArgumentException> { UpSnapApi(server.base(), "").sleep("apollo1") }
            assertEquals(0, server.requestCount)
        }
    }

    @Test fun sleepWaitsForUpSnapsAnswerInsteadOfAskingAsynchronously() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("{}"))
            UpSnapApi(server.base(), "tok").sleep("apollo1")
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/upsnap/sleep/apollo1", request.path)
            assertEquals("Bearer tok", request.getHeader("Authorization"))
        }
    }

    @Test fun sleepFailuresSayWhatToFix() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(400).setBody("""{"message":"dial tcp 192.168.1.10:8009: connect: connection refused"}"""))
            server.enqueue(MockResponse().setResponseCode(401))
            server.enqueue(MockResponse().setResponseCode(403))
            server.enqueue(MockResponse().setResponseCode(404))
            server.enqueue(MockResponse().setResponseCode(500).setBody("""{"message":"boom"}"""))
            server.enqueue(MockResponse().setResponseCode(502).setBody("not json"))
            val api = UpSnapApi(server.base(), "tok")
            val refused = assertFailsWith<UpSnapApi.Refused> { api.sleep("apollo1") }
            assertTrue(refused.message!!.startsWith("Sleep-On-LAN on your PC didn't answer UpSnap: dial tcp"), refused.message)
            assertEquals("UpSnap sign-in expired. Sign in again under Settings > Advanced > UpSnap account.", assertFailsWith<IOException> { api.sleep("apollo1") }.message)
            assertTrue(assertFailsWith<IOException> { api.sleep("apollo1") }.message!!.contains("Power permission"))
            assertTrue(assertFailsWith<IOException> { api.sleep("apollo1") }.message!!.contains("Select the PC again"))
            assertEquals("UpSnap answered HTTP 500: boom", assertFailsWith<IOException> { api.sleep("apollo1") }.message)
            assertEquals("UpSnap answered HTTP 502", assertFailsWith<IOException> { api.sleep("apollo1") }.message)
        }
    }

    @Test fun aSleepRequestThatWentOutButGotNoAnswerCountsAsSent() = runTest {
        // Sleep-On-LAN can put the PC to sleep before UpSnap answers; the request did reach UpSnap.
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            UpSnapApi(server.base(), "tok", timeout = 1).sleep("apollo1")
            assertEquals(1, server.requestCount)
        }
    }

    @Test fun sleepToAnUpSnapThatIsDownIsAnErrorSoTheNextRouteCanBeTried() = runTest {
        val closed = MockWebServer().apply { start() }
        val base = closed.base()
        closed.shutdown()
        val error = assertFailsWith<IOException> { UpSnapApi(base, "tok").sleep("apollo1") }
        assertFalse(error is UpSnapApi.Refused)
    }

    @Test fun statusIsReadOnlyAndLowerCase() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"id":"apollo1","status":"ONLINE"}"""))
            assertEquals("online", UpSnapApi(server.base(), "tok").status("apollo1"))
            val request = server.takeRequest()
            assertEquals("GET", request.method)
            assertEquals("/api/collections/devices/records/apollo1", request.path)
            assertEquals("no-store", request.getHeader("Cache-Control"))
        }
    }
}
