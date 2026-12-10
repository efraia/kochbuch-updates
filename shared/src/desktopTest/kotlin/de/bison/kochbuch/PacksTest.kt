package de.bison.kochbuch

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.*
import de.bison.kochbuch.data.*
import de.bison.kochbuch.food.*
import de.bison.kochbuch.plan.*
import de.bison.kochbuch.ui.*
import java.io.File
import java.nio.file.Files
import java.time.LocalDate
import kotlin.test.*

/** Mehrere Packungen desselben Artikels mit eigenem MHD und Öffnungsdatum. */
class PacksTest {
    private fun p(id: String, name: String = "Milch", mhd: String = "", open: String = "", days: Int? = null, amount: String = "", count: Int? = null,
                  min: Int? = null, brand: String = "", code: String = "", loc: String = "Kühlschrank") =
        PantryItem(id = id, name = name, category = "Milch & Käse", bestBefore = mhd, openedAt = open, openDays = days, amount = amount, count = count,
            minCount = min, brand = brand, barcode = code, location = loc, updatedAt = 1)

    @Test fun gleicheArtikelWerdenEinStapel() {
        val l = listOf(p("a", mhd = "2026-12-24"), p("b", open = "2026-12-08", days = 3), p("c", "milch "), p("d", brand = "X"), p("e", "Milch 3,5", brand = "X", code = "1"), p("f", "Vollmilch", code = "1"))
        assertEquals(listOf(listOf("b", "a", "c"), listOf("d"), listOf("e", "f")), stacksOf(l).map { s -> s.map { it.id } })
        assertEquals(listOf(2, 1), shelvesOf(listOf(p("a"), p("b"), p("c", loc = "Keller"))).map { it.stacks.single().packs.size })
    }

    @Test fun mindestbestandZaehltAllePackungen() {
        val l = splitPacks(p("a", count = 3, min = 2, open = "2026-12-08", days = 3))
        assertEquals(listOf(1, 1, 1), l.map { it.count }); assertEquals(3, l.map { it.id }.toSet().size)
        assertEquals(1, l.count { it.openedAt.isNotBlank() })
        assertFalse(needsRestock(l[0], l))
        // zwei leer → unter 2: auf die Einkaufsliste, die letzte bleibt
        var d = usedUp(CookbookData(pantry = l), l[0], keepEmpty = false, shop = false, t = 5)
        assertTrue(d.shopping.isEmpty())
        d = usedUp(d, l[1], keepEmpty = true, shop = false, t = 6)
        assertEquals(listOf("Milch"), d.shopping.map { it.name }); assertEquals(1, d.livePantry.size); assertEquals(1, d.archivedPantry.size)
        // die allerletzte bleibt mit Bestand 0 stehen und wird beim Einkauf wieder aufgefüllt
        d = usedUp(d, l[2], keepEmpty = true, shop = false, t = 7)
        assertEquals(listOf<Int?>(0), d.livePantry.map { it.count }); assertEquals(1, d.shopping.size)
        val r = mergeIntoPantry(d.pantry, d.shopping, 8).filter { !it.deleted }.single()
        assertEquals(1 to "", r.count to r.openedAt)
    }

    @Test fun einkaufWirdNeuePackungWennDatumDa() {
        val l = mergeIntoPantry(listOf(p("a", mhd = "2026-12-12", count = 1, amount = "1 l").copy(photo = "f", note = "n")), listOf(ShoppingItem(name = "Milch")), 5)
        assertEquals(listOf<Int?>(1, 1), l.map { it.count })
        assertEquals(listOf("", "f", "1 l", "Kühlschrank", ""), l[1].run { listOf(bestBefore, photo, amount, location, note) })
        assertEquals(listOf<Int?>(2), mergeIntoPantry(listOf(p("a", count = 1)), listOf(ShoppingItem(name = "Milch")), 5).map { it.count })
        assertEquals(2, stacksOf(mergeIntoPantry(listOf(p("a", brand = "A")), listOf(ShoppingItem(name = "Milch", brand = "B")), 5)).size)
    }

    @Test fun oeffnenNimmtEineHeraus() {
        val t = LocalDate.of(2026, 12, 10)
        val l = openPack(p("a", count = 3, mhd = "2026-12-24"), t)
        assertEquals(listOf(2 to "", 1 to "2026-12-10"), l.map { it.count to it.openedAt }); assertEquals(3, l[1].openDays)
        assertEquals("Geöffnet am 10.12.2026" to "aufbrauchen bis 13.12.2026 · noch 3 Tage", packTitle(l[1]) to packDetail(l[1], t))
        assertEquals("2 Stück, verschlossen" to "MHD 24.12.2026 · noch 14 Tage", packTitle(l[0]) to packDetail(l[0], t))
    }

    @Test fun kochenNimmtZuerstDieOffene() {
        val l = listOf(p("zu", mhd = "2026-12-12", amount = "1 l"), p("spaet", mhd = "2026-12-30", amount = "1 l"), p("offen", open = "2026-12-09", days = 9, amount = "200 ml"))
        val u = cookUses(Recipe(ingredients = listOf("500 ml Milch")), l)
        assertEquals(listOf("offen" to CookAction.LEER, "zu" to CookAction.WENIGER), u.map { it.item.id to it.suggested })
        assertEquals("700 ml", u[1].less!!.amount)
        val d = applyCooked(CookbookData(pantry = l), u, u.associate { it.item.id to it.suggested }, false, 9)
        assertEquals(setOf("zu" to "700 ml", "spaet" to "1 l"), d.livePantry.map { it.id to it.amount }.toSet())
        assertEquals("offen", cookUses(Recipe(ingredients = listOf("100 ml Milch")), l).single().item.id)
    }

    @OptIn(ExperimentalTestApi::class)
    private fun flow(width: Int) = runDesktopComposeUiTest(width, 900) {
        val day = LocalDate.now()
        val dir = Files.createTempDirectory("pack").toFile().also { Store(it).saveData(CookbookData(pantry = listOf(
            p("m", code = "4000000000017", mhd = day.plusDays(14).toString(), count = 3, amount = "1 l"), p("o", "Joghurt", open = day.minusDays(2).toString(), days = 5, amount = "500 g"),
            p("o2", "Joghurt", open = day.toString(), days = 5, amount = "500 g"), p("o3", "Joghurt", mhd = day.plusDays(20).toString(), amount = "500 g"), p("q", "Quark")))) }
        lateinit var state: AppState
        fun shot(n: String) = System.getenv("KOCHBUCH_FLOW")?.let { javax.imageio.ImageIO.write(onAllNodes(isRoot()).onLast().captureToImage().toAwtImage(), "png", File(it, "$n-$width.png")) }
        setContent { val scope = rememberCoroutineScope(); state = remember { AppState(TestPlatform(dir), scope) }; App(state, Nav().apply { select(Tab.VORRAT) }) }
        waitForIdle(); shot("stapel-regal")
        // „3 Stück“ aufteilen, eine öffnen, eine verbrauchen
        onNodeWithText("Milch").performClick(); waitForIdle()
        onNodeWithText("In 3 Packungen aufteilen").performScrollTo().performClick(); waitForIdle()
        onNodeWithText("3 Packungen · Kühlschrank").assertIsDisplayed()
        onAllNodesWithText("Öffnen")[0].performClick(); waitForIdle()
        assertEquals(1, state.data.livePantry.count { it.name == "Milch" && it.openedAt == day.toString() })
        onNodeWithText("Geöffnet am", substring = true).assertIsDisplayed()
        onAllNodesWithText("Aufgebraucht")[0].performClick(); waitForIdle()
        assertEquals(2, state.data.livePantry.count { it.name == "Milch" }); assertEquals(1, state.data.archivedPantry.size)
        // Weitere Packung mit eigenem MHD
        onNodeWithText("Weitere Packung").performClick(); waitForIdle()
        onNodeWithText("Mindesthaltbar bis").performScrollTo().performTextInput("24.12.2030")
        onNodeWithText("Speichern").performClick(); waitForIdle()
        assertEquals(setOf(day.plusDays(14).toString(), "2030-12-24"), state.data.livePantry.filter { it.name == "Milch" }.map { it.bestBefore }.toSet())
        onNodeWithText("3 Packungen · Kühlschrank").assertIsDisplayed()
        onAllNodesWithContentDescription("Schließen").onLast().performClick(); waitForIdle()
        onNodeWithText("Joghurt").performClick(); waitForIdle(); shot("stapel-liste")
        onAllNodesWithText("Geöffnet am", substring = true).assertCountEquals(2)
        onAllNodesWithContentDescription("Schließen").onLast().performClick(); waitForIdle()
        // Bekannter Barcode zeigt die vorhandenen Packungen
        onNodeWithContentDescription("Barcode eintippen").performClick(); waitForIdle()
        onAllNodes(hasSetTextAction()).onLast().performTextInput("4000000000017")
        onNodeWithText("Suchen").performClick(); waitForIdle()
        onNodeWithText("3 Packungen · Kühlschrank").assertIsDisplayed()
        onAllNodesWithContentDescription("Schließen").onLast().performClick(); waitForIdle()
        // Aus dem Bearbeiten heraus eine zweite Packung anlegen
        onNodeWithText("Quark").performClick(); waitForIdle()
        onNodeWithText("Weitere Packung").performScrollTo().performClick(); waitForIdle()
        onNodeWithText("In den Vorrat").assertIsDisplayed()
        onNodeWithText("Mindesthaltbar bis").performScrollTo().performTextInput("01.02.2031")
        onNodeWithText("Speichern").performClick(); waitForIdle()
        assertEquals(setOf("", "2031-02-01"), state.data.livePantry.filter { it.name == "Quark" }.map { it.bestBefore }.toSet())
    }

    @Test fun handy() = flow(412)
    @Test fun pc() = flow(1280)
}
