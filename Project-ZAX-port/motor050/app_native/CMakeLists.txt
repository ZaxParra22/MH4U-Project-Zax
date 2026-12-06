# libmain.so of MH4U-Project Zax beta 0.1.0 on Android (Motor Zax 0.2.0): MH4UltimateDC's native runtime (mh4n, with its app
# modules: SDL3 audio, input) and the app's own side (zax_motor_main.cpp, zax_motor/ and the rest of zax_*). The game's code
# is NOT in here: the player builds it on a PC (PREPARAR-JUEGO-BETA.bat).
cmake_minimum_required(VERSION 3.25)
project(mh4u_android C CXX ASM)
set(CMAKE_C_STANDARD 11)
set(CMAKE_CXX_STANDARD 20)
set(CMAKE_CXX_STANDARD_REQUIRED ON)

find_package(SDL3 3.4.20 CONFIG REQUIRED)  # (the same SDL as the APK's libSDL3.so and its Java, org/libsdl/app)
set(MH4N_TESTS OFF CACHE BOOL "" FORCE)
set(MH4N_APP ON CACHE BOOL "" FORCE)
add_subdirectory(${MH4N_DIR}/native mh4n)

# (0.4.75, Zax: «nada de khorne», «reemplaza sus líneas por las nuestras») Only the phone's app is built here. The base's
# PC app (pc/, MH4U.exe) and the base's app files it kept left the tree; a PC edition will be made on this same app layer.
if(NOT ANDROID)
  message(FATAL_ERROR "Motor Zax's app builds for Android (the NDK's toolchain): see COMPILAR-MOTOR.bat")
endif()

# (Motor Zax 0.2.0, MH4U-Project Zax) the app's main on MH4UltimateDC's native runtime: the screens on the GPU, through
# its presenter (zax_motor_main.cpp); our own engine pieces beside mh4n (../zax_motor); the Java side's natives not done
# yet as stubs (zax_jni_pendientes.cpp: herramientas/zax_jni_pendientes.py makes it). The 0.4.x files (the OpenGL
# screens, the overlays, the rooms, the thermal step) are not in it.
add_library(main SHARED zax_motor_main.cpp zax_menu.cpp zax_resolucion.cpp zax_calibracion.cpp zax_efectos.cpp ../zax_motor/gpu/gpu_zax.cpp ../zax_motor/gpu/sombreadores.cpp
            zax_ajustes.cpp zax_registro.cpp zax_gpu.cpp zax_motor_driver.cpp
            zax_motor_ritmo.cpp zax_pace_threads.c zax_pace_watch.c zax_device.c  # (APK 103: the alpha's frame pace)
            zax_jni_pendientes.cpp)
# (0.4.73, MH4U-Project Zax: «hacer nuestro lo que falta») the phone's engine takes our own files where it took the
# base's: the options (zax_ajustes, for app_settings), the GPU (zax_gpu, for first_run), its driver (zax_driver, for
# gpu_driver), the room and the LAN search (zax_sala and zax_lan, for net_rooms, net_lan and our zax_network.inc), the
# hunt's bars and numbers (zax_caza, for hunt_bars and hunt_numbers), the log (zax_registro, for diag), the content
# (zax_contenido, for content), the cache (zax_cache, for cache_clear), the live options (zax_en_vivo, for app_live),
# the crash (zax_caida, for crash_screen), the screens into the window (zax_pantallas, for shared_screens) and the app's
# main (zax_main, for android_main). (0.4.75: the base's files left the tree.)
# (0.4.67, MH4U-Project Zax) the base's online chat (chat/, chat_app.cpp) is not in the phone build: with the base's
# settings panel gone it had no page to be opened from. (0.4.75: out of the tree too.)
# (0.4.71, MH4U-Project Zax) Nor what the phone never runs (scripts/zax_vivo.py follows every call from what Java, SDL
# and the static constructors call into, as the linker does): this app's own controls, menus and screens are Java's, so
# the base's interface over the game (ui.cpp, with Dear ImGui) never starts here, and with it the base's touch controls
# and their editor (touch.cpp), the controller's mapping and its menus (controls.cpp, padmap), the town's list (town.cpp),
# the game's keyboard (game_keyboard.cpp), the quick items (quick_items.cpp), Verify game files (verify_files.cpp, with its
# .zip reader and writer unzip.c and zipw.c), the weapon tree's page and the second screen's presentation (second_screen.cpp:
# the APK has no com.mh4u.port.SecondScreen). (0.4.75: all of it left the tree.)
# (0.4.72, MH4U-Project Zax) The room's voice (zax_voz.cpp, Zax's «chat de voz»): Opus 1.5.2 of Xiph.Org (BSD-3-Clause,
# third_party/opus: its sources as released, without the neural networks' data, which its options leave off).
# set(OPUS_BUILD_PROGRAMS OFF CACHE BOOL "" FORCE)
# set(OPUS_BUILD_TESTING OFF CACHE BOOL "" FORCE)
# set(OPUS_INSTALL_PKG_CONFIG_MODULE OFF CACHE BOOL "" FORCE)
# set(OPUS_INSTALL_CMAKE_CONFIG_MODULE OFF CACHE BOOL "" FORCE)
# set(OPUS_DRED OFF CACHE BOOL "" FORCE)
# set(OPUS_OSCE OFF CACHE BOOL "" FORCE)
# (Motor Zax 0.2.0: not linked yet) add_subdirectory(third_party/opus EXCLUDE_FROM_ALL)
# (Motor Zax 0.2.0: not linked yet) target_link_libraries(main PRIVATE opus)
target_include_directories(main PRIVATE .. ${MH4N_DIR}/native/src ${MH4N_DIR}/port/src)
target_link_libraries(main PRIVATE mh4n::app SDL3::SDL3 android log)
# the screens straight from the renderer's buffers (zax_pantallas.cpp): EGL images and fences, GLES calls on SDL's context
# (Motor Zax 0.2.0: not linked yet) target_link_libraries(main PRIVATE EGL GLESv2 nativewindow)
# A player's own GPU driver (zax_driver.cpp): libadrenotools, BSD-2-Clause, commit 8fae8ce of
# github.com/bylaws/libadrenotools with its linkernsbypass at aa39758, the copy the MHGU port vendors. Its hook
# libraries (hook_impl, main_hook, file_redirect_hook, gsl_alloc_hook) go into the APK beside libmain.so
# (COMPILAR-MOTOR.bat builds them and puts them beside it): they are opened from the app's nativeLibraryDir.
add_subdirectory(third_party/libadrenotools adrenotools)
# (beta 0.1.0) liblinkernsbypass, inside libadrenotools, builds with -Wall -Wextra: its designated initializers leave the
# rest of android_dlextinfo at zero on purpose, so that warning is off for it (its snprintf one is fixed in the code)
target_compile_options(linkernsbypass PRIVATE -Wno-missing-field-initializers)
# (Motor Zax 0.2.0: not linked yet) target_link_libraries(main PRIVATE adrenotools)
foreach(hook hook_impl main_hook file_redirect_hook gsl_alloc_hook)
  target_link_options(${hook} PRIVATE -Wl,-z,max-page-size=16384)
endforeach()
# (0.4.74) hook_impl.cpp fills three of the kernel's structs by name and leaves the rest of each at zero, as C++ does on
# purpose there; -Wextra's missing-field-initializers would say so three times. The vendored sources stay as released.
target_compile_options(hook_impl PRIVATE -Wno-missing-field-initializers)
# every registration of the runtime's modules has to survive (they are linked whole by mh4n::all);
# 16 KB pages for Android 15 devices
target_link_options(main PRIVATE -Wl,-z,max-page-size=16384 -Wl,--exclude-libs,ALL)
# The APK's minSdk is 28 (Android 9, as MHGU's): a libmain.so built for a newer API would not load there (ELF TLS and
# newer symbols). Configure with -DANDROID_PLATFORM=android-28.
if(ANDROID AND ANDROID_PLATFORM_LEVEL GREATER 28)
  message(FATAL_ERROR "ANDROID_PLATFORM is android-${ANDROID_PLATFORM_LEVEL}; the app's minSdk is 28: configure with -DANDROID_PLATFORM=android-28")
endif()
# (0.4.74, MH4U-Project Zax: «quiero mi base apk») The two launchers of the phone's own build of the game's code
# (zax_lanzador.c, ZaxRecompilador.java): programs named lib*.so so that they go into the APK's native library folder,
# the one place Android lets an app run a program from. libzaxpy.so runs the CPython for Android the app downloads,
# libzaxzig.so Zig's C compiler (its name has to say "zig": the recompiler's build.py picks Zig's flags by it).
# COMPILAR-MOTOR.bat builds them with libmain.so and the hook libraries above, and puts them beside it.
foreach(lanzador zaxpy zaxzig)
  add_executable(${lanzador} zax_lanzador.c)
  set_target_properties(${lanzador} PROPERTIES OUTPUT_NAME lib${lanzador} SUFFIX ".so")
  target_compile_options(${lanzador} PRIVATE -Wall -Wextra)
  target_link_options(${lanzador} PRIVATE -Wl,-z,max-page-size=16384)
endforeach()
target_compile_definitions(zaxpy PRIVATE ZAX_LANZA_PYTHON)
target_link_libraries(zaxpy PRIVATE dl)
target_compile_definitions(zaxzig PRIVATE ZAX_LANZA_ZIG)
