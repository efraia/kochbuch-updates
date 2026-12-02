#!/bin/bash
# Baut die PC-App und installiert sie für den aktuellen Benutzer (ohne root).
set -e
cd "$(dirname "$0")/.."
export JAVA_HOME=${JAVA_HOME:-$HOME/Android/jdk-21.0.13.1+2}
./gradlew --console=plain -q :desktopApp:createDistributable
ZIEL=$HOME/.local/lib/kochbuch-app
rm -rf "$ZIEL"; mkdir -p "$ZIEL" ~/.local/share/applications ~/.local/share/icons/hicolor/256x256/apps ~/.local/bin
cp -r desktopApp/build/compose/binaries/main/app/Kochbuch/. "$ZIEL/"
cp packaging/kochbuch.png ~/.local/share/icons/hicolor/256x256/apps/kochbuch.png
ln -sf "$ZIEL/bin/Kochbuch" ~/.local/bin/kochbuch
cat > ~/.local/share/applications/kochbuch.desktop <<DESK
[Desktop Entry]
Type=Application
Name=Kochbuch
Comment=Rezepte, Wochenplan und Vorratsschrank
Exec=$ZIEL/bin/Kochbuch
Icon=kochbuch
Categories=Utility;
StartupWMClass=de-bison-kochbuch-MainKt
DESK
update-desktop-database ~/.local/share/applications 2>/dev/null || true
echo "Installiert: $ZIEL (Starter: Kochbuch, Befehl: kochbuch)"
