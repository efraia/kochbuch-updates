package de.bison.kochbuch.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.bison.kochbuch.data.ShoppingItem
import de.bison.kochbuch.food.*
import de.bison.kochbuch.importer.*

private fun euro(c: Int) = "${c / 100},${(c % 100).toString().padStart(2, '0')} €"

/** Gelesenen Kassenbon prüfen und übernehmen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReceiptDialog(r: Receipt, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val wide = LocalWide.current
    val cs = MaterialTheme.colorScheme
    val shopping = app.data.liveShopping
    val picks = remember(r) { receiptPicks(r, app.data).toMutableStateList() }
    val again = remember(r) { app.data.receipts.any { it.id == r.id && !it.deleted } }
    var editing by remember { mutableStateOf<Int?>(null) }
    val n = picks.count { it.on }
    val taken = picks.mapNotNull { it.shopId }.distinct().size

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = if (wide) Modifier.widthIn(max = 640.dp).fillMaxWidth().fillMaxHeight(0.9f) else Modifier.fillMaxSize(),
            shape = if (wide) MaterialTheme.shapes.extraLarge else RectangleShape, color = cs.surfaceContainerHigh,
        ) {
            Column {
                TopAppBar(
                    title = { Text("Kassenbon") },
                    navigationIcon = { IconButton(onDismiss) { Icon(Icons.Outlined.Close, "Schließen") } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = cs.surfaceContainerHigh),
                    windowInsets = if (wide) WindowInsets(0) else TopAppBarDefaults.windowInsets,
                )
                LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(bottom = 12.dp)) {
                    item {
                        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(listOf(r.shop, r.place, formatBestBefore(r.date), euro(r.sum)).filter { it.isNotBlank() }.joinToString(" · "), style = MaterialTheme.typography.titleSmall)
                            Text("Angehaktes kommt in den Vorrat. Namen kannst du antippen und ändern, das Kochbuch merkt sie sich.",
                                style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                            if (again) Note("Diesen Bon hast du schon übernommen. Nochmal übernehmen zählt alles doppelt.")
                            if (!r.checked) Note("Die gelesenen Artikel ergeben nicht die Bon-Summe. Bitte prüfe, ob etwas fehlt.")
                        }
                    }
                    itemsIndexed(picks, key = { i, _ -> i }) { i, p ->
                        PickRow(p, shopping.firstOrNull { it.id == p.shopId }, { picks[i] = p.copy(on = it) }) { editing = i }
                        HorizontalDivider(Modifier.padding(start = 72.dp, end = 24.dp), color = cs.outlineVariant)
                    }
                }
                HorizontalDivider(color = cs.outlineVariant)
                Row(Modifier.fillMaxWidth().then(if (wide) Modifier else Modifier.navigationBarsPadding()).padding(horizontal = 24.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(if (taken == 0) "" else "$taken von der Einkaufsliste erledigt", Modifier.weight(1f).padding(end = 12.dp), style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
                    Button({ app.applyReceipt(r, picks.toList()); onDismiss() }, enabled = n > 0 || taken > 0) { Text(if (n > 0) "$n in den Vorrat" else "Übernehmen") }
                }
            }
        }
    }
    editing?.let { i -> PickDialog(picks[i], shopping, { editing = null }) { picks[i] = it; editing = null } }
}

@Composable
private fun Note(t: String) = Surface(color = MaterialTheme.colorScheme.surfaceContainerLowest, shape = MaterialTheme.shapes.medium) {
    Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Icons.Outlined.Warning, null, tint = StatusColors.warn); Spacer(Modifier.width(12.dp)); Text(t, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun PickRow(p: ReceiptPick, item: ShoppingItem?, onCheck: (Boolean) -> Unit, onEdit: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    Row(Modifier.fillMaxWidth().clickable(onClickLabel = "Bearbeiten", onClick = onEdit).pointerHoverIcon(PointerIcon.Hand).padding(start = 12.dp, end = 24.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Checkbox(p.on, onCheck, Modifier.semantics { contentDescription = "${p.name} in den Vorrat" })
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.bodyLarge, color = if (p.on) cs.onSurface else cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(p.line.raw, if (p.line.qty > 1) "${p.line.qty} Stück" else "", p.line.weight, euro(p.line.cents)).filter { it.isNotEmpty() }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant)
            if (item != null) Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.TaskAlt, null, Modifier.size(16.dp), tint = StatusColors.ok); Spacer(Modifier.width(6.dp))
                Text("Einkaufsliste: ${item.name}", style = MaterialTheme.typography.bodySmall, color = StatusColors.ok, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Icon(Icons.Outlined.Edit, "Bearbeiten", tint = cs.outline, modifier = Modifier.size(20.dp))
    }
}

/** Name, Kategorie und Eintrag der Einkaufsliste zu einer Bon-Zeile ändern. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickDialog(p: ReceiptPick, shopping: List<ShoppingItem>, onDismiss: () -> Unit, onSave: (ReceiptPick) -> Unit) {
    var name by remember { mutableStateOf(p.name) }
    var category by remember { mutableStateOf(p.category) }
    var shopId by remember { mutableStateOf(p.shopId) }
    var touched by remember { mutableStateOf(false) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(p.line.raw) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(name, { name = it; if (!touched) category = guessCategory(it, p.category) }, Modifier.fillMaxWidth(), label = { Text("Name im Kochbuch") }, singleLine = true)
                Choice("Kategorie", "${categoryEmoji(category)}  $category", ALL_CATEGORIES.map { "${categoryEmoji(it)}  $it" }) { category = ALL_CATEGORIES[it]; touched = true }
                if (shopping.isNotEmpty()) Choice("Auf der Einkaufsliste", shopping.firstOrNull { it.id == shopId }?.name ?: "Nichts davon",
                    listOf("Nichts davon") + shopping.map { it.name }) { i ->
                    shopId = shopping.getOrNull(i - 1)?.id
                    if (i > 0 && name == p.name) { name = shopping[i - 1].name; category = shopping[i - 1].category }
                }
            }
        },
        confirmButton = { TextButton({ onSave(p.copy(name = name.trim(), category = category, shopId = shopId)) }, enabled = name.isNotBlank()) { Text("Fertig") } },
        dismissButton = { TextButton(onDismiss) { Text("Abbrechen") } },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Choice(label: String, value: String, options: List<String>, onPick: (Int) -> Unit) {
    var open by remember { mutableStateOf(false) }
    ExposedDropdownMenuBox(open, { open = it }) {
        OutlinedTextField(value, {}, readOnly = true, label = { Text(label) }, singleLine = true, trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(open) },
            modifier = Modifier.fillMaxWidth().menuAnchor(ExposedDropdownMenuAnchorType.PrimaryNotEditable))
        ExposedDropdownMenu(open, { open = false }) { options.forEachIndexed { i, o -> DropdownMenuItem({ Text(o) }, { onPick(i); open = false }) } }
    }
}
