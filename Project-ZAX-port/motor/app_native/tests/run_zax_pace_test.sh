#!/bin/sh
# Builds and runs the frame's pace host tests (zax_pace_test.cpp) with the system's clang++.
# SDL3=<SDL3's include dir> EGL=<Khronos EGL headers' dir>   (both headers only)
set -e
D=$(cd "$(dirname "$0")" && pwd); A=$D/..; M=$A/..
OUT=${OUT:-/tmp/zax_pace_test}
mkdir -p "$OUT"
INC="-I $D/stub -I ${EGL:?the Khronos EGL headers} -I ${SDL3:?SDL3 include dir} -I $A -I $M/mh4n/native/include -D__ANDROID__ -DEGL_NO_X11"
clang++ -std=c++20 -O1 -g -Wall -Wextra -Wno-unused-parameter $INC -DZAX_PACE_TEST -Dzax_now_ns=test_now_ns -c "$A/zax_pace_clock.cpp" -o "$OUT/clock.o"
clang++ -std=c++20 -O1 -g -Wall -Wextra -Wno-unused-parameter $INC -Dzax_now_ns=test_now_ns -c "$A/zax_pace_present.cpp" -o "$OUT/present.o"
clang++ -std=c++20 -O1 -g -Wall -Wno-unused-parameter $INC -c "$D/zax_pace_test.cpp" -o "$OUT/test.o"
clang++ -std=c++20 -O1 -g $INC -c "$D/zax_pace_test_stubs.cpp" -o "$OUT/stubs.o"
clang++ "$OUT/clock.o" "$OUT/present.o" "$OUT/test.o" "$OUT/stubs.o" -o "$OUT/zax_pace_test" -lpthread -ldl
"$OUT/zax_pace_test"
