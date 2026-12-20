@echo off
where mvn >nul 2>nul
if errorlevel 1 (
  echo Maven was not found. Install JDK 21 and Apache Maven, then run this again.
  pause
  exit /b 1
)
mvn -B clean package
echo.
echo Done. Your plugin is target\MythicMaces-1.0.0.jar
pause
