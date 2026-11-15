@echo off
rem Starts the mini DBMS console shell.
rem Options: -d DIR (database directory, default is the current one),
rem          -s FILE.sql (run script), -x "SQL" (run query), -e (echo), -h (help)
setlocal
cd /d "%~dp0"

call "%~dp0find-java.bat"
if errorlevel 1 exit /b 1

if not exist build\classes\minidb\Main.class (
    echo build\classes not found - run compile.bat first
    pause
    exit /b 1
)

rem UTF-8 console so that Russian messages and data are displayed correctly
chcp 65001 >nul

"%JAVA%" -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -cp build\classes minidb.Main %*
exit /b %errorlevel%
