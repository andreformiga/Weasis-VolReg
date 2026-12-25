@echo off
rem Removes the osirix:// link registration made by Register-OsiriX-links.bat (current user only).
reg delete "HKCU\Software\Classes\osirix" /f >nul 2>&1
echo osirix:// links are no longer handled by Weasis.
pause
