package de.bison.kochbuch

import de.bison.kochbuch.food.ExpiryReminder
import de.bison.kochbuch.food.reminderLines
import de.bison.kochbuch.food.reminderTitle
import de.bison.kochbuch.food.runReminderCheck
import java.awt.SystemTray
import java.awt.Toolkit
import java.awt.TrayIcon
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * Ablauf-Erinnerungen am PC: Das System startet die App alle zwei Stunden kurz mit [ARG] ohne Fenster
 * (Linux: systemd-Timer des Benutzers, Windows: Aufgabenplanung). Gemeldet wird höchstens einmal am Tag.
 */
object DesktopReminders {
    const val ARG = "--erinnern"
    private const val UNIT = "kochbuch-erinnerung"

    fun check(dir: File, force: Boolean): Int = runReminderCheck(dir, force) { due ->
        runCatching { if (isWindows) showWindows(due, wait = !force) else showLinux(due) }.getOrDefault(false)
    }

    /** Zeitplan ein- oder ausschalten; beliebig oft aufrufbar. */
    fun schedule(installDir: File, dataDir: File, on: Boolean): Boolean =
        if (isWindows) scheduleWindows(installDir, dataDir, on) else scheduleLinux(installDir, on)

    private fun exec(vararg cmd: String): Boolean {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start()
        if (!p.waitFor(30, TimeUnit.SECONDS)) { p.destroyForcibly(); return false }
        return p.exitValue() == 0
    }

    private fun lines(due: List<ExpiryReminder>): String {
        val all = reminderLines(due)
        return if (due.size == 1) "Im Kochbuch unter „Vorrat“ ansehen"
        else (all.take(6) + listOfNotNull("und ${all.size - 6} weitere".takeIf { all.size > 6 })).joinToString("\n")
    }

    // ------------------------------------------------------------------ Linux
    private fun showLinux(due: List<ExpiryReminder>): Boolean {
        // Der Text darf einfaches Markup enthalten – Namen wie „Salz & Pfeffer“ deshalb maskieren
        val body = lines(due).replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
        return exec("notify-send", "--app-name=Kochbuch", "--icon=kochbuch", "--", reminderTitle(due), body)
    }

    private fun scheduleLinux(installDir: File, on: Boolean): Boolean {
        val config = System.getenv("XDG_CONFIG_HOME")?.takeIf { it.isNotBlank() } ?: (System.getProperty("user.home") + "/.config")
        val units = File(config, "systemd/user")
        val service = File(units, "$UNIT.service")
        val timer = File(units, "$UNIT.timer")
        if (!on) {
            exec("systemctl", "--user", "disable", "--now", "$UNIT.timer")
            service.delete(); timer.delete()
            exec("systemctl", "--user", "daemon-reload")
            return true
        }
        units.mkdirs()
        val bin = File(installDir, "bin/Kochbuch").absolutePath
        service.writeText("""
            |[Unit]
            |Description=Kochbuch: ablaufende Vorräte melden
            |ConditionFileIsExecutable=${bin.replace("%", "%%")}
            |
            |[Service]
            |Type=oneshot
            |ExecStart="${bin.replace("%", "%%")}" $ARG
            |TimeoutStartSec=3min
            |""".trimMargin())
        timer.writeText("""
            |[Unit]
            |Description=Kochbuch: ablaufende Vorräte melden (höchstens einmal am Tag)
            |
            |[Timer]
            |OnCalendar=*-*-* 08/2:05:00
            |Persistent=true
            |
            |[Install]
            |WantedBy=timers.target
            |""".trimMargin())
        return exec("systemctl", "--user", "daemon-reload") && exec("systemctl", "--user", "enable", "--now", "$UNIT.timer")
    }

    // ------------------------------------------------------------------ Windows
    private fun showWindows(due: List<ExpiryReminder>, wait: Boolean): Boolean {
        if (!SystemTray.isSupported()) return false
        val image = Toolkit.getDefaultToolkit().createImage(DesktopReminders::class.java.getResource("/icon.png"))
        val icon = TrayIcon(image, "Kochbuch").apply { isImageAutoSize = true }
        SystemTray.getSystemTray().add(icon)
        icon.displayMessage(reminderTitle(due), lines(due), TrayIcon.MessageType.NONE)
        // Das Symbol muss stehen bleiben, solange die Meldung zu sehen ist
        val remove = Thread { Thread.sleep(15_000); SystemTray.getSystemTray().remove(icon) }.apply { isDaemon = true; start() }
        if (wait) remove.join()
        return true
    }

    private const val WINDOWS_TASK_PS1 = """param([string]${'$'}Dir, [string]${'$'}Mode)
${'$'}ErrorActionPreference = "Stop"
${'$'}name = "Kochbuch Erinnerung"
if (${'$'}Mode -eq "aus") { Unregister-ScheduledTask -TaskName ${'$'}name -Confirm:${'$'}false -ErrorAction SilentlyContinue; exit 0 }
${'$'}jar = Join-Path ${'$'}Dir "app\kochbuch.jar"
${'$'}action = New-ScheduledTaskAction -Execute (Join-Path ${'$'}Dir "runtime\bin\javaw.exe") -Argument ('-jar "' + ${'$'}jar + '" $ARG') -WorkingDirectory ${'$'}Dir
${'$'}trigger = New-ScheduledTaskTrigger -Once -At "08:05" -RepetitionInterval (New-TimeSpan -Hours 2)
${'$'}settings = New-ScheduledTaskSettingsSet -StartWhenAvailable -AllowStartIfOnBatteries -DontStopIfGoingOnBatteries -ExecutionTimeLimit (New-TimeSpan -Minutes 5)
Register-ScheduledTask -TaskName ${'$'}name -Action ${'$'}action -Trigger ${'$'}trigger -Settings ${'$'}settings -Force | Out-Null
"""

    private fun scheduleWindows(installDir: File, dataDir: File, on: Boolean): Boolean {
        val script = File(dataDir, "erinnerung.ps1").apply { writeText(WINDOWS_TASK_PS1) }
        return exec("powershell.exe", "-NoProfile", "-ExecutionPolicy", "Bypass", "-WindowStyle", "Hidden",
            "-File", script.absolutePath, installDir.absolutePath, if (on) "an" else "aus")
    }
}
