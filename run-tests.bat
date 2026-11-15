@echo off
rem Runs the self-test suite: constraints, indexes, crash recovery.
setlocal
cd /d "%~dp0"

call "%~dp0find-java.bat"
if errorlevel 1 exit /b 1

if not exist build\classes\minidb\selftest\SelfTests.class (
    echo build\classes not found - run compile.bat first
    pause
    exit /b 1
)

chcp 65001 >nul
"%JAVA%" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -cp build\classes minidb.selftest.SelfTests %*
set "RESULT=%errorlevel%"
if not "%RESULT%"=="0" echo Some checks failed.
pause
exit /b %RESULT%
