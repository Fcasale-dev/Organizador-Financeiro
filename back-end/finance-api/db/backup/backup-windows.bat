@echo off
rem Backup do banco do Organizador no Windows (PC de casa).
rem Gera um arquivo .sql com tudo (estrutura + dados) que pode ser restaurado aqui ou no Linux.
rem
rem Uso: dois cliques neste arquivo         -> salva em Documentos\backups-organizador
rem      backup-windows.bat E:\              -> salva direto no pen drive (troque E: pela letra dele)
rem Pede a senha do usuario do MySQL (a mesma que voce usa no Workbench).
rem Guarda so os 30 backups mais recentes da pasta (os mais antigos sao apagados).
rem Restaurar: Workbench > Server > Data Import > Import from Self-Contained File.
setlocal

set "DESTINO=%~1"
if "%DESTINO%"=="" set "DESTINO=%USERPROFILE%\Documents\backups-organizador"
if not exist "%DESTINO%" mkdir "%DESTINO%"

rem Acha o mysqldump.exe que vem junto com o MySQL Server (ou no PATH).
set "MYSQLDUMP="
for /d %%d in ("%ProgramFiles%\MySQL\MySQL Server *") do if exist "%%d\bin\mysqldump.exe" set "MYSQLDUMP=%%d\bin\mysqldump.exe"
if not defined MYSQLDUMP for /f "delims=" %%p in ('where mysqldump 2^>nul') do set "MYSQLDUMP=%%p"
if not defined MYSQLDUMP (
    echo Nao achei o mysqldump.exe. Ele vem com o MySQL Server, em
    echo "C:\Program Files\MySQL\MySQL Server 8.x\bin". Confira se o MySQL Server esta instalado.
    pause
    exit /b 1
)

for /f %%i in ('powershell -NoProfile -Command "Get-Date -Format yyyy-MM-dd_HHmm"') do set "DATA=%%i"
set "ARQUIVO=%DESTINO%\organizador-%DATA%.sql"

set "USUARIO=root"
set /p "USUARIO=Usuario do MySQL (Enter = root): "

rem --databases inclui o "CREATE DATABASE/USE dashboard", entao a restauracao recria o banco.
"%MYSQLDUMP%" -u %USUARIO% -p --single-transaction --routines --default-character-set=utf8mb4 --databases dashboard --result-file="%ARQUIVO%"
if errorlevel 1 (
    echo.
    echo O backup FALHOU (senha errada ou MySQL desligado?). Nada foi salvo.
    if exist "%ARQUIVO%" del "%ARQUIVO%"
    pause
    exit /b 1
)

rem Mantem os 30 mais recentes.
powershell -NoProfile -Command "Get-ChildItem '%DESTINO%\organizador-*.sql' | Sort-Object LastWriteTime -Descending | Select-Object -Skip 30 | Remove-Item"

echo.
echo Backup salvo em: %ARQUIVO%
pause
