#!/bin/sh
# Motor Zax: the heat governor and the job workers' pace on a PC (tests/zax_heat_test.cpp)
set -e
D=$(cd "$(dirname "$0")" && pwd); A=$D/..; M=$A/..
OUT=${OUT:-/tmp/zax_heat_test}
mkdir -p "$OUT"
c++ -std=c++20 -O1 -g -Wall -Wextra -I "$A" -I "$M/mh4n/native/include" -I "$D/stub" -c "$A/zax_heat.cpp" -o "$OUT/heat.o"
c++ -std=c++20 -O1 -g -Wall -Wextra -I "$A" -c "$D/zax_heat_test.cpp" -o "$OUT/test.o"
c++ "$OUT/heat.o" "$OUT/test.o" -o "$OUT/zax_heat_test" -lpthread
"$OUT/zax_heat_test"
