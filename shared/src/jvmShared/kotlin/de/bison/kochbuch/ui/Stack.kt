package de.bison.kochbuch.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import de.bison.kochbuch.data.*
import de.bison.kochbuch.food.*

/** Alle Packungen eines Artikels mit eigenem MHD und Öffnungsdatum. [place] = nur dieser Lagerort, null = überall. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StackDialog(item: PantryItem, place: String?, onEdit: (PantryItem) -> Unit, onDismiss: () -> Unit) {
    val app = LocalApp.current
    val live = app.data.livePantry
    val everywhere = packsOf(live.firstOrNull { it.id == item.id } ?: item, live)
    val packs = everywhere.filter { place == null || it.location.trim().equals(place.trim(), true) }
    if (packs.isEmpty()) { LaunchedEffect(Unit) { onDismiss() }; return }
    val places = packs.map { it.location.trim().lowercase() }.distinct().size > 1
    val n = packCount(packs)

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.padding(16.dp).widthIn(max = 520.dp).fillMaxWidth(), shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerHigh) {
            Column(Modifier.padding(vertical = 20.dp)) {
                Row(Modifier.padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                    FoodImage(packs[0].name, packs[0].category, everywhere.firstOrNull { it.photo.isNotBlank() }?.photo ?: "", null,
                        Modifier.size(56.dp).clip(MaterialTheme.shapes.medium), emojiSize = 28)
                    Spacer(Modifier.width(16.dp))
                    Column(Modifier.weight(1f)) {
                        Text(packs[0].name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(listOfNotNull(if (n == 1) "1 Packung" else "$n Packungen", packs[0].location.takeIf { !places && it.isNotBlank() }).joinToString(" · "),
                            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onDismiss) { Icon(Icons.Outlined.Close, "Schließen") }
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(top = 12.dp)) {
                    packs.forEach { p -> key(p.id) { PackRow(p, places, onEdit); HorizontalDivider(Modifier.padding(horizontal = 24.dp), color = MaterialTheme.colorScheme.outlineVariant) } }
                }
                Button({ onEdit(newPack(packs.firstOrNull { it.openedAt.isBlank() } ?: packs[0], packs)) }, Modifier.padding(start = 24.dp, end = 24.dp, top = 16.dp).fillMaxWidth()) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(8.dp)); Text("Weitere Packung")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PackRow(p: PantryItem, showPlace: Boolean, onEdit: (PantryItem) -> Unit) {
    val app = LocalApp.current
    val cs = MaterialTheme.colorScheme
    val left = p.daysLeft()
    val food = !isHouseholdCategory(p.category)
    Column(Modifier.fillMaxWidth().clickable(onClickLabel = "Bearbeiten") { onEdit(p) }.pointerHoverIcon(PointerIcon.Hand).padding(horizontal = 24.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(if (p.openedAt.isNotBlank()) Icons.Outlined.LockOpen else Icons.Outlined.Lock, null, tint = cs.onSurfaceVariant, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(packTitle(p), style = MaterialTheme.typography.titleSmall)
                val detail = packDetail(p)
                if (detail.isNotEmpty()) Text(detail, style = MaterialTheme.typography.bodyMedium,
                    color = if (left == null || left > 7) cs.onSurfaceVariant else if (left <= 0) cs.error else StatusColors.warn)
                val more = listOfNotNull(p.amount.ifBlank { null }, if (showPlace) p.location.ifBlank { NO_LOCATION } else null, p.boughtAt.ifBlank { null }?.let { "gekauft am ${formatBestBefore(it)}" }, p.note.ifBlank { null }).joinToString(" · ")
                if (more.isNotEmpty()) Text(more, style = MaterialTheme.typography.bodySmall, color = cs.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.Outlined.Edit, "Bearbeiten", tint = cs.outline, modifier = Modifier.size(20.dp))
        }
        FlowRow(Modifier.padding(start = 20.dp), verticalArrangement = Arrangement.Center) {
            if (p.count != null && (!food || p.count != 1)) Box(Modifier.width(150.dp).padding(top = 4.dp, end = 8.dp)) { CountStepper(p) }
            if (food && p.openedAt.isBlank() && p.count != 0) TextButton({
                app.replacePack(p.id, openPack(p)); app.toast("„${p.name}“ heute geöffnet")
            }) { Text(if ((p.count ?: 1) > 1) "Eine öffnen" else "Öffnen") }
            if (p.count != null && p.count in 2..MAX_SPLIT && food) TextButton({ app.replacePack(p.id, splitPacks(p)) }) { Text("Aufteilen") }
            TextButton({ app.useUp(p, shop = false) }) { Text("Aufgebraucht", color = cs.error) }
        }
    }
}
