package com.pockethub.launcher.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pockethub.launcher.data.ConsoleTheme

/** What the focused settings row tells the description pane. */
internal data class SettingsInfo(val label: String, val detail: String, val value: String?, val adjustable: Boolean)

/**
 * Shared state of one settings screen: the focused row's description, and the last row focused in
 * each section so L1 / R1, B from a sub-page or a closed dialog put the cursor back where it was.
 * Rows find it through [LocalSettingsPane]; when it is present they draw compact, one line each,
 * and their longer description moves to the pane.
 */
@Stable
internal class SettingsPane {
    var info by mutableStateOf<SettingsInfo?>(null)
        private set
    private var scope = ""
    private val requesters = mutableMapOf<String, FocusRequester>()
    private val last = mutableMapOf<String, String>()

    fun enter(section: String) { if (section != scope) { scope = section; info = null } }
    fun requester(label: String): FocusRequester = requesters.getOrPut(label) { FocusRequester() }
    fun focused(next: SettingsInfo) { info = next; last[scope] = next.label }

    /** Focuses the row last used in [section]; false when there is none on screen. */
    fun restore(section: String): Boolean {
        val target = last[section]?.let(requesters::get) ?: return false
        return runCatching { target.requestFocus() }.isSuccess
    }
}

internal val LocalSettingsPane = staticCompositionLocalOf<SettingsPane?> { null }

/**
 * Section tabs between L1 and R1 glyphs, like a console's settings bar. Tabs are touch targets only:
 * the controller changes section with the shoulder buttons, so D-pad focus never lands up here.
 */
@Composable
internal fun <T> SectionTabs(sections: List<T>, current: T, title: (T) -> String, choose: (T) -> Unit, modifier: Modifier = Modifier) {
    val p = Console.palette
    val index = sections.indexOf(current)
    val list = rememberLazyListState()
    val reduced = Console.reducedMotion
    LaunchedEffect(index) {
        val visible = list.layoutInfo.visibleItemsInfo
        val item = visible.firstOrNull { it.index == index }
        val end = list.layoutInfo.viewportEndOffset
        if (item == null || item.offset < 0 || item.offset + item.size > end) {
            val target = (index - 1).coerceAtLeast(0)
            if (reduced) list.scrollToItem(target) else list.animateScrollToItem(target)
        }
    }
    Row(modifier.panel(Console.shapes.medium, p.surface.copy(alpha = 0.55f), p.hairline).padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ButtonGlyph("L1", Modifier.clip(Console.shapes.xs).focusProperties { canFocus = false }
            .clickable(role = Role.Button) { choose(sections[Math.floorMod(index - 1, sections.size)]) })
        LazyRow(Modifier.weight(1f), state = list, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            itemsIndexed(sections) { _, section ->
                ConsoleControl(title(section), { choose(section) }, Modifier.focusProperties { canFocus = false },
                    selected = section == current, tab = true)
            }
        }
        ButtonGlyph("R1", Modifier.clip(Console.shapes.xs).focusProperties { canFocus = false }
            .clickable(role = Role.Button) { choose(sections[(index + 1) % sections.size]) })
    }
}

/**
 * The right-hand pane: name, current value and full description of the focused row, or the section's
 * summary before anything is focused. Kept out of the semantics tree as text so a row's label stays
 * unique; screen readers get one description instead.
 */
@Composable
internal fun SettingsInfoPanel(pane: SettingsPane, sectionTitle: String, sectionSummary: String, modifier: Modifier = Modifier,
    icon: ImageVector? = null) {
    val p = Console.palette
    val info = pane.info
    val title = info?.label ?: sectionTitle
    val body = info?.detail?.takeIf { it.isNotBlank() } ?: if (info == null) sectionSummary else ""
    Column(modifier.panel(Console.shapes.large, p.surface.copy(alpha = 0.62f), p.hairline)
        .clearAndSetSemantics { testTag = "settings-pane"; contentDescription = listOf(title, info?.value.orEmpty(), body).filter { it.isNotBlank() }.joinToString(". ") }
        .padding(horizontal = 22.dp, vertical = 20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon != null) ConsoleIcon(icon, p.secondary, 16.dp)
            Text(sectionTitle, style = Console.type.micro, color = p.secondary, maxLines = 1)
        }
        Text(title, style = Console.type.heading, color = p.foreground, maxLines = 2, overflow = TextOverflow.Ellipsis)
        info?.value?.let {
            Text(it, style = Console.type.label, color = if (p.light) p.foreground else p.accent, maxLines = 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.clip(Console.shapes.xs).background(p.accent.copy(alpha = 0.12f)).padding(horizontal = 8.dp, vertical = 3.dp))
        }
        if (body.isNotBlank()) Text(body, style = Console.type.body, color = p.muted, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
        if (info?.adjustable == true) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ButtonGlyph("◀▶", strong = true)
            Text("Change right here, no menu to open", style = Console.type.caption, color = p.muted)
        }
    }
}

/** A group heading inside a settings list: a short name and a hairline that runs to the edge. */
@Composable
internal fun SettingsHeading(text: String, modifier: Modifier = Modifier) {
    val p = Console.palette
    Row(modifier.fillMaxWidth().padding(start = 4.dp, end = 4.dp, top = 14.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(text, style = Console.type.label.copy(fontSize = 13.sp), color = p.secondary, maxLines = 1)
        Box(Modifier.weight(1f).height(1.dp).background(p.hairline))
    }
}

/**
 * Every theme as a small card drawn in its own colours, corners and typeface, with a slice of its backdrop and
 * a focused tile in its accent. For touch: the controller steps themes with left / right on the Theme row.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ThemeSwatches(current: ConsoleTheme, choose: (ConsoleTheme) -> Unit, modifier: Modifier = Modifier) {
    FlowRow(modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        ConsoleTheme.entries.forEach { theme -> ThemeSwatch(theme, theme == current) { choose(theme) } }
    }
}

@Composable
private fun ThemeSwatch(theme: ConsoleTheme, chosen: Boolean, choose: () -> Unit) {
    val look = remember(theme) { look(theme) }
    val p = look.palette
    val shapes = remember(look.corners) { consoleShapes(look.corners) }
    val type = remember(look.voice) { consoleType(look.voice) }
    val shape = shapes.small
    val frame = if (chosen) Console.palette.accent else p.foreground.copy(alpha = if (p.light) 0.22f else 0.14f)
    Column(Modifier.width(88.dp).clip(shape).background(p.background).border(if (chosen) 2.dp else 1.dp, frame, shape)
        .focusProperties { canFocus = false }.clickable(role = Role.Button, onClick = choose).semantics { selected = chosen }) {
        Box(Modifier.fillMaxWidth().height(28.dp)) {
            Canvas(Modifier.matchParentSize()) { drawBackdrop(p) }
            Row(Modifier.align(Alignment.CenterStart).padding(horizontal = 7.dp), horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(18.dp, 13.dp).clip(shapes.xs).background(p.surface).border(1.5.dp, p.accent, shapes.xs))
                Box(Modifier.size(11.dp, 13.dp).clip(shapes.xs).background(p.secondary))
            }
        }
        Text(theme.title, style = type.caption.copy(fontSize = 11.sp, lineHeight = 14.sp), color = p.foreground, maxLines = 1,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp))
    }
}

/** The button map, drawn with the same glyphs as the legend so it reads like a console manual. */
@Composable
internal fun ButtonMap(rows: List<Pair<String, String>>, heading: String = "Buttons") {
    val p = Console.palette
    SettingsHeading(heading)
    Column(Modifier.fillMaxWidth().panel(Console.shapes.medium, p.surface.copy(alpha = 0.45f), p.hairline).padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)) {
        rows.forEach { (button, action) ->
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.width(64.dp)) { ButtonGlyph(button) }
                Text(action, style = Console.type.body.copy(fontSize = 13.sp), color = p.muted)
            }
        }
    }
}

/** A quiet paragraph under settings rows: how something works, or what went wrong and how to fix it. */
@Composable
internal fun SettingsNote(text: String, modifier: Modifier = Modifier, warning: Boolean = false) {
    val p = Console.palette
    Row(modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        if (warning) ConsoleIcon(ConsoleIcons.Warning, p.warning, 16.dp, Modifier.padding(top = 1.dp))
        Text(text, style = Console.type.caption, color = if (warning) p.foreground else p.muted)
    }
}
