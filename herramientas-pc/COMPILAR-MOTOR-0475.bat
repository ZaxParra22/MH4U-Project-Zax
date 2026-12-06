@echo off
rem Compila el motor (libmain.so, Motor Zax) de MH4U-project Zax desde Project-ZAX-port\motor, con los dos lanzadores de
rem la recompilacion en el telefono (libzaxpy.so, libzaxzig.so) y las cuatro librerias de ganchos de libadrenotools
rem (los drivers de GPU propios), sin los programas de prueba. La primera vez prepara build\motor-zax-arm64 con la
rem misma configuracion que build\vscode-motor-arm64 (que queda como estaba). No toca el telefono ni los archivos del juego.
rem Deja en build\motor: libmain.so, libzaxpy.so, libzaxzig.so, libhook_impl.so, libmain_hook.so,
rem libfile_redirect_hook.so, libgsl_alloc_hook.so, librerias.txt (sus SHA-256), motor.log, resultado.txt y libmain.sha256. Al terminar dice que version es y si
rem el motor cambio desde la ultima vez (si no cambio, no hacia falta compilar).
setlocal EnableDelayedExpansion
cd /d "%~dp0"
rem (las herramientas de Windows por su ruta: otro "find" o "findstr" en el PATH, como el de Git, no sirve)
set "SYS=%SystemRoot%\System32"
set "CMAKE=C:\Program Files\Microsoft Visual Studio\18\Community\Common7\IDE\CommonExtensions\Microsoft\CMake\CMake\bin\cmake.exe"
set "OUT=build\motor"
rem El NDK: el r29 (29.0.14206865) si esta en uno de sus sitios; si no, el r27c de siempre. Con MOTOR_NDK=r27c se usa el
rem r27c aunque el r29 este (set MOTOR_NDK=r27c en una consola, y luego este archivo desde ella). Cada NDK compila en su
rem carpeta (build\motor-zax-arm64 el r27c, build\motor-zax-arm64-r29 el r29): CMake guarda el compilador con que la preparo.
set "NDK=C:\Program Files (x86)\Android\AndroidNDK\android-ndk-r27c"
set "NDKNOMBRE=r27c"
if /i not "%MOTOR_NDK%"=="r27c" (
  for %%N in ("%LOCALAPPDATA%\Android\Sdk\ndk\29.0.14206865" "C:\Program Files (x86)\Android\android-sdk\ndk\29.0.14206865" "C:\Program Files (x86)\Android\AndroidNDK\android-ndk-r29") do (
    if exist "%%~N\build\cmake\android.toolchain.cmake" (
      set "NDK=%%~N"
      set "NDKNOMBRE=r29"
    )
  )
)
set "STRIP=%NDK%\toolchains\llvm\prebuilt\windows-x86_64\bin\llvm-strip.exe"
set "NINJA=C:\Program Files\Microsoft Visual Studio\18\Community\Common7\IDE\CommonExtensions\Microsoft\CMake\Ninja\ninja.exe"
rem SDL3 3.4.18 (la misma version que el libSDL3.so del APK) dentro del proyecto, en build\sdl3-3.4.18: antes estaba en otra
rem carpeta de Temp (zax-integracion-gs) y Windows borro parte de ella, y la compilacion fallaba al reconfigurar.
set "SDL3=%~dp0build\sdl3-3.4.18\lib\cmake\SDL3"
set "SDL3=!SDL3:\=/!"
rem (5-12-2026) Windows borro el .jar de SDL3 (limpieza de Temp): el motor no lo usa; se comprueba lo que si usa.
if not exist "%~dp0build\sdl3-3.4.18\lib\libSDL3.so" set "FALTASDL=1"
if not exist "%~dp0build\sdl3-3.4.18\lib\cmake\SDL3\SDL3Config.cmake" set "FALTASDL=1"
if not exist "%~dp0build\sdl3-3.4.18\include\SDL3\SDL.h" set "FALTASDL=1"
if defined FALTASDL (
  echo.
  echo  Falta SDL3 en build\sdl3-3.4.18. Dile a Claude: "falta SDL3".
  echo FALLO: falta SDL3 en build\sdl3-3.4.18> "%OUT%\resultado.txt"
  pause
  exit /b 1
)
set "BUILD=build\motor-zax-arm64"
if "%NDKNOMBRE%"=="r29" set "BUILD=build\motor-zax-arm64-r29"
set "RAIZ=%~dp0"
set "RAIZ=%RAIZ:\=/%"
set "NDKF=%NDK:\=/%"
set "NINJAF=%NINJA:\=/%"
if not exist "%OUT%" mkdir "%OUT%"
del "%OUT%\resultado.txt" 2>nul
set "VERSION=sin version"
for /f "tokens=2 delims=:," %%V in ('%SYS%\findstr.exe /c:"version_name" app\brand.json') do for %%W in (%%V) do set "VERSION=%%~W"
set "ANTES="
if exist "%OUT%\libmain.sha256" set /p ANTES=<"%OUT%\libmain.sha256"
set "INICIO=%TIME:~0,8%"
echo.
echo  MH4U-project Zax %VERSION%: compilando el motor con el NDK %NDKNOMBRE%.
echo  Empezo a las %INICIO%. Tarda unos minutos; no cierres esta ventana.
echo.
if not exist "%CMAKE%" (
  echo FALLO: no se encuentra CMake en "%CMAKE%" > "%OUT%\resultado.txt"
  goto fallo
)
if not exist "%BUILD%\build.ninja" (
  echo  Primera vez con el motor nuevo: preparando %BUILD%.
  "%CMAKE%" -G Ninja -S "Project-ZAX-port\motor\app_native" -B "%BUILD%" "-DCMAKE_MAKE_PROGRAM=%NINJAF%" "-DCMAKE_TOOLCHAIN_FILE=%NDKF%/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-28 -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=RelWithDebInfo "-DCMAKE_CXX_FLAGS=--driver-mode=g++" "-DMH4N_DIR=%RAIZ%Project-ZAX-port/motor/mh4n" "-DSDL3_DIR=%SDL3%" -DMH4N_APP=ON -DMH4N_TESTS=OFF -DMH4N_RHI_CHECKS=ON -DMH4N_WERROR=OFF -DMH4N_ASAN=OFF -DMH4N_DEBUG_GUARD=OFF "-DMH4N_TOOL_CLANG=%NDKF%/toolchains/llvm/prebuilt/windows-x86_64/bin/clang.exe" "-DMH4N_TOOL_LLD=%NDKF%/toolchains/llvm/prebuilt/windows-x86_64/bin/ld.lld.exe" "-DMH4N_TOOL_OBJCOPY=%NDKF%/toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-objcopy.exe" "-DMH4N_TOOL_READELF=%NDKF%/toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-readelf.exe" > "%OUT%\configuracion.log" 2>&1
  if errorlevel 1 (
    echo FALLO: no se pudo preparar %BUILD%. Detalle en configuracion.log > "%OUT%\resultado.txt"
    goto fallo
  )
)
"%CMAKE%" --build "%BUILD%" --target main zaxpy zaxzig hook_impl main_hook file_redirect_hook gsl_alloc_hook --parallel 6 > "%OUT%\motor.log" 2>&1
if errorlevel 1 (
  echo FALLO: el motor no compilo. Detalle en motor.log > "%OUT%\resultado.txt"
  goto fallo
)
"%STRIP%" --strip-debug -o "%OUT%\libmain.so" "%BUILD%\libmain.so" >> "%OUT%\motor.log" 2>&1
if errorlevel 1 (
  echo FALLO: no se pudo preparar libmain.so. Detalle en motor.log > "%OUT%\resultado.txt"
  goto fallo
)
rem los lanzadores de la recompilacion (zax_lanzador.c) y los ganchos de libadrenotools, sin lo que no hace falta para correr
for %%L in (zaxpy zaxzig) do (
  "%STRIP%" --strip-unneeded -o "%OUT%\lib%%L.so" "%BUILD%\lib%%L.so" >> "%OUT%\motor.log" 2>&1
  if errorlevel 1 (
    echo FALLO: no se pudo preparar lib%%L.so. Detalle en motor.log > "%OUT%\resultado.txt"
    goto fallo
  )
)
for %%L in (hook_impl main_hook file_redirect_hook gsl_alloc_hook) do (
  "%STRIP%" --strip-unneeded -o "%OUT%\lib%%L.so" "%BUILD%\adrenotools\src\hook\lib%%L.so" >> "%OUT%\motor.log" 2>&1
  if errorlevel 1 (
    echo FALLO: no se pudo preparar lib%%L.so. Detalle en motor.log > "%OUT%\resultado.txt"
    goto fallo
  )
)
> "%OUT%\librerias.txt" (
  for %%L in (libmain libzaxpy libzaxzig libhook_impl libmain_hook libfile_redirect_hook libgsl_alloc_hook) do (
    set "H="
    for /f "skip=1 delims=" %%H in ('%SYS%\certutil.exe -hashfile "%OUT%\%%L.so" SHA256') do if not defined H set "H=%%H"
    echo %%L.so !H: =!
  )
)
set "NUEVO="
for /f "skip=1 delims=" %%H in ('%SYS%\certutil.exe -hashfile "%OUT%\libmain.so" SHA256') do if not defined NUEVO set "NUEVO=%%H"
set "NUEVO=!NUEVO: =!"
set "AVISOS=0"
for /f "delims=" %%N in ('%SYS%\findstr.exe /i /c:"warning:" "%OUT%\motor.log"') do set /a AVISOS+=1
> "%OUT%\libmain.sha256" echo !NUEVO!
if /i "!NUEVO!"=="!ANTES!" (set "CAMBIO=no") else (set "CAMBIO=si")
(
  echo OK
  echo version %VERSION%
  echo ndk %NDKNOMBRE%
  echo sha256 !NUEVO!
  echo cambio !CAMBIO!
  echo avisos !AVISOS!
  echo de %INICIO% a %TIME:~0,8%
) > "%OUT%\resultado.txt"
echo.
echo  LISTO: motor de %VERSION% con el NDK %NDKNOMBRE%, de %INICIO% a %TIME:~0,8% (avisos del compilador: !AVISOS!).
if "!CAMBIO!"=="si" (
  echo  El motor CAMBIO desde la ultima vez. Dile a Claude: "ya compilo". El arma el APK con este motor.
) else (
  echo  El motor es IGUAL al de la ultima vez: no habia cambios nuevos. No hace falta un APK nuevo.
)
echo  Motor: %OUT%\libmain.so
echo.
pause
exit /b 0
:fallo
echo.
echo  NO SE PUDO COMPILAR (%VERSION%). Dile a Claude: "fallo la compilacion". El lee el detalle en %OUT%.
echo.
pause
exit /b 1
