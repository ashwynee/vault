@echo off
setlocal
cd /d "%~dp0"
where java >nul 2>&1 || (echo Install JDK 21 first. & exit /b 1)
where mvn >nul 2>&1 || (
  for /d %%D in ("%USERPROFILE%\tools\apache-maven-*") do if exist "%%~fD\bin\mvn.cmd" set "PATH=%%~fD\bin;%PATH%"
)
where mvn >nul 2>&1 || (echo Install Maven 3.9 or newer first or add its bin directory to PATH. & exit /b 1)
where npm >nul 2>&1 || (echo Install Node.js 22 or newer first. & exit /b 1)
pushd frontend
call npm ci --no-audit --no-fund
if errorlevel 1 (popd & exit /b 1)
call npm run build
if errorlevel 1 (popd & exit /b 1)
popd
pushd backend
call mvn -B clean package
if errorlevel 1 (popd & exit /b 1)
popd
echo Build complete. Run start-vault.cmd.
