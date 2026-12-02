package de.bison.kochbuch

import de.bison.kochbuch.update.*
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class UpdateTest {
    @Test
    fun nextcloudFreigabe() {
        assertEquals("https://cloud.example.de/s/AbC123/download?path=%2F&files=version.json",
            updateFileUrl("https://cloud.example.de/s/AbC123", "version.json"))
        assertEquals("https://cloud.example.de/s/AbC123/download?path=%2F&files=Kochbuch%200.5.apk",
            updateFileUrl("https://cloud.example.de/index.php/s/AbC123/", "Kochbuch 0.5.apk"))
    }

    @Test
    fun normalerOrdner() {
        assertEquals("http://localhost:8000/version.json", updateFileUrl("http://localhost:8000/", "version.json"))
        assertEquals("https://example.de/upd/a.zip", updateFileUrl("https://example.de/upd", "a.zip"))
    }

    @Test
    fun versionJson() {
        val i = de.bison.kochbuch.data.json.decodeFromString(UpdateInfo.serializer(),
            """{"version":"0.5.0","versionCode":5,"android":{"file":"k.apk","sha256":"ab"},"unbekannt":1}""")
        assertEquals("k.apk", i.fileFor(UpdateTarget.ANDROID)?.file)
        assertNull(i.fileFor(UpdateTarget.WINDOWS))
    }

    @Test
    fun pruefsumme() {
        val f = File.createTempFile("upd", ".txt").apply { writeText("abc"); deleteOnExit() }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256(f))
    }
}
