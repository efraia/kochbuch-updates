package de.bison.kochbuch.data

import kotlinx.serialization.Serializable
import java.util.UUID

fun newId(): String = UUID.randomUUID().toString()
fun now(): Long = System.currentTimeMillis()

/** Alles, was zwischen den Geräten synchronisiert wird. */
interface Synced {
    val id: String
    val updatedAt: Long
    val deleted: Boolean
}

@Serializable
data class Recipe(
    override val id: String = newId(),
    val title: String = "",
    val servings: String = "",
    val timeMinutes: Int? = null,
    val tags: List<String> = emptyList(),
    val ingredients: List<String> = emptyList(),
    val steps: String = "",
    val notes: String = "",
    val sourceUrl: String = "",
    val photos: List<String> = emptyList(),
    val favorite: Boolean = false,
    val createdAt: Long = now(),
    override val updatedAt: Long = now(),
    override val deleted: Boolean = false,
) : Synced

@Serializable
data class PantryItem(
    override val id: String = newId(),
    val name: String = "",
    val category: String = "Sonstiges",
    val amount: String = "",
    /** Mindesthaltbarkeit als ISO in der Genauigkeit der Packung: 2026-12-24, 2026-12 (nur Monat), 2027 (nur Jahr) oder leer. */
    val bestBefore: String = "",
    /** Geöffnet am (ISO-Datum) oder leer = noch verschlossen. */
    val openedAt: String = "",
    /** Nach dem Öffnen so viele Tage haltbar (null = keine Angabe). */
    val openDays: Int? = null,
    /** Lagerort, z. B. „Kühlschrank“ oder „Vorratsschrank“ (frei wählbar, leer = ohne Ort). */
    val location: String = "",
    val barcode: String = "",
    val brand: String = "",
    /** Wo gekauft: Laden (z. B. „Rewe“) und Ort (z. B. „Augsburg“), beides frei und optional. */
    val shop: String = "",
    val shopPlace: String = "",
    /** Gekauft am (ISO-Datum, vom Kassenbon) oder leer. */
    val boughtAt: String = "",
    /** Wie viele Packungen/Stück vorrätig sind (null = wird nicht gezählt). */
    val count: Int? = null,
    /** Mindestbestand: fällt [count] darunter, kommt der Artikel auf die Einkaufsliste (null = aus). */
    val minCount: Int? = null,
    val note: String = "",
    /** Foto-ID (wie bei Rezepten im Ordner „bilder“), leer = Symbol der Grundliste. */
    val photo: String = "",
    /**
     * Im Archiv seit (nur zusammen mit deleted = true). Ältere App-Versionen kennen das Feld nicht und sehen einen
     * gelöschten Eintrag – so taucht Archiviertes dort nicht wieder im Vorrat auf.
     */
    val archivedAt: Long? = null,
    override val updatedAt: Long = now(),
    override val deleted: Boolean = false,
) : Synced

@Serializable
data class PlanEntry(
    override val id: String = newId(),
    /** ISO-Datum des Tages, z. B. 2026-12-01. */
    val date: String = "",
    val slot: String = "Abend",
    val recipeId: String? = null,
    val text: String = "",
    override val updatedAt: Long = now(),
    override val deleted: Boolean = false,
) : Synced

@Serializable
data class ShoppingItem(
    override val id: String = newId(),
    val name: String = "",
    val amount: String = "",
    val category: String = "Sonstiges",
    val done: Boolean = false,
    /** Aus welchem Rezept die Zutat stammt (nur Anzeige). */
    val fromRecipe: String = "",
    /** Bei per Barcode hinzugefügten Produkten: EAN und Marke (wandern mit in den Vorrat). */
    val barcode: String = "",
    val brand: String = "",
    override val updatedAt: Long = now(),
    override val deleted: Boolean = false,
) : Synced

/** Gelernt vom Kassenbon: so heißt [raw] im Kochbuch; [skip] = kommt nicht in den Vorrat. */
@Serializable
data class ReceiptName(
    override val id: String = "",
    val raw: String = "",
    val name: String = "",
    val category: String = "Sonstiges",
    val skip: Boolean = false,
    override val updatedAt: Long = now(),
    override val deleted: Boolean = false,
) : Synced

/** Schon übernommener Kassenbon (nur die Nummer, damit er nicht doppelt gezählt wird). */
@Serializable
data class ReceiptDone(
    override val id: String = "",
    override val updatedAt: Long = now(),
    override val deleted: Boolean = false,
) : Synced

@Serializable
data class CookbookData(
    val format: Int = 1,
    val recipes: List<Recipe> = emptyList(),
    val pantry: List<PantryItem> = emptyList(),
    val plan: List<PlanEntry> = emptyList(),
    val shopping: List<ShoppingItem> = emptyList(),
    val receiptNames: List<ReceiptName> = emptyList(),
    val receipts: List<ReceiptDone> = emptyList(),
) {
    val liveShopping get() = shopping.filter { !it.deleted }
    val liveRecipes get() = recipes.filter { !it.deleted }
    val livePantry get() = pantry.filter { !it.deleted }
    val archivedPantry get() = pantry.filter { it.deleted && it.archivedAt != null }
    val livePlan get() = plan.filter { !it.deleted }
    fun recipe(id: String?) = recipes.firstOrNull { it.id == id && !it.deleted }
    /** Alle Fotos, die synchronisiert werden müssen. */
    val photoIds get() = liveRecipes.flatMap { it.photos }.toSet() + (livePantry + archivedPantry).mapNotNull { it.photo.ifBlank { null } }
}

enum class SyncMode { AUS, WEBDAV, ORDNER }

/** Hell/Dunkel: dem System folgen oder fest einstellen. */
enum class ThemeMode { SYSTEM, HELL, DUNKEL }

/** Gerätelokale Einstellungen – werden NICHT synchronisiert (enthalten das Passwort). */
@Serializable
data class Settings(
    val syncMode: SyncMode = SyncMode.AUS,
    /** Nextcloud-Adresse (https://cloud.example.de) oder eine vollständige WebDAV-URL. */
    val webdavServer: String = "",
    val webdavFolder: String = "Kochbuch",
    val webdavUser: String = "",
    val webdavPassword: String = "",
    val folderPath: String = "",
    val autoSync: Boolean = true,
    val lastSync: Long = 0,
    val planSlots: List<String> = listOf("Frühstück", "Mittag", "Abend"),
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** Android 12+: Farben aus dem Hintergrundbild (Material You) statt Terrakotta. */
    val dynamicColor: Boolean = true,
    /** Eigene Update-Adresse; leer = die beim Bauen eingetragene (BuildInfo.UPDATE_URL). */
    val updateUrl: String = "",
    val lastUpdateCheck: Long = 0,
    /** Benachrichtigen, wenn Vorräte ablaufen, und wie viele Tage vorher. */
    val remindExpiry: Boolean = false,
    val remindDays: Int = 3,
    /** PC: Vorrat als Tabelle statt als Kacheln. */
    val pantryTable: Boolean = false,
)

/** WebDAV-Adresse des Sync-Ordners. Bei Nextcloud: <server>/remote.php/dav/files/<user>/<ordner> */
fun Settings.webdavUrl(): String {
    val server = webdavServer.trim().trimEnd('/').let { if (it.isBlank() || it.startsWith("http")) it else "https://$it" }
    if (server.isBlank()) return ""
    val folder = webdavFolder.trim().trim('/')
    val base = if (server.contains("/remote.php/") || server.contains("/dav")) server
    else "$server/remote.php/dav/files/${java.net.URLEncoder.encode(webdavUser.trim(), "UTF-8").replace("+", "%20")}"
    return if (folder.isEmpty()) base else "$base/" + folder.split('/').joinToString("/") {
        java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20")
    }
}

val SLOTS_DEFAULT = listOf("Frühstück", "Mittag", "Abend")
