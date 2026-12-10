package com.pockethub.launcher.data

import org.json.JSONArray
import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SettingsTransferTest {
    private fun snapshot(format: Int = 1, art: Any = JSONObject.NULL) = JSONObject()
        .put("format", format).put("from", "com.pockethub.launcher")
        .put("store", JSONObject().put("config", JSONObject().put("s", HubSettings(demo = false).json()))
            .put("pins", JSONObject().put("set", JSONArray(listOf("a/b")))))
        .put("secrets", JSONObject().put("updates", "read-token").put("bridge", "wake-token"))
        .put("romm", JSONObject().put("address", "http://192.168.1.104:8080").put("favorites", JSONArray()))
        .put("art", art).toString()

    @Test fun summarizesWhatWouldBeCopied() {
        assertEquals(SettingsTransfer.Summary(preferences = 2, secrets = 2, launcher = false, romm = true), SettingsTransfer.summarize(snapshot()))
        assertEquals(true, SettingsTransfer.summarize(snapshot(art = "[host]\nname=PC")).launcher)
    }

    @Test fun refusesUnknownFormatsAndIncompleteSnapshots() {
        assertFailsWith<IllegalArgumentException> { SettingsTransfer.summarize(snapshot(format = 2)) }
        assertFailsWith<IllegalArgumentException> { SettingsTransfer.summarize(JSONObject().put("format", 1).toString()) }
        assertFailsWith<IllegalArgumentException> { SettingsTransfer.summarize("x".repeat(SettingsTransfer.MAX_SNAPSHOT_CHARS + 1)) }
    }
}
