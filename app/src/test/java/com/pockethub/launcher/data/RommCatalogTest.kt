package com.pockethub.launcher.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.test.*

class RommCatalogTest {
    private val bytes = ByteArray(32)
    private val token = "rmm_" + "a".repeat(64)
    private fun fixture() = JSONObject().put("id", 7).put("platform_slug", "gba").put("name", "Test Adventure")
        .put("summary", "A test description").put("path_cover_small", "/assets/romm/resources/7/cover.png?ts=1")
        .put("metadatum", JSONObject().put("genres", JSONArray(listOf("Adventure"))))
        .put("files", JSONArray().put(JSONObject().put("id", 9).put("rom_id", 7).put("file_name", "Test & Game.gba")
            .put("file_size_bytes", bytes.size).put("sha1_hash", RommContract.digest("SHA-1", bytes)).put("category", "game")))
    @Test fun parsesPinnedRommContractWithFileHashesAndMetadata() {
        val game = RommContract.parse(fixture())!!
        assertEquals("Test Adventure", game.title); assertEquals(9L, game.fileId)
        assertEquals(32L, game.size); assertEquals("Adventure", game.genres)
        assertEquals("SHA-1", game.algorithm); assertTrue(game.canDownload)
        assertEquals(game, ServerGame.cached(JSONObject(game.json().toString())))
    }
    @Test fun retainsEveryConsoleButBlocksUnsafeOrUnsupportedDownloads() {
        val snes = fixture().put("platform_slug", "snes"); snes.getJSONArray("files").getJSONObject(0).put("file_name", "Adventure.sfc")
        assertEquals("snes", RommContract.parse(snes)!!.platformSlug)
        assertTrue(RommContract.parse(snes)!!.canDownload)
        assertFalse(RommContract.parse(fixture().put("has_multiple_files", true))!!.canDownload)
        assertNull(RommContract.parse(fixture().put("missing_from_fs", true)))
        listOf("../game.gba", "bad\\game.gba", "bad\ngame.gba").forEach { name ->
            val f = fixture(); f.getJSONArray("files").getJSONObject(0).put("file_name", name); assertNull(RommContract.parse(f))
        }
        val zip = fixture(); zip.getJSONArray("files").getJSONObject(0).put("file_name", "game.7z")
        assertFalse(RommContract.parse(zip)!!.canDownload)
        val large = fixture(); large.getJSONArray("files").getJSONObject(0).put("file_size_bytes", RommContract.MAX_ROM + 1)
        assertFalse(RommContract.parse(large)!!.canDownload)
        val game = RommContract.parse(fixture().put("merged_screenshots", JSONArray(listOf("/assets/romm/resources/7/screen.png"))))!!
        assertEquals("/assets/romm/resources/7/screen.png", ServerGame.cached(game.json()).screenshot)
    }
    @Test fun missingHashesStayVisibleButCannotDownloadAndMd5FallbackWorks() {
        val f = fixture(); val file = f.getJSONArray("files").getJSONObject(0)
        file.remove("sha1_hash"); assertFalse(RommContract.parse(f)!!.canDownload)
        file.put("md5_hash", RommContract.digest("MD5", bytes))
        assertEquals("MD5", RommContract.parse(f)!!.algorithm)
        assertTrue(RommContract.parse(f)!!.canDownload)
    }
    @Test fun credentialsAndUrlsCannotEscapeThePrivateServer() {
        val base = RommContract.base("http://100.96.25.125:8093")
        assertTrue(RommContract.credential(token)); assertFalse(RommContract.credential("wrong-token"))
        assertNotNull(RommContract.cover(base, "/assets/romm/resources/7/cover.png?ts=1"))
        listOf("https://example.com/image.png", "//100.96.25.126:8093/assets/romm/resources/x", "/api/users", "/assets/romm/resources/../../../api/token").forEach {
            assertNull(RommContract.cover(base, it))
        }
        listOf("http://user:pass@100.96.25.125", "http://100.96.25.125/sub", "http://100.96.25.125?token=x").forEach { assertFails { RommContract.base(it) } }
        val url = RommContract.download(base, RommContract.parse(fixture())!!)
        assertEquals("9", url.queryParameter("file_ids")); assertNull(url.queryParameter("token"))
        assertEquals("Test & Game.gba", url.pathSegments.last())
    }
    @Test fun catalogRequestsFilesAndUsesHeaderAuthenticationOnly() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""[{"id":2,"slug":"gba"}]"""))
            server.enqueue(MockResponse().setBody(JSONObject().put("items", JSONArray().put(fixture())).toString()))
            val games = RommClient().catalog(server.url("/"), token)
            assertEquals(1, games.size)
            assertEquals("/api/platforms", server.takeRequest().path)
            val request = server.takeRequest()
            assertEquals("true", request.requestUrl!!.queryParameter("with_files"))
            assertNull(request.requestUrl!!.queryParameter("platform_ids"))
            assertEquals("Bearer $token", request.getHeader("Authorization"))
            assertFalse(request.path!!.contains(token))
        }
    }
    @Test fun catalogReadsTheRestOfThePagesTogetherAndKeepsEveryGameOnce() = runTest {
        MockWebServer().use { server ->
            server.dispatcher = object : okhttp3.mockwebserver.Dispatcher() {
                override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
                    val url = request.requestUrl!!
                    if (url.encodedPath == "/api/platforms") return MockResponse().setBody("""[{"id":2,"slug":"gba","name":"GBA","rom_count":450,"updated_at":"2026-12-13T10:00:00"}]""")
                    val offset = url.queryParameter("offset")!!.toInt()
                    val limit = url.queryParameter("limit")!!.toInt()
                    val items = JSONArray()
                    (offset until minOf(offset + limit, 450)).forEach { items.put(JSONObject(fixture().toString()).put("id", it + 1)) }
                    return MockResponse().setBody(JSONObject().put("items", items).put("total", 450).toString())
                }
            }
            val catalog = RommClient().library(server.url("/"), token)
            assertEquals(450, catalog.games.size)
            assertEquals((1L..450L).toList(), catalog.games.map { it.id }.sorted())
            assertEquals(ServerPlatform(2, "gba", "GBA", 450, "2026-12-13T10:00:00"), catalog.platforms.single())
            assertEquals(catalog.platforms.single(), ServerPlatform.parse(catalog.platforms.single().json()))
        }
    }
    @Test fun pairingUsesRawTokenAndNormalizesOneTimeCode() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody(JSONObject().put("raw_token", token).toString()))
            assertEquals(token, RommClient().exchange(server.url("/"), "abcd-1234"))
            val request = server.takeRequest(); assertEquals("/api/client-tokens/exchange", request.path)
            assertEquals("ABCD1234", JSONObject(request.body.readUtf8()).getString("code"))
            assertNull(request.getHeader("Authorization"))
        }
    }
    @Test fun verifiedDownloadWritesExactBytesAndRejectsCorruptOrTruncatedFiles() = runTest {
        MockWebServer().use { server ->
            val stage = File.createTempFile("pockethub-romm", ".part")
            val game = RommContract.parse(fixture())!!
            try {
                server.enqueue(MockResponse().setBody(Buffer().write(bytes)))
                RommClient().download(server.url("/"), token, game, stage) {}
                assertContentEquals(bytes, stage.readBytes())
                assertEquals("Bearer $token", server.takeRequest().getHeader("Authorization"))
                stage.delete()
                server.enqueue(MockResponse().setBody(Buffer().write(ByteArray(32) { 1 })))
                assertFails { RommClient().download(server.url("/"), token, game, stage) {} }
                assertFalse(stage.exists())
                repeat(8) { server.enqueue(MockResponse().setBody(Buffer().write(bytes.copyOf(8))).setHeader("Content-Length", 32).setSocketPolicy(SocketPolicy.DISCONNECT_AT_END)) }
                assertFailsWith<java.io.IOException> { RommClient().download(server.url("/"), token, game, stage) {} }
                assertEquals(8, stage.length(), "what arrived is kept for the next try")
            } finally { stage.delete() }
        }
    }
    @Test fun redirectedDownloadIsRejectedWithoutFollowingItOrLeavingStage() = runTest {
        MockWebServer().use { server ->
            val stage = File.createTempFile("pockethub-romm", ".part")
            try {
                server.enqueue(MockResponse().setResponseCode(302).setHeader("Location", "https://example.com/file"))
                assertFails { RommClient().download(server.url("/"), token, RommContract.parse(fixture())!!, stage) {} }
                assertFalse(stage.exists()); assertEquals(1, server.requestCount)
            } finally { stage.delete() }
        }
    }
    @Test fun cancellationDiscardsPartialDownload() = runTest {
        MockWebServer().use { server ->
            val stage = File.createTempFile("pockethub-romm", ".part")
            try {
                server.enqueue(MockResponse().setBody(Buffer().write(bytes)))
                assertFailsWith<kotlinx.coroutines.CancellationException> {
                    RommClient().download(server.url("/"), token, RommContract.parse(fixture())!!, stage) { throw kotlinx.coroutines.CancellationException("Cancelled by user") }
                }
                assertFalse(stage.exists())
            } finally { stage.delete() }
        }
    }
    @Test fun artworkIsBoundedAndOnlyUsesSameServerResourcePaths() = runTest {
        MockWebServer().use { server ->
            val cover = File.createTempFile("pockethub-cover", ".png").apply { delete() }
            val game = RommContract.parse(fixture())!!
            try {
                assertNull(RommClient().cover(server.url("/"), token, game.copy(cover = "https://example.com/image.png"), cover))
                assertEquals(0, server.requestCount)
                server.enqueue(MockResponse().setBody("fixture image bytes"))
                assertEquals(cover, RommClient().cover(server.url("/"), token, game, cover))
                assertEquals("fixture image bytes", cover.readText())
                assertEquals("Bearer $token", server.takeRequest().getHeader("Authorization"))
                cover.delete()
                server.enqueue(MockResponse().setBody(Buffer().write(ByteArray(2 * 1024 * 1024 + 1))))
                assertFails { RommClient().cover(server.url("/"), token, game, cover) }
                assertFalse(cover.exists()); assertFalse(File(cover.parentFile, "${cover.name}.part").exists())
            } finally { cover.delete() }
        }
    }
    /** Serves [content] like nginx, but drops the connection after [chunk] bytes of every answer. */
    private fun flaky(content: ByteArray, chunk: Int) = object : okhttp3.mockwebserver.Dispatcher() {
        override fun dispatch(request: okhttp3.mockwebserver.RecordedRequest): MockResponse {
            val start = request.getHeader("Range")?.removePrefix("bytes=")?.removeSuffix("-")?.toInt() ?: 0
            val rest = content.copyOfRange(start, content.size)
            val response = MockResponse().setBody(Buffer().write(rest.copyOf(minOf(chunk, rest.size)))).setHeader("Content-Length", rest.size)
            if (start > 0) response.setResponseCode(206).setHeader("Content-Range", "bytes $start-${content.size - 1}/${content.size}")
            return if (rest.size > chunk) response.setSocketPolicy(SocketPolicy.DISCONNECT_AT_END) else response
        }
    }
    @Test fun aDroppedDownloadContinuesWhereItStopped() = runTest {
        MockWebServer().use { server ->
            val content = ByteArray(100) { it.toByte() }
            val source = fixture(); source.getJSONArray("files").getJSONObject(0).put("file_size_bytes", 100).put("sha1_hash", RommContract.digest("SHA-1", content))
            val stage = File.createTempFile("pockethub-romm", ".part")
            try {
                server.dispatcher = flaky(content, 10)
                val seen = mutableListOf<Long>()
                // Like a server name with an address nothing answers on: a dropped answer must not get stuck on that one.
                val addresses = object : okhttp3.Dns {
                    override fun lookup(hostname: String) = listOf("127.0.0.1", "::1").map(java.net.InetAddress::getByName)
                }
                val romm = RommClient(PrivateHttp.client(20).newBuilder().dns(addresses).build())
                romm.download(server.url("/").newBuilder().host("localhost").build(), token, RommContract.parse(source)!!, stage) { seen += it }
                assertContentEquals(content, stage.readBytes())
                assertEquals(seen.sorted(), seen, "progress never goes back")
                assertEquals(10, server.requestCount)
                // The next call finds the finished file and asks for nothing.
                RommClient().download(server.url("/"), token, RommContract.parse(source)!!, stage) {}
                assertEquals(10, server.requestCount)
            } finally { stage.delete() }
        }
    }
    private fun discFile(id: Int, name: String, folder: String = "roms/psx/Game") = JSONObject().put("id", id).put("file_name", name).put("file_path", folder)
        .put("file_size_bytes", 32).put("sha1_hash", RommContract.digest("SHA-1", name.toByteArray())).put("category", "game")
    private fun discGame(vararg files: JSONObject) = fixture().put("platform_slug", "psx").put("fs_name", "Game").put("has_multiple_files", true)
        .put("sha1_hash", "a".repeat(40)).put("files", JSONArray(files.toList()))
    @Test fun aDiscGameOfSeveralFilesDownloadsEachWithItsOwnHash() {
        val game = RommContract.parse(discGame(discFile(1, "Game.cue"), discFile(2, "Game.bin")))!!
        assertTrue(game.canDownload); assertEquals(64L, game.size); assertEquals(listOf("Game.cue", "Game.bin"), game.downloads.map { it.name })
        assertEquals(game, ServerGame.cached(JSONObject(game.json().toString())))
        val url = RommContract.download(RommContract.base("http://100.96.25.125:8093"), game, game.files[1])
        assertEquals("2", url.queryParameter("file_ids")); assertEquals("Game.bin", url.pathSegments.last())
        // A file without a hash, one in a subfolder, or two versions side by side can't be installed as one game.
        assertFalse(RommContract.parse(discGame(discFile(1, "Game.cue"), discFile(2, "Game.bin").put("sha1_hash", "")))!!.canDownload)
        assertFalse(RommContract.parse(discGame(discFile(1, "Game.cue"), discFile(2, "Game.bin", "roms/psx/Game/sub")))!!.canDownload)
        assertFalse(RommContract.parse(discGame(discFile(1, "Game (USA).chd"), discFile(2, "Game (Europe).chd")))!!.canDownload)
        assertFalse(RommContract.parse(discGame(discFile(1, "Game.cue"), discFile(2, "../Game.bin")))!!.canDownload)
    }
    @Test fun aCartridgeGameWithExtrasDownloadsItsOneRom() {
        val extras = fixture().put("has_multiple_files", true)
        extras.getJSONArray("files").put(discFile(12, "manual.txt"))
        val game = RommContract.parse(extras)!!
        assertTrue(game.canDownload); assertEquals(9L, game.fileId); assertTrue(game.files.isEmpty())
    }
    @Test fun aChdIsAcceptedByTheDiscHashInItsHeader() {
        val chd = ByteArray(200) { it.toByte() }
        "MComprHD".toByteArray().copyInto(chd); byteArrayOf(0, 0, 0, 124, 0, 0, 0, 5).copyInto(chd, 8)
        val header = chd.copyOfRange(84, 104).joinToString("") { "%02x".format(it) }
        assertTrue(RomHash.matches(chd.inputStream(), "a.chd", "SHA-1", header))
        assertTrue(RomHash.matches(chd.inputStream(), "a.chd", "SHA-1", RommContract.digest("SHA-1", chd)))
        assertFalse(RomHash.matches(chd.inputStream(), "a.chd", "SHA-1", "a".repeat(40)))
        chd[15] = 4
        assertFalse(RomHash.matches(chd.inputStream(), "a.chd", "SHA-1", header))
    }
}
