package de.bison.kochbuch.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.bison.kochbuch.AppState
import de.bison.kochbuch.SyncStatus
import de.bison.kochbuch.data.Recipe
import de.bison.kochbuch.data.SyncMode

/** true in der PC-App bei breitem Fenster: Seitenleiste mit Text, dichtere Seiten, Rollbalken. Tablets bleiben beim Touch-Layout. */
val LocalPc = staticCompositionLocalOf { false }

/** Sichtbare Rollbalken gibt es nur am Desktop; die Umsetzung kommt über [de.bison.kochbuch.Platform.scrollbars]. */
interface Scrollbars {
    @Composable fun Vertical(state: ScrollState, modifier: Modifier)
    @Composable fun Vertical(state: LazyGridState, modifier: Modifier)
}

@Composable
fun BoxScope.PageScrollbar(state: ScrollState) {
    LocalApp.current.platform.scrollbars?.Vertical(state, Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(2.dp))
}

@Composable
fun BoxScope.PageScrollbar(state: LazyGridState) {
    LocalApp.current.platform.scrollbars?.Vertical(state, Modifier.align(Alignment.CenterEnd).fillMaxHeight().padding(2.dp))
}

/** Filter-Chips: am PC umbrechend (seitlich wischen geht mit der Maus schlecht), sonst eine rollbare Zeile. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChipBar(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    if (LocalPc.current) FlowRow(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), itemVerticalAlignment = Alignment.CenterVertically) { content() }
    else Row(modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) { content() }
}

// ===================================================================== Tastenkürzel

val SHORTCUTS = listOf(
    "Strg + 1 … 5" to "Bereich wechseln",
    "Strg + F" to "Suchen",
    "Strg + N" to "Neues Rezept",
    "Strg + S" to "Rezept speichern",
    "Strg + R oder F5" to "Synchronisieren",
    "Esc" to "Zurück",
)

/** Tastenkürzel der PC-App. Rückgabe: true, wenn die Taste verarbeitet wurde. */
fun handleShortcut(e: KeyEvent, app: AppState, nav: Nav): Boolean {
    if (e.type != KeyEventType.KeyDown) return false
    if (e.key == Key.Escape) return nav.back()
    if (e.key == Key.F5) { app.sync(); return true }
    // AltGr meldet sich als Strg+Alt – das sind normale Zeichen
    if (!e.isCtrlPressed || e.isAltPressed) return false
    /** Beim Bearbeiten mit ungespeicherten Änderungen erst nachfragen statt sie zu verlieren. */
    fun leave(go: () -> Unit) { if (nav.backOverride != null) nav.back() else go() }
    when (e.key) {
        Key.One, Key.NumPad1 -> leave { nav.select(Tab.REZEPTE) }
        Key.Two, Key.NumPad2 -> leave { nav.select(Tab.PLAN) }
        Key.Three, Key.NumPad3 -> leave { nav.select(Tab.EINKAUF) }
        Key.Four, Key.NumPad4 -> leave { nav.select(Tab.VORRAT) }
        Key.Five, Key.NumPad5 -> leave { nav.select(Tab.EINSTELLUNGEN) }
        Key.N -> leave { nav.select(Tab.REZEPTE); nav.push(Screen.RecipeEdit(Recipe(), true)) }
        Key.F -> leave {
            // Seiten ohne eigenes Suchfeld → Rezeptsuche
            if (nav.top != null || nav.tab == Tab.PLAN || nav.tab == Tab.EINSTELLUNGEN) nav.select(Tab.REZEPTE)
            nav.searchRequested = true
        }
        Key.S -> nav.saveAction?.invoke() ?: return false
        Key.R -> app.sync()
        else -> return false
    }
    return true
}

/** Setzt den Cursor ins Suchfeld, sobald Strg+F gedrückt wurde. */
@Composable
fun rememberSearchFocus(): androidx.compose.ui.focus.FocusRequester {
    val nav = LocalNav.current
    val focus = remember { androidx.compose.ui.focus.FocusRequester() }
    LaunchedEffect(nav.searchRequested) {
        if (nav.searchRequested) { withFrameNanos {}; runCatching { focus.requestFocus() }; nav.searchRequested = false }
    }
    return focus
}

// ===================================================================== Seitenleiste

/** Breite Navigation am PC: Beschriftung neben dem Symbol, Einstellungen und Sync unten. */
@Composable
fun KochbuchSidebar(nav: Nav) {
    val app = LocalApp.current
    val cs = MaterialTheme.colorScheme
    Column(Modifier.width(232.dp).fillMaxHeight().background(cs.surfaceContainerLow).padding(horizontal = 12.dp, vertical = 16.dp)) {
        Row(Modifier.padding(start = 8.dp, bottom = 20.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(36.dp).background(cs.primary, MaterialTheme.shapes.small), contentAlignment = Alignment.Center) {
                Icon(Icons.Filled.SoupKitchen, null, Modifier.size(22.dp), tint = cs.onPrimary)
            }
            Spacer(Modifier.width(12.dp))
            Text("Kochbuch", style = MaterialTheme.typography.titleLarge)
        }
        Button(
            onClick = { nav.select(Tab.REZEPTE); nav.push(Screen.RecipeEdit(Recipe(), true)) },
            modifier = Modifier.fillMaxWidth().height(44.dp).pointerHoverIcon(PointerIcon.Hand), shape = MaterialTheme.shapes.small,
        ) { Icon(Icons.Filled.Add, null, Modifier.size(20.dp)); Spacer(Modifier.width(8.dp)); Text("Neues Rezept") }
        Spacer(Modifier.height(20.dp))
        Tab.entries.filter { it != Tab.EINSTELLUNGEN }.forEach { t ->
            SidebarItem(t, nav, if (t == Tab.EINKAUF) app.data.liveShopping.count { !it.done } else 0)
        }
        Spacer(Modifier.weight(1f))
        SidebarItem(Tab.EINSTELLUNGEN, nav, 0)
        SidebarSync(nav)
    }
}

@Composable
private fun SidebarRow(onClick: () -> Unit, active: Boolean, content: @Composable RowScope.() -> Unit) {
    val cs = MaterialTheme.colorScheme
    val (src, hovered) = rememberHover()
    Row(
        Modifier.fillMaxWidth().padding(vertical = 2.dp).height(42.dp).clip(MaterialTheme.shapes.small)
            .background(if (active) cs.secondaryContainer else if (hovered.value) cs.onSurface.copy(alpha = 0.06f) else Color.Transparent)
            .hoverable(src).clickable(role = Role.Tab, onClick = onClick).semantics { selected = active }
            .pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, content = content,
    )
}

@Composable
private fun SidebarItem(t: Tab, nav: Nav, count: Int) {
    val cs = MaterialTheme.colorScheme
    val on = nav.tab == t
    SidebarRow({ nav.select(t) }, on) {
        Icon(if (on) t.iconOn else t.icon, null, Modifier.size(22.dp), tint = if (on) cs.onSecondaryContainer else cs.onSurfaceVariant)
        Spacer(Modifier.width(14.dp))
        Text(t.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge, maxLines = 1,
            fontWeight = if (on) FontWeight.SemiBold else null, color = if (on) cs.onSecondaryContainer else cs.onSurface)
        if (count > 0) Text("$count", style = MaterialTheme.typography.labelLarge, color = if (on) cs.onSecondaryContainer else cs.onSurfaceVariant)
    }
}

@Composable
private fun SidebarSync(nav: Nav) {
    val app = LocalApp.current
    val cs = MaterialTheme.colorScheme
    val st = app.syncStatus
    val off = app.settings.syncMode == SyncMode.AUS
    SidebarRow({ if (off) nav.select(Tab.EINSTELLUNGEN) else app.sync() }, false) {
        val color = if (st is SyncStatus.Error && !off) cs.error else cs.onSurfaceVariant
        if (st == SyncStatus.Running) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        else Icon(
            when { off -> Icons.Outlined.CloudOff; st is SyncStatus.Error -> Icons.Filled.SyncProblem; st is SyncStatus.Ok -> Icons.Outlined.CloudDone; else -> Icons.Outlined.Sync },
            null, Modifier.size(22.dp), tint = color,
        )
        Spacer(Modifier.width(14.dp))
        Text(
            when { off -> "Sync einrichten"; st == SyncStatus.Running -> "Synchronisiere …"; st is SyncStatus.Error -> "Sync-Fehler"; st is SyncStatus.Ok -> "Synchron"; else -> "Synchronisieren" },
            style = MaterialTheme.typography.bodyMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}
