package com.pockethub.launcher.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Keeps the saved UpSnap sign-ins alive. UpSnap's tokens expire (after 14 days by default) and only a token that still
 * works can be swapped for a new one, so this runs whenever PocketHub comes to the front, at most every [INTERVAL_MS].
 */
class UpSnapRenewal(
    private val saved: (baseUrl: String) -> String,
    private val save: (baseUrl: String, token: String) -> Unit,
    private val now: () -> Long = System::currentTimeMillis,
    private val request: suspend (baseUrl: String, token: String) -> String = { url, token -> UpSnapApi(url, token).renew() },
) {
    private val renewedAt = mutableMapOf<String, Long>()
    private val lock = Mutex()

    /** Renews the sign-in of each of [urls], which are addresses of one UpSnap: one that is out of reach now is renewed through another. */
    suspend fun renew(urls: List<String>) = lock.withLock {
        val addresses = urls.filter { it.isNotBlank() }.distinctBy { it.trimEnd('/') }
        for (url in addresses) {
            if (renewedAt[url]?.let { now() - it < INTERVAL_MS } == true) continue
            val token = saved(url)
            if (token.isBlank()) continue
            val fresh = (listOf(url) + (addresses - url)).firstNotNullOfOrNull { attempt(it, token) } ?: continue
            // A sign-in or transfer made while this waited is newer.
            if (saved(url) == token) save(url, fresh)
            renewedAt[url] = now()
        }
    }

    /** Null when it failed: the old token stays, and a wake says so if it has expired. */
    private suspend fun attempt(url: String, token: String): String? =
        try { request(url, token) }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (_: Exception) { null }

    companion object { const val INTERVAL_MS = 12 * 60 * 60 * 1000L }
}
