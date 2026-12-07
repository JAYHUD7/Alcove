@echo off
setlocal EnableExtensions
rem ======================================================================
rem  Odin Launcher - build the debug APK and install it on the Odin 3 via ADB
rem
rem    build_and_install.bat          build + install + launch
rem    build_and_install.bat home     ...and set it as the default Home app
rem    build_and_install.bat ui       skip the build: push app\src\main\assets\ui\*
rem                                   to /sdcard/Alcove/ and reload (OVERWRITES device edits)
rem
rem  Several devices connected? The Odin is picked automatically, or set ADB_SERIAL=<serial>.
rem ======================================================================

cd /d "%~dp0"
set PKG=app.alcove
set ACT=%PKG%/.MainActivity
set APK=app\build\outputs\apk\debug\app-debug.apk
set MODE=%~1

rem ---- locate JDK (Android Studio's bundled one if JAVA_HOME isn't set)
if not defined JAVA_HOME if exist "%ProgramFiles%\Android\Android Studio\jbr\bin\java.exe" set "JAVA_HOME=%ProgramFiles%\Android\Android Studio\jbr"

rem ---- locate Android SDK and make sure local.properties points at it
if not defined ANDROID_HOME if defined ANDROID_SDK_ROOT set "ANDROID_HOME=%ANDROID_SDK_ROOT%"
if not defined ANDROID_HOME set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
if not exist "%ANDROID_HOME%\platform-tools" (
  echo [!] Android SDK not found at "%ANDROID_HOME%". Set ANDROID_HOME and retry.
  exit /b 1
)
if not exist local.properties (
  set "SDKDIR=%ANDROID_HOME:\=/%"
  call echo sdk.dir=%%SDKDIR%%> local.properties
)

rem ---- adb
set "ADB=%ANDROID_HOME%\platform-tools\adb.exe"
if not exist "%ADB%" set ADB=adb
rem Several devices (e.g. a phone on wireless debugging)? Use ADB_SERIAL, else pick the Odin automatically.
if not defined ADB_SERIAL for /f "tokens=1" %%D in ('call "%ADB%" devices -l ^| findstr /i "Odin"') do set "ADB_SERIAL=%%D"
if defined ADB_SERIAL set "ADB=%ADB% -s %ADB_SERIAL%"

if /i "%MODE%"=="ui" goto push_ui

echo.
echo === Building debug APK ===
call "%~dp0gradlew.bat" assembleDebug
if errorlevel 1 (
  echo [!] Build failed.
  exit /b 1
)

call :need_device || exit /b 1

echo.
echo === Installing %APK% ===
%ADB% install -r -d "%APK%"
if errorlevel 1 (
  echo [!] Install failed. If it says INSTALL_FAILED_UPDATE_INCOMPATIBLE, run:
  echo       adb uninstall %PKG%
  exit /b 1
)

rem Pre-grant "All files access" so the UI lives in /sdcard/Alcove with no prompt.
%ADB% shell appops set --uid %PKG% MANAGE_EXTERNAL_STORAGE allow >nul 2>&1

if /i "%MODE%"=="home" (
  echo === Setting Alcove as the default Home app ===
  %ADB% shell cmd package set-home-activity %ACT%
)

echo.
echo === Launching ===
%ADB% shell am force-stop %PKG%
%ADB% shell am start -n %ACT% >nul
echo Done. UI files: /sdcard/Alcove/   (Select > Reload UI, or hold START, after editing)
exit /b 0

:push_ui
call :need_device || exit /b 1
echo === Pushing UI files to /sdcard/Alcove/ ===
%ADB% shell mkdir -p /sdcard/Alcove
for %%F in (index.html style.css app.js platforms.json emulators.json) do %ADB% push "app\src\main\assets\ui\%%F" /sdcard/Alcove/%%F
for %%D in (logos sounds fonts) do %ADB% push "app\src\main\assets\ui\%%D" /sdcard/Alcove/
rem The launcher watches the folder and auto-reloads; this is a fallback nudge.
%ADB% shell am start -n %ACT% >nul
echo Done.
exit /b 0

:need_device
%ADB% get-state >nul 2>&1
if errorlevel 1 (
  echo [!] No device found. Enable USB debugging on the Odin 3 ^(Settings ^> Developer options^),
  echo     plug it in and accept the prompt, or use "adb connect <ip>:<port>" for wireless debugging.
  exit /b 1
)
exit /b 0
