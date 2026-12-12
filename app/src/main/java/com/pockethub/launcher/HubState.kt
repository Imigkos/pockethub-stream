package com.pockethub.launcher

import com.pockethub.launcher.data.PcLibrary
import com.pockethub.launcher.platform.ApkRelease
import java.io.File

/** A short confirmation at the bottom of the screen. [id] tells two toasts with the same words apart. */
data class Toast(val text: String, val id: Long)

/** What the full-screen launch screen shows while a game starts streaming. */
data class LaunchCard(val title: String, val art: File? = null, val desktop: Boolean = false)

/** Apollo's app list on the PC. [library] is the last good copy, kept while the PC sleeps. */
data class PcLibraryState(val library: PcLibrary? = null, val syncing: Boolean = false, val error: String? = null)

/** Settings > Updates: what the updater is doing, the release on offer and its verified download, if any. */
data class UpdateState(val busy: Boolean = false, val message: String = "Check for a newer APK", val release: ApkRelease? = null, val apk: File? = null)
