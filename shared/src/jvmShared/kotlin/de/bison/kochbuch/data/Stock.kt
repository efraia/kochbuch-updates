package de.bison.kochbuch.data

import de.bison.kochbuch.food.isHouseholdCategory
import de.bison.kochbuch.food.useBy

/** Unter dem Mindestbestand? (nur wenn gezählt wird und ein Mindestbestand eingetragen ist) */
fun needsRestock(p: PantryItem): Boolean {
    val c = p.count ?: return false
    val m = p.minCount ?: return false
    return c < m
}

/**
 * Eingekauftes in den Vorrat legen. Gezählte Artikel ohne Datum (gleicher Barcode oder Name) bekommen +1. Hat der
 * vorhandene Artikel ein MHD oder ist er geöffnet, kommt eine weitere Packung dazu, damit jede ihr eigenes Datum behält.
 * Neue Haushaltsartikel werden gleich gezählt (Bestand 1). Liegt der Artikel im Archiv, kommt er von dort zurück
 * (mit Foto, Lagerort, Laden), aber ohne die alte Haltbarkeit und Menge.
 */
fun mergeIntoPantry(pantry: List<PantryItem>, bought: List<ShoppingItem>, t: Long = now()): List<PantryItem> = receive(pantry, bought.map { Purchase(it) }, t)

/** Ein Einkauf: [qty] Stück, vom Kassenbon auch mit Laden, Ort und Datum. */
data class Purchase(val item: ShoppingItem, val qty: Int = 1, val shop: String = "", val place: String = "", val day: String = "")

fun receive(pantry: List<PantryItem>, bought: List<Purchase>, t: Long = now()): List<PantryItem> {
    val out = pantry.toMutableList()
    for (b in bought) {
        val s = b.item
        val n = b.qty.coerceAtLeast(1)
        fun PantryItem.from() = if (b.shop.isBlank()) copy(updatedAt = t) else copy(shop = b.shop, shopPlace = b.place, boughtAt = b.day, updatedAt = t)
        val known = out.filter { !it.deleted && sameProduct(it, s.name, s.barcode) }
        val counted = known.firstOrNull { it.count == 0 } ?: known.firstOrNull { it.count != null && it.bestBefore.isBlank() && it.openedAt.isBlank() }
        val model = known.firstOrNull { s.brand.isBlank() || it.brand.trim().equals(s.brand.trim(), true) || (s.barcode.isNotBlank() && it.barcode == s.barcode) }
        val old = if (known.isNotEmpty()) null else out.filter { it.deleted && it.archivedAt != null && sameProduct(it, s.name, s.barcode) }.maxByOrNull { it.archivedAt ?: 0 }
        when {
            counted != null -> out[out.indexOf(counted)] = (if (counted.count == 0) newPack(counted, listOf(counted)).copy(count = n)
                else counted.copy(count = (counted.count ?: 0) + n)).from()
            model != null -> out += newPack(model, packsOf(model, out)).let { it.copy(amount = s.amount.ifBlank { it.amount }, count = if (it.count != null || n > 1) n else null) }.from()
            old != null -> out[out.indexOf(old)] = old.copy(deleted = false, archivedAt = null, amount = s.amount, bestBefore = "",
                openedAt = "", openDays = null, boughtAt = "", count = if (old.count != null || n > 1) n else null).from()
            else -> out += PantryItem(
                name = s.name, category = s.category, amount = s.amount, barcode = s.barcode, brand = s.brand,
                count = if (isHouseholdCategory(s.category) || n > 1) n else null,
                location = de.bison.kochbuch.food.defaultLocation(s.category),
            ).from()
        }
    }
    return out
}

private fun sameProduct(p: PantryItem, name: String, barcode: String) =
    (barcode.isNotBlank() && p.barcode == barcode) || p.name.trim().equals(name.trim(), ignoreCase = true)

// ------------------------------------------------------------------ Archiv

/** Aus dem Vorrat ins Archiv. Ein älterer Archiv-Eintrag desselben Artikels wird dabei ersetzt. */
fun archiveItems(pantry: List<PantryItem>, ids: Set<String>, t: Long = now()): List<PantryItem> {
    val moving = pantry.filter { it.id in ids && !it.deleted }
    if (moving.isEmpty()) return pantry
    return pantry.map { p ->
        when {
            moving.any { it.id == p.id } -> p.copy(deleted = true, archivedAt = t, updatedAt = t)
            p.deleted && p.archivedAt != null && moving.any { it.name.trim().equals(p.name.trim(), true) && it.brand.trim().equals(p.brand.trim(), true) } ->
                p.copy(archivedAt = null, updatedAt = t)
            else -> p
        }
    }
}

/** Zurück in den Vorrat. Abgelaufene Haltbarkeit wird geleert – meist ist es eine neue Packung. */
fun unarchived(p: PantryItem, today: java.time.LocalDate = java.time.LocalDate.now()): PantryItem {
    val expired = p.useBy()?.isBefore(today) == true
    return p.copy(
        deleted = false, archivedAt = null, count = p.count?.coerceAtLeast(1),
        bestBefore = if (expired) "" else p.bestBefore, openedAt = if (expired) "" else p.openedAt, openDays = if (expired) null else p.openDays,
    )
}

/** Vorräte als Einkaufsposten; was schon offen auf der Liste steht, bleibt weg. */
fun shoppingFor(items: List<PantryItem>, list: List<ShoppingItem>, t: Long = now()): List<ShoppingItem> = items
    .distinctBy { it.name.trim().lowercase() }
    .filter { p -> list.none { !it.deleted && !it.done && it.name.trim().equals(p.name.trim(), true) } }
    .map { ShoppingItem(name = it.name, category = it.category, barcode = it.barcode, brand = it.brand, updatedAt = t) }
