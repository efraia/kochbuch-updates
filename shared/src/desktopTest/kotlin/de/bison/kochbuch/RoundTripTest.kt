package de.bison.kochbuch

import de.bison.kochbuch.data.*
import de.bison.kochbuch.sync.backendFor
import de.bison.kochbuch.sync.syncNow
import java.nio.file.Files
import kotlin.test.*

/**
 * Abgleich mit der Nextcloud-App (lokaler Test-Container): KOCHBUCH_NC_ROUNDTRIP=http://127.0.0.1:8080
 * Schritt 1 liest, was die Web-App geschrieben hat, und schreibt selbst etwas dazu.
 */
class RoundTripTest {
    private val server = System.getenv("KOCHBUCH_NC_ROUNDTRIP")

    @Test fun mitWebApp() {
        if (server == null) return
        val s = Settings(syncMode = SyncMode.WEBDAV, webdavServer = server, webdavUser = "tester",
            webdavPassword = "geheimpass123", webdavFolder = "Dokumente/Kochbuch")
        val store = Store(Files.createTempDirectory("rt").toFile())
        val r = syncNow(backendFor(s)!!, store, CookbookData())
        val web = r.data.recipe("r1")
        assertNotNull(web, "Rezept aus der Web-App fehlt")
        assertEquals(20, web.timeMinutes)
        assertEquals("r1", r.data.livePlan.single().recipeId)
        // App-seitige Änderungen: Vorrat neu, Rezept umbenannt, Planeintrag gelöscht
        val changed = r.data.copy(
            pantry = r.data.pantry + PantryItem(id = "p-app", name = "Mehl", category = "Backzutaten"),
            recipes = r.data.recipes.map { if (it.id == "r1") it.copy(title = "Testsuppe (App)", updatedAt = now()) else it },
            plan = r.data.plan.map { it.copy(deleted = true, updatedAt = now()) },
        )
        syncNow(backendFor(s)!!, store, changed)
    }
}

class RoundTripLesenTest {
    /** Alles, was die Weboberfläche geschrieben hat, muss die App lesen können – inklusive Fotos. */
    @Test fun liestWebDaten() {
        val server = System.getenv("KOCHBUCH_NC_ROUNDTRIP") ?: return
        val s = Settings(syncMode = SyncMode.WEBDAV, webdavServer = server, webdavUser = "tester",
            webdavPassword = "geheimpass123", webdavFolder = "Dokumente/Kochbuch")
        val store = Store(Files.createTempDirectory("rt2").toFile())
        val r = syncNow(backendFor(s)!!, store, CookbookData())
        println("APP LIEST: ${r.data.liveRecipes.size} Rezepte, ${r.data.livePantry.size} Vorrat, ${r.data.livePlan.size} Plan, ${r.data.liveShopping.size} Einkauf, ${r.downloaded} Fotos geladen")
        val web = r.data.liveRecipes.first { it.title.endsWith("(Web)") }
        assertNull(web.timeMinutes, "geleerte Zeit muss weg sein")
        assertTrue(web.favorite)
        assertTrue(r.data.livePantry.any { it.photo.isNotBlank() && store.photoFile(it.photo).exists() })
        assertTrue(r.data.liveRecipes.filter { it.photos.isNotEmpty() }.all { store.photoFile(it.photos.first()).exists() })
    }
}
