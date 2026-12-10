#!/bin/bash
# Baut das Windows-Paket (Zip mit eigener Java-Laufzeit) unter Linux.
# Ergebnis: packaging/release/Kochbuch-<version>-windows.zip
set -euo pipefail
cd "$(dirname "$0")/.."
export JAVA_HOME=${JAVA_HOME:-$HOME/Android/jdk-21.0.13.1+2}
VERSION=$(grep '^kochbuch.version=' gradle.properties | cut -d= -f2)
CACHE=$HOME/.cache/kochbuch-build
JDK_ZIP=$CACHE/dl/OpenJDK21U-jdk_x64_windows_hotspot_21.0.13.1_2.zip
JDK_URL="https://github.com/adoptium/temurin21-binaries/releases/download/jdk-21.0.13.1%2B2/$(basename "$JDK_ZIP")"
JDK_SHA=bbebea1469996b276683c9299c227b294f85c847039c82633218186a4ad4fbf2
# Muss exakt zur Linux-JDK-Version passen (jlink nimmt nur gleiche Builds)
MODULES=java.base,java.datatransfer,java.xml,java.prefs,java.desktop,java.logging,java.net.http,jdk.crypto.ec,jdk.unsupported

mkdir -p "$CACHE/dl"
[ -f "$JDK_ZIP" ] || curl -fsSL -o "$JDK_ZIP" "$JDK_URL"
echo "$JDK_SHA  $JDK_ZIP" | sha256sum -c --quiet
if [ ! -d "$CACHE/win-jdk/jmods" ]; then
    rm -rf "$CACHE/win-jdk" "$CACHE/win-tmp"; mkdir -p "$CACHE/win-tmp"
    unzip -q "$JDK_ZIP" -d "$CACHE/win-tmp"
    mv "$CACHE"/win-tmp/jdk-* "$CACHE/win-jdk"; rm -rf "$CACHE/win-tmp"
fi

echo "» App-Jar mit Windows-Bibliotheken bauen …"
./gradlew --console=plain -q -Pkochbuch.targetOs=windows :desktopApp:packageUberJarForCurrentOs
JAR=$(ls -t desktopApp/build/compose/jars/*.jar | head -1)
unzip -l "$JAR" | grep -q 'skiko-windows-x64.dll' || { echo "Fehler: Windows-Skiko fehlt im Jar"; exit 1; }

OUT=build/windows/Kochbuch
rm -rf build/windows; mkdir -p "$OUT/app"
echo "» Java-Laufzeit für Windows erzeugen …"
"$JAVA_HOME/bin/jlink" --module-path "$CACHE/win-jdk/jmods" --add-modules "$MODULES" \
    --strip-debug --no-header-files --no-man-pages --compress zip-6 --output "$OUT/runtime"
cp "$JAR" "$OUT/app/kochbuch.jar"
cp packaging/kochbuch.ico packaging/windows/install.ps1 packaging/windows/Installieren.cmd "$OUT/"
mkdir -p packaging/release
ZIP=packaging/release/Kochbuch-$VERSION-windows.zip
rm -f "$ZIP"
(cd build/windows && zip -qr9 "../../$ZIP" Kochbuch)
# Danach wieder für dieses System bauen, damit die Linux-App nicht Windows-Bibliotheken bekommt
./gradlew --console=plain -q :desktopApp:compileKotlin >/dev/null
echo "Fertig: $ZIP ($(du -h "$ZIP" | cut -f1))"
