@echo off
rem Compiles the mini DBMS: all sources from src into build\classes.
setlocal
cd /d "%~dp0"

call "%~dp0find-java.bat"
if errorlevel 1 goto failed

if exist build\classes rmdir /s /q build\classes
if not exist build\classes mkdir build\classes

rem Source list. In a javac argument file the backslash is an escape character,
rem so paths are escaped and quoted (the project path may contain spaces).
if exist build\sources.txt del build\sources.txt
setlocal enabledelayedexpansion
for /f "delims=" %%F in ('dir /s /b src\*.java') do (
    set "SOURCE=%%F"
    echo "!SOURCE:\=\\!" >> build\sources.txt
)
endlocal

echo Compiling with %JAVA_HOME%
"%JAVAC%" -encoding UTF-8 -source 8 -target 8 -Xlint:-options -d build\classes @build\sources.txt 2>build\javac.log
if errorlevel 1 (
    rem Recent JDKs may drop support for -source 8: retry without the version flags
    findstr /c:"source value 8" /c:"target value 8" /c:"Source option" build\javac.log >nul
    if errorlevel 1 (
        type build\javac.log
        goto failed
    )
    echo This compiler does not support -source 8, retrying without version flags...
    "%JAVAC%" -encoding UTF-8 -d build\classes @build\sources.txt
    if errorlevel 1 goto failed
)
if exist build\javac.log del build\javac.log

echo.
echo Build finished: build\classes
echo Run the shell with run.bat, self-tests with run-tests.bat, benchmarks with run-bench.bat
pause
exit /b 0

:failed
echo.
echo Build failed.
pause
exit /b 1
