package de.bison.kochbuch

import de.bison.kochbuch.data.PantryItem
import de.bison.kochbuch.data.ShoppingItem
import de.bison.kochbuch.food.*
import java.time.LocalDate
import kotlin.test.*

class BestBeforeTest {
    private val today = LocalDate.of(2026, 12, 8)

    @Test
    fun eingabeInAllenGenauigkeiten() {
        assertEquals("2026-12-24", parseBestBefore("24.12.2026", today))
        assertEquals("2026-12-24", parseBestBefore("24.12.26", today))
        assertEquals("2026-12-24", parseBestBefore("24.12.", today))
        assertEquals("2027-03", parseBestBefore("03.2027", today))
        assertEquals("2027-03", parseBestBefore("3/2027", today))
        assertEquals("2027-03", parseBestBefore("2027-03", today))
        assertEquals("2027", parseBestBefore("2027", today))
        assertEquals("", parseBestBefore("  ", today))
        assertNull(parseBestBefore("13.2027", today))
        assertNull(parseBestBefore("31.02.2027", today))
        assertNull(parseBestBefore("bald", today))
    }

    @Test
    fun rechnetMitEndeDesZeitraums() {
        assertEquals(LocalDate.of(2027, 2, 28), bestBeforeDate("2027-02"))
        assertEquals(LocalDate.of(2027, 12, 31), bestBeforeDate("2027"))
        assertEquals(LocalDate.of(2026, 12, 24), bestBeforeDate("2026-12-24"))
        assertNull(bestBeforeDate(""))
        assertEquals(LocalDate.of(2027, 2, 28), PantryItem(bestBefore = "2027-02").useBy())
        // Geöffnet bestimmt die Frist, wenn sie früher endet
        val p = PantryItem(bestBefore = "2027", openedAt = "2026-12-08", openDays = 3)
        assertEquals(LocalDate.of(2026, 12, 11), p.useBy())
        assertTrue(p.limitedByOpening())
    }

    @Test
    fun anzeige() {
        assertEquals("24.12.2026", formatBestBefore("2026-12-24"))
        assertEquals("03.2027", formatBestBefore("2027-03"))
        assertEquals("2027", formatBestBefore("2027"))
        assertEquals("Ende März 2027", bestBeforeLong("2027-03"))
        assertEquals("Ende 2027", bestBeforeLong("2027"))
        assertNull(bestBeforeLong("2026-12-24"))
        assertTrue(isPartialBestBefore("2027-03")); assertFalse(isPartialBestBefore("2027-03-01")); assertFalse(isPartialBestBefore(""))
    }

    @Test
    fun laden() {
        val items = listOf(
            PantryItem(shop = "Rewe", shopPlace = "Augsburg"), PantryItem(shop = "rewe ", shopPlace = "Augsburg"),
            PantryItem(shop = "Aldi", shopPlace = "Regensburg"), PantryItem(),
        )
        assertEquals(listOf("Rewe" to "Augsburg", "Aldi" to "Regensburg"), knownShops(items))
        assertEquals(listOf("Augsburg", "Regensburg"), knownShopPlaces(items))
        assertEquals("Rewe · Augsburg", items[0].shopLabel())
        assertEquals("", items[3].shopLabel())
    }

    @Test
    fun barcodeBleibtBeimSpeichernErhalten() {
        val s = ShoppingItem(name = "Haferdrink", barcode = "4012345678901", brand = "Oatly")
        val json = de.bison.kochbuch.data.json.encodeToString(ShoppingItem.serializer(), s)
        assertEquals(s, de.bison.kochbuch.data.json.decodeFromString(ShoppingItem.serializer(), json))
    }
}
