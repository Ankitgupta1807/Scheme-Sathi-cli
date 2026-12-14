@echo off
REM Starts the SchemeSathi CLI (builds it on first run).
REM   run.bat               interactive application
REM   run.bat --self-test   automated tests against the configured database
REM Database settings come from environment variables or a .env file (see README.md).
REM If the window is opened by double-click, it stays open on errors so the message can be read.
setlocal
cd /d "%~dp0"
if not exist target\schemesathi-cli.jar (
  call build.bat
  if errorlevel 1 (set RC=1 & goto :end)
)

REM The website's backend\.env points at the scratch MySQL on port 33999. Start it if it is down.
set "WEBSITE=%~dp0..\..\Scheme-Sathi"
if "%DB_PORT%"=="" if exist "%WEBSITE%\backend\.env" findstr /b /c:"DB_PORT=33999" "%WEBSITE%\backend\.env" >nul && (
  powershell -NoProfile -Command "try { $c = New-Object Net.Sockets.TcpClient; $c.Connect('127.0.0.1', 33999); $c.Close(); exit 0 } catch { exit 1 }" >nul 2>&1
  if errorlevel 1 if exist "%WEBSITE%\scripts\start-scratch-mysql.bat" (
    echo Database on port 33999 is not running - starting it...
    call "%WEBSITE%\scripts\start-scratch-mysql.bat"
  )
)

REM UTF-8 console so scheme text such as the rupee sign displays correctly
chcp 65001 >nul
java -Dfile.encoding=UTF-8 -Dsun.stdout.encoding=UTF-8 -Dsun.stderr.encoding=UTF-8 -jar target\schemesathi-cli.jar %*
set RC=%ERRORLEVEL%

:end
if not "%RC%"=="0" (
  echo.
  echo SchemeSathi CLI stopped with an error ^(code %RC%^). Read the message above.
  pause
)
endlocal & exit /b %RC%
