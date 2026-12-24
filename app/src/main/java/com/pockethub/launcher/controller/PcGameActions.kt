package com.pockethub.launcher.controller

import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.PcLaunchRequest
import com.pockethub.launcher.data.PocketHubPc
import com.pockethub.launcher.data.PocketHubPcLink
import com.pockethub.launcher.data.PocketHubPcStatus
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/**
 * What PocketHub PC does with games for the handheld: start a game on the PC before its stream opens (one-tap launch),
 * and force close a frozen game. Both need the handheld paired with the PC app; launch falls back quietly to the
 * normal stream start, which has Apollo start the game itself.
 */
class PcGameActions(
    private val links: PcLinks,
    private val access: PcAppAccess,
    private val pause: suspend (Long) -> Unit = { delay(it) },
    private val clock: () -> Long = System::currentTimeMillis,
) {
    /** How a start-first attempt ended. Only [READY] and [ALREADY_RUNNING] mean the game is up on the PC. */
    enum class Started { SKIPPED, READY, ALREADY_RUNNING, FELL_BACK }

    /** The stream's size, which the game starts at on Apollo's virtual display. */
    data class StreamSize(val width: Int, val height: Int, val fps: Int)

    /** Whether [startFirst] would ask the PC app to start the game [uuid]. */
    fun startsFirst(config: HubSettings, uuid: String?): Boolean =
        config.pcStartFirst && access.paired() && !uuid.isNullOrBlank() && !config.demo

    /**
     * Starts the game [uuid] on the PC and waits until its window is up (PocketHub PC says so, at most [WAIT_MS]),
     * updating [progress]. When anything goes wrong it says so on [progress] and returns [Started.FELL_BACK], and the
     * stream starts the game as before. Only a PC still at the Windows sign-in screen fails: Apollo can't start games
     * there either. [replace] lets the PC close another running game first; without it the PC refuses while one runs.
     */
    @Suppress("LongParameterList")
    suspend fun startFirst(profile: HubSettings, config: HubSettings, uuid: String?, title: String, size: StreamSize, replace: Boolean = false, progress: (String) -> Unit): Started {
        if (!startsFirst(config, uuid)) return Started.SKIPPED
        val token = access.token()
        val link = links.pcApp(profile)
        try {
            progress("Starting $title on your PC…")
            if (link.launch(token, PcLaunchRequest(checkNotNull(uuid), size.width, size.height, size.fps, replace = replace))) return Started.ALREADY_RUNNING
            val until = clock() + WAIT_MS
            var misses = 0
            while (clock() < until) {
                pause(POLL_MS)
                val launch = try { link.status(token).launch.also { misses = 0 } }
                    catch (cancelled: CancellationException) { throw cancelled }
                    catch (unpaired: PocketHubPc.Unpaired) { throw unpaired }
                    catch (ignored: Exception) { if (++misses >= 3) return fellBack(progress, "Your PC stopped answering") else null }
                if (launch == null || !launch.uuid.equals(uuid, ignoreCase = true)) continue
                when (launch.state) {
                    PocketHubPcStatus.LaunchState.READY -> { progress("$title is up on your PC · opening the stream"); return Started.READY }
                    PocketHubPcStatus.LaunchState.FAILED -> return fellBack(progress, launch.message ?: "Your PC couldn't start it")
                    else -> Unit
                }
            }
            // The game is starting but slow to show a window: the stream opens on whatever is there, as it would anyway.
            return Started.READY
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (expected: PocketHubPc.Unpaired) {
            access.revoked()
            return fellBack(progress, null)
        } catch (refused: PocketHubPc.Refused) {
            if (refused.code == "sign_in_needed") throw refused
            return fellBack(progress, refused.message)
        } catch (error: Exception) {
            return fellBack(progress, error.message)
        }
    }

    /**
     * Returns once the game [uuid] is on the PC's screen, so the launch screen can fade into it. Also returns when there
     * is nothing to wait for or no way to tell: not paired, a PC app too old to say, one that stopped answering, or no
     * game running [NO_GAME_MS] after this began. Never takes longer than [SCREEN_WAIT_MS].
     */
    suspend fun awaitOnScreen(profile: HubSettings, uuid: String?) {
        if (!access.paired()) return
        val token = access.token()
        val link = links.pcApp(profile)
        val began = clock()
        var misses = 0
        while (clock() - began < SCREEN_WAIT_MS) {
            val status = try { link.status(token).also { misses = 0 } }
                catch (cancelled: CancellationException) { throw cancelled }
                // The next status check on Home says so; a launch isn't the moment.
                catch (expected: PocketHubPc.Unpaired) { return }
                catch (ignored: Exception) { if (++misses >= 3) return else null }
            if (status != null) {
                val screen = status.gameScreen ?: return
                val sameGame = uuid.isNullOrBlank() || status.gameUuid == null || status.gameUuid.equals(uuid, ignoreCase = true)
                when {
                    screen == PocketHubPcStatus.GameScreen.STARTING && sameGame -> Unit
                    screen == PocketHubPcStatus.GameScreen.READY && sameGame -> return
                    screen == PocketHubPcStatus.GameScreen.OTHER -> return
                    // No game, or still the previous one: Apollo may only just be starting it.
                    clock() - began >= NO_GAME_MS -> return
                }
            }
            pause(SCREEN_POLL_MS)
        }
    }

    private fun fellBack(progress: (String) -> Unit, why: String?): Started {
        progress(listOfNotNull(why, "Starting through the stream instead…").joinToString(". "))
        return Started.FELL_BACK
    }

    /**
     * Force closes the game on the PC: PocketHub PC ends its process and closes it in Apollo. Tries the route in use,
     * then the other. Returns what to tell the user.
     */
    suspend fun forceClose(config: HubSettings, profile: HubSettings, name: String): String {
        check(access.paired()) { "Pair with PocketHub PC in Settings > Advanced to force close games" }
        val token = access.token()
        var failure: Exception? = null
        for (route in PocketHubPcController.routes(profile, config)) {
            val link: PocketHubPcLink = links.pcApp(route)
            try {
                val result = link.kill(token)
                return when {
                    result.process != null -> "Force closed $name on your PC"
                    result.warning != null -> "Apollo closed $name. ${result.warning}"
                    else -> "Apollo closed $name on your PC"
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (unpaired: PocketHubPc.Unpaired) { access.revoked(); throw unpaired }
            catch (expected: PocketHubPc.NothingRunning) { return "$name already closed on your PC" }
            catch (answered: PocketHubPc.NeedsApolloLogin) { throw answered }
            catch (answered: PocketHubPc.Refused) { throw answered }
            catch (error: Exception) { failure = error }
        }
        throw failure ?: IllegalStateException("Set your PC's Home or Remote address in PC & network first")
    }

    companion object {
        const val WAIT_MS = 75_000L
        const val POLL_MS = 1_000L
        const val SCREEN_WAIT_MS = 75_000L
        const val SCREEN_POLL_MS = 500L
        const val NO_GAME_MS = 10_000L
    }
}
