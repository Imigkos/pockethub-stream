@file:OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
package com.pockethub.launcher.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pockethub.launcher.data.Screenshot
import com.pockethub.launcher.platform.InstalledApp

@Composable
internal fun AppActionsDialog(app: InstalledApp, pinnedPosition: Int?, pinnedCount: Int, open: () -> Unit,
    togglePin: () -> Unit, move: (Int) -> Unit, arrange: () -> Unit, appInfo: () -> Unit, hide: () -> Unit, dismiss: () -> Unit,
    rename: () -> Unit = {}, artwork: () -> Unit = {}, uninstall: () -> Unit = {}) {
    val first = remember { FocusRequester() }
    ConsoleAlertDialog(onDismissRequest = dismiss, focusConfirm = false, initialFocus = first, title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            AppIcon(app, 42.dp)
            Text(app.label, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SettingsAction("Open app", "Launch this Android app", open, Modifier.focusRequester(first), icon = ConsoleIcons.Play)
            SettingsAction(if (pinnedPosition == null) "Pin" else "Unpin", "Keeps it on the Pinned shelf in Browse apps", togglePin, icon = ConsoleIcons.Pin)
            if (pinnedPosition != null) SettingsAction("Pinned position", "Left / right to move; A opens arrangement", arrange,
                value = "${pinnedPosition + 1} of $pinnedCount", onAdjust = move, icon = ConsoleIcons.Reorder)
            SettingsAction("Android app settings", "Storage, permissions and app details", appInfo, icon = ConsoleIcons.Info)
            SettingsAction("Hide from PocketHub", "Keeps pins and history. Restore in Appearance settings.", hide, icon = ConsoleIcons.Hidden)
            SettingsAction("Rename", if (app.label != app.systemLabel) "Shown as \u201c${app.label}\u201d. Android calls it \u201c${app.systemLabel}\u201d." else "Give it a shorter or clearer name in PocketHub",
                rename, value = if (app.label != app.systemLabel) "Custom" else null, icon = ConsoleIcons.Pencil)
            SettingsAction("Artwork", "Use a screenshot or any picture as its tile", artwork, value = if (app.customArt) "Custom" else "App icon", icon = ConsoleIcons.Picture)
            SettingsAction("Uninstall", if (app.removable) "Removes the app and its data. Android asks you to confirm." else "Built into Android: it can only be hidden",
                uninstall, enabled = app.removable, icon = ConsoleIcons.Trash)
        }
    }, confirmButton = { DialogButton(onClick = dismiss) { Text("Close") } })
}

/** Rename: the name PocketHub shows for the app. Clearing it, or Use Android's name, goes back to the app's own. */
@Composable
internal fun RenameAppDialog(app: InstalledApp, save: (String) -> Unit, dismiss: () -> Unit) {
    var draft by remember { mutableStateOf(TextFieldValue(app.label, TextRange(app.label.length))) }
    val focus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    fun apply() { keyboard?.hide(); save(draft.text); dismiss() }
    ConsoleAlertDialog(onDismissRequest = dismiss, focusConfirm = false, initialFocus = focus, title = { Text("Rename ${app.systemLabel}") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(draft, { draft = it.copy(text = it.text.take(AppNamesLimit)) }, Modifier.fillMaxWidth().focusRequester(focus).testTag("rename-app-input"),
                singleLine = true, shape = Console.shapes.small, textStyle = Console.type.body, label = { Text("Name in PocketHub") },
                supportingText = { Text("Up to $AppNamesLimit characters. Search still finds “${app.systemLabel}”.", style = Console.type.caption) },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done), keyboardActions = KeyboardActions(onDone = { apply() }))
            if (app.label != app.systemLabel) SettingsAction("Use Android's name", "Shows “${app.systemLabel}” again",
                { keyboard?.hide(); save(""); dismiss() }, icon = ConsoleIcons.Refresh)
        }
    }, confirmButton = { DialogButton(onClick = { apply() }) { Text("Save") } },
        dismissButton = { DialogButton(onClick = dismiss) { Text("Cancel") } })
}

private const val AppNamesLimit = 40

/**
 * Artwork: any picture on the handheld (screenshots first, newest first) becomes the app's tile, cropped square.
 * Browse files opens Android's file picker for pictures elsewhere, such as a cloud folder.
 */
@Composable
internal fun AppArtworkDialog(app: InstalledApp, granted: Boolean, pictures: List<Screenshot>?, thumbnail: PictureLoader, allow: () -> Unit,
    browse: () -> Unit, choose: (Screenshot) -> Unit, reset: () -> Unit, dismiss: () -> Unit) {
    val p = Console.palette
    val first = remember { FocusRequester() }
    val ready = !granted || !pictures.isNullOrEmpty() || app.customArt
    ConsoleAlertDialog(onDismissRequest = dismiss, focusConfirm = !ready, initialFocus = first.takeIf { ready }, title = {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            AppIcon(app, 42.dp)
            Text("Artwork for ${app.label}", maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (app.customArt) SettingsAction("Use the app's icon", "Removes the custom artwork", { reset(); dismiss() },
                Modifier.focusRequester(first), icon = ConsoleIcons.Refresh)
            when {
                !granted -> {
                    Text("PocketHub needs access to your pictures to show them here. Android asks once.", style = Console.type.body, color = p.muted)
                    HubButton("Allow access", allow, if (app.customArt) Modifier else Modifier.focusRequester(first), icon = ConsoleIcons.Check, primary = true)
                }
                pictures == null -> Text("Loading pictures…", style = Console.type.caption, color = p.muted)
                pictures.isEmpty() -> Text("No pictures on the handheld yet. Take a screenshot, or use Browse files.", style = Console.type.caption, color = p.muted)
                else -> LazyVerticalGrid(GridCells.Adaptive(112.dp), Modifier.fillMaxWidth().heightIn(max = 300.dp).testTag("artwork-pictures"),
                    horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), contentPadding = PaddingValues(6.dp)) {
                    itemsIndexed(pictures, key = { _, picture -> picture.id }) { index, picture ->
                        PictureChoice(picture, thumbnail, if (index == 0 && !app.customArt) Modifier.focusRequester(first) else Modifier) { choose(picture); dismiss() }
                    }
                }
            }
        }
    }, confirmButton = { DialogButton(onClick = { browse(); dismiss() }) { Text("Browse files") } },
        dismissButton = { DialogButton(onClick = dismiss) { Text("Cancel") } })
}

@Composable
private fun PictureChoice(picture: Screenshot, thumbnail: PictureLoader, modifier: Modifier, choose: () -> Unit) {
    val p = Console.palette
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    FocusSound(focused)
    val shape = Console.shapes.small
    Box(modifier.fillMaxWidth().aspectRatio(1f).cursor(focused, shape, lift = false, gap = 2.dp).clip(shape).background(p.background.copy(alpha = 0.5f))
        .clickable(interactionSource = interaction, indication = null, role = Role.Button, onClick = choose)
        .semantics { contentDescription = picture.name }, contentAlignment = Alignment.Center) {
        val image = rememberPicture(picture.id, thumbnail, 256)
        if (image != null) FadeInImage(image, null, Modifier.fillMaxSize()) else ConsoleIcon(ConsoleIcons.Picture, p.muted, 20.dp)
    }
}
