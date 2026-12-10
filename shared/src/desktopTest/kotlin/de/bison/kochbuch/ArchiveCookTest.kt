package de.bison.kochbuch

import de.bison.kochbuch.data.*
import de.bison.kochbuch.food.*
import de.bison.kochbuch.plan.*
import de.bison.kochbuch.ui.shelvesOf
import java.time.LocalDate
import kotlin.test.*

class ArchiveCookTest {
    private fun p(name: String, amount: String = "", count: Int? = null, min: Int? = null, loc: String = "", id: String = name, photo: String = "") =
        PantryItem(id = id, name = name, amount = amount, count = count, minCount = min, location = loc, photo = photo, updatedAt = 1)
    private fun r(vararg l: String) = Recipe(title = "Test", ingredients = l.toList())

    // ---- Archiv
    @Test fun archivBleibtErhaltenUndIstNichtImVorrat() {
        val d = CookbookData(pantry = archiveItems(listOf(p("Mehl", photo = "f1"), p("Reis")), setOf("Mehl"), 5))
        assertEquals(listOf("Reis"), d.livePantry.map { it.name })
        assertEquals(listOf("Mehl"), d.archivedPantry.map { it.name })
        assertTrue("f1" in d.photoIds)
        assertEquals(d, decodeData(encodeData(d)))
    }
    @Test fun alteDateiOhneArchivFeld() {
        val d = decodeData("""{"pantry":[{"id":"a","name":"Alt","deleted":true,"updatedAt":3}]}""".toByteArray())
        assertTrue(d.archivedPantry.isEmpty() && d.livePantry.isEmpty())
    }
    @Test fun alteAppVersionVerliertArchivNicht() {
        val mine = CookbookData(pantry = archiveItems(listOf(p("Mehl")), setOf("Mehl"), 5))
        val stripped = mine.copy(pantry = mine.pantry.map { it.copy(archivedAt = null) })
        assertEquals(1, merge(mine, stripped).archivedPantry.size)
        // Endgültig gelöscht (neuerer Zeitstempel) gewinnt trotzdem
        assertEquals(0, merge(mine, stripped.copy(pantry = stripped.pantry.map { it.copy(updatedAt = 9) })).archivedPantry.size)
    }
    @Test fun nurEinArchivEintragJeArtikel() {
        val l = archiveItems(archiveItems(listOf(p("Milch", id = "1"), p("Milch", id = "2")), setOf("1"), 5), setOf("2"), 6)
        assertEquals(listOf("2"), CookbookData(pantry = l).archivedPantry.map { it.id })
    }
    @Test fun einkaufHoltAusDemArchiv() {
        val alt = p("Mehl", "200 g", loc = "Keller", photo = "f").copy(bestBefore = "2020-01-01")
        val l = mergeIntoPantry(archiveItems(listOf(alt), setOf("Mehl"), 5), listOf(ShoppingItem(name = "mehl", amount = "1 kg")), 7)
        assertEquals(1, l.size)
        l[0].let { assertFalse(it.deleted); assertNull(it.archivedAt); assertEquals("1 kg", it.amount); assertEquals("", it.bestBefore); assertEquals("Keller", it.location) }
    }
    @Test fun zurueckLeertNurAbgelaufenes() {
        val t = LocalDate.of(2026, 12, 10)
        assertEquals("", unarchived(p("A").copy(bestBefore = "2026-01-01", deleted = true, archivedAt = 1), t).bestBefore)
        assertEquals("2027-01", unarchived(p("A").copy(bestBefore = "2027-01", deleted = true, archivedAt = 1), t).bestBefore)
    }

    // ---- Kochen
    @Test fun mengenWerdenAbgezogen() {
        val uses = cookUses(r("500 g Mehl", "50 g Mehl", "2 EL Öl", "1 Prise Salz", "3 Eier"),
            listOf(p("Weizenmehl", "1 kg"), p("Öl", "500 ml"), p("Salz", "500 g"), p("Eier", "10 Stück"), p("Reis")))
        assertEquals(mapOf("Weizenmehl" to "450 g", "Öl" to "470 ml", "Salz" to null, "Eier" to "7 Stück"), uses.associate { it.item.name to it.less?.amount })
        assertEquals(mapOf("Weizenmehl" to CookAction.NICHTS, "Öl" to CookAction.WENIGER, "Salz" to CookAction.NICHTS, "Eier" to CookAction.WENIGER),
            uses.associate { it.item.name to it.suggested })   // „Mehl“ ≠ „Weizenmehl“: nur anbieten, nicht vorauswählen
    }
    @Test fun zubereitungIstKeineZutat() {
        val v = listOf(p("Kreuzkümmel (Cumin) gemahlen", "35g"), p("Paprikapulver"), p("Rapsöl", "1l"))
        assertNull(inPantry("2 EL gemahlener Ceylon-Zimt", v))
        assertNull(inPantry("2 TL Gemüsebrühe-Pulver", v))
        assertEquals("Rapsöl", inPantry("2 EL Öl", v)?.name)
    }
    @Test fun kochenAnwenden() {
        val d = CookbookData(pantry = listOf(p("Mehl", "1 kg"), p("Tofu"), p("Passata", count = 2, min = 2), p("Hefe", count = 1)))
        val uses = cookUses(r("500 g Mehl", "200 g Tofu", "1 Dose Passata", "1 Würfel Hefe"), d.pantry)
        assertEquals(4, uses.size)
        val n = applyCooked(d, uses, mapOf("Mehl" to CookAction.WENIGER, "Tofu" to CookAction.LEER, "Passata" to CookAction.WENIGER), false, 9)
        assertEquals("500 g", n.livePantry.first { it.name == "Mehl" }.amount)
        assertEquals(listOf("Tofu"), n.archivedPantry.map { it.name })
        assertEquals(1, n.livePantry.first { it.name == "Passata" }.count)
        assertEquals(listOf("Passata"), n.liveShopping.map { it.name })   // unter Mindestbestand
        assertEquals(1, n.livePantry.first { it.name == "Hefe" }.count)
        assertEquals(setOf("Tofu", "Passata"), applyCooked(d, uses, mapOf("Tofu" to CookAction.LEER, "Passata" to CookAction.LEER), true, 9).liveShopping.map { it.name }.toSet())
    }

    // ---- Umrechnen
    @Test fun mengenLesen() {
        fun q(s: String) = parseQuantity(s)!!.let { "${Math.round(it.value * 100) / 100.0} ${it.unit} ${it.name}" }
        assertEquals("1.5 tl Pfeffer", q("1 ½ TL Pfeffer"))
        assertEquals("1.0 tl Salz", q("½ - 1 TL Salz"))
        assertEquals("0.5 tl Paprikapulver", q("1/2 TL Paprikapulver"))
        assertEquals("1.5 el Öl", q("1 1/2 EL Öl"))
        assertEquals("3.0 el Öl", q("2-3 EL Öl"))
        assertEquals("1250.0 g Mehl", q("1,25 kg Mehl"))
        assertEquals("1000.0 g Mehl", q("1.000 g Mehl"))
        assertEquals("0.5 würfel Hefe", q("½ Würfel Hefe"))
        assertEquals("3.0 stück Knoblauchzehen", q("3 Knoblauchzehen"))
        assertEquals("2.0 pck Backpulver", q("2 Pck. Backpulver"))
        assertNull(parseQuantity("Salz und Pfeffer"))
        assertNull(quantityIn("1 Dose Tomaten", "g"))
    }
    @Test fun umrechnungen() {
        val g = conversionsFor(listOf("500 g Mehl", "½ Würfel Hefe", "8 EL Bratöl", "2 EL Weizenmehl", "3 Knoblauchzehen (gehackt)", "10 g Meersalz", "Teig:", "2 TL Gemüsebrühe-Pulver"),
            "Bei 180 °C backen.")
        val rows = g.first().rows.toMap()
        assertEquals("≈ 21 g", rows["½ Würfel Hefe"])
        assertEquals("≈ 120 ml (110 g)", rows["8 EL Bratöl"])
        assertEquals("≈ 20 g", rows["2 EL Weizenmehl"])
        assertEquals("≈ 12 g", rows["3 Knoblauchzehen"])
        assertEquals("≈ 2 TL", rows["10 g Meersalz"])
        assertEquals("≈ 8 g", rows["2 TL Gemüsebrühe-Pulver"])
        assertNull(rows["500 g Mehl"])
        assertEquals("1-2 EL Öl" to "≈ 15–30 ml", conversionsFor(listOf("1-2 EL Öl"), "").first().rows.first())
        assertEquals(listOf("Zutaten dieses Rezepts", "Hefe", "Brühe", "Backofen", "Grundmaße"), g.map { it.title })
        assertTrue(conversionsFor(listOf("Salz"), "Rühren.").isEmpty())
        assertTrue(conversionsFor(listOf("2 EL Hefeflocken"), "").none { it.title == "Hefe" })
    }

    // ---- Regale
    @Test fun regaleNachLagerort() {
        val s = shelvesOf(listOf(p("A"), p("B", loc = "Keller"), p("C", loc = "Kühlschrank"), p("D", loc = "kühlschrank ")))
        assertEquals(listOf("Kühlschrank" to 2, "Keller" to 1, "Ohne Lagerort" to 1), s.map { it.name to it.stacks.size })
    }
}
