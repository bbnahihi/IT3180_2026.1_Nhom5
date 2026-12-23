@echo off
setlocal
cd /d "%~dp0" || exit /b 1

for /d %%J in ("%~dp0.tools\jdk25\jdk-25*") do if exist "%%~fJ\bin\javac.exe" set "JAVA_HOME=%%~fJ"
if defined JAVA_HOME set "PATH=%JAVA_HOME%\bin;%PATH%"
javac -version 2>&1 | findstr /b /c:"javac 25" >nul || (
    echo BlueMoon requires JDK 25. Set JAVA_HOME to its installation folder.
    exit /b 1
)

docker info >nul 2>&1 || docker desktop start --timeout 120
if errorlevel 1 (
    echo Start Docker Desktop and run start.cmd again.
    exit /b 1
)
set "compose=docker compose -f compose.demo.yaml"
%compose% up -d --no-recreate --wait mysql || exit /b 1
rem Existing volumes skip docker-entrypoint-initdb.d. Only add missing demo logins.
call :sql src\main\resources\db\household.sql || exit /b 1
call :sql database\demo-accounts.sql || exit /b 1

set "BLUEMOON_PROFILE=demo"
set "BLUEMOON_DB_URL=jdbc:mysql://127.0.0.1:3308/bluemoon"
set "BLUEMOON_DB_USER="
set "BLUEMOON_DB_PASSWORD="
set "BLUEMOON_WITH_WEB=true"
set "BLUEMOON_DESKTOP_DEMO_OTP=true"
set "BLUEMOON_WEB_DEMO_OTP=true"
call "%~dp0mvnw.cmd" javafx:run
exit /b %errorlevel%

:sql
%compose% exec -T mysql sh -c "MYSQL_PWD=$MYSQL_PASSWORD mysql --default-character-set=utf8mb4 -u$MYSQL_USER $MYSQL_DATABASE" < "%~1"
exit /b %errorlevel%
