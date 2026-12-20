@echo off
cd /d "%~dp0"
type NOTICE.txt
start "" /wait "%~dp0atw-launch.exe" --vulkan %*
if errorlevel 1 pause
