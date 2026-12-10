package de.bison.kochbuch

/** Womit das Kochbuch gebaut ist. Gleiche Liste in README.md und auf der Website (eigenes Repo, web/public/technik.js) (CreditsTest vergleicht). */
object Credits {
    const val REPO_URL = "https://github.com/efraia/kochbuch-updates"

    class Entry(val name: String, val use: String)
    class Group(val title: String, val entries: List<Entry>)

    val groups = listOf(
        Group("Programmiersprachen", listOf(
            Entry("Kotlin", "Apps für Android, Windows und Linux"),
            Entry("JavaScript, HTML und CSS", "Kochbuch im Browser, ohne Framework"),
            Entry("PHP", "Weiterleiter zur Nextcloud und Erinnerungen der Website"),
            Entry("Python und Bash", "Hilfsskripte zum Bauen, Testen und Veröffentlichen"),
            Entry("PowerShell", "Installation und Updates unter Windows"),
        )),
        Group("Bibliotheken der Apps", listOf(
            Entry("Compose Multiplatform und Material 3", "gemeinsame Oberfläche für Handy und PC, Symbole"),
            Entry("kotlinx.serialization und kotlinx.coroutines", "Datenformat (JSON) und Hintergrundaufgaben"),
            Entry("OkHttp", "Netzwerk und Abgleich per WebDAV"),
            Entry("jsoup", "Rezepte aus Webseiten lesen"),
            Entry("Apache PDFBox und PdfBox-Android", "Text aus Kassenbon-PDFs lesen (Apache-2.0)"),
            Entry("AndroidX (CameraX, WorkManager, ExifInterface)", "Kamera, Erinnerungen und Foto-Ausrichtung auf Android"),
            Entry("Google ML Kit", "Barcode- und Texterkennung, direkt auf dem Handy"),
        )),
        Group("Weitere Bausteine", listOf(
            Entry("zxing-wasm und zxing-cpp", "Barcode-Erkennung im Browser (MIT, Apache-2.0)"),
            Entry("pdf.js", "Text aus Kassenbon-PDFs im Browser lesen (Mozilla, Apache-2.0)"),
            Entry("Inter", "Schrift am PC und im Browser, falls installiert"),
        )),
        Group("Daten und Dienste", listOf(
            Entry("Open Food Facts, Open Beauty Facts und Open Products Facts", "Produktdaten und -fotos (Datenbank unter ODbL)"),
            Entry("OpenStreetMap und Nominatim", "Läden-Karte und Ortssuche, © OpenStreetMap-Mitwirkende (ODbL)"),
            Entry("Nextcloud", "Abgleich zwischen den Geräten über WebDAV"),
            Entry("GitHub", "Quellcode, Downloads und App-Updates"),
        )),
        Group("Werkzeuge", listOf(
            Entry("Gradle und Android-SDK", "Bauen der Apps"),
            Entry("Eclipse Temurin (JDK 21)", "Java-Laufzeit, mit jpackage und jlink für die PC-Pakete"),
            Entry("Git und GitHub CLI", "Versionsverwaltung und Veröffentlichen"),
            Entry("Node.js, Puppeteer, Chromium, WsgiDAV und Podman", "Tests der Website und des Abgleichs"),
            Entry("Claude Code", "KI-Assistent von Anthropic, hilft beim Programmieren"),
        )),
    )
}
