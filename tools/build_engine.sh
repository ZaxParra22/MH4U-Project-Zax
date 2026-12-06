#!/bin/sh
# Builds the engine (Motor Zax) for Android arm64 on Linux, the way herramientas-pc/COMPILAR-MOTOR-0475.bat does on the
# PC: libmain.so, the two launchers of the recompilation on the phone (libzaxpy.so, libzaxzig.so) and the four hook
# libraries of libadrenotools, stripped the same way, with librerias.txt (their SHA-256) beside them.
#   use: ANDROID_NDK_HOME=<ndk> sh tools/build_engine.sh [output folder]      (default: build/motor)
# It never touches the game's files. MH4U-Project Zax, by Zax (github.com/ZaxParra22).
set -e
ROOT=$(cd "$(dirname "$0")/.." && pwd)
MOTOR="$ROOT/Project-ZAX-port/motor"
OUT=${1:-$ROOT/build/motor}
BUILD=${BUILD_DIR:-$ROOT/build/motor-arm64}
NDK=${ANDROID_NDK_HOME:?set ANDROID_NDK_HOME to the Android NDK (r29: 29.0.14206865)}
BIN=$(ls -d "$NDK"/toolchains/llvm/prebuilt/*/bin | head -n 1)
[ -x "$BIN/clang" ] || { echo "no clang in $BIN" >&2; exit 1; }

echo "== SDL3 (headers and CMake files to link against)"
sh "$MOTOR/scripts/build_sdl3.sh"

echo "== configure"
mkdir -p "$OUT"
cmake -G Ninja -S "$MOTOR/app_native" -B "$BUILD" \
    -DCMAKE_TOOLCHAIN_FILE="$NDK/build/cmake/android.toolchain.cmake" -DANDROID_ABI=arm64-v8a \
    -DANDROID_PLATFORM=android-28 -DANDROID_STL=c++_static -DCMAKE_BUILD_TYPE=RelWithDebInfo \
    -DMH4N_DIR="$MOTOR/mh4n" -DSDL3_DIR="$MOTOR/build/sdl3/out/lib/cmake/SDL3" \
    -DMH4N_APP=ON -DMH4N_TESTS=OFF -DMH4N_RHI_CHECKS=ON -DMH4N_WERROR=OFF -DMH4N_ASAN=OFF -DMH4N_DEBUG_GUARD=OFF \
    -DMH4N_TOOL_CLANG="$BIN/clang" -DMH4N_TOOL_LLD="$BIN/ld.lld" \
    -DMH4N_TOOL_OBJCOPY="$BIN/llvm-objcopy" -DMH4N_TOOL_READELF="$BIN/llvm-readelf" > "$OUT/configuracion.log" 2>&1 \
    || { tail -n 60 "$OUT/configuracion.log"; echo "configure failed" >&2; exit 1; }

echo "== build"
cmake --build "$BUILD" --target main zaxpy zaxzig hook_impl main_hook file_redirect_hook gsl_alloc_hook \
    --parallel "${JOBS:-$(nproc)}" > "$OUT/motor.log" 2>&1 \
    || { grep -n -B2 -A12 "error:\|FAILED:" "$OUT/motor.log" | head -n 160; echo "the engine did not build" >&2; exit 1; }

echo "== strip, as on the PC"
"$BIN/llvm-strip" --strip-debug -o "$OUT/libmain.so" "$BUILD/libmain.so"
for l in zaxpy zaxzig; do "$BIN/llvm-strip" --strip-unneeded -o "$OUT/lib$l.so" "$BUILD/lib$l.so"; done
for l in hook_impl main_hook file_redirect_hook gsl_alloc_hook; do
    "$BIN/llvm-strip" --strip-unneeded -o "$OUT/lib$l.so" "$BUILD/adrenotools/src/hook/lib$l.so"
done
: > "$OUT/librerias.txt"
for l in libmain libzaxpy libzaxzig libhook_impl libmain_hook libfile_redirect_hook libgsl_alloc_hook; do
    echo "$l.so $(sha256sum "$OUT/$l.so" | cut -d' ' -f1)" >> "$OUT/librerias.txt"
done
echo "warnings: $(grep -c 'warning:' "$OUT/motor.log" || true)"
cat "$OUT/librerias.txt"
