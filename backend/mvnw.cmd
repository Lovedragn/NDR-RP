@echo off
setlocal
set "BASE_DIR=%~dp0"
set "MVN_CMD="

where mvn >nul 2>nul
if %ERRORLEVEL%==0 (
  set "MVN_CMD=mvn"
)

if not defined MVN_CMD (
  for /d %%D in ("%USERPROFILE%\.m2\wrapper\dists\apache-maven-3.9.16-bin\*") do (
    if exist "%%D\apache-maven-3.9.16\bin\mvn.cmd" set "MVN_CMD=%%D\apache-maven-3.9.16\bin\mvn.cmd"
  )
)

if not defined MVN_CMD (
  echo Maven not found on PATH or in %USERPROFILE%\.m2\wrapper\dists. Install Maven 3.9+ or run wrapper bootstrap.
  exit /b 1
)

"%MVN_CMD%" %*
exit /b %ERRORLEVEL%
