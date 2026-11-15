@echo off
rem Locates an installed JDK (javac) and exports JAVAC / JAVA.
rem Called by compile.bat, run.bat, run-tests.bat and run-bench.bat.
rem Set JAVA_HOME before running to use another JDK.

if defined JAVA_HOME if exist "%JAVA_HOME%\bin\javac.exe" goto found

rem JDK available from PATH
where javac >nul 2>nul
if not errorlevel 1 (
    if defined JAVA_HOME (
        set "JAVAC=%JAVA_HOME%\bin\javac.exe"
        set "JAVA=%JAVA_HOME%\bin\java.exe"
    ) else (
        set "JAVAC=javac"
        set "JAVA=java"
    )
    exit /b 0
)

rem Usual JDK installation directories
for %%R in (
    "%ProgramFiles%\Java"
    "%ProgramFiles%\Eclipse Adoptium"
    "%ProgramFiles%\Microsoft"
    "%ProgramFiles%\Amazon Corretto"
    "%ProgramFiles%\Zulu"
    "%ProgramFiles%\BellSoft"
    "%USERPROFILE%\.jdks"
    "C:\Java"
    "D:\Java"
) do (
    for /d %%D in ("%%~R\*") do (
        if not defined JAVA_HOME if exist "%%~D\bin\javac.exe" set "JAVA_HOME=%%~D"
    )
)

rem JetBrains Runtime (CLion, PyCharm, IntelliJ IDEA) also ships a javac
if not defined JAVA_HOME (
    for %%P in (
        "%ProgramFiles%\JetBrains"
        "D:\Program Files\JetBrains"
        "%LOCALAPPDATA%\Programs\JetBrains"
        "%LOCALAPPDATA%\JetBrains\Toolbox\apps"
    ) do (
        for /d %%D in ("%%~P\*") do (
            if not defined JAVA_HOME if exist "%%~D\jbr\bin\javac.exe" set "JAVA_HOME=%%~D\jbr"
        )
    )
)

if not defined JAVA_HOME (
    echo JDK was not found. Install JDK 8 or newer and either add it to PATH
    echo or set JAVA_HOME, for example:
    echo     set JAVA_HOME=C:\Program Files\Java\jdk-21
    exit /b 1
)

if not exist "%JAVA_HOME%\bin\javac.exe" (
    echo Directory %JAVA_HOME% has no bin\javac.exe
    exit /b 1
)

"%JAVA_HOME%\bin\javac.exe" -version >nul 2>nul
if errorlevel 1 (
    echo Cannot run "%JAVA_HOME%\bin\javac.exe" -version
    exit /b 1
)

:found
set "JAVAC=%JAVA_HOME%\bin\javac.exe"
set "JAVA=%JAVA_HOME%\bin\java.exe"
exit /b 0
