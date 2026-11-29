@echo off
rem Write the complete firmware (MCUboot + app) over SWD. Needs ~20 s of steady contact: solder the wires.
cd /d "%~dp0"
set PY=py
where py >nul 2>nul || set PY=python
if not exist liftpod-v2-full.hex (echo Put liftpod-v2-full.hex from the pod-fw-latest release next to this file. & pause & exit /b 1)
%PY% -m pyocd flash -t nrf52840 -f 1000000 -e chip liftpod-v2-full.hex
%PY% -m pyocd reset -t nrf52840 -O auto_unlock=false
pause
