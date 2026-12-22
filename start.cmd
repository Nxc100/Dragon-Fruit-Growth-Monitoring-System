@echo off
setlocal
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0start.ps1" %*
if errorlevel 1 (
  echo Startup failed. See the message above and the local-data\logs folder.
  pause
  exit /b 1
)

