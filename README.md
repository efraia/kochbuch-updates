# Kochbuch

Rezepte, Wochenplan, Einkaufsliste und Vorratsschrank – für **Android, Windows und Linux**.
Eine gemeinsame Oberfläche mit Compose Multiplatform; Abgleich zwischen Geräten über die eigene Nextcloud.

**Neueste Version herunterladen:** [Releases → Latest](../../releases/latest)

## Installieren

Die App sucht selbst nach neuen Versionen (Einstellungen → Updates) und installiert sie auf Wunsch.

### Android
1. `Kochbuch-<version>.apk` aus der neuesten Version herunterladen und öffnen.
2. Android fragt, ob der Browser Apps installieren darf → erlauben.
3. Updates kommen später direkt in der App („Jetzt aktualisieren“). Beim ersten Update fragt Android einmal,
   ob das Kochbuch Apps installieren darf („Dieser Quelle vertrauen“).

### Windows
1. `Kochbuch-<version>-windows.zip` herunterladen, Rechtsklick → **Alle extrahieren**.
2. Im entpackten Ordner **Installieren.cmd** doppelklicken.
   Falls Windows warnt („Der Computer wurde durch Windows geschützt“): **Weitere Informationen → Trotzdem ausführen**.
3. Das Kochbuch steht danach im Startmenü und auf dem Desktop (installiert nach `%LOCALAPPDATA%\Programs\Kochbuch`,
   Daten in `%APPDATA%\Kochbuch`).

### Linux
```sh
tar -xzf Kochbuch-<version>-linux.tar.gz -C ~/.local/lib && mv ~/.local/lib/Kochbuch ~/.local/lib/kochbuch-app
~/.local/lib/kochbuch-app/bin/Kochbuch
```
Oder aus dem Quellcode: `packaging/installieren.sh` (legt auch einen Starter im Menü an).

### Daten und Abgleich
Jede App speichert ihre Daten auf dem eigenen Gerät. Zum Abgleich zwischen Geräten in den Einstellungen
eine Nextcloud (WebDAV, App-Passwort) eintragen – oder am PC einen synchronisierten Ordner.
Die Einstellungen (inkl. Passwort) bleiben auf dem Gerät und werden nicht synchronisiert.

## Funktionen
- Rezepte von Hand, aus einem Link (schema.org/JSON-LD und Fallbacks) oder aus einem Foto (Texterkennung)
- Kochmodus: Zutaten abhaken, ein Schritt pro Seite in großer Schrift, Display bleibt an
- Wochenplan mit Einkaufsliste (fehlende Zutaten), Teilen und Drucken
- REWE-eBon (PDF) einlesen: hakt die Einkaufsliste ab und legt die Artikel mit Laden und Kaufdatum in den Vorrat
- Vorratsschrank mit Grundliste und Open Food Facts (Suche, Barcode), Mindesthaltbarkeit,
  „geöffnet am“ mit Richtwerten, Lagerorte – Inhalt je Lagerort zum Ausdrucken für die Schranktür
- Vorrat als Regale: je Lagerort ein Schrank, Artikel stehen auf Brettern (am PC auch als Tabelle)
- Mehrere Packungen eines Artikels als Stapel, jede mit eigenem MHD und Öffnungsdatum
- Nach dem Kochen Zutaten aus dem Vorrat nehmen: Mengen abziehen oder als aufgebraucht ins Archiv legen
- Archiv: Aufgebrauchtes zurücklegen, nachkaufen oder endgültig löschen
- Umrechnungen passend zum Rezept (Löffel ↔ Gramm, Stückgewichte, Hefe, Backofen)
- Material 3: Hell/Dunkel, Material You (Android 12+), Navigationsleiste unten bzw. links ab 600 dp

## Technik und Quellen

### Programmiersprachen
- **Kotlin** – Apps für Android, Windows und Linux
- **JavaScript, HTML und CSS** – Kochbuch im Browser, ohne Framework
- **PHP** – Weiterleiter zur Nextcloud und Erinnerungen der Website
- **Python und Bash** – Hilfsskripte zum Bauen, Testen und Veröffentlichen
- **PowerShell** – Installation und Updates unter Windows

### Bibliotheken der Apps
- **Compose Multiplatform und Material 3** – gemeinsame Oberfläche für Handy und PC, Symbole
- **kotlinx.serialization und kotlinx.coroutines** – Datenformat (JSON) und Hintergrundaufgaben
- **OkHttp** – Netzwerk und Abgleich per WebDAV
- **jsoup** – Rezepte aus Webseiten lesen
- **Apache PDFBox und PdfBox-Android** – Text aus Kassenbon-PDFs lesen (Apache-2.0)
- **AndroidX (CameraX, WorkManager, ExifInterface)** – Kamera, Erinnerungen und Foto-Ausrichtung auf Android
- **Google ML Kit** – Barcode- und Texterkennung, direkt auf dem Handy

### Weitere Bausteine
- **zxing-wasm und zxing-cpp** – Barcode-Erkennung im Browser (MIT, Apache-2.0)
- **pdf.js** – Text aus Kassenbon-PDFs im Browser lesen (Mozilla, Apache-2.0)
- **Inter** – Schrift am PC und im Browser, falls installiert

### Daten und Dienste
- **Open Food Facts, Open Beauty Facts und Open Products Facts** – Produktdaten und -fotos (Datenbank unter ODbL)
- **OpenStreetMap und Nominatim** – Läden-Karte und Ortssuche, © OpenStreetMap-Mitwirkende (ODbL)
- **Nextcloud** – Abgleich zwischen den Geräten über WebDAV
- **GitHub** – Quellcode, Downloads und App-Updates

### Werkzeuge
- **Gradle und Android-SDK** – Bauen der Apps
- **Eclipse Temurin (JDK 21)** – Java-Laufzeit, mit jpackage und jlink für die PC-Pakete
- **Git und GitHub CLI** – Versionsverwaltung und Veröffentlichen
- **Node.js, Puppeteer, Chromium, WsgiDAV und Podman** – Tests der Website und des Abgleichs
- **Claude Code** – KI-Assistent von Anthropic, hilft beim Programmieren

## Entwicklung

### Aufbau
- `shared/src/jvmShared/` – fast der gesamte Code (Android und Desktop sind beide JVM)
  - `data/` Modell, lokale Ablage (`kochbuch.json`, `einstellungen.json`, `bilder/`), Zusammenführen
  - `sync/` Sync per WebDAV (Nextcloud) oder Ordner; ETag/If-Match, Konfliktkopien werden eingearbeitet
  - `importer/` Rezept aus Link: JSON-LD → Microdata → WordPress-Plugins → „recipe-step“-Blöcke → Überschriften → Freitext
  - `food/` Grundliste, Open Food Facts, Symbole, Haltbarkeit nach dem Öffnen, Lagerorte
  - `plan/` Wochenplan, Einkaufsliste, Teilen-Text, Druck-HTML (Rezept, Wochenplan, Lagerorte)
  - `update/` Update-Suche (`version.json`), Download mit SHA-256-Prüfung
  - `ui/` Oberfläche
- `androidApp/` – Fotoauswahl, Kamera, ML-Kit-Texterkennung, Barcode-Scanner, Drucken, Teilen, Update-Installation
- `desktopApp/` – Desktop-Start (Linux/Windows), Druck über Browser, Selbst-Update per Hilfsskript
- `nextcloud-app/` – Versuch einer Nextcloud-Web-App (nicht Teil der Releases)
- `packaging/` – Installation, Windows-Paket, Veröffentlichen

### Bauen und testen
Benötigt JDK 21 (Temurin) und für Android das Android-SDK (`local.properties` mit `sdk.dir=…`).
```bash
export JAVA_HOME=/pfad/zu/jdk-21
./gradlew :androidApp:assembleDebug          # APK
./gradlew :desktopApp:run                    # PC-App direkt starten
./gradlew :shared:desktopTest                # Tests
packaging/windows-bauen.sh                   # Windows-Zip (unter Linux gebaut, mit eigener Java-Laufzeit)
```
Testschalter der PC-App: `KOCHBUCH_START=plan|einkauf|vorrat|einstellungen|rezept:<id>`, `KOCHBUCH_HANDY=1`
(Handy-Layout), `KOCHBUCH_TEST_UPDATE=1` (gefundenes Update sofort installieren).
Druckvorschau: `KOCHBUCH_HTML_DUMP=<ordner mit kochbuch.json> ./gradlew :shared:desktopTest --tests '*HtmlDump*' --rerun`.

### Version und Veröffentlichen
Version, Versionscode und Update-Adresse stehen in `gradle.properties` und landen in der generierten Klasse `BuildInfo`.
```bash
# gradle.properties: kochbuch.version und kochbuch.versionCode erhöhen, dann
packaging/veroeffentlichen.sh "Was ist neu"   # baut Android, Linux, Windows und legt ein GitHub-Release an
```
Die Apps lesen `releases/latest/download/version.json` und laden die passende Datei.
Android-Updates müssen mit demselben Schlüssel signiert sein; der Schlüssel liegt nur lokal
(`packaging/signing/`, nicht im Repo).
