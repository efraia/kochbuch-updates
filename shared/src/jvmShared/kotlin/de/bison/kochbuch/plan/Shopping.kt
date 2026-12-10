package de.bison.kochbuch.plan

import de.bison.kochbuch.data.CookbookData
import de.bison.kochbuch.data.Recipe
import de.bison.kochbuch.data.ShoppingItem
import de.bison.kochbuch.food.CATEGORIES
import de.bison.kochbuch.food.guessCategory
import java.time.LocalDate

private val UNIT = "(g|kg|mg|ml|l|cl|dl|el|tl|msp\\.?|prise[n]?|pck\\.?|päckchen|packung(en)?|dose[n]?|glas|gläser|becher|bund|stück|stk\\.?|scheibe[n]?|zehe[n]?|tasse[n]?|handvoll|kopf|köpfe|stange[n]?|zweig[e]?|blatt|blätter)"
private val AMOUNT_RE = Regex("^\\s*((?:\\d+[.,/]?\\d*|[½¼¾⅓⅔])(?:\\s*[-–]\\s*\\d+[.,]?\\d*)?\\s*(?:$UNIT\\b\\.?)?)\\s*(.*)$", RegexOption.IGNORE_CASE)

/** „200 g Mehl, gesiebt“ → („200 g“, „Mehl, gesiebt“). */
fun splitAmount(line: String): Pair<String, String> {
    val m = AMOUNT_RE.find(line.trim()) ?: return "" to line.trim()
    val amount = m.groupValues[1].trim()
    val rest = m.groupValues.last().trim()
    return if (rest.isEmpty()) "" to line.trim() else amount to rest
}

private fun norm(s: String) = ingredientCore(s).lowercase()

private fun isHeader(line: String) = line.trim().let { it.startsWith("—") || (it.endsWith(":") && it.length < 40) }

/** Zutaten eines Rezepts als Einkaufsposten; was im Vorrat oder schon auf der Liste steht, bleibt weg. */
fun missingForRecipe(r: Recipe, data: CookbookData, alreadyAdded: Collection<ShoppingItem> = emptyList()): List<ShoppingItem> {
    val pantry = data.livePantry
    val onList = (data.liveShopping.filter { !it.done } + alreadyAdded).map { norm(it.name) }.toMutableSet()
    return r.ingredients.filter { it.isNotBlank() && !isHeader(it) && inPantry(it, pantry) == null }.mapNotNull { line ->
        val (amount, name) = splitAmount(line)
        val key = norm(name)
        if (key.isBlank() || key in onList) return@mapNotNull null
        onList += key
        ShoppingItem(name = name, amount = amount, category = guessCategory(ingredientCore(line)), fromRecipe = r.title)
    }
}

/** Alles, was für die Rezepte der Woche fehlt. */
fun missingForWeek(data: CookbookData, monday: LocalDate): List<ShoppingItem> {
    val days = weekDays(monday).map { it.toString() }.toSet()
    val recipes = data.livePlan.filter { it.date in days }.sortedBy { it.date }.mapNotNull { data.recipe(it.recipeId) }.distinctBy { it.id }
    val out = mutableListOf<ShoppingItem>()
    for (r in recipes) out += missingForRecipe(r, data, out)
    return out
}

fun categoryOrder(c: String) = de.bison.kochbuch.food.ALL_CATEGORIES.indexOf(c).let { if (it < 0) 99 else it }

/** Für toSortedMap: unbekannte Kategorien nach Namen trennen, sonst gelten sie als gleich und Einträge verschwinden. */
val byCategory: Comparator<String> = compareBy<String>(::categoryOrder).thenBy { it }

fun shoppingAsText(items: List<ShoppingItem>): String = buildString {
    appendLine("Einkaufsliste")
    items.filter { !it.done }.groupBy { it.category }.toSortedMap(byCategory).forEach { (cat, list) ->
        appendLine(); appendLine(cat)
        list.forEach { appendLine("☐ " + listOf(it.amount, it.name).filter(String::isNotBlank).joinToString(" ")) }
    }
}.trimEnd()

private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

fun shoppingAsHtml(items: List<ShoppingItem>): String = buildString {
    append("""<!doctype html><html lang="de"><head><meta charset="utf-8"><title>Einkaufsliste</title>
<style>body{font-family:"Inter","Noto Sans",Arial,sans-serif;color:#222;max-width:900px;margin:auto;padding:16px}
h1{font-size:22px} h2{font-size:14px;text-transform:uppercase;letter-spacing:.05em;color:#B4532A;margin:18px 0 6px}
.cols{columns:2;column-gap:32px} .grp{break-inside:avoid} li{list-style:none;padding:4px 0;border-bottom:1px solid #eee;font-size:14px}
ul{padding:0;margin:0} .amt{color:#666;display:inline-block;min-width:70px} @media print{.noprint{display:none}}</style></head><body>
<p class="noprint"><button onclick="window.print()">Drucken</button></p><h1>Einkaufsliste</h1><div class="cols">""")
    items.filter { !it.done }.groupBy { it.category }.toSortedMap(byCategory).forEach { (cat, list) ->
        append("<div class=\"grp\"><h2>${esc(cat)}</h2><ul>")
        list.forEach { append("<li>☐ <span class=\"amt\">${esc(it.amount)}</span>${esc(it.name)}</li>") }
        append("</ul></div>")
    }
    append("</div></body></html>")
}
