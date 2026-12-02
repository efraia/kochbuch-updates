# Kochbuch – Downloads

Fertige Versionen des Kochbuchs (Rezepte, Wochenplan, Einkaufsliste, Vorrat).
Hier liegen nur die Installationsdateien – die App sucht selbst nach neuen Versionen
(Einstellungen → Updates) und installiert sie auf Wunsch.

**Neueste Version:** [Releases → Latest](../../releases/latest)

## Installieren

### Android
1. `Kochbuch-<version>.apk` aus der neuesten Version herunterladen und öffnen.
2. Android fragt, ob der Browser Apps installieren darf → erlauben.
3. Später kommen Updates direkt in der App („Jetzt aktualisieren“).

### Windows
1. `Kochbuch-<version>-windows.zip` herunterladen, Rechtsklick → **Alle extrahieren**.
2. Im entpackten Ordner **Installieren.cmd** doppelklicken.
   Falls Windows warnt („Der Computer wurde durch Windows geschützt“): **Weitere Informationen → Trotzdem ausführen**.
3. Das Kochbuch steht danach im Startmenü und auf dem Desktop. Updates kommen über die App.

### Linux
```sh
tar -xzf Kochbuch-<version>-linux.tar.gz -C ~/.local/lib && mv ~/.local/lib/Kochbuch ~/.local/lib/kochbuch-app
~/.local/lib/kochbuch-app/bin/Kochbuch
```

## Daten
Jede App speichert ihre Daten auf dem eigenen Gerät. Zum Abgleich zwischen Geräten trägt man
in den Einstellungen eine eigene Nextcloud ein – diese Seite enthält keine persönlichen Daten.
