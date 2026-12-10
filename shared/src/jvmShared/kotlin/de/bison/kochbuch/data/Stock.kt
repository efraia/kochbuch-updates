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
 * Eingekauftes in den Vorrat legen. Gibt es den Artikel schon mit Bestandszählung (gleicher Barcode
 * oder gleicher Name), wird der Bestand um 1 erhöht, statt einen zweiten Eintrag anzulegen.
 * Neue Haushaltsartikel werden gleich gezählt (Bestand 1). Liegt der Artikel im Archiv, kommt er von dort zurück
 * (mit Foto, Lagerort, Laden), aber ohne die alte Haltbarkeit und Menge.
 */
fun mergeIntoPantry(pantry: List<PantryItem>, bought: List<ShoppingItem>, t: Long = now()): List<PantryItem> {
    val out = pantry.toMutableList()
    for (s in bought) {
        val i = out.indexOfFirst { p ->
            !p.deleted && p.count != null &&
                ((s.barcode.isNotBlank() && p.barcode == s.barcode) || p.name.trim().equals(s.name.trim(), ignoreCase = true))
        }
        val known = out.any { !it.deleted && sameProduct(it, s.name, s.barcode) }
        val a = if (i >= 0 || known) -1 else out.indices.filter { out[it].deleted && out[it].archivedAt != null && sameProduct(out[it], s.name, s.barcode) }
            .maxByOrNull { out[it].archivedAt ?: 0 } ?: -1
        if (i >= 0) out[i] = out[i].copy(count = (out[i].count ?: 0) + 1, updatedAt = t)
        else if (a >= 0) out[a] = out[a].copy(deleted = false, archivedAt = null, updatedAt = t, amount = s.amount, bestBefore = "",
            openedAt = "", openDays = null, count = if (out[a].count != null) 1 else null)
        else out += PantryItem(
            name = s.name, category = s.category, amount = s.amount, barcode = s.barcode, brand = s.brand,
            count = if (isHouseholdCategory(s.category)) 1 else null, updatedAt = t,
            location = de.bison.kochbuch.food.defaultLocation(s.category),
        )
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
