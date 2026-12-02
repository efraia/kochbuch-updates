package de.bison.kochbuch

import de.bison.kochbuch.data.PantryItem
import de.bison.kochbuch.food.defaultOpenDays
import de.bison.kochbuch.food.limitedByOpening
import de.bison.kochbuch.food.useBy
import java.time.LocalDate
import kotlin.test.*

class ShelfLifeTest {
    @Test
    fun richtwerte() {
        assertEquals(3, defaultOpenDays("Milch", "Milch & Käse"))
        assertEquals(4, defaultOpenDays("Hafermilch", "Milch & Käse"))
        assertEquals(3, defaultOpenDays("Buttermilch", "Milch & Käse"))
        assertEquals(30, defaultOpenDays("Butter", "Milch & Käse"))
        assertEquals(90, defaultOpenDays("Erdnussbutter", "Konserven & Gläser"))
        assertEquals(4, defaultOpenDays("Gehackte Tomaten", "Konserven & Gläser"))
        assertEquals(5, defaultOpenDays("Saure Sahne", "Milch & Käse"))
        assertNull(defaultOpenDays("Weißweinessig", "Öl, Essig & Soßen"))
        assertNull(defaultOpenDays("Spaghetti", "Nudeln, Reis & Getreide"))
        assertEquals(5, defaultOpenDays("Irgendein Käse", "Milch & Käse"))
    }

    @Test
    fun aufbrauchenBis() {
        val milk = PantryItem(name = "Milch", bestBefore = "2026-12-20", openedAt = "2026-12-03", openDays = 3)
        assertEquals(LocalDate.of(2026, 12, 6), milk.useBy())
        assertTrue(milk.limitedByOpening())
        // MHD früher als Öffnungsfrist → MHD zählt
        val old = milk.copy(bestBefore = "2026-12-04")
        assertEquals(LocalDate.of(2026, 12, 4), old.useBy())
        assertFalse(old.limitedByOpening())
        // verschlossen → nur MHD
        assertEquals(LocalDate.of(2026, 12, 20), milk.copy(openedAt = "").useBy())
        assertNull(PantryItem(name = "Salz").useBy())
    }
}
