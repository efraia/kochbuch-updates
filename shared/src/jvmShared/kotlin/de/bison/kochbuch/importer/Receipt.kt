package de.bison.kochbuch.importer

import de.bison.kochbuch.data.*
import de.bison.kochbuch.food.*

/*
 * Digitaler REWE-Kassenbon (eBon-PDF) → Einkaufsliste abhaken und Vorrat füllen.
 * Alles passiert auf dem Gerät. Gleiche Regeln wie web/public/bon.js.
 */

/** Ein gekaufter Artikel; [raw] ist die Abkürzung auf dem Bon, [weight] z. B. „792 g“. */
data class ReceiptLine(val raw: String, val cents: Int, val qty: Int = 1, val weight: String = "")

/** [checked]: die gelesenen Zeilen ergeben genau die Bon-Summe, es fehlt also nichts. */
data class Receipt(val id: String, val shop: String, val place: String, val date: String, val sum: Int, val lines: List<ReceiptLine>, val checked: Boolean)

private val ITEM = Regex("""^(.+?)\s+(-?\d{1,4},\d{2})\s*[A-Z]{1,2}(?:\s*\*)?$""")
private val QTY = Regex("""^(\d{1,3})\s*Stk\.?\s*x""", RegexOption.IGNORE_CASE)
private val WEIGHT = Regex("""(\d{1,3},\d{1,3})\s*kg""", RegexOption.IGNORE_CASE)
private val SUM = Regex("""^SUMME\s+(?:EUR\s*)?(-?\d+,\d{2})""")
private val CITY = Regex("""\b\d{5}\s+(\p{L}[\p{L} .\-/]*\p{L})""")
private val STAMP = Regex("""(\d{2})\.(\d{2})\.(\d{4})\s+(\d{2}:\d{2})\s+Bon-Nr\.?:\s*(\d+)""")
private val DAY = Regex("""(\d{2})\.(\d{2})\.(\d{4})""")
private val DEPOSIT = Regex("""^(PFAND|LEERG)""", RegexOption.IGNORE_CASE)
private val BAG = Regex("""TRAGETA|PAPIERTASCHE|EINKAUFSTASCHE""", RegexOption.IGNORE_CASE)

private fun cents(s: String) = s.replace(",", "").toInt()

/** Text eines REWE-eBons lesen; null, wenn es keiner ist. */
fun parseReceipt(text: String): Receipt? {
    if (!text.contains("REWE", ignoreCase = true) && !text.contains("R E W E")) return null
    val all = text.lines().map { it.replace(' ', ' ').trim() }
    val end = all.indexOfFirst { SUM.containsMatchIn(it) }
    if (end < 0) return null
    val sum = cents(SUM.find(all[end])!!.groupValues[1])
    val start = all.take(end).indexOfFirst { it == "EUR" }
    val out = mutableListOf<ReceiptLine>()
    var total = 0
    var open = false // gehört eine Mengenzeile zum letzten Artikel?
    for (l in all.subList(start + 1, end)) {
        val m = ITEM.find(l)
        if (m != null) {
            val c = cents(m.groupValues[2]); total += c
            val raw = m.groupValues[1].replace(Regex("\\s+"), " ")
            open = c > 0 && !DEPOSIT.containsMatchIn(raw)
            if (open) out += ReceiptLine(raw, c)
        } else if (open) {
            val last = out.last()
            QTY.find(l)?.let { out[out.lastIndex] = last.copy(qty = it.groupValues[1].toInt().coerceAtLeast(1)) }
                ?: WEIGHT.find(l)?.let {
                    val g = Math.round(it.groupValues[1].replace(',', '.').toDouble() * 1000)
                    out[out.lastIndex] = last.copy(weight = if (g >= 1000) "${(g / 10 / 100.0).toString().replace('.', ',').removeSuffix(",0")} kg" else "$g g")
                }
        }
    }
    if (out.isEmpty()) return null
    val rest = all.drop(end).joinToString("\n")
    val stamp = STAMP.find(rest)
    val date = (stamp ?: DAY.find(rest))?.groupValues?.let { "${it[3]}-${it[2]}-${it[1]}" } ?: ""
    fun no(key: String) = Regex("$key:\\s*(\\d+)").find(rest)?.groupValues?.get(1) ?: ""
    val place = all.take(maxOf(start, 0)).firstNotNullOfOrNull { CITY.find(it) }?.groupValues?.get(1) ?: ""
    // Dieselbe Ware mehrmals einzeln gescannt
    val lines = out.groupBy { if (it.weight.isEmpty()) it.raw else it.raw + it.weight + it.cents }.values
        .map { g -> g[0].copy(cents = g.sumOf { it.cents }, qty = g.sumOf { it.qty }) }
    return Receipt("rewe:" + listOf(no("Markt"), date, stamp?.groupValues?.get(4) ?: "", no("Kasse"), stamp?.groupValues?.get(5) ?: "$sum").joinToString(":"),
        "REWE", place, date, sum, lines, total == sum)
}

// ------------------------------------------------------------------ Bon-Abkürzung ↔ Artikel

private fun fold(s: String) = s.lowercase().replace("ä", "a").replace("ö", "o").replace("ü", "u").replace("ß", "ss")
    .replace("ae", "a").replace("oe", "o").replace("ue", "u")
private val NOISE = setOf("bio", "rewe", "beste", "wahl", "frisch", "und", "mit", "der", "die", "das", "dose", "glas", "gew", "stk")
private fun tokens(s: String) = fold(s).substringBefore('(').split(Regex("[^a-z]+")).filter { it.length >= 3 && it !in NOISE }
private fun alike(a: String, b: String) = a == b || ((a.startsWith(b) || b.startsWith(a)) && kotlin.math.abs(a.length - b.length) <= 2 && minOf(a.length, b.length) >= 4)
private val FOOD_WORDS by lazy {
    STAPLES.map { tokens(it.name) }.filter { it.size == 1 }.map { it[0] }.toSet() + setOf("pizza", "suppe", "salat", "toast", "saft", "chips", "kuchen", "sosse")
}

/**
 * Wie gut passt der Bon-Text zum Namen (0 = gar nicht, 1 = jedes Wort)? „WEIZENMEHL“ passt zu „Mehl“, aber „PIZZA SALAMI“
 * nicht zu „Salami“. REWE kürzt auf 16 Zeichen, deshalb darf ein abgeschnittenes Wort den Anfang des Namens bilden.
 */
fun receiptMatch(raw: String, name: String): Double {
    val rw = tokens(raw); val nw = tokens(name)
    if (rw.isEmpty() || nw.isEmpty()) return 0.0
    fun cut(r: String) = r.length >= 5 && (fold("$raw ").contains("$r.") || (raw.length >= 15 && fold(raw).endsWith(r)))
    fun hit(r: String, w: String) = alike(r, w) || (w.length >= 4 && r.endsWith(w)) || (cut(r) && w.startsWith(r))
    if (rw.any { r -> nw.none { hit(r, it) } && FOOD_WORDS.any { alike(r, it) } }) return 0.0
    return nw.count { w -> rw.any { hit(it, w) } }.toDouble() / nw.size
}

/** „KAESEAUFSCHNITT“ → „Käseaufschnitt“ */
fun receiptName(raw: String): String {
    val t = raw.replace(Regex("^(JA ?!|JA|TK) ", RegexOption.IGNORE_CASE), "").replace(Regex(" (GEW\\.?|KLA)$", RegexOption.IGNORE_CASE), "").trim()
    STAPLES.firstOrNull { fold(it.name) == fold(t) }?.let { return it.name }
    return t.lowercase().replace("ae", "ä").replace("oe", "ö").replace(Regex("(?<![aegq])ue(?=[bcdfghklmnprstz])"), "ü")
        .replace(Regex("(?<![\\p{L}\\d])\\p{L}")) { it.value.uppercase() }
}

/** Stichwörter für Bon-Namen, die in der Grundliste nicht vorkommen; die erste passende Zeile gilt. */
private val HINTS = listOf(
    "Tiefkühl" to "pizza,tiefk,pommes,cord",
    "Getränke" to "saft,cola,limo,wasser,bier,wein,koelsch,pils,brause,kaffee,kapsel,crema,espresso,eistee",
    "Körperpflege" to "dusch,schaumbad,bodyspray,zahncr,zahnbu,shampoo,deo,wattest,seife,creme bad",
    "Papier & Hygiene" to "kuechentu,toilettenp,taschentu,taschent.,serviette",
    "Putz- & Spülmittel" to "reiniger,muellbeutel,frischhalte,spuelm,waschm,alufolie,backpapier",
    "Backzutaten" to "mehl,zucker,hefe,backpulver",
    "Fleisch & Wurst" to "schinken,wurst,salami,salsiccia,aufschnitt,gulasch,steak,haehnchen,hack",
    "Brot & Backwaren" to "toast,broet,baguette,laugenbr,mehrkorn,brot,broetch",
    "Milch & Käse" to "kaese,milch,joghurt,skyr,quark,kerrygold,butter,sahne,miree",
    "Gemüse" to "zwiebel,tomate,gurke,paprika,salat,moehre",
    "Nudeln, Reis & Getreide" to "tortell,spaghetti,nudel,reis,mueesli,muesli",
    "Süßes & Snacks" to "schoko,kaugummi,tiramisu,keks,gummib,bonbon,eis ",
)

private fun receiptCategory(raw: String, name: String): String {
    STAPLES.firstOrNull { fold(it.name) == fold(name) }?.let { return it.category }
    val n = fold(raw) + " "
    if ("kaeseaufs".let(::fold) in n) return "Milch & Käse"
    if ("gulaschs".let(::fold) in n) return "Konserven & Gläser"
    return HINTS.firstOrNull { (_, keys) -> keys.split(',').any { fold(it) in n } }?.first ?: guessCategory(name)
}

fun receiptKey(raw: String) = "rewe:" + raw.uppercase().replace(Regex("\\s+"), " ").trim()

/** Vorschlag zu einer Bon-Zeile: als was und ob sie in den Vorrat kommt, [shopId] = dazu passender Eintrag der Einkaufsliste. */
data class ReceiptPick(val line: ReceiptLine, val name: String, val category: String, val on: Boolean, val shopId: String?)

fun receiptPicks(r: Receipt, d: CookbookData): List<ReceiptPick> {
    val learned = d.receiptNames.filter { !it.deleted }.associateBy { it.id }
    fun <T> best(list: List<T>, min: Double, score: (T) -> Double) = list.map { it to score(it) }.filter { it.second >= min }.maxByOrNull { it.second }?.first
    return r.lines.map { l ->
        val k = learned[receiptKey(l.raw)]
        val item = best(d.liveShopping, 0.5) { s ->
            if (k != null && s.name.trim().equals(k.name, true)) 2.0 else maxOf(receiptMatch(l.raw, s.name), if (k != null) receiptMatch(k.name, s.name) else 0.0)
        }
        val have = if (k == null && item == null) best(d.livePantry + d.archivedPantry, 1.0) { receiptMatch(l.raw, it.name) } else null
        val name = k?.name ?: item?.name ?: have?.name ?: receiptName(l.raw)
        ReceiptPick(l, name, k?.category ?: item?.category ?: have?.category ?: receiptCategory(l.raw, name), on = if (k != null) !k.skip else !BAG.containsMatchIn(l.raw), shopId = item?.id)
    }
}

/**
 * Bon übernehmen: Angehaktes in den Vorrat (mit Laden und Kaufdatum), gefundene Einträge von der Einkaufsliste nehmen,
 * Namen und Abgewähltes für das nächste Mal merken.
 */
fun applyReceipt(d: CookbookData, r: Receipt, picks: List<ReceiptPick>, t: Long = now()): CookbookData {
    val list = d.liveShopping.associateBy { it.id }
    val shops = knownShops(d.livePantry)
    val shop = shops.firstOrNull { it.first.equals(r.shop, true) }?.first ?: r.shop
    val place = knownShopPlaces(d.livePantry).filter { r.place.startsWith(it, true) }.maxByOrNull { it.length } ?: r.place
    val bought = picks.filter { it.on && it.name.isNotBlank() }.map { p ->
        val s = list[p.shopId]
        val same = s?.takeIf { it.name.trim().equals(p.name.trim(), true) }
        Purchase(ShoppingItem(name = p.name.trim(), category = p.category, amount = p.line.weight.ifEmpty { same?.amount ?: "" },
            barcode = same?.barcode ?: "", brand = same?.brand ?: ""), p.line.qty, shop, place, r.date)
    }
    val taken = picks.mapNotNull { it.shopId }.toSet()
    val known = d.receiptNames.associateBy { it.id }
    val names = picks.filter { it.name.isNotBlank() }.map { ReceiptName(receiptKey(it.line.raw), it.line.raw, it.name.trim(), it.category, !it.on, t) }
        .filter { n -> known[n.id]?.copy(updatedAt = t) != n }.associateBy { it.id }
    return d.copy(
        pantry = receive(d.pantry, bought, t),
        shopping = d.shopping.map { if (it.id in taken) it.copy(deleted = true, updatedAt = t) else it },
        receiptNames = d.receiptNames.filter { it.id !in names } + names.values,
        receipts = d.receipts.filter { it.id != r.id } + ReceiptDone(r.id, t),
    )
}
