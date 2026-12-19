@echo off
rem Builds the runnable JAR, the application folder (with its own Java 21 runtime) and the setup file.
rem Requirements: JDK 21 (with jpackage), Maven, Inno Setup 6 (iscc.exe on PATH).
rem Build on Windows, so Maven picks the Windows JavaFX libraries.
setlocal
set VERSION=1.0.0
cd /d "%~dp0.."

call mvn clean package || exit /b 1

if exist target\jpackage-input rmdir /s /q target\jpackage-input
if exist target\dist rmdir /s /q target\dist
mkdir target\jpackage-input
copy target\exam-scheduler.jar target\jpackage-input\ >nul

jpackage --type app-image --name ExamScheduler --app-version %VERSION% ^
  --vendor "SE302 Section 2 Team 3" ^
  --input target\jpackage-input --main-jar exam-scheduler.jar ^
  --main-class edu.ieu.examscheduler.Launcher ^
    --icon installer\app.ico ^
  --dest target\dist || exit /b 1

cd installer
iscc /DAppVersion=%VERSION% ExamScheduler.iss || exit /b 1
echo.
echo Setup file: installer\output\ExamScheduler-Setup-%VERSION%.exe
