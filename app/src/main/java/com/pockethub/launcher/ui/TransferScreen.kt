@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.pockethub.launcher.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.pockethub.core.TransferCode
import com.pockethub.launcher.GbaViewModel
import com.pockethub.launcher.HubViewModel
import com.pockethub.launcher.data.Bytes
import androidx.lifecycle.viewmodel.compose.viewModel

/**
 * Settings > Advanced > Move to a new handheld. The old handheld shows a code and waits; the new one finds it on the
 * network (or takes its address), takes the code and copies everything, then restarts as a 1:1 copy. Afterwards this
 * page lists what Android won't let an app carry over, each one row away from being allowed again.
 */
@Composable
internal fun TransferScreen(model: HubViewModel, onBack: () -> Unit, startPresses: Int) {
    val state by model.transfer.state.collectAsStateWithLifecycle()
    val system by model.system.collectAsStateWithLifecycle()
    val gba: GbaViewModel = viewModel()
    val context = LocalContext.current
    var address by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf<(() -> Unit)?>(null) }
    var grantsTick by remember { mutableIntStateOf(0) }
    val first = remember { FocusRequester() }
    val inputMode = LocalInputModeManager.current
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri -> uri?.let(model.transfer::saveFile) }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { picked -> confirm = { model.transfer.receiveFile(picked, code) } }
    }
    val romFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let(gba::chooseFolder); grantsTick++ }
    val apkFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri -> uri?.let(model::chooseApkFolder); grantsTick++ }
    LaunchedEffect(Unit) { inputMode.requestInputMode(InputMode.Keyboard); withFrameNanos { }; runCatching { first.requestFocus() } }
    DisposableEffect(Unit) {
        model.transfer.startDiscovery()
        onDispose { model.transfer.stopDiscovery(); model.transfer.stopSending() }
    }
    // The screen stays on while the copy runs, so the handheld doesn't sleep half way.
    val view = LocalView.current
    DisposableEffect(state.sending, state.receiving) {
        view.keepScreenOn = state.sending || state.receiving
        onDispose { view.keepScreenOn = false }
    }
    OnResumed(Unit) { model.refreshSystem(); grantsTick++ }
    BackHandler(enabled = !state.receiving) { onBack() }
    val startBaseline = remember { startPresses }
    LaunchedEffect(startPresses) { if (startPresses != startBaseline && !state.receiving) onBack() }
    // A found handheld fills in its address once, so A on Copy everything is all that's left after the code.
    LaunchedEffect(state.peers) { if (address.isBlank()) state.peers.firstOrNull()?.let { address = it.address } }
    val percent = state.progress?.let { (it * 100).toInt().coerceIn(0, 100) }
    val codeReady = TransferCode.valid(code)
    val pane = remember { SettingsPane() }
    CompositionLocalProvider(LocalSettingsPane provides pane) {
    Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            PageTitle(ConsoleIcons.Handheld, "Move to a new handheld", detail = "Settings · Advanced")
            Spacer(Modifier.weight(1f)); ConsoleClock(); BatteryIndicator()
        }
        Row(Modifier.weight(1f).fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Column(Modifier.weight(0.6f).fillMaxHeight().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            state.done?.let { done ->
                SettingsHeading("Finish setting up")
                SettingsNote("Everything from ${done.from} is here. Android doesn't let an app carry these over, so allow each one once.")
                val grants = remember(grantsTick, system) { Grants.read(context, model) }
                GrantRow("Default home app", "PocketHub opens when you press Home", grants.home, Modifier.focusRequester(first)) { model.action { model.external.homeSettings() } }
                GrantRow("PocketHub controls", "Quick panel combo over any app, recent apps key, Sleep and the lock screen", system.permissions.controls) { model.action { model.systemControls.allowControls() } }
                GrantRow("Notification access", "Notifications, app badges and the lock screen", system.permissions.notifications) { model.action { model.systemControls.allowNotifications() } }
                GrantRow("Usage access", "Recent apps opened outside PocketHub", system.permissions.usage) { model.action { model.systemControls.allowUsage() } }
                GrantRow("Change system settings", "Brightness, auto brightness and screen timeout", system.permissions.writeSettings) { model.action { model.systemControls.allowWriteSettings() } }
                GrantRow("Install updates", "Lets PocketHub install its own updates and your APK files", grants.installs) {
                    model.action { context.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
                grants.romFolder?.let { granted -> GrantRow("ROM folder", "Choose the same ROM folder again so PocketHub can read it", granted) { model.action { romFolder.launch(null) } } }
                grants.apkFolder?.let { granted -> GrantRow("APK folder", "Choose your APK folder again, usually Download", granted) { model.action { apkFolder.launch(null) } } }
                SettingsNote("Not part of PocketHub, so not copied: your other apps and their data (RetroArch, Tailscale), ROM files outside PocketHub, Bluetooth pairings and Android's own settings. Pinned apps that aren't installed here show up once you install them.")
                SettingsAction("Done", "Hide this checklist", model.transfer::dismissDone, icon = ConsoleIcons.Check)
            }
            SettingsHeading("On the old handheld")
            if (!state.sending) {
                SettingsAction("Send everything", "Shows a code, then waits for the new handheld to copy this PocketHub: settings, addresses, sign-ins, pairing, themes, artwork, libraries and history.",
                    model.transfer::startSending, if (state.done == null) Modifier.focusRequester(first) else Modifier, enabled = !state.receiving, icon = ConsoleIcons.Signal)
            } else {
                CodeCard(state.code, state.addresses, state.port, state.bytes)
                SettingsAction("Save as a file instead", "For when the two handhelds can't reach each other. Copy the file over, then open it on the new one with the same code.",
                    { model.action { saveFile.launch("pockethub-transfer.phx") } }, icon = ConsoleIcons.Download)
                SettingsAction("Stop sending", "Stop waiting for the new handheld", model.transfer::stopSending, icon = ConsoleIcons.Close)
            }
            SettingsHeading("On the new handheld")
            state.peers.forEach { peer ->
                SettingsAction(peer.name, "Found on this network at ${peer.address}", { address = peer.address }, value = if (address == peer.address) "Selected" else "Select",
                    selected = address == peer.address, enabled = !state.receiving, icon = ConsoleIcons.Handheld)
            }
            TextSetting("Old handheld's address", address, { address = it.trim() },
                hint = if (state.peers.isEmpty()) "The address the old handheld shows. Over Tailscale, use its 100.x address." else "Found automatically; change it only if needed",
                icon = ConsoleIcons.Route)
            TextSetting("Code", code, { code = TransferCode.normalize(it) }, hint = "The 8 characters the old handheld shows", icon = ConsoleIcons.Key)
            SettingsAction(if (state.receiving) "Copying… ${percent ?: 0}%" else "Copy everything", "Replaces everything here with the old handheld's PocketHub, then restarts.",
                { confirm = { model.transfer.receive(address, code) } }, enabled = !state.receiving && !state.sending && codeReady && address.isNotBlank(),
                level = if (state.receiving) percent else null, icon = ConsoleIcons.Download)
            SettingsAction("Copy from a file", if (codeReady) "Open a transfer file saved on the old handheld" else "Type the code first, then open the file",
                { model.action { openFile.launch(arrayOf("*/*")) } }, enabled = !state.receiving && !state.sending && codeReady, icon = ConsoleIcons.Folder)
            state.status?.let { SettingsNote(if (state.sending && percent != null && percent < 100) "$it ${percent}%" else it, Modifier.padding(top = 6.dp), warning = state.failed) }
        }
        SettingsInfoPanel(pane, "Move to a new handheld", "Copies this PocketHub to another handheld, 1:1: everything you set up, signed in to and paired. Sign-ins travel encrypted with the code and are locked to the new handheld's own key.",
            Modifier.weight(0.4f).fillMaxHeight(), icon = ConsoleIcons.Handheld)
        }
        HintBar(left = emptyList(), right = listOf(ButtonHint("A", "Select"), ButtonHint("B", "Back", onBack)))
    }
    }
    confirm?.let { run ->
        ConsoleAlertDialog(onDismissRequest = { confirm = null }, title = { Text("Replace everything here?") },
            text = { Text("This handheld's PocketHub settings, sign-ins and libraries are replaced with the old handheld's. PocketHub restarts when the copy is checked.") },
            confirmButton = { DialogButton(onClick = { confirm = null; run() }) { Text("Copy") } },
            dismissButton = { DialogButton(onClick = { confirm = null }) { Text("Cancel") } })
    }
}

/** The code and addresses, big enough to read across a desk. */
@Composable
private fun CodeCard(code: String, addresses: List<String>, port: Int, bytes: Long) {
    val p = Console.palette
    Column(Modifier.fillMaxWidth().clip(Console.shapes.small).background(p.surface.copy(alpha = 0.7f)).border(1.dp, p.accent.copy(alpha = 0.5f), Console.shapes.small)
        .padding(horizontal = 18.dp, vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text("Code", style = Console.type.caption, color = p.muted)
        Text(TransferCode.display(code), style = Console.type.display.copy(fontSize = 40.sp), color = p.accent)
        val shown = addresses.map { if (port == com.pockethub.launcher.platform.DeviceTransferLink.PORT) it else "$it:$port" }
        Text(if (shown.isEmpty()) "Looking for this handheld's address…" else "Address: ${shown.joinToString("  ·  ")}", style = Console.type.body, color = p.foreground)
        if (bytes > 0) Text("${Bytes.format(bytes)} to copy", style = Console.type.caption, color = p.muted)
    }
}

/** A permission or folder the copy couldn't bring; A opens Android's page for it. */
@Composable
private fun GrantRow(label: String, detail: String, granted: Boolean, modifier: Modifier = Modifier, allow: () -> Unit) {
    SettingsAction(label, "$detail. ${if (granted) "Allowed." else "A opens Android's page to allow it."}", allow, modifier,
        value = if (granted) "Allowed" else "Allow", icon = if (granted) ConsoleIcons.Check else ConsoleIcons.Shield)
}

private data class Grants(val home: Boolean, val installs: Boolean, val romFolder: Boolean?, val apkFolder: Boolean?) {
    companion object {
        fun read(context: android.content.Context, model: HubViewModel): Grants {
            val home = runCatching {
                context.packageManager.resolveActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME), android.content.pm.PackageManager.MATCH_DEFAULT_ONLY)
                    ?.activityInfo?.packageName == context.packageName
            }.getOrDefault(false)
            val (rom, apk) = model.transfer.folderGrants()
            return Grants(home, context.packageManager.canRequestPackageInstalls(), rom, apk)
        }
    }
}
