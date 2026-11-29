@echo off
setlocal
title Bank Archaeologist - RuneLite development client
echo Starting RuneLite with Bank Archaeologist...
echo Bank Archaeologist is enabled by default. Re-enable it if you previously turned it off.
echo For Jagex accounts, use Jagex Accounts in the sidebar.
echo Keep this window open while playing.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0Start-Bank-Archaeologist.ps1" %*
if errorlevel 1 (
    echo.
    echo Bank Archaeologist could not start. The error is shown above.
    exit /b 1
)
