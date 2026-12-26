@echo off
setlocal EnableExtensions EnableDelayedExpansion
chcp 65001 >nul

set "CALLER_DIR=%CD%"
cd /d "%~dp0"
set "SELF_BAT=%~f0"
set "ROOT_DIR=%cd%"
for %%I in ("%ROOT_DIR%\..") do set "PARENT_DIR=%%~fI"

set "APP_ID=com.android.packageinstaller"
set "VERSION_CODE=100000000"
set "BUILD_TYPE=release"
set "GRADLE_TASK=:app:assemblePreviewRelease"
set "BUILT_APK=%ROOT_DIR%\app\build\outputs\apk\Preview\release\app-Preview-release.apk"
set "SIG_BUNDLE=%ROOT_DIR%\signing\packageinstaller_orig_sig.zip"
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

%PYTHON_CMD% -c "import pathlib, sys; marker = '#_' + '_PY_START__'; s = pathlib.Path(sys.argv[1]).read_text(encoding='utf-8').split(marker, 1)[1]; exec(compile(s, sys.argv[1], 'exec'))" "%SELF_BAT%" repack "%SIG_SRC%" "%BUILT_APK%" "%OUT_APK%"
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
%PYTHON_CMD% -c "import pathlib, sys; marker = '#_' + '_PY_START__'; s = pathlib.Path(sys.argv[1]).read_text(encoding='utf-8').split(marker, 1)[1]; exec(compile(s, sys.argv[1], 'exec'))" "%SELF_BAT%" extract "%EXTRACT_SRC%" "%SIG_BUNDLE%"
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

#__PY_START__
import json
import struct
import sys
import zipfile
from pathlib import Path

SIG_BLOCK_MAGIC = b"APK Sig Block 42"
ALIGN_EXTRA_ID = 0xD935
V1_SIG_SUFFIXES = (".SF", ".RSA", ".DSA", ".EC")

BUNDLE_SIG_BLOCK = "apk_sig_block.bin"
BUNDLE_METADATA = "metadata.json"
BUNDLE_META_PREFIX = "meta_inf/"


def find_eocd(data: bytes) -> int:
    min_off = max(0, len(data) - 65557)
    pos = len(data) - 22
    while pos >= min_off:
        pos = data.rfind(b"PK\x05\x06", min_off, pos + 4)
        if pos < 0:
            break
        cmt_len = struct.unpack_from("<H", data, pos + 20)[0]
        if pos + 22 + cmt_len == len(data):
            return pos
        pos -= 1
    raise ValueError("Valid ZIP EOCD record not found")


def extract_apk_sig_block(apk_path: Path) -> bytes:
    data = apk_path.read_bytes()
    eocd = find_eocd(data)
    cd_off = struct.unpack_from("<I", data, eocd + 16)[0]
    if cd_off < 32 or data[cd_off - 16 : cd_off] != SIG_BLOCK_MAGIC:
        raise ValueError(f"APK Signing Block magic not found before cd_off={cd_off}")
    blk_size_tail = struct.unpack_from("<Q", data, cd_off - 24)[0]
    sig_start = cd_off - 8 - blk_size_tail
    if sig_start < 0:
        raise ValueError(f"Invalid APK Signing Block size: {blk_size_tail}")
    blk_size_head = struct.unpack_from("<Q", data, sig_start)[0]
    if blk_size_head != blk_size_tail:
        raise ValueError(f"Mismatched APK Signing Block sizes: {blk_size_head} != {blk_size_tail}")
    return data[sig_start:cd_off]


def safe_datetime(dt: tuple[int, ...] | list[int]) -> tuple[int, int, int, int, int, int]:
    y, m, d, hh, mm, ss = dt[:6]
    if y < 1980 or m < 1 or m > 12 or d < 1 or d > 31:
        return (1981, 1, 1, 1, 1, 2)
    return (y, m, d, hh, mm, ss)


def is_orig_sig_meta_entry(name: str) -> bool:
    upper = name.upper()
    if upper in ("META-INF/MANIFEST.MF", "META-INF/SIG-VSIGNER.TXT"):
        return True
    return upper.startswith("META-INF/") and "/" not in upper[9:] and upper.endswith(V1_SIG_SUFFIXES)


def make_align_extra(header_offset: int, fname_len: int, align: int) -> bytes:
    base = header_offset + 30 + fname_len
    if base % align == 0:
        return b""
    pad = (align - ((base + 6) % align)) % align
    return struct.pack("<HHH", ALIGN_EXTRA_ID, 2 + pad, align) + (b"\x00" * pad)


def cmd_extract(orig_apk: Path, out_bundle: Path) -> None:
    if not orig_apk.is_file():
        raise FileNotFoundError(f"Original APK not found: {orig_apk}")

    sig_block = extract_apk_sig_block(orig_apk)
    if not sig_block:
        raise ValueError("Extracted APK Signing Block is empty")

    orig_sig_entries: list[tuple[dict, bytes]] = []
    with zipfile.ZipFile(orig_apk, "r") as z_orig:
        for info in z_orig.infolist():
            if is_orig_sig_meta_entry(info.filename):
                payload = z_orig.read(info.filename)
                orig_sig_entries.append(
                    (
                        {
                            "filename": info.filename,
                            "date_time": list(info.date_time),
                            "external_attr": info.external_attr,
                            "create_system": info.create_system,
                            "file_size": len(payload),
                        },
                        payload,
                    )
                )

    if not orig_sig_entries:
        raise ValueError(f"No META-INF signature entries found in {orig_apk}")

    out_bundle.parent.mkdir(parents=True, exist_ok=True)
    tmp_bundle = out_bundle.with_suffix(".zip.tmp")

    metadata = {
        "format": 1,
        "source": orig_apk.name,
        "sig_block_size": len(sig_block),
        "entries": [meta for meta, _ in orig_sig_entries],
    }

    with zipfile.ZipFile(tmp_bundle, "w", compression=zipfile.ZIP_DEFLATED) as z_bundle:
        z_bundle.writestr(
            zipfile.ZipInfo(BUNDLE_SIG_BLOCK, (2026, 1, 1, 0, 0, 0)),
            sig_block,
            compress_type=zipfile.ZIP_DEFLATED,
        )
        z_bundle.writestr(
            zipfile.ZipInfo(BUNDLE_METADATA, (2026, 1, 1, 0, 0, 0)),
            json.dumps(metadata, indent=2).encode("utf-8"),
            compress_type=zipfile.ZIP_DEFLATED,
        )
        for meta, payload in orig_sig_entries:
            z_bundle.writestr(
                zipfile.ZipInfo(BUNDLE_META_PREFIX + meta["filename"], (2026, 1, 1, 0, 0, 0)),
                payload,
                compress_type=zipfile.ZIP_DEFLATED,
            )

    tmp_bundle.replace(out_bundle)
    print(
        f"[OK] Extracted signature bundle: {out_bundle} | "
        f"bundle_size={out_bundle.stat().st_size} bytes | "
        f"sig_entries={len(orig_sig_entries)} | sig_block={len(sig_block)} bytes"
    )


def load_signature_source(sig_src: Path) -> tuple[bytes, list[tuple[dict, bytes]]]:
    with zipfile.ZipFile(sig_src, "r") as z_sig:
        names = set(z_sig.namelist())
        if BUNDLE_SIG_BLOCK in names and BUNDLE_METADATA in names:
            sig_block = z_sig.read(BUNDLE_SIG_BLOCK)
            meta = json.loads(z_sig.read(BUNDLE_METADATA).decode("utf-8"))
            if len(sig_block) != meta["sig_block_size"] or len(sig_block) < 32:
                raise ValueError("Corrupted APK Signing Block in signature bundle")
            if sig_block[-16:] != SIG_BLOCK_MAGIC:
                raise ValueError("Invalid APK Signing Block magic in signature bundle")
            blk_size_tail = struct.unpack_from("<Q", sig_block, len(sig_block) - 24)[0]
            blk_size_head = struct.unpack_from("<Q", sig_block, 0)[0]
            if blk_size_head != blk_size_tail or blk_size_tail != len(sig_block) - 8:
                raise ValueError("Mismatched APK Signing Block internal sizes in signature bundle")

            entries: list[tuple[dict, bytes]] = []
            for entry_meta in meta["entries"]:
                payload = z_sig.read(BUNDLE_META_PREFIX + entry_meta["filename"])
                if "file_size" in entry_meta and len(payload) != entry_meta["file_size"]:
                    raise ValueError(f"Size mismatch for signature entry {entry_meta['filename']}")
                entries.append((entry_meta, payload))
            if not entries:
                raise ValueError("Signature bundle contains no META-INF signature entries")
            return sig_block, entries

        sig_block = extract_apk_sig_block(sig_src)
        entries = []
        for info in z_sig.infolist():
            if is_orig_sig_meta_entry(info.filename):
                payload = z_sig.read(info.filename)
                entries.append(
                    (
                        {
                            "filename": info.filename,
                            "date_time": list(info.date_time),
                            "external_attr": info.external_attr,
                            "create_system": info.create_system,
                            "file_size": len(payload),
                        },
                        payload,
                    )
                )
        if not entries:
            raise ValueError(f"No META-INF signature entries found in {sig_src}")
        return sig_block, entries


def cmd_repack(sig_src: Path, built_apk: Path, out_apk: Path) -> None:
    sig_block, orig_sig_entries = load_signature_source(sig_src)
    out_apk.parent.mkdir(parents=True, exist_ok=True)
    tmp_apk = out_apk.with_suffix(".apk.tmp")

    sig_names = {meta["filename"] for meta, _ in orig_sig_entries}

    with zipfile.ZipFile(built_apk, "r") as z_built, zipfile.ZipFile(tmp_apk, "w", allowZip64=False) as z_out:
        for meta, payload in orig_sig_entries:
            zi = zipfile.ZipInfo(meta["filename"], safe_datetime(meta["date_time"]))
            zi.external_attr = meta["external_attr"]
            zi.create_system = meta["create_system"]
            z_out.writestr(zi, payload, compress_type=zipfile.ZIP_DEFLATED)

        for info in z_built.infolist():
            if info.filename in sig_names or is_orig_sig_meta_entry(info.filename):
                continue
            payload = z_built.read(info.filename)
            zi = zipfile.ZipInfo(info.filename, safe_datetime(info.date_time))
            zi.external_attr = info.external_attr
            zi.create_system = info.create_system
            if info.compress_type == zipfile.ZIP_STORED:
                align = 4096 if info.filename.endswith(".so") else 4
                fname_len = len(info.filename.encode("utf-8"))
                zi.extra = make_align_extra(z_out.fp.tell(), fname_len, align)
                z_out.writestr(zi, payload, compress_type=zipfile.ZIP_STORED)
            else:
                z_out.writestr(zi, payload, compress_type=zipfile.ZIP_DEFLATED)

    buf = tmp_apk.read_bytes()
    eocd = find_eocd(buf)
    cd_off = struct.unpack_from("<I", buf, eocd + 16)[0]
    new_cd_off = cd_off + len(sig_block)
    if new_cd_off >= 0xFFFFFFFF:
        raise ValueError("Central Directory offset overflows 32-bit ZIP EOCD")

    patched_eocd = bytearray(buf[eocd:])
    struct.pack_into("<I", patched_eocd, 16, new_cd_off)

    out_apk.write_bytes(buf[:cd_off] + sig_block + buf[cd_off:eocd] + bytes(patched_eocd))
    tmp_apk.unlink()

    print(
        f"[OK] Repacked: {out_apk} | size={out_apk.stat().st_size} bytes | "
        f"sig_entries={len(orig_sig_entries)} | sig_block={len(sig_block)} bytes"
    )


mode = sys.argv[2]
if mode == "extract":
    cmd_extract(Path(sys.argv[3]), Path(sys.argv[4]))
elif mode == "repack":
    cmd_repack(Path(sys.argv[3]), Path(sys.argv[4]), Path(sys.argv[5]))
else:
    raise ValueError(f"Unknown mode: {mode}")
