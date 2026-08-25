@echo off
echo Compiling ATM Machine System Java Backend...
if not exist bin mkdir bin
javac -cp "lib/*" -d bin src/main/java/com/atm/*.java
if %ERRORLEVEL% EQU 0 (
    echo Compilation successful! Run run.bat to start the server.
) else (
    echo Compilation failed. Please check error log.
)
pause
