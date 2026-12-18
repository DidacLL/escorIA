@echo off
setlocal
set "CLASSES=%USERPROFILE%\escoria\classes"

if not exist "%CLASSES%" mkdir "%CLASSES%"

"%~dp0runtime\bin\java.exe" ^
    -cp "%~dp0lib\*;%CLASSES%" ^
    escoria.core.Core
