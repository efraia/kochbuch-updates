package de.bison.kochbuch

import de.bison.kochbuch.data.decodeData
import java.io.File
import kotlin.test.Test
import kotlin.test.assertTrue

/**
 * Prüft, ob eine von der Website (web/) geschriebene kochbuch.json von der App gelesen werden kann.
 * Läuft nur mit KOCHBUCH_WEB_FILE=<pfad zur kochbuch.json>.
 */
class WebFileTest {
    @Test
    fun appLiestDateiDerWebsite() {
        val path = System.getenv("KOCHBUCH_WEB_FILE") ?: return
        val d = decodeData(File(path).readBytes())
        println("Website-Datei gelesen: ${d.recipes.size} Rezepte, ${d.pantry.size} Vorrat, ${d.plan.size} Plan, ${d.shopping.size} Einkauf")
        assertTrue(d.recipes.isNotEmpty())
        d.pantry.filter { it.name.startsWith("Web-Test") }.forEach { println("  ${it.name}: count=${it.count} min=${it.minCount} ort=${it.location} foto=${it.photo.isNotEmpty()}") }
    }
}
