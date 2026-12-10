package de.bison.kochbuch.plan

import de.bison.kochbuch.data.*
import de.bison.kochbuch.food.formatAmount
import de.bison.kochbuch.food.parseQuantity
import de.bison.kochbuch.food.quantityIn
import de.bison.kochbuch.food.useBy

/** Was nach dem Kochen mit einem Vorrat passiert. */
enum class CookAction { NICHTS, WENIGER, LEER }

/**
 * Eine Packung, die zu Zutaten des Rezepts passt. [less] ist der Stand nach dem Abziehen (Menge oder Bestand), null wenn
 * sich das nicht ausrechnen lässt. [empties]: reicht nicht, der Rest kommt aus der nächsten Packung.
 * [pack] beschreibt die Packung, wenn es mehrere gibt.
 */
data class CookUse(val item: PantryItem, val lines: List<String>, val less: PantryItem?, val empties: Boolean = false, val pack: String = "") {
    private val byCount get() = less != null && less.count != item.count
    /** „Noch 300 g“ bzw. „Eins weniger (noch 2)“ */
    val lessLabel: String get() = less?.let { if (byCount) "Eins weniger (noch ${it.count})" else "Noch ${it.amount}" } ?: ""
    /** Nur ausgerechnete Mengen eindeutiger Treffer sind vorausgewählt; alles andere entscheidet man selbst. */
    val suggested: CookAction get() = when {
        !lines.all { namedExactly(it, item) } -> CookAction.NICHTS
        empties -> CookAction.LEER
        less != null && !byCount -> CookAction.WENIGER
        else -> CookAction.NICHTS
    }
}

/** Angebrochenes zuerst, dann das früheste Datum. */
private val cookOrder = compareBy<PantryItem>({ it.openedAt.isBlank() }, { it.useBy() ?: java.time.LocalDate.MAX })

/** Alle Vorräte, die zum Rezept passen – jeder Artikel einmal, auch wenn er in mehreren Zeilen vorkommt. */
fun cookUses(r: Recipe, pantry: List<PantryItem>): List<CookUse> {
    val stock = pantry.filter { !it.deleted && it.count != 0 }
    val byStack = LinkedHashMap<List<PantryItem>, MutableList<String>>()
    for (line in r.ingredients) {
        if (line.isBlank() || isSectionLine(line)) continue
        inPantry(line, stock)?.let { byStack.getOrPut(packsOf(it, stock).sortedWith(cookOrder)) { mutableListOf() } += line }
    }
    return byStack.flatMap { (packs, lines) -> usesOf(packs, lines) }
}

private fun isSectionLine(line: String) = line.trim().let { it.startsWith("—") || (it.endsWith(":") && it.length < 40) }

private fun usesOf(packs: List<PantryItem>, lines: List<String>): List<CookUse> {
    val out = mutableListOf<CookUse>()
    var share = 1.0 // Anteil der Rezeptmenge, der noch fehlt
    for ((i, p) in packs.withIndex()) {
        val label = if (packs.size > 1) packTitle(p) + " · " + packDetail(p) else ""
        val n = p.count
        if (n != null && (n > 1 || packs.size == 1)) return out + CookUse(p, lines, p.copy(count = n - 1), pack = label)
        val have = parseQuantity(p.amount)?.takeIf { it.name.isBlank() && it.unit in setOf("g", "ml", "stück", "el", "tl") }
        // Zeilen ohne umrechenbare Menge: dann lieber gar nicht rechnen als zu wenig abziehen
        val total = have?.let { h -> lines.map { quantityIn(it, h.unit) }.takeIf { l -> l.all { it != null } }?.sumOf { it ?: 0.0 } }
        if (have == null || total == null || total <= 0) return out + CookUse(p, lines, null, pack = label)
        val left = have.value - total * share
        if (left >= (if (have.unit == "el" || have.unit == "tl") 0.25 else 0.5)) return out + CookUse(p, lines, p.copy(amount = formatAmount(left, have.unit)), pack = label)
        out += CookUse(p, lines, null, empties = i < packs.lastIndex, pack = label)
        share -= have.value / total
        if (share < 0.001) break
    }
    return out
}

/**
 * Nach dem Kochen: Mengen abziehen, Leeres ins Archiv. Artikel mit Mindestbestand bleiben mit Bestand 0 stehen und kommen
 * wie sonst auch auf die Einkaufsliste; mit [shopEmpty] kommt alles Aufgebrauchte dorthin.
 */
fun applyCooked(d: CookbookData, uses: List<CookUse>, actions: Map<String, CookAction>, shopEmpty: Boolean, t: Long = now()): CookbookData {
    var out = d
    for (u in uses) when (actions[u.item.id] ?: CookAction.NICHTS) {
        CookAction.NICHTS -> {}
        CookAction.WENIGER -> u.less?.let { less ->
            out = out.copy(pantry = out.pantry.map { if (it.id == less.id) less.copy(updatedAt = t) else it })
            if (needsRestock(less, out.livePantry)) out = out.copy(shopping = out.shopping + shoppingFor(listOf(less), out.shopping, t))
        }
        CookAction.LEER -> out = usedUp(out, u.item, keepEmpty = u.item.count != null && u.item.minCount != null, shop = shopEmpty, t = t)
    }
    return out
}
