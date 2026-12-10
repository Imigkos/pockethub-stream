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
import com.pockethub.launcher.data.ConsoleTheme
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.platform.ArtworkMemory
import com.pockethub.launcher.stream.BuiltInStream
import com.pockethub.launcher.stream.StreamSkin
import kotlinx.coroutines.runBlocking
import java.security.cert.CertificateFactory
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
import java.util.logging.Handler
import java.util.logging.LogRecord
import java.util.logging.Logger
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.TrustManager
import javax.net.ssl.X509TrustManager
import kotlin.concurrent.thread

/**
 * The built-in streaming check: PocketHub's launch path pairs with a GameStream host, finds the app, and the
 * stream screen (dressed as PocketHub) streams it for a minute with decoded frames, then closes cleanly.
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

        // The media service can take minutes to answer right after the emulator boots, and the stream
        // screen lists video decoders on its main thread, so wait for it before anything else.
        val codecs = arrayOfNulls<Int>(1)
        val probe = thread(name = "codec-probe") {
            codecs[0] = android.media.MediaCodecList(android.media.MediaCodecList.REGULAR_CODECS).codecInfos.size
        }
        probe.join(180_000)
        assertNotNull("Media codec service did not answer within 180 s. Log:\n$log", codecs[0])
        note("Media codecs available: ${codecs[0]}")

        // 1-3. PocketHub's own launch path: the PC address from Settings, pairing once with the PIN the launch
        //      screen shows (entered in the host's web page from a second thread, as a person would type it),
        //      finding the app and building the stream intent.
        val profile = HubSettings(demo = false, readinessUrl = "http://$host:${NvHTTP.DEFAULT_HTTP_PORT}/serverinfo")
        var submitter: Thread? = null
        val intent = runBlocking {
            BuiltInStream(context).prepare(profile, BuiltInStream.Target(null, appName)) { line ->
                note("Launch screen: $line")
                Regex("PIN (\\d{4})").find(line)?.groupValues?.get(1)?.let { pin ->
                    submitter = thread(name = "pin-submit") {
                        Thread.sleep(2_000)
                        // Retry a few times: the host may not have registered the request yet.
                        for (attempt in 1..5) {
                            val answer = runCatching { submitPin(host!!, user, password, pin) }.getOrElse { "error $it" }
                            note("PIN attempt $attempt, host answered $answer")
                            if (answer.startsWith("200") && !answer.contains("\"status\":false")) break
                            Thread.sleep(3_000)
                        }
                    }
                }
            }
        }
        submitter?.join(30_000)
        note("Paired and found ${intent.getStringExtra(Game.EXTRA_APP_NAME)}")
        val serverCert = CertificateFactory.getInstance("X.509")
            .generateCertificate(intent.getByteArrayExtra(Game.EXTRA_SERVER_CERT)!!.inputStream()) as X509Certificate
        val http = NvHTTP(ComputerDetails.AddressTuple(host, NvHTTP.DEFAULT_HTTP_PORT), intent.getIntExtra(Game.EXTRA_HTTPS_PORT, 0),
            intent.getStringExtra(Game.EXTRA_UNIQUEID), serverCert, AndroidCryptoProvider(context))
        assertEquals("Host reports this client as paired", PairingManager.PairState.PAIRED, http.getComputerDetails(true).pairState)
        val app = object { val appName = intent.getStringExtra(Game.EXTRA_APP_NAME) }

        // The stream screen dressed as PocketHub: theme, connecting curtain and ready sound.
        val application = context.applicationContext as android.app.Application
        StreamSkin.install(application)
        StreamSkin.session = StreamSkin.Session(LaunchCard(app.appName ?: appName, desktop = true), ConsoleTheme.MIDNIGHT,
            reducedMotion = false, sounds = true, artwork = ArtworkMemory())
        context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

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
