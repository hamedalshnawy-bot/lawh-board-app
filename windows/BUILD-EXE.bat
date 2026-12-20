@echo off
chcp 65001 >nul
setlocal EnableDelayedExpansion
title Build Lawh Setup EXE
cd /d "%~dp0"
echo ============================================
echo   Lawh - Build Setup EXE v4.5 (4.5.0)
echo ============================================
echo.
where node >nul 2>nul
if errorlevel 1 goto :no_node
where npm >nul 2>nul
if errorlevel 1 goto :no_node
echo Node found:
node --version
echo.

rem --- Close any running copy of the program so its EXE is not locked (EBUSY fix)
echo Closing any running copy of Lawh...
taskkill /IM "Lawh.exe" /F >nul 2>nul
timeout /t 2 /nobreak >nul


rem --- Clean old output folders with retries (antivirus may hold files briefly)
call :clean_folder release
call :clean_folder dist

rem --- Clear the electron-builder NSIS cache so a damaged copy is not reused
echo Clearing the NSIS builder cache...
for /d %%D in ("%LOCALAPPDATA%\electron-builder\Cache\nsis*") do call :clean_folder "%%D"

echo Step 1 of 2: Installing packages (internet needed this time only)...
echo No Visual Studio or compilers needed in this version.
call npm install
if errorlevel 1 goto :failed
echo.

echo Step 2 of 2: Building the Setup EXE into the release folder...
set ATTEMPT=0
:build_retry
set /a ATTEMPT+=1
echo.
echo Build attempt !ATTEMPT! of 3...
call npm run dist
if not errorlevel 1 goto :done
if !ATTEMPT! GEQ 3 goto :failed
set /a WAIT=ATTEMPT*15
echo.
echo Build stopped (the EXE file may be locked by Windows/antivirus scanning).
echo Waiting !WAIT! seconds, cleaning, and trying again automatically...
taskkill /IM "Lawh.exe" /F >nul 2>nul
timeout /t !WAIT! /nobreak >nul
call :clean_folder release
goto :build_retry

:done
echo.
echo ============================================
echo   DONE. Your Setup EXE is in the release folder.
echo ============================================
if exist "release" start "" "release"
pause
exit /b 0

:clean_folder
set CLEAN_TRIES=0
:clean_retry
if not exist "%~1" exit /b 0
rmdir /s /q "%~1" 2>nul
if not exist "%~1" exit /b 0
set /a CLEAN_TRIES+=1
if !CLEAN_TRIES! GEQ 5 (
  echo Note: could not fully remove old folder "%~1" yet - continuing anyway.
  exit /b 0
)
echo Old folder "%~1" is still locked, waiting 5 seconds and retrying...
taskkill /IM "Lawh.exe" /F >nul 2>nul
timeout /t 5 /nobreak >nul
goto :clean_retry

:no_node
echo Node.js is not installed on this computer yet.
echo.
where winget >nul 2>nul
if errorlevel 1 goto :open_node_site
echo Trying to install Node.js LTS automatically...
winget install --id OpenJS.NodeJS.LTS -e --accept-source-agreements --accept-package-agreements
echo.
echo If Node.js was installed, CLOSE this window and double-click
echo BUILD-EXE.bat again. That second run will build the EXE.
pause
exit /b 0

:open_node_site
echo Opening the Node.js download page...
echo Install the LTS version with the default settings,
echo then double-click BUILD-EXE.bat again.
start "" "https://nodejs.org"
pause
exit /b 0

:failed
echo.
echo ============================================
echo   Something stopped. Nothing is lost.
echo   Take a photo/screenshot of this window
echo   and send it to Sanusi to fix it.
echo ============================================
pause
exit /b 1
