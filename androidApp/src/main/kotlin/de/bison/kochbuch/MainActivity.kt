package de.bison.kochbuch

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.os.Bundle
import android.print.PrintAttributes
import android.print.PrintManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.exifinterface.media.ExifInterface
import androidx.lifecycle.lifecycleScope
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import de.bison.kochbuch.data.SyncMode
import de.bison.kochbuch.ui.App
import de.bison.kochbuch.ui.Nav
import de.bison.kochbuch.ui.Tab
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.core.view.WindowCompat
import android.os.Build
import kotlinx.coroutines.launch
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume
import kotlin.math.max

class MainActivity : ComponentActivity(), Platform {
    private lateinit var state: AppState
    private val nav = Nav()
    private var resumedOnce = false

    // ---- Ergebnis-Launcher (müssen vor onStart registriert werden)
    private var pickResult: CompletableDeferred<List<Uri>>? = null
    private val pickLauncher = registerForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) {
        pickResult?.complete(it)
    }
    private var pdfResult: CompletableDeferred<Uri?>? = null
    private val pdfLauncher = registerForActivityResult(ActivityResultContracts.OpenDocument()) { pdfResult?.complete(it) }
    private var photoResult: CompletableDeferred<Boolean>? = null
    private val photoLauncher = registerForActivityResult(ActivityResultContracts.TakePicture()) { photoResult?.complete(it) }
    private var permResult: CompletableDeferred<Boolean>? = null
    private val permLauncher = registerForActivityResult(ActivityResultContracts.RequestPermission()) { permResult?.complete(it) }
    private var scanResult: CompletableDeferred<String?>? = null
    private val scanLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        scanResult?.complete(it.data?.getStringExtra(ScannerActivity.EXTRA_CODE))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        state = AppState(this, lifecycleScope)
        // Nur aktiv, wenn es in der App etwas zum Zurückgehen gibt – sonst übernimmt das System
        // (inkl. Predictive-Back-Vorschau „zurück zum Startbildschirm“).
        val backCallback = object : OnBackPressedCallback(false) {
            override fun handleOnBackPressed() { nav.back() }
        }
        onBackPressedDispatcher.addCallback(this, backCallback)
        lifecycleScope.launch {
            snapshotFlow { nav.backOverride != null || nav.stack.isNotEmpty() || nav.tab != Tab.REZEPTE }
                .collect { backCallback.isEnabled = it }
        }
        handleShareIntent(intent)
        handleReminderIntent(intent)
        // Nach Update oder Wiederherstellung sicherstellen, dass die tägliche Prüfung eingeplant ist
        if (state.settings.remindExpiry) ExpiryWorker.schedule(this)
        setContent { App(state, nav) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleShareIntent(intent)
        handleReminderIntent(intent)
    }

    override fun onPause() {
        super.onPause()
        state.flushNow()
    }

    override fun onResume() {
        super.onResume()
        // Beim Zurückkehren in die App den Stand vom PC holen
        if (resumedOnce && state.settings.autoSync && state.settings.syncMode != SyncMode.AUS) state.sync(quiet = true)
        resumedOnce = true
    }

    /** Auf die Ablauf-Benachrichtigung getippt → Vorrat zeigen. */
    private fun handleReminderIntent(i: Intent?) {
        if (i?.getBooleanExtra(ExpiryWorker.EXTRA_PANTRY, false) != true) return
        i.removeExtra(ExpiryWorker.EXTRA_PANTRY)
        nav.select(Tab.VORRAT)
    }

    private fun handleShareIntent(i: Intent?) {
        if (i == null) return
        when (i.action) {
            Intent.ACTION_SEND -> {
                if (i.type?.startsWith("text/") == true) {
                    val text = i.getStringExtra(Intent.EXTRA_TEXT) ?: return
                    val url = Regex("https?://\\S+").find(text)?.value ?: return
                    nav.select(de.bison.kochbuch.ui.Tab.REZEPTE)
                    state.pendingSharedUrl = url
                } else if (i.type?.startsWith("image/") == true) {
                    val uri = i.parcelableUri(Intent.EXTRA_STREAM) ?: return
                    readUris(listOf(uri))
                } else if (i.type == "application/pdf") {
                    val uri = i.parcelableUri(Intent.EXTRA_STREAM) ?: return
                    nav.select(Tab.EINKAUF)
                    lifecycleScope.launch { readPdf(uri)?.let(state::readReceipt) ?: state.toast("Die PDF lässt sich nicht öffnen") }
                }
            }
            Intent.ACTION_SEND_MULTIPLE -> {
                @Suppress("DEPRECATION")
                val uris = i.getParcelableArrayListExtra<Uri>(Intent.EXTRA_STREAM) ?: return
                readUris(uris)
            }
        }
        i.action = null
    }

    @Suppress("DEPRECATION")
    private fun Intent.parcelableUri(key: String): Uri? = getParcelableExtra(key)

    private fun readUris(uris: List<Uri>) {
        val bytes = uris.mapNotNull { u -> runCatching { contentResolver.openInputStream(u)?.use { it.readBytes() } }.getOrNull() }
        if (bytes.isNotEmpty()) {
            nav.select(de.bison.kochbuch.ui.Tab.REZEPTE)
            state.pendingSharedImages = bytes
        }
    }

    // ================================================================ Platform
    override val storageDir: File get() = filesDir
    override val isAndroid = true

    override fun decodeImageBytes(bytes: ByteArray, maxSize: Int): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSize) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
    }

    override fun decodeImage(file: File, maxSize: Int): ImageBitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSize) sample *= 2
        return BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample })?.asImageBitmap()
    }

    override fun toJpeg(bytes: ByteArray, maxSize: Int): ByteArray? = runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (max(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxSize) sample *= 2
        var bmp = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val longSide = max(bmp.width, bmp.height)
        if (longSide > maxSize) {
            val f = maxSize.toFloat() / longSide
            bmp = Bitmap.createScaledBitmap(bmp, (bmp.width * f).toInt(), (bmp.height * f).toInt(), true)
        }
        // Handyfotos sind oft nur per EXIF gedreht → Pixel wirklich drehen
        val rotation = runCatching { ExifInterface(bytes.inputStream()).rotationDegrees }.getOrDefault(0)
        if (rotation != 0) {
            bmp = Bitmap.createBitmap(bmp, 0, 0, bmp.width, bmp.height, Matrix().apply { postRotate(rotation.toFloat()) }, true)
        }
        ByteArrayOutputStream().also { bmp.compress(Bitmap.CompressFormat.JPEG, 85, it) }.toByteArray()
    }.getOrNull()

    override suspend fun pickImages(): List<ByteArray> {
        val d = CompletableDeferred<List<Uri>>().also { pickResult = it }
        pickLauncher.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
        val uris = d.await()
        return withContext(Dispatchers.IO) {
            uris.mapNotNull { u -> runCatching { contentResolver.openInputStream(u)?.use { it.readBytes() } }.getOrNull() }
        }
    }

    private suspend fun readPdf(uri: Uri): ByteArray? = withContext(Dispatchers.IO) {
        runCatching { contentResolver.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
    }

    override suspend fun pickPdf(): ByteArray? {
        val d = CompletableDeferred<Uri?>().also { pdfResult = it }
        pdfLauncher.launch(arrayOf("application/pdf"))
        return readPdf(d.await() ?: return null)
    }

    override fun pdfText(pdf: ByteArray): String = androidPdfText(applicationContext, pdf)

    private suspend fun ensureCamera(): Boolean {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) return true
        val d = CompletableDeferred<Boolean>().also { permResult = it }
        permLauncher.launch(Manifest.permission.CAMERA)
        return d.await().also {
            if (!it) {
                state.message = "Für Fotos und Barcodes braucht das Kochbuch die Kamera"
                state.messageAction = "Einstellungen" to {
                    startActivity(Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)))
                }
            }
        }
    }

    override val canRemind = true
    override suspend fun setReminders(on: Boolean): Boolean {
        if (!on) { ExpiryWorker.cancel(this); return true }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            val d = CompletableDeferred<Boolean>().also { permResult = it }
            permLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            d.await()
        }
        if (!NotificationManagerCompat.from(this).areNotificationsEnabled()) {
            state.message = "Benachrichtigungen sind für das Kochbuch gesperrt"
            state.messageAction = "Einstellungen" to {
                startActivity(Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, packageName))
            }
            return false
        }
        ExpiryWorker.schedule(this)
        return true
    }

    override suspend fun checkRemindersNow(): Int = withContext(Dispatchers.IO) { ExpiryWorker.check(applicationContext, force = true) }

    override val supportsDynamicColor get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    override fun dynamicColorScheme(dark: Boolean): ColorScheme? = when {
        !supportsDynamicColor -> null
        dark -> dynamicDarkColorScheme(this)
        else -> dynamicLightColorScheme(this)
    }

    override fun applySystemBars(dark: Boolean) {
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !dark
            isAppearanceLightNavigationBars = !dark
        }
    }

    override fun keepScreenOn(on: Boolean) {
        runOnUiThread {
            if (on) window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            else window.clearFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    override val updateTarget get() = de.bison.kochbuch.update.UpdateTarget.ANDROID

    override suspend fun installUpdate(file: File): String? = withContext(Dispatchers.Main) {
        // Einmalig: Android fragt, ob das Kochbuch Apps installieren darf
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !packageManager.canRequestPackageInstalls()) {
            startActivity(Intent(android.provider.Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:$packageName")))
            return@withContext "Bitte „Apps aus dieser Quelle zulassen“ einschalten, zurückgehen und nochmal „Jetzt aktualisieren“ tippen"
        }
        val uri = FileProvider.getUriForFile(this@MainActivity, "de.bison.kochbuch.files", file)
        startActivity(Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        })
        null
    }

    override val canTakePhoto = true
    override suspend fun takePhoto(): ByteArray? {
        if (!ensureCamera()) return null
        val dir = File(cacheDir, "kamera").apply { mkdirs() }
        val f = File(dir, "foto.jpg").apply { delete() }
        val uri = FileProvider.getUriForFile(this, "de.bison.kochbuch.files", f)
        val d = CompletableDeferred<Boolean>().also { photoResult = it }
        photoLauncher.launch(uri)
        if (!d.await() || !f.exists()) return null
        return withContext(Dispatchers.IO) { f.readBytes().also { f.delete() } }
    }

    override val canScanBarcode = true
    override suspend fun scanBarcode(): String? {
        if (!ensureCamera()) return null
        val d = CompletableDeferred<String?>().also { scanResult = it }
        scanLauncher.launch(Intent(this, ScannerActivity::class.java))
        return d.await()
    }

    override val canRecognizeText = true
    override suspend fun recognizeText(jpeg: ByteArray): String? {
        val bmp = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) ?: return null
        val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        return suspendCancellableCoroutine { c ->
            recognizer.process(InputImage.fromBitmap(bmp, 0))
                .addOnSuccessListener { c.resume(it.text) }
                .addOnFailureListener { c.resume(null) }
                .addOnCompleteListener { recognizer.close() }
        }
    }

    override fun shareText(subject: String, text: String): String? {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, text)
        }
        startActivity(Intent.createChooser(send, subject))
        return null
    }

    // WebView muss bis zum Ende des Druckauftrags leben
    private var printWebView: WebView? = null

    override fun printHtml(title: String, html: String) {
        val wv = WebView(this)
        wv.webViewClient = object : WebViewClient() {
            override fun onPageFinished(view: WebView, url: String?) {
                val pm = getSystemService(PRINT_SERVICE) as PrintManager
                val attrs = PrintAttributes.Builder()
                    .setMediaSize(if (title.startsWith("Wochenplan")) PrintAttributes.MediaSize.ISO_A4.asLandscape() else PrintAttributes.MediaSize.ISO_A4)
                    .build()
                pm.print("Kochbuch – $title", view.createPrintDocumentAdapter(title), attrs)
            }
        }
        wv.loadDataWithBaseURL(null, html, "text/html", "UTF-8", null)
        printWebView = wv
    }

    override fun openUrl(url: String) {
        runCatching { startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url))) }
            .onFailure { state.toast("Kein Browser gefunden") }
    }
}
