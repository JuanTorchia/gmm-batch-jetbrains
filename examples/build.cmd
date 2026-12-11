@echo off
rem A clean script: no findings expected.
setlocal EnableExtensions EnableDelayedExpansion
pushd "%~dp0"

set "CONFIG=%~1"
if "%CONFIG%"=="" set "CONFIG=release"

set /a BUILT=0
for /f "delims=" %%p in ('dir /b /ad projects 2^>nul') do (
    call :build "%%p" || goto :failed
    set /a BUILT+=1
    echo Built %%p ^(!BUILT!^)
)

call tools\package.cmd "%CONFIG%"
if errorlevel 1 goto :failed

popd
endlocal
exit /b 0

:build
echo Building %~1 in %CONFIG% mode
call gradlew.bat -p "projects\%~1" build
exit /b %ERRORLEVEL%

:failed
echo Build failed. 1>&2
popd
exit /b 1
