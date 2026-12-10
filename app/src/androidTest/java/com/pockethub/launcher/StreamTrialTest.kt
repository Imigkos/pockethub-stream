package com.pockethub.launcher

import android.content.Intent
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import com.limelight.Game
import com.limelight.binding.crypto.AndroidCryptoProvider
import com.limelight.nvstream.http.ComputerDetails
import com.limelight.nvstream.http.NvHTTP
import com.limelight.nvstream.http.PairingManager
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.net.URL
import java.security.SecureRandom
import java.security.cert.X509Certificate
import java.util.UUID
import java.util.logging.Handler
import java.util.logging.LogRecord
import java.util.logging.Logger
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread

/**
 * Milestone M2 exit check: the copied Artemis client pairs with a GameStream host, streams one app
 * for a minute with decoded frames, and closes the session cleanly, all inside PocketHub Stream.
 *
 * Needs a host. CI runs Sunshine on the runner (reached from the emulator at 10.0.2.2) and passes:
 *   -e streamHost 10.0.2.2 -e hostUser USER -e hostPassword PASSWORD [-e streamSeconds 60] [-e streamApp Desktop]
 * Without streamHost the test is skipped, so the normal console UI runs are unaffected.
 */
@RunWith(AndroidJUnit4::class)
class StreamTrialTest {
    private val args = InstrumentationRegistry.getArguments()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val log = StringBuffer()

    @Test
    fun pairStreamAndCloseCleanly() {
        val host = args.getString("streamHost")
        assumeTrue("No streamHost argument: stream trial skipped", !host.isNullOrBlank())
        val user = args.getString("hostUser").orEmpty()
        val password = args.getString("hostPassword").orEmpty()
        val seconds = args.getString("streamSeconds")?.toIntOrNull() ?: 60
        val appName = args.getString("streamApp") ?: "Desktop"
        captureLimeLog()

        val crypto = AndroidCryptoProvider(context)
        val uniqueId = "0123456789ABCDEF"
        val address = ComputerDetails.AddressTuple(host, NvHTTP.DEFAULT_HTTP_PORT)

        // 1. Pair. The host holds the first pairing request until the PIN is entered, so the
        //    PIN is submitted to the host's web API from a second thread, as a person would type it.
        val unpaired = NvHTTP(address, 0, uniqueId, null, crypto)
        val serverInfo = unpaired.getServerInfo(true)
        val pin = PairingManager.generatePinString()
        val submitter = thread(name = "pin-submit") {
            Thread.sleep(2_000)
            // Retry a few times: the host may not have registered the request yet.
            for (attempt in 1..5) {
                val answer = runCatching { submitPin(host!!, user, password, pin) }.getOrElse { "error $it" }
                note("PIN attempt $attempt, host answered $answer")
                if (answer.startsWith("200") && !answer.contains("\"status\":false")) break
                Thread.sleep(3_000)
            }
        }
        val state = unpaired.pairingManager.pair(serverInfo, pin, null)
        submitter.join(30_000)
        assertEquals("Pairing state. Log:\n$log", PairingManager.PairState.PAIRED, state)
        val serverCert = unpaired.pairingManager.pairedCert
        assertNotNull("Host certificate after pairing", serverCert)
        note("Paired")

        // 2. Find the app over the paired, certificate-checked HTTPS channel.
        val http = NvHTTP(address, 0, uniqueId, serverCert, crypto)
        val details = http.getComputerDetails(true)
        assertEquals("Host reports this client as paired", com.limelight.nvstream.http.PairingManager.PairState.PAIRED, details.pairState)
        val apps = http.appList
        note("Host apps: ${apps.joinToString { it.appName }}")
        val app = apps.firstOrNull { it.appName.equals(appName, ignoreCase = true) } ?: apps.first()

        // The stream screen lists the device's video decoders on its main thread. Right after the
        // emulator boots, the media service can take minutes to answer, so wait for it here.
        val codecs = arrayOfNulls<Int>(1)
        val probe = thread(name = "codec-probe") {
            codecs[0] = android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos.size
        }
        probe.join(180_000)
        assertNotNull("Media codec service did not answer within 180 s. Log:\n$log", codecs[0])
        note("Media codecs available: ${codecs[0]}")

        // 3. Start the copied stream screen exactly as Artemis's own launcher does.
        val intent = Intent(context, Game::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            .putExtra(Game.EXTRA_HOST, host).putExtra(Game.EXTRA_PORT, NvHTTP.DEFAULT_HTTP_PORT)
            .putExtra(Game.EXTRA_HTTPS_PORT, details.httpsPort)
            .putExtra(Game.EXTRA_APP_NAME, app.appName).putExtra(Game.EXTRA_APP_UUID, app.appUUID)
            .putExtra(Game.EXTRA_APP_ID, app.appId).putExtra(Game.EXTRA_APP_HDR, false)
            .putExtra(Game.EXTRA_UNIQUEID, uniqueId).putExtra(Game.EXTRA_PC_UUID, details.uuid ?: UUID.randomUUID().toString())
            .putExtra(Game.EXTRA_PC_NAME, details.name ?: "CI host").putExtra(Game.EXTRA_VDISPLAY, false)
            .putExtra(Game.EXTRA_SERVER_COMMANDS, ArrayList(details.serverCommands ?: emptyList()))
            .putExtra(Game.EXTRA_SERVER_CERT, serverCert!!.encoded)
        context.startActivity(intent)

        // 4. Stream, sampling the decoder's own frame counters.
        val game = waitForGame(30_000)
        assertNotNull("Stream screen did not open. Log:\n$log", game)
        val deadline = System.currentTimeMillis() + 30_000
        while (!game!!.connected && System.currentTimeMillis() < deadline) Thread.sleep(500)
        assertTrue("Stream did not connect within 30 s. Log:\n$log", game.connected)
        note("Connected")
        val start = renderedFrames(game)
        Thread.sleep(seconds * 1_000L)
        val rendered = renderedFrames(game) - start
        note("Frames rendered in $seconds s: $rendered")
        assertTrue("Stream dropped during the trial. Log:\n$log", game.connected)
        assertTrue("No video frames were decoded in $seconds s. Log:\n$log", rendered > 0)

        // 5. Leave the stream and quit the app on the host: the session must close cleanly.
        InstrumentationRegistry.getInstrumentation().runOnMainSync { game.finish() }
        val closed = System.currentTimeMillis() + 15_000
        while (game.connected && System.currentTimeMillis() < closed) Thread.sleep(250)
        assertTrue("Stream screen still connected after leaving it", !game.connected)
        Thread.sleep(3_000)
        assertTrue("Host refused to quit the app. Log:\n$log", http.quitApp())
        note("Quit on host; frames=$rendered")
        println("STREAM_TRIAL_RESULT frames=$rendered seconds=$seconds app=${app.appName}")
    }

    private fun note(message: String) { log.append(message).append('\n'); println("StreamTrial: $message") }

    private fun captureLimeLog() {
        Logger.getLogger("com.limelight.LimeLog").addHandler(object : Handler() {
            override fun publish(record: LogRecord) { log.append(record.level).append(' ').append(record.message).append('\n') }
            override fun flush() {}
            override fun close() {}
        })
    }

    private fun waitForGame(timeoutMs: Long): Game? {
        val end = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < end) {
            var found: Game? = null
            InstrumentationRegistry.getInstrumentation().runOnMainSync {
                found = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).filterIsInstance<Game>().firstOrNull()
            }
            if (found != null) return found
            Thread.sleep(250)
        }
        return null
    }

    /** Reads the decoder's internal counters. Test-only reflection into copied upstream code. */
    private fun renderedFrames(game: Game): Long {
        val renderer = Game::class.java.getDeclaredField("decoderRenderer").apply { isAccessible = true }.get(game) ?: return 0
        var total = 0L
        for (name in listOf("globalVideoStats", "activeWindowVideoStats")) {
            val stats = renderer.javaClass.getDeclaredField(name).apply { isAccessible = true }.get(renderer) ?: continue
            total += stats.javaClass.getDeclaredField("totalFramesRendered").apply { isAccessible = true }.getInt(stats)
        }
        return total
    }

    /**
     * Enters the PIN in the host's web API on 47990. Current Sunshine lists waiting
     * requests at GET /api/pin and wants the request's pairing_id with the PIN; older
     * Sunshine and Apollo take the PIN alone, so that body is the fallback.
     */
    private fun submitPin(host: String, user: String, password: String, pin: String): String {
        val trustAll = arrayOf<TrustManager>(object : X509TrustManager {
            override fun checkClientTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun checkServerTrusted(chain: Array<X509Certificate>, authType: String) {}
            override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
        })
        val ssl = SSLContext.getInstance("TLS").apply { init(null, trustAll, SecureRandom()) }
        val auth = "Basic " + Base64.encodeToString("$user:$password".toByteArray(), Base64.NO_WRAP)
        fun call(method: String, body: String?): Pair<Int, String> {
            val connection = URL("https://$host:47990/api/pin").openConnection() as HttpsURLConnection
            connection.sslSocketFactory = ssl.socketFactory
            connection.setHostnameVerifier { _, _ -> true }
            connection.requestMethod = method
            connection.setRequestProperty("Authorization", auth)
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray()) }
            }
            val code = connection.responseCode
            val text = (if (code < 400) connection.inputStream else connection.errorStream)?.bufferedReader()?.readText().orEmpty()
            return code to text
        }

        var pairingId: String? = null
        for (attempt in 1..20) {
            val (code, text) = call("GET", null)
            val pairings = if (code == 200) JSONObject(text).optJSONArray("pairings") else null
            if (pairings == null) {
                note("GET /api/pin answered $code without a pairings list; sending the PIN alone")
                break
            }
            if (pairings.length() > 0) {
                pairingId = pairings.getJSONObject(pairings.length() - 1).getString("id")
                note("Host is waiting on pairing $pairingId (${pairings.length()} pending)")
                break
            }
            Thread.sleep(1_000)
        }
        val body = JSONObject().put("pin", pin).put("name", "PocketHub Stream CI")
        pairingId?.let { body.put("pairing_id", it) }
        val (code, text) = call("POST", body.toString())
        return "$code $text"
    }
}
