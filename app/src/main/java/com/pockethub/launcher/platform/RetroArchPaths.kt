package com.pockethub.launcher.platform

/** Paths passed to RetroArch for RetroArch itself to open; never read or rewrite its config. */
internal object RetroArchPaths {
    val packages = listOf("com.retroarch.aarch64", "com.retroarch", "com.retroarch.ra32")
    fun external(storage: String, packageName: String): String {
        require(packageName in packages)
        require(storage.startsWith('/') && storage.split('/').none { it == ".." || it == "." } && storage.none { it.isISOControl() })
        return "${storage.trimEnd('/')}/Android/data/$packageName/files"
    }
    fun configuration(storage: String, packageName: String): String = "${external(storage, packageName)}/retroarch.cfg"
    fun validConfiguration(path: String): Boolean = path.isEmpty() || (path.length <= 1024 && path.startsWith('/') && path.endsWith(".cfg", true) &&
        path.none { it.isISOControl() || it == '\\' || it == '#' } && path.removePrefix("/").split('/').none { it.isBlank() || it == "." || it == ".." })
}
