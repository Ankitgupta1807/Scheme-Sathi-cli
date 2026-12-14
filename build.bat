@echo off
REM Builds target\schemesathi-cli.jar (Java 17 + Maven wrapper; the MySQL Connector/J jar is bundled).
cd /d "%~dp0"
call mvnw.cmd -q -DskipTests package
if errorlevel 1 (echo BUILD FAILED & exit /b 1)
echo Built target\schemesathi-cli.jar
