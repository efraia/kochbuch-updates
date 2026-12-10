package de.bison.kochbuch.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import de.bison.kochbuch.data.*
import de.bison.kochbuch.food.*
import de.bison.kochbuch.plan.categoryOrder
import java.time.format.DateTimeFormatter

/** Ein Regal = ein Lagerort mit allem, was darin steht. */
class Shelf(val name: String, val stacks: List<PackStack>)

/** Alle Packungen eines Artikels an einem Lagerort, die zuerst ablaufende vorn. */
class PackStack(val packs: List<PantryItem>, val low: Boolean) {
    val first get() = packs.first()
    val photo get() = packs.firstOrNull { it.photo.isNotBlank() }?.photo ?: ""
}

const val NO_LOCATION = "Ohne Lagerort"

/** Vorräte nach Lagerort; im Regal steht bald Ablaufendes vorn, danach nach Kategorie und Name. */
fun shelvesOf(items: List<PantryItem>): List<Shelf> {
    val byPlace = items.groupBy { it.location.trim().lowercase() }
    val order = compareBy<PackStack>({ it.first.daysLeft()?.takeIf { d -> d <= 7 } ?: Long.MAX_VALUE }, { if (it.low) 0 else 1 },
        { categoryOrder(it.first.category) }, { it.first.name.lowercase() })
    return (usedLocations(items).map { it to it.lowercase() } + (NO_LOCATION to ""))
        .mapNotNull { (name, key) -> byPlace[key]?.let { Shelf(name, stacksOf(it).map { s -> PackStack(s, needsRestock(s.first(), items)) }.sortedWith(order)) } }
}

/** Holz für Schränke und Regale, kühles Glas für Kühl- und Gefrierschrank. */
private class ShelfLook(val head: Color, val boardTop: Color, val boardEdge: Color, val wall: Color)

@Composable
private fun lookOf(name: String): ShelfLook {
    val cold = name.lowercase().let { "kühl" in it || "gefrier" in it || "tiefkühl" in it }
    val dark = LocalDarkTheme.current
    return when {
        cold && dark -> ShelfLook(Color(0xFF2F4650), Color(0xFF5E7C88), Color(0xFF415963), Color(0xFF182024))
        cold -> ShelfLook(Color(0xFF45636F), Color(0xFFCFE0E7), Color(0xFF9DB8C3), Color(0xFFF0F6F8))
        dark -> ShelfLook(Color(0xFF50361F), Color(0xFF85603F), Color(0xFF5F4229), Color(0xFF211A14))
        else -> ShelfLook(Color(0xFF7A5230), Color(0xFFD2A679), Color(0xFFAA7B4E), Color(0xFFF8F0E6))
    }
}

private val POST = 8.dp
val SHELF_PADDING = POST * 2

/** Oberkante des Regals mit dem Namen des Lagerorts. */
@Composable
fun ShelfHead(shelf: Shelf) {
    val look = lookOf(shelf.name)
    Row(
        Modifier.fillMaxWidth().padding(top = 20.dp).clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)).background(look.head)
            .padding(horizontal = 18.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(shelf.name, Modifier.weight(1f).semantics { heading() }, style = MaterialTheme.typography.titleMedium, color = Color.White,
            maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text("${shelf.stacks.size} Artikel", style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.85f))
    }
}

/** Ein Regalbrett: die Artikel stehen darauf, die Schilder hängen darunter. */
@Composable
fun ShelfBoard(shelf: String, items: List<PackStack>, columns: Int, last: Boolean, onOpen: (PackStack) -> Unit) {
    val look = lookOf(shelf)
    Row(
        Modifier.fillMaxWidth().clip(if (last) RoundedCornerShape(bottomStart = 10.dp, bottomEnd = 10.dp) else RoundedCornerShape(0.dp))
            .background(look.wall)
            // Seitenwände
            .drawBehind {
                val w = POST.toPx()
                drawRect(look.boardEdge, size = Size(w, size.height))
                drawRect(look.boardEdge, topLeft = Offset(size.width - w, 0f), size = Size(w, size.height))
            }
            .padding(horizontal = POST).padding(bottom = if (last) 6.dp else 0.dp),
    ) {
        items.forEach { p -> ShelfItem(p, look, Modifier.weight(1f)) { onOpen(p) } }
        repeat(columns - items.size) { Column(Modifier.weight(1f)) { Spacer(Modifier.height(imageArea())); Board(look) } }
    }
}

@Composable
private fun imageArea(): Dp = if (LocalPc.current) 112.dp else 96.dp

@Composable
private fun Board(look: ShelfLook) {
    Box(Modifier.fillMaxWidth().height(6.dp).background(look.boardTop))
    Box(Modifier.fillMaxWidth().height(6.dp).background(look.boardEdge))
    Box(Modifier.fillMaxWidth().height(6.dp).background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.14f), Color.Transparent))))
}

private val shortDate = DateTimeFormatter.ofPattern("dd.MM.yy")

@Composable
private fun ShelfItem(stack: PackStack, look: ShelfLook, modifier: Modifier, onClick: () -> Unit) {
    val p = stack.first
    val many = stack.packs.size > 1
    val left = p.daysLeft()
    val area = imageArea()
    Column(
        modifier.clickable(onClickLabel = if (many) "Packungen anzeigen" else "Bearbeiten", onClick = onClick).pointerHoverIcon(PointerIcon.Hand),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(Modifier.fillMaxWidth().height(area).padding(horizontal = 6.dp), contentAlignment = Alignment.BottomCenter) {
            val shape = RoundedCornerShape(topStart = 12.dp, topEnd = 12.dp, bottomStart = 3.dp, bottomEnd = 3.dp)
            // Weitere Packungen schauen hinter der ersten hervor
            if (many) for (n in minOf(stack.packs.size - 1, 2) downTo 1) Box(
                Modifier.offset(x = (n * 7).dp).size(area - 24.dp - (n * 7).dp).clip(shape).background(MaterialTheme.colorScheme.surfaceContainerHighest)
                    .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.5f), shape))
            FoodImage(p.name, p.category, stack.photo, null,
                (if (many) Modifier.offset(x = (-5).dp).size(area - 24.dp) else Modifier.size(area - 16.dp)).clip(shape), emojiSize = 40)
            if (many) Text("${packCount(stack.packs)}×", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1,
                modifier = Modifier.align(Alignment.BottomEnd).padding(bottom = 6.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp))
            val badge = when {
                left != null && left < 0 -> "abgelaufen" to MaterialTheme.colorScheme.error
                left == 0L -> "heute" to MaterialTheme.colorScheme.error
                left != null && left <= 7 -> "noch $left Tg." to StatusColors.warn
                stack.low -> "nachkaufen" to StatusColors.warn
                else -> null
            }
            if (badge != null) Text(badge.first, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.surface, maxLines = 1,
                modifier = Modifier.align(Alignment.TopCenter).padding(top = 6.dp).background(badge.second, CircleShape).padding(horizontal = 8.dp, vertical = 2.dp))
        }
        Board(look)
        Column(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 2.dp, bottom = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(p.name, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            val useBy = p.useBy()
            val info = listOfNotNull(
                if (many) "${packCount(stack.packs)} Packungen" else p.amount.ifBlank { null },
                if (many) stack.packs.count { it.openedAt.isNotBlank() }.takeIf { it > 0 }?.let { "$it offen" } else null,
                when {
                    many && (left == null || left <= 7) -> null
                    many && useBy != null -> "ab " + if (!p.limitedByOpening() && isPartialBestBefore(p.bestBefore)) formatBestBefore(p.bestBefore) else useBy.format(shortDate)
                    p.openedAt.isNotBlank() && useBy != null && p.limitedByOpening() -> "offen bis ${useBy.format(shortDate)}"
                    p.openedAt.isNotBlank() -> "geöffnet"
                    useBy != null && left != null && left > 7 -> "bis " + if (isPartialBestBefore(p.bestBefore)) formatBestBefore(p.bestBefore) else useBy.format(shortDate)
                    else -> null
                },
            ).joinToString(" · ")
            if (info.isNotBlank()) Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center)
            if (!many && p.count != null) Box(Modifier.widthIn(max = 150.dp)) { CountStepper(p, compact = true) }
        }
    }
}
