package com.pockethub.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockethub.core.ArtEntry
import com.pockethub.core.DemoScenario
import com.pockethub.launcher.BuildConfig
import com.pockethub.launcher.HubViewModel
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.WakeBackend

@Composable
internal fun SettingsScreen(model: HubViewModel, config: HubSettings, game: ArtEntry?, onBack: () -> Unit, onImport: () -> Unit) {
    var draft by remember(config) { mutableStateOf(config) }
    var timeout by remember(config) { mutableStateOf(config.timeoutSeconds.toString()) }
    var poll by remember(config) { mutableStateOf(config.pollSeconds.toString()) }
    var request by remember(config) { mutableStateOf(config.requestSeconds.toString()) }
    var bridgeToken by remember { mutableStateOf(model.vault.get("bridge")) }
    var updateToken by remember { mutableStateOf(model.vault.get("updates")) }
    var identity by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    val devices by model.devices.collectAsStateWithLifecycle()
    val signingIn by model.signingIn.collectAsStateWithLifecycle()
    val update by model.update.collectAsStateWithLifecycle()
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HubButton("Back", onBack)
            Text("Settings", fontSize = 25.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            HubButton("Save settings", {
                model.action {
                    val ready = draft.copy(timeoutSeconds = timeout.toIntOrNull() ?: error("Enter a whole number for timeout"),
                        pollSeconds = poll.toIntOrNull() ?: error("Enter a whole number for poll interval"),
                        requestSeconds = request.toIntOrNull() ?: error("Enter a whole number for request timeout"))
                    model.save(ready, bridgeToken, updateToken, onBack)
                }
            }, selected = true)
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            SettingsGroup("Try it without your PC") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Demo mode", fontWeight = FontWeight.Medium)
                        Text("Wake & Play uses a fake PC and never opens a real stream.", color = Muted, fontSize = 12.sp)
                    }
                    Switch(draft.demo, onCheckedChange = { draft = draft.copy(demo = it) })
                }
                ChoiceRow(DemoScenario.entries.map { it.name to when (it) {
                    DemoScenario.ALREADY_READY -> "Already awake"
                    DemoScenario.WAKING -> "Waking → ready"
                    DemoScenario.TIMEOUT -> "Timeout"
                } }, draft.scenario.name) { draft = draft.copy(scenario = DemoScenario.valueOf(it)) }
                Text("Save, then select your PC tile or Wake PC. Timeout demo finishes in 6 seconds.", color = Muted, fontSize = 12.sp)
            }
            SettingsGroup("Your one PC game") {
                Text(game?.let { "${it.title} · ${it.hostName ?: "Apollo"}" } ?: "No .art file imported", fontWeight = FontWeight.Medium)
                Text("Export a game launcher file from Apollo or Artemis, then select it here. Artemis must already be paired with this PC.", color = Muted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HubButton(if (game == null) "Import .art file" else "Replace .art file", onImport)
                    if (game != null) HubButton("Remove", model::removeGame)
                }
            }
            SettingsGroup("Apollo · your gaming PC") {
                Field("Streaming service URL", draft.readinessUrl, { draft = draft.copy(readinessUrl = it.trim()) },
                    "Example: http://YOUR-PC-TAILSCALE-IP:47989/serverinfo")
                Text("This is Apollo's address, not hserver. Pocket Hub checks the streaming service response before launching.", color = Muted, fontSize = 12.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Field("Wait up to (seconds)", timeout, { timeout = it }, modifier = Modifier.weight(1f))
                    Field("Poll every (seconds)", poll, { poll = it }, modifier = Modifier.weight(1f))
                    Field("Request timeout (seconds)", request, { request = it }, modifier = Modifier.weight(1f))
                }
            }
            SettingsGroup("Wake the PC through hserver") {
                ChoiceRow(listOf("UPSNAP" to "UpSnap directly", "BRIDGE" to "Private bridge"), draft.backend.name) { draft = draft.copy(backend = WakeBackend.valueOf(it)) }
                if (draft.backend == WakeBackend.UPSNAP) {
                    Field("UpSnap URL on hserver", draft.upsnapUrl, { draft = draft.copy(upsnapUrl = it.trim()) })
                    Field("Installed UpSnap version", draft.upsnapVersion, { draft = draft.copy(upsnapVersion = it) }, "Record the version shown by your installation; live compatibility still needs testing.")
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Field("UpSnap user email", identity, { identity = it }, modifier = Modifier.weight(1f))
                        Field("Password", password, { password = it }, secret = true, modifier = Modifier.weight(1f))
                    }
                    Text("Use an ordinary UpSnap user. The password is used only to sign in; the returned token is encrypted on this device.", color = Muted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        HubButton(if (signingIn) "Signing in…" else "Sign in & load PCs", {
                            model.signIn(draft.upsnapUrl, identity, password)
                            password = ""
                        }, enabled = !signingIn)
                        HubButton("Open UpSnap", { model.action { model.external.openUrl(draft.upsnapUrl) } })
                    }
                    devices.forEach { device ->
                        HubButton("${device.name} · ${device.id}", { draft = draft.copy(deviceId = device.id) }, selected = draft.deviceId == device.id)
                    }
                    Field("Apollo device ID in UpSnap", draft.deviceId, { draft = draft.copy(deviceId = it.trim()) }, "Choose Apollo above, or paste its actual UpSnap record ID.")
                } else {
                    Field("Bridge URL on hserver", draft.bridgeUrl, { draft = draft.copy(bridgeUrl = it.trim()) }, "Example after deployment: http://100.96.25.125:8092")
                    Field("Bridge wake token", bridgeToken, { bridgeToken = it }, secret = true)
                    Text("The optional bridge is included in the source. It wakes only its configured UpSnap device. It has not been deployed.", color = Muted, fontSize = 12.sp)
                }
            }
            SettingsGroup("APK updates · ${BuildConfig.VERSION_NAME}") {
                Field("Private update service URL", draft.updateUrl, { draft = draft.copy(updateUrl = it.trim()) }, "Use the optional hserver service, e.g. http://100.96.25.125:8092")
                Field("Update read token", updateToken, { updateToken = it }, secret = true)
                Text("Save these settings before checking. APKs are downloaded and checked here; Android asks you to confirm installation.", color = Muted, fontSize = 12.sp)
                Text(update.message, color = if (update.apk != null) Lime else Cream)
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HubButton("Check for updates", model::checkUpdates, enabled = !update.busy)
                    if (update.release != null && update.apk == null) HubButton("Download update", model::downloadUpdate, enabled = !update.busy)
                    if (update.apk != null) HubButton("Install update", model::installUpdate)
                    if (update.busy) HubButton("Cancel", model::cancelUpdate)
                }
            }
            SettingsGroup("Android") {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    HubButton("Android Settings", { model.action { model.external.androidSettings() } })
                    HubButton("Choose default Home app", { model.action { model.external.homeSettings() } })
                }
                Text("Pocket Hub will never change your default launcher automatically.", color = Muted, fontSize = 12.sp)
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

@Composable
private fun SettingsGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(20.dp)).padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(title, color = Lime, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        content()
    }
}

@Composable
private fun Field(label: String, value: String, change: (String) -> Unit, hint: String? = null, secret: Boolean = false, modifier: Modifier = Modifier) {
    OutlinedTextField(value = value, onValueChange = change, label = { Text(label, fontSize = 12.sp) },
        modifier = modifier.fillMaxWidth(), singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        supportingText = if (hint == null) null else ({ Text(hint, fontSize = 11.sp, color = Muted) }))
}

@Composable
private fun ChoiceRow(options: List<Pair<String, String>>, selected: String, select: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (key, label) -> HubButton(label, { select(key) }, selected = selected == key) }
    }
}
