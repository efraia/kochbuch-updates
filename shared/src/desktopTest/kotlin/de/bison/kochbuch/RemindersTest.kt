package de.bison.kochbuch

import de.bison.kochbuch.data.CookbookData
import de.bison.kochbuch.data.PantryItem
import de.bison.kochbuch.food.*
import java.time.LocalDate
import kotlin.test.*

class RemindersTest {
    private val today = LocalDate.of(2026, 12, 9)
    private fun item(id: String, until: String, count: Int? = null) = PantryItem(id = id, name = id, bestBefore = until, count = count)
    private fun due(vararg p: PantryItem, seen: Set<String> = emptySet(), day: LocalDate = today) =
        dueReminders(CookbookData(pantry = p.toList()), 3, seen, day)

    @Test
    fun fenster() {
        val r = due(item("Heute", "2026-12-09"), item("Bald", "2026-12-12"), item("Spaeter", "2026-12-13"),
            item("Verpasst", "2026-12-06"), item("Alt", "2026-12-05"), item("Leer", "2026-12-09", 0), item("Ohne", ""))
        assertEquals(listOf("Verpasst", "Heute", "Bald"), r.map { it.name })
        assertEquals("3 Vorräte laufen ab", reminderTitle(r))
        assertEquals("Heute – heute", reminderLines(r)[1])
    }

    @Test
    fun jederHoechstensZweimal() {
        val milch = item("Milch", "2026-12-12")
        val first = due(milch)
        assertEquals("Milch läuft in 3 Tagen ab", reminderTitle(first))
        val seen = first.map { it.key }.toSet()
        assertTrue(due(milch, seen = seen, day = today.plusDays(1)).isEmpty())
        val last = due(milch, seen = seen, day = today.plusDays(3))
        assertEquals("Milch läuft heute ab", reminderTitle(last))
        assertTrue(due(milch, seen = seen + last.map { it.key }, day = today.plusDays(4)).isEmpty())
    }

    @Test
    fun oeffnenVerkuerztUndMeldetNeu() {
        val zu = item("Sahne", "2026-12-12")
        val seen = due(zu).map { it.key }.toSet()
        val auf = zu.copy(openedAt = "2026-12-08", openDays = 2)
        assertEquals("Sahne läuft morgen ab", reminderTitle(due(auf, seen = seen)))
    }

    @Test
    fun einmalAmTagAbAcht() {
        val dir = java.nio.file.Files.createTempDirectory("erinnerung").toFile()
        try {
            val store = de.bison.kochbuch.data.Store(dir)
            store.saveData(CookbookData(pantry = listOf(item("Milch", "2026-12-12"))))
            var shown = 0; var works = true
            fun run(h: Int, d: LocalDate = today, force: Boolean = false) =
                runReminderCheck(dir, force, d.atTime(h, 5)) { if (works) shown++; works }
            assertEquals(0, run(9)) // ausgeschaltet
            store.saveSettings(de.bison.kochbuch.data.Settings(remindExpiry = true))
            assertEquals(0, run(7))
            works = false; assertEquals(-1, run(8)); works = true // gescheitert → nächster Lauf holt nach
            assertEquals(1, run(10)); assertEquals(0, run(12)); assertEquals(0, run(8, today.plusDays(1)))
            assertEquals(1, run(12, today.plusDays(1), force = true))
            assertEquals(1, run(8, today.plusDays(3)))
            assertEquals(3, shown)
        } finally { dir.deleteRecursively() }
    }

    @Test
    fun monatsgenauUndAufraeumen() {
        assertEquals(1, due(item("Nudeln", "2026-12"), day = LocalDate.of(2026, 12, 31)).size)
        assertEquals(setOf("a|x|bald"), pruneNotified(setOf("a|x|bald", "weg|x|bald"), CookbookData(pantry = listOf(item("a", "")))))
    }
}
