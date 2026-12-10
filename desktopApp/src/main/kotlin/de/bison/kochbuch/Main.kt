package de.bison.kochbuch

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.layout.width
import androidx.compose.ui.window.Window
import androidx.compose.ui.window.application
import androidx.compose.ui.window.rememberWindowState
import de.bison.kochbuch.ui.App
import de.bison.kochbuch.ui.Nav
import de.bison.kochbuch.ui.handleShortcut
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.skia.*
import java.awt.FileDialog
import java.awt.Frame
import java.awt.Toolkit
import java.awt.datatransfer.StringSelection
import java.io.File
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt

internal val isWindows = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)

/** Linux: wartet auf das Ende der App, ersetzt den Installationsordner aus dem Archiv und startet neu. */
private const val LINUX_UPDATE_SH = """#!/bin/sh
pid="${'$'}1"; archive="${'$'}2"; dir="${'$'}3"
while kill -0 "${'$'}pid" 2>/dev/null; do sleep 0.5; done
tmp=${'$'}(mktemp -d) || exit 1
if tar -xzf "${'$'}archive" -C "${'$'}tmp" && [ -x "${'$'}tmp/Kochbuch/bin/Kochbuch" ]; then
  rm -rf "${'$'}dir.alt" && mv "${'$'}dir" "${'$'}dir.alt" && mv "${'$'}tmp/Kochbuch" "${'$'}dir" && rm -rf "${'$'}dir.alt"
  [ -d "${'$'}dir" ] || mv "${'$'}dir.alt" "${'$'}dir"
  echo "Update installiert"
else
  echo "Archiv defekt – alte Version bleibt"
fi
rm -rf "${'$'}tmp" "${'$'}archive"
# Neustart – vollständig abgekoppelt, Ausgabe für die Fehlersuche neben dem Update-Protokoll
cd "${'$'}HOME" && setsid "${'$'}dir/bin/Kochbuch" </dev/null >"${'$'}(dirname "${'$'}0")/neustart.log" 2>&1 &
sleep 2
"""

/** Windows: wartet auf das Ende der App, entpackt das Zip über den Installationsordner und startet neu. */
private const val WINDOWS_UPDATE_PS1 = """param([int]${'$'}AppPid, [string]${'$'}Zip, [string]${'$'}Dir)
while (Get-Process -Id ${'$'}AppPid -ErrorAction SilentlyContinue) { Start-Sleep -Milliseconds 500 }
Start-Sleep -Seconds 1
${'$'}tmp = Join-Path ${'$'}env:TEMP ("kochbuch-update-" + [guid]::NewGuid())
try {
  Expand-Archive -LiteralPath ${'$'}Zip -DestinationPath ${'$'}tmp -Force
  ${'$'}src = Join-Path ${'$'}tmp "Kochbuch"
  if (-not (Test-Path (Join-Path ${'$'}src "app\kochbuch.jar"))) { throw "Archiv defekt" }
  foreach (${'$'}part in @("app", "runtime")) {
    ${'$'}target = Join-Path ${'$'}Dir ${'$'}part
    if (Test-Path ${'$'}target) { Remove-Item ${'$'}target -Recurse -Force }
    Copy-Item (Join-Path ${'$'}src ${'$'}part) ${'$'}target -Recurse -Force
  }
  Copy-Item (Join-Path ${'$'}src "*.ico"), (Join-Path ${'$'}src "*.ps1"), (Join-Path ${'$'}src "*.cmd") ${'$'}Dir -Force -ErrorAction SilentlyContinue
  "Update installiert"
} catch { "Update fehlgeschlagen: ${'$'}_" }
finally { Remove-Item ${'$'}tmp -Recurse -Force -ErrorAction SilentlyContinue; Remove-Item ${'$'}Zip -Force -ErrorAction SilentlyContinue }
Start-Process -FilePath (Join-Path ${'$'}Dir "runtime\bin\javaw.exe") -ArgumentList "-jar", ('"' + (Join-Path ${'$'}Dir "app\kochbuch.jar") + '"') -WorkingDirectory ${'$'}Dir
"""

class DesktopPlatform : Platform {
    override val storageDir: File = (
        if (isWindows) File(System.getenv("APPDATA") ?: (System.getProperty("user.home") + "\\AppData\\Roaming"), "Kochbuch")
        else File(
            System.getenv("XDG_DATA_HOME")?.takeIf { it.isNotBlank() } ?: (System.getProperty("user.home") + "/.local/share"),
            "kochbuch",
        )
    ).also { it.mkdirs() }
    override val isAndroid = false
    override val scrollbars get() = DesktopScrollbars

    private fun has(cmd: String) = !isWindows &&
        System.getenv("PATH").orEmpty().split(File.pathSeparatorChar).any { File(it, cmd).canExecute() }

    // ------------------------------------------------------------------ Updates
    /**
     * Installationsordner, falls diese App sich selbst aktualisieren darf:
     * Linux = jpackage-Ordner (…/bin/Kochbuch), Windows = Ordner mit runtime\ und app\kochbuch.jar.
     */
    private val installDir: File? by lazy {
        if (isWindows) File(System.getProperty("java.home")).parentFile
            ?.takeIf { File(it, "app/kochbuch.jar").isFile && it.canWrite() }
        else System.getProperty("jpackage.app-path")?.let { File(it).parentFile?.parentFile }
            ?.takeIf { File(it, "bin/Kochbuch").isFile && it.canWrite() }
    }

    override val updateTarget get() = when {
        installDir == null -> null
        isWindows -> de.bison.kochbuch.update.UpdateTarget.WINDOWS
        else -> de.bison.kochbuch.update.UpdateTarget.LINUX
    }

    override suspend fun installUpdate(file: File): String? = withContext(Dispatchers.IO) {
        val dir = installDir ?: return@withContext "Nur die installierte App kann sich aktualisieren"
        val pid = ProcessHandle.current().pid().toString()
        val log = File(updateDir, "update.log")
        if (isWindows) {
            val script = File(updateDir, "update.ps1").apply { writeText(WINDOWS_UPDATE_PS1) }
            ProcessBuilder(
                "powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden",
                "-File", script.absolutePath, pid, file.absolutePath, dir.absolutePath,
            ).redirectInput(ProcessBuilder.Redirect.from(File("NUL"))).redirectErrorStream(true).redirectOutput(log).start()
        } else {
            val script = File(updateDir, "update.sh").apply { writeText(LINUX_UPDATE_SH); setExecutable(true) }
            ProcessBuilder("setsid", "sh", script.absolutePath, pid, file.absolutePath, dir.absolutePath)
                // Der jpackage-Starter setzt interne Variablen; geerbt würde der Neustart nur die Java-Hilfe zeigen
                .apply { environment().keys.removeIf { it.contains("JPACKAGE", ignoreCase = true) || it == "LD_LIBRARY_PATH" } }
                .redirectInput(ProcessBuilder.Redirect.from(File("/dev/null")))
                .redirectErrorStream(true).redirectOutput(log).start()
        }
        // Das Skript wartet, bis diese App beendet ist, tauscht die Dateien und startet neu
        Thread.sleep(500)
        kotlin.system.exitProcess(0)
    }

    // ------------------------------------------------------------------ Ablauf-Erinnerungen (DesktopReminders.kt)
    override val canRemind: Boolean get() = installDir != null
    override suspend fun setReminders(on: Boolean): Boolean = withContext(Dispatchers.IO) {
        installDir?.let { runCatching { DesktopReminders.schedule(it, storageDir, on) }.getOrDefault(false) } ?: false
    }
    override suspend fun checkRemindersNow(): Int = withContext(Dispatchers.IO) { DesktopReminders.check(storageDir, force = true) }

    private fun scaled(img: Image, maxSize: Int): Image {
        val longSide = max(img.width, img.height)
        if (longSide <= maxSize) return img
        val f = maxSize.toFloat() / longSide
        val w = (img.width * f).roundToInt().coerceAtLeast(1)
        val h = (img.height * f).roundToInt().coerceAtLeast(1)
        val surface = Surface.makeRasterN32Premul(w, h)
        surface.canvas.drawImageRect(
            img, Rect.makeWH(img.width.toFloat(), img.height.toFloat()), Rect.makeWH(w.toFloat(), h.toFloat()),
            SamplingMode.CATMULL_ROM, null, true,
        )
        return surface.makeImageSnapshot()
    }

    override fun decodeImageBytes(bytes: ByteArray, maxSize: Int): ImageBitmap? =
        runCatching { scaled(Image.makeFromEncoded(bytes), maxSize).toComposeImageBitmap() }.getOrNull()

    /** Inter aus den Systemschriften, sonst Standard. */
    @OptIn(androidx.compose.ui.text.ExperimentalTextApi::class)
    override val uiFont: androidx.compose.ui.text.font.FontFamily? by lazy {
        runCatching {
            val inter = org.jetbrains.skia.FontMgr.default.matchFamily("Inter")
            if (inter.count() == 0) null else androidx.compose.ui.text.font.FontFamily(
                listOf(
                    androidx.compose.ui.text.font.FontWeight.Normal, androidx.compose.ui.text.font.FontWeight.Medium,
                    androidx.compose.ui.text.font.FontWeight.SemiBold, androidx.compose.ui.text.font.FontWeight.Bold,
                ).map { w -> androidx.compose.ui.text.platform.SystemFont("Inter", w) }
            )
        }.getOrNull()
    }

    override fun decodeImage(file: File, maxSize: Int): ImageBitmap? =
        runCatching { scaled(Image.makeFromEncoded(file.readBytes()), maxSize).toComposeImageBitmap() }.getOrNull()

    override fun toJpeg(bytes: ByteArray, maxSize: Int): ByteArray? = runCatching {
        val img = scaled(Image.makeFromEncoded(bytes), maxSize)
        // Transparenz (PNG) auf Weiß legen, JPEG kennt keinen Alphakanal
        val surface = Surface.makeRasterN32Premul(img.width, img.height)
        surface.canvas.clear(Color.WHITE)
        surface.canvas.drawImage(img, 0f, 0f)
        surface.makeImageSnapshot().encodeToData(EncodedImageFormat.JPEG, 85)!!.bytes
    }.getOrNull()

    private fun run(vararg cmd: String, timeoutSec: Long = 600): Pair<Int, String> {
        val p = ProcessBuilder(*cmd).redirectErrorStream(false).start()
        val out = p.inputStream.bufferedReader().readText()
        p.waitFor(timeoutSec, TimeUnit.SECONDS)
        return p.exitValue() to out
    }

    override suspend fun pickImages(): List<ByteArray> = withContext(Dispatchers.IO) {
        val files: List<File> = if (has("zenity")) {
            val (code, out) = run(
                "zenity", "--file-selection", "--multiple", "--separator=\n", "--title=Bilder auswählen",
                "--file-filter=Bilder | *.jpg *.jpeg *.png *.webp *.JPG *.JPEG *.PNG *.WEBP *.heic", "--file-filter=Alle Dateien | *",
            )
            if (code != 0) emptyList() else out.lines().filter { it.isNotBlank() }.map(::File)
        } else {
            val d = FileDialog(null as Frame?, "Bilder auswählen", FileDialog.LOAD).apply { isMultipleMode = true; isVisible = true }
            d.files.toList()
        }
        files.filter { it.isFile }.map { it.readBytes() }
    }

    override suspend fun pickPdf(): ByteArray? = withContext(Dispatchers.IO) {
        val file = if (has("zenity")) {
            val (code, out) = run("zenity", "--file-selection", "--title=Kassenbon (PDF) wählen", "--file-filter=PDF | *.pdf *.PDF")
            if (code == 0) out.trim().ifBlank { null }?.let(::File) else null
        } else FileDialog(null as Frame?, "Kassenbon (PDF) wählen", FileDialog.LOAD).apply { isVisible = true }.files.firstOrNull()
        file?.takeIf { it.isFile }?.readBytes()
    }

    override fun pdfText(pdf: ByteArray): String = desktopPdfText(pdf)

    override suspend fun pickFolder(): String? = withContext(Dispatchers.IO) {
        if (has("zenity")) {
            val (code, out) = run("zenity", "--file-selection", "--directory", "--title=Sync-Ordner wählen")
            if (code == 0) out.trim().ifBlank { null } else null
        } else {
            val ch = javax.swing.JFileChooser().apply { fileSelectionMode = javax.swing.JFileChooser.DIRECTORIES_ONLY }
            if (ch.showOpenDialog(null) == javax.swing.JFileChooser.APPROVE_OPTION) ch.selectedFile.absolutePath else null
        }
    }

    override val canRecognizeText: Boolean get() = has("tesseract")

    override suspend fun recognizeText(jpeg: ByteArray): String? = withContext(Dispatchers.IO) {
        val f = File.createTempFile("kochbuch-ocr", ".jpg").apply { writeBytes(jpeg) }
        try {
            val (code, out) = run("tesseract", f.absolutePath, "stdout", "-l", "deu+eng", timeoutSec = 120)
            if (code == 0) out.trim() else null
        } finally { f.delete() }
    }

    override fun shareText(subject: String, text: String): String? {
        Toolkit.getDefaultToolkit().systemClipboard.setContents(StringSelection(text), null)
        return "In die Zwischenablage kopiert – jetzt z. B. in Messenger oder Mail einfügen"
    }

    override fun printHtml(title: String, html: String) {
        val dir = File(System.getProperty("java.io.tmpdir"), "kochbuch-druck").apply { mkdirs() }
        val f = File(dir, title.replace(Regex("[^A-Za-z0-9äöüÄÖÜß_-]+"), "_") + ".html")
        f.writeText(html.replace("<body>", "<body onload=\"setTimeout(()=>window.print(),300)\">"))
        openUrl(f.toURI().toString())
    }

    override fun openUrl(url: String) {
        runCatching { ProcessBuilder("xdg-open", url).start() }
            .onFailure { runCatching { java.awt.Desktop.getDesktop().browse(java.net.URI(url)) } }
    }
}

fun main(args: Array<String>) {
    // Unerwartete Fehler in ~/.local/share/kochbuch/fehler.log festhalten
    val log = File(DesktopPlatform().storageDir, "fehler.log")
    val previous = Thread.getDefaultUncaughtExceptionHandler()
    Thread.setDefaultUncaughtExceptionHandler { t, e ->
        runCatching { log.appendText("${java.time.LocalDateTime.now()} [${t.name}] ${e.stackTraceToString()}\n") }
        previous?.uncaughtException(t, e)
    }
    // Aufruf durch den Zeitplan: nur prüfen und melden, kein Fenster
    if (DesktopReminders.ARG in args) {
        DesktopReminders.check(DesktopPlatform().storageDir, force = false)
        kotlin.system.exitProcess(0)
    }
    runApp()
}

private fun runApp() = application {
    val platform = remember { DesktopPlatform() }
    val scope = rememberCoroutineScope()
    val state = remember { AppState(platform, scope) }
    val nav = remember {
        Nav().apply {
            // Nur für Tests: KOCHBUCH_START=plan | vorrat | haushalt | karte | einstellungen | rezept:<id> | bearbeiten:<id>
            val start = System.getenv("KOCHBUCH_START").orEmpty()
            when {
                start == "plan" -> select(de.bison.kochbuch.ui.Tab.PLAN)
                start == "vorrat" || start == "karte" || start == "haushalt" -> select(de.bison.kochbuch.ui.Tab.VORRAT)
                start == "einkauf" -> select(de.bison.kochbuch.ui.Tab.EINKAUF)
                start == "einstellungen" -> select(de.bison.kochbuch.ui.Tab.EINSTELLUNGEN)
                start.startsWith("rezept:") -> push(de.bison.kochbuch.ui.Screen.RecipeDetail(start.substringAfter(':')))
                start.startsWith("bearbeiten:") -> state.data.recipe(start.substringAfter(':'))
                    ?.let { push(de.bison.kochbuch.ui.Screen.RecipeEdit(it, false)) }
            }
        }
    }
    // Fenstergröße vom letzten Mal (Position überlässt die App dem Fenstermanager)
    val sizeFile = remember { File(platform.storageDir, "fenster.txt") }
    val lastSize = remember {
        runCatching { sizeFile.readText().trim().split('x').map(String::toInt) }.getOrNull()?.takeIf { it.size == 2 && it[0] in 480..8000 && it[1] in 480..8000 }
    }
    val windowState = rememberWindowState(width = (lastSize?.get(0) ?: 1280).dp, height = (lastSize?.get(1) ?: 860).dp)
    Window(
        onCloseRequest = {
            state.flushNow()
            if (windowState.placement == androidx.compose.ui.window.WindowPlacement.Floating) runCatching {
                sizeFile.writeText("${windowState.size.width.value.toInt()}x${windowState.size.height.value.toInt()}")
            }
            exitApplication()
        },
        title = "Kochbuch",
        state = windowState,
        icon = remember {
            DesktopPlatform::class.java.getResourceAsStream("/icon.png")?.use {
                androidx.compose.ui.graphics.painter.BitmapPainter(Image.makeFromEncoded(it.readAllBytes()).toComposeImageBitmap())
            }
        },
        onPreviewKeyEvent = { e ->
            handleShortcut(e, state, nav)
        },
    ) {
        LaunchedEffect(Unit) { window.minimumSize = java.awt.Dimension(420, 480) }
        // Nur für Tests: KOCHBUCH_HANDY=1 zeigt die Handy-Ansicht in 412 dp Breite
        if (System.getenv("KOCHBUCH_HANDY") == "1") androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier.width(412.dp)
        ) { App(state, nav) } else App(state, nav)
    }
}
