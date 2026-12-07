package com.pockethub.core

import kotlinx.coroutines.withTimeoutOrNull

enum class ConnectionMode { AUTO, HOME, REMOTE }
enum class ResolvedLocation { HOME, REMOTE }

object RouteResolver {
    /** Detection is read-only. A caller freezes the result for its entire wake attempt. */
    suspend fun resolve(mode: ConnectionMode, homeConfigured: Boolean, remoteConfigured: Boolean,
        homeReachable: suspend () -> Boolean): ResolvedLocation = when (mode) {
        ConnectionMode.HOME -> ResolvedLocation.HOME
        ConnectionMode.REMOTE -> ResolvedLocation.REMOTE
        ConnectionMode.AUTO -> when {
            !homeConfigured -> ResolvedLocation.REMOTE
            !remoteConfigured -> ResolvedLocation.HOME
            withTimeoutOrNull(2_000) { homeReachable() } == true -> ResolvedLocation.HOME
            else -> ResolvedLocation.REMOTE
        }
    }
}
