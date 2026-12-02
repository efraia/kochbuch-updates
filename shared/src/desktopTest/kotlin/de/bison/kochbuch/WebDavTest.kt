package de.bison.kochbuch

import de.bison.kochbuch.data.*
import de.bison.kochbuch.sync.SyncException
import de.bison.kochbuch.sync.backendFor
import de.bison.kochbuch.sync.syncNow
import java.nio.file.Files
import kotlin.test.*

/** Läuft nur, wenn KOCHBUCH_DAV_SERVER gesetzt ist (z. B. lokaler wsgidav). */
class WebDavTest {
    private val server = System.getenv("KOCHBUCH_DAV_SERVER")

    private fun settings(pw: String = "geheim", folder: String) = Settings(
        syncMode = SyncMode.WEBDAV, webdavServer = server!!, webdavUser = "tester", webdavPassword = pw, webdavFolder = folder,
    )

    @Test fun zweiGeraete() {
        if (server == null) return
        val folder = "Kochbuch Test ${System.nanoTime()}"
        val s = settings(folder = folder)
        val pc = Store(Files.createTempDirectory("dav-pc").toFile())
        val handy = Store(Files.createTempDirectory("dav-handy").toFile())
        val foto = pc.savePhoto(ByteArray(5000) { it.toByte() })
        val r1 = syncNow(backendFor(s)!!, pc, CookbookData(recipes = listOf(Recipe(id = "r", title = "Gulasch", photos = listOf(foto)))))
        assertEquals(1, r1.uploaded)
        val r2 = syncNow(backendFor(s)!!, handy, CookbookData(pantry = listOf(PantryItem(id = "p", name = "Salz"))))
        assertEquals(1, r2.downloaded)
        assertContentEquals(pc.photoFile(foto).readBytes(), handy.photoFile(foto).readBytes())
        val r3 = syncNow(backendFor(s)!!, pc, r1.data)
        assertEquals(1, r3.data.livePantry.size)
        assertEquals(0, r3.uploaded)
    }

    @Test fun falschesPasswort() {
        if (server == null) return
        val e = assertFailsWith<SyncException> {
            syncNow(backendFor(settings(pw = "falsch", folder = "x"))!!, Store(Files.createTempDirectory("dav").toFile()), CookbookData())
        }
        assertTrue(e.message!!.contains("401"), e.message)
    }
}
