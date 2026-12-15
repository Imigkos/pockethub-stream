package com.pockethub.launcher.controller

import com.pockethub.core.catching
import com.pockethub.launcher.data.Credentials
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.PcAppPairing
import com.pockethub.launcher.data.PlayLocation
import com.pockethub.launcher.data.PocketHubPc
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * Whether this handheld is paired with the PocketHub PC app, and its token. The token stays in [credentials]
 * (encrypted); [pairedPc] is the PC's name for Settings, null when not paired.
 */
class PcAppAccess(private val credentials: Credentials, private val notices: UserNotices) {
    private val mutable = MutableStateFlow(credentials.pocketHubPc()?.pcName)
    val pairedPc: StateFlow<String?> = mutable.asStateFlow()

    fun token(): String = if (mutable.value == null) "" else credentials.pocketHubPc()?.token.orEmpty()
    fun paired(): Boolean = mutable.value != null

    fun save(pairing: PcAppPairing) { credentials.savePocketHubPc(pairing); mutable.value = pairing.pcName }
    fun forget() { credentials.savePocketHubPc(null); mutable.value = null }

    /** The PC app refused the token: the PC removed this handheld. Forget it and say how to pair again, once. */
    fun revoked() {
        if (mutable.value == null) return
        forget()
        notices.notify(PocketHubPc.Unpaired().message.orEmpty())
    }
}

/** Settings > Advanced > PocketHub PC: pair with the code shown on the PC, test the connection, forget the PC. */
class PocketHubPcController(
    private val scope: CoroutineScope,
    private val links: PcLinks,
    private val access: PcAppAccess,
    private val notices: UserNotices,
    private val route: ActiveRoute,
    private val changed: () -> Unit,
) {
    private val mutableBusy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = mutableBusy.asStateFlow()

    /** Pairs through the route in use first, then the other one; a wrong or expired code stops at once. */
    fun pair(config: HubSettings, code: String, deviceName: String) = work("Couldn't pair with your PC") {
        val clean = PocketHubPc.code(code)
        val pairing = firstAnswer(config) { link -> link.pair(clean, deviceName) }
        access.save(pairing)
        changed()
        notices.inform("Paired with ${pairing.pcName}")
    }

    /** Checks that the PC app answers on each route that has a PC address. */
    fun test(config: HubSettings) = work("Couldn't check PocketHub PC") {
        val answers = PlayLocation.entries.mapNotNull { target ->
            val profile = config.activeProfile(target)
            if (profile.pcAppUrl().isBlank()) null
            else target to catching { links.pcApp(profile).health() }.getOrDefault(false)
        }
        require(answers.isNotEmpty()) { "Set your PC's Home or Remote address in PC & network first" }
        notices.inform(answers.joinToString(" · ") { (target, ok) -> "${if (target == PlayLocation.HOME) "Home" else "Remote"}: ${if (ok) "answers" else "no answer"}" })
    }

    fun forget() {
        access.forget()
        changed()
        notices.inform("Forgot your PC. Remove this handheld in PocketHub PC too.")
    }

    private suspend fun <T> firstAnswer(config: HubSettings, call: suspend (com.pockethub.launcher.data.PocketHubPcLink) -> T): T {
        var failure: Exception? = null
        for (profile in routes(route.profile(config), config)) {
            try { return call(links.pcApp(profile)) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (answered: PocketHubPc.WrongCode) { throw answered }
            catch (answered: PocketHubPc.PairingClosed) { throw answered }
            catch (error: Exception) { failure = error }
        }
        throw failure ?: IllegalStateException("Set your PC's Home or Remote address in PC & network first")
    }

    private fun work(failure: String, block: suspend () -> Unit) {
        if (mutableBusy.value) return
        mutableBusy.value = true
        scope.launch {
            try { catching { block() }.onFailure { notices.fail(it, failure) } }
            finally { mutableBusy.value = false }
        }
    }

    companion object {
        /** The PC app's routes to try: [profile] (the one in use) first, then the other, each with a PC address, once. */
        fun routes(profile: HubSettings, config: HubSettings): List<HubSettings> =
            (listOf(profile.location) + PlayLocation.entries.filter { it != profile.location })
                .map { config.activeProfile(it) }.filter { it.pcAppUrl().isNotBlank() }.distinctBy { it.pcAppUrl() }
    }
}
