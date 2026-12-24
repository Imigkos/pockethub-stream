package com.pockethub.launcher.data

import com.pockethub.core.PrivateEndpoints
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import okhttp3.Request
import org.json.JSONObject

enum class DiagnosticLevel { READY, ATTENTION, UNAVAILABLE, INFO }
data class DiagnosticRow(val title: String, val level: DiagnosticLevel, val detail: String, val elapsedMs: Long = 0)
data class ConnectionReport(val location: String, val rows: List<DiagnosticRow>)
data class DiagnosticsState(val busy: Boolean = false, val report: ConnectionReport? = null, val message: String = "")

/** Only GET probes. Running this report never wakes, launches or changes a VPN. */
class ConnectionDiagnostics(private val settings: HubSettings, private val hostUuid: String?,
    private val upSnapToken: (String) -> String, private val updateToken: String,
    /** The PocketHub PC app for a route, checked only when this handheld is paired ([pcAppToken] not blank). */
    private val pcApp: (HubSettings) -> PocketHubPcLink = { LivePocketHubPc(it.pcAppUrl(), it.requestSeconds) }, private val pcAppToken: String = "") {
    suspend fun run(): ConnectionReport = coroutineScope {
        if (settings.demo) return@coroutineScope ConnectionReport("Demo", listOf(
            DiagnosticRow("Apollo", DiagnosticLevel.INFO, "Demo mode: no PC request sent"),
            DiagnosticRow("Wake service", DiagnosticLevel.INFO, "Demo mode: no wake request sent"),
            DiagnosticRow("Home server", DiagnosticLevel.INFO, "Demo mode: no home server request sent")))
        val location = LiveRouteResolver(settings, upSnapToken, hostUuid).resolve()
        val active = settings.activeProfile(location)
        val stream = async {
            if (active.readinessUrl.isBlank()) DiagnosticRow("Apollo", DiagnosticLevel.ATTENTION, "Set the ${location.name.lowercase()} PC address under Advanced")
            else timed("Apollo") {
                val probe = LiveEnvironment(active, "", hostUuid).probe()
                DiagnosticRow("Apollo", if (probe.ready) DiagnosticLevel.READY else DiagnosticLevel.ATTENTION,
                    if (probe.ready) (if (hostUuid == null) "Apollo answered" else "Apollo answered and matches your launcher") else probe.detail.take(200))
            }
        }
        val wake = async {
            if (active.backend != WakeBackend.UPSNAP) DiagnosticRow("Wake service", DiagnosticLevel.INFO, "Private bridge selected. No wake command sent.")
            else if (active.deviceId.isBlank() || upSnapToken(active.upsnapUrl).isBlank())
                DiagnosticRow("Wake service", DiagnosticLevel.ATTENTION, "Sign in to this route's UpSnap address and select Apollo under Advanced")
            else timed("Wake service") {
                val power = UpSnapApi(active.upsnapUrl, upSnapToken(active.upsnapUrl), active.requestSeconds).status(active.deviceId)
                DiagnosticRow("Wake service", DiagnosticLevel.READY, when (power) {
                    "online" -> "UpSnap answered: PC is on"
                    "offline" -> "UpSnap answered: PC is off or asleep"
                    "waking", "pending" -> "UpSnap answered: PC is starting"
                    else -> "UpSnap answered, but doesn't know whether the PC is on"
                })
            }
        }
        val app = async {
            if (pcAppToken.isBlank()) null
            else timed("PocketHub PC") {
                try {
                    val status = pcApp(active).status(pcAppToken)
                    DiagnosticRow("PocketHub PC", DiagnosticLevel.READY, "${status.pcName} answered" + status.version?.let { " (version $it)" }.orEmpty())
                } catch (removed: PocketHubPc.Unpaired) {
                    DiagnosticRow("PocketHub PC", DiagnosticLevel.ATTENTION, removed.message.orEmpty())
                }
            }
        }
        val update = async {
            if (settings.updateUrl.isBlank() || updateToken.isBlank()) DiagnosticRow("Home server", DiagnosticLevel.INFO, "Optional home server is not configured")
            else timed("Home server") {
                PrivateEndpoints.parse(settings.updateUrl)
                val raw = PrivateHttp.text(PrivateHttp.client(active.requestSeconds), Request.Builder()
                    .url(settings.updateUrl.trimEnd('/') + "/v1/stream-stats?limit=1").header("Authorization", "Bearer $updateToken").build())
                JSONObject(raw).getJSONArray("sessions")
                DiagnosticRow("Home server", DiagnosticLevel.READY, "The home server answered and accepts your read token")
            }
        }
        ConnectionReport(location.name.lowercase().replaceFirstChar { it.uppercase() }, listOfNotNull(stream.await(), app.await(), wake.await(), update.await()))
    }
    private suspend fun timed(title: String, block: suspend () -> DiagnosticRow): DiagnosticRow {
        val started = System.nanoTime()
        val row = try { block() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            DiagnosticRow(title, DiagnosticLevel.UNAVAILABLE, if (error.message?.startsWith("HTTP 401.") == true || error.message?.startsWith("HTTP 403.") == true)
                "Sign-in was rejected. Check this service's saved account or read token."
            else "No answer. It may be off, asleep or out of reach; else check the address.")
        }
        return row.copy(elapsedMs = ((System.nanoTime() - started) / 1_000_000).coerceAtLeast(0))
    }
}
