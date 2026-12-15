package com.pockethub.launcher.data

/** The secrets PocketHub's network clients use, by purpose. [SecretVault] keeps them encrypted on the handheld. */
interface Credentials {
    /** UpSnap's sign-in token for [baseUrl]; each UpSnap address has its own. */
    fun upSnapToken(baseUrl: String): String
    /** The private bridge's wake token. */
    fun bridgeToken(): String
    /** hserver's token for stream stats and the connection check. */
    fun updateToken(): String
    /** The PocketHub PC app's pairing, or null when this handheld isn't paired with it. */
    fun pocketHubPc(): PcAppPairing?
    /** Keeps a new pairing, or forgets it when [pairing] is null. */
    fun savePocketHubPc(pairing: PcAppPairing?)
}
