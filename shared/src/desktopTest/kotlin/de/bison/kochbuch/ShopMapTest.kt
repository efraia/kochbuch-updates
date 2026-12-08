package de.bison.kochbuch

import de.bison.kochbuch.data.PantryItem
import de.bison.kochbuch.map.*
import java.nio.file.Files
import kotlin.test.*

class ShopMapTest {
    @Test
    fun mercatorHinUndZurueck() {
        assertEquals(0.5, lonToX(0.0), 1e-9)
        assertEquals(0.5, latToY(0.0), 1e-9)
        assertEquals(49.0, yToLat(latToY(49.0)), 1e-9)
        assertEquals(11.0, xToLon(lonToX(11.0)), 1e-9)
        assertTrue(latToY(60.0) < latToY(40.0))  // Norden oben
    }

    @Test
    fun laedenZusammenfassen() {
        val m = shopsWithItems(listOf(
            PantryItem(name = "A", shop = "Rewe", shopPlace = "Augsburg"),
            PantryItem(name = "B", shop = "rewe", shopPlace = "augsburg "),
            PantryItem(name = "C", shop = "Aldi"),
            PantryItem(name = "D"),
        ))
        assertEquals(2, m.size)
        assertEquals(2, m.entries.single { it.key.name == "Rewe" }.value.size)
    }

    @Test
    fun lageWirdGespeichert() {
        val f = Files.createTempDirectory("geo").resolve("orte.json").toFile()
        val c = ShopGeoCache(f)
        assertTrue(c.needsLookup("rewe|augsburg"))
        c.put("rewe|augsburg", ShopPos(49.0, 11.0))
        c.put("x|y", ShopPos())
        val c2 = ShopGeoCache(f)
        assertEquals(49.0, c2.get("rewe|augsburg")!!.lat)
        assertFalse(c2.needsLookup("rewe|augsburg"))
        assertFalse(c2.needsLookup("x|y"))  // erst nach einem Tag erneut suchen
    }
}
