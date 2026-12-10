package de.bison.kochbuch

import de.bison.kochbuch.importer.Receipt
import de.bison.kochbuch.importer.ReceiptPick
import de.bison.kochbuch.importer.parseReceipt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.ImageBitmap
import de.bison.kochbuch.data.*
import de.bison.kochbuch.sync.SyncException
import de.bison.kochbuch.sync.backendFor
import de.bison.kochbuch.sync.syncNow
import de.bison.kochbuch.update.fileFor
import kotlinx.coroutines.*
import java.io.File

/** Alles, was sich zwischen Android und Desktop unterscheidet. */
interface Platform {
    val storageDir: File
    val isAndroid: Boolean
    /** Bild dekodieren, auf [maxSize] Pixel (lange Kante) verkleinert. */
    fun decodeImage(file: File, maxSize: Int): ImageBitmap?
    /** Bild aus Bytes dekodieren (z. B. Produktbilder aus dem Netz). */
    fun decodeImageBytes(bytes: ByteArray, maxSize: Int): ImageBitmap?
    /** Schrift für die Oberfläche (Desktop: Inter, falls installiert). */
    val uiFont: androidx.compose.ui.text.font.FontFamily? get() = null
    /** Beliebiges Bild → JPEG, lange Kante höchstens [maxSize] Pixel, Drehung korrigiert. */
    fun toJpeg(bytes: ByteArray, maxSize: Int = 1600): ByteArray?
    suspend fun pickImages(): List<ByteArray>
    /** PDF wählen (Kassenbon) und ihren Text auslesen, Zeile für Zeile. */
    suspend fun pickPdf(): ByteArray? = null
    fun pdfText(pdf: ByteArray): String? = null
    /** Foto mit der Kamera aufnehmen (nur Android). */
    suspend fun takePhoto(): ByteArray? = null
    val canTakePhoto: Boolean get() = false
    /** Barcode mit der Kamera scannen (nur Android). */
    suspend fun scanBarcode(): String? = null
    val canScanBarcode: Boolean get() = false
    /** Texterkennung (OCR) auf einem Foto; null wenn nicht verfügbar. */
    suspend fun recognizeText(jpeg: ByteArray): String? = null
    val canRecognizeText: Boolean get() = false
    /** Teilen: Android-Teilen-Menü, Desktop: Zwischenablage. Rückgabe: Meldung für die Snackbar. */
    fun shareText(subject: String, text: String): String?
    fun printHtml(title: String, html: String)
    fun openUrl(url: String)
    /** Ordner wählen (nur Desktop). */
    suspend fun pickFolder(): String? = null
    /** Material-You-Farben aus dem Hintergrundbild (Android 12+), sonst null. */
    fun dynamicColorScheme(dark: Boolean): androidx.compose.material3.ColorScheme? = null
    val supportsDynamicColor: Boolean get() = false
    /** Symbole der Systemleisten passend zum gewählten Hell/Dunkel-Modus färben. */
    fun applySystemBars(dark: Boolean) {}
    /** Sichtbare Rollbalken (nur Desktop). */
    val scrollbars: de.bison.kochbuch.ui.Scrollbars? get() = null
    /** Bildschirm nicht ausgehen lassen (Kochmodus). */
    fun keepScreenOn(on: Boolean) {}
    /** Für welches System Updates gesucht werden; null = diese Installation kann sich nicht selbst aktualisieren. */
    val updateTarget: de.bison.kochbuch.update.UpdateTarget? get() = null
    /** Benachrichtigungen über ablaufende Vorräte (Android und installierte PC-App). */
    val canRemind: Boolean get() = false
    /** Fragt bei Bedarf nach der Erlaubnis und schaltet die tägliche Prüfung ein/aus. false = nicht erlaubt. */
    suspend fun setReminders(on: Boolean): Boolean = false
    /** Sofort zeigen, was gerade abläuft – auch schon Gemeldetes. Rückgabe wie runReminderCheck. */
    suspend fun checkRemindersNow(): Int = 0
    /** Ordner für heruntergeladene Updates. */
    val updateDir: File get() = File(storageDir, "updates")
    /**
     * Heruntergeladenes Update installieren (Android: Installationsdialog; PC: Hilfsskript ersetzt
     * die App nach dem Beenden und startet sie neu). Rückgabe: Hinweis für den Nutzer oder null.
     */
    suspend fun installUpdate(file: File): String? = "Updates werden hier nicht unterstützt"
}

sealed interface SyncStatus {
    data object Idle : SyncStatus
    data object Running : SyncStatus
    data class Ok(val at: Long, val info: String) : SyncStatus
    data class Error(val message: String) : SyncStatus
}

class AppState(val platform: Platform, val scope: CoroutineScope) {
    val store = Store(platform.storageDir)
    var data by mutableStateOf(store.loadData()); private set
    var settings by mutableStateOf(store.loadSettings()); private set
    var syncStatus by mutableStateOf<SyncStatus>(SyncStatus.Idle); private set
    var message by mutableStateOf<String?>(null)
    /** Optionale Aktion zur aktuellen Meldung, z. B. „Rückgängig“. */
    var messageAction by mutableStateOf<Pair<String, () -> Unit>?>(null)
    /** Per „Teilen“ von außen hereingereichte Links / Bilder (Android). */
    var pendingSharedUrl by mutableStateOf<String?>(null)
    var pendingSharedImages by mutableStateOf<List<ByteArray>>(emptyList())
    /** Gelesener Kassenbon, der gerade geprüft wird. */
    var receipt by mutableStateOf<Receipt?>(null)

    /** Fehler in Hintergrund-Aufgaben: protokollieren und melden statt abstürzen. */
    val safe = CoroutineExceptionHandler { _, e ->
        if (e is CancellationException) return@CoroutineExceptionHandler
        logError("Hintergrund", e)
        message = "Fehler: ${e.message ?: e.javaClass.simpleName}"
    }

    fun logError(where: String, e: Throwable) {
        runCatching {
            File(platform.storageDir, "fehler.log").appendText(
                "${java.time.LocalDateTime.now()} [$where] ${e.stackTraceToString()}\n"
            )
        }
    }

    private var saveJob: Job? = null
    private var autoSyncJob: Job? = null
    private var syncJob: Job? = null

    fun toast(m: String) { messageAction = null; message = m }

    /** Meldung mit „Rückgängig“-Knopf in der Snackbar. */
    fun toastUndo(m: String, undo: () -> Unit) { message = m; messageAction = "Rückgängig" to undo }

    /** Gelöschte Einträge wiederherstellen; der neue Zeitstempel gewinnt beim Sync gegen den Grabstein. */
    fun restore(ids: Collection<String>) = change { d ->
        val t = now()
        fun <T : Synced> List<T>.undel(f: (T) -> T) = map { if (it.id in ids && it.deleted) f(it) else it }
        d.copy(
            pantry = d.pantry.undel { it.copy(deleted = false, archivedAt = null, updatedAt = t) },
            plan = d.plan.undel { it.copy(deleted = false, updatedAt = t) },
            shopping = d.shopping.undel { it.copy(deleted = false, updatedAt = t) },
        )
    }

    private fun change(f: (CookbookData) -> CookbookData) {
        data = f(data)
        saveJob?.cancel()
        val snapshot = data
        saveJob = scope.launch(Dispatchers.IO + safe) { delay(300); store.saveData(snapshot) }
        if (settings.autoSync && settings.syncMode != SyncMode.AUS) {
            autoSyncJob?.cancel()
            autoSyncJob = scope.launch(safe) { delay(4000); sync(quiet = true) }
        }
    }

    /** Sofort speichern (beim Schließen / Pausieren der App). */
    fun flushNow() {
        saveJob?.cancel()
        store.saveData(data)
    }

    // ---------------------------------------------------------------- Rezepte
    fun saveRecipe(r: Recipe) = change { d ->
        val nr = r.copy(updatedAt = now())
        d.copy(recipes = d.recipes.filter { it.id != r.id } + nr)
    }

    fun deleteRecipe(id: String) = change { d ->
        d.copy(
            recipes = d.recipes.map { if (it.id == id) it.copy(deleted = true, updatedAt = now(), photos = emptyList()) else it },
            plan = d.plan.map { if (it.recipeId == id && !it.deleted) it.copy(deleted = true, updatedAt = now()) else it },
        )
    }

    fun toggleFavorite(r: Recipe) = saveRecipe(r.copy(favorite = !r.favorite))

    fun addPhoto(bytes: ByteArray, maxSize: Int = 1600): String? {
        val jpeg = platform.toJpeg(bytes, maxSize) ?: return null
        return store.savePhoto(jpeg)
    }

    // ---------------------------------------------------------------- Vorrat
    fun savePantry(p: PantryItem) = change { d ->
        d.copy(pantry = d.pantry.filter { it.id != p.id } + p.copy(updatedAt = now()))
    }

    /**
     * Bestand ändern. Fällt er unter den Mindestbestand, kommt der Artikel auf die Einkaufsliste
     * (sofern er dort nicht schon offen steht). Rückgabe: true, wenn er auf die Liste gesetzt wurde.
     */
    fun setPantryCount(p: PantryItem, count: Int): Boolean {
        val n = count.coerceAtLeast(0)
        val item = p.copy(count = n)
        // Letztes Stück einer von mehreren Packungen: die Packung ist leer
        if (n == 0 && packsOf(p, data.livePantry).any { it.id != p.id && it.count != 0 }) { useUp(p, shop = false); return false }
        val add = needsRestock(item, data.livePantry) && data.liveShopping.none { !it.done && it.name.trim().equals(p.name.trim(), true) }
        change { d ->
            val t = now()
            d.copy(
                pantry = d.pantry.filter { it.id != p.id } + item.copy(updatedAt = t),
                shopping = if (add) d.shopping + ShoppingItem(name = p.name, category = p.category, barcode = p.barcode, brand = p.brand, updatedAt = t)
                else d.shopping,
            )
        }
        return add
    }

    /** Einen Eintrag durch mehrere Packungen ersetzen (aufteilen oder eine davon öffnen). */
    fun replacePack(id: String, packs: List<PantryItem>) = change { d ->
        val t = now()
        d.copy(pantry = d.pantry.filter { it.id != id } + packs.map { it.copy(updatedAt = t) })
    }

    /** Packung leer: ins Archiv, auf Wunsch nachkaufen. */
    fun useUp(p: PantryItem, shop: Boolean) {
        val keep = shop && p.count != null // Gezähltes bleibt mit Bestand 0 stehen, beim Einkauf wird wieder hochgezählt
        undoable({ usedUp(it, p, keep, shop) }) { _, _ ->
            val kept = data.livePantry.any { it.id == p.id }
            val listed = data.liveShopping.any { !it.done && it.name.trim().equals(p.name.trim(), true) }
            "„${p.name}“ " + when {
                kept -> "auf die Einkaufsliste gesetzt (Bestand 0)"
                listed -> "ins Archiv gelegt, steht auf der Einkaufsliste"
                else -> "ins Archiv gelegt"
            }
        }
    }

    /** Vorrat, Einkaufsliste und Bons ändern, mit „Rückgängig“. [message] bekommt die Zahl geänderter Vorräte und neuer Einkäufe. */
    private fun undoable(f: (CookbookData) -> CookbookData, message: (Int, Int) -> String) {
        val before = data
        change(f)
        val after = data
        if (after.pantry == before.pantry && after.shopping == before.shopping && after.receipts == before.receipts) return
        /** Geändertes zurück auf den alten Stand, neu Dazugekommenes wieder weg. */
        fun <T : Synced> List<T>.back(old: List<T>, new: List<T>, stamp: (T, Boolean) -> T): List<T> {
            val o = old.associateBy { it.id }
            val touched = new.filter { o[it.id] != it }.map { it.id }.toSet()
            return map { x -> if (x.id !in touched) x else o[x.id]?.let { stamp(it, it.deleted) } ?: stamp(x, true) }
        }
        val had = before.shopping.map { it.id }.toSet()
        toastUndo(message(after.pantry.count { it !in before.pantry }, after.shopping.count { it.id !in had })) {
            change { d ->
                val t = now()
                d.copy(
                    pantry = d.pantry.back(before.pantry, after.pantry) { p, del -> p.copy(deleted = del, updatedAt = t) },
                    shopping = d.shopping.back(before.shopping, after.shopping) { s, del -> s.copy(deleted = del, updatedAt = t) },
                    receiptNames = d.receiptNames.back(before.receiptNames, after.receiptNames) { n, del -> n.copy(deleted = del, updatedAt = t) },
                    receipts = d.receipts.back(before.receipts, after.receipts) { r, del -> r.copy(deleted = del, updatedAt = t) },
                )
            }
        }
    }

    /** PDF eines Kassenbons lesen; bei Erfolg öffnet sich die Auswahl. */
    fun readReceipt(pdf: ByteArray) {
        scope.launch(safe) {
            val text = withContext(Dispatchers.IO) { runCatching { platform.pdfText(pdf) }.onFailure { logError("Kassenbon", it) }.getOrNull() }
            val r = text?.let(::parseReceipt)
            when {
                r != null -> receipt = r
                text == null -> toast("Diese PDF lässt sich nicht lesen")
                text.isBlank() -> toast("In der PDF steht kein Text – bitte den digitalen eBon nehmen, kein Foto oder Scan")
                else -> toast("Das sieht nicht nach einem REWE-eBon aus")
            }
        }
    }

    fun applyReceipt(r: Receipt, picks: List<ReceiptPick>) {
        val n = picks.count { it.on }
        val off = picks.mapNotNull { it.shopId }.distinct().size
        undoable({ de.bison.kochbuch.importer.applyReceipt(it, r, picks) }) { _, _ ->
            "$n Artikel in den Vorrat gelegt" + if (off > 0) ", $off von der Einkaufsliste genommen" else ""
        }
    }

    /** Vorrat speichern; ein Produktbild aus dem Netz wird vorher heruntergeladen und lokal abgelegt. */
    fun savePantryWithImage(p: PantryItem, imageUrl: String?) {
        if (imageUrl.isNullOrBlank() || p.photo.isNotBlank()) { savePantry(p); return }
        savePantry(p)
        // Läuft im UI-Scope; nur Download + Umrechnen auf dem IO-Thread
        scope.launch(safe) {
            val id = withContext(Dispatchers.IO) {
                runCatching { addPhoto(de.bison.kochbuch.importer.fetchBytes(imageUrl), maxSize = 800) }.getOrNull()
            } ?: return@launch
            data.pantry.firstOrNull { it.id == p.id && !it.deleted }?.let { savePantry(it.copy(photo = id)) }
        }
    }

    // Aus dem Vorrat genommene Artikel landen im Archiv und lassen sich von dort zurückholen oder nachkaufen.
    fun archivePantry(id: String) = change { d -> d.copy(pantry = archiveItems(d.pantry, setOf(id))) }

    fun unarchivePantry(p: PantryItem) = savePantry(unarchived(p))

    /** Endgültig löschen: bleibt nur als Grabstein für den Sync. */
    fun purgeArchived(ids: Collection<String>) = change { d ->
        val t = now()
        d.copy(pantry = d.pantry.map { if (it.id in ids && it.archivedAt != null) it.copy(archivedAt = null, updatedAt = t) else it })
    }

    /** Vorräte auf die Einkaufsliste; Rückgabe: wie viele neu dazugekommen sind. */
    fun shopPantry(items: List<PantryItem>): Int {
        val add = shoppingFor(items, data.shopping)
        if (add.isNotEmpty()) addShopping(add)
        return add.size
    }

    /** Nach dem Kochen den Vorrat anpassen, mit „Rückgängig“. */
    fun applyCooking(uses: List<de.bison.kochbuch.plan.CookUse>, actions: Map<String, de.bison.kochbuch.plan.CookAction>, shopEmpty: Boolean) {
        val n = uses.count { (actions[it.item.id] ?: de.bison.kochbuch.plan.CookAction.NICHTS) != de.bison.kochbuch.plan.CookAction.NICHTS }
        undoable({ de.bison.kochbuch.plan.applyCooked(it, uses, actions, shopEmpty) }) { _, added ->
            "Vorrat angepasst: $n Artikel" + if (added > 0) ", $added auf die Einkaufsliste" else ""
        }
    }

    // ---------------------------------------------------------------- Einkaufsliste
    fun saveShopping(i: ShoppingItem) = change { d ->
        d.copy(shopping = d.shopping.filter { it.id != i.id } + i.copy(updatedAt = now()))
    }

    fun addShopping(items: List<ShoppingItem>) = change { d ->
        val t = now()
        d.copy(shopping = d.shopping + items.map { it.copy(updatedAt = t) })
    }

    fun deleteShopping(ids: Collection<String>) = change { d ->
        val t = now()
        d.copy(shopping = d.shopping.map { if (it.id in ids && !it.deleted) it.copy(deleted = true, updatedAt = t) else it })
    }

    /** Abgehakte Einträge in den Vorrat legen und von der Liste nehmen. */
    fun moveDoneToPantry(): Int {
        val done = data.liveShopping.filter { it.done }
        if (done.isEmpty()) return 0
        change { d ->
            val t = now()
            d.copy(
                pantry = mergeIntoPantry(d.pantry, done, t),
                shopping = d.shopping.map { s -> if (done.any { it.id == s.id }) s.copy(deleted = true, updatedAt = t) else s },
            )
        }
        return done.size
    }

    // ---------------------------------------------------------------- Plan
    fun savePlan(e: PlanEntry) = change { d ->
        d.copy(plan = d.plan.filter { it.id != e.id } + e.copy(updatedAt = now()))
    }

    fun deletePlan(id: String) = change { d ->
        d.copy(plan = d.plan.map { if (it.id == id) it.copy(deleted = true, updatedAt = now()) else it })
    }

    // ---------------------------------------------------------------- Einstellungen & Sync
    fun updateSettings(s: Settings) {
        settings = s
        scope.launch(Dispatchers.IO + safe) { store.saveSettings(s) }
    }

    fun sync(quiet: Boolean = false) {
        if (syncJob?.isActive == true) return
        val s = settings
        if (s.syncMode == SyncMode.AUS) {
            if (!quiet) toast("Sync ist aus – in den Einstellungen einrichten")
            return
        }
        syncStatus = SyncStatus.Running
        syncJob = scope.launch(safe) {
            val before = data
            try {
                val res = withContext(Dispatchers.IO) {
                    val backend = backendFor(s) ?: throw SyncException("Sync ist aus")
                    syncNow(backend, store, before)
                }
                // Änderungen, die während des Syncs gemacht wurden, nicht verlieren
                data = merge(data, res.data)
                withContext(Dispatchers.IO) { store.saveData(data) }
                val t = now()
                updateSettings(settings.copy(lastSync = t))
                val info = buildList {
                    if (res.uploaded > 0) add("${res.uploaded} Fotos hoch")
                    if (res.downloaded > 0) add("${res.downloaded} Fotos geladen")
                }.joinToString(", ")
                syncStatus = SyncStatus.Ok(t, info)
                if (!quiet) toast("Synchronisiert" + if (info.isNotEmpty()) " ($info)" else "")
                if (data != res.data) {
                    autoSyncJob?.cancel()
                    autoSyncJob = scope.launch { delay(2000); sync(quiet = true) }
                }
            } catch (e: CancellationException) {
                syncStatus = SyncStatus.Idle
                throw e
            } catch (e: Exception) {
                val msg = (e as? SyncException)?.message ?: "${e.javaClass.simpleName}: ${e.message}"
                syncStatus = SyncStatus.Error(msg)
                if (!quiet) toast("Sync fehlgeschlagen: $msg")
            }
        }
    }

    // ---------------------------------------------------------------- Updates
    var update by mutableStateOf<de.bison.kochbuch.update.UpdateInfo?>(null)
    var updateProgress by mutableStateOf<Float?>(null); private set
    var updateChecking by mutableStateOf(false); private set
    val updateBaseUrl: String get() = settings.updateUrl.trim().ifBlank { BuildInfo.UPDATE_URL }

    /** Sucht nach einer neueren Version. Automatisch höchstens einmal am Tag und ohne Meldungen. */
    fun checkForUpdate(manual: Boolean) {
        val target = platform.updateTarget
        val base = updateBaseUrl
        if (target == null || base.isBlank()) {
            if (manual) toast(if (target == null) "Diese Installation kann sich nicht selbst aktualisieren" else "Keine Update-Adresse eingetragen")
            return
        }
        if (!manual && System.currentTimeMillis() - settings.lastUpdateCheck < 20 * 3600_000L) return
        if (updateChecking) return
        updateChecking = true
        scope.launch {
            try {
                val info = de.bison.kochbuch.update.fetchUpdateInfo(base)
                updateSettings(settings.copy(lastUpdateCheck = System.currentTimeMillis()))
                val file = info.fileFor(target)
                if (info.versionCode > BuildInfo.VERSION_CODE && file != null) {
                    update = info
                    // Nur für Tests: Update ohne Klick installieren
                    if (System.getenv("KOCHBUCH_TEST_UPDATE") == "1") installUpdate()
                }
                else if (manual) toast("Du hast die neueste Version (${BuildInfo.VERSION})")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (manual) toast("Update-Suche fehlgeschlagen: ${e.message}")
            } finally {
                updateChecking = false
            }
        }
    }

    /** Lädt das gefundene Update, prüft es und übergibt es dem System zur Installation. */
    fun installUpdate() {
        val info = update ?: return
        val target = platform.updateTarget ?: return
        val file = info.fileFor(target) ?: return
        if (updateProgress != null) return
        updateProgress = 0f
        scope.launch(safe) {
            try {
                val f = de.bison.kochbuch.update.downloadUpdate(updateBaseUrl, file, platform.updateDir) { p -> updateProgress = p }
                flushNow()
                platform.installUpdate(f)?.let(::toast)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                toast("Update fehlgeschlagen: ${e.message}")
            } finally {
                updateProgress = null
            }
        }
    }

    // ---------------------------------------------------------------- Läden-Karte (gerätelokal, nicht synchronisiert)
    val shopGeo by lazy { de.bison.kochbuch.map.ShopGeoCache(File(platform.storageDir, "laeden-orte.json")) }
    val tileCache by lazy { de.bison.kochbuch.map.TileCache(File(platform.storageDir, "karte")) }

    // ---------------------------------------------------------------- Bilder-Cache
    private val imageCache = object : LinkedHashMap<String, ImageBitmap>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, ImageBitmap>?) = size > 60
    }

    /** Bild aus dem Netz (Produktfotos in Suchergebnissen), im selben Cache. */
    suspend fun remoteImage(url: String, maxSize: Int): ImageBitmap? {
        val key = "url:$url@$maxSize"
        synchronized(imageCache) { imageCache[key] }?.let { return it }
        val img = withContext(Dispatchers.IO) {
            runCatching { platform.decodeImageBytes(de.bison.kochbuch.importer.fetchBytes(url), maxSize) }.getOrNull()
        } ?: return null
        synchronized(imageCache) { imageCache[key] = img }
        return img
    }

    suspend fun image(photoId: String, maxSize: Int): ImageBitmap? {
        val key = "$photoId@$maxSize"
        synchronized(imageCache) { imageCache[key] }?.let { return it }
        val f = store.photoFile(photoId)
        if (!f.exists()) return null
        val img = withContext(Dispatchers.IO) { runCatching { platform.decodeImage(f, maxSize) }.getOrNull() } ?: return null
        synchronized(imageCache) { imageCache[key] = img }
        return img
    }
}
