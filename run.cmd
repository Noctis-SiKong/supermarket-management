@echo off
setlocal EnableExtensions DisableDelayedExpansion
cd /d "%~dp0"

rem Resolve a JDK 17+ without requiring the user to set JAVA_HOME.
rem Order: JAVA_HOME, java on PATH, then common install locations.

set "JAVA_EXE="

call :probe_home "%JAVA_HOME%"

if not defined JAVA_EXE (
  for /f "delims=" %%W in ('where java.exe 2^>nul') do (
    if not defined JAVA_EXE call :probe_exe "%%W"
  )
)

if not defined JAVA_EXE (
  for /d %%D in ("%LOCALAPPDATA%\pdc-build-tools\jdk-*") do if not defined JAVA_EXE call :probe_home "%%~fD"
)
if not defined JAVA_EXE (
  for /d %%D in ("%TEMP%\p1-jdk*") do (
    for /d %%E in ("%%~fD\jdk*") do if not defined JAVA_EXE call :probe_home "%%~fE"
  )
)
if not defined JAVA_EXE (
  for /d %%D in ("%ProgramFiles%\Eclipse Adoptium\jdk-*") do if not defined JAVA_EXE call :probe_home "%%~fD"
)
if not defined JAVA_EXE (
  for /d %%D in ("%ProgramFiles%\Java\jdk-*") do if not defined JAVA_EXE call :probe_home "%%~fD"
)
if not defined JAVA_EXE (
  for /d %%D in ("%USERPROFILE%\.jdks\*") do if not defined JAVA_EXE call :probe_home "%%~fD"
)

if not defined JAVA_EXE (
  echo [ERROR] No JDK 17 or newer found.
  echo         Set JAVA_HOME to a full JDK, or add its bin directory to PATH.
  exit /b 1
)

echo [info] Using Java: %JAVA_HOME%

set "JAR=target\supermarket-management-2.0.0-jar-with-dependencies.jar"
rem Double-click opens the practice store. Explicit arguments select their own store.
set "DEFAULT_PROFILE="
if "%~1"=="" set "DEFAULT_PROFILE=--demo"
set "BUILD_JAR="
if not exist "%JAR%" set "BUILD_JAR=1"
if not defined BUILD_JAR call :check_profile_entry
if defined BUILD_JAR (
  echo [info] Building the executable jar...
  call ".\mvnw.cmd" -B --no-transfer-progress package -DskipTests
  if errorlevel 1 exit /b 1
)

"%JAVA_EXE%" -Dfile.encoding=UTF-8 -jar "%JAR%" %DEFAULT_PROFILE% %*
exit /b %ERRORLEVEL%

:check_profile_entry
"%JAVA_HOME%\bin\jar.exe" tf "%JAR%" | findstr /x /c:"nz/ac/aut/pdc/p2/StoreLaunch.class" >nul
if errorlevel 1 set "BUILD_JAR=1"
exit /b 0

:probe_home
if "%~1"=="" exit /b 0
if not exist "%~1\bin\java.exe" exit /b 0
call :probe_exe "%~1\bin\java.exe"
exit /b 0

:probe_exe
if "%~1"=="" exit /b 0
if not exist "%~1" exit /b 0
if not exist "%~dp1javac.exe" exit /b 0
set "VER="
set "MAJOR="
set "VF=%TEMP%\p2-java-version-%RANDOM%-%RANDOM%.txt"
"%~1" -version > "%VF%" 2>&1
for /f "tokens=3" %%v in ('findstr /i "version" "%VF%"') do if not defined VER set "VER=%%~v"
del "%VF%" >nul 2>nul
if not defined VER exit /b 0
for /f "tokens=1 delims=." %%m in ("%VER%") do set "MAJOR=%%m"
if not defined MAJOR exit /b 0
if %MAJOR% LSS 17 exit /b 0
set "JAVA_EXE=%~1"
for %%H in ("%~dp1..") do set "JAVA_HOME=%%~fH"
exit /b 0
