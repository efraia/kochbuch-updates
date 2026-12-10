package de.bison.kochbuch.ui

import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.Dialog
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ViewList
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.bison.kochbuch.data.PantryItem
import de.bison.kochbuch.data.needsRestock
import de.bison.kochbuch.food.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private fun daysLeft(p: PantryItem): Long? = p.daysLeft()

/** Neuer Vorrat, der gerade bearbeitet wird (+ Produktbild aus dem Netz, falls vorhanden). */
private data class Editing(val item: PantryItem, val imageUrl: String? = null)

// ===================================================================== Suche (Vorrat + Einkaufsliste)

/**
 * Suchfeld mit Vorschlägen aus der Grundliste (sofort, offline) und Open Food Facts
 * (nach kurzer Tipp-Pause, mit Produktfotos). [onPick] bekommt das gewählte Lebensmittel;
 * Enter übernimmt den eingetippten Text als eigenen Eintrag.
 */
@Composable
fun FoodSearch(
    placeholder: String, onPick: (Food) -> Unit, modifier: Modifier = Modifier,
    /** true = Haushaltsartikel (Open Beauty/Products Facts), false = Lebensmittel, null = Grundliste beider, online Lebensmittel. */
    household: Boolean? = false,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    var query by remember { mutableStateOf("") }
    var offResults by remember { mutableStateOf<List<Food>>(emptyList()) }
    var offState by remember { mutableStateOf("") }
    val wide = LocalWide.current
    val focus = rememberSearchFocus()
    val q = query.trim()
    val staples = remember(q, household) { searchStaples(q, if (wide) 12 else 8, household) }
    val dbName = if (household == true) "Open Beauty/Products Facts" else "Open Food Facts"
    fun own(q: String) = Food(q, guessCategory(q, if (household == true) HOUSEHOLD_OTHER else "Sonstiges"), source = "eigen")

    LaunchedEffect(q, household) {
        offResults = emptyList(); offState = ""
        if (q.length < 3) return@LaunchedEffect
        delay(700)
        offState = "lädt"
        offResults = withContext(Dispatchers.IO) {
            runCatching { if (household == true) searchHousehold(q, 8) else searchOff(q, 12) }
                .onFailure { offState = "$dbName nicht erreichbar" }.getOrDefault(emptyList())
        }
        if (offState == "lädt") offState = ""
    }

    fun pick(f: Food) { query = ""; onPick(f) }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                query, { query = it }, Modifier.weight(1f).focusRequester(focus),
                placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                leadingIcon = { Icon(Icons.Filled.Search, null) },
                trailingIcon = {
                    if (offState == "lädt") CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    else if (query.isNotEmpty()) IconButton({ query = "" }) { Icon(Icons.Filled.Clear, "Leeren") }
                },
                singleLine = true, shape = CircleShape,
                colors = OutlinedTextFieldDefaults.colors(focusedContainerColor = cardColor, unfocusedContainerColor = cardColor,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { if (q.isNotEmpty()) pick(own(q)) }),
            )
            trailing()
        }
        if (q.isNotEmpty()) SectionCard(Modifier.fillMaxWidth(), padding = 12.dp) {
            SuggestionRow(own(q), "„$q“ als eigenen Eintrag hinzufügen", ::pick)
            if (staples.isNotEmpty()) {
                Label(if (household == true) "Haushalt – Grundliste" else "Grundliste")
                staples.forEach { SuggestionRow(it, it.category, ::pick) }
            }
            if (offResults.isNotEmpty() || offState.isNotEmpty()) {
                Label("Markenprodukte · $dbName" + if (offState == "lädt") " – lädt …" else "")
                if (offState.isNotEmpty() && offState != "lädt") Text(offState, color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(8.dp))
                offResults.forEach { f ->
                    SuggestionRow(f, listOf(f.brand, f.quantity).filter { it.isNotBlank() }.joinToString(" · ").ifBlank { f.category }, ::pick)
                }
            }
        }
    }
}

@Composable
private fun Label(t: String) = Text(
    t.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
    modifier = Modifier.padding(start = 8.dp, top = 12.dp, bottom = 4.dp),
)

@Composable
private fun SuggestionRow(f: Food, sub: String, onPick: (Food) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { onPick(f) }.pointerHoverIcon(PointerIcon.Hand)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FoodImage(f.name, f.category, "", f.imageUrl.ifBlank { null }, Modifier.size(44.dp).clip(MaterialTheme.shapes.small), emojiSize = 24)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(f.name, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
        Icon(Icons.Filled.AddCircleOutline, "Hinzufügen", tint = MaterialTheme.colorScheme.primary)
    }
}

// ===================================================================== Vorratsschrank

@Composable
fun PantryScreen() {
    val app = LocalApp.current
    val wide = LocalWide.current
    val pc = LocalPc.current
    val table = pc && app.settings.pantryTable
    var sort by remember { mutableStateOf(PantrySort.HALTBAR) }
    var sortDown by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<Editing?>(null) }
    var filter by remember { mutableStateOf<String?>(null) }  // Kategorie, "bald", "nachkaufen" oder "ort:<Lagerort>"
    var household by rememberSaveable { mutableStateOf(System.getenv("KOCHBUCH_START") == "haushalt") }  // Lebensmittel oder Haushaltsvorrat
    var printDialog by remember { mutableStateOf(false) }
    var barcodeDialog by remember { mutableStateOf(false) }
    var mapOpen by remember { mutableStateOf(System.getenv("KOCHBUCH_START") == "karte") }  // „karte“ nur für Tests
    var busy by remember { mutableStateOf<String?>(null) }

    fun startFrom(f: Food) {
        editing = Editing(
            PantryItem(name = f.name, category = f.category, brand = f.brand, amount = f.quantity, barcode = f.barcode,
                location = defaultLocation(f.category), count = if (isHouseholdCategory(f.category)) 1 else null),
            f.imageUrl,
        )
        // Ein Barcode kann auch im „falschen“ Bereich gescannt werden – dann dorthin wechseln, wo der Artikel landet
        if (isHouseholdCategory(f.category) != household) { household = !household; filter = null }
    }

    fun lookup(code: String) {
        scope.launch {
            busy = "Suche Barcode $code …"
            val f = withContext(Dispatchers.IO) { runCatching { lookupBarcode(code, householdFirst = household) } }
            busy = null
            f.onSuccess { food ->
                if (food != null) startFrom(food)
                else {
                    app.toast("Barcode $code in keiner Open-Facts-Datenbank – bitte Namen eintippen")
                    editing = Editing(PantryItem(barcode = code, category = if (household) HOUSEHOLD_OTHER else "Sonstiges",
                        count = if (household) 1 else null))
                }
            }.onFailure { app.toast("Produktdatenbanken nicht erreichbar: ${it.message}") }
        }
    }

    val everything = app.data.livePantry
    val all = everything.filter { isHouseholdCategory(it.category) == household }
    val soon = all.filter { daysLeft(it)?.let { d -> d <= 7 } ?: false }
    val low = all.filter(::needsRestock)
    val what = if (household) "Haushaltsartikel" else "Lebensmittel"
    val locations = usedLocations(all)
    val shown = when {
        filter == null -> all
        filter == "bald" -> soon
        filter == "nachkaufen" -> low
        filter!!.startsWith("ort:") -> filter!!.removePrefix("ort:").let { o -> all.filter { it.location.trim().equals(o, true) } }
        else -> all.filter { it.category == filter }
    }
    val grouped = shown.groupBy { it.category }.toSortedMap(compareBy { ALL_CATEGORIES.indexOf(it).let { i -> if (i < 0) 99 else i } })
    val cats = all.map { it.category }.distinct().sortedBy { ALL_CATEGORIES.indexOf(it) }
    val hasShops = everything.any { it.shop.isNotBlank() || it.shopPlace.isNotBlank() }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = if (pc) sidePadding(maxWidth, max = if (table) 1400.dp else MAX_PC, min = 28.dp) else if (wide) sidePadding(maxWidth, min = 32.dp) else 16.dp
        val grid = rememberLazyGridState()
        LazyVerticalGrid(
            GridCells.Adaptive(if (pc) 172.dp else if (wide) 180.dp else 150.dp), Modifier.fillMaxSize(), state = grid,
            contentPadding = PaddingValues(start = side, end = side, bottom = 48.dp),
            horizontalArrangement = Arrangement.spacedBy(if (pc) 16.dp else if (wide) 18.dp else 10.dp),
            verticalArrangement = Arrangement.spacedBy(if (table) 0.dp else if (pc) 16.dp else if (wide) 18.dp else 10.dp),
        ) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Column {
                    if (wide) PageHeader(if (household) "Haushaltsvorrat" else "Vorratsschrank",
                        "${all.size} $what" + (if (soon.isNotEmpty()) " · ${soon.size} laufen bald ab" else "") +
                            if (low.isNotEmpty()) " · ${low.size} nachkaufen" else "") {
                        if (hasShops) PillButton("Läden-Karte", Icons.Outlined.Map, { mapOpen = true })
                        if (everything.isNotEmpty()) PillButton("Lagerorte drucken", Icons.Outlined.Print, { printDialog = true })
                    }
                    else Row(
                        Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(top = 12.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(if (household) "Haushalt" else "Vorratsschrank", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                        if (hasShops) IconButton({ mapOpen = true }) { Icon(Icons.Outlined.Map, "Läden-Karte") }
                        if (everything.isNotEmpty()) IconButton({ printDialog = true }) { Icon(Icons.Outlined.Print, "Lagerorte drucken") }
                    }
                    val areas = @Composable { mod: Modifier -> SingleChoiceSegmentedButtonRow(mod) {
                        listOf(false to "Lebensmittel", true to "Haushalt").forEachIndexed { i, (h, label) ->
                            SegmentedButton(household == h, { household = h; filter = null }, SegmentedButtonDefaults.itemShape(i, 2),
                                icon = { SegmentedButtonDefaults.Icon(household == h) {
                                    Icon(if (h) Icons.Outlined.CleaningServices else Icons.Outlined.Kitchen, null, Modifier.size(18.dp)) } }) {
                                Text(label)
                            }
                        }
                    } }
                    if (!pc) areas(Modifier.widthIn(max = 480.dp).fillMaxWidth().padding(bottom = 12.dp))
                    val search = @Composable { mod: Modifier -> FoodSearch(
                        when {
                            household && wide -> "Haushaltsartikel suchen und hinzufügen – z. B. „Spülmittel“, „Duschgel“"
                            household -> "Haushaltsartikel hinzufügen …"
                            wide -> "Lebensmittel suchen und hinzufügen – z. B. „Haferflocken“"
                            else -> "Lebensmittel hinzufügen …"
                        },
                        ::startFrom, mod, household = household,
                    ) { BarcodeButtons(::lookup) { barcodeDialog = true } } }
                    // PC: Bereich, Suche und Darstellung in einer Zeile
                    if (pc) Row(Modifier.padding(bottom = if (table) 12.dp else 0.dp), horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.Top) {
                        areas(Modifier.width(300.dp).padding(top = 4.dp))
                        search(Modifier.weight(1f))
                        Row(Modifier.padding(top = 4.dp)) {
                            listOf(false to Icons.Outlined.GridView, true to Icons.AutoMirrored.Outlined.ViewList).forEach { (t, ic) ->
                                FilledIconToggleButton(table == t, { app.updateSettings(app.settings.copy(pantryTable = t)) }, Modifier.pointerHoverIcon(PointerIcon.Hand),
                                    colors = IconButtonDefaults.filledIconToggleButtonColors(containerColor = Color.Transparent,
                                        checkedContainerColor = MaterialTheme.colorScheme.secondaryContainer, checkedContentColor = MaterialTheme.colorScheme.onSecondaryContainer)) {
                                    Icon(ic, if (t) "Als Tabelle" else "Als Kacheln")
                                }
                            }
                        }
                    } else search(Modifier)
                }
            }
            if (all.isNotEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                ChipBar(Modifier.padding(bottom = if (table) 12.dp else 0.dp)) {
                    FilterChip(filter == null, { filter = null }, label = { Text("Alle") }, shape = CircleShape)
                    if (soon.isNotEmpty()) FilterChip(filter == "bald", { filter = if (filter == "bald") null else "bald" },
                        label = { Text("Läuft bald ab (${soon.size})") }, shape = CircleShape,
                        leadingIcon = { Icon(Icons.Outlined.Schedule, null, Modifier.size(18.dp)) })
                    if (low.isNotEmpty()) FilterChip(filter == "nachkaufen", { filter = if (filter == "nachkaufen") null else "nachkaufen" },
                        label = { Text("Nachkaufen (${low.size})") }, shape = CircleShape,
                        leadingIcon = { Icon(Icons.Outlined.AddShoppingCart, null, Modifier.size(18.dp)) })
                    locations.forEach { o ->
                        val key = "ort:$o"
                        FilterChip(filter == key, { filter = if (filter == key) null else key }, label = { Text(o) }, shape = CircleShape,
                            leadingIcon = { Icon(Icons.Outlined.Place, null, Modifier.size(18.dp)) })
                    }
                    if (pc) CategoryMenu(cats, filter) { filter = it } else cats.forEach { c ->
                        FilterChip(filter == c, { filter = if (filter == c) null else c }, label = { Text("${categoryEmoji(c)}  $c") }, shape = CircleShape)
                    }
                }
            }
            if (all.isEmpty()) item(span = { GridItemSpan(maxLineSpan) }) {
                EmptyState(
                    if (household) Icons.Outlined.CleaningServices else Icons.Outlined.Kitchen,
                    if (household) "Der Haushaltsvorrat ist leer" else "Der Vorratsschrank ist leer",
                    (if (household) "Tippe oben einen Haushaltsartikel ein – Vorschläge kommen aus der Grundliste und aus Open Beauty Facts / " +
                        "Open Products Facts. Mit Mindestbestand landet ein Artikel automatisch auf der Einkaufsliste, wenn er zur Neige geht"
                    else "Tippe oben ein Lebensmittel ein – Vorschläge kommen aus der eingebauten Grundliste und aus Open Food Facts (mit Produktfoto)") +
                        if (app.platform.canScanBarcode) ". Oder scanne den Barcode einer Packung." else ".",
                    Modifier.padding(top = 24.dp),
                )
            }
            // Bald Ablaufendes zuerst, dann nach Kategorie und Name
            val sorted = grouped.values.flatMap { l -> l.sortedBy { it.name.lowercase() } }
                .sortedWith(compareBy({ p -> daysLeft(p)?.takeIf { it <= 7 } ?: Long.MAX_VALUE }, { p -> if (needsRestock(p)) 0 else 1 }))
            if (table && all.isNotEmpty()) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    PantryTableHeader(sort, sortDown) { if (sort == it) sortDown = !sortDown else { sort = it; sortDown = false } }
                }
                items(sort.apply(shown, sortDown), key = { it.id }, span = { GridItemSpan(maxLineSpan) }) { p -> PantryTableRow(p) { editing = Editing(p) } }
            } else items(sorted, key = { it.id }) { p -> PantryTile(p) { editing = Editing(p) } }
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text("Produktdaten und -fotos: Open Food Facts, Open Beauty Facts und Open Products Facts (openfoodfacts.org), Lizenz ODbL.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 16.dp))
            }
        }
        PageScrollbar(grid)
    }

    editing?.let { e -> PantryEditDialog(e) { editing = null } }
    if (printDialog) PrintLocationsDialog(everything) { printDialog = false }
    if (mapOpen) ShopMapDialog(everything, onOpenItem = { mapOpen = false; editing = Editing(it) }) { mapOpen = false }
    busy?.let { BusyDialog(it) }
    if (barcodeDialog) BarcodeDialog({ barcodeDialog = false }, ::lookup)
}

/** „Scannen“ (nur Android) und „Barcode eintippen“ – neben dem Suchfeld in Vorrat und Einkaufsliste. */
@Composable
fun BarcodeButtons(onCode: (String) -> Unit, onType: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    if (app.platform.canScanBarcode) FilledTonalIconButton({ scope.launch { app.platform.scanBarcode()?.let(onCode) } }) {
        Icon(Icons.Outlined.QrCodeScanner, "Barcode scannen")
    }
    FilledTonalIconButton(onType, Modifier.pointerHoverIcon(PointerIcon.Hand)) { Icon(Icons.Outlined.Pin, "Barcode eintippen") }
}

/** Barcode (EAN) von Hand oder mit USB-Scanner eingeben. */
@Composable
fun BarcodeDialog(onDismiss: () -> Unit, onCode: (String) -> Unit) {
    var code by remember { mutableStateOf("") }
    fun go() { if (code.length >= 8) { onDismiss(); onCode(code) } }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Barcode (EAN)") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Ziffern unter dem Strichcode eintippen – ein USB-Barcodescanner funktioniert hier auch.", style = MaterialTheme.typography.bodyMedium)
                OutlinedTextField(code, { code = it.filter(Char::isDigit) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { go() }))
            }
        },
        confirmButton = { TextButton(::go, enabled = code.length >= 8) { Text("Suchen") } },
        dismissButton = { TextButton(onDismiss) { Text("Abbrechen") } },
    )
}

@Composable
private fun PantryTile(p: PantryItem, onClick: () -> Unit) {
    val left = daysLeft(p)
    HoverCard(onClick, Modifier.fillMaxWidth()) { hovered ->
        Box(Modifier.fillMaxWidth().aspectRatio(1.25f).clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))) {
            FoodImage(p.name, p.category, p.photo, null, Modifier.fillMaxSize(), emojiSize = 52)
            val badge = when {
                left != null && left < 0 -> "abgelaufen" to MaterialTheme.colorScheme.error
                left == 0L -> "heute" to MaterialTheme.colorScheme.error
                left != null && left <= 7 -> "noch $left Tg." to StatusColors.warn
                needsRestock(p) -> "nachkaufen" to StatusColors.warn
                else -> null
            }
            if (badge != null) {
                val (txt, color) = badge
                Text(txt, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.padding(8.dp).background(color, CircleShape).padding(horizontal = 10.dp, vertical = 4.dp))
            }
            // PC: Bestand auf dem Bild, damit alle Kacheln gleich hoch sind
            if (LocalPc.current && p.count != null) Box(
                Modifier.align(Alignment.BottomCenter).padding(8.dp).fillMaxWidth().background(cardColor.copy(alpha = 0.94f), CircleShape).padding(horizontal = 2.dp),
            ) { CountStepper(p) }
        }
        Column(Modifier.padding(horizontal = 14.dp, vertical = 12.dp).then(if (LocalPc.current) Modifier.heightIn(min = 72.dp) else Modifier)) {
            Text(p.category.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(p.name, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (p.count != null && !LocalPc.current) CountStepper(p)
            val sub = listOf(p.location, p.amount, p.brand).filter { it.isNotBlank() }.joinToString(" · ")
            Text(sub.ifBlank { " " }, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            val useBy = p.useBy()
            val info = when {
                p.openedAt.isNotBlank() && useBy != null && p.limitedByOpening() -> "Geöffnet · bis ${useBy.format(dmyFmt)}"
                p.openedAt.isNotBlank() -> "Geöffnet am ${formatGermanDate(p.openedAt)}"
                useBy != null && left != null && left > 7 -> "MHD ${if (isPartialBestBefore(p.bestBefore)) formatBestBefore(p.bestBefore) else useBy.format(dmyFmt)}"
                else -> null
            }
            if (info != null) Row(verticalAlignment = Alignment.CenterVertically) {
                if (p.openedAt.isNotBlank()) Icon(Icons.Outlined.LockOpen, null, Modifier.size(14.dp).padding(end = 2.dp),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(info, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

/** − Bestand +  direkt auf der Kachel; unter dem Mindestbestand kommt der Artikel auf die Einkaufsliste. */
@Composable
private fun CountStepper(p: PantryItem) {
    val app = LocalApp.current
    val n = p.count ?: 0
    fun set(v: Int) { if (app.setPantryCount(p, v)) app.toast("„${p.name}“ geht zur Neige – auf die Einkaufsliste gesetzt") }
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 2.dp)) {
        FilledTonalIconButton({ set(n - 1) }, Modifier.size(32.dp), enabled = n > 0) { Icon(Icons.Outlined.Remove, "Einen weniger", Modifier.size(16.dp)) }
        Text(
            "$n" + (p.minCount?.let { " / min $it" } ?: ""), style = MaterialTheme.typography.labelLarge,
            color = if (needsRestock(p)) StatusColors.warn else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f), textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1,
        )
        FilledTonalIconButton({ set(n + 1) }, Modifier.size(32.dp)) { Icon(Icons.Outlined.Add, "Einen mehr", Modifier.size(16.dp)) }
    }
}

// ===================================================================== Tabelle (PC)

private enum class PantrySort(val label: String, val weight: Float) {
    NAME("Name", 2.6f), KATEGORIE("Kategorie", 1.5f), ORT("Lagerort", 1.2f), MENGE("Menge", 0.9f), HALTBAR("Haltbar bis", 1.3f), BESTAND("Bestand", 1.2f);

    fun apply(list: List<PantryItem>, down: Boolean): List<PantryItem> {
        val name = compareBy<PantryItem> { it.name.lowercase() }
        // Leere Angaben stehen immer unten, egal in welcher Richtung
        fun <T : Comparable<T>> by(f: (PantryItem) -> T?): Comparator<PantryItem> {
            val v = compareBy<PantryItem> { f(it) }
            return compareBy<PantryItem> { f(it) == null }.then(if (down) v.reversed() else v).then(name)
        }
        return list.sortedWith(when (this) {
            NAME -> if (down) name.reversed() else name
            KATEGORIE -> by { it.category.lowercase() }
            ORT -> by { it.location.lowercase().ifBlank { null } }
            MENGE -> by { it.amount.lowercase().ifBlank { null } }
            HALTBAR -> by { it.useBy() }
            BESTAND -> by { it.count }
        })
    }
}

@Composable
private fun PantryTableHeader(sort: PantrySort, down: Boolean, onSort: (PantrySort) -> Unit) {
    Column {
        Row(Modifier.fillMaxWidth().padding(start = 64.dp, end = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            PantrySort.entries.forEach { s ->
                val on = s == sort
                val color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                Row(
                    Modifier.weight(s.weight).clip(MaterialTheme.shapes.extraSmall).clickable(onClickLabel = "Nach ${s.label} sortieren") { onSort(s) }
                        .pointerHoverIcon(PointerIcon.Hand).padding(vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(s.label, style = MaterialTheme.typography.labelLarge, color = color, maxLines = 1)
                    if (on) Icon(if (down) Icons.Filled.ArrowDownward else Icons.Filled.ArrowUpward, if (down) "absteigend" else "aufsteigend",
                        Modifier.padding(start = 4.dp).size(16.dp), tint = color)
                }
            }
        }
        HorizontalDivider()
    }
}

@Composable
private fun PantryTableRow(p: PantryItem, onClick: () -> Unit) {
    val (src, hovered) = rememberHover()
    val cs = MaterialTheme.colorScheme
    val left = daysLeft(p)
    Column {
        Row(
            Modifier.fillMaxWidth().background(if (hovered.value) cs.onSurface.copy(alpha = 0.05f) else Color.Transparent).hoverable(src)
                .clickable(onClick = onClick).pointerHoverIcon(PointerIcon.Hand).heightIn(min = 52.dp).padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FoodImage(p.name, p.category, p.photo, null, Modifier.size(40.dp).clip(MaterialTheme.shapes.extraSmall), emojiSize = 22)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(PantrySort.NAME.weight).padding(end = 12.dp)) {
                Text(p.name, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (p.brand.isNotBlank()) Text(p.brand, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            @Composable fun cell(t: String, s: PantrySort, color: Color = cs.onSurfaceVariant) = Text(t.ifBlank { "–" }, Modifier.weight(s.weight).padding(end = 12.dp),
                style = MaterialTheme.typography.bodyMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
            cell("${categoryEmoji(p.category)}  ${p.category}", PantrySort.KATEGORIE)
            cell(p.location, PantrySort.ORT)
            cell(p.amount, PantrySort.MENGE)
            val until = p.useBy()?.let { d ->
                val date = if (!p.limitedByOpening() && isPartialBestBefore(p.bestBefore)) formatBestBefore(p.bestBefore) else d.format(dmyFmt)
                if (p.openedAt.isNotBlank()) "$date (offen)" else date
            }.orEmpty()
            cell(until, PantrySort.HALTBAR, when {
                left == null -> cs.onSurfaceVariant
                left <= 0 -> cs.error
                left <= 7 -> StatusColors.warn
                else -> cs.onSurface
            })
            Box(Modifier.weight(PantrySort.BESTAND.weight)) {
                if (p.count != null) Box(Modifier.widthIn(max = 170.dp)) { CountStepper(p) }
                else Text("–", style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
            }
        }
        HorizontalDivider(color = cs.outlineVariant.copy(alpha = 0.6f))
    }
}

/** Alle Kategorien hinter einem Chip – am PC sonst mehrere Zeilen voll. */
@Composable
private fun CategoryMenu(cats: List<String>, filter: String?, onPick: (String?) -> Unit) {
    var open by remember { mutableStateOf(false) }
    val current = filter?.takeIf { it in cats }
    Box {
        FilterChip(current != null, { open = true }, label = { Text(current?.let { "${categoryEmoji(it)}  $it" } ?: "Kategorie") }, shape = CircleShape,
            trailingIcon = { Icon(Icons.Filled.ArrowDropDown, null, Modifier.size(18.dp)) })
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text("Alle Kategorien") }, { open = false; onPick(null) })
            cats.forEach { c -> DropdownMenuItem({ Text("${categoryEmoji(c)}  $c") }, { open = false; onPick(c) }) }
        }
    }
}

private val dmyFmt = DateTimeFormatter.ofPattern("dd.MM.yyyy")
private val weekdayFmt = DateTimeFormatter.ofPattern("EEE, dd.MM.yyyy", java.util.Locale.GERMANY)

/**
 * Vorrat anlegen/bearbeiten. Handy: bildschirmfüllend (Material-Vorgabe für Formulare),
 * großer Bildschirm: mittiges Fenster. Inklusive „geöffnet am“ → „aufbrauchen bis“.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PantryEditDialog(e: Editing, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val wide = LocalWide.current
    val initial = e.item
    val isNew = app.data.livePantry.none { it.id == initial.id }
    var name by remember { mutableStateOf(initial.name) }
    var category by remember { mutableStateOf(initial.category) }
    var amount by remember { mutableStateOf(initial.amount) }
    var mhd by remember { mutableStateOf(formatBestBefore(initial.bestBefore)) }
    var counting by remember { mutableStateOf(initial.count != null) }
    var countText by remember { mutableStateOf(initial.count?.toString() ?: "1") }
    var minText by remember { mutableStateOf(initial.minCount?.toString() ?: "") }
    var shop by remember { mutableStateOf(initial.shop) }
    var shopPlace by remember { mutableStateOf(initial.shopPlace) }
    var shopMenu by remember { mutableStateOf(false) }
    var placeMenu by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf(initial.note) }
    var photo by remember { mutableStateOf(initial.photo) }
    var imageUrl by remember { mutableStateOf(e.imageUrl) }
    var catMenu by remember { mutableStateOf(false) }
    var opened by remember { mutableStateOf(initial.openedAt.isNotBlank()) }
    var openedText by remember { mutableStateOf(if (initial.openedAt.isBlank()) "" else formatGermanDate(initial.openedAt)) }
    var openDaysText by remember { mutableStateOf(initial.openDays?.toString() ?: "") }
    var location by remember { mutableStateOf(initial.location) }
    var locationTouched by remember { mutableStateOf(!isNew) }
    var locMenu by remember { mutableStateOf(false) }

    val mhdIso = parseBestBefore(mhd)
    val mhdError = mhdIso == null
    val openedDate = parseGermanDate(openedText)
    val openedError = opened && openedText.isNotBlank() && openedDate == null
    val openDays = openDaysText.toIntOrNull()?.takeIf { it in 0..3650 }
    val openDaysError = opened && openDaysText.isNotBlank() && openDays == null
    val suggested = defaultOpenDays(name, category)
    val countVal = countText.toIntOrNull()?.takeIf { it in 0..9999 }
    val minVal = minText.toIntOrNull()?.takeIf { it in 0..9999 }
    val countError = counting && countVal == null
    val canSave = name.isNotBlank() && !mhdError && !openedError && !openDaysError && !countError
    val isHousehold = isHouseholdCategory(category)

    fun result() = initial.copy(
        name = name.trim(), category = category, amount = amount.trim(), bestBefore = mhdIso ?: "",
        openedAt = if (opened && !isHousehold) openedDate?.toString() ?: "" else "",
        openDays = if (opened && !isHousehold) openDays else null,
        count = if (counting) countVal else null,
        minCount = if (counting) minVal else null,
        location = location.trim(),
        shop = shop.trim(), shopPlace = shopPlace.trim(),
        note = note.trim(), photo = photo,
    )
    fun save() {
        val r = result()
        val wasLow = needsRestock(initial)
        app.savePantryWithImage(r, imageUrl)
        if (needsRestock(r) && !wasLow && app.data.liveShopping.none { !it.done && it.name.trim().equals(r.name, true) }) {
            app.addShopping(listOf(de.bison.kochbuch.data.ShoppingItem(name = r.name, category = r.category, barcode = r.barcode, brand = r.brand)))
            app.toast("„${r.name}“ ist unter dem Mindestbestand – auf die Einkaufsliste gesetzt")
        }
        onDismiss()
    }
    fun setPhoto(bytes: ByteArray?) {
        if (bytes == null) return
        scope.launch {
            val id = withContext(Dispatchers.IO) { app.addPhoto(bytes, maxSize = 800) }
            if (id != null) { photo = id; imageUrl = null }
        }
    }
    fun setOpened(on: Boolean) {
        opened = on
        if (on && openedText.isBlank()) openedText = LocalDate.now().format(dmyFmt)
        if (on && openDaysText.isBlank()) suggested?.let { openDaysText = it.toString() }
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = if (wide) Modifier.widthIn(max = 560.dp).fillMaxWidth().fillMaxHeight(0.9f) else Modifier.fillMaxSize(),
            shape = if (wide) MaterialTheme.shapes.extraLarge else RectangleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column {
                TopAppBar(
                    title = { Text(if (isNew) "In den Vorrat" else "Vorrat bearbeiten", maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    navigationIcon = { IconButton(onDismiss) { Icon(Icons.Outlined.Close, "Schließen") } },
                    actions = { TextButton(::save, enabled = canSave, modifier = Modifier.padding(end = 8.dp)) { Text("Speichern") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    windowInsets = if (wide) WindowInsets(0) else TopAppBarDefaults.windowInsets,
                )
                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState()).imePadding()
                        .padding(horizontal = 24.dp).padding(top = 8.dp, bottom = 32.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                ) {
                    // Bild
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FoodImage(name.ifBlank { "?" }, category, photo, imageUrl, Modifier.size(88.dp).clip(MaterialTheme.shapes.large), emojiSize = 40)
                        Spacer(Modifier.width(16.dp))
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            if (app.platform.canTakePhoto) AssistChip({ scope.launch { setPhoto(app.platform.takePhoto()) } }, { Text("Foto") },
                                leadingIcon = { Icon(Icons.Outlined.PhotoCamera, null, Modifier.size(18.dp)) })
                            AssistChip({ scope.launch { setPhoto(app.platform.pickImages().firstOrNull()) } }, { Text("Bild wählen") },
                                leadingIcon = { Icon(Icons.Outlined.AddPhotoAlternate, null, Modifier.size(18.dp)) })
                            if (photo.isNotBlank() || imageUrl != null) AssistChip({ photo = ""; imageUrl = null }, { Text("Symbol") },
                                leadingIcon = { Icon(Icons.Outlined.HideImage, null, Modifier.size(18.dp)) })
                        }
                    }

                    OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Name") }, singleLine = true)
                    if (initial.brand.isNotBlank() || initial.barcode.isNotBlank()) Text(
                        listOf(initial.brand, initial.barcode.ifBlank { null }?.let { "EAN $it" }).filterNotNull().filter { it.isNotBlank() }.joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 0.dp),
                    )
                    ExposedDropdownMenuBox(catMenu, { catMenu = it }) {
                        OutlinedTextField(
                            "${categoryEmoji(category)}  $category", {}, readOnly = true, label = { Text("Kategorie") },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(catMenu) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable),
                        )
                        ExposedDropdownMenu(catMenu, { catMenu = false }) {
                            // Eigener Bereich zuerst, der andere darunter (zum Umsortieren, z. B. nach falschem Barcode-Treffer)
                            val (first, second) = if (isHousehold) HOUSEHOLD_CATEGORIES to CATEGORIES else CATEGORIES to HOUSEHOLD_CATEGORIES
                            listOf(first, second).forEachIndexed { gi, group ->
                                if (gi == 1) {
                                    HorizontalDivider()
                                    Text(if (isHousehold) "Lebensmittel" else "Haushalt", style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 16.dp, top = 10.dp, bottom = 4.dp))
                                }
                                group.forEach { c ->
                                    DropdownMenuItem({ Text("${categoryEmoji(c)}  $c") }, {
                                        if (isHouseholdCategory(c) && initial.count == null && !counting) { counting = true }
                                        category = c; catMenu = false
                                        if (!locationTouched) location = defaultLocation(c)
                                    })
                                }
                            }
                        }
                    }
                    val locOptions = knownLocations(app.data.livePantry)
                        .filter { location.isBlank() || it.contains(location.trim(), ignoreCase = true) }
                        .filterNot { it.equals(location.trim(), ignoreCase = true) }
                    ExposedDropdownMenuBox(locMenu && locOptions.isNotEmpty(), { locMenu = it }) {
                        OutlinedTextField(
                            location, { location = it; locationTouched = true; locMenu = true }, singleLine = true,
                            label = { Text("Lagerort") }, placeholder = { Text("z. B. Kühlschrank, Vorratsschrank") },
                            leadingIcon = { Icon(Icons.Outlined.Place, null) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(locMenu && locOptions.isNotEmpty()) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
                        )
                        ExposedDropdownMenu(locMenu && locOptions.isNotEmpty(), { locMenu = false }) {
                            locOptions.forEach { o ->
                                DropdownMenuItem({ Text(o) }, { location = o; locationTouched = true; locMenu = false })
                            }
                        }
                    }
                    OutlinedTextField(amount, { amount = it }, Modifier.fillMaxWidth(), label = { Text("Menge") },
                        placeholder = { Text("z. B. 500 g, 2 Stück, 1 Packung") }, singleLine = true)

                    // Bestand
                    SwitchRow("Bestand zählen", if (counting) null else "Stückzahl führen – mit Mindestbestand kommt der Artikel automatisch auf die Einkaufsliste",
                        counting, { counting = it })
                    if (counting) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            FilledTonalIconButton({ countText = ((countVal ?: 0) - 1).coerceAtLeast(0).toString() }) { Icon(Icons.Outlined.Remove, "Einen weniger") }
                            OutlinedTextField(countText, { countText = it.filter(Char::isDigit).take(4) }, Modifier.weight(1f),
                                label = { Text("Vorrätig") }, singleLine = true, isError = countError,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                            FilledTonalIconButton({ countText = ((countVal ?: 0) + 1).toString() }) { Icon(Icons.Outlined.Add, "Einen mehr") }
                            OutlinedTextField(minText, { minText = it.filter(Char::isDigit).take(4) }, Modifier.weight(1f),
                                label = { Text("Mindestens") }, placeholder = { Text("z. B. 1") }, singleLine = true,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        }
                        if (countVal != null && minVal != null && countVal < minVal) Text("Unter dem Mindestbestand – kommt beim Speichern auf die Einkaufsliste",
                            style = MaterialTheme.typography.bodySmall, color = StatusColors.warn)
                    }

                    // Haltbarkeit
                    Text("Haltbarkeit", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                    OutlinedTextField(mhd, { mhd = it }, Modifier.fillMaxWidth(), label = { Text("Mindesthaltbar bis") },
                        placeholder = { Text("TT.MM.JJJJ, MM.JJJJ oder JJJJ") }, singleLine = true, isError = mhdError,
                        supportingText = {
                            Text(when {
                                mhdError -> "Nicht erkannt – z. B. 24.12.2026, 12.2026 oder 2027"
                                mhdIso != null && isPartialBestBefore(mhdIso) -> "Gilt bis ${bestBeforeLong(mhdIso)}"
                                else -> "Steht nur Monat oder Jahr drauf? Dann z. B. 12.2026 oder 2027"
                            })
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("+3 Tage" to 3L, "+1 Woche" to 7L, "+1 Monat" to 30L, "+6 Monate" to 182L, "+1 Jahr" to 365L).forEach { (l, d) ->
                            SuggestionChip({ mhd = LocalDate.now().plusDays(d).format(dmyFmt) }, { Text(l) })
                        }
                    }

                    if (!isHousehold) SwitchRow("Packung ist geöffnet", if (opened) null else "Zeigt dann, bis wann du sie aufbrauchen solltest", opened, ::setOpened)
                    if (opened && !isHousehold) {
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedTextField(openedText, { openedText = it }, Modifier.weight(1.3f), label = { Text("Geöffnet am") },
                                placeholder = { Text("TT.MM.JJJJ") }, singleLine = true, isError = openedError,
                                supportingText = if (openedError) { { Text("Datum nicht erkannt") } } else null,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                            OutlinedTextField(openDaysText, { openDaysText = it.filter(Char::isDigit).take(4) }, Modifier.weight(1f),
                                label = { Text("Tage haltbar") }, placeholder = { Text("z. B. 3") }, singleLine = true, isError = openDaysError,
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SuggestionChip({ openedText = LocalDate.now().format(dmyFmt) }, { Text("Heute geöffnet") })
                            SuggestionChip({ openedText = LocalDate.now().minusDays(1).format(dmyFmt) }, { Text("Gestern") })
                            if (suggested != null && suggested != openDays) SuggestionChip({ openDaysText = suggested.toString() },
                                { Text("Richtwert: $suggested Tage") }, icon = { Icon(Icons.Outlined.Lightbulb, null, Modifier.size(18.dp)) })
                        }
                    }
                    UseByCard(result(), showHint = opened && !isHousehold)

                    // Gekauft bei
                    Text("Gekauft bei", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp))
                    val shopOptions = knownShops(app.data.livePantry)
                        .filter { (s, o) -> shop.isBlank() || s.contains(shop.trim(), true) }
                        .filterNot { (s, o) -> s.equals(shop.trim(), true) && o.equals(shopPlace.trim(), true) }
                        .take(8)
                    ExposedDropdownMenuBox(shopMenu && shopOptions.isNotEmpty(), { shopMenu = it }) {
                        OutlinedTextField(
                            shop, { shop = it; shopMenu = true }, singleLine = true,
                            label = { Text("Laden") }, placeholder = { Text("z. B. Rewe, Aldi, Wochenmarkt") },
                            leadingIcon = { Icon(Icons.Outlined.Storefront, null) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(shopMenu && shopOptions.isNotEmpty()) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
                        )
                        ExposedDropdownMenu(shopMenu && shopOptions.isNotEmpty(), { shopMenu = false }) {
                            shopOptions.forEach { (s, o) ->
                                DropdownMenuItem({ Text(listOf(s, o).filter { it.isNotBlank() }.joinToString(" · ")) },
                                    { shop = s; shopPlace = o; shopMenu = false })
                            }
                        }
                    }
                    val placeOptions = knownShopPlaces(app.data.livePantry)
                        .filter { shopPlace.isBlank() || it.contains(shopPlace.trim(), true) }
                        .filterNot { it.equals(shopPlace.trim(), true) }
                        .take(8)
                    ExposedDropdownMenuBox(placeMenu && placeOptions.isNotEmpty(), { placeMenu = it }) {
                        OutlinedTextField(
                            shopPlace, { shopPlace = it; placeMenu = true }, singleLine = true,
                            label = { Text("Ort") }, placeholder = { Text("z. B. Augsburg") },
                            leadingIcon = { Icon(Icons.Outlined.LocationCity, null) },
                            trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(placeMenu && placeOptions.isNotEmpty()) },
                            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryEditable),
                        )
                        ExposedDropdownMenu(placeMenu && placeOptions.isNotEmpty(), { placeMenu = false }) {
                            placeOptions.forEach { o -> DropdownMenuItem({ Text(o) }, { shopPlace = o; placeMenu = false }) }
                        }
                    }

                    OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Notiz") }, singleLine = true)

                    if (!isNew) {
                        HorizontalDivider(Modifier.padding(vertical = 8.dp))
                        Text("Packung leer?", style = MaterialTheme.typography.titleMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton({
                                app.addShopping(listOf(de.bison.kochbuch.data.ShoppingItem(name = initial.name, category = initial.category,
                                    barcode = initial.barcode, brand = initial.brand)))
                                if (initial.count != null) {
                                    // Gezählte Artikel bleiben stehen (Bestand 0) – beim Einkauf wird wieder hochgezählt
                                    app.savePantry(initial.copy(count = 0))
                                    app.toast("„${initial.name}“ auf die Einkaufsliste gesetzt (Bestand 0)")
                                } else {
                                    app.deletePantry(initial.id)
                                    app.toastUndo("„${initial.name}“ aufgebraucht und auf die Einkaufsliste gesetzt") { app.restore(listOf(initial.id)) }
                                }
                                onDismiss()
                            }) {
                                Icon(Icons.Outlined.AddShoppingCart, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Nachkaufen")
                            }
                            OutlinedButton({
                                app.deletePantry(initial.id)
                                app.toastUndo("„${initial.name}“ aus dem Vorrat entfernt") { app.restore(listOf(initial.id)) }
                                onDismiss()
                            }, colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)) {
                                Icon(Icons.Outlined.Delete, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Aufgebraucht")
                            }
                        }
                    }
                }
            }
        }
    }
}

/** „Aufbrauchen bis …“ mit Resttagen; nichts, solange es kein Datum gibt. */
@Composable
private fun UseByCard(p: PantryItem, showHint: Boolean) {
    val date = p.useBy() ?: return
    val left = p.daysLeft() ?: return
    val (state, color) = when {
        left < 0 -> "seit ${-left} ${if (left == -1L) "Tag" else "Tagen"} abgelaufen" to MaterialTheme.colorScheme.error
        left == 0L -> "heute aufbrauchen" to MaterialTheme.colorScheme.error
        left <= 2 -> "noch $left ${if (left == 1L) "Tag" else "Tage"}" to StatusColors.warn
        else -> "noch $left Tage" to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shape = MaterialTheme.shapes.medium, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(if (left <= 0) Icons.Outlined.Warning else Icons.Outlined.Schedule, null, tint = color)
            Spacer(Modifier.width(16.dp))
            Column {
                val partial = if (p.limitedByOpening()) null else bestBeforeLong(p.bestBefore)
                Text((if (p.limitedByOpening()) "Aufbrauchen bis " else "Haltbar bis ") + (partial ?: date.format(weekdayFmt)),
                    style = MaterialTheme.typography.titleSmall)
                Text(state, style = MaterialTheme.typography.bodyMedium, color = color)
                if (showHint && p.limitedByOpening()) Text("Richtwert nach dem Öffnen – die Angabe auf der Packung geht vor.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Auswahl, welche Lagerorte gedruckt werden (je Ort eine Seite für die Schranktür). */
@Composable
private fun PrintLocationsDialog(items: List<PantryItem>, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val places = usedLocations(items) + if (items.any { it.location.isBlank() }) listOf("") else emptyList()
    val chosen = remember { mutableStateListOf<String>().apply { addAll(places) } }
    fun label(o: String) = o.ifBlank { "Ohne Lagerort" }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Lagerorte drucken") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Jeder Ort kommt auf eine eigene Seite – zum Aufhängen an der Schranktür.",
                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(8.dp))
                places.forEach { o ->
                    val on = o in chosen
                    val count = items.count { it.location.trim().equals(o, true) }
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.small)
                            .toggleable(on, role = Role.Checkbox) { if (it) chosen.add(o) else chosen.remove(o) },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(on, onCheckedChange = null, modifier = Modifier.padding(end = 12.dp))
                        Text(label(o), modifier = Modifier.weight(1f))
                        Text("$count", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        },
        confirmButton = {
            TextButton({
                val order = places.filter { it in chosen }
                app.platform.printHtml("Vorrat", de.bison.kochbuch.plan.pantryAsHtml(items, order))
                onDismiss()
            }, enabled = chosen.isNotEmpty()) { Text("Drucken") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Abbrechen") } },
    )
}
