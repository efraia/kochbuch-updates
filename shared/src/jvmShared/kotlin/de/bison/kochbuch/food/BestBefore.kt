package de.bison.kochbuch.food

import java.time.LocalDate
import java.time.YearMonth

/**
 * Mindesthaltbarkeit kann auf Packungen unterschiedlich genau stehen:
 * Tag („24.12.2026“), nur Monat („12.2026“) oder nur Jahr („2027“).
 * Gespeichert wird ISO in der jeweiligen Genauigkeit: „2026-12-24“, „2026-12“, „2027“.
 * Gerechnet wird mit dem letzten Tag des Zeitraums (Monats- bzw. Jahresende).
 */

/** Eingabe → ISO-Text der passenden Genauigkeit; "" bei leerer Eingabe, null wenn nicht erkannt. */
fun parseBestBefore(s: String, today: LocalDate = LocalDate.now()): String? {
    val t = s.trim()
    if (t.isEmpty()) return ""
    // nur Jahr
    Regex("^(\\d{4})$").find(t)?.let { return it.groupValues[1].takeIf { y -> y.toInt() in 1900..2999 } }
    // Monat und Jahr: 12.2026, 12/2026, 12.26 ist mehrdeutig (Tag.Monat) → nur 4-stelliges Jahr, oder ISO 2026-12
    Regex("^(\\d{1,2})\\s*[./-]\\s*(\\d{4})$").find(t)?.let { m ->
        val mo = m.groupValues[1].toInt(); val y = m.groupValues[2].toInt()
        return if (mo in 1..12 && y in 1900..2999) YearMonth.of(y, mo).toString() else null
    }
    Regex("^(\\d{4})-(\\d{1,2})$").find(t)?.let { m ->
        val y = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
        return if (mo in 1..12) YearMonth.of(y, mo).toString() else null
    }
    // ganzes Datum
    runCatching { return LocalDate.parse(t).toString() }
    val m = Regex("^(\\d{1,2})\\.(\\d{1,2})\\.?(\\d{2,4})?$").find(t) ?: return null
    val d = m.groupValues[1].toInt(); val mo = m.groupValues[2].toInt()
    val yRaw = m.groupValues[3]
    val y = when {
        yRaw.isEmpty() -> today.year
        yRaw.length == 2 -> 2000 + yRaw.toInt()
        yRaw.length == 4 -> yRaw.toInt()
        else -> return null
    }
    return runCatching { LocalDate.of(y, mo, d).toString() }.getOrNull()
}

/** Letzter Tag, an dem das Lebensmittel laut Packung noch mindestens haltbar ist; null = keine Angabe. */
fun bestBeforeDate(iso: String): LocalDate? {
    val t = iso.trim()
    if (t.isEmpty()) return null
    return runCatching { LocalDate.parse(t) }.getOrNull()
        ?: runCatching { YearMonth.parse(t).atEndOfMonth() }.getOrNull()
        ?: t.toIntOrNull()?.takeIf { t.length == 4 }?.let { LocalDate.of(it, 12, 31) }
}

/** true, wenn nur Monat oder Jahr angegeben ist (kein genauer Tag). */
fun isPartialBestBefore(iso: String): Boolean = iso.trim().let { it.isNotEmpty() && runCatching { LocalDate.parse(it) }.isFailure }

/** Für Eingabefelder und knappe Anzeigen: „24.12.2026“, „12.2026“ oder „2027“. */
fun formatBestBefore(iso: String): String {
    val t = iso.trim()
    runCatching { return LocalDate.parse(t).let { "%02d.%02d.%04d".format(it.dayOfMonth, it.monthValue, it.year) } }
    runCatching { return YearMonth.parse(t).let { "%02d.%04d".format(it.monthValue, it.year) } }
    return t
}

private val MONTHS = listOf("Januar", "Februar", "März", "April", "Mai", "Juni", "Juli", "August", "September", "Oktober", "November", "Dezember")

/** Ausgeschrieben für Monat/Jahr: „Ende März 2027“, „Ende 2027“; null bei genauem Datum. */
fun bestBeforeLong(iso: String): String? {
    val t = iso.trim()
    runCatching { return YearMonth.parse(t).let { "Ende ${MONTHS[it.monthValue - 1]} ${it.year}" } }
    return if (t.length == 4 && t.toIntOrNull() != null) "Ende $t" else null
}
