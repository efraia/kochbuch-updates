package de.bison.kochbuch

import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import de.bison.kochbuch.data.CookbookData
import de.bison.kochbuch.data.PantryItem
import de.bison.kochbuch.data.Recipe
import de.bison.kochbuch.data.Store
import de.bison.kochbuch.ui.*
import java.nio.file.Files
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class PcUiTest {
    private fun data() = CookbookData(
        recipes = listOf(Recipe(id = "r", title = "Testsuppe", ingredients = listOf("1 Zwiebel"), steps = "Kochen")),
        pantry = listOf(PantryItem(id = "a", name = "Apfelmus", bestBefore = "2031-01-01"), PantryItem(id = "z", name = "Zucker", bestBefore = "2030-01-01"), PantryItem(id = "m", name = "Mehl")),
    )

    private fun pc(width: Int = 1280, test: ComposeUiTest.(AppState, Nav) -> Unit) = runDesktopComposeUiTest(width, 900) {
        val dir = Files.createTempDirectory("pc").toFile().also { Store(it).saveData(data()) }
        lateinit var state: AppState
        val nav = Nav()
        setContent {
            val scope = rememberCoroutineScope()
            state = remember { AppState(TestPlatform(dir), scope) }
            Box(Modifier.testTag("fenster").onPreviewKeyEvent { handleShortcut(it, state, nav) }.focusable()) { App(state, nav) }
        }
        waitForIdle()
        test(state, nav)
    }

    /** Im echten Fenster kommen Tasten auch ohne Fokus an, hier braucht der Rahmen ihn. */
    private fun ComposeUiTest.ctrl(k: Key) { onNodeWithTag("fenster").requestFocus(); onNodeWithTag("fenster").performKeyInput { withKeyDown(Key.CtrlLeft) { pressKey(k) } }; waitForIdle() }

    @Test fun tastenkuerzel() = pc { state, nav ->
        ctrl(Key.Two); assertEquals(Tab.PLAN, nav.tab)
        onNodeWithText("KW", substring = true).assertIsDisplayed()
        ctrl(Key.F); assertEquals(Tab.REZEPTE, nav.tab)
        onAllNodes(hasSetTextAction())[0].assertIsFocused()
        ctrl(Key.N); assertTrue(nav.top is Screen.RecipeEdit)
        onNode(hasSetTextAction() and hasText("Titel")).performTextInput("Neu per Taste")
        waitForIdle()
        // Ungespeichert: Bereichswechsel fragt nach, statt die Eingabe zu verwerfen
        ctrl(Key.Four); assertTrue(nav.top is Screen.RecipeEdit)
        nav.saveAction!!.invoke(); waitForIdle()
        assertTrue(state.data.liveRecipes.any { it.title == "Neu per Taste" })
        assertNull(nav.saveAction)
    }

    @Test fun tabelleSortieren() = pc { state, nav ->
        nav.select(Tab.VORRAT); waitForIdle()
        onNodeWithContentDescription("Als Tabelle").performClick(); waitForIdle()
        assertTrue(state.settings.pantryTable)
        fun y(t: String) = onNodeWithText(t).getBoundsInRoot().top.value
        assertTrue(y("Zucker") < y("Apfelmus") && y("Apfelmus") < y("Mehl"))      // Haltbar bis, ohne Datum unten
        onNodeWithText("Haltbar bis").performClick(); waitForIdle()
        assertTrue(y("Apfelmus") < y("Zucker") && y("Zucker") < y("Mehl"))
        onNodeWithText("Name").performClick(); waitForIdle()
        assertTrue(y("Apfelmus") < y("Mehl") && y("Mehl") < y("Zucker"))
    }

    @Test fun zutatenBleibenStehen() = pc { state, nav ->
        state.saveRecipe(Recipe(id = "lang", title = "Lang", ingredients = List(5) { "Zutat $it" }, steps = List(30) { "Schritt $it " + "bla ".repeat(60) }.joinToString("\n\n")))
        nav.push(Screen.RecipeDetail("lang")); waitForIdle()
        onNodeWithTag("fenster").performMouseInput { moveTo(androidx.compose.ui.geometry.Offset(900f, 700f)); repeat(20) { scroll(3f) } }
        waitForIdle()
        onNodeWithText("Zubereitung").assertIsNotDisplayed()
        onNodeWithText("Zutat 4").assertIsDisplayed()
        onNodeWithText("Zutaten").assertIsDisplayed()
    }

    @Test fun schmalesFensterBehaeltLeiste() = pc(900) { _, _ ->
        onNodeWithText("Neues Rezept").assertDoesNotExist()
        onNodeWithText("Mehr").assertIsDisplayed()
    }
}
