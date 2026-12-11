@echo off
setlocal
set TARGET = dist
for %i in (*.txt) do echo %i
if %MODE%==release (
    echo release build
    :: last line of the block
)
wmic os get caption
