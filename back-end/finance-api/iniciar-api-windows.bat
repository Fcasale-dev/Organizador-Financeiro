@echo off
rem Dois cliques para subir a API no Windows (le o .env e roda o mvnw.cmd). Ver iniciar-api-windows.ps1.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0iniciar-api-windows.ps1"
pause
