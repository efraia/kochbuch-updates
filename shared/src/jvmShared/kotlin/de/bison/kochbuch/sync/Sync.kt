package de.bison.kochbuch.sync

import de.bison.kochbuch.data.*
import okhttp3.Credentials
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

class SyncException(msg: String) : Exception(msg)

/** Ein Speicherort für die Sync-Datei und die Fotos. */
interface SyncBackend {
    /** Liefert Inhalt + Versionskennung (ETag/Änderungszeit) oder null, wenn es die Datei nicht gibt. */
    fun read(name: String): Pair<ByteArray, String>?
    /** Schreibt nur, wenn die Datei noch die Version [expected] hat (null = darf noch nicht existieren). */
    fun writeIfUnchanged(name: String, bytes: ByteArray, expected: String?): Boolean
    fun write(name: String, bytes: ByteArray)
    fun listPhotos(): Set<String>
    fun prepare()
}

val http: OkHttpClient by lazy {
    OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()
}

/** W/"abc" → "abc" (schwache ETags taugen nicht für If-Match). */
fun strongEtag(e: String?): String = e?.trim()?.removePrefix("W/")?.removeSuffix("-gzip\"")?.let {
    if (e.trim().endsWith("-gzip\"")) "$it\"" else it
} ?: ""

class WebDavBackend(baseUrl: String, user: String, password: String) : SyncBackend {
    private val base = baseUrl.trim().trimEnd('/')
    private val auth = Credentials.basic(user.trim(), password)
    private val octet = "application/octet-stream".toMediaType()

    private fun url(name: String) = "$base/" + name.split('/').joinToString("/") { java.net.URLEncoder.encode(it, "UTF-8").replace("+", "%20") }
    private fun req(name: String) = Request.Builder().url(url(name)).header("Authorization", auth)

    private fun fail(code: Int, what: String): Nothing = throw SyncException(
        when (code) {
            401 -> "Anmeldung abgelehnt (401) – Benutzer/App-Passwort prüfen"
            403 -> "Zugriff verweigert (403)"
            404 -> "Ordner nicht gefunden (404) – WebDAV-Adresse prüfen"
            else -> "$what fehlgeschlagen (HTTP $code)"
        }
    )

    override fun prepare() {
        // Basisordner und Fotoordner anlegen (405 = gibt es schon)
        for (path in listOf("", PHOTO_DIR)) {
            val r = http.newCall(req(path).method("MKCOL", null).build()).execute()
            r.use { if (it.code !in listOf(201, 405) && !it.isSuccessful) fail(it.code, "Ordner anlegen") }
        }
    }

    /**
     * Version der Datei direkt per PROPFIND (getetag) holen. Die ETag-Kopfzeile beim
     * Herunterladen taugt nicht: nginx/OpenResty macht beim Komprimieren daraus ein
     * „schwaches“ W/"…", mit dem If-Match immer mit 412 scheitert.
     */
    private fun etagOf(name: String): String? {
        val body = """<?xml version="1.0"?><d:propfind xmlns:d="DAV:"><d:prop><d:getetag/></d:prop></d:propfind>"""
        return http.newCall(
            req(name).header("Depth", "0").method("PROPFIND", body.toRequestBody("application/xml".toMediaType())).build()
        ).execute().use { r ->
            when {
                r.code == 404 -> null
                !r.isSuccessful -> fail(r.code, "Version abfragen")
                else -> Regex("<(?:[\\w.-]+:)?getetag>([^<]*)</(?:[\\w.-]+:)?getetag>").find(r.body!!.string())
                    ?.groupValues?.get(1)?.replace("&quot;", "\"")?.trim() ?: ""
            }
        }
    }

    override fun read(name: String): Pair<ByteArray, String>? {
        val etag = etagOf(name) ?: return null
        // Unkomprimiert laden (sonst verändert der Server die ETag)
        return http.newCall(req(name).get().header("Accept-Encoding", "identity").build()).execute().use { r ->
            when {
                r.code == 404 -> null
                !r.isSuccessful -> fail(r.code, "Laden")
                else -> r.body!!.bytes() to etag.ifBlank { strongEtag(r.header("ETag")) }
            }
        }
    }

    override fun writeIfUnchanged(name: String, bytes: ByteArray, expected: String?): Boolean {
        val b = req(name).put(bytes.toRequestBody(octet))
        if (expected == null) b.header("If-None-Match", "*") else if (expected.isNotEmpty()) b.header("If-Match", expected)
        return http.newCall(b.build()).execute().use { r ->
            when {
                r.code == 412 -> false
                !r.isSuccessful -> fail(r.code, "Speichern")
                else -> true
            }
        }
    }

    override fun write(name: String, bytes: ByteArray) {
        http.newCall(req(name).put(bytes.toRequestBody(octet)).build()).execute().use { r ->
            if (!r.isSuccessful) fail(r.code, "Hochladen")
        }
    }

    override fun listPhotos(): Set<String> {
        val body = """<?xml version="1.0"?><d:propfind xmlns:d="DAV:"><d:prop><d:resourcetype/></d:prop></d:propfind>"""
        val r = http.newCall(
            req("$PHOTO_DIR/").header("Depth", "1")
                .method("PROPFIND", body.toRequestBody("application/xml".toMediaType())).build()
        ).execute()
        return r.use {
            if (it.code == 404) return emptySet()
            if (!it.isSuccessful) fail(it.code, "Fotoliste")
            Regex("<(?:[\\w.-]+:)?href>([^<]+)</(?:[\\w.-]+:)?href>").findAll(it.body!!.string())
                .map { m -> java.net.URLDecoder.decode(m.groupValues[1], "UTF-8").substringAfterLast('/') }
                .filter { n -> n.endsWith(".jpg") }.toSet()
        }
    }
}

/** Ordner, der z. B. vom Nextcloud-Client synchronisiert wird. */
class FolderBackend(path: String) : SyncBackend {
    private val dir = File(path.trim())

    override fun prepare() {
        if (dir.parentFile?.exists() != true && !dir.exists())
            throw SyncException("Ordner nicht erreichbar: $dir (Laufwerk eingehängt?)")
        File(dir, PHOTO_DIR).mkdirs()
        if (!dir.isDirectory) throw SyncException("Ordner kann nicht angelegt werden: $dir")
    }

    private fun version(f: File) = "${f.lastModified()}-${f.length()}"

    override fun read(name: String): Pair<ByteArray, String>? {
        val f = File(dir, name)
        if (!f.exists()) return null
        return f.readBytes() to version(f)
    }

    @Synchronized
    override fun writeIfUnchanged(name: String, bytes: ByteArray, expected: String?): Boolean {
        val f = File(dir, name)
        val current = if (f.exists()) version(f) else null
        if (current != expected) return false
        writeAtomic(f, bytes)
        return true
    }

    override fun write(name: String, bytes: ByteArray) = writeAtomic(File(dir, name), bytes)

    override fun listPhotos(): Set<String> =
        File(dir, PHOTO_DIR).list()?.filter { it.endsWith(".jpg") }?.toSet() ?: emptySet()

    /** Konfliktkopien des Nextcloud-Clients („kochbuch (conflicted copy …).json“). */
    fun conflictCopies(): List<File> = dir.listFiles()?.filter {
        it.name != DATA_FILE && it.name.startsWith("kochbuch") && it.name.endsWith(".json") &&
            (it.name.contains("conflict", true) || it.name.contains("Konflikt", true))
    } ?: emptyList()
}

data class SyncResult(val data: CookbookData, val uploaded: Int, val downloaded: Int)

fun backendFor(s: Settings): SyncBackend? = when (s.syncMode) {
    SyncMode.AUS -> null
    SyncMode.WEBDAV -> {
        if (s.webdavServer.isBlank()) throw SyncException("Server-Adresse fehlt")
        if (s.webdavUser.isBlank()) throw SyncException("Benutzername fehlt")
        WebDavBackend(s.webdavUrl(), s.webdavUser, s.webdavPassword)
    }
    SyncMode.ORDNER -> {
        if (s.folderPath.isBlank()) throw SyncException("Sync-Ordner fehlt")
        FolderBackend(s.folderPath)
    }
}

/**
 * Lesen → zusammenführen → nur schreiben, wenn sich die entfernte Datei inzwischen
 * nicht verändert hat (sonst erneut versuchen). Danach Fotos abgleichen.
 */
fun syncNow(backend: SyncBackend, store: Store, local: CookbookData): SyncResult {
    try {
        backend.prepare()
        var merged = local
        var done = false
        for (attempt in 1..5) {
            val remote = backend.read(DATA_FILE)
            var remoteData = remote?.let {
                runCatching { decodeData(it.first) }.getOrElse { e ->
                    throw SyncException("Sync-Datei ist beschädigt: ${e.message}")
                }
            }
            val copies = (backend as? FolderBackend)?.conflictCopies() ?: emptyList()
            for (c in copies) {
                runCatching { decodeData(c.readBytes()) }.onSuccess { cd ->
                    remoteData = merge(cd, remoteData ?: CookbookData())
                }
            }
            // Konfliktkopien erst nach erfolgreichem Schreiben beiseitelegen
            fun retire() = copies.forEach { it.renameTo(File(it.parentFile, it.name + ".zusammengeführt")) }
            merged = if (remoteData != null) merge(local, remoteData!!) else local
            if (remoteData == merged && remote != null && copies.isEmpty()) { done = true; break }
            if (backend.writeIfUnchanged(DATA_FILE, encodeData(merged), remote?.second)) { retire(); done = true; break }
            Thread.sleep(300L * attempt)
        }
        if (!done) throw SyncException("Der Server hat das Speichern der Sync-Datei mehrfach abgelehnt (HTTP 412) – bitte gleich nochmal")

        // Fotos: fehlende hoch- bzw. herunterladen (Dateiname = Foto-ID)
        val needed = merged.photoIds
        val remotePhotos = backend.listPhotos()
        var up = 0; var down = 0
        for (id in needed) {
            val name = "$id.jpg"
            val lf = store.photoFile(id)
            if (lf.exists() && name !in remotePhotos) {
                backend.write("$PHOTO_DIR/$name", lf.readBytes()); up++
            } else if (!lf.exists() && name in remotePhotos) {
                backend.read("$PHOTO_DIR/$name")?.let { writeAtomic(lf, it.first); down++ }
            }
        }
        return SyncResult(merged, up, down)
    } catch (e: IOException) {
        throw SyncException("Keine Verbindung: ${e.message ?: e.javaClass.simpleName}")
    }
}
