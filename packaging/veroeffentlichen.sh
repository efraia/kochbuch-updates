#!/bin/bash
# Baut Android, Linux und Windows, schreibt version.json mit Prüfsummen und legt alles in einen Ordner.
#
#   packaging/veroeffentlichen.sh "Was ist neu (kurz, wird in der App angezeigt)" [Zielordner]
#
# Ohne Zielordner wird ein GitHub-Release in efraia/kochbuch-updates angelegt (öffentlich; die Apps
# holen von dort über releases/latest/download). Mit Zielordner (z. B. zum Testen) wird nur kopiert.
# Vorher in gradle.properties kochbuch.version und kochbuch.versionCode erhöhen!
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME=${JAVA_HOME:-$HOME/Android/jdk-21.0.13.1+2}
NOTES=${1:?"Bitte kurz beschreiben, was neu ist"}
TARGET=${2:-}
REPO=efraia/kochbuch-updates
VERSION=$(grep '^kochbuch.version=' gradle.properties | cut -d= -f2)
CODE=$(grep '^kochbuch.versionCode=' gradle.properties | cut -d= -f2)
REL=packaging/release/$VERSION
mkdir -p "$REL"

echo "» Version $VERSION (Code $CODE)"
echo "» Android …"
./gradlew --console=plain -q :androidApp:assembleRelease
cp androidApp/build/outputs/apk/release/androidApp-release.apk "$REL/Kochbuch-$VERSION.apk"

echo "» Linux …"
./gradlew --console=plain -q :desktopApp:createDistributable
tar -czf "$REL/Kochbuch-$VERSION-linux.tar.gz" -C desktopApp/build/compose/binaries/main/app Kochbuch

echo "» Windows …"
./packaging/windows-bauen.sh >/dev/null
mv "packaging/release/Kochbuch-$VERSION-windows.zip" "$REL/"

entry() {  # Dateiname → JSON-Objekt mit Prüfsumme und Größe
    local f="$REL/$1"
    printf '{"file": "%s", "sha256": "%s", "size": %s}' "$1" "$(sha256sum "$f" | cut -d' ' -f1)" "$(stat -c %s "$f")"
}
python3 - "$REL/version.json" "$VERSION" "$CODE" "$NOTES" \
    "$(entry "Kochbuch-$VERSION.apk")" "$(entry "Kochbuch-$VERSION-linux.tar.gz")" "$(entry "Kochbuch-$VERSION-windows.zip")" <<'PY'
import json, sys, datetime
out, version, code, notes, apk, linux, win = sys.argv[1:]
json.dump({"version": version, "versionCode": int(code), "notes": notes, "date": datetime.date.today().isoformat(),
           "android": json.loads(apk), "linux": json.loads(linux), "windows": json.loads(win)},
          open(out, "w", encoding="utf-8"), ensure_ascii=False, indent=2)
PY

if [ -n "$TARGET" ]; then
    mkdir -p "$TARGET"
    find "$TARGET" -maxdepth 1 -name 'Kochbuch-*' ! -name "Kochbuch-$VERSION*" -delete
    cp "$REL"/Kochbuch-* "$TARGET/"
    cp "$REL/version.json" "$TARGET/version.json"
    echo "» In $TARGET abgelegt"
else
    if gh release view "v$VERSION" --repo "$REPO" >/dev/null 2>&1; then
        echo "Release v$VERSION gibt es schon – erst Version in gradle.properties erhöhen"; exit 1
    fi
    # Alle Dateien in einem Schritt: „latest“ zeigt erst danach auf die neue Version
    gh release create "v$VERSION" --repo "$REPO" --title "Kochbuch $VERSION" --notes "$NOTES" --latest \
        "$REL/Kochbuch-$VERSION.apk" "$REL/Kochbuch-$VERSION-linux.tar.gz" "$REL/Kochbuch-$VERSION-windows.zip" "$REL/version.json"
    echo "» Veröffentlicht: https://github.com/$REPO/releases/tag/v$VERSION"
fi
ls -la "$REL"
