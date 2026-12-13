package com.pockethub.launcher.data

import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.nio.file.Files
import kotlin.test.*

/** Finished-stream stats wait on the handheld until hserver takes them; nothing is lost when hserver is away. */
class StreamStatsUploaderTest {
    private fun pending(vararg lines: String): File =
        File(Files.createTempDirectory("stats").toFile(), "stream-sessions.jsonl").apply { if (lines.isNotEmpty()) writeText(lines.joinToString("\n", postfix = "\n")) }
    private fun sending(pending: File) = File(pending.parentFile, pending.name + ".sending")
    private fun MockWebServer.base() = url("/").toString()

    @Test fun sendsEverySessionOnceWithTheTokenAndClearsThem() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""{"stored":2}"""))
            val file = pending("""{"fps":60}""", "not json", """{"fps":90}""")
            assertEquals(2, StreamStatsUploader.upload(file, server.base(), "update-token"))
            val request = server.takeRequest()
            assertEquals("POST", request.method)
            assertEquals("/v1/stream-stats", request.path)
            assertEquals("Bearer update-token", request.getHeader("Authorization"))
            val sessions = JSONObject(request.body.readUtf8()).getJSONArray("sessions")
            assertEquals(listOf(60, 90), (0 until sessions.length()).map { sessions.getJSONObject(it).getInt("fps") })
            assertFalse(file.exists()); assertFalse(sending(file).exists())
        }
    }

    @Test fun nothingIsSentWithoutAnAddressATokenOrSessions() = runTest {
        MockWebServer().use { server ->
            val file = pending("""{"fps":60}""")
            assertEquals(0, StreamStatsUploader.upload(file, "", "token"))
            assertEquals(0, StreamStatsUploader.upload(file, server.base(), ""))
            assertEquals(0, StreamStatsUploader.upload(pending(), server.base(), "token"))
            assertEquals(0, server.requestCount)
            assertTrue(file.isFile)
        }
    }

    @Test fun aFailedBatchIsKeptAndRetriedNextTimeEvenWithoutANewStream() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(503))
            server.enqueue(MockResponse().setBody("{}"))
            val file = pending("""{"session":1}""")
            assertFailsWith<IOException> { StreamStatsUploader.upload(file, server.base(), "token") }
            assertTrue(sending(file).isFile)
            assertEquals(1, StreamStatsUploader.upload(file, server.base(), "token"))
            assertFalse(sending(file).exists())
            assertEquals(2, server.requestCount)
        }
    }

    @Test fun aWaitingBatchGoesBeforeSessionsThatEndedLater() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setResponseCode(503))
            server.enqueue(MockResponse().setBody("{}"))
            server.enqueue(MockResponse().setBody("{}"))
            val file = pending("""{"session":1}""")
            assertFailsWith<IOException> { StreamStatsUploader.upload(file, server.base(), "token") }
            file.writeText("""{"session":2}""" + "\n") // a stream that ended while the batch waited
            assertEquals(1, StreamStatsUploader.upload(file, server.base(), "token"))
            assertEquals(1, StreamStatsUploader.upload(file, server.base(), "token"))
            server.takeRequest()
            assertTrue(server.takeRequest().body.readUtf8().contains("\"session\":1"))
            assertTrue(server.takeRequest().body.readUtf8().contains("\"session\":2"))
            assertFalse(file.exists()); assertFalse(sending(file).exists())
        }
    }

    @Test fun aLongBacklogSendsOnlyTheNewestSessions() = runTest {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("{}"))
            val file = pending(*Array(250) { """{"session":$it}""" })
            assertEquals(200, StreamStatsUploader.upload(file, server.base(), "token"))
            val sessions = JSONObject(server.takeRequest().body.readUtf8()).getJSONArray("sessions")
            assertEquals(50, sessions.getJSONObject(0).getInt("session"))
            assertEquals(249, sessions.getJSONObject(199).getInt("session"))
        }
    }
}
