package de.bison.kochbuch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

/** Ein Arbeitsschritt im Kochmodus; [section] ist die Zwischenüberschrift („— Soße“), falls vorhanden. */
data class CookStep(val section: String?, val number: Int, val text: String)

fun cookSteps(steps: String): List<CookStep> {
    var section: String? = null
    var n = 0
    return buildList {
        stepList(steps).forEach { s ->
            if (s.startsWith("—")) { section = s.trim('—', ' ', ':'); n = 0 }
            else { n++; add(CookStep(section, n, s)) }
        }
    }
}

private fun isIngredientHeader(line: String) = line.trim().let { it.startsWith("—") || (it.endsWith(":") && it.length < 40) }

/**
 * Kochmodus: Seite 1 = Zutaten bereitlegen (abhakbar), danach ein Schritt pro Seite in großer Schrift.
 * Wischen, Knöpfe unten oder Pfeiltasten/Leertaste blättern; Esc beendet. Das Display bleibt an.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CookingScreen(id: String) {
    val app = LocalApp.current
    val nav = LocalNav.current
    val r = app.data.recipe(id)
    if (r == null) {
        LaunchedEffect(Unit) { nav.pop() }
        return
    }
    val steps = remember(r.steps) { cookSteps(r.steps) }
    val pageCount = steps.size + 1
    val pager = rememberPagerState { pageCount }
    val scope = rememberCoroutineScope()
    val checked = remember(r.id) { mutableStateListOf<Int>() }
    var showIngredients by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }

    DisposableEffect(Unit) {
        app.platform.keepScreenOn(true)
        onDispose { app.platform.keepScreenOn(false) }
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }

    val page = pager.currentPage
    val last = page == pageCount - 1
    fun go(to: Int) = scope.launch { pager.animateScrollToPage(to.coerceIn(0, pageCount - 1)) }
    var cooked by remember { mutableStateOf<List<de.bison.kochbuch.plan.CookUse>>(emptyList()) }
    fun next() {
        if (!last) { go(page + 1); return }
        val uses = de.bison.kochbuch.plan.cookUses(r, app.data.livePantry)
        if (uses.isEmpty()) { nav.pop(); app.toast("Guten Appetit!") } else cooked = uses
    }

    Scaffold(
        modifier = Modifier.fillMaxSize().focusRequester(focus).focusable().onPreviewKeyEvent { e ->
            if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
            when (e.key) {
                Key.DirectionRight, Key.Spacebar, Key.PageDown -> { next(); true }
                Key.DirectionLeft, Key.PageUp -> { go(page - 1); true }
                Key.Escape -> { nav.pop(); true }
                else -> false
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                navigationIcon = { IconButton({ nav.pop() }) { Icon(Icons.Outlined.Close, "Kochmodus beenden") } },
                title = {
                    Column {
                        Text(r.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            if (page == 0) "Zutaten bereitlegen" else "Schritt $page von ${steps.size}",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                actions = {
                    if (page > 0 && r.ingredients.isNotEmpty()) IconButton({ showIngredients = true }) {
                        Icon(Icons.Outlined.Checklist, "Zutaten anzeigen")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
            )
        },
        bottomBar = {
            Column(
                Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).navigationBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                LinearProgressIndicator(
                    progress = { (page + 1f) / pageCount }, Modifier.fillMaxWidth(),
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest, drawStopIndicator = {},
                )
                Row(
                    Modifier.fillMaxWidth().widthIn(max = 760.dp).padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    OutlinedButton({ go(page - 1) }, Modifier.weight(1f).heightIn(min = 56.dp), enabled = page > 0) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, null); Spacer(Modifier.width(8.dp)); Text("Zurück")
                    }
                    Button(::next, Modifier.weight(1f).heightIn(min = 56.dp)) {
                        Text(if (last) "Fertig" else "Weiter"); Spacer(Modifier.width(8.dp))
                        Icon(if (last) Icons.Filled.Check else Icons.AutoMirrored.Filled.ArrowForward, null)
                    }
                }
            }
        },
    ) { pad ->
        HorizontalPager(pager, Modifier.padding(pad).fillMaxSize(), beyondViewportPageCount = 1) { p ->
            // Auf großen Bildschirmen nicht über die ganze Breite (gut lesbare Zeilenlänge)
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
                Column(
                    Modifier.widthIn(max = 760.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp, vertical = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    if (p == 0) {
                        Text("Zutaten bereitlegen", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.semantics { heading() })
                        if (r.servings.isNotBlank()) Text("für ${r.servings}", style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                        if (r.ingredients.isEmpty()) Text("Keine Zutaten eingetragen – einfach weiterblättern.",
                            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        IngredientChecklist(r.ingredients, checked, large = true)
                        ConversionsCard(r)
                    } else StepPage(steps[p - 1])
                }
            }
        }
    }

    if (cooked.isNotEmpty()) CookedDialog(cooked, "Überspringen", { cooked = emptyList(); nav.pop(); app.toast("Guten Appetit!") }) {
        cooked = emptyList(); nav.pop()
    }

    if (showIngredients) ModalBottomSheet(onDismissRequest = { showIngredients = false }) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Text("Zutaten", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 8.dp))
            IngredientChecklist(r.ingredients, checked, large = false)
        }
    }
}

@Composable
private fun StepPage(step: CookStep) {
    if (step.section != null) Text(
        step.section.uppercase(), style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
    )
    Box(
        Modifier.size(64.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        Text("${step.number}", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onPrimaryContainer)
    }
    val style = MaterialTheme.typography.headlineSmall
    Text(step.text, style = style.copy(lineHeight = style.fontSize * 1.45f))
}

/** Abhakliste der Zutaten; der Haken-Zustand gilt für die ganze Kochsitzung. */
@Composable
private fun IngredientChecklist(lines: List<String>, checked: MutableList<Int>, large: Boolean) {
    lines.forEachIndexed { i, line ->
        if (isIngredientHeader(line)) {
            Text(line.trim('—', ' ', ':'), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() })
        } else {
            val on = i in checked
            Row(
                Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.small)
                    .toggleable(on, role = Role.Checkbox) { if (it) checked.add(i) else checked.remove(i) }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(on, onCheckedChange = null, modifier = Modifier.padding(end = 16.dp))
                Text(
                    line, style = if (large) MaterialTheme.typography.titleLarge else MaterialTheme.typography.bodyLarge,
                    color = if (on) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                    textDecoration = if (on) TextDecoration.LineThrough else null,
                )
            }
        }
    }
}
