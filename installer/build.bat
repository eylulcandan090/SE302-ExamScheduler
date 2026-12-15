@echo off
rem Builds the runnable JAR and the Windows setup file.
rem Requirements: JDK 21, Maven, Inno Setup 6 (iscc.exe on PATH).
rem Build on Windows, so Maven picks the Windows JavaFX libraries.
setlocal
set VERSION=1.0.0
cd /d "%~dp0.."
call mvn clean package || exit /b 1
cd installer
iscc /DAppVersion=%VERSION% ExamScheduler.iss || exit /b 1
echo.
echo Setup file: installer\output\ExamScheduler-Setup-%VERSION%.exe