package de.bison.kochbuch.food

import de.bison.kochbuch.data.CookbookData
import de.bison.kochbuch.data.DATA_FILE
import de.bison.kochbuch.data.Settings
import de.bison.kochbuch.data.Store
import de.bison.kochbuch.data.SyncMode
import de.bison.kochbuch.data.decodeData
import de.bison.kochbuch.data.json
import de.bison.kochbuch.data.merge
import de.bison.kochbuch.data.writeAtomic
import de.bison.kochbuch.sync.backendFor
import kotlinx.serialization.Serializable
import java.io.File
import java.time.LocalDate
import java.time.LocalDateTime

/** So viele Tage wird eine verpasste Erinnerung nachgeholt (Handy aus o. Ä.); Älteres meldet sich nicht mehr. */
private const val CATCH_UP_DAYS = 3L

/** Ab dieser Uhrzeit wird erinnert. */
const val REMIND_FROM_HOUR = 8

data class ExpiryReminder(val key: String, val name: String, val daysLeft: Long)

/**
 * Was ist heute zu melden? Jeder Artikel höchstens zweimal: einmal [leadDays] Tage vorher und einmal am
 * letzten Tag. [notified] enthält die Schlüssel schon gezeigter Erinnerungen; ändert sich das Datum
 * (z. B. durch Öffnen), ist der Schlüssel neu. Gleiche Regeln wie web/public/ablauf.js.
 */
fun dueReminders(data: CookbookData, leadDays: Int, notified: Set<String>, today: LocalDate = LocalDate.now()): List<ExpiryReminder> =
    data.livePantry.mapNotNull { p ->
        if (p.count == 0) return@mapNotNull null // aufgebraucht
        val left = p.daysLeft(today) ?: return@mapNotNull null
        if (left > leadDays || left < -CATCH_UP_DAYS) return@mapNotNull null
        val stage = if (left <= 0) "heute" else "bald"
        ExpiryReminder("${p.id}|${p.useBy()}|$stage", p.name, left).takeIf { it.key !in notified }
    }.sortedWith(compareBy({ it.daysLeft }, { it.name.lowercase() }))

private fun whenText(d: Long) = when {
    d < -1 -> "seit ${-d} Tagen abgelaufen"
    d == -1L -> "seit gestern abgelaufen"
    d == 0L -> "heute"
    d == 1L -> "morgen"
    else -> "in $d Tagen"
}

fun reminderTitle(list: List<ExpiryReminder>): String {
    val one = list.singleOrNull() ?: return "${list.size} Vorräte laufen ab"
    return if (one.daysLeft < 0) "${one.name} ist ${whenText(one.daysLeft)}" else "${one.name} läuft ${whenText(one.daysLeft)} ab"
}

fun reminderLines(list: List<ExpiryReminder>): List<String> = list.map { "${it.name} – ${whenText(it.daysLeft)}" }

/** Gerätelokal gemerkt: wann zuletzt geprüft und was schon gemeldet wurde. */
@Serializable
data class ReminderState(val lastDay: String = "", val notified: Set<String> = emptySet())

class ReminderStore(dir: File) {
    private val file = File(dir, "erinnerungen.json")
    fun load(): ReminderState = runCatching { json.decodeFromString(ReminderState.serializer(), file.readText()) }.getOrElse { ReminderState() }
    fun save(s: ReminderState) = writeAtomic(file, json.encodeToString(ReminderState.serializer(), s).toByteArray())
}

/** Schlüssel von Artikeln, die es nicht mehr gibt, wieder vergessen. */
fun pruneNotified(notified: Set<String>, data: CookbookData): Set<String> {
    val ids = data.livePantry.mapTo(HashSet()) { it.id }
    return notified.filterTo(LinkedHashSet()) { it.substringBefore('|') in ids }
}

/**
 * Daten für die Hintergrundprüfung: lokaler Stand plus Nextcloud. Nur lesend – das Schreiben bleibt beim
 * normalen Sync der geöffneten App. Ohne Netz zählt der lokale Stand.
 */
fun loadForReminders(store: Store, settings: Settings): CookbookData {
    val local = store.loadData()
    if (settings.syncMode == SyncMode.AUS || !settings.autoSync) return local
    return runCatching { backendFor(settings)?.read(DATA_FILE)?.let { merge(local, decodeData(it.first)) } }.getOrNull() ?: local
}

/**
 * Eine Prüfung für alle Geräte. Von selbst höchstens einmal am Tag und erst ab [REMIND_FROM_HOUR] Uhr, mit [force]
 * („Jetzt prüfen“) sofort und samt schon Gemeldetem. [show] zeigt die Meldung; gibt es false zurück, wird nichts
 * abgehakt und der nächste Lauf versucht es wieder. Rückgabe: Zahl der gemeldeten Vorräte, -1 wenn das Zeigen scheiterte.
 */
@Synchronized
fun runReminderCheck(
    dir: File, force: Boolean, now: LocalDateTime = LocalDateTime.now(), show: (List<ExpiryReminder>) -> Boolean,
): Int {
    val store = Store(dir)
    val settings = store.loadSettings()
    val states = ReminderStore(dir)
    val state = states.load()
    val today = now.toLocalDate()
    if (!force && (!settings.remindExpiry || state.lastDay == today.toString() || now.hour < REMIND_FROM_HOUR)) return 0
    val data = loadForReminders(store, settings)
    val due = dueReminders(data, settings.remindDays, if (force) emptySet() else state.notified, today)
    if (due.isNotEmpty() && !show(due)) return -1
    states.save(ReminderState(
        if (force) state.lastDay else today.toString(),
        pruneNotified(state.notified, data) + due.map { it.key },
    ))
    return due.size
}
