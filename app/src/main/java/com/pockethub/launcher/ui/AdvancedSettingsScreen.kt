@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.pockethub.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockethub.core.ArtEntry
import com.pockethub.core.DemoScenario
import com.pockethub.core.ProfileAddress
import com.pockethub.launcher.HubViewModel
import com.pockethub.launcher.data.HubSettings
import com.pockethub.launcher.data.WakeBackend

@Composable
internal fun AdvancedSettingsScreen(model: HubViewModel, config: HubSettings, game: ArtEntry?, section: String, onBack: () -> Unit, onImport: () -> Unit) {
    var draft by remember { mutableStateOf(config) }
    var bridgeToken by remember { mutableStateOf(model.vault.get("bridge")) }
    var updateToken by remember { mutableStateOf(model.vault.get("updates")) }
    val oldBridge = remember { bridgeToken }; val oldUpdate = remember { updateToken }
    var identity by remember { mutableStateOf("") }; var password by remember { mutableStateOf("") }
    var signInHome by remember { mutableStateOf(false) }
    var discardDialog by remember { mutableStateOf(false) }
    val devices by model.devices.collectAsStateWithLifecycle()
    val signingIn by model.signingIn.collectAsStateWithLifecycle()
    val first = remember { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); withFrameNanos { }; first.requestFocus() }
    val save: () -> Unit = {
        model.action { model.save(draft.copy(readinessUrl = ProfileAddress.serverInfo(draft.readinessUrl), homeReadinessUrl = ProfileAddress.serverInfo(draft.homeReadinessUrl)), bridgeToken, updateToken, onBack) }
    }
    val back: () -> Unit = { if (draft != config || bridgeToken != oldBridge || updateToken != oldUpdate) discardDialog = true else onBack() }
    BackHandler { back() }
    Column(Modifier.fillMaxSize().padding(horizontal = 28.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            HubButton("B  Back", back)
            Text("Advanced / $section", fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f)); HubButton("Save changes", save, selected = true)
        }
        Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (section) {
                "PC" -> {
                    TextSetting("Home PC IP / serverinfo URL", draft.homeReadinessUrl, { draft = draft.copy(homeReadinessUrl = it.trim()) }, Modifier.focusRequester(first), hint = "LAN IP, e.g. 192.168.1.100. A complete URL can use a custom port.")
                    TextSetting("Remote PC IP / serverinfo URL", draft.readinessUrl, { draft = draft.copy(readinessUrl = it.trim()) }, hint = "Gaming PC Tailscale IP, e.g. 100.83.184.83")
                    TextSetting("Home UpSnap URL", draft.homeUpsnapUrl, { draft = draft.copy(homeUpsnapUrl = it.trim()) }, hint = "hserver LAN URL, e.g. http://192.168.1.104:8091. Sign in once for this address.")
                    TextSetting("Remote UpSnap URL", draft.upsnapUrl, { draft = draft.copy(upsnapUrl = it.trim()) }, hint = "hserver Tailscale URL")
                    SettingsAction("Wake service", "Choose the existing service responsible for waking Apollo", { draft = draft.copy(backend = if (draft.backend == WakeBackend.UPSNAP) WakeBackend.BRIDGE else WakeBackend.UPSNAP) }, value = if (draft.backend == WakeBackend.UPSNAP) "UpSnap" else "Bridge")
                    if (draft.backend == WakeBackend.BRIDGE) {
                        TextSetting("Private bridge URL", draft.bridgeUrl, { draft = draft.copy(bridgeUrl = it.trim()) })
                        TextSetting("Bridge wake token", bridgeToken, { bridgeToken = it.trim() }, secret = true)
                    }
                    Text("Automatic uses a responding home PC or authenticated home UpSnap record as LAN evidence. Configure the home UpSnap address/account to detect home while the PC is asleep. Artemis chooses the stream route for its paired host; configure both IPs there.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                }
                "Account" -> {
                    SettingsAction("Sign-in address", "Select which UpSnap address to use", { signInHome = !signInHome }, Modifier.focusRequester(first), value = if (signInHome) "Home" else "Remote")
                    Text(if (signInHome) draft.homeUpsnapUrl.ifBlank { draft.upsnapUrl } else draft.upsnapUrl, color = Muted, fontSize = 12.sp)
                    TextSetting("UpSnap email / username", identity, { identity = it })
                    TextSetting("Password", password, { password = it }, secret = true)
                    SettingsAction(if (signingIn) "Signing in…" else "Sign in & load PCs", "Use your ordinary UpSnap account", {
                        model.signIn(if (signInHome) draft.homeUpsnapUrl.ifBlank { draft.upsnapUrl } else draft.upsnapUrl, identity, password); password = ""
                    }, enabled = !signingIn)
                    devices.forEach { pc -> SettingsAction(pc.name, "Select this PC for wake and status", { draft = draft.copy(deviceId = pc.id) }, value = if (draft.deviceId == pc.id) "Selected" else "Select") }
                    TextSetting("Apollo device ID", draft.deviceId, { draft = draft.copy(deviceId = it.trim()) }, hint = "Select Apollo above; paste an ID only if needed")
                }
                "Playnite" -> {
                    SettingsAction(if (game == null) "Import Playnite launcher" else "Replace Playnite launcher", game?.title ?: "Choose your real Artemis .art export", onImport, Modifier.focusRequester(first))
                    if (game != null) SettingsAction("Remove imported launcher", "You will need to import it again before playing", model::removeGame)
                    Text("One launcher opens your Playnite library. Artemis must already be paired with the PC.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                }
                "Updates" -> {
                    TextSetting("Update service URL", draft.updateUrl, { draft = draft.copy(updateUrl = it.trim()) }, Modifier.focusRequester(first), hint = "Example: http://100.96.25.125:8092")
                    TextSetting("Update read token", updateToken, { updateToken = it.trim() }, secret = true)
                    Text("Save before checking for updates. Only the read token belongs here. Android still asks you to confirm installation.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                }
                else -> {
                    SettingsAction("Demo mode", "Simulates the PC flow without waking or streaming", { draft = draft.copy(demo = !draft.demo) }, Modifier.focusRequester(first), value = if (draft.demo) "On" else "Off")
                    DemoScenario.entries.forEach { scenario -> SettingsAction(when (scenario) { DemoScenario.ALREADY_READY -> "Already awake"; DemoScenario.WAKING -> "Waking → ready"; DemoScenario.TIMEOUT -> "Timeout" }, "Demo scenario", { draft = draft.copy(scenario = scenario) }, value = if (draft.scenario == scenario) "Selected" else "Select") }
                    TextSetting("Wake timeout (seconds)", draft.timeoutSeconds.toString(), { value -> model.action { draft = draft.copy(timeoutSeconds = value.toIntOrNull() ?: error("Enter a whole number")) } })
                    TextSetting("Poll interval (seconds)", draft.pollSeconds.toString(), { value -> model.action { draft = draft.copy(pollSeconds = value.toIntOrNull() ?: error("Enter a whole number")) } })
                    TextSetting("Request timeout (seconds)", draft.requestSeconds.toString(), { value -> model.action { draft = draft.copy(requestSeconds = value.toIntOrNull() ?: error("Enter a whole number")) } })
                }
            }
        }
        Text("A  Edit / select     B  Back     D-pad  Navigate", color = Muted, fontSize = 10.sp)
    }
    if (discardDialog) ConsoleAlertDialog(onDismissRequest = { discardDialog = false }, title = { Text("Save changes?") }, text = { Text("Your setup changes haven't been saved.") },
        confirmButton = { TextButton(onClick = { discardDialog = false; save() }) { Text("Save") } },
        dismissButton = { TextButton(onClick = { discardDialog = false; onBack() }) { Text("Discard") } })
}
