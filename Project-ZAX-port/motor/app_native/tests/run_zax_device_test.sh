#!/bin/sh
# Motor Zax: the phone's profile (zax_device.c) on made-up phones, on a PC. Each phone: its RAM, its virtual RAM, its chip's
# properties, its cores' clocks and its GPU; the profile it should get.
set -e
D=$(cd "$(dirname "$0")" && pwd); A=$D/..
OUT=${OUT:-/tmp/zax_device_test}; rm -rf "$OUT"; mkdir -p "$OUT"
clang -std=gnu17 -O1 -g -Wall -Wno-unused-parameter -D__ANDROID__ -DZAX_PACE_TEST -I "$D/stub" -I "$A" \
  "$A/zax_device.c" "$D/zax_device_test.c" -o "$OUT/t" -lpthread
fails=0
# phone <name> <MemTotal kB> <SwapTotal kB> <swap line or -> <backing_dev or -> <cores: "freqkHz ..."> <expect...> -- env...
phone() {
    name=$1; mem=$2; swap=$3; swapline=$4; backing=$5; freqs=$6; expect=$7; shift 7
    R=$OUT/$name; mkdir -p "$R/proc" "$R/sys/block/zram0"
    printf 'MemTotal:       %s kB\nMemFree:          100000 kB\nMemAvailable:    1200000 kB\nSwapTotal:      %s kB\n' "$mem" "$swap" > "$R/proc/meminfo"
    printf 'Filename\t\t\t\tType\t\tSize\t\tUsed\t\tPriority\n' > "$R/proc/swaps"
    [ "$swapline" != "-" ] && printf '%s\tpartition\t%s\t0\t-2\n' "$swapline" "$swap" >> "$R/proc/swaps"
    [ "$backing" != "-" ] && printf '%s\n' "$backing" > "$R/sys/block/zram0/backing_dev"
    i=0; for f in $freqs; do mkdir -p "$R/sys/devices/system/cpu/cpu$i/cpufreq"; echo "$f" > "$R/sys/devices/system/cpu/cpu$i/cpufreq/cpuinfo_max_freq"; i=$((i+1)); done
    got=$(env -i ZAX_DEVICE_TEST_ROOT="$R" ZAX_DEVICE_TEST_CORES=$i "$@" "$OUT/t" 2>"$OUT/$name.log")
    ok=1; for e in $expect; do case " $got " in *" $e "*) ;; *) ok=0; echo "FAIL $name: wanted $e"; esac; done
    if [ $ok = 1 ]; then echo "ok   $name: $(head -1 "$OUT/$name.log" | cut -c10-150)"; else fails=$((fails+1)); echo "     got: $got"; cat "$OUT/$name.log"; fi
}
# A 3 GB Helio G85 on Android 11 (no ro.soc.*), zram in RAM, Mali-G52
phone helio-g85-3gb 2895000 2097148 /dev/block/zram0 none "2000000 2000000 1800000 1800000 1800000 1800000 1800000 1800000" \
  "class=3 tier=1 trim=260 decode=2 workers=2 vma=16 decay=1 readahead=0 swap=1 maker=MediaTek model=MT6768 env_lowmem=260 env_decode=2 env_vma=16" \
  PROP_ro_board_platform=mt6768 PROP_ro_hardware=mt6768 TEST_GPU="Mali-G52 MC2" TEST_API=30
# An Android Go 2 GB Unisoc, four cores
phone go-2gb 1875000 1048572 /dev/block/zram0 none "1600000 1600000 1600000 1600000" \
  "class=2 tier=0 trim=200 decode=2 workers=1 vma=16 decay=1 readahead=0 swap=1 maker=Unisoc" \
  PROP_ro_config_low_ram=true PROP_ro_board_platform=ums9230 TEST_GPU="Mali-G57"
# A 4 GB Helio G99 on Android 13 (ro.soc.*), no virtual RAM
phone helio-g99-4gb 3780000 0 - - "2200000 2200000 2000000 2000000 2000000 2000000 2000000 2000000" \
  "class=4 tier=2 trim=350 decode=0 workers=0 vma=0 decay=1 readahead=0 swap=0 maker=MediaTek model=MT6789 env_lowmem=350 env_decode=- env_vma=-" \
  PROP_ro_soc_manufacturer=Mediatek PROP_ro_soc_model=MT6789 TEST_GPU="Mali-G57 MC2"
# A 6 GB phone with virtual RAM on storage (a swap file): no read ahead, trim 50 MB more
phone storage-swap-6gb 5650000 6291452 /data/swapfile - "2400000 2400000 1800000 1800000 1800000 1800000 1800000 1800000" \
  "class=6 tier=3 trim=450 readahead=0 swap=2" PROP_ro_soc_manufacturer=QTI PROP_ro_soc_model=SM6375 TEST_GPU="Adreno (TM) 619"
# An 8 GB Exynos 1380 with RAM Plus (zram written back to storage)
phone exynos-8gb 7480000 8388604 /dev/block/zram0 /dev/block/dm-48 "2400000 2400000 2400000 2400000 2000000 2000000 2000000 2000000" \
  "class=8 tier=4 trim=500 decode=4 workers=4 vma=64 decay=0 readahead=1 swap=2 maker=Samsung model=S5E8835" \
  PROP_ro_soc_manufacturer=Samsung PROP_ro_soc_model=s5e8835 TEST_GPU="Mali-G68"
# A 12 GB Snapdragon 8 Gen 2, Adreno 740
phone sd8g2-12gb 11300000 0 - - "3360000 2800000 2800000 2800000 2800000 2000000 2000000 2000000" \
  "class=12 tier=5 trim=500 decode=4 workers=4 vma=64 decay=0 readahead=1 swap=0 gpu=1 maker=Qualcomm model=SM8550" \
  PROP_ro_soc_manufacturer=QTI PROP_ro_soc_model=SM8550 TEST_GPU="Adreno (TM) 740"
# launch.txt's env= wins over the profile
phone env-wins 2895000 0 - - "2000000 2000000 1800000 1800000 1800000 1800000 1800000 1800000" \
  "env_lowmem=123 env_decode=3" MH4N_LOWMEM_MB=123 MH4N_DECODE_THREADS=3 PROP_ro_board_platform=mt6768
[ $fails = 0 ] && echo "all phones ok" || { echo "$fails phones failed"; exit 1; }
