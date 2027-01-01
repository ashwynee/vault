@echo off
setlocal
cd /d "%~dp0"
if "%~1"=="" (
  echo Usage: package-windows.cmd C:\msys64\ucrt64
  echo Build prerequisites: JDK 21, Maven 3.9+, Node.js, Python, WiX 3 and MSYS2 UCRT64 OCR packages.
  exit /b 1
)
set "OCR_PREFIX=%~f1"
set "VERSION=0.6.0"
set "JAR=vault-api-%VERSION%-SNAPSHOT.jar"
set "OUT=%~dp0desktop\dist"
set "STAGE=%OUT%\input"
set "IMAGE=%OUT%\image"
set "INSTALLER=%OUT%\installer"
where jpackage >nul 2>&1 || (echo JDK 21 jpackage is required. & exit /b 1)
where python >nul 2>&1 || (echo Python is required on the build machine. & exit /b 1)
where candle >nul 2>&1 || (
  if defined WIX if exist "%WIX%bin\candle.exe" set "PATH=%WIX%bin;%PATH%"
)
where candle >nul 2>&1 || (
  for /d %%D in ("%ProgramFiles(x86)%\WiX Toolset v3*") do if exist "%%~fD\bin\candle.exe" set "PATH=%%~fD\bin;%PATH%"
)
where candle >nul 2>&1 || (echo WiX 3 candle.exe is required on PATH. & exit /b 1)
where light >nul 2>&1 || (echo WiX 3 light.exe is required on PATH. & exit /b 1)
call build.cmd
if errorlevel 1 exit /b 1
if exist "%OUT%" rmdir /s /q "%OUT%"
mkdir "%STAGE%"
mkdir "%IMAGE%"
mkdir "%INSTALLER%"
copy /y "backend\target\%JAR%" "%STAGE%\%JAR%" >nul || exit /b 1
copy /y LICENSE "%STAGE%\LICENSE" >nul || exit /b 1
copy /y desktop\THIRD-PARTY.md "%STAGE%\THIRD-PARTY.md" >nul || exit /b 1
python desktop\stage_ocr.py "%OCR_PREFIX%" "%STAGE%\ocr"
if errorlevel 1 exit /b 1
jpackage --type app-image --name Vault --app-version %VERSION% --vendor "Vault open-source project" --input "%STAGE%" --dest "%IMAGE%" --main-jar "%JAR%" --main-class org.springframework.boot.loader.launch.JarLauncher --java-options "-Dvault.desktop=true" --java-options "-Dvault.packaged=true" --add-modules ALL-MODULE-PATH --jlink-options "--strip-debug --no-man-pages --no-header-files"
if errorlevel 1 exit /b 1
set "VAULT_TEST_JAVA=%IMAGE%\Vault\runtime\bin\java.exe"
set "VAULT_TEST_JAR=%IMAGE%\Vault\app\%JAR%"
set "VAULT_TEST_PACKAGED=1"
rem Verify the private Java and OCR runtime, not the developer's PATH.
python tests\smoke.py
if errorlevel 1 exit /b 1
jpackage --type exe --name Vault --app-version %VERSION% --vendor "Vault open-source project" --app-image "%IMAGE%\Vault" --dest "%INSTALLER%" --win-per-user-install --win-menu --win-menu-group Vault --win-shortcut --win-dir-chooser --win-upgrade-uuid 59f51909-d5f2-4e12-93aa-fc712d469eb4 --license-file "%~dp0LICENSE"
if errorlevel 1 exit /b 1
move /y "%INSTALLER%\Vault-%VERSION%.exe" "%INSTALLER%\Vault-Setup-%VERSION%-x64.exe" >nul || exit /b 1
python -c "import hashlib,pathlib; p=pathlib.Path(r'%INSTALLER%\Vault-Setup-%VERSION%-x64.exe'); p.with_suffix('.exe.sha256').write_text(hashlib.file_digest(p.open('rb'),'sha256').hexdigest()+'  '+p.name+'\n',encoding='ascii')"
if errorlevel 1 exit /b 1
echo Installer created: %INSTALLER%\Vault-Setup-%VERSION%-x64.exe
