package com.pockethub.launcher.data

import com.pockethub.core.PrivateEndpoints
import kotlinx.coroutines.test.runTest
import java.io.IOException
import java.net.InetAddress
import kotlin.test.*

class SecureSignInTest {
    private val home = "http://192.168.1.20:8090"
    private val tailscale = "http://100.96.25.125:8090"
    private val tailscaleUp: suspend (String) -> Boolean = { it == tailscale }

    @Test fun thePasswordGoesThroughTailscaleWhenItIsUp() = runTest {
        val asked = mutableListOf<String>()
        assertEquals(SecureSignIn.Result("t", true), SecureSignIn.login(home, tailscale, tailscaleUp) { asked += it; "t" })
        assertEquals(listOf(tailscale), asked)
    }
    @Test fun withoutTailscaleItSaysThePasswordWasNotEncrypted() = runTest {
        assertEquals(SecureSignIn.Result("t", false), SecureSignIn.login(home, tailscale, { false }) { assertEquals(home, it); "t" })
        assertFalse(SecureSignIn.login(home, tailscale, tailscaleUp) { if (it == tailscale) throw IOException("timeout") else "t" }.encrypted)
    }
    @Test fun aWrongPasswordIsNotSentAgainInTheClear() = runTest {
        val asked = mutableListOf<String>()
        assertFailsWith<IOException> { SecureSignIn.login(home, tailscale, tailscaleUp) { asked += it; throw IOException("HTTP 400. Server request failed.") } }
        assertEquals(listOf(tailscale), asked)
    }
    @Test fun onlyTailscalesOwnRangesCount() {
        assertTrue(listOf("100.64.0.1", "100.127.1.1", "fd7a:115c:a1e0::1").all { PrivateEndpoints.isTailscale(InetAddress.getByName(it)) })
        assertFalse(listOf("100.128.0.1", "192.168.1.1", "fd00::1").any { PrivateEndpoints.isTailscale(InetAddress.getByName(it)) })
    }
}
