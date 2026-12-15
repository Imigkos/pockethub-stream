package com.pockethub.launcher.controller

import com.pockethub.core.PcStatus
import com.pockethub.core.WakeEnvironment
import com.pockethub.launcher.data.Credentials
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.LiveEnvironment
import com.pockethub.launcher.data.LivePcStatus
import com.pockethub.launcher.data.LivePocketHubPc
import com.pockethub.launcher.data.PocketHubPcLink
import com.pockethub.launcher.data.LiveRouteResolver
import com.pockethub.launcher.data.PlayLocation
import com.pockethub.launcher.data.WakeBackend

/**
 * The network pieces built from one set of settings. [LivePcLinks] talks to Apollo, UpSnap and the bridge; the
 * controllers' unit tests swap in fakes, so no test needs a PC.
 */
interface PcLinks {
    /** A read-only check that picks home or remote for [config]. */
    fun route(config: HubSettings, hostUuid: String?): suspend () -> PlayLocation
    /** Probes Apollo and sends the wake request, for one route's [active] settings. */
    fun environment(active: HubSettings, hostUuid: String?): WakeEnvironment
    /** Reads the PC's power and streaming status on one route without waking it. */
    fun status(active: HubSettings, hostUuid: String?): suspend () -> PcStatus
    /** The PocketHub PC app on one route's [active] settings. */
    fun pcApp(active: HubSettings): PocketHubPcLink
}

class LivePcLinks(private val credentials: Credentials, private val access: PcAppAccess) : PcLinks {
    override fun route(config: HubSettings, hostUuid: String?): suspend () -> PlayLocation =
        LiveRouteResolver(config, credentials::upSnapToken, hostUuid)::resolve

    override fun environment(active: HubSettings, hostUuid: String?): WakeEnvironment =
        LiveEnvironment(active, if (active.backend == WakeBackend.UPSNAP) credentials.upSnapToken(active.upsnapUrl) else credentials.bridgeToken(), hostUuid)

    override fun status(active: HubSettings, hostUuid: String?): suspend () -> PcStatus =
        LivePcStatus(active, credentials.upSnapToken(active.upsnapUrl), hostUuid, pcApp(active), access::token, access::revoked)::observe

    override fun pcApp(active: HubSettings): PocketHubPcLink = LivePocketHubPc(active.pcAppUrl(), active.requestSeconds)
}
