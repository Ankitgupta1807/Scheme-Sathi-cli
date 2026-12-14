@echo off
REM Alternative build WITHOUT Maven - shows the JDBC driver jar on the classpath explicitly.
REM Needs JDK 17 and the Connector/J jar. By default it uses the copy Maven already downloaded
REM for the website backend; set CONNECTOR_JAR to use another location.
setlocal
cd /d "%~dp0"
if "%CONNECTOR_JAR%"=="" set CONNECTOR_JAR=%USERPROFILE%\.m2\repository\com\mysql\mysql-connector-j\9.7.0\mysql-connector-j-9.7.0.jar
if not exist "%CONNECTOR_JAR%" (
  echo MySQL Connector/J jar not found: %CONNECTOR_JAR%
  echo Download it from https://dev.mysql.com/downloads/connector/j/ and set CONNECTOR_JAR.
  exit /b 1
)
if exist out rmdir /s /q out
mkdir out
dir /s /b src\main\java\*.java > out\sources.txt
javac --release 17 -encoding UTF-8 -d out\classes -cp "%CONNECTOR_JAR%" @out\sources.txt
if errorlevel 1 (echo COMPILE FAILED & exit /b 1)
echo Compiled. Start with:
echo   java -cp "out\classes;%CONNECTOR_JAR%" com.schemesathi.cli.Main
endlocal
