package de.bison.kochbuch

import de.bison.kochbuch.data.*
import de.bison.kochbuch.food.foodEmoji
import de.bison.kochbuch.plan.missingForRecipe
import de.bison.kochbuch.plan.splitAmount
import kotlin.test.*

class ShoppingTest {
    @Test fun mengeAbtrennen() {
        assertEquals("200 g" to "Mehl, gesiebt", splitAmount("200 g Mehl, gesiebt"))
        assertEquals("2 EL" to "Olivenöl", splitAmount("2 EL Olivenöl"))
        assertEquals("1/2 TL" to "Salz", splitAmount("1/2 TL Salz"))
        assertEquals("3" to "Eier", splitAmount("3 Eier"))
        assertEquals("" to "Salz und Pfeffer", splitAmount("Salz und Pfeffer"))
    }

    @Test fun fehlendeZutaten() {
        val r = Recipe(title = "Test", ingredients = listOf("500 ml Milch", "200 g Mehl", "Zutaten für die Soße:", "2 Eier", "2 Eier"))
        val data = CookbookData(
            pantry = listOf(PantryItem(name = "Milch")),
            shopping = listOf(ShoppingItem(name = "Mehl")),
        )
        val add = missingForRecipe(r, data)
        assertEquals(listOf("Eier"), add.map { it.name })
        assertEquals("2", add.single().amount)
        assertEquals("Test", add.single().fromRecipe)
    }

    @Test fun einkaufslisteWirdSynchronisiert() {
        val a = CookbookData(shopping = listOf(ShoppingItem(id = "1", name = "Brot", updatedAt = 10)))
        val b = CookbookData(shopping = listOf(ShoppingItem(id = "1", name = "Brot", done = true, updatedAt = 20), ShoppingItem(id = "2", name = "Käse")))
        val m = merge(a, b)
        assertTrue(m.shopping.first { it.id == "1" }.done)
        assertEquals(2, m.liveShopping.size)
    }

    @Test fun symbole() {
        assertEquals("🧅", foodEmoji("Zwiebeln", "Gemüse"))
        assertEquals("🥥", foodEmoji("Kokosmilch", "Konserven & Gläser"))
        assertEquals("🥛", foodEmoji("Milch", "Milch & Käse"))
        assertEquals("🍚", foodEmoji("Basmatireis", "Nudeln, Reis & Getreide"))
        assertEquals("🛒", foodEmoji("Irgendwas", "Sonstiges"))
    }
}

class EtagTest {
    @Test fun schwacheEtag() {
        assertEquals("\"abc\"", de.bison.kochbuch.sync.strongEtag("W/\"abc\""))
        assertEquals("\"abc\"", de.bison.kochbuch.sync.strongEtag("\"abc-gzip\""))
        assertEquals("\"abc\"", de.bison.kochbuch.sync.strongEtag("\"abc\""))
        assertEquals("", de.bison.kochbuch.sync.strongEtag(null))
    }

    @Test fun unbekannteKategorienVerschwindenNicht() {
        val text = de.bison.kochbuch.plan.shoppingAsText(listOf(
            de.bison.kochbuch.data.ShoppingItem(name = "Alpha", category = "Neu A"),
            de.bison.kochbuch.data.ShoppingItem(name = "Beta", category = "Neu B"),
        ))
        assertTrue("Alpha" in text && "Beta" in text && "Neu A" in text, text)
    }
}
