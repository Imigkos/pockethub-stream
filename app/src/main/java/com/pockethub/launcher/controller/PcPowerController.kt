package com.pockethub.launcher.controller

import com.pockethub.core.ArtEntry
import com.pockethub.core.catching
import com.pockethub.launcher.data.Credentials
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.PocketHubPc
import com.pockethub.launcher.data.UpSnapApi
import com.pockethub.launcher.platform.NetworkState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** Sends UpSnap's Sleep request for one device; [UpSnapApi.sleep] is the real one. */
fun interface Sleeper {
    suspend fun sleep(baseUrl: String, token: String, deviceId: String)
}

/** The quick menu's PC power actions: Wake PC (wake only, no stream) and Sleep (the PocketHub PC app, else UpSnap's Sleep-On-LAN). */
class PcPowerController(
    private val scope: CoroutineScope,
    private val notices: UserNotices,
    private val credentials: Credentials,
    private val links: PcLinks,
    private val route: ActiveRoute,
    private val settings: StateFlow<HubSettings>,
    private val game: StateFlow<ArtEntry?>,
    private val network: StateFlow<NetworkState>,
    private val wakeBusy: () -> Boolean,
    private val pcApp: PcAppAccess = PcAppAccess(credentials, notices),
    private val sleeper: Sleeper = Sleeper { url, token, device -> UpSnapApi(url, token, 15).sleep(device) },
) {
    /** Sends one wake request and stops there: no waiting for Apollo and no stream. Home's status shows the PC coming up. */
    fun wake() {
        if (wakeBusy()) return
        val config = settings.value
        if (config.demo) { notices.inform("Demo · would wake your PC. Nothing was sent."); return }
        if (!network.value.online) { notices.notify(Offline.ACTION); return }
        val hostUuid = game.value?.hostUuid
        scope.launch {
            catching {
                config.validate()
                val target = links.route(config, hostUuid)()
                route.set(target)
                links.environment(config.activeProfile(target), hostUuid).wake()
            }.onSuccess { notices.inform("Wake sent to your PC") }
                .onFailure { notices.fail(it, "Couldn't wake your PC") }
        }
    }

    /**
     * Puts the PC to sleep: through the PocketHub PC app when paired (the active route, then the other), else through
     * UpSnap's Sleep-On-LAN like UpSnap's own Sleep button (the active route's UpSnap first, then the other saved one).
     * [onAsleep] runs once the request was accepted.
     */
    fun sleep(onAsleep: () -> Unit) {
        val config = settings.value
        if (config.demo) { notices.inform("Demo · would put your PC to sleep. Nothing was sent."); return }
        if (!network.value.online) { notices.notify(Offline.ACTION); return }
        val profile = route.profile(config)
        scope.launch {
            catching { sleepPc(profile, config) }
                .onSuccess { onAsleep(); notices.inform("Putting your PC to sleep") }
                .onFailure { notices.fail(it, "Couldn't put your PC to sleep") }
        }
    }

    /** The PocketHub PC app on each route first, when paired; then UpSnap. */
    internal suspend fun sleepPc(profile: HubSettings, config: HubSettings) {
        var appFailure: Exception? = null
        val token = pcApp.token()
        if (token.isNotBlank()) {
            for (target in PocketHubPcController.routes(profile, config)) {
                try {
                    links.pcApp(target).sleep(token)
                    return
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: PocketHubPc.Unpaired) {
                    pcApp.revoked()
                    break
                } catch (error: Exception) {
                    appFailure = error
                }
            }
        }
        try {
            sleepThrough(sleepRoutes(profile, config), profile.deviceId)
        } catch (noUpSnap: IllegalStateException) {
            // No UpSnap sign-in to fall back on: the PC app's own failure says more.
            throw appFailure ?: noUpSnap
        }
    }

    /** Tries each UpSnap address that has a sign-in, in order, until one accepts the request. */
    internal suspend fun sleepThrough(urls: List<String>, deviceId: String) {
        var failure: Exception? = null
        for (url in urls) {
            val token = credentials.upSnapToken(url)
            if (token.isBlank()) continue
            try {
                sleeper.sleep(url, token, deviceId)
                return
            } catch (refused: UpSnapApi.Refused) {
                throw refused // UpSnap reached the PC's Sleep-On-LAN and it said no: another route won't help.
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                failure = error
            }
        }
        throw failure ?: IllegalStateException("Sign in to UpSnap in Settings first")
    }

    companion object {
        /** The UpSnap addresses to try for Sleep: the active route's first, then the others, each once. */
        fun sleepRoutes(profile: HubSettings, config: HubSettings): List<String> =
            listOf(profile.upsnapUrl, config.upsnapUrl, config.homeUpsnapUrl).filter { it.isNotBlank() }.distinctBy { it.trimEnd('/') }
    }
}
