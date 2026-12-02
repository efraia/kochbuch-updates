package de.bison.kochbuch

import de.bison.kochbuch.data.PantryItem
import de.bison.kochbuch.data.PlanEntry
import de.bison.kochbuch.data.decodeData
import de.bison.kochbuch.plan.*
import java.io.File
import java.time.LocalDate
import kotlin.test.Test

/**
 * Entwickler-Werkzeug: schreibt Druckansichten (Wochenplan + erstes Rezept mit Foto) und den Teilen-Text,
 * wenn KOCHBUCH_HTML_DUMP=<datenordner> gesetzt ist. Ist die Woche leer, wird sie mit den Rezepten zur Ansicht gefüllt.
 */
class HtmlDump {
    @Test fun dump() {
        val dir = System.getenv("KOCHBUCH_HTML_DUMP") ?: return
        var data = decodeData(File(dir, "kochbuch.json").readBytes())
        val mon = mondayOf(LocalDate.now())
        val slots = listOf("Frühstück", "Mittag", "Abend")
        val recipes = data.liveRecipes
        if (recipes.isNotEmpty() && weekDays(mon).none { d -> entriesOfDay(data, d, slots).isNotEmpty() }) {
            val demo = weekDays(mon).flatMapIndexed { i, d ->
                listOfNotNull(
                    PlanEntry(date = d.toString(), slot = "Abend", recipeId = recipes[i % recipes.size].id),
                    if (i % 3 == 0) PlanEntry(date = d.toString(), slot = "Frühstück", text = "Müsli mit Obst") else null,
                )
            }
            data = data.copy(plan = data.plan + demo)
        }
        File(dir, "plan.html").writeText(planAsHtml(data, mon, slots, true))
        File(dir, "plan.txt").writeText(planAsText(data, mon, slots, true))
        // Lagerorte (mit Beispielvorrat, falls kaum etwas eingetragen ist)
        val today = LocalDate.now()
        val pantry = data.livePantry.takeIf { it.size >= 5 } ?: listOf(
            PantryItem(name = "Milch", category = "Milch & Käse", amount = "1 l", location = "Kühlschrank",
                bestBefore = today.plusDays(9).toString(), openedAt = today.minusDays(1).toString(), openDays = 3),
            PantryItem(name = "Griechischer Joghurt", category = "Milch & Käse", amount = "500 g", location = "Kühlschrank", bestBefore = today.plusDays(12).toString()),
            PantryItem(name = "Butter", category = "Milch & Käse", amount = "250 g", location = "Kühlschrank", bestBefore = today.plusDays(30).toString()),
            PantryItem(name = "Eier", category = "Eier", amount = "6 Stück", location = "Kühlschrank", bestBefore = today.plusDays(2).toString()),
            PantryItem(name = "Pesto", category = "Konserven & Gläser", amount = "1 Glas", location = "Kühlschrank",
                openedAt = today.minusDays(3).toString(), openDays = 7),
            PantryItem(name = "Spaghetti", category = "Nudeln, Reis & Getreide", amount = "500 g", location = "Vorratsschrank", bestBefore = today.plusDays(300).toString()),
            PantryItem(name = "Basmatireis", category = "Nudeln, Reis & Getreide", amount = "1 kg", location = "Vorratsschrank"),
            PantryItem(name = "Gehackte Tomaten", category = "Konserven & Gläser", amount = "2 Dosen", location = "Vorratsschrank", bestBefore = today.plusDays(400).toString()),
            PantryItem(name = "TK-Erbsen", category = "Tiefkühl", amount = "450 g", location = "Gefrierschrank"),
        )
        File(dir, "vorrat.html").writeText(pantryAsHtml(pantry, de.bison.kochbuch.food.usedLocations(pantry)))
        recipes.sortedByDescending { it.ingredients.size }.firstOrNull()?.let { r ->
            val photo = r.photos.firstOrNull()?.let { File(dir, "bilder/$it.jpg") }?.takeIf { it.exists() }?.readBytes()
            File(dir, "rezept.html").writeText(recipeAsHtml(r, photo))
        }
    }
}
