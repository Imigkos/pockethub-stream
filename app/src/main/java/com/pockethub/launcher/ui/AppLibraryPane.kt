package com.pockethub.launcher.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pockethub.launcher.platform.AppShelf
import com.pockethub.launcher.platform.InstalledApp
import com.pockethub.launcher.platform.shelfApps

@Composable
internal fun AppLibraryPane(apps: List<InstalledApp>, pins: Set<String>, pinOrder: List<String>, recent: List<String>, selected: String?,
    select: (String?) -> Unit, open: (String) -> Unit, pin: (String) -> Unit, clearRecent: () -> Unit, actions: (String) -> Unit, modifier: Modifier = Modifier) {
    var shelf by rememberSaveable { mutableStateOf(AppShelf.ALL) }
    val visible = remember(apps, pins, pinOrder, recent, shelf) { shelfApps(apps, pins, recent, shelf, pinOrder) }
    fun choose(next: AppShelf) { shelf = next; select(shelfApps(apps, pins, recent, next, pinOrder).firstOrNull()?.component) }
    LaunchedEffect(visible, selected) { if (visible.none { it.component == selected }) select(visible.firstOrNull()?.component) }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AppShelf.entries.forEach { entry -> HubButton(entry.title, { choose(entry) }, selected = shelf == entry) }
            Spacer(Modifier.weight(1f))
            Text("${visible.size} apps", color = Muted, fontSize = 11.sp)
            if (shelf == AppShelf.RECENT) HubButton("Clear recent", clearRecent)
        }
        if (visible.isEmpty()) Column(Modifier.fillMaxWidth().weight(1f), horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)) {
            Text(when (shelf) { AppShelf.PINNED -> "Nothing pinned yet"; AppShelf.RECENT -> "Your next launch starts here"; AppShelf.ALL -> "No launcher apps found" }, fontSize = 23.sp)
            Text(when (shelf) { AppShelf.PINNED -> "Press X to pin, or hold an app for its actions."; AppShelf.RECENT -> "Apps opened through PocketHub appear here, most recent first."; AppShelf.ALL -> "Installed Android launcher apps appear here." }, color = Muted, fontSize = 13.sp)
            if (shelf != AppShelf.ALL) HubButton("Show all apps", { choose(AppShelf.ALL) })
        } else LazyVerticalGrid(columns = GridCells.Adaptive(126.dp), horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(14.dp),
            contentPadding = PaddingValues(6.dp), modifier = Modifier.weight(1f).fillMaxWidth()) {
            items(visible, key = { it.component }) { app -> AppTile(app, app.component in pins, selected == app.component, { select(app.component) }, { open(app.component) }, { pin(app.component) }, actions = { actions(app.component) }) }
        }
    }
}
