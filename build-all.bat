@echo off
rem Builds the phone and every add-on, one by one, and puts the finished jars in the "jars" folder.
rem The block* mods are named iblock* there (blockphone is just iblock). Only the file names
rem change: the mod ids inside the jars stay the same, as the add-ons need them.
setlocal
cd /d "%~dp0"

rem Java 21 (the JDK): JAVA_HOME if set, then the usual install folders, then the PATH.
if defined JAVA_HOME if not exist "%JAVA_HOME%\bin\javac.exe" set "JAVA_HOME="
if not defined JAVA_HOME (
    for %%v in ("Eclipse Adoptium" "Java" "Microsoft" "Zulu") do (
        for /d %%d in ("%ProgramFiles%\%%~v\*21*") do (
            if exist "%%~d\bin\javac.exe" set "JAVA_HOME=%%~d"
        )
    )
)
if not defined JAVA_HOME (
    where javac >nul 2>nul
    if errorlevel 1 (
        echo The Java 21 JDK is needed. Get it from https://adoptium.net/temurin/releases/?version=21 and run this again.
        pause
        exit /b 1
    )
)

for /f "tokens=1,* delims==" %%a in (gradle.properties) do (
    if "%%a"=="mod_version" set "MOD_VERSION=%%b"
    if "%%a"=="minecraft_version" set "MC_VERSION=%%b"
)
set "VERSION=%MOD_VERSION%+%MC_VERSION%"
set "FAILED="
rem Gradle's working files go outside this folder: OneDrive locks them if the repository is in it.
set "IBLOCK_BUILD_DIR=%USERPROFILE%\.gradle\iblock-build"
if not exist jars mkdir jars

echo Building version %VERSION%. The first time takes a few minutes:
echo Gradle downloads Minecraft and Fabric.

rem          folder  built as     named
call :build  phone   blockphone   iblock
call :build  social  blocksocial  iblocksocial
call :build  tech    blocktech    iblocktech
call :build  bank    blockbank    iblockbank
call :build  casino  blockcasino  iblockcasino
call :build  npc     blocknpc     iblocknpc
call :build  spy     spytech      spytech
call :build  maid    maidlink     maidlink

echo.
echo The "jars" folder now has:
dir /b jars\*.jar 2>nul
echo.
if defined FAILED (
    echo These did not build:%FAILED%
    echo The messages above say why.
    pause
    exit /b 1
)
echo All mods were built.
pause
exit /b 0

:build
echo.
echo === %3 ===
rem Remove this mod's older jar first, so a failed build never leaves an outdated one behind.
del /q "jars\%3-*.jar" 2>nul
call .\gradlew.bat -I devtools\build-dir.init.gradle --project-cache-dir "%IBLOCK_BUILD_DIR%\cache" :%1:remapJar --console=plain
if errorlevel 1 (
    set "FAILED=%FAILED% %3"
    exit /b 0
)
copy /y "%IBLOCK_BUILD_DIR%\%1\libs\%2-%VERSION%.jar" "jars\%3-%VERSION%.jar" >nul
if errorlevel 1 set "FAILED=%FAILED% %3"
exit /b 0
