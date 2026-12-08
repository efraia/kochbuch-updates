package de.bison.kochbuch.food

import de.bison.kochbuch.data.PantryItem

/** Vorschläge für Lagerorte; eigene Orte kommen aus den vorhandenen Vorräten dazu. */
val DEFAULT_LOCATIONS = listOf("Kühlschrank", "Gefrierschrank", "Vorratsschrank", "Gewürzregal", "Keller", "Bad", "Unter der Spüle", "Putzschrank", "Abstellraum")

/** Naheliegender Lagerort für eine Kategorie (nur Vorschlag beim Anlegen). */
fun defaultLocation(category: String): String = when (category) {
    "Milch & Käse", "Eier", "Fleisch & Wurst", "Fisch" -> "Kühlschrank"
    "Tiefkühl" -> "Gefrierschrank"
    "Kräuter & Gewürze" -> "Gewürzregal"
    "Obst", "Gemüse", "Sonstiges" -> ""
    "Körperpflege", "Kosmetik", "Papier & Hygiene" -> "Bad"
    "Putz- & Spülmittel" -> "Unter der Spüle"
    "Wäsche" -> "Putzschrank"
    "Küchenbedarf" -> "Küche"
    "Batterien & Elektro", "Tierbedarf", "Haushalt sonstiges" -> "Abstellraum"
    else -> "Vorratsschrank"
}

/** Alle bekannten Orte: zuerst die benutzten (nach Häufigkeit), dann die übrigen Vorschläge. */
fun knownLocations(items: List<PantryItem>): List<String> {
    val used = items.map { it.location.trim() }.filter { it.isNotEmpty() }
        .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }
    return (used + DEFAULT_LOCATIONS).distinctBy { it.lowercase() }
}

/** Orte, die tatsächlich etwas enthalten (für Filter und Druck), Vorschlagsreihenfolge zuerst. */
fun usedLocations(items: List<PantryItem>): List<String> {
    val used = items.map { it.location.trim() }.filter { it.isNotEmpty() }.distinctBy { it.lowercase() }
    return used.sortedWith(compareBy({ DEFAULT_LOCATIONS.indexOfFirst { d -> d.equals(it, true) }.let { i -> if (i < 0) 99 else i } }, { it.lowercase() }))
}

/** „Rewe · Augsburg“ – Laden und Ort zusammen, leer wenn nichts angegeben. */
fun PantryItem.shopLabel(): String = listOf(shop.trim(), shopPlace.trim()).filter { it.isNotEmpty() }.joinToString(" · ")

/** Schon benutzte Läden (häufigste zuerst) als Paare (Laden, Ort) – für Vorschläge im Editor. */
fun knownShops(items: List<PantryItem>): List<Pair<String, String>> =
    items.filter { it.shop.isNotBlank() }.map { it.shop.trim() to it.shopPlace.trim() }
        .groupingBy { (s, o) -> s.lowercase() to o.lowercase() }.eachCount().entries.sortedByDescending { it.value }
        .mapNotNull { e -> items.firstOrNull { it.shop.trim().lowercase() == e.key.first && it.shopPlace.trim().lowercase() == e.key.second } }
        .map { it.shop.trim() to it.shopPlace.trim() }

/** Schon benutzte Orte (für das Ort-Feld), häufigste zuerst. */
fun knownShopPlaces(items: List<PantryItem>): List<String> =
    items.map { it.shopPlace.trim() }.filter { it.isNotEmpty() }
        .groupingBy { it }.eachCount().entries.sortedByDescending { it.value }.map { it.key }.distinctBy { it.lowercase() }
