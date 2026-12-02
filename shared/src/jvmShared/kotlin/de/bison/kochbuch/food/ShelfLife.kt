package de.bison.kochbuch.food

import de.bison.kochbuch.data.PantryItem
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/**
 * Richtwerte: so viele Tage ist ein Lebensmittel nach dem Öffnen (gekühlt) haltbar.
 * Bewusst eher vorsichtig – die Angabe auf der Packung geht immer vor.
 * Reihenfolge zählt: das erste passende Stichwort gewinnt („Hafermilch“ vor „Milch“).
 */
private val OPEN_DAYS: List<Pair<List<String>, Int?>> = listOf(
    // lange haltbar – kein Vorschlag (vor „wein“, „öl“ usw. prüfen)
    listOf("essig", "balsamico", "sojasauce", "fischsauce", "worcester", "tabasco", "sriracha", "sambal", "öl", "honig", "sirup") to null,
    // zusammengesetzte Namen vor ihren Bestandteilen
    listOf("erdnussbutter", "nutella", "tahini", "nussmus") to 90,
    listOf("gehackte tomaten", "passierte tomaten", "pizzatomaten", "tomaten (dose)") to 4,
    listOf("tomatenmark") to 7,
    listOf("kondensmilch") to 7,
    listOf("hafermilch", "sojamilch", "mandelmilch", "reismilch", "pflanzenmilch", "kokosmilch") to 4,
    listOf("buttermilch", "kefir") to 3,
    listOf("saure sahne", "schmand", "crème fraîche", "creme fraiche", "joghurt", "skyr") to 5,
    listOf("räucherlachs", "lachs", "garnelen", "thunfisch", "sardinen", "makrele", "hering", "matjes") to 2,
    listOf("toastbrot", "tortilla", "wraps", "pita", "fladenbrot") to 7,
    listOf("blätterteig", "pizzateig", "yufkateig", "filoteig", "strudelteig") to 2,
    listOf("zitronensaft") to 30,
    listOf("sekt") to 2,
    // einfache Begriffe
    listOf("milch") to 3,
    listOf("sahne", "mascarpone", "ricotta", "burrata", "mozzarella") to 3,
    listOf("quark", "hüttenkäse") to 4,
    listOf("frischkäse") to 7,
    listOf("feta", "halloumi", "ziegenkäse") to 5,
    listOf("parmesan", "grana padano", "pecorino") to 28,
    listOf("butter", "margarine") to 30,
    listOf("schinken", "salami", "aufschnitt", "wurst", "leberkäse", "mortadella") to 3,
    listOf("speck", "bacon", "pancetta", "chorizo") to 5,
    listOf("hackfleisch", "rinderhack", "lammhack") to 1,
    listOf("tofu", "tempeh") to 3,
    listOf("pesto") to 7,
    listOf("ajvar", "apfelmus", "sauerkraut", "rote bete (glas)") to 7,
    listOf("mais (dose)", "bohnen (dose)", "kichererbsen (dose)", "linsen (dose)", "erbsen & möhren", "champignons (dose)", "pfirsiche (dose)", "ananas (dose)") to 3,
    listOf("oliven", "kapern", "gewürzgurken", "getrocknete tomaten") to 21,
    listOf("marmelade", "konfitüre") to 30,
    listOf("mayonnaise", "remoulade") to 30,
    listOf("ketchup", "bbq-sauce", "sweet-chili", "hoisin", "currypaste") to 60,
    listOf("senf") to 90,
    listOf("wein") to 5,
    listOf("apfelsaft", "orangensaft", "saft") to 4,
    listOf("brot", "brötchen", "baguette", "ciabatta") to 4,
)

/** Kategorien ohne Stichwort-Treffer; null = lange haltbar, kein Vorschlag. */
private val OPEN_DAYS_BY_CATEGORY = mapOf(
    "Milch & Käse" to 5, "Fleisch & Wurst" to 2, "Fisch" to 1, "Konserven & Gläser" to 4,
    "Getränke" to 5, "Brot & Backwaren" to 4, "Eier" to null, "Tiefkühl" to 1,
)

/** Vorschlag „nach dem Öffnen X Tage haltbar“ für ein Lebensmittel, oder null. */
fun defaultOpenDays(name: String, category: String): Int? {
    val n = name.lowercase()
    OPEN_DAYS.firstOrNull { (keys, _) -> keys.any { n.contains(it) } }?.let { return it.second }
    return OPEN_DAYS_BY_CATEGORY[category]
}

/** Bis wann aufbrauchen: das frühere von MHD und „geöffnet + Haltbarkeit nach dem Öffnen“. */
fun PantryItem.useBy(): LocalDate? {
    val mhd = runCatching { LocalDate.parse(bestBefore) }.getOrNull()
    val opened = runCatching { LocalDate.parse(openedAt) }.getOrNull()
    val afterOpen = if (opened != null && openDays != null) opened.plusDays(openDays.toLong()) else null
    return listOfNotNull(mhd, afterOpen).minOrNull()
}

/** true, wenn die Frist durch das Öffnen (und nicht das MHD) bestimmt wird. */
fun PantryItem.limitedByOpening(): Boolean {
    val opened = runCatching { LocalDate.parse(openedAt) }.getOrNull() ?: return false
    val days = openDays ?: return false
    val afterOpen = opened.plusDays(days.toLong())
    val mhd = runCatching { LocalDate.parse(bestBefore) }.getOrNull()
    return mhd == null || !afterOpen.isAfter(mhd)
}

fun PantryItem.daysLeft(today: LocalDate = LocalDate.now()): Long? = useBy()?.let { ChronoUnit.DAYS.between(today, it) }
