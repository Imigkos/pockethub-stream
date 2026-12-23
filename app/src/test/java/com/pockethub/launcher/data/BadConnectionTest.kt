package com.pockethub.launcher.data

import com.limelight.AdaptiveBitrate
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okio.Buffer
import java.io.IOException
import kotlin.test.*

/** Bad connection mode's bitrate steps and the speed test's suggestion. */
class BadConnectionTest {
    @Test fun lossStepsDownCleanStreamsStepBackUp() {
        // 5% lost over 3 minutes at 20 Mbps: 14 Mbps next time.
        assertEquals(14_000, AdaptiveBitrate.afterSession(20_000, 20_000, 180, 10_000, 500))
        // Never under 3 Mbps; at the floor nothing changes.
        assertEquals(3_000, AdaptiveBitrate.afterSession(4_000, 20_000, 180, 10_000, 500))
        assertEquals(-1, AdaptiveBitrate.afterSession(3_000, 20_000, 180, 10_000, 500))
        // Clean 3 minutes: 25% up, and the cap goes away once it reaches the chosen bitrate.
        assertEquals(12_500, AdaptiveBitrate.afterSession(10_000, 20_000, 180, 10_000, 10))
        assertEquals(0, AdaptiveBitrate.afterSession(18_000, 20_000, 180, 10_000, 10))
        // Short or middling sessions leave it alone.
        assertEquals(-1, AdaptiveBitrate.afterSession(20_000, 20_000, 30, 10_000, 500))
        assertEquals(-1, AdaptiveBitrate.afterSession(10_000, 20_000, 180, 10_000, 100))
        assertEquals(-1, AdaptiveBitrate.afterSession(10_000, 20_000, 90, 10_000, 0))
    }

    @Test fun suggestionLeavesHeadroom() {
        assertEquals(30, ConnectionSpeed.recommend(52.0))
        assertEquals(6, ConnectionSpeed.recommend(10.0))
        assertEquals(3, ConnectionSpeed.recommend(1.0))
        assertEquals(150, ConnectionSpeed.recommend(900.0))
    }

    @Test fun measuresTheHomeServerDownload() = runTest {
        MockWebServer().use { server ->
            repeat(3) { server.enqueue(MockResponse().setBody(Buffer().write(ByteArray(1 shl 20)))) }
            val mbps = ConnectionSpeed.measure(server.url("/").toString(), "token", seconds = 2.0)
            assertTrue(mbps > 0)
            assertEquals("Bearer token", server.takeRequest().getHeader("Authorization"))
        }
    }

    @Test fun oldHomeServerSaysToUpdate() = runTest {
        MockWebServer().use { server ->
            repeat(3) { server.enqueue(MockResponse().setResponseCode(404)) }
            val error = assertFailsWith<IOException> { ConnectionSpeed.measure(server.url("/").toString(), "token", seconds = 1.0) }
            assertTrue(error.message!!.contains("Update"))
        }
    }
}
