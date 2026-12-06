@echo off
rem El puente con el telefono: mientras esta ventana siga abierta, Claude puede manejar MH4U-Project Zax en el
rem telefono conectado por depuracion USB (abrir la app, capturas, toques dentro de la app, traer el registro,
rem instalar los APK del proyecto y compilar el motor). Fuera de la app no toca nada. Se termina cerrando la ventana.
rem Lo que cumple, orden por orden: tools\puente_telefono.py. Todo queda en build\puente\registro.txt.
setlocal
cd /d "%~dp0"
chcp 65001 >nul
set "PYTHONIOENCODING=utf-8"
set "PY=%USERPROFILE%\.local\bin\python3.14.exe"
if not exist "%PY%" set "PY="
if not defined PY for %%P in (py.exe python.exe python3.exe) do if not defined PY (where %%P >nul 2>nul && set "PY=%%P")
if not defined PY ( echo No se encontro Python en esta PC. Dile a Claude: "no hay python". & pause & exit /b 1 )
"%PY%" -B "tools\puente_telefono.py"
echo.
pause
