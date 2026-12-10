package de.bison.kochbuch.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import de.bison.kochbuch.Credits
import de.bison.kochbuch.SyncStatus
import de.bison.kochbuch.data.SyncMode
import de.bison.kochbuch.data.ThemeMode
import de.bison.kochbuch.data.webdavUrl
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen() {
    val app = LocalApp.current
    val scope = rememberCoroutineScope()
    val s = app.settings
    var showPw by remember { mutableStateOf(false) }
    var showTech by rememberSaveable { mutableStateOf(false) }
    var slotsText by remember { mutableStateOf(s.planSlots.joinToString(", ")) }

    val wide = LocalWide.current
    val pc = LocalPc.current
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val syncSection = @Composable {
            Text("Synchronisation", style = MaterialTheme.typography.titleLarge)
            Text(
                "Rezepte, Vorrat, Wochenplan und Einkaufsliste liegen in einer Sync-Datei (kochbuch.json + Ordner „bilder“). " +
                    "Am einfachsten: auf Handy und PC dieselbe Nextcloud per WebDAV eintragen.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val modes = buildList {
                add(SyncMode.AUS to "Aus"); add(SyncMode.WEBDAV to "Nextcloud")
                if (!app.platform.isAndroid) add(SyncMode.ORDNER to "Ordner")
            }
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                modes.forEachIndexed { i, (m, label) ->
                    SegmentedButton(
                        selected = s.syncMode == m, onClick = { app.updateSettings(s.copy(syncMode = m)) },
                        shape = SegmentedButtonDefaults.itemShape(i, modes.size),
                    ) { Text(label) }
                }
            }

            when (s.syncMode) {
                SyncMode.WEBDAV -> {
                    OutlinedTextField(s.webdavServer, { app.updateSettings(s.copy(webdavServer = it.trim())) }, Modifier.fillMaxWidth(),
                        label = { Text("Nextcloud-Adresse") }, placeholder = { Text("https://cloud.example.de") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri))
                    OutlinedTextField(s.webdavUser, { app.updateSettings(s.copy(webdavUser = it.trim())) }, Modifier.fillMaxWidth(),
                        label = { Text("Benutzername") }, singleLine = true)
                    OutlinedTextField(
                        s.webdavPassword, { app.updateSettings(s.copy(webdavPassword = it.trim())) }, Modifier.fillMaxWidth(),
                        label = { Text("App-Passwort") }, singleLine = true,
                        supportingText = { Text("Nextcloud → Einstellungen → Sicherheit → „Neues App-Passwort erstellen“") },
                        visualTransformation = if (showPw) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton({ showPw = !showPw }) { Icon(if (showPw) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility, if (showPw) "Passwort verbergen" else "Passwort zeigen") }
                        },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    )
                    OutlinedTextField(s.webdavFolder, { app.updateSettings(s.copy(webdavFolder = it)) }, Modifier.fillMaxWidth(),
                        label = { Text("Ordner in der Nextcloud") }, singleLine = true,
                        supportingText = { Text("Wird angelegt, falls er fehlt. Auf allen Geräten gleich eintragen.") })
                    if (s.webdavServer.isNotBlank()) Text("WebDAV: ${s.webdavUrl()}", style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                SyncMode.ORDNER -> {
                    Text(
                        "Ein Ordner, den der Nextcloud-Client (oder Syncthing …) abgleicht. Das Handy kann nur per WebDAV " +
                            "synchronisieren – das passt zusammen, solange beide auf denselben Nextcloud-Ordner zeigen. " +
                            "Konfliktkopien des Clients werden automatisch eingearbeitet.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(s.folderPath, { app.updateSettings(s.copy(folderPath = it)) }, Modifier.weight(1f),
                            label = { Text("Sync-Ordner") }, singleLine = true)
                        OutlinedButton({ scope.launch { app.platform.pickFolder()?.let { app.updateSettings(app.settings.copy(folderPath = it)) } } }) {
                            Text("Wählen …")
                        }
                    }
                }
                SyncMode.AUS -> {}
            }

            if (s.syncMode != SyncMode.AUS) {
                SwitchRow("Automatisch synchronisieren", "Beim Start und nach Änderungen", s.autoSync) {
                    app.updateSettings(s.copy(autoSync = it))
                }
                FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { app.sync() }, enabled = app.syncStatus != SyncStatus.Running) {
                        Icon(Icons.Outlined.Sync, null); Spacer(Modifier.width(8.dp)); Text("Jetzt synchronisieren")
                    }
                    when (val st = app.syncStatus) {
                        SyncStatus.Running -> CircularProgressIndicator(Modifier.size(24.dp))
                        is SyncStatus.Error -> Text(st.message, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                        else -> if (s.lastSync > 0) Text("Zuletzt: " + SimpleDateFormat("dd.MM.yyyy HH:mm").format(Date(s.lastSync)),
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        val lookSection = @Composable {
            Text("Darstellung", style = MaterialTheme.typography.titleLarge)
            val themes = listOf(ThemeMode.SYSTEM to "System", ThemeMode.HELL to "Hell", ThemeMode.DUNKEL to "Dunkel")
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                themes.forEachIndexed { i, (m, label) ->
                    SegmentedButton(
                        selected = s.themeMode == m, onClick = { app.updateSettings(s.copy(themeMode = m)) },
                        shape = SegmentedButtonDefaults.itemShape(i, themes.size),
                    ) { Text(label) }
                }
            }
            if (app.platform.supportsDynamicColor) {
                SwitchRow("Farben vom Hintergrundbild", "Material You – aus: Terrakotta-Farben des Kochbuchs", s.dynamicColor) {
                    app.updateSettings(s.copy(dynamicColor = it))
                }
            }
        }
        val remindSection = @Composable {
            Text("Erinnerungen", style = MaterialTheme.typography.titleLarge)
            SwitchRow("Benachrichtigen, wenn etwas abläuft", "Ab 8 Uhr, einmal vorher und einmal am letzten Tag – auch wenn das Kochbuch zu ist", s.remindExpiry) { on ->
                scope.launch {
                    if (app.platform.setReminders(on)) app.updateSettings(app.settings.copy(remindExpiry = on))
                    else if (app.message == null) app.toast("Erinnerungen ließen sich nicht einrichten")
                }
            }
            if (s.remindExpiry) {
                val leads = listOf(1 to "1 Tag", 3 to "3 Tage", 7 to "7 Tage")
                Text("Wie lange vorher?", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    leads.forEachIndexed { i, (d, label) ->
                        SegmentedButton(
                            selected = s.remindDays == d, onClick = { app.updateSettings(s.copy(remindDays = d)) },
                            shape = SegmentedButtonDefaults.itemShape(i, leads.size),
                        ) { Text(label) }
                    }
                }
                OutlinedButton({
                    scope.launch {
                        app.flushNow()
                        if (!app.platform.setReminders(true)) return@launch // inzwischen gesperrt
                        when (app.platform.checkRemindersNow()) {
                            0 -> app.toast("In den nächsten Tagen läuft nichts ab")
                            -1 -> app.toast("Benachrichtigung konnte nicht gezeigt werden")
                        }
                    }
                }) {
                    Icon(Icons.Outlined.Notifications, null); Spacer(Modifier.width(8.dp)); Text("Jetzt prüfen")
                }
            }
        }
        val planSection = @Composable {
            Text("Wochenplan", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                slotsText, { slotsText = it }, Modifier.fillMaxWidth(), singleLine = true,
                label = { Text("Mahlzeiten (mit Komma)") },
                supportingText = { Text("z. B. Frühstück, Mittag, Abend, Snack") },
            )
            LaunchedEffect(slotsText) {
                val list = slotsText.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                if (list.isNotEmpty() && list != app.settings.planSlots) app.updateSettings(app.settings.copy(planSlots = list))
            }
        }
        val updateSection = @Composable {
            Text("Updates", style = MaterialTheme.typography.titleLarge)
            Text("Installiert: Version ${de.bison.kochbuch.BuildInfo.VERSION}", style = MaterialTheme.typography.bodyLarge)
            FlowRow(itemVerticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ app.checkForUpdate(manual = true) }, enabled = !app.updateChecking) {
                    Icon(Icons.Outlined.SystemUpdate, null); Spacer(Modifier.width(8.dp)); Text("Nach Updates suchen")
                }
                if (app.updateChecking) CircularProgressIndicator(Modifier.size(24.dp))
            }
            var urlText by remember { mutableStateOf(s.updateUrl) }
            OutlinedTextField(
                urlText, { urlText = it; app.updateSettings(app.settings.copy(updateUrl = it.trim())) }, Modifier.fillMaxWidth(),
                label = { Text("Update-Adresse") }, singleLine = true,
                placeholder = { Text(de.bison.kochbuch.BuildInfo.UPDATE_URL.ifBlank { "https://cloud.example.de/s/…" }) },
                supportingText = {
                    Text(if (de.bison.kochbuch.BuildInfo.UPDATE_URL.isNotBlank()) "Leer lassen = Standard-Adresse der Familie"
                        else "GitHub-Releases-Adresse oder Nextcloud-Freigabelink des Update-Ordners")
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            )
        }
        val aboutSection = @Composable {
            Text("Über", style = MaterialTheme.typography.titleLarge)
            val d = app.data
            Text("${d.liveRecipes.size} Rezepte · ${d.livePantry.size} Vorräte · ${d.livePlan.size} Planeinträge",
                style = MaterialTheme.typography.bodyMedium)
            Text("Daten auf diesem Gerät: ${app.store.dir.absolutePath}", style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "Lebensmittel-Vorschläge: eingebaute Grundliste und Open Food Facts (openfoodfacts.org, Datenbank unter ODbL-Lizenz).",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        val techSection = @Composable {
            Text("Technik & Quellen", style = MaterialTheme.typography.titleLarge)
            Text("Programmiersprachen, Bibliotheken, Datenquellen und Werkzeuge, mit denen das Kochbuch entsteht.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ app.platform.openUrl(Credits.REPO_URL) }) {
                    Icon(Icons.Outlined.Code, null); Spacer(Modifier.width(8.dp)); Text("Quellcode auf GitHub")
                }
                TextButton({ showTech = !showTech }) {
                    Icon(if (showTech) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, null)
                    Spacer(Modifier.width(8.dp)); Text(if (showTech) "Liste ausblenden" else "Liste anzeigen")
                }
            }
            if (showTech) Credits.groups.forEach { g ->
                Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(g.title, Modifier.padding(top = 4.dp).semantics { heading() },
                        style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    g.entries.forEach { e ->
                        Column {
                            Text(e.name, style = MaterialTheme.typography.bodyLarge)
                            Text(e.use, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
        val keysSection = @Composable {
            Text("Tastenkürzel", style = MaterialTheme.typography.titleLarge)
            SHORTCUTS.forEach { (keys, what) ->
                Row(Modifier.fillMaxWidth()) {
                    Text(what, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                    Text(keys, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        val side = if (pc) sidePadding(maxWidth, max = 1240.dp, min = 28.dp) else if (wide) sidePadding(maxWidth, max = 820.dp, min = 32.dp) else 16.dp
        val scroll = rememberScrollState()
        Column(
            Modifier.fillMaxSize().verticalScroll(scroll).padding(horizontal = side).padding(bottom = 48.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (wide) PageHeader("Einstellungen", "Sync mit Nextcloud, Wochenplan und Infos")
            else Text("Einstellungen", style = MaterialTheme.typography.headlineMedium,
                modifier = Modifier.windowInsetsPadding(WindowInsets.statusBars).padding(top = 16.dp, bottom = 8.dp))
            if (pc) {
                // PC: zwei Spalten mit Karten statt einer langen Liste
                val card = @Composable { section: @Composable () -> Unit ->
                    SectionCard(Modifier.fillMaxWidth()) { Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { section() } }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(20.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        card(syncSection)
                        if (app.platform.canRemind) card(remindSection)
                        card(aboutSection); card(techSection)
                    }
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(20.dp)) {
                        card(lookSection); card(planSection); card(updateSection); card(keysSection)
                    }
                }
            } else listOfNotNull(syncSection, lookSection, remindSection.takeIf { app.platform.canRemind }, planSection, updateSection, aboutSection, techSection)
                .forEachIndexed { i, section ->
                    if (i > 0) HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    section()
                }
        }
        PageScrollbar(scroll)
    }
}
