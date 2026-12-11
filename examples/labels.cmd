@echo off
setlocal
call :prepare
goto :deploy

:prepare
echo preparing
goto :eof

:prepare
echo second copy

:unused_step
echo nobody jumps here
