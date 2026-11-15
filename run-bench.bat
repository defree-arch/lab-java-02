@echo off
rem Runs the performance benchmark.
rem Usage: run-bench.bat [rows] [queries-per-series] [data-directory]
rem Defaults: 100000 rows, 100 queries, build\bench
setlocal
cd /d "%~dp0"

call "%~dp0find-java.bat"
if errorlevel 1 exit /b 1

if not exist build\classes\minidb\bench\PerformanceBenchmark.class (
    echo build\classes not found - run compile.bat first
    pause
    exit /b 1
)

chcp 65001 >nul
"%JAVA%" -Xmx1500m -Dfile.encoding=UTF-8 -Dstdout.encoding=UTF-8 -Dstderr.encoding=UTF-8 -cp build\classes minidb.bench.PerformanceBenchmark %*
set "RESULT=%errorlevel%"
pause
exit /b %RESULT%
