@echo off
rem ZZCONSOLE launcher - double-click to play (zzcore-next console front-end)
rem Fat jar: zzcore-next is bundled inside, single file runs standalone.
rem Keep this file ASCII-only: cmd batch files choke on UTF-8 Chinese.
setlocal
cd /d "%~dp0"
set "JAVA_EXE=java"
if exist "C:\Users\Administrator\WorkBuddy\Claw\_port_tools\jdk-25.0.5.1+2\bin\java.exe" set "JAVA_EXE=C:\Users\Administrator\WorkBuddy\Claw\_port_tools\jdk-25.0.5.1+2\bin\java.exe"
"%JAVA_EXE%" -Dfile.encoding=UTF-8 -jar "%~dp0zzconsole.jar" %*
if errorlevel 1 pause
endlocal