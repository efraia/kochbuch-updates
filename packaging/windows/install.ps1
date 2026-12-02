# Kochbuch für Windows installieren: kopiert die App nach %LOCALAPPDATA%\Programs\Kochbuch,
# legt Verknüpfungen im Startmenü und auf dem Desktop an und startet sie. Keine Admin-Rechte nötig.
$ErrorActionPreference = "Stop"
$src = $PSScriptRoot
$dest = Join-Path $env:LOCALAPPDATA "Programs\Kochbuch"
try {
    if ((Resolve-Path $src).Path -ne $dest) {
        Get-Process javaw -ErrorAction SilentlyContinue | Where-Object { $_.Path -like "$dest*" } | Stop-Process -Force
        New-Item -ItemType Directory -Force -Path $dest | Out-Null
        foreach ($part in @("app", "runtime")) {
            $t = Join-Path $dest $part
            if (Test-Path $t) { Remove-Item $t -Recurse -Force }
        }
        Copy-Item (Join-Path $src "*") $dest -Recurse -Force
    }
    $javaw = Join-Path $dest "runtime\bin\javaw.exe"
    $jar = Join-Path $dest "app\kochbuch.jar"
    $shell = New-Object -ComObject WScript.Shell
    $links = @(
        (Join-Path ([Environment]::GetFolderPath("Programs")) "Kochbuch.lnk"),
        (Join-Path ([Environment]::GetFolderPath("Desktop")) "Kochbuch.lnk")
    )
    foreach ($l in $links) {
        $s = $shell.CreateShortcut($l)
        $s.TargetPath = $javaw
        $s.Arguments = "-jar `"$jar`""
        $s.WorkingDirectory = $dest
        $s.IconLocation = (Join-Path $dest "kochbuch.ico")
        $s.Description = "Kochbuch – Rezepte, Wochenplan und Vorrat"
        $s.Save()
    }
    Start-Process -FilePath $javaw -ArgumentList "-jar", "`"$jar`"" -WorkingDirectory $dest
    Write-Host "Kochbuch ist installiert (Startmenü und Desktop)."
} catch {
    Write-Host "Installation fehlgeschlagen: $_"
    Read-Host "Enter zum Schließen"
}
