package de.bison.kochbuch.plan

import de.bison.kochbuch.data.*
import de.bison.kochbuch.food.CATEGORIES
import de.bison.kochbuch.food.daysLeft
import de.bison.kochbuch.food.limitedByOpening
import de.bison.kochbuch.food.useBy
import de.bison.kochbuch.food.formatBestBefore
import de.bison.kochbuch.food.isPartialBestBefore
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.time.temporal.TemporalAdjusters
import java.util.Locale

val DE: Locale = Locale.GERMANY
private val dm = DateTimeFormatter.ofPattern("d.M.", DE)
private val dmy = DateTimeFormatter.ofPattern("d.M.yyyy", DE)

fun mondayOf(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
fun weekDays(monday: LocalDate) = (0L..6L).map { monday.plusDays(it) }
fun dayName(d: LocalDate) = d.dayOfWeek.getDisplayName(TextStyle.FULL, DE)
fun dayShort(d: LocalDate) = d.dayOfWeek.getDisplayName(TextStyle.SHORT, DE)
fun fmtDM(d: LocalDate): String = d.format(dm)
fun fmtDMY(d: LocalDate): String = d.format(dmy)
fun weekTitle(monday: LocalDate): String {
    val kw = monday.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR)
    return "KW $kw · ${fmtDM(monday)} – ${fmtDMY(monday.plusDays(6))}"
}

fun entryLabel(e: PlanEntry, data: CookbookData): String =
    data.recipe(e.recipeId)?.title ?: e.text.ifBlank { "?" }

fun entriesOfDay(data: CookbookData, day: LocalDate, slots: List<String>): List<PlanEntry> =
    data.livePlan.filter { it.date == day.toString() }
        .sortedWith(compareBy({ slots.indexOf(it.slot).let { i -> if (i < 0) 99 else i } }, { it.updatedAt }))

/** Normalisierter Zutatenname zum Abgleich mit dem Vorrat („200 g Mehl, gesiebt“ → „mehl“). */
fun ingredientCore(line: String): String {
    var s = line.lowercase().substringBefore(',').substringBefore('(').trim()
    s = s.replace(Regex("^[\\d.,/½¼¾⅓⅔\\-–\\s]+"), "")
    val units = listOf(
        "g", "kg", "mg", "ml", "l", "cl", "dl", "el", "tl", "msp", "msp.", "prise", "prisen", "pck.", "pck", "päckchen",
        "packung", "dose", "dosen", "glas", "gläser", "becher", "bund", "stück", "stk.", "stk", "scheibe", "scheiben",
        "zehe", "zehen", "tasse", "tassen", "handvoll", "etwas", "n.b.", "nach", "belieben", "große", "großer", "großes",
        "kleine", "kleiner", "kleines", "mittelgroße", "mittelgroßer", "frische", "frischer", "frisches", "getrocknete", "gehackte",
    )
    var words = s.split(Regex("\\s+")).filter { it.isNotBlank() }
    while (words.size > 1 && words.first().trimEnd('.') in units.map { it.trimEnd('.') }) words = words.drop(1)
    return words.joinToString(" ").trim()
}

private fun norm(s: String) = s.lowercase().replace("ä", "a").replace("ö", "o").replace("ü", "u").replace("ß", "ss")

/**
 * Steht die Zutat im Vorrat? Wortweiser Abgleich mit etwas Toleranz für Plural
 * (Zwiebel/Zwiebeln). Ein allgemeiner Begriff im Rezept („Mehl“) passt zu einem
 * spezielleren im Vorrat („Weizenmehl“), aber nicht umgekehrt („Kokosmilch“ ≠ „Milch“).
 */
fun inPantry(line: String, pantry: List<PantryItem>): PantryItem? {
    val coreWords = words(ingredientCore(line))
    if (coreWords.isEmpty()) return null
    return pantry.firstOrNull { p ->
        val pw = words(p.name)
        coreWords.any { c ->
            pw.any { w ->
                c == w || ((c.startsWith(w) || w.startsWith(c)) && kotlin.math.abs(c.length - w.length) <= 2 && minOf(c.length, w.length) >= 4) ||
                    ((c.length >= 4 || c == "ol") && w.endsWith(c))
            }
        }
    }
}

/** Kommt ein Wort der Zutat genau so im Namen des Vorrats vor? („Mehl“ in „Weizenmehl“ zählt nicht) */
fun namedExactly(line: String, p: PantryItem): Boolean = words(p.name).let { pw -> words(ingredientCore(line)).any { it in pw } }

private val STOP = setOf("und", "oder", "mit", "von", "fur", "zum", "zur", "der", "die", "das", "type", "dose", "glas",
    // Zubereitung sagt nichts über die Zutat: „gemahlener Zimt“ ist kein „Kreuzkümmel gemahlen“
    "pulver", "gemahlen", "gemahlene", "gemahlener", "gemahlenes", "getrocknet", "getrocknete", "getrockneter", "frisch", "frische", "frischer", "bio", "vegan", "vegane", "veganer")
private fun words(s: String) = norm(s).split(Regex("[^a-z0-9]+")).filter { (it.length >= 3 || it == "ol") && it !in STOP && it.any(Char::isLetter) }

data class ShoppingLine(val text: String, val recipes: List<String>, val have: PantryItem?)

/** Einkaufsliste aus allen Rezepten der Woche (gleiche Zeilen zusammengefasst). */
fun shoppingList(data: CookbookData, monday: LocalDate): List<ShoppingLine> {
    val days = weekDays(monday).map { it.toString() }.toSet()
    val lines = LinkedHashMap<String, Pair<String, MutableList<String>>>()
    for (e in data.livePlan.filter { it.date in days }.sortedBy { it.date }) {
        val r = data.recipe(e.recipeId) ?: continue
        for (ing in r.ingredients) {
            if (ing.isBlank() || ing.trim().startsWith("—")) continue
            val key = ing.trim().lowercase()
            lines.getOrPut(key) { ing.trim() to mutableListOf() }.second.add(r.title)
        }
    }
    val pantry = data.livePantry
    return lines.values.map { (t, rs) -> ShoppingLine(t, rs.distinct(), inPantry(t, pantry)) }
        .sortedBy { it.have != null }
}

fun planAsText(data: CookbookData, monday: LocalDate, slots: List<String>, withShopping: Boolean): String = buildString {
    appendLine("Wochenplan ${weekTitle(monday)}")
    appendLine()
    for (d in weekDays(monday)) {
        val es = entriesOfDay(data, d, slots)
        appendLine("${dayName(d)}, ${fmtDM(d)}")
        if (es.isEmpty()) appendLine("  –")
        for (e in es) appendLine("  ${e.slot}: ${entryLabel(e, data)}")
    }
    if (withShopping) {
        val list = shoppingList(data, monday)
        if (list.isNotEmpty()) {
            appendLine(); appendLine("Einkaufsliste")
            for (l in list) appendLine(if (l.have != null) "  ✓ ${l.text} (vorrätig)" else "  ☐ ${l.text}")
        }
    }
}.trimEnd()

private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")

/** Gemeinsames Druck-Stylesheet: ruhig, hell, Terrakotta als Akzent. */
private const val PRINT_CSS = """
:root { --accent: #B4532A; --ink: #1f1b18; --muted: #6b5f58; --line: #e6ddd6; --soft: #faf5f1; }
* { box-sizing: border-box; }
html { -webkit-print-color-adjust: exact; print-color-adjust: exact; }
body { font-family: "Inter", "Noto Sans", "DejaVu Sans", Arial, sans-serif; color: var(--ink); margin: 0; padding: 24px;
       font-size: 11pt; line-height: 1.45; }
h1, h2, h3 { font-family: "Fraunces", "Noto Serif", Georgia, "DejaVu Serif", serif; font-weight: 600; margin: 0; }
.kicker { color: var(--accent); font-size: 8.5pt; font-weight: 700; letter-spacing: .12em; text-transform: uppercase; margin-bottom: 4px; }
.muted { color: var(--muted); }
.box { display: inline-block; width: 10px; height: 10px; border: 1.3px solid var(--muted); border-radius: 2px;
       margin-right: 8px; vertical-align: -1px; flex: none; }
footer { margin-top: 18px; padding-top: 8px; border-top: 1px solid var(--line); color: var(--muted); font-size: 8.5pt;
         display: flex; justify-content: space-between; gap: 16px; }
.noprint { margin-bottom: 16px; }
.noprint button { font: inherit; padding: 8px 18px; border-radius: 999px; border: 0; background: var(--accent); color: #fff; cursor: pointer; }
@media print { .noprint { display: none; } body { padding: 0; } }
"""

private fun printedOn() = "Gedruckt am ${fmtDMY(LocalDate.now())} · Kochbuch"

fun planAsHtml(data: CookbookData, monday: LocalDate, slots: List<String>, withShopping: Boolean): String {
    val days = weekDays(monday)
    val usedSlots = (slots + data.livePlan.map { it.slot }).distinct().filter { s ->
        days.any { d -> entriesOfDay(data, d, slots).any { it.slot == s } }
    }.ifEmpty { slots }
    val kw = monday.get(java.time.temporal.IsoFields.WEEK_OF_WEEK_BASED_YEAR)
    val today = LocalDate.now()
    val sb = StringBuilder()
    sb.append("""<!doctype html><html lang="de"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>Wochenplan KW $kw</title><style>$PRINT_CSS
@page { size: A4 landscape; margin: 11mm 12mm; }
header { display: flex; align-items: flex-end; justify-content: space-between; margin-bottom: 14px; }
header h1 { font-size: 24pt; line-height: 1.1; }
header .range { font-size: 11pt; }
table { border-collapse: separate; border-spacing: 4px; width: calc(100% + 8px); margin: 0 -4px; table-layout: fixed; }
th { text-align: left; font-weight: 600; font-size: 10pt; padding: 6px 8px; border-bottom: 2px solid var(--accent); }
th small { display: block; font-weight: 400; color: var(--muted); font-size: 8.5pt; }
th.today { color: var(--accent); }
th.slot, td.slot { width: 74px; border: 0; }
td.slot { color: var(--accent); font-size: 8pt; font-weight: 700; letter-spacing: .08em; text-transform: uppercase; padding: 8px 4px; vertical-align: top; }
td.cell { background: var(--soft); border-radius: 6px; padding: 7px 8px; vertical-align: top; font-size: 9.5pt; height: 46px; }
td.cell div + div { margin-top: 5px; padding-top: 5px; border-top: 1px dashed var(--line); }
td.empty { background: transparent; border: 1px dashed var(--line); }
section.shop { margin-top: 18px; break-inside: avoid; }
section.shop h2 { font-size: 14pt; margin-bottom: 8px; }
ul.shop { columns: 4; column-gap: 22px; padding: 0; margin: 0; list-style: none; font-size: 9.5pt; }
ul.shop li { break-inside: avoid; display: flex; align-items: baseline; padding: 3px 0; border-bottom: 1px solid var(--line); }
p.have { font-size: 8.5pt; margin: 10px 0 0; }
</style></head><body>
<p class="noprint"><button onclick="window.print()">Drucken</button></p>
<header><div><div class="kicker">Wochenplan</div><h1>Kalenderwoche $kw</h1></div>
<div class="range muted">${fmtDM(monday)} – ${fmtDMY(monday.plusDays(6))}</div></header>
<table><thead><tr><th class="slot"></th>""")
    for (d in days) sb.append("<th${if (d == today) " class=\"today\"" else ""}>${esc(dayName(d))}<small>${fmtDM(d)}</small></th>")
    sb.append("</tr></thead><tbody>")
    for (s in usedSlots) {
        sb.append("<tr><td class=\"slot\">${esc(s)}</td>")
        for (d in days) {
            val es = entriesOfDay(data, d, slots).filter { it.slot == s }
            if (es.isEmpty()) sb.append("<td class=\"cell empty\"></td>")
            else { sb.append("<td class=\"cell\">"); es.forEach { sb.append("<div>${esc(entryLabel(it, data))}</div>") }; sb.append("</td>") }
        }
        sb.append("</tr>")
    }
    sb.append("</tbody></table>")
    if (withShopping) {
        val list = shoppingList(data, monday)
        val need = list.filter { it.have == null }
        val have = list.filter { it.have != null }
        if (list.isNotEmpty()) {
            sb.append("<section class=\"shop\"><div class=\"kicker\">Für diese Woche</div><h2>Einkaufsliste</h2>")
            if (need.isNotEmpty()) {
                sb.append("<ul class=\"shop\">")
                need.forEach { sb.append("<li><span class=\"box\"></span>${esc(it.text)}</li>") }
                sb.append("</ul>")
            } else sb.append("<p class=\"muted\">Alles da – nichts einzukaufen.</p>")
            if (have.isNotEmpty()) sb.append("<p class=\"have muted\"><strong>Schon im Vorrat:</strong> ${have.joinToString(" · ") { esc(it.text) }}</p>")
            sb.append("</section>")
        }
    }
    sb.append("<footer><span>${esc(weekTitle(monday))}</span><span>${printedOn()}</span></footer></body></html>")
    return sb.toString()
}

fun recipeAsText(r: Recipe): String = buildString {
    appendLine(r.title)
    val meta = listOfNotNull(r.servings.ifBlank { null }?.let { "Portionen: $it" }, r.timeMinutes?.let { "Zeit: $it min" })
    if (meta.isNotEmpty()) appendLine(meta.joinToString(" · "))
    if (r.ingredients.isNotEmpty()) {
        appendLine(); appendLine("Zutaten:")
        r.ingredients.forEach { appendLine("- $it") }
    }
    if (r.steps.isNotBlank()) { appendLine(); appendLine("Zubereitung:"); appendLine(r.steps) }
    if (r.notes.isNotBlank()) { appendLine(); appendLine(r.notes) }
    if (r.sourceUrl.isNotBlank()) { appendLine(); appendLine("Quelle: ${r.sourceUrl}") }
}.trimEnd()

private fun isIngredientHeader(line: String) = line.trim().let { it.startsWith("—") || (it.endsWith(":") && it.length < 40) }

/** Rezept als druckfertige HTML-Seite (A4 hoch); [photoJpeg] wird als Titelbild eingebettet. */
fun recipeAsHtml(r: Recipe, photoJpeg: ByteArray? = null): String = buildString {
    append("""<!doctype html><html lang="de"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>${esc(r.title)}</title><style>$PRINT_CSS
@page { size: A4; margin: 14mm 15mm; }
body { max-width: 820px; margin: 0 auto; }
.photo { width: 100%; height: 62mm; object-fit: cover; border-radius: 10px; display: block; margin-bottom: 16px; }
h1 { font-size: 26pt; line-height: 1.1; margin-bottom: 8px; }
.meta { display: flex; flex-wrap: wrap; gap: 6px 18px; color: var(--muted); font-size: 9.5pt; margin-bottom: 18px; }
.meta b { color: var(--ink); font-weight: 600; }
.cols { display: grid; grid-template-columns: 34% 1fr; gap: 26px; align-items: start; }
aside { background: var(--soft); border-radius: 10px; padding: 14px 16px; box-decoration-break: clone; -webkit-box-decoration-break: clone; }
h2 { font-size: 14pt; margin-bottom: 10px; }
h3 { font-family: inherit; font-size: 8.5pt; color: var(--accent); font-weight: 700; letter-spacing: .1em; text-transform: uppercase; margin: 14px 0 6px; }
aside h3:first-of-type { margin-top: 4px; }
aside ul { list-style: none; padding: 0; margin: 0; font-size: 10pt; }
aside li { display: flex; align-items: baseline; padding: 4px 0; border-bottom: 1px solid var(--line); }
aside li:last-child { border-bottom: 0; }
ol { list-style: none; padding: 0; margin: 0; }
ol li { display: flex; gap: 12px; margin-bottom: 11px; break-inside: avoid; }
ol li .n { flex: none; width: 22px; height: 22px; border-radius: 50%; background: var(--accent); color: #fff; font-size: 9pt; font-weight: 700;
           display: flex; align-items: center; justify-content: center; margin-top: 1px; }
.notes { margin-top: 16px; border-left: 3px solid var(--accent); padding: 4px 0 4px 12px; white-space: pre-wrap; font-size: 10pt; break-inside: avoid; }
@media (max-width: 600px) { .cols { grid-template-columns: 1fr; } }
</style></head><body>
<p class="noprint"><button onclick="window.print()">Drucken</button></p>
""")
    if (photoJpeg != null) append("<img class=\"photo\" alt=\"\" src=\"data:image/jpeg;base64,${java.util.Base64.getEncoder().encodeToString(photoJpeg)}\">")
    if (r.tags.isNotEmpty()) append("<div class=\"kicker\">${r.tags.joinToString(" · ") { esc(it) }}</div>")
    append("<h1>${esc(r.title)}</h1>")
    val meta = listOfNotNull(
        r.timeMinutes?.let { "<span><b>$it min</b> Zeit</span>" },
        r.servings.ifBlank { null }?.let { "<span><b>${esc(it)}</b> Portionen</span>" },
        r.ingredients.count { !isIngredientHeader(it) }.takeIf { it > 0 }?.let { "<span><b>$it</b> Zutaten</span>" },
    )
    if (meta.isNotEmpty()) append("<div class=\"meta\">${meta.joinToString("")}</div>")
    append("<div class=\"cols\">")
    append("<aside><h2>Zutaten</h2>")
    if (r.ingredients.isEmpty()) append("<p class=\"muted\">Keine Zutaten eingetragen.</p>")
    var open = false
    for (line in r.ingredients) {
        if (isIngredientHeader(line)) {
            if (open) { append("</ul>"); open = false }
            append("<h3>${esc(line.trim('—', ' ', ':'))}</h3>")
        } else {
            if (!open) { append("<ul>"); open = true }
            append("<li><span class=\"box\"></span>${esc(line)}</li>")
        }
    }
    if (open) append("</ul>")
    append("</aside><section><h2>Zubereitung</h2>")
    val steps = de.bison.kochbuch.ui.cookSteps(r.steps)
    if (steps.isEmpty()) append("<p class=\"muted\">Noch keine Zubereitung eingetragen.</p>")
    var section: String? = null
    var olOpen = false
    for (s in steps) {
        if (s.section != section) {
            if (olOpen) { append("</ol>"); olOpen = false }
            section = s.section
            if (section != null) append("<h3>${esc(section)}</h3>")
        }
        if (!olOpen) { append("<ol>"); olOpen = true }
        append("<li><span class=\"n\">${s.number}</span><span>${esc(s.text)}</span></li>")
    }
    if (olOpen) append("</ol>")
    if (r.notes.isNotBlank()) append("<div class=\"notes\">${esc(r.notes)}</div>")
    append("</section></div>")
    val source = r.sourceUrl.takeIf { it.isNotBlank() }?.let { "Quelle: ${esc(it.removePrefix("https://").removePrefix("http://").removePrefix("www."))}" } ?: ""
    append("<footer><span>$source</span><span>${printedOn()}</span></footer></body></html>")
}

/**
 * Inhalt der Lagerorte zum Aufhängen: je Ort eine A4-Seite, nach Kategorie gruppiert und
 * innerhalb nach „haltbar bis“ sortiert; unten freie Zeilen zum Nachtragen. Leerer Ort = „Ohne Lagerort“.
 */
fun pantryAsHtml(items: List<PantryItem>, places: List<String>): String = buildString {
    val today = LocalDate.now()
    append("""<!doctype html><html lang="de"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width, initial-scale=1">
<title>Vorrat</title><style>$PRINT_CSS
@page { size: A4; margin: 14mm 15mm; }
section.place { break-after: page; }
section.place:last-of-type { break-after: auto; }
header { display: flex; align-items: flex-end; justify-content: space-between; border-bottom: 2px solid var(--accent); padding-bottom: 8px; margin-bottom: 6px; }
header h1 { font-size: 28pt; line-height: 1.05; }
header .count { font-size: 10pt; }
table { width: 100%; border-collapse: collapse; font-size: 10.5pt; }
th { text-align: left; font-size: 8pt; color: var(--muted); font-weight: 600; letter-spacing: .06em; text-transform: uppercase; padding: 8px 6px 4px; }
td { padding: 7px 6px; border-bottom: 1px solid var(--line); vertical-align: baseline; }
td.amount, th.amount { width: 22%; }
td.date, th.date { width: 26%; }
tr.cat td { border-bottom: 0; padding-top: 14px; color: var(--accent); font-size: 8.5pt; font-weight: 700; letter-spacing: .1em; text-transform: uppercase; }
tr.soon td.date { color: #b3261e; font-weight: 700; }
.open { display: inline-block; font-size: 8pt; color: var(--muted); border: 1px solid var(--line); border-radius: 999px; padding: 0 7px; margin-left: 6px; }
tr.blank td { height: 30px; }
.empty { color: var(--muted); padding: 20px 0; }
</style></head><body>
<p class="noprint"><button onclick="window.print()">Drucken</button></p>
""")
    for (place in places) {
        val inPlace = items.filter { it.location.trim().equals(place.trim(), ignoreCase = true) }
        val title = place.ifBlank { "Ohne Lagerort" }
        append("<section class=\"place\"><header><div><div class=\"kicker\">Vorrat · Stand ${fmtDMY(today)}</div><h1>${esc(title)}</h1></div>")
        append("<div class=\"count muted\">${inPlace.size} Lebensmittel</div></header>")
        if (inPlace.isEmpty()) append("<p class=\"empty\">Hier ist gerade nichts eingetragen.</p>")
        append("<table><thead><tr><th>Lebensmittel</th><th class=\"amount\">Menge</th><th class=\"date\">Haltbar bis</th></tr></thead><tbody>")
        val byCat = inPlace.groupBy { it.category }.toSortedMap(byCategory)
        for ((cat, list) in byCat) {
            if (byCat.size > 1) append("<tr class=\"cat\"><td colspan=\"3\">${esc(cat)}</td></tr>")
            for (p in list.sortedWith(compareBy({ it.useBy() ?: LocalDate.MAX }, { it.name.lowercase() }))) {
                val useBy = p.useBy()
                val left = p.daysLeft(today)
                val soon = left != null && left <= 3
                val date = when {
                    useBy == null -> ""
                    p.limitedByOpening() -> "${fmtDMY(useBy)} (offen)"
                    isPartialBestBefore(p.bestBefore) -> formatBestBefore(p.bestBefore)
                    else -> fmtDMY(useBy)
                }
                val open = if (p.openedAt.isNotBlank()) "<span class=\"open\">geöffnet ${runCatching { fmtDM(LocalDate.parse(p.openedAt)) }.getOrDefault("")}</span>" else ""
                append("<tr${if (soon) " class=\"soon\"" else ""}><td><span class=\"box\"></span>${esc(p.name)}$open</td>")
                append("<td class=\"amount\">${esc(p.amount)}</td><td class=\"date\">${if (soon) "! " else ""}${esc(date)}</td></tr>")
            }
        }
        repeat(if (inPlace.size < 18) 6 else 3) { append("<tr class=\"blank\"><td><span class=\"box\"></span></td><td></td><td></td></tr>") }
        append("</tbody></table><footer><span>! = innerhalb von 3 Tagen aufbrauchen</span><span>${printedOn()}</span></footer></section>")
    }
    append("</body></html>")
}
