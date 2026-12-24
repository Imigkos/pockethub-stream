package com.pockethub.launcher.platform

/** Local adapters are independent of RomM discovery: every server platform is browsable. */
object ConsoleLibrary {
    data class Adapter(val name: String, val core: String, val extensions: Set<String>)
    private val adapters = mapOf(
        "gba" to Adapter("Game Boy Advance", "mgba", setOf("gba")),
        "gb" to Adapter("Game Boy", "gambatte", setOf("gb")),
        "gbc" to Adapter("Game Boy Color", "gambatte", setOf("gbc", "gb")),
        "nes" to Adapter("Nintendo Entertainment System", "fceumm", setOf("nes", "unf", "unif")),
        "snes" to Adapter("Super Nintendo", "snes9x", setOf("sfc", "smc", "swc", "fig")),
        "sfam" to Adapter("Super Famicom", "snes9x", setOf("sfc", "smc")),
        "genesis" to Adapter("Mega Drive", "genesis_plus_gx", setOf("md", "gen", "bin")),
        "sms" to Adapter("Master System", "genesis_plus_gx", setOf("sms")),
        "gamegear" to Adapter("Game Gear", "genesis_plus_gx", setOf("gg"))
    )
    val rawExtensions = setOf("gba", "gb", "gbc", "nes", "unf", "unif", "sfc", "smc", "swc", "fig", "md", "gen", "bin", "sms", "gg", "n64", "z64", "v64", "nds", "3ds", "chd", "iso", "cso", "pce", "ws", "wsc", "ngp", "ngc", "a26", "a78", "lnx", "vb", "pbp")
    val localPlatforms: Set<String> get() = adapters.keys
    fun slug(value: String): String = value.lowercase(java.util.Locale.ROOT).also { require(Regex("[a-z0-9][a-z0-9-]{0,63}").matches(it)) { "Invalid console identifier." } }
    fun folder(platform: String): String = slug(platform).uppercase(java.util.Locale.ROOT)
    fun name(slug: String): String = adapters[slug]?.name ?: slug.uppercase(java.util.Locale.ROOT)
    fun core(slug: String): String = adapters[slug]?.core.orEmpty()
    fun validCore(value: String): Boolean = value.isEmpty() || Regex("[a-z0-9_]{1,60}").matches(value)
    fun extension(file: String): String = file.substringAfterLast('.', "").lowercase(java.util.Locale.ROOT)
    fun accepts(slug: String, file: String): Boolean = (slug == "gba" && extension(file) == "zip") || extension(file) in (adapters[slug]?.extensions ?: rawExtensions)
    /** Consoles without an adapter may keep a game's files in a folder of its own; see [DiscSet]. */
    fun takesFolders(slug: String): Boolean = slug !in adapters
    fun relative(rootId: String, documentId: String, slug: String): String {
        GbaPaths.sameVolume(rootId, documentId)
        val root = GbaPaths.mainFolder(rootId)
        val path = GbaPaths.relative(documentId)
        val relative = path.removePrefix("$root/")
        require(path.startsWith("$root/") && relative.split('/').size in 2..(if (takesFolders(slug)) 3 else 2) && relative.substringBefore('/').equals(folder(slug), true)) { "The game must be inside its console folder." }
        val file = relative.substringAfterLast('/')
        require(if (relative.count { it == '/' } == 2) DiscSet.opens(file) else accepts(slug, file)) { "Unsupported ROM file type." }
        return path
    }
}
