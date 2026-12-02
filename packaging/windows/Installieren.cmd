@echo off
rem Doppelklick: installiert das Kochbuch fuer diesen Benutzer (ohne Admin-Rechte)
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0install.ps1"
