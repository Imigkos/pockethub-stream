package com.pockethub.launcher.data

import com.pockethub.core.PrivateEndpoints
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import okhttp3.Request
import org.json.JSONObject

enum class DiagnosticLevel { READY, ATTENTION, UNAVAILABLE, INFO }
data class DiagnosticRow(val title: String, val level: DiagnosticLevel, val detail: String, val elapsedMs: Long = 0)
data class ConnectionReport(val location: String, val rows: List<DiagnosticRow>, val checkedAt: Long = System.currentTimeMillis())
data class DiagnosticsState(val busy: Boolean = false, val report: ConnectionReport? = null, val message: String = "")

/** Only GET probes. Running this report never wakes, launches or changes a VPN. */
class ConnectionDiagnostics(private val settings: HubSettings, private val hostUuid: String?,
    private val upSnapToken: (String) -> String, private val updateToken: String) {
    suspend fun run(): ConnectionReport = coroutineScope {
        if (settings.demo) return@coroutineScope ConnectionReport("Demo", listOf(
            DiagnosticRow("Streaming service", DiagnosticLevel.INFO, "Demo mode: no PC request sent"),
            DiagnosticRow("Wake service", DiagnosticLevel.INFO, "Demo mode: no wake request sent"),
            DiagnosticRow("Update service", DiagnosticLevel.INFO, "Demo mode: no update request sent")))
        val location = LiveRouteResolver(settings, upSnapToken, hostUuid).resolve()
        val active = settings.activeProfile(location)
        val stream = async {
            if (active.readinessUrl.isBlank()) DiagnosticRow("Streaming service", DiagnosticLevel.ATTENTION, "Set the ${location.name.lowercase()} PC address under Advanced")
            else timed("Streaming service") {
                val probe = LiveEnvironment(active, "", hostUuid).probe()
                DiagnosticRow("Streaming service", if (probe.ready) DiagnosticLevel.READY else DiagnosticLevel.ATTENTION,
                    if (probe.ready) (if (hostUuid == null) "Apollo responded with a valid streaming identity" else "Apollo responded and matches your launcher") else probe.detail.take(200))
            }
        }
        val wake = async {
            if (active.backend != WakeBackend.UPSNAP) DiagnosticRow("Wake service", DiagnosticLevel.INFO, "Private bridge selected. No wake command sent.")
            else if (active.deviceId.isBlank() || upSnapToken(active.upsnapUrl).isBlank())
                DiagnosticRow("Wake service", DiagnosticLevel.ATTENTION, "Sign in to this route's UpSnap address and select Apollo under Advanced")
            else timed("Wake service") {
                val power = UpSnapApi(active.upsnapUrl, upSnapToken(active.upsnapUrl), active.requestSeconds).status(active.deviceId)
                DiagnosticRow("Wake service", DiagnosticLevel.READY, when (power) {
                    "online" -> "Authenticated device read succeeded. PC is on."
                    "offline" -> "Authenticated device read succeeded. PC is off or asleep."
                    "waking", "pending" -> "Authenticated device read succeeded. PC is starting."
                    else -> "Authenticated device read succeeded; power is not confirmed."
                })
            }
        }
        val update = async {
            if (settings.updateUrl.isBlank() || updateToken.isBlank()) DiagnosticRow("Update service", DiagnosticLevel.INFO, "Optional update service is not configured")
            else timed("Update service") {
                PrivateEndpoints.parse(settings.updateUrl)
                val raw = PrivateHttp.text(PrivateHttp.client(active.requestSeconds), Request.Builder()
                    .url(settings.updateUrl.trimEnd('/') + "/v1/update").header("Authorization", "Bearer $updateToken").build())
                val json = JSONObject(raw)
                require(json.getString("packageId") == "com.pockethub.launcher" && json.getLong("versionCode") > 0)
                DiagnosticRow("Update service", DiagnosticLevel.READY, "Authenticated manifest read succeeded")
            }
        }
        ConnectionReport(location.name.lowercase().replaceFirstChar { it.uppercase() }, listOf(stream.await(), wake.await(), update.await()))
    }
    private suspend fun timed(title: String, block: suspend () -> DiagnosticRow): DiagnosticRow {
        val started = System.nanoTime()
        val row = try { block() }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            DiagnosticRow(title, DiagnosticLevel.UNAVAILABLE, if (error.message?.startsWith("HTTP 401.") == true || error.message?.startsWith("HTTP 403.") == true)
                "Sign-in was rejected. Check this service's saved account or read token."
            else "Could not read a valid response. Check the address and network connection.")
        }
        return row.copy(elapsedMs = ((System.nanoTime() - started) / 1_000_000).coerceAtLeast(0))
    }
}
