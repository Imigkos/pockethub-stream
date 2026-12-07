package com.pockethub.core

import kotlin.test.*

class ProfileAddressTest {
    @Test fun bareLanAndTailscaleIpsUseGameStreamPort() {
        assertEquals("http://192.168.1.100:47989/serverinfo", ProfileAddress.serverInfo("192.168.1.100"))
        assertEquals("http://100.83.184.83:47989/serverinfo", ProfileAddress.serverInfo(" 100.83.184.83 "))
        assertEquals("http://[fd7a:115c:a1e0::1]:47989/serverinfo", ProfileAddress.serverInfo("[fd7a:115c:a1e0::1]"))
    }
    @Test fun preservesCustomPortOrCompleteServiceUrl() {
        assertEquals("http://apollo:48000/serverinfo", ProfileAddress.serverInfo("apollo:48000"))
        val url = "https://apollo:47984/serverinfo"
        assertEquals(url, ProfileAddress.serverInfo(url))
        assertEquals("", ProfileAddress.serverInfo(""))
    }
    @Test fun invalidInputNeverBecomesASilentFallback() {
        listOf("192.168.1.100/bad", "user:pass@apollo", "apollo:0", "apollo?key=secret", "ftp://apollo").forEach {
            assertFailsWith<IllegalArgumentException>(it) { ProfileAddress.serverInfo(it) }
        }
    }
}
