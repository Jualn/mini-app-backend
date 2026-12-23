@echo off
rem IntelliJ sources this file after Make. Export the application variables outside setlocal.
set "SPRING_CONFIG_ADDITIONAL_LOCATION=file:./target/branch-preflight-failed.properties"
set "JUALN_IDEA_SESSION="
for /f %%G in ('powershell.exe -NoProfile -Command "[guid]::NewGuid().ToString()"') do set "JUALN_IDEA_SESSION=%%G"
if not defined JUALN_IDEA_SESSION exit /b 1
set "JUALN_IDEA_FILE=%LOCALAPPDATA%\JualnCampus\environments\idea-%JUALN_IDEA_SESSION%.env"
setlocal
rem Windows PowerShell 5 must not load the parent's PowerShell 7 modules.
set "PSModulePath="
powershell.exe -NoProfile -File "%~dp0local-dev.ps1" -Action Idea -IdeaSession "%JUALN_IDEA_SESSION%" 1>&2
if errorlevel 1 exit /b 1
endlocal
if not exist "%JUALN_IDEA_FILE%" exit /b 1
chcp 65001 >nul
(
for /f "usebackq delims=" %%L in ("%JUALN_IDEA_FILE%") do set "%%L"
del /q "%JUALN_IDEA_FILE%"
if exist "%JUALN_IDEA_FILE%" exit /b 1
)
set "JUALN_IDEA_SESSION="
set "JUALN_IDEA_FILE="
set "SPRING_CONFIG_ADDITIONAL_LOCATION="
