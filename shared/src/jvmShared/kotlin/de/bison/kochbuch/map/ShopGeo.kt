package de.bison.kochbuch.map

import de.bison.kochbuch.BuildInfo
import de.bison.kochbuch.data.PantryItem
import de.bison.kochbuch.sync.http
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import java.io.File
import kotlin.math.*

/**
 * Läden auf der Karte: Lage per OpenStreetMap-Suche (Nominatim), Kartenkacheln von tile.openstreetmap.org.
 * Beides wird gerätelokal zwischengespeichert (Nutzungsregeln von OSM: wenig Anfragen, eigener User-Agent).
 */
val OSM_UA = "Kochbuch-App/${BuildInfo.VERSION} (privates Haushaltsbuch; github.com/efraia/kochbuch-updates)"

/** Laden mit Ort, wie im Vorrat eingetragen. [key] fasst Schreibweisen zusammen. */
data class Shop(val name: String, val place: String) {
    val key get() = shopKey(name, place)
    val label get() = listOf(name, place).filter { it.isNotBlank() }.joinToString(" · ")
}

fun shopKey(name: String, place: String) = name.trim().lowercase() + "|" + place.trim().lowercase()

/** Alle Läden aus dem Vorrat mit ihren Produkten. */
fun shopsWithItems(items: List<PantryItem>): Map<Shop, List<PantryItem>> =
    items.filter { it.shop.isNotBlank() || it.shopPlace.isNotBlank() }
        .groupBy { shopKey(it.shop, it.shopPlace) }
        .values.associate { list -> Shop(list[0].shop.trim(), list[0].shopPlace.trim()) to list }

/**
 * Gespeicherte Lage eines Ladens. [approx] = nur der Ort wurde gefunden (Markierung in der Ortsmitte),
 * [manual] = vom Nutzer gesetzt, [lat] null = nichts gefunden (nicht ständig neu suchen).
 */
@Serializable
data class ShopPos(val lat: Double? = null, val lon: Double? = null, val approx: Boolean = false, val manual: Boolean = false,
                   val checkedAt: Long = System.currentTimeMillis())

/** Lage-Speicher (eine JSON-Datei je Gerät, wird nicht synchronisiert). */
class ShopGeoCache(private val file: File) {
    private val fmt = Json { ignoreUnknownKeys = true; prettyPrint = true }
    private val map: MutableMap<String, ShopPos> = runCatching {
        fmt.decodeFromString<Map<String, ShopPos>>(file.readText()).toMutableMap()
    }.getOrDefault(mutableMapOf())

    @Synchronized fun get(key: String): ShopPos? = map[key]
    @Synchronized fun put(key: String, p: ShopPos) {
        map[key] = p
        runCatching { file.parentFile?.mkdirs(); file.writeText(fmt.encodeToString(map.toMap())) }
    }
    /** Fehlgeschlagene Suchen nach einem Tag wiederholen. */
    @Synchronized fun needsLookup(key: String): Boolean {
        val p = map[key] ?: return true
        return p.lat == null && System.currentTimeMillis() - p.checkedAt > 24 * 3600_000L
    }
}

private fun nominatim(q: String): Pair<Double, Double>? {
    val url = "https://nominatim.openstreetmap.org/search".toHttpUrl().newBuilder()
        .addQueryParameter("q", q).addQueryParameter("format", "jsonv2").addQueryParameter("limit", "1")
        .addQueryParameter("accept-language", "de").build()
    return http.newCall(Request.Builder().url(url).header("User-Agent", OSM_UA).build()).execute().use { r ->
        if (!r.isSuccessful) throw java.io.IOException("OpenStreetMap-Suche: HTTP ${r.code}")
        val a = Json.parseToJsonElement(r.body!!.string()).jsonArray
        val o = a.firstOrNull()?.jsonObject ?: return null
        val lat = o["lat"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: return null
        val lon = o["lon"]?.jsonPrimitive?.content?.toDoubleOrNull() ?: return null
        lat to lon
    }
}

/**
 * Laden suchen: erst „Rewe Augsburg“, sonst nur „Augsburg“ (ungefähr).
 * [pause] wird zwischen zwei Anfragen aufgerufen (Nominatim erlaubt höchstens 1 Anfrage/Sekunde).
 */
suspend fun geocodeShop(s: Shop, pause: suspend () -> Unit): ShopPos {
    val full = listOf(s.name, s.place).filter { it.isNotBlank() }.joinToString(" ")
    nominatim(full)?.let { return ShopPos(it.first, it.second) }
    if (s.place.isNotBlank() && s.name.isNotBlank()) {
        pause()
        nominatim(s.place)?.let { return ShopPos(it.first, it.second, approx = true) }
    }
    return ShopPos()
}

// ------------------------------------------------------------------ Web-Mercator (wie OSM-Kacheln)

/** Längengrad → x in 0..1 */
fun lonToX(lon: Double) = (lon + 180.0) / 360.0
/** Breitengrad → y in 0..1 (oben = Norden) */
fun latToY(lat: Double): Double {
    val r = Math.toRadians(lat.coerceIn(-85.0511, 85.0511))
    return (1 - ln(tan(r) + 1 / cos(r)) / PI) / 2
}
fun xToLon(x: Double) = x * 360.0 - 180.0
fun yToLat(y: Double) = Math.toDegrees(atan(sinh(PI * (1 - 2 * y))))

/** Kachel-Cache auf der Platte: <dir>/z/x/y.png, 30 Tage gültig. */
class TileCache(private val dir: File) {
    fun file(z: Int, x: Int, y: Int) = File(dir, "$z/$x/$y.png")
    fun load(z: Int, x: Int, y: Int): ByteArray {
        val f = file(z, x, y)
        if (f.exists() && System.currentTimeMillis() - f.lastModified() < 30L * 24 * 3600_000) return f.readBytes()
        val req = Request.Builder().url("https://tile.openstreetmap.org/$z/$x/$y.png").header("User-Agent", OSM_UA).build()
        val bytes = runCatching {
            http.newCall(req).execute().use { r ->
                if (!r.isSuccessful) throw java.io.IOException("Karte: HTTP ${r.code}")
                r.body!!.bytes()
            }
        }.getOrElse { e -> if (f.exists()) return f.readBytes() else throw e }
        runCatching { f.parentFile.mkdirs(); f.writeBytes(bytes) }
        return bytes
    }
}
