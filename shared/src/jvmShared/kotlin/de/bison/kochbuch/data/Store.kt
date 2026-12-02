package de.bison.kochbuch.data

import kotlinx.serialization.json.Json
import java.io.File

val json = Json {
    ignoreUnknownKeys = true
    encodeDefaults = true
    prettyPrint = true
    explicitNulls = false
}

const val DATA_FILE = "kochbuch.json"
const val PHOTO_DIR = "bilder"

fun encodeData(d: CookbookData): ByteArray = json.encodeToString(CookbookData.serializer(), d).toByteArray()
fun decodeData(b: ByteArray): CookbookData = json.decodeFromString(CookbookData.serializer(), b.decodeToString())

/** Lokale Ablage: Datenbank-JSON, Einstellungen und Fotos im App-Ordner. */
class Store(val dir: File) {
    val photoDir = File(dir, PHOTO_DIR).apply { mkdirs() }
    private val dataFile = File(dir, DATA_FILE)
    private val settingsFile = File(dir, "einstellungen.json")

    init { dir.mkdirs() }

    fun loadData(): CookbookData = runCatching { decodeData(dataFile.readBytes()) }.getOrElse {
        if (dataFile.exists()) dataFile.copyTo(File(dir, "kochbuch-defekt-${now()}.json"), overwrite = true)
        CookbookData()
    }

    @Synchronized
    fun saveData(d: CookbookData) = writeAtomic(dataFile, encodeData(d))

    fun loadSettings(): Settings = runCatching {
        json.decodeFromString(Settings.serializer(), settingsFile.readText())
    }.getOrElse { Settings() }

    @Synchronized
    fun saveSettings(s: Settings) =
        writeAtomic(settingsFile, json.encodeToString(Settings.serializer(), s).toByteArray())

    fun photoFile(id: String) = File(photoDir, "$id.jpg")

    fun savePhoto(jpeg: ByteArray): String {
        val id = newId()
        writeAtomic(photoFile(id), jpeg)
        return id
    }
}

fun writeAtomic(f: File, bytes: ByteArray) {
    f.parentFile?.mkdirs()
    val tmp = File(f.parentFile, f.name + ".tmp")
    tmp.writeBytes(bytes)
    if (!tmp.renameTo(f)) {
        f.delete(); tmp.renameTo(f)
    }
}
