package de.bison.kochbuch.data

/**
 * Führt zwei Stände zusammen: pro Eintrag (gleiche id) gewinnt die jüngere Änderung.
 * Gelöschte Einträge bleiben als „Grabstein“ (deleted = true) erhalten, damit eine
 * Löschung auf dem anderen Gerät nicht wieder auftaucht. Bei exakt gleichem
 * Zeitstempel gewinnt die Löschung, sonst der entfernte Stand (deterministisch).
 */
fun <T : Synced> mergeLists(local: List<T>, remote: List<T>): List<T> {
    val result = LinkedHashMap<String, T>()
    for (r in remote) result[r.id] = r
    for (l in local) {
        val r = result[l.id]
        result[l.id] = when {
            r == null -> l
            l.updatedAt > r.updatedAt -> l
            l.updatedAt < r.updatedAt -> r
            l.deleted && !r.deleted -> l
            else -> r
        }
    }
    return result.values.toList()
}

/** Eine ältere App-Version schreibt Archiviertes ohne das Archiv-Feld zurück: bei gleichem Zeitstempel gilt der eigene Stand. */
private fun keepArchived(merged: List<PantryItem>, local: List<PantryItem>): List<PantryItem> {
    val mine = local.filter { it.deleted && it.archivedAt != null }.associateBy { it.id }
    return merged.map { p -> mine[p.id]?.takeIf { p.deleted && p.archivedAt == null && p.updatedAt == it.updatedAt } ?: p }
}

fun merge(local: CookbookData, remote: CookbookData): CookbookData = CookbookData(
    format = maxOf(local.format, remote.format),
    recipes = mergeLists(local.recipes, remote.recipes).sortedBy { it.createdAt },
    pantry = keepArchived(mergeLists(local.pantry, remote.pantry), local.pantry),
    plan = mergeLists(local.plan, remote.plan),
    shopping = mergeLists(local.shopping, remote.shopping),
    receiptNames = mergeLists(local.receiptNames, remote.receiptNames),
    receipts = mergeLists(local.receipts, remote.receipts),
)
