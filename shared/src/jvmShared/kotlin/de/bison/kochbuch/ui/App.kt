package de.bison.kochbuch.ui

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import de.bison.kochbuch.AppState
import de.bison.kochbuch.BuildInfo
import de.bison.kochbuch.SyncStatus
import de.bison.kochbuch.data.Recipe
import de.bison.kochbuch.data.SyncMode

enum class Tab(val label: String, val icon: ImageVector, val iconOn: ImageVector) {
    REZEPTE("Rezepte", Icons.AutoMirrored.Outlined.MenuBook, Icons.AutoMirrored.Filled.MenuBook),
    PLAN("Wochenplan", Icons.Outlined.CalendarMonth, Icons.Filled.CalendarMonth),
    EINKAUF("Einkauf", Icons.Outlined.ShoppingCart, Icons.Filled.ShoppingCart),
    VORRAT("Vorrat", Icons.Outlined.Kitchen, Icons.Filled.Kitchen),
    EINSTELLUNGEN("Einstellungen", Icons.Outlined.Settings, Icons.Filled.Settings),
}

sealed interface Screen {
    data class RecipeDetail(val id: String) : Screen
    data class RecipeEdit(val recipe: Recipe, val isNew: Boolean) : Screen
    data class Cooking(val id: String) : Screen
}

/** Einfache Navigation: aktiver Tab + Stapel von Unterseiten. */
class Nav {
    var tab by mutableStateOf(Tab.REZEPTE)
    val stack = mutableStateListOf<Screen>()
    val top: Screen? get() = stack.lastOrNull()
    fun push(s: Screen) { stack.add(s) }
    fun replace(s: Screen) { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex); stack.add(s) }
    fun pop() { if (stack.isNotEmpty()) stack.removeAt(stack.lastIndex) }
    fun select(t: Tab) { tab = t; stack.clear() }
    /** Wird statt „zurück“ aufgerufen, z. B. um ungespeicherte Änderungen abzufragen. */
    var backOverride: (() -> Unit)? = null
    /** Strg+S: wird vom Rezept-Editor gesetzt. */
    var saveAction: (() -> Unit)? = null
    /** Strg+F: das Suchfeld der aktuellen Seite holt sich den Cursor. */
    var searchRequested by mutableStateOf(false)
    /** true, wenn etwas zum Zurückgehen da war. */
    fun back(): Boolean = when {
        backOverride != null -> { backOverride!!.invoke(); true }
        stack.isNotEmpty() -> { pop(); true }
        tab != Tab.REZEPTE -> { tab = Tab.REZEPTE; true }
        else -> false
    }
}

val LocalApp = staticCompositionLocalOf<AppState> { error("kein AppState") }
val LocalNav = staticCompositionLocalOf<Nav> { error("keine Navigation") }
val LocalWide = staticCompositionLocalOf { false }
/** true, wenn links die Navigationsleiste (mit „Neues Rezept“-Knopf) zu sehen ist. */
val LocalRail = staticCompositionLocalOf { false }

/** Material-3-Fenstergrößen: ab „medium“ Navigationsleiste links, ab „expanded“ breites Inhaltslayout. */
private val MEDIUM = 600.dp
private val WIDE = 840.dp
/** PC-App: ab hier Seitenleiste mit Beschriftung und PC-Layout. */
private val PC = 1000.dp

@Composable
fun App(state: AppState, nav: Nav) {
    val s = state.settings
    KochbuchTheme(
        state.platform.uiFont, s.themeMode,
        dynamic = if (s.dynamicColor && state.platform.supportsDynamicColor) state.platform::dynamicColorScheme else null,
        onDarkChanged = state.platform::applySystemBars,
    ) {
        val snackbar = remember { SnackbarHostState() }
        LaunchedEffect(state.message) {
            val m = state.message ?: return@LaunchedEffect
            val action = state.messageAction
            val res = snackbar.showSnackbar(m, actionLabel = action?.first, withDismissAction = true,
                duration = if (action != null) SnackbarDuration.Long else SnackbarDuration.Short)
            if (res == SnackbarResult.ActionPerformed) action?.second?.invoke()
            state.message = null; state.messageAction = null
        }
        LaunchedEffect(Unit) {
            if (state.settings.autoSync) state.sync(quiet = true)
            state.checkForUpdate(manual = false)
        }

        UpdateDialog(state)
        BoxWithConstraints(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            val wide = maxWidth >= WIDE
            val rail = maxWidth >= MEDIUM
            val pc = maxWidth >= PC && !state.platform.isAndroid
            val cooking = nav.top is Screen.Cooking
            CompositionLocalProvider(LocalApp provides state, LocalNav provides nav, LocalWide provides wide, LocalPc provides pc, LocalRail provides (rail && !cooking)) {
                if (rail) {
                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbar) }, containerColor = MaterialTheme.colorScheme.background,
                        contentWindowInsets = WindowInsets(0),
                    ) { pad ->
                        Row(Modifier.padding(pad).fillMaxSize()) {
                            // Im Kochmodus zählt nur das Rezept – keine Navigation
                            if (!cooking) { if (pc) KochbuchSidebar(nav) else KochbuchRail(nav) }
                            Box(Modifier.weight(1f).fillMaxHeight()) { Content(nav) }
                        }
                    }
                } else {
                    Scaffold(
                        snackbarHost = { SnackbarHost(snackbar) },
                        containerColor = MaterialTheme.colorScheme.background,
                        bottomBar = {
                            if (nav.top == null) NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                                Tab.entries.forEach { t ->
                                    NavigationBarItem(
                                        selected = nav.tab == t, onClick = { nav.select(t) },
                                        icon = {
                                            val open = if (t == Tab.EINKAUF) state.data.liveShopping.count { !it.done } else 0
                                            BadgedBox(badge = { if (open > 0) Badge { Text("$open") } }) {
                                                Icon(if (nav.tab == t) t.iconOn else t.icon, null)
                                            }
                                        },
                                        label = {
                                            // Bei großer Systemschrift lieber verkleinern als abschneiden
                                            Text(when (t) { Tab.EINSTELLUNGEN -> "Mehr"; Tab.PLAN -> "Plan"; else -> t.label }, maxLines = 1,
                                                softWrap = false, autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = MaterialTheme.typography.labelMedium.fontSize))
                                        },
                                    )
                                }
                            }
                        },
                        contentWindowInsets = WindowInsets.safeDrawing,
                    ) { pad ->
                        Box(Modifier.padding(bottom = pad.calculateBottomPadding())) {
                            Content(nav)
                            // Hinter der durchsichtigen Statusleiste durchscrollender Text bleibt so lesbar.
                            // Unterseiten (Rezept mit Foto) zeichnen bewusst bis ganz nach oben.
                            if (nav.top == null) Box(
                                Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars)
                                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.92f))
                            )
                        }
                    }
                }
            }
        }
    }
}

/** Navigationsleiste links (Material 3 „Navigation Rail“) für PC, Tablet und Handy quer. */
@Composable
private fun KochbuchRail(nav: Nav) {
    val app = LocalApp.current
    NavigationRail(
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        header = {
            Box(
                Modifier.padding(top = 16.dp, bottom = 8.dp).size(40.dp)
                    .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Filled.SoupKitchen, "Kochbuch", tint = MaterialTheme.colorScheme.onPrimary) }
            FloatingActionButton(
                onClick = { nav.select(Tab.REZEPTE); nav.push(Screen.RecipeEdit(Recipe(), true)) },
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                elevation = FloatingActionButtonDefaults.bottomAppBarFabElevation(),
            ) { Icon(Icons.Filled.Add, "Neues Rezept") }
        },
    ) {
        Spacer(Modifier.height(12.dp))
        Tab.entries.forEach { t ->
            NavigationRailItem(
                selected = nav.tab == t, onClick = { nav.select(t) },
                modifier = Modifier.pointerHoverIcon(PointerIcon.Hand),
                icon = {
                    val open = if (t == Tab.EINKAUF) app.data.liveShopping.count { !it.done } else 0
                    BadgedBox(badge = { if (open > 0) Badge { Text("$open") } }) {
                        Icon(if (nav.tab == t) t.iconOn else t.icon, null)
                    }
                },
                label = {
                    Text(when (t) { Tab.PLAN -> "Plan"; Tab.EINSTELLUNGEN -> "Mehr"; else -> t.label }, maxLines = 1, softWrap = false,
                        autoSize = TextAutoSize.StepBased(minFontSize = 9.sp, maxFontSize = MaterialTheme.typography.labelMedium.fontSize))
                },
            )
        }
        Spacer(Modifier.weight(1f))
        SyncRailButton()
        Spacer(Modifier.height(16.dp))
    }
}

/** Sync-Status unten in der Leiste: Symbol + kurzer Text, antippen synchronisiert (oder öffnet die Einrichtung). */
@Composable
private fun SyncRailButton() {
    val app = LocalApp.current
    val nav = LocalNav.current
    val st = app.syncStatus
    val (icon, short, long) = when {
        app.settings.syncMode == SyncMode.AUS -> Triple(Icons.Outlined.CloudOff, "Sync aus", "Synchronisation einrichten")
        st == SyncStatus.Running -> Triple(Icons.Outlined.Sync, "Sync …", "Synchronisiere gerade")
        st is SyncStatus.Error -> Triple(Icons.Filled.SyncProblem, "Fehler", "Sync-Fehler: ${st.message}. Erneut versuchen")
        st is SyncStatus.Ok -> Triple(Icons.Outlined.CloudDone, "Synchron", "Synchron. Jetzt erneut synchronisieren")
        else -> Triple(Icons.Outlined.Sync, "Sync", "Jetzt synchronisieren")
    }
    val color = if (st is SyncStatus.Error) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
    Column(
        Modifier.widthIn(min = 64.dp).heightIn(min = 56.dp).clip(MaterialTheme.shapes.medium)
            .clickable(role = Role.Button, onClickLabel = long) {
                if (app.settings.syncMode == SyncMode.AUS) nav.select(Tab.EINSTELLUNGEN) else app.sync()
            }
            .semantics(mergeDescendants = true) { contentDescription = long }
            .pointerHoverIcon(PointerIcon.Hand).padding(vertical = 6.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center,
    ) {
        if (st == SyncStatus.Running) CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp)
        else Icon(icon, null, tint = color)
        Spacer(Modifier.height(4.dp))
        Text(short, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
    }
}

/** „Neue Version verfügbar“ – mit Neuerungen und Fortschritt beim Herunterladen. */
@Composable
private fun UpdateDialog(state: AppState) {
    val info = state.update ?: return
    val progress = state.updateProgress
    AlertDialog(
        onDismissRequest = { if (progress == null) state.update = null },
        icon = { Icon(Icons.Outlined.SystemUpdate, null) },
        title = { Text("Neue Version ${info.version}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Installiert ist ${BuildInfo.VERSION}.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (info.notes.isNotBlank()) Text(info.notes)
                if (progress != null) {
                    LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth())
                    Text("Wird heruntergeladen … ${(progress * 100).toInt()} %", style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton({ state.installUpdate() }, enabled = progress == null) { Text("Jetzt aktualisieren") }
        },
        dismissButton = {
            TextButton({ state.update = null }, enabled = progress == null) { Text("Später") }
        },
    )
}

@Composable
private fun Content(nav: Nav) {
    AnimatedContent(
        targetState = nav.top to nav.tab, label = "screen",
        transitionSpec = { fadeIn() togetherWith fadeOut() },
    ) { (top, tab) ->
        when (top) {
            is Screen.RecipeDetail -> RecipeDetailScreen(top.id)
            is Screen.RecipeEdit -> RecipeEditScreen(top.recipe, top.isNew)
            is Screen.Cooking -> CookingScreen(top.id)
            null -> when (tab) {
                Tab.REZEPTE -> RecipeListScreen()
                Tab.PLAN -> PlanScreen()
                Tab.EINKAUF -> ShoppingScreen()
                Tab.VORRAT -> PantryScreen()
                Tab.EINSTELLUNGEN -> SettingsScreen()
            }
        }
    }
}
