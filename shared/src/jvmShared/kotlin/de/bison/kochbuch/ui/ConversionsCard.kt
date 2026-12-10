package de.bison.kochbuch.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Scale
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import de.bison.kochbuch.data.Recipe
import de.bison.kochbuch.food.conversionsFor

/** Aufklappbare Umrechnungen passend zum Rezept (Löffel ↔ Gramm, Hefe, Backofen …). */
@Composable
fun ConversionsCard(r: Recipe) {
    val groups = remember(r.ingredients, r.steps) { conversionsFor(r.ingredients, r.steps) }
    if (groups.isEmpty()) return
    var open by rememberSaveable(r.id) { mutableStateOf(false) }
    SectionCard(Modifier.fillMaxWidth(), padding = 8.dp) {
        Row(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { open = !open }.pointerHoverIcon(PointerIcon.Hand)
                .semantics { stateDescription = if (open) "aufgeklappt" else "zugeklappt" }.heightIn(min = 48.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Scale, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.width(12.dp))
            Text("Umrechnungen", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
            Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
        }
        AnimatedVisibility(open) {
            Column(Modifier.padding(horizontal = 16.dp).padding(bottom = 12.dp)) {
                groups.forEach { g ->
                    Text(g.title, Modifier.padding(top = 12.dp, bottom = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.primary)
                    g.rows.forEach { (a, b) ->
                        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(a, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                            if (b.isNotEmpty()) Text(b, Modifier.weight(if (b.length > 16) 1f else 0.7f), style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                Text("Richtwerte für gestrichene Löffel und mittelgroße Stücke.", Modifier.padding(top = 12.dp),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
