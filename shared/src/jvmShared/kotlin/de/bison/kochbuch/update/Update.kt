package de.bison.kochbuch.update

import de.bison.kochbuch.data.json
import de.bison.kochbuch.sync.http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.Request
import java.io.File
import java.net.URLEncoder
import java.security.MessageDigest

/** Eine herunterladbare Datei im Update-Ordner. */
@Serializable
data class UpdateFile(val file: String, val sha256: String, val size: Long = 0)

/** Inhalt von version.json im Update-Ordner. */
@Serializable
data class UpdateInfo(
    val version: String,
    val versionCode: Int,
    val notes: String = "",
    val date: String = "",
    val android: UpdateFile? = null,
    val windows: UpdateFile? = null,
    val linux: UpdateFile? = null,
)

enum class UpdateTarget { ANDROID, WINDOWS, LINUX }

fun UpdateInfo.fileFor(t: UpdateTarget): UpdateFile? = when (t) {
    UpdateTarget.ANDROID -> android
    UpdateTarget.WINDOWS -> windows
    UpdateTarget.LINUX -> linux
}

private val SHARE = Regex("^(https?://[^/]+(?:/[^/]+)*?)/(?:index\\.php/)?s/([A-Za-z0-9]+)/?$")

/**
 * Adresse einer Datei im Update-Ordner. [base] ist entweder ein Nextcloud-Freigabelink
 * (https://cloud.example.de/s/AbC123) oder ein normaler Ordner im Web (https://…/updates/).
 */
fun updateFileUrl(base: String, name: String): String {
    val b = base.trim()
    val enc = URLEncoder.encode(name, "UTF-8").replace("+", "%20")
    SHARE.find(b)?.let { m ->
        val (host, token) = m.destructured
        return "$host/s/$token/download?path=%2F&files=$enc"
    }
    return b.trimEnd('/') + "/" + enc
}

private fun get(url: String) = Request.Builder().url(url)
    // Die Nextcloud des Nutzers liefert gzip mit schwachen ETags – unkomprimiert ist eindeutiger
    .header("Accept-Encoding", "identity")
    .header("User-Agent", "Kochbuch-Update")
    .build()

suspend fun fetchUpdateInfo(base: String): UpdateInfo = withContext(Dispatchers.IO) {
    http.newCall(get(updateFileUrl(base, "version.json"))).execute().use { r ->
        if (!r.isSuccessful) throw IllegalStateException("Update-Ordner nicht erreichbar (HTTP ${r.code})")
        json.decodeFromString(UpdateInfo.serializer(), r.body!!.string())
    }
}

fun sha256(f: File): String {
    val md = MessageDigest.getInstance("SHA-256")
    f.inputStream().use { input ->
        val buf = ByteArray(1 shl 16)
        while (true) { val n = input.read(buf); if (n < 0) break; md.update(buf, 0, n) }
    }
    return md.digest().joinToString("") { "%02x".format(it) }
}

/** Lädt [file] nach [dir] und prüft die Prüfsumme; [progress] bekommt 0..1. */
suspend fun downloadUpdate(base: String, file: UpdateFile, dir: File, progress: (Float) -> Unit): File = withContext(Dispatchers.IO) {
    dir.mkdirs()
    val dest = File(dir, file.file)
    val part = File(dir, file.file + ".part")
    http.newCall(get(updateFileUrl(base, file.file))).execute().use { r ->
        if (!r.isSuccessful) throw IllegalStateException("Download fehlgeschlagen (HTTP ${r.code})")
        val body = r.body!!
        val total = body.contentLength().takeIf { it > 0 } ?: file.size
        part.outputStream().use { out ->
            val input = body.byteStream()
            val buf = ByteArray(1 shl 16)
            var done = 0L
            while (true) {
                val n = input.read(buf); if (n < 0) break
                out.write(buf, 0, n); done += n
                if (total > 0) progress((done.toFloat() / total).coerceIn(0f, 1f))
            }
        }
    }
    val actual = sha256(part)
    if (!actual.equals(file.sha256, ignoreCase = true)) {
        part.delete()
        throw IllegalStateException("Prüfsumme stimmt nicht – Download beschädigt, bitte später erneut versuchen")
    }
    dest.delete(); part.renameTo(dest)
    dest
}
