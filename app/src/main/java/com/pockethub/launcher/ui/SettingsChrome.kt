package com.pockethub.launcher.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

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

/** One controller button as the console draws it: a disc for face buttons, a pill for the rest. */
@Composable
internal fun ButtonGlyph(text: String, modifier: Modifier = Modifier, strong: Boolean = false) {
    val face = text.length == 1
    Box(modifier.heightIn(min = 22.dp).widthIn(min = 22.dp)
        .clip(if (face) CircleShape else RoundedCornerShape(7.dp))
        .background(if (strong) Lime.copy(alpha = 0.18f) else Cream.copy(alpha = 0.1f))
        .border(1.dp, if (strong) Lime.copy(alpha = 0.7f) else Muted.copy(alpha = 0.4f), if (face) CircleShape else RoundedCornerShape(7.dp))
        .padding(horizontal = if (face) 0.dp else 7.dp), contentAlignment = Alignment.Center) {
        Text(text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = if (strong) Lime else Cream, maxLines = 1)
    }
}

internal data class ButtonHint(val button: String, val action: String, val onClick: (() -> Unit)? = null)

/** The console's bottom legend. Hints with an action are also touch buttons; none take controller focus. */
@Composable
internal fun HintBar(left: List<ButtonHint>, right: List<ButtonHint>, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(top = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        left.forEach { HintItem(it) }
        Spacer(Modifier.weight(1f))
        right.forEach { HintItem(it) }
    }
}

@Composable
private fun HintItem(hint: ButtonHint) {
    val touch = hint.onClick?.let { action ->
        Modifier.clip(RoundedCornerShape(10.dp)).focusProperties { canFocus = false }.clickable(role = Role.Button, onClick = action)
    } ?: Modifier
    Row(touch.heightIn(min = 36.dp).padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ButtonGlyph(hint.button)
        Text(hint.action, fontSize = 12.sp, color = Muted, maxLines = 1)
    }
}

/**
 * Section tabs between L1 and R1 glyphs, like a console's settings bar. Tabs are touch targets only:
 * the controller changes section with the shoulder buttons, so D-pad focus never lands up here.
 */
@Composable
internal fun <T> SectionTabs(sections: List<T>, current: T, title: (T) -> String, choose: (T) -> Unit, modifier: Modifier = Modifier) {
    val index = sections.indexOf(current)
    val list = rememberLazyListState()
    val reduced = LocalReducedMotion.current
    LaunchedEffect(index) {
        val visible = list.layoutInfo.visibleItemsInfo
        val item = visible.firstOrNull { it.index == index }
        val end = list.layoutInfo.viewportEndOffset
        if (item == null || item.offset < 0 || item.offset + item.size > end) {
            val target = (index - 1).coerceAtLeast(0)
            if (reduced) list.scrollToItem(target) else list.animateScrollToItem(target)
        }
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        ButtonGlyph("L1", Modifier.clip(RoundedCornerShape(7.dp)).focusProperties { canFocus = false }
            .clickable(role = Role.Button) { choose(sections[Math.floorMod(index - 1, sections.size)]) })
        LazyRow(Modifier.weight(1f), state = list, horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            itemsIndexed(sections) { _, section ->
                ConsoleControl(title(section), { choose(section) }, Modifier.focusProperties { canFocus = false },
                    selected = section == current, tab = true)
            }
        }
        ButtonGlyph("R1", Modifier.clip(RoundedCornerShape(7.dp)).focusProperties { canFocus = false }
            .clickable(role = Role.Button) { choose(sections[(index + 1) % sections.size]) })
    }
}

/**
 * The right-hand pane: name, current value and full description of the focused row, or the section's
 * summary before anything is focused. Kept out of the semantics tree as text so a row's label stays
 * unique; screen readers get one description instead.
 */
@Composable
internal fun SettingsInfoPanel(pane: SettingsPane, sectionTitle: String, sectionSummary: String, modifier: Modifier = Modifier) {
    val info = pane.info
    val title = info?.label ?: sectionTitle
    val body = info?.detail?.takeIf { it.isNotBlank() } ?: if (info == null) sectionSummary else ""
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(Panel.copy(alpha = 0.55f))
        .border(1.dp, Muted.copy(alpha = 0.14f), RoundedCornerShape(20.dp))
        .clearAndSetSemantics { testTag = "settings-pane"; contentDescription = listOf(title, info?.value.orEmpty(), body).filter { it.isNotBlank() }.joinToString(". ") }
        .padding(horizontal = 20.dp, vertical = 18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (info == null) "SECTION" else sectionTitle.uppercase(), color = Second, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        Text(title, fontSize = 19.sp, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        info?.value?.let { Text(it, color = Lime, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 3, overflow = TextOverflow.Ellipsis) }
        if (body.isNotBlank()) Text(body, color = Muted, fontSize = 13.sp, lineHeight = 18.sp, overflow = TextOverflow.Ellipsis)
        Spacer(Modifier.weight(1f))
        if (info?.adjustable == true) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ButtonGlyph("◀", strong = true); ButtonGlyph("▶", strong = true)
            Text("Change right here, no menu to open", color = Muted, fontSize = 12.sp)
        }
    }
}
