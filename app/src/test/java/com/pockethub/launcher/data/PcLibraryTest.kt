package com.pockethub.launcher.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.file.Files
import kotlin.test.*

class PcLibraryTest {
    private val cover = byteArrayOf(0xff.toByte(), 0xd8.toByte(), 0xff.toByte(), 1, 2, 3)
    private val coverHash = PcLibraryContract.sha256(cover)
    private val token = "r".repeat(48)
    private fun game(id: String, name: String, extra: JSONObject.() -> Unit = {}) = JSONObject().put("id", id).put("name", name)
        .put("apolloUuid", id.uppercase()).put("cover", JSONObject.NULL).put("background", JSONObject.NULL).put("platform", "PC (Windows)")
        .put("source", "Steam").put("lastPlayed", JSONObject.NULL).put("playtimeMinutes", 0).put("favorite", false).put("installed", true).apply(extra)
    private fun library(vararg games: JSONObject, revision: String = "a".repeat(32)) =
        JSONObject().put("schema", 1).put("revision", revision).put("updatedAt", "2026-12-09T19:00:00.000Z").put("games", JSONArray(games.toList())).toString()

    @Test fun parsesSortsAndDropsInvalidGames() {
        val parsed = PcLibraryContract.parse(library(
            game("11111111-1111-1111-1111-111111111111", "Zeta") { put("favorite", true) },
            game("22222222-2222-2222-2222-222222222222", "Recent") { put("lastPlayed", "2026-12-01T20:00:00.000Z"); put("cover", coverHash); put("added", "2026-01-02T10:00:00.000Z") },
            game("33333333-3333-3333-3333-333333333333", "Alpha") { put("apolloUuid", JSONObject.NULL); put("playtimeMinutes", 125) },
            game("not-a-guid", "Broken"),
            game("44444444-4444-4444-4444-444444444444", "Bad\nName"),
            game("55555555-5555-5555-5555-555555555555", "Bad cover") { put("cover", "../../etc/passwd") }))
        assertEquals(listOf("Recent", "Zeta", "Alpha", "Bad cover"), parsed.games.map { it.name })
        assertNull(parsed.games.last().cover)
        assertEquals(setOf(coverHash), parsed.images)
        assertEquals("Recent", parsed.lastPlayed?.name)
        assertEquals(java.time.Instant.parse("2026-01-02T10:00:00Z").toEpochMilli(), parsed.lastPlayed?.added)
        assertNull(parsed.games.first { it.name == "Zeta" }.added)
        val alpha = parsed.games.first { it.name == "Alpha" }
        assertFalse(alpha.playable); assertEquals("2 h played", alpha.playtime)
        assertFailsWith<IllegalArgumentException> { PcLibraryContract.parse(JSONObject(library()).put("schema", 2).toString()) }
        assertTrue(DesktopApp.playable); assertNull(DesktopApp.apolloUuid)
    }

    @Test fun syncsListAndVerifiedArtworkThenReusesTheCache() = runTest {
        val folder = Files.createTempDirectory("pc-library").toFile()
        val server = MockWebServer()
        val body = library(game("22222222-2222-2222-2222-222222222222", "Recent") { put("cover", coverHash) })
        val listRequests = java.util.concurrent.atomic.AtomicInteger()
        val gone = java.util.concurrent.atomic.AtomicBoolean(false)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.getHeader("Authorization") != "Bearer $token") return MockResponse().setResponseCode(401)
                return when (request.path) {
                    "/v1/library" -> { listRequests.incrementAndGet()
                        if (gone.get()) return MockResponse().setResponseCode(404)
                        if (request.getHeader("If-None-Match") == "\"${"a".repeat(32)}\"") MockResponse().setResponseCode(304) else MockResponse().setBody(body) }
                    "/v1/library/images/$coverHash" -> MockResponse().setBody(Buffer().write(cover))
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val store = PcLibraryStore(folder)
            File(folder, "images").mkdirs(); File(folder, "images/stale").writeText("old")
            val first = store.sync(server.url("/").toString(), token)!!
            assertEquals("Recent", first.games.single().name)
            assertContentEquals(cover, store.image(coverHash)!!.readBytes())
            assertFalse(File(folder, "images/stale").exists())
            assertEquals(first, store.cached())
            assertEquals(first, store.sync(server.url("/").toString(), token)) // 304 keeps the cached list
            assertEquals(2, listRequests.get())
            assertFailsWith<java.io.IOException> { store.sync(server.url("/").toString(), "x".repeat(48)) }
            assertEquals(first, store.cached()) // a refused token keeps the saved list
            gone.set(true)
            assertNull(store.sync(server.url("/").toString(), token)) // the PC's library was removed from the bridge
            assertNull(store.cached()); assertNull(store.image(coverHash))
        } finally { server.shutdown(); folder.deleteRecursively() }
    }

    @Test fun rejectsArtworkThatDoesNotMatchItsHash() = runTest {
        val folder = Files.createTempDirectory("pc-library").toFile()
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest) = when (request.path) {
                "/v1/library" -> MockResponse().setBody(library(game("22222222-2222-2222-2222-222222222222", "Recent") { put("cover", coverHash) }))
                else -> MockResponse().setBody("not the cover")
            }
        }
        server.start()
        try {
            val store = PcLibraryStore(folder)
            assertEquals(1, store.sync(server.url("/").toString(), token)!!.games.size)
            assertNull(store.image(coverHash))
        } finally { server.shutdown(); folder.deleteRecursively() }
    }
}
