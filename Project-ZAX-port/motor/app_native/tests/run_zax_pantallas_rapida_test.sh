#!/bin/sh
# Motor Zax (0.2.0-beta 135): the top screen drawn by the window's own program and by FastTopScreen's two passes, with
# the colour and the sharp scaling, compared pixel by pixel on a Linux PC with Mesa (no GPU needed).
#   sh tests/run_zax_pantallas_rapida_test.sh
set -e
here=$(cd "$(dirname "$0")" && pwd)
src=$(dirname "$here")
work=${ZAX_TEST_DIR:-/tmp/zax_pantallas_rapida_test}
mkdir -p "$work"
inc=${ZAX_GL_HEADERS:-/usr/include}
lib=/usr/lib/x86_64-linux-gnu
c++ -std=c++17 -O2 -I"$inc" -I"$src" -o "$work/zax_pantallas_rapida_test" "$here/zax_pantallas_rapida_test.cpp" \
    "$lib/libEGL.so.1" "$lib/libGLESv2.so.2"
EGL_PLATFORM=surfaceless "$work/zax_pantallas_rapida_test"
