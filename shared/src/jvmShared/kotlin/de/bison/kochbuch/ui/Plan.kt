package de.bison.kochbuch.ui

import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.bison.kochbuch.data.PlanEntry
import de.bison.kochbuch.data.Recipe
import de.bison.kochbuch.plan.*
import java.time.LocalDate

@Composable
fun PlanScreen() {
    val app = LocalApp.current
    val nav = LocalNav.current
    val wide = LocalWide.current
    val pc = LocalPc.current
    var monday by remember { mutableStateOf(mondayOf(LocalDate.now())) }
    var addFor by remember { mutableStateOf<LocalDate?>(null) }
    var withShopping by remember { mutableStateOf(true) }
    val slots = app.settings.planSlots.ifEmpty { listOf("Abend") }
    val today = LocalDate.now()
    val data = app.data
    val days = weekDays(monday)

    fun share() = app.platform.shareText("Wochenplan ${weekTitle(monday)}", planAsText(data, monday, slots, withShopping))?.let(app::toast)
    fun print() = app.platform.printHtml("Wochenplan", planAsHtml(data, monday, slots, withShopping))
    fun toShopping() {
        val items = missingForWeek(data, monday)
        if (items.isEmpty()) app.toast("Für diese Woche fehlt nichts – alles im Vorrat oder schon auf der Liste")
        else { app.addShopping(items); app.toast("${items.size} Zutaten auf die Einkaufsliste gesetzt") }
    }

    val weekSwitcher = @Composable { mod: Modifier ->
        Row(
            mod.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainer).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            IconButton({ monday = monday.minusWeeks(1) }) { Icon(Icons.Filled.ChevronLeft, "Vorige Woche") }
            Text(weekTitle(monday), style = MaterialTheme.typography.labelLarge, modifier = Modifier.weight(1f, fill = false).padding(horizontal = 8.dp),
                textAlign = TextAlign.Center,
                maxLines = 1, softWrap = false, autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = MaterialTheme.typography.labelLarge.fontSize))
            IconButton({ monday = monday.plusWeeks(1) }) { Icon(Icons.Filled.ChevronRight, "Nächste Woche") }
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = if (wide) sidePadding(maxWidth, max = if (pc) MAX_PC else 1400.dp, min = if (pc) 28.dp else 32.dp) else 16.dp
        // Am PC reichen die Tage bis zum unteren Fensterrand
        val dayHeight = if (pc) (maxHeight - 206.dp).coerceAtLeast(340.dp) else 340.dp
        val scroll = rememberScrollState()
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = side).padding(bottom = if (pc) 24.dp else 48.dp)) {
            if (wide) {
                PageHeader("Wochenplan", if (pc) "Gerichte planen, Fehlendes einkaufen" else "Plane deine Gerichte – und schick fehlende Zutaten direkt auf die Einkaufsliste.") {
                    PillButton(if (app.platform.isAndroid) "Teilen" else "Kopieren", Icons.Outlined.Share, ::share)
                    PillButton("Drucken", Icons.Outlined.Print, ::print)
                    PillButton("Fehlendes einkaufen", Icons.Outlined.AddShoppingCart, ::toShopping, primary = true)
                }
            } else {
                Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Wochenplan", style = MaterialTheme.typography.headlineMedium, modifier = Modifier.weight(1f))
                    IconButton(::share) { Icon(Icons.Outlined.Share, "Teilen") }
                    IconButton(::print) { Icon(Icons.Outlined.Print, "Drucken") }
                    SyncAction()
                }
            }
            // Handy: Wochenwechsel als eigene volle Zeile, damit er auch bei großer Schrift ganz sichtbar bleibt
            if (!wide) weekSwitcher(Modifier.fillMaxWidth().padding(top = 8.dp))
            Row(
                // In einer rollbaren Zeile bekäme der Wochentitel (weight) keine Breite
                Modifier.fillMaxWidth().then(if (wide) Modifier else Modifier.horizontalScroll(rememberScrollState())).padding(vertical = if (pc) 0.dp else 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically,
            ) {
                if (wide) weekSwitcher(Modifier)
                if (monday != mondayOf(today)) TextButton({ monday = mondayOf(today) }) { Text("Diese Woche") }
                FilterChip(withShopping, { withShopping = !withShopping }, label = { Text("Einkaufsliste beim Teilen/Drucken") },
                    shape = CircleShape, leadingIcon = { if (withShopping) Icon(Icons.Filled.Check, null, Modifier.size(18.dp)) })
                if (!wide) AssistChip(::toShopping, { Text("Fehlendes einkaufen") }, shape = CircleShape,
                    leadingIcon = { Icon(Icons.Outlined.AddShoppingCart, null, Modifier.size(18.dp)) })
            }
            Spacer(Modifier.height(12.dp))
            if (wide) {
                // Kalender: sieben Spalten
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Top) {
                    days.forEach { d -> DayColumn(d, d == today, slots, Modifier.weight(1f).heightIn(min = dayHeight)) { addFor = d } }
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    days.forEach { d -> DayCard(d, d == today, slots) { addFor = d } }
                }
            }
        }
        PageScrollbar(scroll)
    }
    addFor?.let { d -> AddPlanEntryDialog(d, slots) { addFor = null } }
}

@Composable
private fun DayColumn(day: LocalDate, isToday: Boolean, slots: List<String>, modifier: Modifier, onAdd: () -> Unit) {
    val app = LocalApp.current
    val cs = MaterialTheme.colorScheme
    val entries = entriesOfDay(app.data, day, slots)
    Column(
        modifier.clip(MaterialTheme.shapes.large)
            .background(if (isToday) cs.primaryContainer.copy(alpha = 0.25f) else cs.surfaceContainerLow)
            .border(if (isToday) BorderStroke(2.dp, cs.primary) else BorderStroke(1.dp, cs.outlineVariant.copy(alpha = 0.6f)), MaterialTheme.shapes.large)
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Column(Modifier.padding(horizontal = 4.dp, vertical = 4.dp)) {
            Text(dayShort(day).uppercase().trimEnd('.'), style = MaterialTheme.typography.labelMedium,
                color = if (isToday) cs.primary else cs.onSurfaceVariant)
            Text(day.dayOfMonth.toString(), style = MaterialTheme.typography.headlineMedium,
                color = if (isToday) cs.primary else cs.onSurface)
        }
        entries.forEach { e -> MealCard(e) }
        Box(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
                .border(BorderStroke(1.dp, cs.outlineVariant), MaterialTheme.shapes.medium)
                .clickable(onClick = onAdd).pointerHoverIcon(PointerIcon.Hand).padding(vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) { Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Filled.Add, null, Modifier.size(18.dp), tint = cs.primary); Spacer(Modifier.width(4.dp))
            Text("Hinzufügen", style = MaterialTheme.typography.labelMedium, color = cs.primary)
        } }
    }
}

/** Gericht im Kalender: Foto oben, Mahlzeit + Titel darunter. */
@Composable
private fun MealCard(e: PlanEntry) {
    val app = LocalApp.current
    val nav = LocalNav.current
    val r = app.data.recipe(e.recipeId)
    HoverCard(onClick = { r?.let { nav.push(Screen.RecipeDetail(it.id)) } }, Modifier.fillMaxWidth()) { hovered ->
        if (r?.photos?.isNotEmpty() == true) PhotoImage(
            r.photos.first(), Modifier.fillMaxWidth().aspectRatio(16f / 10f).clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)),
            maxSize = 400, imageModifier = Modifier.zoomOnHover(hovered, hoverScale(hovered)),
        )
        Row(Modifier.padding(start = 12.dp, top = 8.dp, bottom = 10.dp), verticalAlignment = Alignment.Top) {
            Column(Modifier.weight(1f)) {
                Text(e.slot.uppercase(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                Text(entryLabel(e, app.data), style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            IconButton({ app.deletePlan(e.id); app.toastUndo("Aus dem Plan entfernt") { app.restore(listOf(e.id)) } }) {
                Icon(Icons.Outlined.Close, "Entfernen", Modifier.size(16.dp), tint = MaterialTheme.colorScheme.outline)
            }
        }
    }
}

@Composable
private fun DayCard(day: LocalDate, isToday: Boolean, slots: List<String>, onAdd: () -> Unit) {
    val app = LocalApp.current
    val nav = LocalNav.current
    val entries = entriesOfDay(app.data, day, slots)
    SectionCard(Modifier.fillMaxWidth().then(if (isToday) Modifier.border(2.dp, MaterialTheme.colorScheme.primary, MaterialTheme.shapes.large) else Modifier), padding = 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(dayName(day), style = MaterialTheme.typography.titleMedium,
                color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
            Spacer(Modifier.width(8.dp))
            Text(fmtDM(day) + if (isToday) " · heute" else "", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.weight(1f))
            IconButton(onAdd) { Icon(Icons.Filled.Add, "Gericht hinzufügen") }
        }
        if (entries.isEmpty()) Text("Noch nichts geplant", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        entries.forEach { e ->
            val r = app.data.recipe(e.recipeId)
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
                    .clickable(enabled = r != null) { r?.let { nav.push(Screen.RecipeDetail(it.id)) } }.padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (r?.photos?.isNotEmpty() == true) PhotoImage(r.photos.first(), Modifier.size(48.dp).clip(MaterialTheme.shapes.small), maxSize = 160)
                else Box(Modifier.size(48.dp).clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceContainer), contentAlignment = Alignment.Center) {
                    Icon(if (r != null) Icons.Outlined.RestaurantMenu else Icons.Outlined.EditNote, null, tint = MaterialTheme.colorScheme.outline)
                }
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(e.slot, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Text(entryLabel(e, app.data), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                IconButton({ app.deletePlan(e.id); app.toastUndo("Aus dem Plan entfernt") { app.restore(listOf(e.id)) } }) { Icon(Icons.Outlined.Close, "Entfernen", tint = MaterialTheme.colorScheme.outline) }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddPlanEntryDialog(day: LocalDate, slots: List<String>, onDismiss: () -> Unit) {
    val app = LocalApp.current
    var slot by remember { mutableStateOf(if ("Abend" in slots) "Abend" else slots.last()) }
    var query by remember { mutableStateOf("") }
    val q = query.trim().lowercase()
    val recipes = app.data.liveRecipes
        .filter { q.isEmpty() || it.title.lowercase().contains(q) || it.tags.any { t -> t.lowercase().contains(q) } }
        .sortedWith(compareByDescending<Recipe> { it.favorite }.thenBy { it.title.lowercase() })

    fun add(recipeId: String?, text: String) {
        app.savePlan(PlanEntry(date = day.toString(), slot = slot, recipeId = recipeId, text = text))
        onDismiss()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("${dayName(day)}, ${fmtDM(day)}") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    slots.forEach { s -> FilterChip(slot == s, { slot = s }, label = { Text(s) }) }
                }
                OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), singleLine = true, shape = MaterialTheme.shapes.medium,
                    label = { Text("Rezept suchen oder freier Text") }, leadingIcon = { Icon(Icons.Filled.Search, null) })
                if (query.isNotBlank()) ListItem(
                    headlineContent = { Text("„${query.trim()}“ als Notiz eintragen") },
                    leadingContent = { Icon(Icons.Outlined.EditNote, null) },
                    modifier = Modifier.clip(MaterialTheme.shapes.small).clickable { add(null, query.trim()) },
                )
                LazyColumn(Modifier.heightIn(max = 360.dp)) {
                    items(recipes, key = { it.id }) { r ->
                        ListItem(
                            headlineContent = { Text(r.title, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                            supportingContent = r.timeMinutes?.let { { Text("$it min") } },
                            leadingContent = {
                                if (r.photos.isNotEmpty()) PhotoImage(r.photos.first(), Modifier.size(44.dp).clip(MaterialTheme.shapes.small), maxSize = 160)
                                else Icon(Icons.Outlined.RestaurantMenu, null)
                            },
                            trailingContent = { if (r.favorite) Icon(Icons.Filled.Star, null, tint = StatusColors.warn) },
                            modifier = Modifier.clip(MaterialTheme.shapes.small).clickable { add(r.id, "") }.pointerHoverIcon(PointerIcon.Hand),
                        )
                    }
                }
                if (recipes.isEmpty() && query.isBlank()) Text("Noch keine Rezepte – du kannst aber freien Text eintragen.",
                    style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Schließen") } },
    )
}
