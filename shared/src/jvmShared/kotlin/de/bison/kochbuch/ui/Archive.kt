package de.bison.kochbuch.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.bison.kochbuch.data.PantryItem
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private val archiveDate = DateTimeFormatter.ofPattern("dd.MM.yyyy")

/** Archiv: alles, was aus dem Vorrat genommen wurde – zurücklegen, nachkaufen oder endgültig löschen. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ArchiveDialog(onDismiss: () -> Unit) {
    val app = LocalApp.current
    val wide = LocalWide.current
    val items = app.data.archivedPantry.sortedByDescending { it.archivedAt }
    var query by remember { mutableStateOf("") }
    var purge by remember { mutableStateOf<List<PantryItem>>(emptyList()) }
    val shown = items.filter { query.isBlank() || it.name.contains(query.trim(), true) || it.brand.contains(query.trim(), true) }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = if (wide) Modifier.widthIn(max = 640.dp).fillMaxWidth().fillMaxHeight(0.85f) else Modifier.fillMaxSize(),
            shape = if (wide) MaterialTheme.shapes.extraLarge else RectangleShape, color = MaterialTheme.colorScheme.surfaceContainerHigh,
        ) {
            Column {
                TopAppBar(
                    title = { Text("Archiv") },
                    navigationIcon = { IconButton(onDismiss) { Icon(Icons.Outlined.Close, "Schließen") } },
                    actions = { if (items.isNotEmpty()) TextButton({ purge = items }, Modifier.padding(end = 8.dp)) { Text("Archiv leeren", color = MaterialTheme.colorScheme.error) } },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    windowInsets = if (wide) WindowInsets(0) else TopAppBarDefaults.windowInsets,
                )
                if (items.isEmpty()) EmptyState(Icons.Outlined.Inventory2, "Das Archiv ist leer",
                    "Aufgebrauchte Artikel aus dem Vorrat landen hier. Du kannst sie zurücklegen oder wieder auf die Einkaufsliste setzen.")
                else LazyColumn(Modifier.weight(1f).imePadding(), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
                    if (items.size > 6) item {
                        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(bottom = 8.dp), singleLine = true,
                            placeholder = { Text("Im Archiv suchen") }, leadingIcon = { Icon(Icons.Outlined.Search, null) })
                    }
                    items(shown, key = { it.id }) { p ->
                        ArchiveRow(p, wide, onPurge = { purge = listOf(p) })
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    }
                }
            }
        }
    }
    if (purge.isNotEmpty()) ConfirmDialog(
        if (purge.size == 1) "„${purge[0].name}“ endgültig löschen?" else "Archiv leeren?",
        if (purge.size == 1) "Der Artikel verschwindet auf allen Geräten aus dem Archiv." else "${purge.size} Artikel verschwinden auf allen Geräten aus dem Archiv.",
        onDismiss = { purge = emptyList() },
    ) { app.purgeArchived(purge.map { it.id }); purge = emptyList() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ArchiveRow(p: PantryItem, wide: Boolean, onPurge: () -> Unit) {
    val app = LocalApp.current
    val actions = @Composable {
        TextButton({ app.unarchivePantry(p); app.toast("„${p.name}“ ist wieder im Vorrat") }) {
            Icon(Icons.Outlined.Unarchive, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("In den Vorrat")
        }
        TextButton({ app.toast(if (app.shopPantry(listOf(p)) > 0) "„${p.name}“ auf die Einkaufsliste gesetzt" else "„${p.name}“ steht schon auf der Einkaufsliste") }) {
            Icon(Icons.Outlined.AddShoppingCart, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Einkaufen")
        }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FoodImage(p.name, p.category, p.photo, null, Modifier.size(48.dp).clip(MaterialTheme.shapes.small), emojiSize = 24)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(p.name, style = MaterialTheme.typography.bodyLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                val date = p.archivedAt?.let { "seit " + Instant.ofEpochMilli(it).atZone(ZoneId.systemDefault()).format(archiveDate) }
                Text(listOfNotNull(p.brand.ifBlank { null }, p.location.ifBlank { null }, date).joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (wide) actions()
            IconButton(onPurge) { Icon(Icons.Outlined.Delete, "Endgültig löschen", tint = MaterialTheme.colorScheme.outline) }
        }
        if (!wide) FlowRow(Modifier.padding(start = 48.dp)) { actions() }
    }
}
