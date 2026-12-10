@echo off
rem Build release APK for AlarmClock (R8 + resource shrink, debug-signed).
rem Double-click this file. Output: app\build\outputs\apk\release\app-release.apk
rem Requires JAVA_HOME (JDK 17) and ANDROID_HOME / ANDROID_SDK_ROOT.
setlocal

cd /d "%~dp0"

if "%JAVA_HOME%"=="" (
    echo ERROR: JAVA_HOME is not set. Please set it to a JDK 17 installation.
    pause
    exit /b 1
)
if "%ANDROID_HOME%"=="" if "%ANDROID_SDK_ROOT%"=="" (
    echo ERROR: ANDROID_HOME / ANDROID_SDK_ROOT is not set.
    pause
    exit /b 1
)

set "PATH=%JAVA_HOME%\bin;%PATH%"

echo ================================================
echo  Building release APK ...
echo ================================================
call gradlew.bat assembleRelease --console=plain
set RESULT=%ERRORLEVEL%

echo.
if %RESULT% NEQ 0 (
    echo BUILD FAILED. See messages above.
) else (
    echo BUILD OK
    echo APK: %~dp0app\build\outputs\apk\release\app-release.apk
)
echo.
pause
