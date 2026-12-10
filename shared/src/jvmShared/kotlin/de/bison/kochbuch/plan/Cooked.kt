package de.bison.kochbuch.plan

import de.bison.kochbuch.data.*
import de.bison.kochbuch.food.formatAmount
import de.bison.kochbuch.food.parseQuantity
import de.bison.kochbuch.food.quantityIn

/** Was nach dem Kochen mit einem Vorrat passiert. */
enum class CookAction { NICHTS, WENIGER, LEER }

/**
 * Ein Vorratsartikel, der zu Zutaten des Rezepts passt. [less] ist der Stand nach dem Abziehen
 * (Menge oder Bestand), null wenn sich das nicht ausrechnen lässt.
 */
data class CookUse(val item: PantryItem, val lines: List<String>, val less: PantryItem?) {
    /** „noch 300 g“ bzw. „noch 2 Stück“ */
    val lessLabel: String get() = less?.let { if (it.count != null) "Eins weniger (noch ${it.count})" else "Noch ${it.amount}" } ?: ""
    /** Nur ausgerechnete Mengen eindeutiger Treffer sind vorausgewählt; alles andere entscheidet man selbst. */
    val suggested: CookAction get() = if (less != null && item.count == null && lines.all { namedExactly(it, item) }) CookAction.WENIGER else CookAction.NICHTS
}

/** Alle Vorräte, die zum Rezept passen – jeder Artikel einmal, auch wenn er in mehreren Zeilen vorkommt. */
fun cookUses(r: Recipe, pantry: List<PantryItem>): List<CookUse> {
    val stock = pantry.filter { !it.deleted && it.count != 0 }
    val byItem = LinkedHashMap<PantryItem, MutableList<String>>()
    for (line in r.ingredients) {
        if (line.isBlank() || isSectionLine(line)) continue
        inPantry(line, stock)?.let { byItem.getOrPut(it) { mutableListOf() } += line }
    }
    return byItem.map { (p, lines) -> CookUse(p, lines, lessOf(p, lines)) }
}

private fun isSectionLine(line: String) = line.trim().let { it.startsWith("—") || (it.endsWith(":") && it.length < 40) }

private fun lessOf(p: PantryItem, lines: List<String>): PantryItem? {
    p.count?.let { return if (it > 0) p.copy(count = it - 1) else null }
    val have = parseQuantity(p.amount)?.takeIf { it.name.isBlank() && it.unit in setOf("g", "ml", "stück", "el", "tl") } ?: return null
    // Zeilen ohne umrechenbare Menge: dann lieber gar nicht rechnen als zu wenig abziehen
    val need = lines.sumOf { quantityIn(it, have.unit) ?: return null }
    val left = have.value - need
    return if (need > 0 && left >= (if (have.unit == "el" || have.unit == "tl") 0.25 else 0.5)) p.copy(amount = formatAmount(left, have.unit)) else null
}

/**
 * Nach dem Kochen: Mengen abziehen, Leeres ins Archiv. Artikel mit Mindestbestand bleiben mit Bestand 0 stehen und kommen
 * wie sonst auch auf die Einkaufsliste; mit [shopEmpty] kommt alles Aufgebrauchte dorthin.
 */
fun applyCooked(d: CookbookData, uses: List<CookUse>, actions: Map<String, CookAction>, shopEmpty: Boolean, t: Long = now()): CookbookData {
    val replaced = HashMap<String, PantryItem>()
    val archive = HashSet<String>()
    val buy = mutableListOf<PantryItem>()
    for (u in uses) when (actions[u.item.id] ?: CookAction.NICHTS) {
        CookAction.NICHTS -> {}
        CookAction.WENIGER -> u.less?.let { replaced[it.id] = it; if (needsRestock(it)) buy += it }
        CookAction.LEER -> {
            if (u.item.count != null && u.item.minCount != null) u.item.copy(count = 0).let { replaced[it.id] = it; if (shopEmpty || needsRestock(it)) buy += it }
            else { archive += u.item.id; if (shopEmpty) buy += u.item }
        }
    }
    val pantry = d.pantry.map { p -> replaced[p.id]?.copy(updatedAt = t) ?: p }
    return d.copy(pantry = archiveItems(pantry, archive, t), shopping = d.shopping + shoppingFor(buy, d.shopping, t))
}
