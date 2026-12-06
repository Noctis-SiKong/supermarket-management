@echo off
setlocal EnableExtensions DisableDelayedExpansion
pushd "%~dp0" || exit /b 1

:project
if exist "mvnw.cmd" if exist "pom.xml" goto launch
set "OIL_PREVIOUS_DIR=%CD%"
cd ..
if /i "%CD%"=="%OIL_PREVIOUS_DIR%" goto unavailable
goto project

:launch
set "OIL_JAR=%CD%\target\oil-ui-demo\oil-preview.jar"
if not exist "%OIL_JAR%" goto unavailable
set "OIL_JAVA=java.exe"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "OIL_JAVA=%JAVA_HOME%\bin\java.exe"
"%OIL_JAVA%" -Dfile.encoding=UTF-8 -jar "%OIL_JAR%" --db "%CD%\target\oil-ui-demo\play-store"
set "OIL_RESULT=%ERRORLEVEL%"
popd
exit /b %OIL_RESULT%

:unavailable
echo The prebuilt checkout demo is unavailable. Follow the rebuild steps in:
echo "%~dp0README.md"
pause
popd
exit /b 1

