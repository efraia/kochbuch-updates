package de.bison.kochbuch.data

import de.bison.kochbuch.food.*
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/*
 * Mehrere Packungen desselben Artikels: jede ist ein eigener Vorratseintrag mit eigenem MHD und Öffnungsdatum,
 * angezeigt werden sie als ein Stapel. Gleiche Regeln wie web/public/logic.js.
 */

/** Gleicher Artikel? Derselbe Barcode oder derselbe Name samt Marke. */
fun samePack(a: PantryItem, b: PantryItem): Boolean = a.id == b.id || (a.barcode.isNotBlank() && a.barcode == b.barcode) ||
    (a.name.trim().equals(b.name.trim(), true) && a.brand.trim().equals(b.brand.trim(), true))

/** Frühestes Datum zuerst, ohne Datum danach, Leeres (Bestand 0) zum Schluss. */
private val packOrder = compareBy<PantryItem>({ it.count == 0 }, { it.useBy() ?: LocalDate.MAX }, { it.openedAt.isBlank() })

/** Alle Packungen aus [items], die zu [p] gehören. */
fun packsOf(p: PantryItem, items: List<PantryItem>): List<PantryItem> {
    var found = items.filter { !it.deleted && samePack(it, p) }
    while (true) {
        val more = items.filter { i -> !i.deleted && (samePack(i, p) || found.any { samePack(it, i) }) }
        if (more.size == found.size) return found.sortedWith(packOrder)
        found = more
    }
}

fun stacksOf(items: List<PantryItem>): List<List<PantryItem>> {
    val seen = HashSet<String>()
    return items.mapNotNull { p -> if (p.id in seen) null else packsOf(p, items).also { s -> s.forEach { seen += it.id } } }
}

fun packCount(packs: List<PantryItem>): Int = packs.sumOf { it.count ?: 1 }

/** Unter dem Mindestbestand? Es zählen alle Packungen des Artikels zusammen, egal wo sie liegen. */
fun needsRestock(p: PantryItem, pantry: List<PantryItem>): Boolean {
    val packs = packsOf(p, pantry.filter { it.id != p.id }) + p
    val min = packs.mapNotNull { if (it.count != null) it.minCount else null }.maxOrNull() ?: return false
    return packCount(packs) < min
}

/** Vorlage für eine weitere Packung: ohne MHD und Öffnung. Ein Artikel mit Bestand 0 wird stattdessen wieder aufgefüllt. */
fun newPack(p: PantryItem, packs: List<PantryItem>): PantryItem {
    packs.firstOrNull { it.count == 0 }?.let { return it.copy(count = 1, bestBefore = "", openedAt = "", openDays = null, boughtAt = "") }
    return p.copy(
        id = newId(), bestBefore = "", openedAt = "", openDays = null, boughtAt = "", note = "", deleted = false, archivedAt = null,
        count = if (p.count != null) 1 else null,
        // eine angebrochene Packung kann schon weniger enthalten
        amount = packs.firstOrNull { it.openedAt.isBlank() && it.amount.isNotBlank() }?.amount ?: p.amount,
        photo = p.photo.ifBlank { packs.firstOrNull { it.photo.isNotBlank() }?.photo ?: "" },
    )
}

const val MAX_SPLIT = 24

/** „3 Stück“ → drei einzelne Packungen. Geöffnet ist davon nur die erste. */
fun splitPacks(p: PantryItem): List<PantryItem> {
    val n = p.count?.takeIf { it in 2..MAX_SPLIT } ?: return listOf(p)
    return List(n) { i -> if (i == 0) p.copy(count = 1) else p.copy(id = newId(), count = 1, openedAt = "", openDays = null, note = "") }
}

/** Packung heute öffnen; bei mehreren Stück wird eine herausgenommen. */
fun openPack(p: PantryItem, today: LocalDate = LocalDate.now()): List<PantryItem> {
    val open = p.copy(openedAt = today.toString(), openDays = defaultOpenDays(p.name, p.category))
    val n = p.count ?: return listOf(open)
    return if (n > 1) listOf(p.copy(count = n - 1), open.copy(id = newId(), count = 1)) else listOf(open)
}

/**
 * Packung leer: ins Archiv. Gibt es keine weitere, bleibt sie mit [keepEmpty] mit Bestand 0 stehen.
 * Auf die Einkaufsliste kommt sie mit [shop] oder wenn der Mindestbestand unterschritten ist.
 */
fun usedUp(d: CookbookData, p: PantryItem, keepEmpty: Boolean, shop: Boolean, t: Long = now()): CookbookData {
    val others = packsOf(p, d.pantry.filter { it.id != p.id && !it.deleted }).any { it.count != 0 }
    val empty = p.copy(count = 0)
    val pantry = if (keepEmpty && !others) d.pantry.map { if (it.id == p.id) empty.copy(updatedAt = t) else it } else archiveItems(d.pantry, setOf(p.id), t)
    val low = (others || keepEmpty) && needsRestock(if (p.count != null) empty else empty.copy(minCount = null), pantry.filter { !it.deleted })
    return d.copy(pantry = pantry, shopping = if (shop || low) d.shopping + shoppingFor(listOf(p), d.shopping, t) else d.shopping)
}

private val packDay = DateTimeFormatter.ofPattern("dd.MM.yyyy")

/** „Geöffnet am 08.12.2026“, „Verschlossen“, „3 Stück, verschlossen“ */
fun packTitle(p: PantryItem): String {
    val n = p.count
    val opened = runCatching { LocalDate.parse(p.openedAt) }.getOrNull()
    val state = when {
        n == 0 -> return "Leer"
        opened != null -> "Geöffnet am ${opened.format(packDay)}"
        isHouseholdCategory(p.category) -> return "${n ?: 1} Stück"
        else -> "Verschlossen"
    }
    return if (n != null && n > 1) "$n Stück, ${state.replaceFirstChar { it.lowercase() }}" else state
}

/** „MHD 24.12.2026 · noch 14 Tage“ bzw. „aufbrauchen bis 11.12.2026 · noch 1 Tag“ */
fun packDetail(p: PantryItem, today: LocalDate = LocalDate.now()): String {
    val until = p.useBy() ?: return if (isHouseholdCategory(p.category)) "" else "ohne MHD"
    val left = p.daysLeft(today) ?: 0
    val date = if (p.limitedByOpening()) "aufbrauchen bis ${until.format(packDay)}"
        else "MHD " + if (isPartialBestBefore(p.bestBefore)) formatBestBefore(p.bestBefore) else until.format(packDay)
    return date + " · " + when {
        left < 0 -> "seit ${-left} ${if (left == -1L) "Tag" else "Tagen"} abgelaufen"
        left == 0L -> "heute"
        else -> "noch $left ${if (left == 1L) "Tag" else "Tage"}"
    }
}
