@file:OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
package com.pockethub.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.pockethub.launcher.GbaViewModel
import com.pockethub.launcher.platform.ConsoleLibrary
import com.pockethub.launcher.platform.libraryEntries
import kotlinx.coroutines.delay

@Composable
internal fun EmulationLibraryPane(modifier: Modifier = Modifier, onSettings: () -> Unit = {}, model: GbaViewModel = viewModel()) {
    val state by model.state.collectAsStateWithLifecycle()
    val server by model.server.collectAsStateWithLifecycle()
    val preferLocal by model.localView.collectAsStateWithLifecycle()
    val local = preferLocal || !server.online
    var console by rememberSaveable { mutableStateOf("") }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var browsing by rememberSaveable { mutableStateOf(false) }
    val entries = remember(server.entries, local) { libraryEntries(server, local) }
    val recent = remember(state.recent) { state.recent.map { it.documentId } }
    val grouped = remember(entries) { entries.groupBy { it.platformSlug } }
    val consoles = remember(server.platforms, grouped, local) { ((if (!local) server.platforms.map { it.slug } else emptyList()) + grouped.keys).distinct() }
    val names = remember(server.platforms) { server.platforms.associate { it.slug to it.name } }
    val games = remember(entries, console, recent) { when (console) {
        "recent" -> entries.filter { it.local?.documentId in recent }.sortedBy { recent.indexOf(it.local?.documentId) }
        else -> grouped[console].orEmpty()
    } }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, model) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            model.enterLibrary()
            try { while (true) { delay(20_000); model.checkConnection() } }
            finally { model.stopConnectionChecks() }
        }
    }
    DisposableEffect(model, lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) model.artworkMemory.clear()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer); model.stopConnectionChecks(); model.artworkMemory.clear() }
    }
    LaunchedEffect(consoles, entries, console) {
        if (console !in consoles && !(console == "recent" && entries.any { it.local?.documentId in recent })) {
            console = consoles.firstOrNull().orEmpty(); selected = null; browsing = false
        }
    }
    LaunchedEffect(games, selected) { if (selected == null || games.none { it.key == selected }) selected = games.firstOrNull()?.key }
    BackHandler(enabled = browsing) { browsing = false }
    Column(modifier.testTag("emulation-browser"), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(7.dp).background(if (server.online) Lime else Muted, CircleShape))
            Text(if (server.online) "Connected" else "Offline", color = Muted, fontSize = 11.sp)
            Spacer(Modifier.weight(1f))
            HubButton("Server", { model.localView(false); browsing = false }, enabled = server.online, selected = !local)
            HubButton("Local", { model.localView(true); browsing = false }, selected = local)
            HubButton("Refresh", { model.refreshLibrary() }, enabled = !state.busy)
        }
        if (state.error != null) Text(state.error!!, color = Coral, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.testTag("gba-error"))
        if (consoles.isNotEmpty()) LazyRow(Modifier.fillMaxWidth().height(64.dp).testTag("console-rail"), horizontalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(3.dp)) {
            if (entries.any { it.local?.documentId in recent }) item(key = "recent") {
                ConsoleChip("recent", "Recently played", entries.count { it.local?.documentId in recent }, console == "recent", !browsing && console == "recent",
                    { console = "recent"; browsing = false }, { console = "recent"; browsing = true })
            }
            items(consoles, key = { it }) { slug ->
                ConsoleChip(slug, names[slug] ?: entries.firstOrNull { it.platformSlug == slug }?.remote?.platformName ?: ConsoleLibrary.name(slug),
                    grouped[slug].orEmpty().size, console == slug, !browsing && console == slug,
                    { console = slug; browsing = false }, { console = slug; browsing = true })
            }
        }
        if (games.isEmpty()) Column(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (state.busy) "Loading library" else if (local) "No local games" else "No games in this console", fontSize = 22.sp)
            TileFocus(consoles.isEmpty(), {}, Modifier.testTag("emulation-settings")) { base, _ -> HubButton("Emulation settings", onSettings, base) }
        } else ServerGameLibrary(model, games, selected, browsing, { selected = it; browsing = true }, onSettings, Modifier.weight(1f).fillMaxWidth())
    }
}

@Composable
private fun ConsoleChip(slug: String, name: String, count: Int, active: Boolean, restore: Boolean, focus: () -> Unit, open: () -> Unit) {
    TileFocus(restore, focus, Modifier.widthIn(min = 132.dp, max = 220.dp).fillMaxHeight().testTag("console:$slug")) { base, focused ->
        Row(base.clip(RoundedCornerShape(16.dp)).background(if (active) Lime.copy(alpha = 0.12f) else Panel.copy(alpha = 0.65f))
            .border(if (focused) 2.dp else 1.dp, if (focused || active) Lime else Muted.copy(alpha = 0.15f), RoundedCornerShape(16.dp))
            .combinedClickable(onClick = open).padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(if (slug == "recent") "RECENT" else slug.uppercase(), color = if (active) Lime else Cream, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                Text(name, color = Muted, fontSize = 10.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(count.toString(), color = Muted, fontSize = 12.sp)
        }
    }
}
