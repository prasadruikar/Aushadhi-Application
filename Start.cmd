@echo off
cd /d "%~dp0"
powershell.exe -NoProfile -ExecutionPolicy RemoteSigned -File "%~dp0Launch.ps1"
if "%errorlevel%"=="42" exit /b 0
pause
