package de.bison.kochbuch

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.test.*
import de.bison.kochbuch.ui.App
import de.bison.kochbuch.ui.Nav
import de.bison.kochbuch.ui.Tab
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Platform-Attrappe für UI-Tests (Bilder über Skia, keine Dialoge). */
class TestPlatform(override val storageDir: File) : Platform {
    override val isAndroid = false
    override fun decodeImage(file: File, maxSize: Int): ImageBitmap? =
        runCatching { org.jetbrains.skia.Image.makeFromEncoded(file.readBytes()).toComposeImageBitmap() }.getOrNull()
    override fun decodeImageBytes(bytes: ByteArray, maxSize: Int): ImageBitmap? =
        runCatching { org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap() }.getOrNull()
    override fun toJpeg(bytes: ByteArray, maxSize: Int): ByteArray? = runCatching {
        org.jetbrains.skia.Image.makeFromEncoded(bytes).encodeToData(org.jetbrains.skia.EncodedImageFormat.JPEG, 85)!!.bytes
    }.getOrNull()
    override suspend fun pickImages(): List<ByteArray> = emptyList()
    var pdf: ByteArray? = null
    override suspend fun pickPdf(): ByteArray? = pdf
    override fun pdfText(pdf: ByteArray): String = desktopPdfText(pdf)
    override fun shareText(subject: String, text: String): String? = null
    override fun printHtml(title: String, html: String) {}
    override fun openUrl(url: String) {}
}

@OptIn(ExperimentalTestApi::class)
class PantryUiTest {
    /** Lebensmittel aus der Grundliste und (mit Netz) aus Open Food Facts in den Vorrat legen. */
    @Test fun vorratAnlegen() = runComposeUiTest {
        val dir = Files.createTempDirectory("ui").toFile()
        lateinit var state: AppState
        val nav = Nav().apply { select(Tab.VORRAT) }
        setContent {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            state = androidx.compose.runtime.remember { AppState(TestPlatform(dir), scope) }
            App(state, nav)
        }
        // 1) Grundliste
        onNode(hasSetTextAction()).performTextInput("Zwieb")
        waitForIdle()
        onAllNodesWithText("Zwiebeln")[0].performClick()
        waitForIdle()
        // MHD nur als Jahr, Laden mit Ort
        onNode(hasSetTextAction() and hasText("Mindesthaltbar bis")).performTextInput("2027")
        onNode(hasSetTextAction() and hasText("Laden")).performTextInput("Rewe")
        onNode(hasSetTextAction() and hasText("Ort")).performTextInput("Augsburg")
        waitForIdle()
        onNodeWithText("Gilt bis Ende 2027").assertExists()
        onNodeWithText("Speichern").performClick()
        waitForIdle()
        val z = state.data.livePantry.single { it.name == "Zwiebeln" }
        assertEquals("2027", z.bestBefore)
        assertEquals("Rewe" to "Augsburg", z.shop to z.shopPlace)

        // 2) Open Food Facts (Produktfoto wird nach dem Speichern geladen)
        if (System.getenv("KOCHBUCH_UI_NETZ") == "1") {
            onNode(hasSetTextAction()).performTextInput("Haferflocken")
            waitUntil(timeoutMillis = 15_000) { onAllNodesWithText("wurzener", substring = true, ignoreCase = true).fetchSemanticsNodes().isNotEmpty() }
            onAllNodesWithText("wurzener", substring = true, ignoreCase = true)[0].performClick()
            waitForIdle()
            onNodeWithText("Speichern").performClick()
            waitUntil(timeoutMillis = 20_000) { state.data.livePantry.any { it.photo.isNotBlank() } }
            assertTrue(state.data.livePantry.any { it.name.contains("Hafer") && it.photo.isNotBlank() })
        }
    }

    /** Haushalt: „−“ auf der Kachel unter den Mindestbestand → Artikel steht auf der Einkaufsliste. */
    @Test fun haushaltMindestbestand() = runComposeUiTest {
        val dir = Files.createTempDirectory("ui").toFile()
        lateinit var state: AppState
        val nav = Nav().apply { select(Tab.VORRAT) }
        setContent {
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            state = androidx.compose.runtime.remember { AppState(TestPlatform(dir), scope) }
            App(state, nav)
        }
        waitForIdle()
        state.savePantry(de.bison.kochbuch.data.PantryItem(name = "Spülmittel", category = "Putz- & Spülmittel", count = 1, minCount = 1))
        onNodeWithText("Haushalt").performClick()
        waitForIdle()
        onNodeWithText("1 / 1").assertExists()
        onNodeWithContentDescription("Einen weniger").performClick()
        waitForIdle()
        assertEquals(0, state.data.livePantry.single().count)
        assertTrue(state.data.liveShopping.any { it.name == "Spülmittel" && !it.done })
        // nochmal einkaufen → Bestand wieder 1, kein zweiter Eintrag
        state.saveShopping(state.data.liveShopping.single().copy(done = true))
        state.moveDoneToPantry()
        waitForIdle()
        assertEquals(1, state.data.livePantry.single().count)
    }
}
