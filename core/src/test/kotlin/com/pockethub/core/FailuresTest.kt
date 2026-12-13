package com.pockethub.core

import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import javax.net.ssl.SSLHandshakeException
import kotlin.test.*

class FailuresTest {
    @Test fun networkFailuresSayWhatToCheckInsteadOfSocketText() {
        val unknown = Failures.describe(UnknownHostException("hserver.tailnet"), "Couldn't wake your PC")
        assertEquals("Couldn't wake your PC: the server's address couldn't be found. Check Wi-Fi or Tailscale.", unknown)
        for (refused in listOf(ConnectException("Failed to connect to /100.96.25.125:8091"), NoRouteToHostException("No route"))) {
            val text = Failures.describe(refused, "Update check failed")
            assertTrue(text.startsWith("Update check failed: the server didn't answer."), text)
            assertFalse(text.contains("100.96.25.125"), "socket text leaked: $text")
        }
        assertEquals("Sync failed: the server took too long to answer. Check Wi-Fi or Tailscale.",
            Failures.describe(SocketTimeoutException("timeout"), "Sync failed"))
        assertEquals("Sync failed: a secure connection couldn't be made.", Failures.describe(SSLHandshakeException("bad cert"), "Sync failed"))
    }

    @Test fun pocketHubsOwnWordsAreKeptAndBlankMessagesFallBackToTheAction() {
        assertEquals("Select the Apollo device in Settings", Failures.describe(IllegalArgumentException("Select the Apollo device in Settings"), "Couldn't wake your PC"))
        assertEquals("HTTP 500. Server request failed.", Failures.describe(IOException("HTTP 500. Server request failed."), "Couldn't wake your PC"))
        assertEquals("Couldn't wake your PC", Failures.describe(IllegalStateException(), "Couldn't wake your PC"))
        assertEquals("Couldn't wake your PC", Failures.describe(IOException("  "), "Couldn't wake your PC"))
        assertNull(Failures.reason(IOException("HTTP 401")))
    }

    @Test fun catchingWrapsFailuresButNeverSwallowsCancellationOrErrors() {
        assertEquals(4, catching { 2 + 2 }.getOrThrow())
        val failed = catching { error("PocketHub's own message") }
        assertEquals("PocketHub's own message", failed.exceptionOrNull()?.message)
        assertFailsWith<CancellationException> { catching { throw CancellationException("left the screen") } }
        assertFailsWith<StackOverflowError> { catching { throw StackOverflowError() } }
    }
}
