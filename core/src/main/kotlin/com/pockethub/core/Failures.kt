package com.pockethub.core

import kotlinx.coroutines.CancellationException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.PortUnreachableException
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/**
 * Runs [block] and hands back its failure as a [Result], except cancellation: a cancelled coroutine must stop,
 * never report an error. Use it instead of `runCatching` around anything that suspends.
 */
inline fun <T> catching(block: () -> T): Result<T> =
    try { Result.success(block()) } catch (cancelled: CancellationException) { throw cancelled } catch (error: Exception) { Result.failure(error) }

/** Words for failures that reach a person. */
object Failures {
    /**
     * A sentence for [error], led by [action] (such as "Couldn't wake your PC"). Network failures from the HTTP stack
     * carry raw socket text ("Failed to connect to /100.96.25.125:8091"), so they are replaced with what happened and
     * what to check. Messages PocketHub wrote itself are kept as they are.
     */
    fun describe(error: Throwable, action: String): String =
        reason(error)?.let { "$action: $it" } ?: error.message?.takeIf { it.isNotBlank() } ?: action

    /** What went wrong on the network, or null when [error] is not a connection failure. */
    fun reason(error: Throwable): String? = when (error) {
        is UnknownHostException -> "the server's address couldn't be found. Check Wi-Fi or Tailscale."
        is ConnectException, is NoRouteToHostException, is PortUnreachableException ->
            "the server didn't answer. Check Wi-Fi or Tailscale, and that the server is running."
        // SocketTimeoutException is an InterruptedIOException, as is OkHttp's whole-call timeout.
        is InterruptedIOException -> "the server took too long to answer. Check Wi-Fi or Tailscale."
        is SSLException -> "a secure connection couldn't be made."
        else -> null
    }
}
