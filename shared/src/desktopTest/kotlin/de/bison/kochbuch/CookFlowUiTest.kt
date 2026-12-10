package de.bison.kochbuch

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.*
import de.bison.kochbuch.data.*
import de.bison.kochbuch.ui.*
import java.io.File
import java.nio.file.Files
import kotlin.test.*

/** Kochen → Vorrat anpassen → Archiv → zurück, einmal in Handy- und einmal in PC-Breite. */
@OptIn(ExperimentalTestApi::class)
class CookFlowUiTest {
    private val data = CookbookData(
        recipes = listOf(Recipe(id = "r", title = "Hefezopf", servings = "8", ingredients = listOf("500 g Mehl", "½ Würfel Hefe", "2 EL Zucker", "1 Prise Salz"), steps = "Kneten.\n\nBei 180 °C backen.")),
        pantry = listOf(PantryItem(id = "m", name = "Mehl", category = "Backzutaten", amount = "1 kg", location = "Vorratsschrank"),
            PantryItem(id = "h", name = "Hefe", category = "Backzutaten", location = "Kühlschrank"), PantryItem(id = "s", name = "Salz", category = "Kräuter & Gewürze")),
    )

    private fun flow(width: Int, height: Int) = runDesktopComposeUiTest(width, height) {
        val dir = Files.createTempDirectory("koch").toFile().also { Store(it).saveData(data) }
        lateinit var state: AppState
        val nav = Nav().apply { push(Screen.RecipeDetail("r")) }
        fun shot(n: String) = System.getenv("KOCHBUCH_FLOW")?.let { javax.imageio.ImageIO.write(onAllNodes(isRoot()).onLast().captureToImage().toAwtImage(), "png", File(it, "$n-$width.png")) }
        setContent { val scope = rememberCoroutineScope(); state = remember { AppState(TestPlatform(dir), scope) }; App(state, nav) }
        waitForIdle()
        // Umrechnungen sind zugeklappt und lassen sich öffnen
        onNodeWithText("≈ 21 g").assertDoesNotExist()
        onNodeWithText("Umrechnungen").performScrollTo().performClick(); waitForIdle()
        onNodeWithText("≈ 21 g").assertExists()
        onNodeWithText("≈ 21 g").performScrollTo(); shot("umrechnung")
        // Kochmodus bis „Fertig“
        nav.push(Screen.Cooking("r")); waitForIdle()
        repeat(2) { onNodeWithText("Weiter").performClick(); waitForIdle() }
        onNodeWithText("Fertig").performClick(); waitForIdle()
        onNodeWithText("Noch 500 g").assertIsSelected()
        onAllNodesWithText("Aufgebraucht")[1].performScrollTo().performClick(); waitForIdle(); shot("gekocht")
        onNodeWithText("Übernehmen").performClick(); waitForIdle()
        assertEquals("500 g", state.data.livePantry.first { it.id == "m" }.amount)
        assertEquals(listOf("Hefe"), state.data.archivedPantry.map { it.name })
        assertEquals(1, nav.stack.size)
        // Rückgängig stellt beides her
        state.messageAction!!.second(); waitForIdle()
        assertEquals("1 kg", state.data.livePantry.first { it.id == "m" }.amount); assertEquals(3, state.data.livePantry.size)
        // Archiv: einkaufen und zurücklegen
        state.archivePantry("h"); nav.select(Tab.VORRAT); waitForIdle()
        (if (width > 1000) onNodeWithText("Archiv (1)") else onNodeWithContentDescription("Archiv")).performClick(); waitForIdle(); shot("archiv")
        onNodeWithText("Einkaufen").performClick(); waitForIdle()
        assertEquals(listOf("Hefe"), state.data.liveShopping.map { it.name })
        onNodeWithText("In den Vorrat").performClick(); waitForIdle()
        assertTrue(state.data.livePantry.any { it.id == "h" } && state.data.archivedPantry.isEmpty())
        onNodeWithText("Das Archiv ist leer").assertIsDisplayed()
    }

    @Test fun handy() = flow(412, 900)
    @Test fun pc() = flow(1280, 900)
}
