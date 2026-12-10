package de.bison.kochbuch.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Archive
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.bison.kochbuch.plan.CookAction
import de.bison.kochbuch.plan.CookUse

/** Nach dem Kochen: je Vorratsartikel wählen, ob etwas abgezogen wird oder er aufgebraucht ist. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CookedDialog(uses: List<CookUse>, dismissLabel: String, onDismiss: () -> Unit, onDone: () -> Unit) {
    val app = LocalApp.current
    val actions = remember(uses) { mutableStateMapOf<String, CookAction>().apply { uses.forEach { put(it.item.id, it.suggested) } } }
    var shop by remember { mutableStateOf(false) }
    val n = actions.values.count { it != CookAction.NICHTS }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Zutaten aus dem Vorrat nehmen") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("Tippe an, was sich geändert hat. Aufgebrauchtes kommt ins Archiv.", style = MaterialTheme.typography.bodyMedium)
                uses.forEach { u ->
                    Column(Modifier.fillMaxWidth().padding(top = 14.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FoodImage(u.item.name, u.item.category, u.item.photo, null, Modifier.size(40.dp).clip(MaterialTheme.shapes.small), emojiSize = 20)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(u.item.name + if (u.item.amount.isNotBlank()) " · ${u.item.amount}" else "", style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                if (u.pack.isNotEmpty()) Text(u.pack, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                Text("Rezept: " + u.lines.joinToString("; "), style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                        FlowRow(Modifier.padding(start = 52.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            @Composable fun choice(a: CookAction, label: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
                                val on = actions[u.item.id] == a
                                FilterChip(on, { actions[u.item.id] = if (on) CookAction.NICHTS else a }, label = { Text(label) },
                                    leadingIcon = { Icon(icon, null, Modifier.size(18.dp)) })
                            }
                            if (u.less != null) choice(CookAction.WENIGER, u.lessLabel, Icons.Outlined.Remove)
                            choice(CookAction.LEER, "Aufgebraucht", Icons.Outlined.Archive)
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                SwitchRow("Aufgebrauchtes nachkaufen", "Kommt auf die Einkaufsliste", shop) { shop = it }
            }
        },
        confirmButton = { TextButton({ app.applyCooking(uses, actions.toMap(), shop); onDone() }, enabled = n > 0) { Text("Übernehmen") } },
        dismissButton = { TextButton(onDismiss) { Text(dismissLabel) } },
    )
}
