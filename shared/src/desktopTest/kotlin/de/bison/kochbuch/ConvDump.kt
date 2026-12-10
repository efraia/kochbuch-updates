package de.bison.kochbuch
import kotlin.test.Test
/** Ausgabe zum Vergleich mit der Website: KOCHBUCH_CONV=<kochbuch.json>:<ziel.json> */
class ConvDump {
    @Test fun dump() {
        val (a, b) = System.getenv("KOCHBUCH_CONV")?.split(':') ?: return
        val d = de.bison.kochbuch.data.decodeData(java.io.File(a).readBytes())
        java.io.File(b).writeText(d.liveRecipes.joinToString("\n") { r ->
            "## ${r.title}\n" + de.bison.kochbuch.food.conversionsFor(r.ingredients, r.steps).joinToString("\n") { g -> "# ${g.title}\n" + g.rows.joinToString("\n") { "${it.first} | ${it.second}" } } +
                "\n# Vorrat\n" + de.bison.kochbuch.plan.cookUses(r, d.livePantry).joinToString("\n") { "${it.item.name} | ${it.less?.amount ?: "-"} | ${it.less?.count ?: "-"} | ${it.lines.joinToString(";")}" }
        } + "\n")
    }
}
