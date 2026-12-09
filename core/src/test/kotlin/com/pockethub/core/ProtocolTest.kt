package com.pockethub.core

import java.net.InetAddress
import kotlin.test.*

class ProtocolTest {
    private val host = "11111111-2222-3333-4444-555555555555"
    private val syntheticArt = """
        # SYNTHETIC TEST FIXTURE — not an export from a real PC
        [host_uuid] $host
        [host_name] Test PC
        [app_uuid] aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee
        [app_name] Test game
    """.trimIndent()
    @Test fun readsUpstreamArtFormat() {
        val entry = ArtEntry.parse(syntheticArt)
        assertEquals("Test game", entry.title); assertEquals(host, entry.hostUuid)
    }
    @Test fun rejectsInvalidArtWithoutInventingIdentifiers() {
        for (bad in listOf("hello", "[host_uuid] nonsense\n[app_id] 1", "[app_name] Only game", "$syntheticArt\n[host_uuid] $host", "$syntheticArt\n[app_id] -1")) {
            assertFailsWith<IllegalArgumentException> { ArtEntry.parse(bad) }
        }
    }
    @Test fun buildsLaunchFileForAnotherAppOnTheSameHost() {
        val imported = ArtEntry.parse(syntheticArt)
        val game = imported.forApp("0f8fad5b-d9cb-469f-a165-70867728950e", "  Hades\tII ")
        assertEquals(ArtEntry(host, "Test PC", "0F8FAD5B-D9CB-469F-A165-70867728950E", null, "Hades II"), game)
        assertEquals(game, ArtEntry.parse(game.toArt()))
        assertFailsWith<IllegalArgumentException> { imported.forApp("not-a-uuid", "Game") }
        assertFailsWith<IllegalArgumentException> { imported.forApp("0f8fad5b-d9cb-469f-a165-70867728950e", " ") }
    }
    @Test fun permitsNameOnlyExportsSupportedByUpstream() {
        assertEquals("Game", ArtEntry.parse("[host_name] PC\n[app_name] Game").title)
    }
    private fun serverInfo(uuid: String = host) = """<?xml version="1.0"?><root status_code="200"><hostname>Apollo</hostname><appversion>7.1.0</appversion><uniqueid>$uuid</uniqueid></root>"""
    @Test fun requiresAnActualGameStreamResponse() {
        assertTrue(ServerInfo.check(serverInfo(), host).ready)
        assertFalse(ServerInfo.check("<html>ok</html>").ready)
        assertFalse(ServerInfo.check("<root status_code=\"200\"/>").ready)
        assertFalse(ServerInfo.check(serverInfo(), "aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee").ready)
        assertFalse(ServerInfo.check(serverInfo().replace("200", "503")).ready)
    }
    @Test fun rejectsDtdAndOversizedXml() {
        assertFalse(ServerInfo.check("<!DOCTYPE root [<!ENTITY x SYSTEM 'file:///etc/passwd'>]><root>&x;</root>").ready)
        assertFalse(ServerInfo.check("a".repeat(65_537)).ready)
    }
    @Test fun onlyPrivateNetworkAddressesAreAccepted() {
        for (ip in listOf("100.96.25.125", "100.64.0.1", "100.127.255.254", "192.168.1.100", "10.0.0.1", "172.16.0.1", "127.0.0.1", "fd7a:115c:a1e0::1")) assertTrue(PrivateEndpoints.isPrivate(InetAddress.getByName(ip)), ip)
        for (ip in listOf("8.8.8.8", "100.63.255.255", "100.128.0.1", "172.15.0.1", "2001:4860:4860::8888")) assertFalse(PrivateEndpoints.isPrivate(InetAddress.getByName(ip)), ip)
    }
    @Test fun rejectsCredentialsAndAmbiguousServerUrls() {
        for (url in listOf("ssh://host", "http://user:pass@hserver", "http://hserver?token=secret", "http://hserver/#foo", "hserver:8091")) assertFailsWith<IllegalArgumentException> { PrivateEndpoints.parse(url) }
        assertEquals("100.96.25.125", PrivateEndpoints.parse("http://100.96.25.125:8091").host)
    }
}
