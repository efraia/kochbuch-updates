package de.bison.kochbuch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.bison.kochbuch.AppState
import de.bison.kochbuch.data.PlanEntry
import de.bison.kochbuch.data.Recipe
import de.bison.kochbuch.importer.fetchBytes
import de.bison.kochbuch.importer.importFromUrl
import de.bison.kochbuch.importer.splitRecipeText
import de.bison.kochbuch.plan.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

private val URL_RE = Regex("https?://\\S+|www\\.\\S+\\.\\S+")

/** Text ist (im Wesentlichen) ein Link? */
fun linkIn(text: String): String? = URL_RE.find(text.trim())?.value?.takeIf { text.trim().length - it.length < 40 }

/**
 * Rezept von einer Webseite holen, Foto laden und direkt speichern.
 * Ist alles da, öffnet sich das fertige Rezept, sonst der Editor zum Ergänzen.
 */
private fun sameLink(a: String, b: String): Boolean {
    fun n(u: String) = u.trim().lowercase().removePrefix("https://").removePrefix("http://").removePrefix("www.")
        .substringBefore('#').substringBefore("?utm").trimEnd('/')
    return a.isNotBlank() && b.isNotBlank() && n(a) == n(b)
}

suspend fun importAndSave(app: AppState, nav: Nav, url: String) {
    // Schon im Kochbuch? Dann das vorhandene Rezept öffnen statt es doppelt anzulegen.
    app.data.liveRecipes.firstOrNull { sameLink(it.sourceUrl, url) }?.let { existing ->
        nav.push(Screen.RecipeDetail(existing.id))
        app.toast("„${existing.title}“ ist schon in deinem Kochbuch")
        return
    }
    val imp = withContext(Dispatchers.IO) { importFromUrl(url) }
    app.data.liveRecipes.firstOrNull { sameLink(it.sourceUrl, imp.recipe.sourceUrl) }?.let { existing ->
        nav.push(Screen.RecipeDetail(existing.id))
        app.toast("„${existing.title}“ ist schon in deinem Kochbuch")
        return
    }
    val photos = withContext(Dispatchers.IO) {
        imp.imageUrls.mapNotNull { u -> runCatching { app.addPhoto(fetchBytes(u)) }.getOrNull() }
    }
    val r = imp.recipe.copy(photos = photos)
    app.saveRecipe(r)
    if (imp.complete) {
        nav.push(Screen.RecipeDetail(r.id))
        val steps = r.steps.split(Regex("\\n\\s*\\n")).count { it.isNotBlank() && !it.trim().startsWith("—") }
        app.toast("„${r.title}“ übernommen: ${r.ingredients.size} Zutaten, $steps Schritte")
    } else {
        nav.push(Screen.RecipeEdit(app.data.recipe(r.id) ?: r, false))
        app.toast(
            if (r.ingredients.isEmpty() && r.steps.isBlank()) "Auf der Seite wurden keine Rezeptdaten gefunden – bitte ergänzen"
            else "Teilweise übernommen – bitte prüfen und ergänzen"
        )
    }
}

// ===================================================================== Übersicht

@Composable
fun RecipeListScreen() {
    val app = LocalApp.current
    val nav = LocalNav.current
    val wide = LocalWide.current
    val pc = LocalPc.current
    val scope = rememberCoroutineScope()
    var query by rememberSaveable { mutableStateOf("") }
    var onlyFav by remember { mutableStateOf(false) }
    var tag by remember { mutableStateOf<String?>(null) }
    var showLink by remember { mutableStateOf<String?>(null) }
    var showPhoto by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf<String?>(null) }
    var importError by remember { mutableStateOf<String?>(null) }

    fun startImport(url: String) {
        if (importing != null) return
        importing = url; importError = null
        scope.launch {
            try { importAndSave(app, nav, url); query = "" }
            catch (e: Exception) { importError = "Konnte nicht geladen werden: ${e.message ?: e.javaClass.simpleName}" }
            finally { importing = null }
        }
    }

    // Link ins Suchfeld eingefügt → sofort importieren
    LaunchedEffect(query) { linkIn(query)?.let { startImport(it) } }
    // Von außen geteilte Links / Bilder (Android „Teilen mit…“)
    LaunchedEffect(app.pendingSharedUrl) { app.pendingSharedUrl?.let { app.pendingSharedUrl = null; startImport(it) } }
    LaunchedEffect(app.pendingSharedImages) { if (app.pendingSharedImages.isNotEmpty()) showPhoto = true }

    val all = app.data.liveRecipes
    val tags = remember(all) {
        all.flatMap { it.tags }.groupingBy { it.trim() }.eachCount().entries.sortedByDescending { it.value }.take(14).map { it.key }
    }
    val q = if (linkIn(query) != null) "" else query.trim().lowercase()
    val list = all.filter { r ->
        (!onlyFav || r.favorite) && (tag == null || r.tags.any { it.equals(tag, true) }) &&
            (q.isEmpty() || r.title.lowercase().contains(q) || r.tags.any { it.lowercase().contains(q) } ||
                r.ingredients.any { it.lowercase().contains(q) })
    }.sortedWith(compareByDescending<Recipe> { it.favorite }.thenByDescending { it.createdAt })

    BoxWithConstraints(Modifier.fillMaxSize().then(if (wide) Modifier else Modifier.windowInsetsPadding(WindowInsets.statusBars))) {
        val side = if (pc) sidePadding(maxWidth, max = MAX_PC, min = 28.dp) else if (wide) sidePadding(maxWidth, min = 32.dp) else 16.dp
        val grid = rememberLazyGridState()
        LazyVerticalGrid(
            GridCells.Adaptive(if (pc) 236.dp else if (wide) 270.dp else 160.dp), Modifier.fillMaxSize(), state = grid,
            contentPadding = PaddingValues(start = side, end = side, top = if (wide) 28.dp else 0.dp, bottom = if (pc) 40.dp else 120.dp),
            horizontalArrangement = Arrangement.spacedBy(if (pc) 20.dp else if (wide) 24.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(if (pc) 20.dp else if (wide) 24.dp else 12.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Hero(
                    query, { query = it; importError = null }, importing, importError,
                    onNew = { nav.push(Screen.RecipeEdit(Recipe(), true)) },
                    onLink = { showLink = "" }, onPhoto = { showPhoto = true },
                    onSubmit = { linkIn(query)?.let(::startImport) },
                )
            }
            if (all.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                ChipBar(Modifier.padding(top = if (pc) 0.dp else 4.dp)) {
                    FilterChip(onlyFav, { onlyFav = !onlyFav }, label = { Text("Favoriten") }, shape = CircleShape,
                        leadingIcon = { Icon(if (onlyFav) Icons.Filled.Star else Icons.Outlined.StarBorder, null, Modifier.size(18.dp)) })
                    tags.forEach { t -> FilterChip(tag == t, { tag = if (tag == t) null else t }, label = { Text(t) }, shape = CircleShape) }
                }
            }
            if (all.isNotEmpty() && (!pc || list.size != all.size)) item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    if (list.size == all.size) "Alle Rezepte · ${list.size}" else "${list.size} von ${all.size} Rezepten",
                    style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(top = 8.dp),
                )
            }
            when {
                all.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(
                        Icons.AutoMirrored.Filled.MenuBook, "Dein Kochbuch ist noch leer",
                        "Füge oben einfach einen Link zu einem Rezept ein (z. B. von Chefkoch) – Zutaten, Zubereitung und Foto werden automatisch übernommen.",
                        Modifier.padding(top = 24.dp),
                    )
                }
                list.isEmpty() -> item(span = { GridItemSpan(maxLineSpan) }) {
                    EmptyState(Icons.Filled.SearchOff, "Nichts gefunden", "Andere Suche oder Filter probieren.")
                }
                else -> items(list, key = { it.id }) { r -> RecipeCard(r, wide) { nav.push(Screen.RecipeDetail(r.id)) } }
            }
        }
        PageScrollbar(grid)
        if (!LocalRail.current) ExtendedFloatingActionButton(
            onClick = { nav.push(Screen.RecipeEdit(Recipe(), true)) },
            icon = { Icon(Icons.Filled.Add, null) }, text = { Text("Neu") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp),
        )
    }

    showLink?.let { initial -> LinkImportDialog(initial) { showLink = null } }
    if (showPhoto) PhotoImportDialog { showPhoto = false }
}

@Composable
private fun Hero(
    query: String, onQuery: (String) -> Unit, importing: String?, importError: String?,
    onNew: () -> Unit, onLink: () -> Unit, onPhoto: () -> Unit, onSubmit: () -> Unit,
) {
    val app = LocalApp.current
    val wide = LocalWide.current
    val pc = LocalPc.current
    val focus = rememberSearchFocus()
    val cs = MaterialTheme.colorScheme
    val d = app.data
    val monday = mondayOf(LocalDate.now())
    val planned = d.livePlan.count {
        runCatching { LocalDate.parse(it.date) }.getOrNull()?.let { x -> !x.isBefore(monday) && x.isBefore(monday.plusDays(7)) } == true
    }
    Box(
        Modifier.fillMaxWidth().padding(top = if (wide) 0.dp else 12.dp)
            .clip(if (wide && !pc) MaterialTheme.shapes.extraLarge else MaterialTheme.shapes.large)
            .background(Brush.linearGradient(listOf(cs.primaryContainer, cs.secondaryContainer, cs.tertiaryContainer)))
    ) {
        // Knöpfe „Aus Link“/„Aus Foto“: am PC oben rechts, sonst unter dem Suchfeld
        val buttons = @Composable {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onLink, Modifier.pointerHoverIcon(PointerIcon.Hand),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = cardColor, contentColor = cs.onSurface)) {
                    Icon(Icons.Outlined.Link, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Aus Link")
                }
                FilledTonalButton(onPhoto, Modifier.pointerHoverIcon(PointerIcon.Hand),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = cardColor, contentColor = cs.onSurface)) {
                    Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Aus Foto")
                }
            }
        }
        Column(Modifier.padding(if (pc) 28.dp else if (wide) 48.dp else 20.dp), verticalArrangement = Arrangement.spacedBy(if (wide) 14.dp else 10.dp)) {
            if (!pc) Text(
                if (wide) "GUTEN APPETIT" else "KOCHBUCH",
                style = MaterialTheme.typography.labelLarge, color = cs.onPrimaryContainer.copy(alpha = 0.7f),
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Was kochen wir heute?", Modifier.weight(1f),
                    style = if (pc) MaterialTheme.typography.headlineMedium else if (wide) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineMedium,
                    color = cs.onPrimaryContainer,
                )
                if (pc) buttons()
            }
            Text(
                "${d.liveRecipes.size} Rezepte · ${d.liveRecipes.count { it.favorite }} Favoriten · $planned diese Woche geplant",
                style = MaterialTheme.typography.bodyLarge, color = cs.onPrimaryContainer.copy(alpha = 0.8f),
            )
            OutlinedTextField(
                query, onQuery,
                Modifier.fillMaxWidth().widthIn(max = if (pc) 900.dp else 760.dp).padding(top = if (pc) 0.dp else 8.dp).focusRequester(focus),
                placeholder = { Text(if (wide) "Rezept suchen – oder Link einfügen, um es automatisch zu übernehmen" else "Suchen oder Link einfügen") },
                leadingIcon = { Icon(if (linkIn(query) != null) Icons.Outlined.Link else Icons.Filled.Search, null) },
                trailingIcon = {
                    when {
                        importing != null -> CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
                        query.isNotEmpty() -> IconButton({ onQuery("") }) { Icon(Icons.Filled.Clear, "Leeren") }
                    }
                },
                singleLine = true, shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = cardColor, unfocusedContainerColor = cardColor,
                    unfocusedBorderColor = cs.outlineVariant,
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { onSubmit() }),
            )
            if (importing != null) Text(
                "Rezept wird übernommen … Zutaten, Zubereitung und Foto werden ausgelesen.",
                style = MaterialTheme.typography.bodyMedium, color = cs.onPrimaryContainer,
            )
            if (importError != null) Text(importError, style = MaterialTheme.typography.bodyMedium, color = cs.error)
            if (!pc) buttons()
        }
    }
}

@Composable
private fun RecipeCard(r: Recipe, wide: Boolean, onClick: () -> Unit) {
    val app = LocalApp.current
    HoverCard(onClick, Modifier.fillMaxWidth()) { hovered ->
        Box(Modifier.fillMaxWidth().aspectRatio(if (LocalPc.current) 1.5f else 4f / 3f).clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))) {
            if (r.photos.isNotEmpty()) {
                val s = hoverScale(hovered)
                PhotoImage(r.photos.first(), Modifier.fillMaxSize(), maxSize = 700, imageModifier = Modifier.zoomOnHover(hovered, s))
            } else Box(
                Modifier.fillMaxSize().background(
                    Brush.linearGradient(listOf(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.primaryContainer))
                ),
                contentAlignment = Alignment.Center,
            ) { Icon(Icons.Outlined.RestaurantMenu, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onSecondaryContainer) }
            Surface(
                onClick = { app.toggleFavorite(r) }, shape = CircleShape,
                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.92f),
                modifier = Modifier.align(Alignment.TopEnd).padding(10.dp).size(36.dp).pointerHoverIcon(PointerIcon.Hand),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        if (r.favorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        if (r.favorite) "Favorit entfernen" else "Als Favorit markieren", Modifier.size(20.dp),
                        tint = if (r.favorite) StatusColors.warn else MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }
        Column(
            Modifier.padding(horizontal = if (wide) 18.dp else 12.dp, vertical = if (wide) 16.dp else 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (wide) Text(
                r.tags.take(2).joinToString(" · ").uppercase().ifBlank { " " }, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
            Text(
                r.title.ifBlank { "Ohne Titel" },
                style = if (wide) MaterialTheme.typography.titleMedium else MaterialTheme.typography.titleSmall,
                maxLines = 2, overflow = TextOverflow.Ellipsis, minLines = 2,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalAlignment = Alignment.CenterVertically) {
                r.timeMinutes?.let { MetaItem(Icons.Outlined.Timer, "$it min") }
                if (r.servings.isNotBlank() && wide) MetaItem(Icons.Outlined.Group, r.servings.take(12))
                if (r.ingredients.isNotEmpty()) MetaItem(Icons.Outlined.Egg, "${r.ingredients.size} Zutaten")
            }
        }
    }
}

@Composable
fun MetaItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector, text: String,
    color: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurfaceVariant,
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, Modifier.size(16.dp), tint = color)
        Spacer(Modifier.width(4.dp))
        Text(text, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
    }
}

// ===================================================================== Import-Dialoge

@Composable
private fun LinkImportDialog(initial: String, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf(initial) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    fun start() {
        if (busy) return
        val u = linkIn(url) ?: url.trim()
        busy = true; error = null
        scope.launch {
            try { importAndSave(app, nav, u); onDismiss() }
            catch (e: Exception) { error = "Konnte nicht geladen werden: ${e.message ?: e.javaClass.simpleName}" }
            finally { busy = false }
        }
    }
    // Eingefügter Link → sofort los
    LaunchedEffect(url) { if (linkIn(url) != null) start() }

    AlertDialog(
        onDismissRequest = { if (!busy) onDismiss() },
        icon = { Icon(Icons.Outlined.Link, null) },
        title = { Text("Rezept aus Link") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Link einfügen – Zutaten, Zubereitung und Foto werden automatisch übernommen. " +
                        "Klappt mit Chefkoch, Lecker, Kitchen Stories, Eatsmarter und den meisten Blogs.",
                    style = MaterialTheme.typography.bodyMedium,
                )
                OutlinedTextField(url, { url = it }, Modifier.fillMaxWidth(), label = { Text("Adresse (https://…)") },
                    singleLine = true, enabled = !busy, shape = MaterialTheme.shapes.medium,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go), keyboardActions = KeyboardActions(onGo = { start() }))
                if (busy) { LinearProgressIndicator(Modifier.fillMaxWidth()); Text("Rezept wird ausgelesen …", style = MaterialTheme.typography.bodySmall) }
                error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton(onClick = ::start, enabled = !busy && url.isNotBlank()) { Text("Übernehmen") } },
        dismissButton = { TextButton(onClick = onDismiss, enabled = !busy) { Text("Abbrechen") } },
    )
}

@Composable
private fun PhotoImportDialog(onDismiss: () -> Unit) {
    val app = LocalApp.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val p = app.platform
    var ocr by remember { mutableStateOf(p.canRecognizeText) }
    var busy by remember { mutableStateOf<String?>(null) }

    fun handle(images: List<ByteArray>) {
        if (images.isEmpty()) return
        scope.launch {
            busy = "Fotos werden gespeichert …"
            val ids = withContext(Dispatchers.IO) { images.mapNotNull { app.addPhoto(it) } }
            var recipe = Recipe(title = "", photos = ids)
            if (ocr && ids.isNotEmpty()) {
                busy = "Text wird erkannt …"
                val text = ids.mapNotNull { id ->
                    runCatching { p.recognizeText(app.store.photoFile(id).readBytes()) }.getOrNull()
                }.joinToString("\n\n").trim()
                if (text.isNotEmpty()) recipe = recipeFromOcr(text, recipe)
            }
            busy = null
            onDismiss()
            nav.push(Screen.RecipeEdit(recipe, true))
        }
    }

    LaunchedEffect(Unit) {
        if (app.pendingSharedImages.isNotEmpty()) {
            val imgs = app.pendingSharedImages; app.pendingSharedImages = emptyList(); handle(imgs)
        }
    }

    busy?.let { BusyDialog(it); return }
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Outlined.PhotoCamera, null) },
        title = { Text("Rezept aus Foto") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("Fotografiere eine Kochbuchseite oder ein handgeschriebenes Rezept. Die Fotos werden am Rezept gespeichert.")
                if (p.canRecognizeText) Row(verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).toggleable(ocr, role = Role.Checkbox) { ocr = it }) {
                    Checkbox(ocr, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
                    Text("Text erkennen und Zutaten/Zubereitung übernehmen")
                }
                if (p.canTakePhoto) FilledTonalButton(
                    onClick = { scope.launch { p.takePhoto()?.let { handle(listOf(it)) } } }, Modifier.fillMaxWidth(),
                ) { Icon(Icons.Outlined.PhotoCamera, null); Spacer(Modifier.width(8.dp)); Text("Foto aufnehmen") }
                FilledTonalButton(
                    onClick = { scope.launch { handle(p.pickImages()) } }, Modifier.fillMaxWidth(),
                ) { Icon(Icons.Outlined.PhotoLibrary, null); Spacer(Modifier.width(8.dp)); Text("Bilder auswählen") }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}

/** OCR-Text: erste Zeile = Titel, Rest über [splitRecipeText] in Zutaten und Zubereitung. */
fun recipeFromOcr(text: String, base: Recipe): Recipe {
    val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.isEmpty()) return base
    val (ing, steps) = splitRecipeText(lines.drop(1).joinToString("\n"))
    return base.copy(
        title = lines.first().take(80),
        ingredients = ing,
        steps = steps.joinToString("\n\n"),
        notes = "Per Texterkennung übernommen – bitte prüfen.",
    )
}

// ===================================================================== Einplanen

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AddToPlanDialog(r: Recipe, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val slots = app.settings.planSlots.ifEmpty { listOf("Abend") }
    var slot by remember { mutableStateOf(if ("Abend" in slots) "Abend" else slots.last()) }
    var monday by remember { mutableStateOf(mondayOf(LocalDate.now())) }
    var day by remember { mutableStateOf(LocalDate.now()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("„${r.title}“ einplanen") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ monday = monday.minusWeeks(1) }) { Icon(Icons.Filled.ChevronLeft, "Vorige Woche") }
                    Text(weekTitle(monday), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    IconButton({ monday = monday.plusWeeks(1) }) { Icon(Icons.Filled.ChevronRight, "Nächste Woche") }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    weekDays(monday).forEach { d -> FilterChip(day == d, { day = d }, label = { Text("${dayShort(d)} ${fmtDM(d)}") }) }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    slots.forEach { s -> FilterChip(slot == s, { slot = s }, label = { Text(s) }) }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                app.savePlan(PlanEntry(date = day.toString(), slot = slot, recipeId = r.id))
                app.toast("Eingeplant: ${dayName(day)}, ${fmtDM(day)} · $slot")
                onDismiss()
            }) { Text("Einplanen") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Abbrechen") } },
    )
}
