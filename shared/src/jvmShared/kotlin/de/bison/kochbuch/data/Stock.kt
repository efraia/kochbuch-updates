package de.bison.kochbuch.data

import de.bison.kochbuch.food.isHouseholdCategory

/** Unter dem Mindestbestand? (nur wenn gezählt wird und ein Mindestbestand eingetragen ist) */
fun needsRestock(p: PantryItem): Boolean {
    val c = p.count ?: return false
    val m = p.minCount ?: return false
    return c < m
}

/**
 * Eingekauftes in den Vorrat legen. Gibt es den Artikel schon mit Bestandszählung (gleicher Barcode
 * oder gleicher Name), wird der Bestand um 1 erhöht, statt einen zweiten Eintrag anzulegen.
 * Neue Haushaltsartikel werden gleich gezählt (Bestand 1).
 */
fun mergeIntoPantry(pantry: List<PantryItem>, bought: List<ShoppingItem>, t: Long = now()): List<PantryItem> {
    val out = pantry.toMutableList()
    for (s in bought) {
        val i = out.indexOfFirst { p ->
            !p.deleted && p.count != null &&
                ((s.barcode.isNotBlank() && p.barcode == s.barcode) || p.name.trim().equals(s.name.trim(), ignoreCase = true))
        }
        if (i >= 0) out[i] = out[i].copy(count = (out[i].count ?: 0) + 1, updatedAt = t)
        else out += PantryItem(
            name = s.name, category = s.category, amount = s.amount, barcode = s.barcode, brand = s.brand,
            count = if (isHouseholdCategory(s.category)) 1 else null, updatedAt = t,
            location = de.bison.kochbuch.food.defaultLocation(s.category),
        )
    }
    return out
}
