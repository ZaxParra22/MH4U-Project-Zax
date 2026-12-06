@echo off
rem Compila el motor propio (libmain.so, Motor Zax 0.2.0 de la beta 0.1.0) de MH4U-project Zax desde Project-ZAX-port\motor050:
rem MH4UltimateDC de CompaLarios18 tal cual, con lo nuestro (zax_motor y app_native) y sin nada de khorne-hub. La 0.4.75 se
rem compila con COMPILAR-MOTOR-0475.bat. Tambien compila SDL3 3.4.20 (la primera vez, desde la version oficial que esta en
rem upstream\SDL3-3.4.20.tar.gz), los dos lanzadores de la recompilacion en el telefono (libzaxpy.so, libzaxzig.so) y las
rem cuatro librerias de ganchos de libadrenotools (los drivers de GPU propios), sin los programas de prueba. No toca el
rem telefono ni los archivos del juego. Deja en build\motor050: libmain.so, libSDL3.so, libzaxpy.so, libzaxzig.so,
rem libhook_impl.so, libmain_hook.so, libfile_redirect_hook.so, libgsl_alloc_hook.so, librerias.txt (sus SHA-256),
rem sdl3.log, configuracion.log, motor.log, resultado.txt y libmain.sha256. Al terminar dice que version es y si el motor
rem cambio desde la ultima vez (si no cambio, no hacia falta compilar).
rem (APK 102, Zax: "corrige la vaina de compilar motor, siempre se hace lo mismo, no hay cambios") Antes de compilar dice que
rem trae esta compilacion (Project-ZAX-port\motor050\CAMBIOS-MOTOR.txt, que Claude escribe con cada cambio) y al final no
rem lo compara con la compilacion anterior sino con el motor del ultimo APK que armo Claude (build\motor050\apk-entregado.txt):
rem dice si este motor ya esta en ese APK o si es nuevo y hace falta armarlo.
setlocal EnableDelayedExpansion
cd /d "%~dp0"
chcp 65001 >nul
rem (las herramientas de Windows por su ruta: otro "find" o "findstr" en el PATH, como el de Git, no sirve)
set "SYS=%SystemRoot%\System32"
set "CMAKE=C:\Program Files\Microsoft Visual Studio\18\Community\Common7\IDE\CommonExtensions\Microsoft\CMake\CMake\bin\cmake.exe"
set "OUT=build\motor050"
rem El NDK: el r29 (29.0.14206865) si esta en uno de sus sitios; si no, el r27c de siempre. Con MOTOR_NDK=r27c se usa el
rem r27c aunque el r29 este (set MOTOR_NDK=r27c en una consola, y luego este archivo desde ella). Cada NDK compila en su
rem carpeta (build\motor050-arm64 el r27c, build\motor050-arm64-r29 el r29): CMake guarda el compilador con que la preparo.
rem El r29 es el NDK estable mas nuevo (el r30 sigue en beta): se baja de developer.android.com/ndk/downloads o con el
rem SDK Manager de Android Studio (NDK Side by side 29.0.14206865), y este archivo lo usa solo.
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
rem SDL3 3.4.20, la misma version que el Java de SDL del APK (org/libsdl/app): este archivo la compila con el NDK la primera
rem vez desde la version oficial de libsdl.org (upstream\SDL3-3.4.20.tar.gz, licencia zlib) y la deja en build\sdl3-3.4.20.
rem Su libSDL3.so es el del APK. La 3.4.18 de antes (build\sdl3-3.4.18) ya no se usa. Con paginas de 16 KB, como el motor:
rem un telefono de Android 15 o mas con paginas de 16 KB no carga una biblioteca alineada a 4 KB (por eso la carpeta -16k;
rem build\sdl3-3.4.20, la primera, quedo alineada a 4 KB y ya no se usa).
set "SDLVER=3.4.20"
set "SDLDIR=%~dp0build\sdl3-%SDLVER%-16k"
set "SDL3=%SDLDIR%\lib\cmake\SDL3"
set "SDL3=!SDL3:\=/!"
set "BUILD=build\motor050-arm64"
if "%NDKNOMBRE%"=="r29" set "BUILD=build\motor050-arm64-r29"
set "RAIZ=%~dp0"
set "RAIZ=%RAIZ:\=/%"
set "NDKF=%NDK:\=/%"
set "NINJAF=%NINJA:\=/%"
if not exist "%OUT%" mkdir "%OUT%"
del "%OUT%\resultado.txt" 2>nul
set "VERSION=sin version"
for /f "tokens=3" %%V in ('%SYS%\findstr.exe /c:"define ZAX_APP_VERSION" Project-ZAX-port\motor050\app_native\zax_version.h') do set "VERSION=%%~V"
set "ANTES="
if exist "%OUT%\libmain.sha256" set /p ANTES=<"%OUT%\libmain.sha256"
set "INICIO=%TIME:~0,8%"
set "ENTREGADO="
set "APKENTREGADO=ninguno todavia"
if exist "%OUT%\apk-entregado.txt" for /f "usebackq tokens=1,2" %%A in ("%OUT%\apk-entregado.txt") do (
  set "ENTREGADO=%%A"
  set "APKENTREGADO=%%B"
)
echo.
echo  MH4U-project Zax %VERSION%: compilando el motor con el NDK %NDKNOMBRE%.
echo  Empezo a las %INICIO%. Tarda unos minutos; no cierres esta ventana.
echo.
if exist "Project-ZAX-port\motor050\CAMBIOS-MOTOR.txt" (
  echo  Lo que trae esta compilacion:
  for /f "usebackq delims=" %%L in ("Project-ZAX-port\motor050\CAMBIOS-MOTOR.txt") do echo    %%L
  echo.
)
if not exist "%CMAKE%" (
  echo FALLO: no se encuentra CMake en "%CMAKE%" > "%OUT%\resultado.txt"
  goto fallo
)
rem --driver-mode=g++ en SDL3 y en el motor: CMake le da a Ninja el nombre corto de clang++.exe, CLANG_~1.EXE, y clang
rem decide por su nombre si es C o C++. Sin eso enlaza libSDL3.so como C y deja fuera libc++, que el HIDAPI de SDL usa.
if not exist "%SDLDIR%\lib\libSDL3.so" (
  echo  Primera vez con SDL3 %SDLVER%: compilandola con el NDK %NDKNOMBRE%, un par de minutos.
  if not exist "upstream\SDL3-%SDLVER%.tar.gz" (
    echo FALLO: falta upstream\SDL3-%SDLVER%.tar.gz> "%OUT%\resultado.txt"
    goto fallo
  )
  if not exist "build\SDL3-%SDLVER%\CMakeLists.txt" "%SYS%\tar.exe" -xzf "upstream\SDL3-%SDLVER%.tar.gz" -C build > "%OUT%\sdl3.log" 2>&1
  "%CMAKE%" -G Ninja -S "build\SDL3-%SDLVER%" -B "build\sdl3-build-%SDLVER%-16k" "-DCMAKE_MAKE_PROGRAM=%NINJAF%" "-DCMAKE_CXX_FLAGS=--driver-mode=g++" -DANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON "-DCMAKE_SHARED_LINKER_FLAGS=-Wl,-z,max-page-size=16384" "-DCMAKE_TOOLCHAIN_FILE=%NDKF%/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-28 -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=Release -DSDL_SHARED=ON -DSDL_STATIC=OFF -DSDL_TEST_LIBRARY=OFF -DSDL_TESTS=OFF -DSDL_EXAMPLES=OFF -DSDL_ANDROID_JAR=OFF >> "%OUT%\sdl3.log" 2>&1
  if errorlevel 1 (
    echo FALLO: no se pudo preparar SDL3 %SDLVER%. Detalle en sdl3.log> "%OUT%\resultado.txt"
    goto fallo
  )
  "%CMAKE%" --build "build\sdl3-build-%SDLVER%-16k" --parallel 6 >> "%OUT%\sdl3.log" 2>&1
  if errorlevel 1 (
    echo FALLO: SDL3 %SDLVER% no compilo. Detalle en sdl3.log> "%OUT%\resultado.txt"
    goto fallo
  )
  "%CMAKE%" --install "build\sdl3-build-%SDLVER%-16k" --prefix "%SDLDIR%" >> "%OUT%\sdl3.log" 2>&1
  if errorlevel 1 (
    echo FALLO: no se pudo instalar SDL3 %SDLVER%. Detalle en sdl3.log> "%OUT%\resultado.txt"
    goto fallo
  )
)
rem (se prepara cada vez: asi la carpeta sigue al dia si cambia SDL3 o una opcion; cuando nada cambio son unos segundos)
if not exist "%BUILD%\build.ninja" echo  Primera vez con el motor nuevo: preparando %BUILD%.
(
  "%CMAKE%" -G Ninja -S "Project-ZAX-port\motor050\app_native" -B "%BUILD%" "-DCMAKE_MAKE_PROGRAM=%NINJAF%" "-DCMAKE_TOOLCHAIN_FILE=%NDKF%/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a -DANDROID_PLATFORM=android-28 -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=RelWithDebInfo "-DCMAKE_CXX_FLAGS=--driver-mode=g++" "-DMH4N_DIR=%RAIZ%Project-ZAX-port/motor050/mh4n" "-DSDL3_DIR=%SDL3%" -DMH4N_APP=ON -DMH4N_TESTS=OFF -DMH4N_RHI_CHECKS=ON -DMH4N_WERROR=OFF -DMH4N_ASAN=OFF -DMH4N_DEBUG_GUARD=OFF "-DMH4N_TOOL_CLANG=%NDKF%/toolchains/llvm/prebuilt/windows-x86_64/bin/clang.exe" "-DMH4N_TOOL_LLD=%NDKF%/toolchains/llvm/prebuilt/windows-x86_64/bin/ld.lld.exe" "-DMH4N_TOOL_OBJCOPY=%NDKF%/toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-objcopy.exe" "-DMH4N_TOOL_READELF=%NDKF%/toolchains/llvm/prebuilt/windows-x86_64/bin/llvm-readelf.exe" > "%OUT%\configuracion.log" 2>&1
)
if errorlevel 1 (
  echo FALLO: no se pudo preparar %BUILD%. Detalle en configuracion.log > "%OUT%\resultado.txt"
  goto fallo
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
"%STRIP%" --strip-unneeded -o "%OUT%\libSDL3.so" "%SDLDIR%\lib\libSDL3.so" >> "%OUT%\motor.log" 2>&1
if errorlevel 1 (
  echo FALLO: no se pudo preparar libSDL3.so. Detalle en motor.log > "%OUT%\resultado.txt"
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
  for %%L in (libmain libSDL3 libzaxpy libzaxzig libhook_impl libmain_hook libfile_redirect_hook libgsl_alloc_hook) do (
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
rem (APK 102) si ya esta en un APK: se compara con el motor del ultimo APK que armo Claude, no con la compilacion anterior
if /i "!NUEVO!"=="!ENTREGADO!" (set "ENAPK=si") else (set "ENAPK=no")
(
  echo OK
  echo version %VERSION%
  echo ndk %NDKNOMBRE%
  echo sdl3 %SDLVER%
  echo sha256 !NUEVO!
  echo cambio !CAMBIO!
  echo en_apk !ENAPK! !APKENTREGADO!
  echo avisos !AVISOS!
  echo de %INICIO% a %TIME:~0,8%
) > "%OUT%\resultado.txt"
echo.
echo  LISTO: motor de %VERSION% con el NDK %NDKNOMBRE% y SDL3 %SDLVER%, de %INICIO% a %TIME:~0,8% (avisos del compilador: !AVISOS!).
if "!ENAPK!"=="si" (
  echo  Este motor ya esta dentro del APK que te mando Claude: !APKENTREGADO!
  echo  No hace falta otro APK: instala ese, si aun no lo hiciste.
) else (
  echo  MOTOR NUEVO: todavia no esta en ningun APK ^(el ultimo que te mando Claude: !APKENTREGADO!^).
  echo  Dile a Claude: "ya compilo". El arma el APK nuevo con este motor y te lo manda.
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
