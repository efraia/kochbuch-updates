package de.bison.kochbuch

import de.bison.kochbuch.data.*
import de.bison.kochbuch.food.*
import kotlin.test.*

class HouseholdTest {
    @Test
    fun kategorienUndSymbole() {
        assertEquals("Putz- & Spülmittel", guessCategory("Spülmittel"))
        assertEquals("Körperpflege", guessCategory("Duschgel Sensitive"))
        assertEquals("Papier & Hygiene", guessCategory("Toilettenpapier 3-lagig"))
        assertEquals("Küchenbedarf", guessCategory("Backpapier"))
        assertEquals("Milch & Käse", guessCategory("Milch"))
        assertTrue(isHouseholdCategory("Wäsche")); assertFalse(isHouseholdCategory("Obst"))
        assertTrue(searchStaples("spül", household = true).all { isHouseholdCategory(it.category) })
        assertTrue(searchStaples("spül", household = false).none { isHouseholdCategory(it.category) })
        assertEquals("🧴", foodEmoji("Körpermilch", "Körperpflege"))  // keine Milch 🥛
        assertEquals("🥛", foodEmoji("Milch", "Milch & Käse"))
        assertEquals("🔋", foodEmoji("Batterien AA", "Batterien & Elektro"))
    }

    @Test
    fun mindestbestand() {
        assertFalse(needsRestock(PantryItem(count = 2, minCount = 1)))
        assertFalse(needsRestock(PantryItem(count = 1, minCount = 1)))
        assertTrue(needsRestock(PantryItem(count = 0, minCount = 1)))
        assertFalse(needsRestock(PantryItem(count = 0)))
        assertFalse(needsRestock(PantryItem(minCount = 3)))
    }

    @Test
    fun einkaufErhoehtBestand() {
        val spuel = PantryItem(name = "Spülmittel", category = "Putz- & Spülmittel", count = 0, minCount = 1)
        val milch = PantryItem(name = "Milch", category = "Milch & Käse")
        val out = mergeIntoPantry(listOf(spuel, milch), listOf(
            ShoppingItem(name = "spülmittel ", category = "Putz- & Spülmittel"),
            ShoppingItem(name = "Milch", category = "Milch & Käse"),
            ShoppingItem(name = "Duschgel", category = "Körperpflege", barcode = "4006000218854"),
        ))
        assertEquals(1, out.single { it.id == spuel.id }.count)              // hochgezählt, kein zweiter Eintrag
        assertEquals(2, out.count { it.name == "Milch" })                     // Lebensmittel ohne Zählung: neuer Eintrag wie bisher
        val dusch = out.single { it.name == "Duschgel" }
        assertEquals(1, dusch.count); assertEquals("Bad", dusch.location); assertEquals("4006000218854", dusch.barcode)
        // gleicher Barcode, anderer Name → trotzdem derselbe Artikel
        val again = mergeIntoPantry(out, listOf(ShoppingItem(name = "Nivea Duschgel Waterlily", category = "Körperpflege", barcode = "4006000218854")))
        assertEquals(2, again.single { it.id == dusch.id }.count)
    }

    /** Nur mit Netz: KOCHBUCH_UI_NETZ=1 */
    @Test
    fun datenbankenOnline() {
        if (System.getenv("KOCHBUCH_UI_NETZ") != "1") return
        val r = searchHousehold("spülmittel")
        assertTrue(r.isNotEmpty())
        assertTrue(r.all { isHouseholdCategory(it.category) })
        val f = lookupBarcode("4006000218854", householdFirst = true)
        assertNotNull(f); assertTrue(isHouseholdCategory(f.category)); assertTrue(f.source.contains("Facts"))
    }
}
