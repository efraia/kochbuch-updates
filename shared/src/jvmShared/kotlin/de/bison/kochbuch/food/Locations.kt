package de.bison.kochbuch.food

import de.bison.kochbuch.data.PantryItem

/** Vorschläge für Lagerorte; eigene Orte kommen aus den vorhandenen Vorräten dazu. */
val DEFAULT_LOCATIONS = listOf("Kühlschrank", "Gefrierschrank", "Vorratsschrank", "Gewürzregal", "Keller")

/** Naheliegender Lagerort für eine Kategorie (nur Vorschlag beim Anlegen). */
fun defaultLocation(category: String): String = when (category) {
    "Milch & Käse", "Eier", "Fleisch & Wurst", "Fisch" -> "Kühlschrank"
    "Tiefkühl" -> "Gefrierschrank"
    "Kräuter & Gewürze" -> "Gewürzregal"
    "Obst", "Gemüse", "Sonstiges" -> ""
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
