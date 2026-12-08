package com.pockethub.launcher.platform

import kotlin.test.*

class RetroArchPathsTest {
    @Test fun configAndExternalDirectoriesBelongToTheChosenInstallationAndAndroidUser() {
        for (pkg in RetroArchPaths.packages) {
            assertEquals("/storage/emulated/10/Android/data/$pkg/files/retroarch.cfg", RetroArchPaths.configuration("/storage/emulated/10", pkg))
        }
        assertFails { RetroArchPaths.configuration("/storage/emulated/0", "com.pockethub.launcher") }
        assertFails { RetroArchPaths.configuration("/storage/../0", "com.retroarch") }
    }
    @Test fun acceptsExistingConfigPathsWithoutRequiringPrivateFileReads() {
        assertTrue(RetroArchPaths.validConfiguration(""))
        assertTrue(RetroArchPaths.validConfiguration("/data/user/10/com.retroarch/files/retroarch.cfg"))
        assertTrue(RetroArchPaths.validConfiguration("/storage/emulated/0/RetroArch/My config.cfg"))
        listOf("relative.cfg", "/tmp/../retroarch.cfg", "/tmp//retroarch.cfg", "/tmp/config.zip", "/tmp/config.cfg\n", "/tmp/config#other.cfg").forEach {
            assertFalse(RetroArchPaths.validConfiguration(it))
        }
    }
}
