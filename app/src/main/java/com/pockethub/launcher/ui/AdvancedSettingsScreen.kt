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
    val pairedPc by model.pcAppPaired.collectAsStateWithLifecycle()
    val pairing by model.pcAppBusy.collectAsStateWithLifecycle()
    var pairCode by remember { mutableStateOf("") }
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
        "PcApp" -> "PocketHub PC" to "The companion app on your gaming PC. Once paired, it reports why Apollo isn't ready and what's running, and puts the PC to sleep."
        "Playnite" -> "Playnite launcher" to "The Apollo .art export that opens your Playnite library."
        "Updates" -> "Home server" to "hserver's home service: downloadable themes, a speed test and your stream stats."
        else -> "Demo & troubleshooting" to "Simulated wake scenarios and timing."
    }
    val icon = when (section) {
        "PC" -> ConsoleIcons.Pc
        "Account" -> ConsoleIcons.User
        "PcApp" -> ConsoleIcons.Handheld
        "Playnite" -> ConsoleIcons.Play
        "Updates" -> ConsoleIcons.Server
        else -> ConsoleIcons.Wrench
    }
    CompositionLocalProvider(LocalSettingsPane provides pane) {
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PageTitle(icon, title, detail = "Settings · Advanced")
            Spacer(Modifier.weight(1f)); ConsoleClock(); BatteryIndicator()
        }
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(Modifier.weight(0.6f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            when (section) {
                "PC" -> {
                    TextSetting("Home PC IP / serverinfo URL", draft.homeReadinessUrl, { draft = draft.copy(homeReadinessUrl = it.trim()) }, Modifier.focusRequester(first), hint = "LAN IP, e.g. 192.168.1.100. A complete URL can use a custom port.",
                        icon = ConsoleIcons.Home)
                    TextSetting("Remote PC IP / serverinfo URL", draft.readinessUrl, { draft = draft.copy(readinessUrl = it.trim()) }, hint = "Gaming PC Tailscale IP, e.g. 100.83.184.83", icon = ConsoleIcons.Route)
                    TextSetting("Home UpSnap URL", draft.homeUpsnapUrl, { draft = draft.copy(homeUpsnapUrl = it.trim()) }, hint = "hserver LAN URL, e.g. http://192.168.1.104:8091. Sign in once for this address.",
                        icon = ConsoleIcons.Home)
                    TextSetting("Remote UpSnap URL", draft.upsnapUrl, { draft = draft.copy(upsnapUrl = it.trim()) }, hint = "hserver Tailscale URL", icon = ConsoleIcons.Route)
                    SettingsAction("Wake service", "Choose the existing service responsible for waking Apollo", { draft = draft.copy(backend = if (draft.backend == WakeBackend.UPSNAP) WakeBackend.BRIDGE else WakeBackend.UPSNAP) }, value = if (draft.backend == WakeBackend.UPSNAP) "UpSnap" else "Bridge",
                        onAdjust = { draft = draft.copy(backend = if (draft.backend == WakeBackend.UPSNAP) WakeBackend.BRIDGE else WakeBackend.UPSNAP) },
                        icon = ConsoleIcons.Wake)
                    if (draft.backend == WakeBackend.BRIDGE) {
                        TextSetting("Private bridge URL", draft.bridgeUrl, { draft = draft.copy(bridgeUrl = it.trim()) }, icon = ConsoleIcons.Server)
                        TextSetting("Bridge wake token", bridgeToken, { bridgeToken = it.trim() }, secret = true, icon = ConsoleIcons.Key)
                    }
                    SettingsNote("Automatic uses a responding home PC or authenticated home UpSnap record as LAN evidence. Configure the home UpSnap address/account to detect home while the PC is asleep. The stream uses the Apollo address of the chosen play location.",
                        Modifier.padding(top = 8.dp))
                }
                "Account" -> {
                    SettingsAction("Sign-in address", "Select which UpSnap address to use", { signInHome = !signInHome }, Modifier.focusRequester(first), value = if (signInHome) "Home" else "Remote", onAdjust = { signInHome = !signInHome }, icon = ConsoleIcons.Route)
                    SettingsNote(if (signInHome) draft.homeUpsnapUrl.ifBlank { draft.upsnapUrl } else draft.upsnapUrl)
                    TextSetting("UpSnap email / username", identity, { identity = it }, icon = ConsoleIcons.User)
                    TextSetting("Password", password, { password = it }, secret = true, icon = ConsoleIcons.Key)
                    SettingsAction(if (signingIn) "Signing in…" else "Sign in & load PCs", "Use your ordinary UpSnap account", {
                        model.signIn(if (signInHome) draft.homeUpsnapUrl.ifBlank { draft.upsnapUrl } else draft.upsnapUrl, draft.upsnapUrl, identity, password); password = ""
                    }, enabled = !signingIn, icon = ConsoleIcons.Check)
                    devices.forEach { pc -> SettingsAction(pc.name, "Select this PC for wake and status", { draft = draft.copy(deviceId = pc.id) },
                        value = if (draft.deviceId == pc.id) "Selected" else "Select", selected = draft.deviceId == pc.id, icon = ConsoleIcons.Pc) }
                    TextSetting("Apollo device ID", draft.deviceId, { draft = draft.copy(deviceId = it.trim()) }, hint = "Select Apollo above; paste an ID only if needed",
                        icon = ConsoleIcons.Wrench)
                }
                "PcApp" -> {
                    TextSetting("PC app port", draft.pcAppPort.toString(), { value -> model.action { draft = draft.copy(pcAppPort = value.trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: error("Enter a port from 1 to 65535")) } },
                        Modifier.focusRequester(first), hint = "PocketHub PC listens on 47880 unless you changed it", icon = ConsoleIcons.Signal)
                    val paired = pairedPc
                    if (paired != null) {
                        SettingsAction(paired, "Paired. Status, the running game and Sleep go through PocketHub PC.", { model.testPcApp(draft) }, value = "Paired", selected = true, icon = ConsoleIcons.Pc)
                        SettingsAction("Forget this PC", "Unpair here and on the PC", { model.forgetPcApp(draft) }, enabled = !pairing, icon = ConsoleIcons.Trash)
                        ToggleSetting("Start games on the PC first", "PocketHub PC starts the game at the stream's size, then the stream opens on it. Needs Apollo's web login: click Add login in PocketHub PC.",
                            draft.pcStartFirst, icon = ConsoleIcons.Play) { on -> draft = draft.copy(pcStartFirst = on) }
                    } else {
                        TextSetting("Pairing code", pairCode, { pairCode = it.trim() }, hint = "On the PC, click Pair a handheld in PocketHub PC and type the 6 digits it shows", icon = ConsoleIcons.Key)
                        SettingsAction(if (pairing) "Pairing…" else "Pair", "Pair this handheld with PocketHub PC", { model.pairPcApp(draft, pairCode); pairCode = "" },
                            enabled = !pairing && pairCode.isNotBlank(), icon = ConsoleIcons.Check)
                    }
                    SettingsAction(if (pairing) "Checking…" else "Test connection", "Check that PocketHub PC answers at home and remote", { model.testPcApp(draft) }, enabled = !pairing, icon = ConsoleIcons.Refresh)
                    val home = draft.activeProfile(com.pockethub.launcher.data.PlayLocation.HOME).pcAppUrl()
                    val remote = draft.activeProfile(com.pockethub.launcher.data.PlayLocation.REMOTE).pcAppUrl()
                    SettingsNote("Home: ${home.ifBlank { "set the Home PC address first" }} · Remote: ${remote.ifBlank { "set the Remote PC address first" }}. " +
                        "Wake still goes through UpSnap; without pairing, PocketHub asks Apollo and UpSnap as before.", Modifier.padding(top = 8.dp))
                }
                "Playnite" -> {
                    SettingsAction(if (game == null) "Import Playnite launcher" else "Replace Playnite launcher", game?.title ?: "Choose your real Apollo .art export", onImport, Modifier.focusRequester(first),
                        icon = ConsoleIcons.Download)
                    if (game != null) SettingsAction("Remove imported launcher", "You will need to import it again before playing", model::removeGame, icon = ConsoleIcons.Trash)
                    SettingsNote("One launcher opens your Playnite library. PocketHub also uses this file to find your PC. Your PC games come straight from Apollo's app list.",
                        Modifier.padding(top = 8.dp))
                }
                "Updates" -> {
                    TextSetting("Home server URL", draft.updateUrl, { draft = draft.copy(updateUrl = it.trim()) }, Modifier.focusRequester(first), hint = "Example: http://100.96.25.125:8092",
                        icon = ConsoleIcons.Server)
                    TextSetting("Home server read token", updateToken, { updateToken = it.trim() }, secret = true, icon = ConsoleIcons.Key)
                    SettingsNote("The read token printed by the home service's install script. App updates come from GitHub and need nothing here.", Modifier.padding(top = 8.dp))
                }
                else -> {
                    ToggleSetting("Demo mode", "Simulates the PC flow without waking or streaming.", draft.demo, Modifier.focusRequester(first), icon = ConsoleIcons.Play) { draft = draft.copy(demo = it) }
                    val scenarios = DemoScenario.entries
                    fun scenario(by: Int) { draft = draft.copy(scenario = scenarios[Math.floorMod(draft.scenario.ordinal + by, scenarios.size)]) }
                    SettingsAction("Demo scenario", "Which wake outcome demo mode plays.", { scenario(1) }, onAdjust = ::scenario,
                        value = when (draft.scenario) { DemoScenario.ALREADY_READY -> "Already awake"; DemoScenario.WAKING -> "Waking → ready"; DemoScenario.TIMEOUT -> "Timeout" },
                        icon = ConsoleIcons.Layers)
                    TextSetting("Wake timeout (seconds)", draft.timeoutSeconds.toString(), { value -> model.action { draft = draft.copy(timeoutSeconds = value.toIntOrNull() ?: error("Enter a whole number")) } },
                        icon = ConsoleIcons.Timer)
                    TextSetting("Poll interval (seconds)", draft.pollSeconds.toString(), { value -> model.action { draft = draft.copy(pollSeconds = value.toIntOrNull() ?: error("Enter a whole number")) } },
                        icon = ConsoleIcons.Refresh)
                    TextSetting("Request timeout (seconds)", draft.requestSeconds.toString(), { value -> model.action { draft = draft.copy(requestSeconds = value.toIntOrNull() ?: error("Enter a whole number")) } },
                        icon = ConsoleIcons.Signal)
                }
            }
        }
        SettingsInfoPanel(pane, title, summary, Modifier.weight(0.4f).fillMaxHeight(), icon = icon)
        }
        HintBar(left = listOf(ButtonHint("Start", "Save changes", save)), right = listOf(ButtonHint("A", "Select"), ButtonHint("B", "Back", back)))
    }
    }
    if (discardDialog) ConsoleAlertDialog(onDismissRequest = { discardDialog = false }, title = { Text("Save changes?") }, text = { Text("Your setup changes haven't been saved.") },
        confirmButton = { DialogButton(onClick = { discardDialog = false; save() }) { Text("Save") } },
        dismissButton = { DialogButton(onClick = { discardDialog = false; onBack() }) { Text("Discard") } })
}
