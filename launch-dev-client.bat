@echo off
rem Starts Minecraft with BlockPhone, every add-on (Social, Tech+, Cybersecurity, Bank, Casino)
rem and MCEF for the Browser app, built from the code in this folder.
rem The game folder (worlds, settings, screenshots) is the "run" folder next to this file.
setlocal
cd /d "%~dp0"

where java >nul 2>nul
if errorlevel 1 (
    if not defined JAVA_HOME (
        echo Java 21 is needed. Get it from https://adoptium.net/temurin/releases/?version=21 and run this again.
        pause
        exit /b 1
    )
)

echo Building the mods and starting the game. The first time takes a few minutes:
echo Gradle downloads Minecraft, Fabric and MCEF.
echo.
call gradlew.bat :devclient:runClient
if errorlevel 1 (
    echo.
    echo The game did not start. The messages above say why.
    pause
    exit /b 1
)
