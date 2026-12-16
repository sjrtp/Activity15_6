@echo off
setlocal
cd /d "%~dp0"
call "%~dp0mvnw.cmd" clean compile exec:java
if errorlevel 1 (
    echo.
    echo The application exited with an error. See the message above.
    pause
)
