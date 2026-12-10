package de.bison.kochbuch

import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.toAwtImage
import androidx.compose.ui.test.*
import de.bison.kochbuch.data.*
import de.bison.kochbuch.importer.*
import de.bison.kochbuch.ui.*
import org.apache.pdfbox.pdmodel.*
import org.apache.pdfbox.pdmodel.common.PDRectangle
import org.apache.pdfbox.pdmodel.font.*
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import kotlin.test.*

/** Erfundener REWE-eBon im üblichen Aufbau; echte Bons gehören nicht ins Repo. Derselbe Text steht in web/test/bon.test.mjs. */
class ReceiptTest {
    private val text = """
             REWE Markt GmbH
              Beispielweg 1
           12345 Musterstadt
         UID Nr.: DE000000000
                                   EUR
        H-MILCH 3,5%                     3,45 B
                      3 Stk x   1,15
        JA! WEIZENMEHL                   0,79 B
        APFEL GRANNY SMI                 1,97 B
          0,792 kg x    2,49 EUR/kg
        KARTOFFELN                       2,98 B
          1,490 kg x    2,00 EUR/kg
        KAESEAUFSCHNITT                  1,99 B
        PIZZA SALAMI                     2,29 B
        JOGHURT NATUR                    0,55 B
        JOGHURT NATUR                    0,55 B
        COLA ZERO                        1,29 A
        PFAND 0,25 EUR                   0,25 A *
        PAPIERTRAGETASCHE                0,20 A
        LEERGUT EINWEG                  -0,50 A *
        Rabatt 5%                       -0,10 B
        --------------------------------------
        SUMME                   EUR     15,71
        ======================================
        Geg. EC-Cash            EUR     15,71
        Steuer %          Netto     Steuer   Brutto
        A= 19,0%           1,04       0,20     1,24
         10.12.2026     17:25     Bon-Nr.:933
         Markt:0001     Kasse:3   Bed.:101010
    """.trimIndent()

    @Test fun bonLesen() {
        val r = parseReceipt(text)!!
        assertEquals(listOf("REWE", "Musterstadt", "2026-12-10", "rewe:0001:2026-12-10:17:25:3:933"), listOf(r.shop, r.place, r.date, r.id))
        assertTrue(r.checked); assertEquals(1571, r.sum)
        assertEquals(listOf("H-MILCH 3,5%|3|", "JA! WEIZENMEHL|1|", "APFEL GRANNY SMI|1|792 g", "KARTOFFELN|1|1,49 kg", "KAESEAUFSCHNITT|1|", "PIZZA SALAMI|1|",
            "JOGHURT NATUR|2|", "COLA ZERO|1|", "PAPIERTRAGETASCHE|1|"), r.lines.map { "${it.raw}|${it.qty}|${it.weight}" })
        assertFalse(parseReceipt(text.replace("SUMME                   EUR     15,71", "SUMME                   EUR     16,71"))!!.checked)
        assertNull(parseReceipt("EDEKA\nMILCH 1,00 B\nSUMME EUR 1,00")); assertNull(parseReceipt("REWE Angebote der Woche"))
    }

    @Test fun zuordnen() {
        fun m(raw: String, name: String) = receiptMatch(raw, name) >= 0.5
        assertTrue(m("H-MILCH GVO-FREI", "Milch") && m("JA! WEIZENMEHL", "Mehl") && m("APFEL GRANNY SMI", "Äpfel") && m("BIO EIER M+L KLA", "Eier"))
        assertTrue(m("SONNTAGSBROETCH.", "Sonntagsbrötchen") && m("KUECHENTUECHER", "Küchentücher") && m("ZWIEBEL", "Zwiebeln"))
        assertFalse(m("PIZZA SALAMI", "Salami") || m("KOKOSMILCH", "Kokosraspel") || m("BUTTERTOAST", "Butter") || m("ORANGENSAFT", "Orangen"))
        assertEquals(listOf("Käseaufschnitt", "Birne Grün", "Cola Zero"), listOf("KAESEAUFSCHNITT", "BIRNE GRUEN", "COLA ZERO").map(::receiptName))
    }

    private val start = CookbookData(
        pantry = listOf(PantryItem(id = "m", name = "Milch", category = "Milch & Käse", location = "Kühlschrank", bestBefore = "2026-12-12", shop = "Rewe"),
            PantryItem(id = "k", name = "Kartoffeln", category = "Gemüse", location = "Keller", count = 1)),
        shopping = listOf(ShoppingItem(id = "s1", name = "Milch", category = "Milch & Käse"), ShoppingItem(id = "s2", name = "Mehl", category = "Backzutaten", done = true), ShoppingItem(id = "s3", name = "Salami")),
    )

    @Test fun uebernehmen() {
        val r = parseReceipt(text)!!
        val p = receiptPicks(r, start)
        assertEquals(listOf("s1", "s2"), p.mapNotNull { it.shopId }); assertFalse(p.last().on)
        val d = applyReceipt(start, r, p.map { if (it.line.raw == "COLA ZERO") it.copy(on = false) else if (it.line.raw == "PIZZA SALAMI") it.copy(name = "Salamipizza") else it }, 9)
        assertEquals(listOf("Salami"), d.liveShopping.map { it.name })
        val milk = d.livePantry.filter { it.name == "Milch" }
        assertEquals(listOf<Any?>(null to "2026-12-12", 3 to ""), milk.map { it.count to it.bestBefore })
        assertEquals(listOf("Rewe", "Musterstadt", "2026-12-10", "Kühlschrank"), milk[1].run { listOf(shop, shopPlace, boughtAt, location) })
        assertEquals(2, d.livePantry.single { it.name == "Kartoffeln" }.count)
        assertEquals(0, d.livePantry.count { it.name.contains("Cola") || it.name.contains("tasche") })
        // beim nächsten Bon sind Name und Abwahl gemerkt
        val q = receiptPicks(r, d).associateBy { it.line.raw }
        assertEquals("Salamipizza", q["PIZZA SALAMI"]!!.name); assertFalse(q["COLA ZERO"]!!.on); assertTrue(d.receipts.any { it.id == r.id })
        assertEquals(d, decodeData(encodeData(d))); assertEquals(d.receiptNames.toSet(), merge(d, start).receiptNames.toSet())
    }

    private fun pdf(): ByteArray = PDDocument().use { doc ->
        val page = PDPage(PDRectangle(283f, 842f)); doc.addPage(page)
        PDPageContentStream(doc, page).use { c ->
            c.setFont(PDType1Font(Standard14Fonts.FontName.COURIER), 9f)
            text.lines().forEachIndexed { i, l -> c.beginText(); c.newLineAtOffset(10f, 820f - i * 11); c.showText(l); c.endText() }
        }
        ByteArrayOutputStream().also { doc.save(it) }.toByteArray()
    }

    @Test fun pdfLesen() = assertEquals(parseReceipt(text), parseReceipt(desktopPdfText(pdf())))

    /** Eigene Bons prüfen: KOCHBUCH_BON=<ordner>, optional KOCHBUCH_BON_OUT=<datei> zum Vergleich mit der Website. */
    @Test fun echteBons() {
        val dir = System.getenv("KOCHBUCH_BON")?.let(::File) ?: return
        val out = dir.listFiles()!!.filter { it.extension == "pdf" }.sorted().joinToString("\n") { f ->
            val r = parseReceipt(desktopPdfText(f.readBytes())) ?: return@joinToString "${f.name}: nicht lesbar"
            "${f.name} ${r.id} ${r.place} ${r.sum} ${r.checked}\n" + receiptPicks(r, CookbookData()).joinToString("\n") { "  ${it.line.raw} | ${it.line.qty} | ${it.line.weight} | ${it.line.cents} | ${it.name} | ${it.category} | ${it.on}" }
        }
        System.getenv("KOCHBUCH_BON_OUT")?.let { File(it).writeText(out + "\n") } ?: println(out)
    }

    @OptIn(ExperimentalTestApi::class)
    private fun flow(width: Int) = runDesktopComposeUiTest(width, 900) {
        val platform = TestPlatform(Files.createTempDirectory("bon").toFile()).also { Store(it.storageDir).saveData(start); it.pdf = pdf() }
        lateinit var state: AppState
        fun shot(n: String) = System.getenv("KOCHBUCH_FLOW")?.let { javax.imageio.ImageIO.write(onAllNodes(isRoot()).onLast().captureToImage().toAwtImage(), "png", File(it, "$n-$width.png")) }
        setContent { val scope = rememberCoroutineScope(); state = remember { AppState(platform, scope) }; App(state, Nav().apply { select(Tab.EINKAUF) }) }
        waitForIdle(); shot("bon-liste")
        onNodeWithText("REWE-Bon").performClick()
        waitUntil(timeoutMillis = 5000) { state.receipt != null }; waitForIdle(); shot("bon")
        onNodeWithText("REWE · Musterstadt · 10.12.2026 · 15,71 €").assertIsDisplayed()
        onNodeWithText("2 von der Einkaufsliste erledigt").assertIsDisplayed()
        onNodeWithText("Käseaufschnitt").performClick(); waitForIdle(); shot("bon-aendern")
        onNodeWithText("Name im Kochbuch").performTextReplacement("Gouda"); onNodeWithText("Fertig").performClick(); waitForIdle()
        onNodeWithText("Gouda").assertIsDisplayed()
        onNodeWithText("8 in den Vorrat").performClick(); waitForIdle()
        assertEquals(1, state.data.liveShopping.size); assertTrue(state.data.livePantry.any { it.name == "Gouda" && it.boughtAt == "2026-12-10" })
        // derselbe Bon noch einmal → Warnung
        onNodeWithText("REWE-Bon").performClick(); waitUntil(timeoutMillis = 5000) { state.receipt != null }; waitForIdle()
        onNodeWithText("schon übernommen", substring = true).assertIsDisplayed()
        onAllNodesWithContentDescription("Schließen").onLast().performClick(); waitForIdle()
        state.messageAction!!.second(); waitForIdle()
        assertEquals(setOf("Milch", "Kartoffeln"), state.data.livePantry.map { it.name }.toSet()); assertEquals(3, state.data.liveShopping.size)
        assertTrue(state.data.receipts.all { it.deleted })
        platform.pdf = "kaputt".toByteArray(); onNodeWithText("REWE-Bon").performClick()
        waitUntil(timeoutMillis = 5000) { state.message == "Diese PDF lässt sich nicht lesen" }
    }

    @Test fun handy() = flow(412)
    @Test fun pc() = flow(1280)
}
