package com.pockethub.launcher.controller

import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Another game runs on the PC, and starting the wanted one would close it. */
class OtherGameRunning(val name: String) : Exception("$name is still running on your PC")

/**
 * What a launch needs from the person before it can go on, shown as dialogs over the launch screen. Answering no is
 * cancelling the launch, which also ends the wait here.
 */
class LaunchQuestions {
    /** Starting [next] closes [running], losing what wasn't saved. */
    data class Replace(val running: String, val next: String)
    /** The one-time pairing: [pin] goes into Apollo's [page]. */
    data class Pairing(val pin: String, val page: String)

    private val mutableReplace = MutableStateFlow<Replace?>(null)
    val replace: StateFlow<Replace?> = mutableReplace.asStateFlow()
    private val mutablePairing = MutableStateFlow<Pairing?>(null)
    val pairing: StateFlow<Pairing?> = mutablePairing.asStateFlow()
    private var answer: CompletableDeferred<Unit>? = null

    /** Returns once the person agrees to close [running]; until then nothing on the PC changes. */
    suspend fun confirmReplace(running: String, next: String) {
        val waiting = CompletableDeferred<Unit>()
        answer = waiting
        mutableReplace.value = Replace(running, next)
        try { waiting.await() } finally { mutableReplace.value = null; answer = null }
    }
    fun agreeToReplace() { answer?.complete(Unit) }

    /** Shows the PIN while Apollo waits for it; null when pairing ended either way. */
    fun showPairing(value: Pairing?) { mutablePairing.value = value }
}
