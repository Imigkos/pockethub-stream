package com.pockethub.launcher.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import java.io.IOException
import kotlin.test.*

/** UpSnap sign-ins expire after two weeks; using PocketHub keeps them alive. */
class UpSnapRenewalTest {
    private val home = "http://192.168.1.104:8091"
    private val remote = "http://100.96.25.125:8091"
    private val saved = mutableMapOf(home to "home-old", remote to "remote-old")
    private var now = 0L
    private val asked = mutableListOf<Pair<String, String>>()
    private var answer: (String, String) -> String = { _, token -> token.replace("old", "new") }
    private val renewal = UpSnapRenewal({ saved[it].orEmpty() }, { url, token -> saved[url] = token }, { now }) { url, token ->
        asked += url to token
        answer(url, token)
    }

    @Test fun theRequestSendsTheSavedTokenAndReturnsTheNewOne() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"token":"fresh","record":{"id":"u1"}}"""))
            assertEquals("fresh", UpSnapApi(server.url("/").toString(), "tok").renew())
            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/api/collections/users/auth-refresh", request.path)
            assertEquals("Bearer tok", request.getHeader("Authorization"))
        }
    }

    @Test fun everySavedSignInIsRenewedAtMostTwiceADay() = runTest {
        renewal.renew(listOf(home, remote))
        assertEquals(mapOf(home to "home-new", remote to "remote-new"), saved.toMap())
        renewal.renew(listOf(home, remote))
        assertEquals(2, asked.size)
        now += UpSnapRenewal.INTERVAL_MS
        renewal.renew(listOf(home, remote))
        assertEquals(4, asked.size)
    }

    @Test fun awayFromHomeTheHomeSignInIsRenewedThroughTheRemoteAddress() = runTest {
        answer = { url, token -> if (url == home) throw IOException("unreachable") else token.replace("old", "new") }
        renewal.renew(listOf(home, remote))
        assertEquals("home-new", saved[home])
        assertEquals("remote-new", saved[remote])
    }

    @Test fun aFailureKeepsTheSignInAndIsTriedAgainNextTime() = runTest {
        answer = { _, _ -> throw IOException("unreachable") }
        renewal.renew(listOf(remote))
        assertEquals("remote-old", saved[remote])
        answer = { _, _ -> "remote-new" }
        renewal.renew(listOf(remote))
        assertEquals("remote-new", saved[remote])
    }

    @Test fun aSignInMadeMeanwhileWinsAndMissingOnesAreSkipped() = runTest {
        answer = { url, _ -> saved[url] = "just-signed-in"; "renewed" }
        renewal.renew(listOf(remote, "", "http://192.168.1.9:8091"))
        assertEquals("just-signed-in", saved[remote])
        assertEquals(1, asked.size)
    }
}
