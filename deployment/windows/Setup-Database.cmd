@echo off
setlocal
cd /d "%~dp0"
echo Only for a NEW local Oracle Free installation. Skip if AUSHADHI already exists.
echo Enter the Oracle SYSTEM password when prompted.
where sqlplus.exe >nul 2>&1
if errorlevel 1 (
 echo SQL Plus missing. Install Oracle Database Free and reopen this window.
 pause
 exit /b 1
)
sqlplus.exe -L SYSTEM@localhost:1521/FREEPDB1 @Create-Schema.sql
if errorlevel 1 (
 echo Setup did not complete. Check the Oracle message above.
) else (
 echo Setup completed. Run Start.cmd next.
)
pause
