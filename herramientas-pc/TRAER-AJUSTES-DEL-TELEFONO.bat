@echo off
rem Copia a esta PC los ajustes de MH4U-Project Zax del telefono (botones, HUD, menus, Menu radial, anadidos) para que
rem Claude los deje como base de fabrica del APK. Los graficos no: cada telefono conserva los suyos.
rem Solo lee del telefono por depuracion USB: no instala, no borra ni cambia nada. Van a build\traer-ajustes.
setlocal
cd /d "%~dp0"
chcp 65001 >nul
set "PYTHONIOENCODING=utf-8"
set "PY=%USERPROFILE%\.local\bin\python3.14.exe"
if not exist "%PY%" set "PY="
if not defined PY for %%P in (py.exe python.exe python3.exe) do if not defined PY (where %%P >nul 2>nul && set "PY=%%P")
if not defined PY (
  echo.
  echo  No se encontro Python en esta PC. Dile a Claude: "no hay python".
  echo.
  pause
  exit /b 1
)
echo.
echo  Conecta el telefono por USB con la depuracion USB activada.
echo  Si el telefono pregunta "Permitir depuracion por USB", acepta.
echo.
"%PY%" -B "tools\traer_ajustes_del_telefono.py"
echo.
pause
