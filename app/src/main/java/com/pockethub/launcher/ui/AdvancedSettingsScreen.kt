@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.pockethub.launcher.ui

import android.content.Intent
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
import androidx.compose.ui.platform.LocalContext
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
internal fun AdvancedSettingsScreen(model: HubViewModel, config: HubSettings, game: ArtEntry?, section: String, onBack: () -> Unit, onImport: () -> Unit, startPresses: Int = 0) {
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
    // START saves, the way it confirms on a console.
    val startBaseline = remember { startPresses }
    LaunchedEffect(startPresses) { if (startPresses != startBaseline && !discardDialog) save() }
    val pane = remember { SettingsPane() }
    val (title, summary) = when (section) {
        "PC" -> "PC & network" to "Where PocketHub finds your gaming PC at home and over Tailscale, and which service wakes it."
        "Account" -> "UpSnap account" to "Sign in once, then pick the PC that runs Apollo."
        "Playnite" -> "Playnite launcher" to "The Artemis .art export that opens your Playnite library."
        "Updates" -> "Update service" to "Where PocketHub checks for new builds."
        else -> "Demo & troubleshooting" to "Simulated wake scenarios and timing."
    }
    CompositionLocalProvider(LocalSettingsPane provides pane) {
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Settings  ›  Advanced  ›", fontSize = 16.sp, color = Muted)
            Text(title, fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f)); BatteryIndicator()
        }
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(Modifier.weight(0.6f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when (section) {
                "PC" -> {
                    TextSetting("Home PC IP / serverinfo URL", draft.homeReadinessUrl, { draft = draft.copy(homeReadinessUrl = it.trim()) }, Modifier.focusRequester(first), hint = "LAN IP, e.g. 192.168.1.100. A complete URL can use a custom port.")
                    TextSetting("Remote PC IP / serverinfo URL", draft.readinessUrl, { draft = draft.copy(readinessUrl = it.trim()) }, hint = "Gaming PC Tailscale IP, e.g. 100.83.184.83")
                    TextSetting("Home UpSnap URL", draft.homeUpsnapUrl, { draft = draft.copy(homeUpsnapUrl = it.trim()) }, hint = "hserver LAN URL, e.g. http://192.168.1.104:8091. Sign in once for this address.")
                    TextSetting("Remote UpSnap URL", draft.upsnapUrl, { draft = draft.copy(upsnapUrl = it.trim()) }, hint = "hserver Tailscale URL")
                    SettingsAction("Wake service", "Choose the existing service responsible for waking Apollo", { draft = draft.copy(backend = if (draft.backend == WakeBackend.UPSNAP) WakeBackend.BRIDGE else WakeBackend.UPSNAP) }, value = if (draft.backend == WakeBackend.UPSNAP) "UpSnap" else "Bridge",
                        onAdjust = { draft = draft.copy(backend = if (draft.backend == WakeBackend.UPSNAP) WakeBackend.BRIDGE else WakeBackend.UPSNAP) })
                    if (draft.backend == WakeBackend.BRIDGE) {
                        TextSetting("Private bridge URL", draft.bridgeUrl, { draft = draft.copy(bridgeUrl = it.trim()) })
                        TextSetting("Bridge wake token", bridgeToken, { bridgeToken = it.trim() }, secret = true)
                    }
                    Text("Automatic uses a responding home PC or authenticated home UpSnap record as LAN evidence. Configure the home UpSnap address/account to detect home while the PC is asleep. Artemis chooses the stream route for its paired host; configure both IPs there.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                }
                "Account" -> {
                    SettingsAction("Sign-in address", "Select which UpSnap address to use", { signInHome = !signInHome }, Modifier.focusRequester(first), value = if (signInHome) "Home" else "Remote", onAdjust = { signInHome = !signInHome })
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
                    Text("One launcher opens your Playnite library. Artemis must already be paired with the PC. With the Playnite add-on syncing to your update service, PocketHub also uses this file to find your PC and lists each game on Home.", color = Muted, fontSize = 13.sp, modifier = Modifier.padding(12.dp))
                }
                "Updates" -> {
                    TextSetting("Update service URL", draft.updateUrl, { draft = draft.copy(updateUrl = it.trim()) }, Modifier.focusRequester(first), hint = "Example: http://100.96.25.125:8092")
                    TextSetting("Update read token", updateToken, { updateToken = it.trim() }, secret = true)
                    Text("Save before checking for updates. Only the read token belongs here. Android still asks you to confirm installation.", color = Muted, fontSize = 12.sp, modifier = Modifier.padding(12.dp))
                }
                else -> {
                    val context = LocalContext.current
                    SettingsAction("Copy settings from PocketHub", "Bring over addresses, tokens, theme, pins and the Playnite launcher from the regular PocketHub app.", {
                        (context as? com.pockethub.launcher.MainActivity)?.settingsImport?.request()
                    })
                    // Trial build (milestone M2): Artemis's own PC list, pairing and stream screens, running inside PocketHub Stream.
                    SettingsAction("Built-in streaming (trial)", "Add your PC, pair with Apollo and stream an app without the Artemis app.", {
                        context.startActivity(Intent(context, com.limelight.PcView::class.java))
                    })
                    ToggleSetting("Demo mode", "Simulates the PC flow without waking or streaming.", draft.demo, Modifier.focusRequester(first)) { draft = draft.copy(demo = it) }
                    val scenarios = DemoScenario.entries
                    fun scenario(by: Int) { draft = draft.copy(scenario = scenarios[Math.floorMod(draft.scenario.ordinal + by, scenarios.size)]) }
                    SettingsAction("Demo scenario", "Which wake outcome demo mode plays.", { scenario(1) }, onAdjust = ::scenario,
                        value = when (draft.scenario) { DemoScenario.ALREADY_READY -> "Already awake"; DemoScenario.WAKING -> "Waking → ready"; DemoScenario.TIMEOUT -> "Timeout" })
                    TextSetting("Wake timeout (seconds)", draft.timeoutSeconds.toString(), { value -> model.action { draft = draft.copy(timeoutSeconds = value.toIntOrNull() ?: error("Enter a whole number")) } })
                    TextSetting("Poll interval (seconds)", draft.pollSeconds.toString(), { value -> model.action { draft = draft.copy(pollSeconds = value.toIntOrNull() ?: error("Enter a whole number")) } })
                    TextSetting("Request timeout (seconds)", draft.requestSeconds.toString(), { value -> model.action { draft = draft.copy(requestSeconds = value.toIntOrNull() ?: error("Enter a whole number")) } })
                }
            }
        }
        SettingsInfoPanel(pane, title, summary, Modifier.weight(0.4f).fillMaxHeight())
        }
        HintBar(left = listOf(ButtonHint("Start", "Save changes", save)), right = listOf(ButtonHint("A", "Select"), ButtonHint("B", "Back", back)))
    }
    }
    if (discardDialog) ConsoleAlertDialog(onDismissRequest = { discardDialog = false }, title = { Text("Save changes?") }, text = { Text("Your setup changes haven't been saved.") },
        confirmButton = { DialogButton(onClick = { discardDialog = false; save() }) { Text("Save") } },
        dismissButton = { DialogButton(onClick = { discardDialog = false; onBack() }) { Text("Discard") } })
}
