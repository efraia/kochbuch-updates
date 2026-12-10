package de.bison.kochbuch.food

import kotlin.math.abs
import kotlin.math.roundToInt

/*
 * Umrechnungen passend zu den Zutaten eines Rezepts: Löffel ↔ Gramm, Stück → Gramm, Wissenswertes (Hefe, Backofen …).
 * Die drei Tabellen liest auch web/fooddaten-erzeugen.py – die Website rechnet mit denselben Zahlen.
 *
 * Suchwörter (mit Komma): „=x“ ganzes Wort, „*x“ Wort endet auf x, sonst kommt x im Wort vor. Die erste passende Zeile gilt,
 * Spezielleres steht deshalb oben.
 */

/** Suchwörter | Name | Gramm je EL | Gramm je TL | Gramm je Tasse (250 ml) | „fl“ = Flüssigkeit. Gestrichene Löffel. */
private val SPOON_TABLE = """
hefeflocken|Hefeflocken|5|2|60|
trockenhefe|Trockenhefe|9|3||
brühepulver,brühpulver,gemüsebrühpulver|Brühpulver|12|4||
backpulver|Backpulver|11|3.75||
natron|Natron|14|5||
vanillezucker,vanillinzucker|Vanillezucker|12|4||
paniermehl,semmelbrösel|Semmelbrösel|10|3|110|
stärke|Speisestärke|10|3|125|
puderzucker,staubzucker|Puderzucker|10|3|120|
knoblauchpulver,zwiebelpulver,paprikapulver,currypulver,zimt,kümmel,kurkuma,kardamom,muskat,pfeffer,chilipulver,korianderpulver,=curry,ingwerpulver|Gemahlene Gewürze|7|2.5||
majoran,thymian,oregano,rosmarin,beifuß,bohnenkraut|Getrocknete Kräuter|3|1||
petersilie,schnittlauch,=dill,basilikum,koriandergrün|Gehackte Kräuter|4|1.5||
tomatenmark|Tomatenmark|17|6|260|
nussmus,mandelmus,erdnussbutter,erdnussmus,tahin,cashewmus|Nussmus|16|5|250|
=senf,*senf|Senf|15|5|250|
honig,sirup,agavendicksaft|Honig / Sirup|20|7|350|
kakao|Kakaopulver|7|2.5|100|
haferflocken|Haferflocken|8|3|100|
grieß|Grieß|12|4|170|
*milch,*wasser,*brühe,*fond,*wein,*saft,*essig,*bier,*rum,sojasauce,sojasoße,tamari,tamarisauce|Flüssigkeiten|15|5|250|fl
*sahne,*cuisine,*cream|Sahne|15|5|250|fl
*öl|Öl|14|5|230|fl
joghurt,quark,schmand,crème,creme,frischkäse,skyr|Joghurt / Quark|15|5|250|
butter,margarine|Butter / Margarine|14|5|225|
*mehl|Mehl|10|3|140|
*zucker|Zucker|15|5|220|
*salz|Salz|15|5||
mandeln,haselnüsse,walnüsse,nüsse,cashew|Nüsse, gemahlen|7|2.5|100|
leinsamen,chiasamen,sesam|Samen|10|3|150|
rosinen|Rosinen|12|4|150|
*reis|Reis, roh|14|5|200|
linsen,bulgur,couscous,quinoa|Linsen / Bulgur, roh|13|4|190|
""".trimIndent()

/** Suchwörter | Einheit | Gramm je Einheit. „stück“ gilt auch für Zehen und Angaben ohne Einheit. */
private val PIECE_TABLE = """
hefeflocken,knoblauchpulver,zwiebelpulver,paprikapulver,tomatenmark,kartoffelstärke,kartoffelmehl||
trockenhefe|pck|7
hefe|würfel|42
hefe|pck|7
backpulver|pck|15
natron|pck|5
vanillezucker,vanillinzucker|pck|8
puddingpulver|pck|37
sahnesteif|pck|8
gelatine|blatt|1.7
gelatine|pck|9
frühlingszwiebel,lauchzwiebel|stück|20
schalotte|stück|25
zwiebel|stück|90
knoblauch|stück|4
kartoffel|stück|100
möhre,karotte|stück|90
kirschtomate,cocktailtomate|stück|12
tomate|stück|90
paprika|stück|170
zucchini|stück|220
gurke|stück|450
champignon|stück|18
apfel,äpfel|stück|160
banane|stück|120
=ei,=eier|stück|55
=eigelb,=eigelbe|stück|19
=eiweiß,=eiweiße|stück|33
petersilie,schnittlauch,=dill,basilikum,koriander|bund|30
schmand|becher|200
*sahne|becher|200
""".trimIndent()

/** Suchwörter | Überschrift | Angaben (mit „;“ getrennt). Zeile ohne Überschrift = nichts anzeigen. */
private val FACT_TABLE = """
hefeflocken,knoblauchpulver,zwiebelpulver,paprikapulver,eiweißpulver,tomatenmark||
hefe|Hefe|1 Würfel Frischhefe = 42 g;1 Päckchen Trockenhefe = 7 g ≈ ½ Würfel Frischhefe (21 g);Frischhefe als Kugel: haselnussgroß ≈ 3–5 g, walnussgroß ≈ 15–20 g;1 TL Trockenhefe ≈ 3 g ≈ 9 g Frischhefe;½ Würfel oder 1 Päckchen reicht für etwa 500 g Mehl
backpulver|Backpulver|1 Päckchen ≈ 15 g ≈ 4 TL, reicht für etwa 500 g Mehl
natron|Natron|1 TL Natron treibt etwa so stark wie 3 TL Backpulver, braucht aber Säure (z. B. Essig, Joghurt)
vanille|Vanille|1 Päckchen Vanillezucker = 8 g ≈ 2 TL;1 Vanilleschote ≈ 1 TL Vanilleextrakt
gelatine,agar|Gelatine und Agar-Agar|6 Blatt Gelatine ≈ 1 Päckchen gemahlene (9 g), reicht für etwa 500 ml;1 TL Agar-Agar ersetzt etwa 6 Blatt Gelatine
puddingpulver|Puddingpulver|1 Päckchen ≈ 37 g, reicht für 500 ml Milch
sahnesteif|Sahnesteif|1 Päckchen = 8 g, reicht für 200 ml Sahne
=ei,=eier,=eigelb,=eiweiß|Eier|1 Ei Größe M ≈ 55 g mit Schale, etwa 50 g ohne;1 Eigelb ≈ 19 g, 1 Eiweiß ≈ 33 g;Ersatz für 1 Ei beim Backen: 1 EL geschrotete Leinsamen + 3 EL Wasser
butter,margarine|Butter und Margarine|1 walnussgroßes Stück ≈ 15–20 g;100 g Butter ≈ 80 g Öl (beim Backen)
zitrone|Zitrone|1 Zitrone ergibt etwa 40–50 ml Saft (3 EL) und 2 TL Abrieb
=limette,=limetten,limettensaft|Limette|1 Limette ergibt etwa 25–30 ml Saft (2 EL)
orange|Orange|1 Orange ergibt etwa 80–100 ml Saft
ingwer|Ingwer|1 cm Ingwer ≈ 5–10 g;1 daumengroßes Stück ≈ 20–30 g
majoran,thymian,oregano,rosmarin,petersilie,schnittlauch,=dill,basilikum,kräuter|Kräuter|1 EL frische Kräuter ≈ 1 TL getrocknete;1 Bund ≈ 30 g
steinpilz,trockenpilz|Getrocknete Pilze|10 g getrocknet ≈ 100 g frisch
brühe|Brühe|Pulver: etwa 1 TL je 250 ml Wasser (Packung beachten)
kichererbsen,linsen,bohnen|Hülsenfrüchte|100 g trocken ≈ 250 g gekocht;1 Dose (etwa 250 g abgetropft) ≈ 100 g trocken
nudel,spaghetti,penne,pasta,spätzle|Nudeln|100 g roh ≈ 200–250 g gekocht;Pro Person als Hauptgericht etwa 100–125 g roh
*reis|Reis|1 Teil roher Reis ≈ 3 Teile gekochter;Pro Person als Beilage etwa 60 g roh
""".trimIndent()

private class Spoon(val keys: List<String>, val el: Double, val tl: Double, val cup: Double?, val fluid: Boolean)
private class Piece(val keys: List<String>, val unit: String, val grams: Double?)
private class Fact(val keys: List<String>, val title: String, val lines: List<String>)

private fun rows(t: String) = t.lines().filter { it.isNotBlank() }.map { it.split('|') }
private val SPOONS = rows(SPOON_TABLE).map { Spoon(it[0].split(','), it[2].toDouble(), it[3].toDouble(), it[4].toDoubleOrNull(), it[5] == "fl") }
private val PIECES = rows(PIECE_TABLE).map { Piece(it[0].split(','), it[1], it[2].toDoubleOrNull()) }
private val FACTS = rows(FACT_TABLE).map { Fact(it[0].split(','), it[1], it[2].split(';').filter(String::isNotBlank)) }

/** Menge einer Zutatenzeile. [unit]: g, ml, el, tl, tasse, stück, pck, würfel, blatt, bund, becher, prise, msp oder „“ (unbekannt). */
data class Quantity(val value: Double, val unit: String, val text: String, val name: String, /** Kleinerer Wert bei „2-3 EL“ */ val low: Double = value)

private const val FRACTIONS = "½¼¾⅓⅔⅛"
private val FRACTION_VALUE = mapOf('½' to 0.5, '¼' to 0.25, '¾' to 0.75, '⅓' to 1 / 3.0, '⅔' to 2 / 3.0, '⅛' to 0.125)
private const val NUM = "(?:\\d+\\s+\\d+/\\d+|\\d+/\\d+|\\d+\\s*[$FRACTIONS]|[$FRACTIONS]|\\d+(?:[.,]\\d+)?)"
private val QUANTITY_RE = Regex("^\\s*(?:ca\\.?|etwa|circa)?\\s*(($NUM)(?:\\s*(?:-|–|bis)\\s*($NUM))?\\s*)(.*)$", RegexOption.IGNORE_CASE)

/** Schreibweisen (klein, ohne Punkt am Ende) → Einheit und Faktor. */
private val UNITS: Map<String, Pair<String, Double>> = buildMap {
    fun add(unit: String, factor: Double, vararg names: String) = names.forEach { put(it, unit to factor) }
    add("g", 1.0, "g", "gr", "gramm"); add("g", 1000.0, "kg", "kilo", "kilogramm"); add("g", 0.001, "mg")
    add("ml", 1.0, "ml", "milliliter"); add("ml", 1000.0, "l", "liter"); add("ml", 10.0, "cl"); add("ml", 100.0, "dl")
    add("el", 1.0, "el", "esslöffel"); add("tl", 1.0, "tl", "teelöffel"); add("tasse", 1.0, "tasse", "tassen", "cup", "cups")
    add("stück", 1.0, "stück", "stücke", "stk", "zehe", "zehen"); add("pck", 1.0, "pck", "pkg", "päckchen", "packung", "packungen", "pk")
    add("würfel", 1.0, "würfel"); add("blatt", 1.0, "blatt", "blätter"); add("bund", 1.0, "bund"); add("becher", 1.0, "becher")
    add("prise", 1.0, "prise", "prisen"); add("msp", 1.0, "msp", "messerspitze", "messerspitzen")
    for (u in listOf("dose", "dosen", "glas", "gläser", "scheibe", "scheiben", "handvoll", "kopf", "köpfe", "stange", "stangen", "zweig", "zweige", "lage", "lagen", "cm")) put(u, "" to 1.0)
}

private fun number(s: String): Double {
    val t = s.trim()
    FRACTION_VALUE[t.last()]?.let { f -> return (t.dropLast(1).trim().toDoubleOrNull() ?: 0.0) + f }
    if ('/' in t) {
        val parts = t.split(Regex("\\s+"))
        val (a, b) = parts.last().split('/').map { it.toDouble() }
        return (if (parts.size > 1) parts[0].toDouble() else 0.0) + if (b == 0.0) 0.0 else a / b
    }
    // „1.000 g“ ist tausend, „1.5“ eineinhalb
    return if (Regex("\\d{1,3}\\.\\d{3}").matches(t)) t.replace(".", "").toDouble() else t.replace(',', '.').toDouble()
}

/** „1 ½ TL Salz“ → 1.5 TL; bei „2-3 EL“ zählt der größere Wert. null = keine Menge am Anfang. */
fun parseQuantity(line: String): Quantity? {
    val m = QUANTITY_RE.find(line) ?: return null
    val first = number(m.groupValues[2])
    val second = m.groupValues[3].ifBlank { null }?.let(::number) ?: first
    val rest = m.groupValues[4].trim()
    val word = rest.takeWhile { it.isLetter() }
    val unit = UNITS[word.lowercase()]
    val name = (if (unit != null) rest.drop(word.length).trimStart('.', ' ') else rest).trim()
    val f = unit?.second ?: 1.0
    return Quantity(maxOf(first, second) * f, unit?.first ?: "stück", (m.groupValues[1].trim() + if (unit != null) " $word" else "").trim(), name, minOf(first, second) * f)
}

/** Wörter des Zutatennamens ohne Klammern und Zusätze nach dem Komma. „Gemüsebrühe-Pulver“ zählt auch zusammengeschrieben. */
private fun nameWords(name: String): List<String> {
    val base = name.lowercase().substringBefore('(').substringBefore(',')
    val joined = Regex("[\\p{L}]+(?:-[\\p{L}]+)+").findAll(base).map { it.value.replace("-", "") }
    return Regex("[\\p{L}]+").findAll(base).map { it.value }.toList() + joined
}

private fun matches(keys: List<String>, words: List<String>) = keys.any { k ->
    when (k[0]) {
        '=' -> words.any { it == k.substring(1) }
        '*' -> words.any { it.endsWith(k.substring(1)) }
        else -> words.any { k in it }
    }
}
private fun spoonOf(words: List<String>) = SPOONS.firstOrNull { matches(it.keys, words) }
private fun pieceOf(words: List<String>, unit: String): Piece? {
    for (p in PIECES) if (matches(p.keys, words)) { if (p.grams == null) return null; if (p.unit == unit) return p }
    return null
}

/** Menge der Zeile in [unit] („g“, „ml“ oder „stück“) – null, wenn sich das nicht sinnvoll umrechnen lässt. */
fun quantityIn(line: String, unit: String): Double? {
    val q = parseQuantity(line) ?: return null
    if (q.unit == unit) return q.value
    val words = nameWords(q.name)
    val spoon = spoonOf(words)
    return when (unit) {
        "g" -> when (q.unit) {
            "el" -> spoon?.let { q.value * it.el }
            "tl" -> spoon?.let { q.value * it.tl }
            "tasse" -> spoon?.cup?.let { q.value * it }
            "ml" -> spoon?.takeIf { it.fluid }?.let { q.value * it.el / 15 }
            else -> pieceOf(words, q.unit)?.grams?.let { q.value * it }
        }
        "ml" -> if (spoon?.fluid != true) null else when (q.unit) {
            "el" -> q.value * 15
            "tl" -> q.value * 5
            "tasse" -> q.value * 250
            "g" -> q.value * 15 / spoon.el
            else -> null
        }
        else -> null
    }
}

private fun decimal(v: Double, digits: Int = 1): String {
    val f = if (digits == 1) 10.0 else 100.0
    val r = Math.round(v * f) / f
    return if (r == Math.floor(r)) r.toLong().toString() else r.toString().replace('.', ',')
}

/** Runde Anzeige: unter 10 auf halbe, unter 20 auf ganze, darüber auf 5 genau. */
private fun approx(v: Double): String = when {
    v < 1 -> decimal(v)
    v < 10 -> decimal(Math.round(v * 2) / 2.0)
    v < 20 -> Math.round(v).toString()
    else -> (Math.round(v / 5) * 5).toString()
}

/** 1.5 → „1 ½“ für Löffel- und Stückangaben (auf halbe gerundet). */
private fun halves(v: Double): String {
    val h = maxOf(1, Math.round(v * 2).toInt())
    return if (h % 2 == 0) "${h / 2}" else if (h == 1) "½" else "${h / 2} ½"
}

private fun convertLine(line: String): Pair<String, String>? {
    val q = parseQuantity(line) ?: return null
    if (q.name.isBlank() || q.value <= 0) return null
    val words = nameWords(q.name)
    val spoon = spoonOf(words)
    // Bei „2-3 EL“ beide Enden umrechnen
    val ratio = q.low / q.value
    fun span(v: Double, f: (Double) -> String): String = if (ratio < 1 && f(v * ratio) != f(v)) f(v * ratio) + "–" + f(v) else f(v)
    val result = when (q.unit) {
        "el", "tl", "tasse" -> {
            val g = quantityIn(line, "g") ?: return null
            if (spoon!!.fluid) quantityIn(line, "ml")!!.let { ml -> span(ml, ::approx) + " ml" + if (ratio == 1.0 && abs(g - ml) / ml > 0.05) " (${approx(g)} g)" else "" }
            else span(g, ::approx) + " g"
        }
        "g" -> when {
            spoon != null && !spoon.fluid && q.value <= 100 ->
                if (q.value >= spoon.el) span(q.value / spoon.el, ::halves) + " EL" else span(q.value / spoon.tl, ::halves) + " TL"
            else -> pieceOf(words, "stück")?.grams?.let { g -> (q.value / g).takeIf { it >= 0.75 }?.let { span(it) { n -> "${maxOf(1, n.roundToInt())}" } + " Stück" } }
        }
        "ml" -> if (spoon?.fluid == true && q.value <= 100) (if (q.value >= 15) span(q.value / 15, ::halves) + " EL" else span(q.value / 5, ::halves) + " TL") else null
        else -> quantityIn(line, "g")?.let { v -> span(v) { if (q.unit == "stück") approx(it) else decimal(it) } + " g" }
    } ?: return null
    val name = q.name.substringBefore('(').substringBefore(',').substringBefore('+').trim()
    return "${q.text} $name".trim() to "≈ $result"
}

data class ConversionGroup(val title: String, val rows: List<Pair<String, String>>)

/** Alles, was zu diesem Rezept passt; leere Liste = nichts anzuzeigen. Zeilen: links die Angabe, rechts das Ergebnis (oder leer). */
fun conversionsFor(ingredients: List<String>, steps: String): List<ConversionGroup> {
    val lines = ingredients.filter { l -> l.isNotBlank() && !l.trim().let { it.startsWith("—") || (it.endsWith(":") && it.length < 40) } }
    val quantities = lines.mapNotNull(::parseQuantity)
    fun uses(vararg u: String) = quantities.any { it.unit in u }
    return buildList {
        lines.mapNotNull(::convertLine).distinct().ifEmpty { null }?.let { add(ConversionGroup("Zutaten dieses Rezepts", it)) }
        val facts = lines.mapNotNull { l ->
            val words = nameWords(parseQuantity(l)?.name ?: l)
            FACTS.firstOrNull { matches(it.keys, words) }?.takeIf { it.title.isNotBlank() }
        }.distinct()
        facts.forEach { f -> add(ConversionGroup(f.title, f.lines.map { it to "" })) }
        if (Regex("\\d{2,3}\\s*(°|grad)|backofen|umluft|ober-", RegexOption.IGNORE_CASE).containsMatchIn(steps)) add(ConversionGroup("Backofen", listOf(
            "Umluft statt Ober-/Unterhitze" to "20 °C weniger",
            "180 °C Ober-/Unterhitze" to "160 °C Umluft, Gas Stufe 2–3",
            "200 °C Ober-/Unterhitze" to "180 °C Umluft, Gas Stufe 3–4",
        )))
        buildList {
            if (uses("el", "tl")) { add("1 Esslöffel (EL)" to "15 ml = 3 TL"); add("1 Teelöffel (TL)" to "5 ml") }
            if (uses("tasse")) add("1 Tasse" to "250 ml")
            if (uses("prise")) add("1 Prise" to "etwa 0,3–0,5 g")
            if (uses("msp")) add("1 Messerspitze" to "etwa 0,5–1 g")
        }.ifEmpty { null }?.let { add(ConversionGroup("Grundmaße", it)) }
    }
}

/** Menge als Vorratsangabe: 1250 g → „1,25 kg“. */
fun formatAmount(value: Double, unit: String): String = when {
    unit == "g" && value >= 1000 -> decimal(value / 1000, 2) + " kg"
    unit == "ml" && value >= 1000 -> decimal(value / 1000, 2) + " l"
    unit == "stück" -> decimal(value) + " Stück"
    unit == "el" || unit == "tl" -> decimal(value) + " " + unit.uppercase()
    else -> "${Math.round(value)} $unit"
}
