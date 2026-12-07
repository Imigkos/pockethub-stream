package com.pockethub.launcher.data

import com.pockethub.core.ResolvedLocation
import com.pockethub.core.RouteResolver
import kotlinx.coroutines.CancellationException

class LiveRouteResolver(private val settings: HubSettings, private val token: (String) -> String, private val hostUuid: String?) {
    private val home = settings.activeProfile(PlayLocation.HOME).copy(requestSeconds = 1)
    private val homeStream = LiveEnvironment(home, "", hostUuid)
    private val homeToken = if (settings.homeUpsnapUrl.isNotBlank()) token(settings.homeUpsnapUrl) else ""
    private val homeUpSnap = UpSnapApi(settings.homeUpsnapUrl, homeToken, 1)
    suspend fun resolve(): PlayLocation {
        val result = RouteResolver.resolve(settings.connectionMode, settings.homeReadinessUrl.isNotBlank(), settings.readinessUrl.isNotBlank()) {
            val stream = homeStream.probe()
            if (stream.ready) true
            else if (settings.homeUpsnapUrl.isNotBlank() && homeToken.isNotBlank() && settings.deviceId.isNotBlank()) {
                try { homeUpSnap.status(settings.deviceId).isNotBlank() }
                catch (cancelled: CancellationException) { throw cancelled }
                catch (_: Exception) { false }
            } else false
        }
        return if (result == ResolvedLocation.HOME) PlayLocation.HOME else PlayLocation.REMOTE
    }
}
