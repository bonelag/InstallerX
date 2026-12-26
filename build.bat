@echo off
setlocal EnableExtensions EnableDelayedExpansion
chcp 65001 >nul

set "CALLER_DIR=%CD%"
cd /d "%~dp0"
set "ROOT_DIR=%cd%"
for %%I in ("%ROOT_DIR%\..") do set "PARENT_DIR=%%~fI"

set "APP_ID=com.android.packageinstaller"
set "VERSION_CODE=100000000"
set "BUILD_TYPE=release"
set "GRADLE_TASK=:app:assemblePreviewRelease"
set "BUILT_APK=%ROOT_DIR%\app\build\outputs\apk\Preview\release\app-Preview-release.apk"
set "SIG_BUNDLE=%ROOT_DIR%\signing\packageinstaller_orig_sig.zip"
set "REPACK_SCRIPT=%ROOT_DIR%\signing\repack_sig.py"
if not defined OUT_APK set "OUT_APK=%PARENT_DIR%\InstallerX_system_packageinstaller.apk"
set "DO_INSTALL=0"
set "DO_EXTRACT=0"
set "EXTRACT_ARG="

:parse_args
if "%~1"=="" goto args_done
if /I "%~1"=="--help" goto show_help
if /I "%~1"=="-h" goto show_help
if "%~1"=="/?" goto show_help
if /I "%~1"=="install" set "DO_INSTALL=1"
if /I "%~1"=="-i" set "DO_INSTALL=1"
if /I "%~1"=="debug" (
    set "BUILD_TYPE=debug"
    set "GRADLE_TASK=:app:assemblePreviewDebug"
    set "BUILT_APK=%ROOT_DIR%\app\build\outputs\apk\Preview\debug\app-Preview-debug.apk"
)
if /I "%~1"=="extract" (
    set "DO_EXTRACT=1"
    if not "%~2"=="" (
        if /I not "%~2"=="install" if /I not "%~2"=="-i" if /I not "%~2"=="debug" if /I not "%~2"=="--help" if /I not "%~2"=="-h" if not "%~2"=="/?" (
            set "EXTRACT_ARG=%~2"
            shift
        )
    )
)
shift
goto parse_args
:args_done

:: Tim Python (python hoac py -3)
set "PYTHON_CMD="
where python >nul 2>&1
if not errorlevel 1 (
    set "PYTHON_CMD=python"
) else (
    where py >nul 2>&1
    if not errorlevel 1 set "PYTHON_CMD=py -3"
)
if not defined PYTHON_CMD (
    echo [ERROR] Khong tim thay Python ^(python hoac py -3^).
    exit /b 1
)

if not exist "%REPACK_SCRIPT%" (
    echo [ERROR] Khong tim thay script repack: %REPACK_SCRIPT%
    exit /b 1
)

if "%DO_EXTRACT%"=="1" goto run_extract

:: 1. Tim JDK 25
set "JDK25="
if exist "%USERPROFILE%\.gradle\jdks\eclipse_adoptium-25-amd64-windows.2\bin\java.exe" (
    set "JDK25=%USERPROFILE%\.gradle\jdks\eclipse_adoptium-25-amd64-windows.2"
) else (
    for /d %%D in ("%USERPROFILE%\.gradle\jdks\*25*") do (
        if exist "%%~fD\bin\java.exe" set "JDK25=%%~fD"
    )
)
if not defined JDK25 (
    if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JDK25=%JAVA_HOME%"
)
if not defined JDK25 (
    echo [ERROR] Khong tim thay JDK 25 trong "%USERPROFILE%\.gradle\jdks\".
    exit /b 1
)
set "JAVA_HOME=%JDK25%"

:: 2. Tim Android SDK
if not defined ANDROID_HOME (
    if exist "D:\Code\REMOTE_DESKTOP\android\platforms" (
        set "ANDROID_HOME=D:\Code\REMOTE_DESKTOP\android"
    ) else if exist "%LOCALAPPDATA%\Android\Sdk\platforms" (
        set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
    )
)
if not defined ANDROID_HOME (
    echo [ERROR] Khong tim thay Android SDK. Hay dat bien ANDROID_HOME.
    exit /b 1
)
set "ANDROID_SDK_ROOT=%ANDROID_HOME%"

:: 3. Tim nguon chu ky (uu tien goi chu ky da trich xuat trong repo)
set "SIG_SRC="
if exist "%SIG_BUNDLE%" (
    set "SIG_SRC=%SIG_BUNDLE%"
) else if exist "%PARENT_DIR%\PackageInstaller_system_orig.apk" (
    set "SIG_SRC=%PARENT_DIR%\PackageInstaller_system_orig.apk"
) else if exist "%PARENT_DIR%\PackageInstaller.apk" (
    set "SIG_SRC=%PARENT_DIR%\PackageInstaller.apk"
)
if not defined SIG_SRC (
    echo [ERROR] Khong tim thay goi chu ky ^(%SIG_BUNDLE%^) hoac APK goc.
    echo        Hay chay "build.bat extract <duong_dan_apk_goc>" truoc.
    exit /b 1
)

echo ============================================================================
echo [1/3] Building %GRADLE_TASK% ^(%BUILD_TYPE%^)
echo       APP_ID       = %APP_ID%
echo       VERSION_CODE = %VERSION_CODE%
echo       JAVA_HOME    = %JAVA_HOME%
echo       ANDROID_HOME = %ANDROID_HOME%
echo ============================================================================

call "%ROOT_DIR%\gradlew.bat" %GRADLE_TASK% "-Dorg.gradle.java.home=%JAVA_HOME%" "-PAPP_ID=%APP_ID%" "-PVERSION_CODE=%VERSION_CODE%" --console=plain
if errorlevel 1 (
    echo [ERROR] Gradle build that bai!
    exit /b 1
)

if not exist "%BUILT_APK%" (
    echo [ERROR] Khong tim thay file APK sau build: %BUILT_APK%
    exit /b 1
)

echo.
echo ============================================================================
echo [2/3] Gan chu ky he thong tu: %SIG_SRC%
echo ============================================================================

%PYTHON_CMD% "%REPACK_SCRIPT%" repack "%SIG_SRC%" "%BUILT_APK%" "%OUT_APK%"
if errorlevel 1 (
    echo [ERROR] Repack giu chu ky that bai!
    exit /b 1
)

:: Kiem tra zipalign neu co
set "ZIPALIGN_EXE="
for /d %%B in ("%ANDROID_HOME%\build-tools\*") do (
    if exist "%%~fB\zipalign.exe" set "ZIPALIGN_EXE=%%~fB\zipalign.exe"
)
if defined ZIPALIGN_EXE (
    "%ZIPALIGN_EXE%" -c 4 "%OUT_APK%" >nul 2>&1
    if errorlevel 1 (
        echo [ERROR] zipalign -c 4 bao loi!
        exit /b 1
    ) else (
        echo [OK] zipalign -c 4 PASS
    )
)

echo.
echo ============================================================================
echo [3/3] HOAN TAT!
echo       Output APK: %OUT_APK%
echo ============================================================================

if "%DO_INSTALL%"=="1" (
    set "ADB_EXE="
    for %%A in (adb.exe) do if not defined ADB_EXE set "ADB_EXE=%%~$PATH:A"
    if not defined ADB_EXE if exist "%ANDROID_HOME%\platform-tools\adb.exe" set "ADB_EXE=%ANDROID_HOME%\platform-tools\adb.exe"
    if not defined ADB_EXE if exist "C:\DEV\adb\adb.EXE" set "ADB_EXE=C:\DEV\adb\adb.EXE"
    if not defined ADB_EXE (
        echo [ERROR] Khong tim thay adb.exe de cai dat!
        exit /b 1
    )
    echo [INSTALL] Dang day APK len thiet bi va cai qua root...
    "!ADB_EXE!" push "%OUT_APK%" "/data/local/tmp/ix_pi.apk"
    if errorlevel 1 exit /b 1
    "!ADB_EXE!" shell "su -c 'pm install -r -d /data/local/tmp/ix_pi.apk && pm install-existing --user 0 com.android.packageinstaller'"
    set "INST_ERR=!errorlevel!"
    "!ADB_EXE!" shell "rm -f /data/local/tmp/ix_pi.apk" >nul 2>&1
    if not "!INST_ERR!"=="0" (
        echo [ERROR] Cai dat qua root that bai!
        exit /b !INST_ERR!
    )
    echo [OK] Da cai dat thanh cong len thiet bi!
) else (
    echo Goi y: Chay "build.bat install" de tu dong build + cai luon qua ADB root.
)

exit /b 0

:run_extract
set "EXTRACT_SRC="
if defined EXTRACT_ARG (
    if exist "%EXTRACT_ARG%" (
        for %%F in ("%EXTRACT_ARG%") do set "EXTRACT_SRC=%%~fF"
    ) else if exist "%CALLER_DIR%\%EXTRACT_ARG%" (
        for %%F in ("%CALLER_DIR%\%EXTRACT_ARG%") do set "EXTRACT_SRC=%%~fF"
    ) else (
        set "EXTRACT_SRC=%EXTRACT_ARG%"
    )
) else if exist "%PARENT_DIR%\PackageInstaller_system_orig.apk" (
    set "EXTRACT_SRC=%PARENT_DIR%\PackageInstaller_system_orig.apk"
) else if exist "%PARENT_DIR%\PackageInstaller.apk" (
    set "EXTRACT_SRC=%PARENT_DIR%\PackageInstaller.apk"
)
if not defined EXTRACT_SRC (
    echo [ERROR] Khong tim thay APK goc de trich xuat chu ky.
    exit /b 1
)
if not exist "%EXTRACT_SRC%" (
    echo [ERROR] File APK goc khong ton tai: %EXTRACT_SRC%
    exit /b 1
)
if not exist "%ROOT_DIR%\signing" mkdir "%ROOT_DIR%\signing"
echo ============================================================================
echo [EXTRACT] Trich xuat chu ky goc tu: %EXTRACT_SRC%
echo           Output bundle: %SIG_BUNDLE%
echo ============================================================================
%PYTHON_CMD% "%REPACK_SCRIPT%" extract "%EXTRACT_SRC%" "%SIG_BUNDLE%"
if errorlevel 1 (
    echo [ERROR] Trich xuat chu ky that bai!
    exit /b 1
)
exit /b 0

:show_help
echo Su dung:
echo   build.bat [debug] [install^|-i]      Build APK he thong va tuy chon cai qua ADB root
echo   build.bat extract [path_to_orig_apk] Trich xuat goi chu ky goc vao signing\packageinstaller_orig_sig.zip
echo.
echo Bien moi truong tuy chon:
echo   OUT_APK   Duong dan file APK dau ra ^(mac dinh: %OUT_APK%^)
exit /b 0
