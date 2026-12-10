package de.bison.kochbuch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.bison.kochbuch.data.ShoppingItem
import de.bison.kochbuch.food.categoryEmoji
import de.bison.kochbuch.plan.*
import de.bison.kochbuch.food.lookupBarcode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate

@Composable
fun ShoppingScreen() {
    val app = LocalApp.current
    val wide = LocalWide.current
    // PC: eine durchgehende Liste statt Kacheln nebeneinander (auch im schmaleren Fenster)
    val list = wide && !app.platform.isAndroid
    val items = app.data.liveShopping
    val open = items.filter { !it.done }
    val done = items.filter { it.done }
    var editing by remember { mutableStateOf<ShoppingItem?>(null) }
    var confirmClear by remember { mutableStateOf(false) }
    var barcodeDialog by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    /** Barcode → Open Food Facts → auf die Liste; unbekannt: Namen selbst eintragen (EAN bleibt dran). */
    fun lookup(code: String) {
        scope.launch {
            busy = "Suche Barcode $code …"
            val f = withContext(Dispatchers.IO) { runCatching { lookupBarcode(code) } }
            busy = null
            f.onSuccess { food ->
                if (food != null) {
                    app.addShopping(listOf(ShoppingItem(name = food.name, category = food.category, amount = food.quantity,
                        barcode = food.barcode, brand = food.brand)))
                    app.toast("„${food.name}“ auf die Einkaufsliste gesetzt")
                } else {
                    app.toast("Barcode $code in keiner Open-Facts-Datenbank – bitte Namen eintippen")
                    editing = ShoppingItem(barcode = code)
                }
            }.onFailure { app.toast("Produktdatenbanken nicht erreichbar: ${it.message}") }
        }
    }

    fun fromWeek() {
        val add = missingForWeek(app.data, mondayOf(LocalDate.now()))
        if (add.isEmpty()) app.toast("Für die Rezepte dieser Woche fehlt nichts")
        else { app.addShopping(add); app.toast("${add.size} Zutaten aus dem Wochenplan hinzugefügt") }
    }
    fun receipt() { scope.launch { app.platform.pickPdf()?.let(app::readReceipt) } }
    fun share() = app.platform.shareText("Einkaufsliste", shoppingAsText(items))?.let(app::toast)
    fun print() = app.platform.printHtml("Einkaufsliste", shoppingAsHtml(items))
    fun toPantry() { val n = app.moveDoneToPantry(); if (n > 0) app.toast("$n Einkäufe in den Vorrat gelegt") }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val side = if (wide) sidePadding(maxWidth, max = if (list) 880.dp else 1100.dp, min = if (list) 28.dp else 32.dp) else 16.dp
        val scroll = rememberScrollState()
        val columns = if (wide) 2 else 1
        val amounts = items.any { it.amount.isNotBlank() }
        Column(Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = side).padding(bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (wide) PageHeader("Einkaufsliste", if (items.isEmpty()) "Noch leer" else "${open.size} offen · ${done.size} erledigt") {
                PillButton("Aus Wochenplan", Icons.Outlined.CalendarMonth, ::fromWeek)
                PillButton("REWE-Bon", Icons.AutoMirrored.Outlined.ReceiptLong, ::receipt)
                PillButton(if (app.platform.isAndroid) "Teilen" else "Kopieren", Icons.Outlined.Share, ::share, enabled = open.isNotEmpty())
                PillButton("Drucken", Icons.Outlined.Print, ::print, enabled = open.isNotEmpty())
            } else {
                Row(Modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.statusBars).padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Einkaufsliste", style = MaterialTheme.typography.headlineMedium)
                        Text("${open.size} offen · ${done.size} erledigt", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(::share, enabled = open.isNotEmpty()) { Icon(Icons.Outlined.Share, "Teilen") }
                    IconButton(::print, enabled = open.isNotEmpty()) { Icon(Icons.Outlined.Print, "Drucken") }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AssistChip(::fromWeek, { Text("Aus Wochenplan") }, shape = CircleShape, leadingIcon = { Icon(Icons.Outlined.CalendarMonth, null, Modifier.size(18.dp)) })
                    AssistChip(::receipt, { Text("REWE-Bon") }, shape = CircleShape, leadingIcon = { Icon(Icons.AutoMirrored.Outlined.ReceiptLong, null, Modifier.size(18.dp)) })
                }
            }

            FoodSearch(if (wide) "Was brauchst du? – z. B. „Milch“, „Tomaten“" else "Artikel hinzufügen …", { f ->
                app.addShopping(listOf(ShoppingItem(name = f.name, category = f.category, amount = if (f.source == "Open Food Facts") f.quantity else "",
                    barcode = f.barcode, brand = f.brand)))
            }, household = null) { BarcodeButtons(::lookup) { barcodeDialog = true } }

            if (items.isEmpty()) EmptyState(
                Icons.Outlined.ShoppingCart, "Die Einkaufsliste ist leer",
                "Tippe oben ein, was du brauchst, oder hol dir mit „Aus Wochenplan“ alle Zutaten, die für die geplanten Gerichte noch fehlen.",
            )

            val groups = open.groupBy { it.category }.toSortedMap(byCategory)
            val groupList = groups.entries.toList()
            if (list && groupList.isNotEmpty()) SectionCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                groupList.forEachIndexed { i, (cat, entries) ->
                    if (i > 0) HorizontalDivider(Modifier.padding(top = 8.dp), color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                    Row(Modifier.padding(start = 12.dp, end = 12.dp, top = if (i > 0) 14.dp else 4.dp, bottom = 4.dp).semantics { heading() },
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(categoryEmoji(cat), style = MaterialTheme.typography.titleSmall)
                        Spacer(Modifier.width(8.dp))
                        Text(cat, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text("${entries.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    entries.forEach { e -> key(e.id) { ShoppingLine(e, amounts) { editing = e } } }
                }
            } else if (groupList.isNotEmpty()) Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                for (c in 0 until columns) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        groupList.filterIndexed { i, _ -> i % columns == c }.forEach { (cat, list) ->
                            SectionCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                                Row(Modifier.padding(start = 8.dp, top = 4.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Text(categoryEmoji(cat), style = MaterialTheme.typography.titleMedium)
                                    Spacer(Modifier.width(8.dp))
                                    Text(cat, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                    Text("${list.size}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                list.forEach { ShoppingRow(it) { editing = it } }
                            }
                        }
                    }
                }
            }

            if (done.isNotEmpty()) SectionCard(Modifier.fillMaxWidth(), padding = 12.dp) {
                Row(Modifier.padding(start = 8.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.TaskAlt, null, tint = StatusColors.ok)
                    Spacer(Modifier.width(8.dp))
                    Text("Erledigt (${done.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f), maxLines = 1)
                    if (wide) TextButton(::toPantry) {
                        Icon(Icons.Outlined.Kitchen, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("In den Vorrat legen")
                    }
                    if (wide) TextButton({ confirmClear = true }) { Text("Entfernen", color = MaterialTheme.colorScheme.error) }
                }
                if (!wide) Row(Modifier.padding(start = 4.dp)) {
                    TextButton(::toPantry) {
                        Icon(Icons.Outlined.Kitchen, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("In den Vorrat legen")
                    }
                    TextButton({ confirmClear = true }) { Text("Entfernen", color = MaterialTheme.colorScheme.error) }
                }
                done.forEach { e -> key(e.id) { if (list) ShoppingLine(e, amounts) { editing = e } else ShoppingRow(e) { editing = e } } }
            }
        }
        PageScrollbar(scroll)
    }

    editing?.let { e -> ShoppingEditDialog(e) { editing = null } }
    app.receipt?.let { r -> ReceiptDialog(r) { app.receipt = null } }
    if (barcodeDialog) BarcodeDialog({ barcodeDialog = false }, ::lookup)
    busy?.let { BusyDialog(it) }
    if (confirmClear) ConfirmDialog("Erledigte entfernen?", "${done.size} abgehakte Einträge werden von der Liste genommen (nicht in den Vorrat).",
        confirm = "Entfernen", onDismiss = { confirmClear = false }) {
            val ids = done.map { it.id }
            app.deleteShopping(ids); app.toastUndo("${ids.size} erledigte Einträge entfernt") { app.restore(ids) }
        }
}

/** Zeile der PC-Liste: Haken, Menge, Artikel und Herkunft in festen Spalten. */
@Composable
private fun ShoppingLine(item: ShoppingItem, amounts: Boolean, onEdit: () -> Unit) {
    val app = LocalApp.current
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small)
            .toggleable(item.done, role = Role.Checkbox) { app.saveShopping(item.copy(done = it)) }.pointerHoverIcon(PointerIcon.Hand)
            .heightIn(min = 40.dp).padding(start = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Checkbox(item.done, onCheckedChange = null)
        if (amounts) Text(item.amount, Modifier.width(96.dp), style = MaterialTheme.typography.bodyMedium,
            color = if (item.done) muted else MaterialTheme.colorScheme.primary, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(item.name, Modifier.weight(1.4f), style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
            textDecoration = if (item.done) TextDecoration.LineThrough else null,
            color = if (item.done) muted else MaterialTheme.colorScheme.onSurface)
        Text(shoppingSource(item), Modifier.weight(1f), style = MaterialTheme.typography.bodySmall, color = muted,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row { ShoppingActions(item, Modifier.size(40.dp), onEdit) }
    }
}

/** Marke und Rezept, für das etwas gebraucht wird. */
private fun shoppingSource(item: ShoppingItem) =
    listOf(item.brand, if (item.fromRecipe.isBlank()) "" else "für ${item.fromRecipe}").filter { it.isNotBlank() }.joinToString(" · ")

@Composable
private fun ShoppingActions(item: ShoppingItem, modifier: Modifier = Modifier, onEdit: () -> Unit) {
    val app = LocalApp.current
    IconButton(onEdit, modifier) { Icon(Icons.Outlined.Edit, "Bearbeiten", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.outline) }
    IconButton({ app.deleteShopping(listOf(item.id)); app.toastUndo("„${item.name}“ entfernt") { app.restore(listOf(item.id)) } }, modifier) {
        Icon(Icons.Outlined.Close, "Entfernen", Modifier.size(18.dp), tint = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun ShoppingRow(item: ShoppingItem, onEdit: () -> Unit) {
    val app = LocalApp.current
    Row(
        Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium)
            .toggleable(item.done, role = Role.Checkbox) { app.saveShopping(item.copy(done = it)) }.pointerHoverIcon(PointerIcon.Hand)
            .heightIn(min = 48.dp).padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(item.done, onCheckedChange = null, modifier = Modifier.padding(12.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.amount.isNotBlank()) Text(
                    item.amount, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 8.dp),
                )
                Text(
                    item.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
                    textDecoration = if (item.done) TextDecoration.LineThrough else null,
                    color = if (item.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
                )
            }
            val sub = shoppingSource(item)
            if (sub.isNotBlank()) Text(sub, style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        ShoppingActions(item, onEdit = onEdit)
    }
}

@Composable
private fun ShoppingEditDialog(item: ShoppingItem, onDismiss: () -> Unit) {
    val app = LocalApp.current
    var name by remember { mutableStateOf(item.name) }
    var amount by remember { mutableStateOf(item.amount) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (item.name.isBlank()) "Neuer Eintrag" else "Eintrag bearbeiten") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                if (item.barcode.isNotBlank()) Text(listOf(item.brand, "EAN ${item.barcode}").filter { it.isNotBlank() }.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedTextField(amount, { amount = it }, Modifier.fillMaxWidth(), label = { Text("Menge") }, singleLine = true, shape = MaterialTheme.shapes.medium)
                OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("Artikel") }, singleLine = true, shape = MaterialTheme.shapes.medium)
            }
        },
        confirmButton = {
            TextButton({ app.saveShopping(item.copy(name = name.trim(), amount = amount.trim(),
                category = if (item.name.isBlank()) de.bison.kochbuch.food.guessCategory(name.trim()) else item.category)); onDismiss() }, enabled = name.isNotBlank()) { Text("Speichern") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Abbrechen") } },
    )
}
