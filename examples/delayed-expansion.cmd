@echo off
setlocal
set COUNT=0
for %%f in (*.log) do (
    set /a COUNT+=1
    echo Found %COUNT% logs
)
echo Last: !COUNT!
