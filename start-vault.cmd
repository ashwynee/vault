@echo off
setlocal
cd /d "%~dp0"
if not exist "backend\target\vault-api-0.4.0-SNAPSHOT.jar" (echo Build first using build.cmd. & exit /b 1)
echo Starting Vault v0.4.0. Vault will be available at http://127.0.0.1:8765 after startup.
echo Open that address in your browser. Press Ctrl+C to stop the local service.
java -jar "backend\target\vault-api-0.4.0-SNAPSHOT.jar"
