@echo off
rem Makes the osirix:// links of PACS web viewers ("export to OsiriX") open in this copy of Weasis.
rem Only the current user is changed (HKCU): no administrator rights are needed.
rem Run Unregister-OsiriX-links.bat to undo it. Run it again after moving this folder.
setlocal
set "EXE=%~dp0Weasis.exe"
if not exist "%EXE%" (
  echo Weasis.exe was not found next to this script.
  pause
  exit /b 1
)
set "KEY=HKCU\Software\Classes\osirix"
reg add "%KEY%" /ve /d "OsiriX link handler" /f >nul || goto :error
reg add "%KEY%" /v "URL Protocol" /d "" /f >nul || goto :error
reg add "%KEY%\DefaultIcon" /ve /d "\"%EXE%\",0" /f >nul || goto :error
reg add "%KEY%\shell\open\command" /ve /d "\"%EXE%\" \"%%1\"" /f >nul || goto :error
echo osirix:// links now open in %EXE%
pause
exit /b 0
:error
echo Registration failed.
pause
exit /b 1
