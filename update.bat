@echo off
rem Gets the latest version of BlockPhone and all its add-ons (they are all in this one repository).
setlocal
cd /d "%~dp0"

where git >nul 2>nul
if errorlevel 1 (
    echo Git is not installed. Get it from https://git-scm.com/download/win and run this again.
    pause
    exit /b 1
)

for /f "delims=" %%b in ('git rev-parse --abbrev-ref HEAD') do set BRANCH=%%b
echo Updating branch %BRANCH% ...
echo.

git pull --ff-only
if errorlevel 1 (
    echo.
    echo The update failed. Usually this means you changed some files here yourself.
    echo To keep your changes for later and update anyway, run:   git stash   then this file again.
    echo To throw your changes away instead, run:                  git reset --hard   then this file again.
    pause
    exit /b 1
)

echo.
echo Up to date. The latest changes:
git log -5 --format="  %%h  %%ad  %%s" --date=short
echo.
pause
