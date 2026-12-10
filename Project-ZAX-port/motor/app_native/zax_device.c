// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// Motor Zax: the phone as the engine sees it, and what the engine sizes by it (zax_device.h). Written for Motor Zax 0.4.61.
//
// What is read, at each start before the game's runtime:
//   memory     the RAM the system has (MemTotal) and the size the phone is sold as (a "4 GB" phone has 3.6-3.8 GB);
//              its virtual RAM (the swap): compressed in RAM (zram) or on storage (a swap file, or zram written back to
//              storage: what makers sell as RAM Plus or extended RAM); an Android Go phone (ro.config.low_ram). Virtual RAM
//              never counts as RAM: the runtime's own budgets read the RAM alone, and here it makes the engine more careful.
//   chip       maker and model from the system's properties (ro.soc.*, Android 12+; else the board's platform, the
//              hardware's name or /proc/cpuinfo), the cores by cluster and their most, the GPU (the Vulkan device's name).
// The profile, by the size the phone is sold as. It sizes memory and threads only: no option of the player's, no effect.
//   trim        how little of the system's memory left makes the renderer let go of the images and cache entries it is
//               not using (the runtime's MH4N_LOWMEM_MB, 350 MB on every phone before): 200 MB at 2 GB, 260 at 3, 350 at
//               4, 400 at 6, 450 at 8, 500 at 12 and more. Low enough on a small phone not to throw away and decode again
//               what a hunt needs, early enough on a big one, which keeps more apps in memory, to act before the system
//               starts closing them. 50 MB more with virtual RAM on storage: the game's pages written to storage and read
//               back cost more than letting go of a texture early.
//   decode      the threads that decode textures (MH4N_DECODE_THREADS): 2 at 3 GB and less (every one holds a picture
//               being decoded: an HD pack's are large), 4 at 8 GB and more with eight cores or more; else the runtime's.
//   pipelines   the threads that build the GPU's pipelines (--pipeline-workers): 2 at 3 GB and less (each build takes tens
//               of MB inside the driver for a moment), 4 at 8 GB and more with eight cores or more (the shaders of a new
//               area ready sooner); else the runtime's.
//   blocks      the GPU allocator's block (MH4N_VMA_BLOCK_MB): 16 MB at 3 GB and less (a block is held whole however
//               little of it is used), 64 MB at 8 GB and more (fewer allocations from the driver); else the runtime's 32.
//   decay       at 4 GB and less, the memory the app frees goes back to the system within a second (the allocator's
//               decay) instead of staying with the app for later.
//   guard       a thread (zax-memory, nice 10) reads the memory left every 2 s (5 s at 6 GB and more): with less than the
//               trim and 100 MB, what the allocator still keeps free goes back at once (M_PURGE, every 10 s at most).
//   read-ahead  at 6 GB and more, with 1.5 GB or three times its size free (and no virtual RAM on storage below 8 GB), the
//               game's code library is read into memory once the game shows its first picture: the first time each part
//               of the game runs, no stall reading it from storage (the log's major page faults).
// Anything launch.txt's env= sets wins: each runtime size is set only where it was not.
#define _GNU_SOURCE
#include <android/api-level.h>
#include <ctype.h>
#include <fcntl.h>
#include <malloc.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/mman.h>
#include <sys/resource.h>
#include <sys/system_properties.h>
#include <time.h>
#include <unistd.h>

#include "zax_device.h"
#include "zax_pace_internal.h"

#ifndef M_DECAY_TIME
#define M_DECAY_TIME (-100)  // (bionic's; a glibc build for the host tests has no such option and ignores it)
#endif
#ifndef M_PURGE
#define M_PURGE (-101)
#endif

#define LOG(...) fprintf(stderr, __VA_ARGS__)

#ifdef ZAX_PACE_TEST
// (the host tests: a phone's files under ZAX_DEVICE_TEST_ROOT, its core count in ZAX_DEVICE_TEST_CORES)
static const char *test_path(const char *path, char *buf, size_t size) {
    const char *root = getenv("ZAX_DEVICE_TEST_ROOT");
    if (!root) return path;
    snprintf(buf, size, "%s%s", root, path);
    return buf;
}
#define AT(p) test_path((p), (char[256]){0}, 256)
#define CORE_COUNT() (getenv("ZAX_DEVICE_TEST_CORES") ? atoi(getenv("ZAX_DEVICE_TEST_CORES")) : (int)sysconf(_SC_NPROCESSORS_CONF))
#else
#define AT(p) (p)
#define CORE_COUNT() ((int)sysconf(_SC_NPROCESSORS_CONF))
#endif

static ZaxDevice g_dev;

const ZaxDevice *zax_device(void) { return &g_dev; }

// ---- reading
static ssize_t read_file(const char *path, char *buf, size_t size) {
    int fd = open(path, O_RDONLY | O_CLOEXEC);
    if (fd < 0) return -1;
    ssize_t total = 0;
    for (ssize_t r; total < (ssize_t)size - 1 && (r = read(fd, buf + total, size - 1 - (size_t)total)) > 0;) total += r;
    close(fd);
    buf[total] = 0;
    return total;
}

static long kb_field(const char *text, const char *name) {
    const char *p = strstr(text, name);
    return p ? atol(p + strlen(name)) : -1;
}

static long available_mb(void) {
    char buf[4096];
    if (read_file(AT("/proc/meminfo"), buf, sizeof buf) <= 0) return -1;
    const long kb = kb_field(buf, "MemAvailable:");
    return kb >= 0 ? kb / 1024 : -1;
}

static long resident_mb(void) {  // (statm: pages; the second field is resident)
    char buf[128];
    long size = 0, resident = 0;
    if (read_file("/proc/self/statm", buf, sizeof buf) <= 0 || sscanf(buf, "%ld %ld", &size, &resident) != 2) return -1;
    return resident * (sysconf(_SC_PAGE_SIZE) / 1024) / 1024;
}

static void prop(const char *name, char *out, size_t size) {
    char value[PROP_VALUE_MAX] = "";
    if (__system_property_get(name, value) <= 0) value[0] = 0;
    snprintf(out, size, "%s", value);
}

static bool starts_with_ci(const char *s, const char *prefix) {
    for (; *prefix; s++, prefix++)
        if (tolower((unsigned char)*s) != tolower((unsigned char)*prefix)) return false;
    return true;
}

static bool contains_ci(const char *s, const char *what) {
    for (; *s; s++)
        if (starts_with_ci(s, what)) return true;
    return false;
}

// ---- memory
static void read_memory(void) {
    char buf[4096];
    if (read_file(AT("/proc/meminfo"), buf, sizeof buf) > 0) {
        g_dev.ram_mb = kb_field(buf, "MemTotal:") / 1024;
        const long swap = kb_field(buf, "SwapTotal:");
        g_dev.swap_mb = swap > 0 ? swap / 1024 : 0;
    }
    // the size it is sold as: the smallest one the RAM fits in (the kernel and the modem keep a part of it)
    static const int sizes[] = {1, 2, 3, 4, 6, 8, 10, 12, 16, 18, 24, 32};
    g_dev.ram_class_gb = 0;
    for (size_t i = 0; i < sizeof sizes / sizeof sizes[0] && g_dev.ram_mb > 0; i++)
        if (g_dev.ram_mb <= (int64_t)sizes[i] * 1024 * 104 / 100) {
            g_dev.ram_class_gb = sizes[i];
            break;
        }
    if (!g_dev.ram_class_gb && g_dev.ram_mb > 0) g_dev.ram_class_gb = (int)((g_dev.ram_mb + 1023) / 1024);
    g_dev.swap_kind = ZAX_SWAP_NONE;
    if (g_dev.swap_mb > 0) {
        g_dev.swap_kind = ZAX_SWAP_RAM;
        char swaps[2048];
        if (read_file(AT("/proc/swaps"), swaps, sizeof swaps) > 0) {
            char *line = strchr(swaps, '\n');  // (the header)
            while (line && *++line) {
                char name[128] = "";
                if (sscanf(line, "%127s", name) == 1 && name[0]) {
                    const char *zram = strstr(name, "zram");
                    if (!zram) {
                        g_dev.swap_kind = ZAX_SWAP_STORAGE;  // (a swap file or a partition on storage)
                    } else {
                        char path[96], backing[128];
                        snprintf(path, sizeof path, "/sys/block/%.16s/backing_dev", zram);
                        for (char *c = path; *c; c++)
                            if (*c == '\n' || *c == ' ') *c = 0;
                        if (read_file(AT(path), backing, sizeof backing) > 0 && strncmp(backing, "none", 4) != 0 &&
                            backing[0] != '\n' && backing[0])
                            g_dev.swap_kind = ZAX_SWAP_STORAGE;  // (zram written back to storage)
                    }
                }
                line = strchr(line, '\n');
            }
        }
    }
    char low[PROP_VALUE_MAX];
    prop("ro.config.low_ram", low, sizeof low);
    g_dev.low_ram = !strcmp(low, "true");
}

// ---- the chip
static const struct { const char *code, *name; } kChips[] = {
    // MediaTek
    {"MT6765", "Helio P35/G35"}, {"MT6768", "Helio G70-G85"}, {"MT6769", "Helio G70-G85"}, {"MT6781", "Helio G96"},
    {"MT6785", "Helio G90/G95"}, {"MT6789", "Helio G99"}, {"MT6893", "Dimensity 1200/1300"}, {"MT6895", "Dimensity 8100"},
    {"MT6983", "Dimensity 9000"}, {"MT6985", "Dimensity 9200"}, {"MT6989", "Dimensity 9300"},
    // Qualcomm
    {"SM8750", "Snapdragon 8 Elite"}, {"SM8650", "Snapdragon 8 Gen 3"}, {"SM8550", "Snapdragon 8 Gen 2"},
    {"SM8475", "Snapdragon 8+ Gen 1"}, {"SM8450", "Snapdragon 8 Gen 1"}, {"SM8350", "Snapdragon 888"},
    {"SM8250", "Snapdragon 865"}, {"SM8150", "Snapdragon 855"}, {"SM7475", "Snapdragon 7+ Gen 2"},
    {"SM7450", "Snapdragon 7 Gen 1"}, {"SM7325", "Snapdragon 778G"}, {"SM7150", "Snapdragon 730/732G"},
    {"SM7125", "Snapdragon 720G"}, {"SM6375", "Snapdragon 695"}, {"SM6225", "Snapdragon 680"}, {"SM6125", "Snapdragon 665"},
    {"SM6115", "Snapdragon 662"}, {"SM4350", "Snapdragon 480"}, {"SDM845", "Snapdragon 845"}, {"SDM660", "Snapdragon 660"},
    // Samsung
    {"S5E9945", "Exynos 2400"}, {"S5E9925", "Exynos 2200"}, {"S5E8845", "Exynos 1480"}, {"S5E8835", "Exynos 1380"},
    {"S5E8825", "Exynos 1280"}, {"S5E3830", "Exynos 850"}, {"EXYNOS9611", "Exynos 9611"}, {"EXYNOS990", "Exynos 990"},
    {"EXYNOS850", "Exynos 850"},
    // Google
    {"GS101", "Tensor"}, {"GS201", "Tensor G2"}, {"ZUMAPRO", "Tensor G4"}, {"ZUMA", "Tensor G3"},
};

static void maker_from(const char *s, char *maker, size_t size) {
    if (!s[0] || maker[0]) return;
    if (starts_with_ci(s, "mt") || contains_ci(s, "mediatek")) snprintf(maker, size, "MediaTek");
    else if (starts_with_ci(s, "sm") || starts_with_ci(s, "sdm") || starts_with_ci(s, "msm") || contains_ci(s, "qcom") ||
             contains_ci(s, "qualcomm"))
        snprintf(maker, size, "Qualcomm");
    else if (contains_ci(s, "exynos") || starts_with_ci(s, "s5e") || starts_with_ci(s, "universal")) snprintf(maker, size, "Samsung");
    else if (starts_with_ci(s, "ums") || starts_with_ci(s, "sp9") || contains_ci(s, "unisoc") || contains_ci(s, "sprd"))
        snprintf(maker, size, "Unisoc");
    else if (starts_with_ci(s, "gs1") || starts_with_ci(s, "gs2") || starts_with_ci(s, "zuma")) snprintf(maker, size, "Google");
    else if (contains_ci(s, "kirin") || starts_with_ci(s, "hi3") || starts_with_ci(s, "hi6")) snprintf(maker, size, "HiSilicon");
    else if (starts_with_ci(s, "rk3")) snprintf(maker, size, "Rockchip");
    else if (contains_ci(s, "tegra")) snprintf(maker, size, "NVIDIA");
    else {
        // (Qualcomm's platforms by their code names, before ro.soc.model: Android 11 and older)
        static const char *const qcom[] = {"kona", "lahaina", "taro", "kalama", "pineapple", "msmnile", "sm6150", "trinket",
                                           "bengal", "holi", "lito", "atoll", "khaje", "parrot", "crow", "blair", "sdm"};
        for (size_t i = 0; i < sizeof qcom / sizeof qcom[0]; i++)
            if (starts_with_ci(s, qcom[i])) {
                snprintf(maker, size, "Qualcomm");
                break;
            }
    }
}

static void read_chip(void) {
    char maker[PROP_VALUE_MAX], model[PROP_VALUE_MAX], platform[PROP_VALUE_MAX], hardware[PROP_VALUE_MAX];
    prop("ro.soc.manufacturer", maker, sizeof maker);
    prop("ro.soc.model", model, sizeof model);
    prop("ro.board.platform", platform, sizeof platform);
    prop("ro.hardware", hardware, sizeof hardware);
    // the maker, in one spelling
    if (maker[0]) {
        if (contains_ci(maker, "mediatek")) snprintf(g_dev.maker, sizeof g_dev.maker, "MediaTek");
        else if (contains_ci(maker, "qti") || contains_ci(maker, "qualcomm")) snprintf(g_dev.maker, sizeof g_dev.maker, "Qualcomm");
        else if (contains_ci(maker, "samsung")) snprintf(g_dev.maker, sizeof g_dev.maker, "Samsung");
        else if (contains_ci(maker, "unisoc") || contains_ci(maker, "spreadtrum")) snprintf(g_dev.maker, sizeof g_dev.maker, "Unisoc");
        else if (contains_ci(maker, "google")) snprintf(g_dev.maker, sizeof g_dev.maker, "Google");
        else snprintf(g_dev.maker, sizeof g_dev.maker, "%.23s", maker);
    }
    // the model: the system's, else the platform's, else the hardware's, else /proc/cpuinfo's Hardware line
    const char *m = model[0] ? model : platform[0] ? platform : hardware;
    char cpuinfo_hw[96] = "";
    if (!m[0] || (!model[0] && !strcmp(m, "qcom"))) {
        static char info[16384];
        if (read_file(AT("/proc/cpuinfo"), info, sizeof info) > 0) {
            const char *h = strstr(info, "Hardware");
            if (h && (h = strchr(h, ':'))) {
                h++;
                while (*h == ' ' || *h == '\t') h++;
                snprintf(cpuinfo_hw, sizeof cpuinfo_hw, "%.*s", (int)strcspn(h, "\n"), h);
            }
        }
        if (cpuinfo_hw[0]) m = cpuinfo_hw;
    }
    snprintf(g_dev.model, sizeof g_dev.model, "%.39s", m);
    for (char *c = g_dev.model; *c; c++)
        if (*c >= 'a' && *c <= 'z' && (starts_with_ci(g_dev.model, "mt") || starts_with_ci(g_dev.model, "sm") ||
                                       starts_with_ci(g_dev.model, "s5e") || starts_with_ci(g_dev.model, "sdm")))
            *c = (char)toupper((unsigned char)*c);
    maker_from(model, g_dev.maker, sizeof g_dev.maker);
    maker_from(platform, g_dev.maker, sizeof g_dev.maker);
    maker_from(hardware, g_dev.maker, sizeof g_dev.maker);
    maker_from(cpuinfo_hw, g_dev.maker, sizeof g_dev.maker);
    // its name, where the engine knows it (the code's first letters: "MT6789V/CD" is an MT6789)
    for (size_t i = 0; i < sizeof kChips / sizeof kChips[0]; i++) {
        const char *src[] = {model, platform, hardware, cpuinfo_hw};
        for (size_t k = 0; k < 4 && !g_dev.name[0]; k++) {
            const char *s = src[k];
            if (!s[0]) continue;
            const char *hit = NULL;
            for (const char *p = s; *p && !hit; p++)
                if (starts_with_ci(p, kChips[i].code)) hit = p;
            if (hit) snprintf(g_dev.name, sizeof g_dev.name, "%s", kChips[i].name);
        }
        if (g_dev.name[0]) break;
    }
    // the cores by cluster: "2 x 2.20 + 6 x 2.00 GHz", from the fastest
    int n = CORE_COUNT();
    if (n > 64) n = 64;
    g_dev.cores = n;
    long most[64];
    for (int c = 0; c < n; c++) {
        char path[96], buf[32];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpufreq/cpuinfo_max_freq", c);
        most[c] = read_file(AT(path), buf, sizeof buf) > 0 ? atol(buf) : 0;
    }
    size_t o = 0;
    bool used[64] = {false};
    for (;;) {
        long top = 0;
        for (int c = 0; c < n; c++)
            if (!used[c] && most[c] > top) top = most[c];
        if (top <= 0) break;
        int count = 0;
        for (int c = 0; c < n; c++)
            if (!used[c] && most[c] == top) used[c] = true, count++;
        if (o < sizeof g_dev.clusters)
            o += (size_t)snprintf(g_dev.clusters + o, sizeof g_dev.clusters - o, "%s%d x %.2f", o ? " + " : "", count, top / 1e6);
    }
    if (o && o < sizeof g_dev.clusters) snprintf(g_dev.clusters + o, sizeof g_dev.clusters - o, " GHz");
    g_dev.api_level = android_get_device_api_level();
}

static void read_gpu(const char *gpu) {
    snprintf(g_dev.gpu, sizeof g_dev.gpu, "%s", gpu ? gpu : "");
    const char *s = g_dev.gpu;
    g_dev.gpu_family = contains_ci(s, "adreno")                                              ? ZAX_GPU_ADRENO
                       : contains_ci(s, "immortalis")                                        ? ZAX_GPU_IMMORTALIS
                       : contains_ci(s, "mali")                                              ? ZAX_GPU_MALI
                       : contains_ci(s, "powervr") || contains_ci(s, "rogue") || contains_ci(s, "bxm") ? ZAX_GPU_POWERVR
                       : contains_ci(s, "xclipse")                                           ? ZAX_GPU_XCLIPSE
                                                                                             : ZAX_GPU_OTHER;
}

// ---- the profile
static int default_decode_threads(int cores) { return cores > 2 ? (cores - 2 < 3 ? cores - 2 : 3) : 0; }
static int default_pipeline_workers(int cores) {
    int half = cores / 2;
    half = half < 2 ? 2 : half > 5 ? 5 : half;
    return half - 1;
}

static void choose(void) {
    const int gb = g_dev.ram_class_gb > 0 ? g_dev.ram_class_gb : 4;  // (not known: the middle)
    g_dev.tier = g_dev.low_ram || gb <= 2 ? 0 : gb <= 3 ? 1 : gb <= 4 ? 2 : gb <= 6 ? 3 : gb <= 8 ? 4 : 5;
    static const int trim[] = {200, 260, 350, 400, 450, 500};
    g_dev.trim_mb = trim[g_dev.tier] + (g_dev.swap_kind == ZAX_SWAP_STORAGE ? 50 : 0);
    const int cores = g_dev.cores > 0 ? g_dev.cores : 4;
    const bool small = g_dev.tier <= 1, big = g_dev.tier >= 4 && cores >= 8;
    const int decode = default_decode_threads(cores), workers = default_pipeline_workers(cores);
    g_dev.decode_threads = small ? (decode < 2 ? decode : 2) : big ? 4 : 0;
    g_dev.pipeline_workers = small ? (workers < 2 ? workers : 2) : big ? 4 : 0;
    g_dev.vma_block_mb = small ? 16 : g_dev.tier >= 4 ? 64 : 0;
    g_dev.decay = g_dev.tier <= 2;
    g_dev.read_ahead = g_dev.tier >= 4 || (g_dev.tier == 3 && g_dev.swap_kind != ZAX_SWAP_STORAGE);
}

// A runtime size, unless launch.txt's env= gave one (that wins): what is in force now, into `out` for the log
static void set_size(const char *name, int value, const char *what, char *out, size_t size) {
    size_t o = strlen(out);
    const char *given = getenv(name);
    if (given && *given) {
        snprintf(out + o, size - o, "%s%s %s (env=)", o ? ", " : "", what, given);
        return;
    }
    if (value <= 0) return;
    char v[16];
    snprintf(v, sizeof v, "%d", value);
    setenv(name, v, 0);
    snprintf(out + o, size - o, "%s%s %d", o ? ", " : "", what, value);
}

// ---- the memory guard
static void *guard_main(void *arg) {
    (void)arg;
    pthread_setname_np(pthread_self(), "zax-memory");
    setpriority(PRIO_PROCESS, (id_t)gettid(), 10);
    const unsigned every = g_dev.tier <= 2 ? 2 : 5;
    const long below = g_dev.trim_mb + 100;
    int64_t last_purge = 0;
    bool told = false;
    for (;;) {
        sleep(every);
        const long avail = available_mb();
        if (avail < 0) continue;
        if (avail >= below + 100) {
            told = false;  // (the episode is over: the next one is told again)
            continue;
        }
        if (avail >= below) continue;
        const int64_t now = zax_now_ns();
        if (last_purge && now - last_purge < 10000000000ll) continue;
        last_purge = now;
        const long before = resident_mb();
        mallopt(M_PURGE, 0);
        if (!told) {
            told = true;
            LOG("[device] little memory left (%ld MB of the system's): the allocator gave its free memory back, resident %ld -> "
                "%ld MB\n", avail, before, resident_mb());
        }
    }
    return NULL;
}

// ---- the start
void zax_device_start(const char *gpu) {
    static atomic_bool started;
    if (atomic_exchange(&started, true)) return;
    read_memory();
    read_chip();
    read_gpu(gpu);
    choose();
    static const char *const swap_words[] = {"none", "compressed in RAM", "on storage"};
    char swap[80];
    if (g_dev.swap_kind == ZAX_SWAP_NONE) snprintf(swap, sizeof swap, "no virtual RAM");
    else snprintf(swap, sizeof swap, "virtual RAM %.1f GB %s", g_dev.swap_mb / 1024.0, swap_words[g_dev.swap_kind]);
    LOG("[device] RAM %.1f GB (%s %d GB phone%s), %s; chip %s%s%s%s%s%s, %d cores: %s; GPU %s; Android API %d\n",
        g_dev.ram_mb / 1024.0, g_dev.ram_class_gb == 8 || g_dev.ram_class_gb == 18 ? "an" : "a", g_dev.ram_class_gb,
        g_dev.low_ram ? ", Android Go" : "", swap,
        g_dev.maker[0] ? g_dev.maker : "of an unknown maker", g_dev.model[0] ? " " : "", g_dev.model,
        g_dev.name[0] ? " (" : "", g_dev.name, g_dev.name[0] ? ")" : "", g_dev.cores,
        g_dev.clusters[0] ? g_dev.clusters : "clocks unknown", g_dev.gpu[0] ? g_dev.gpu : "unknown", g_dev.api_level);
    char sizes[256] = "";
    set_size("MH4N_LOWMEM_MB", g_dev.trim_mb, "trim below MB", sizes, sizeof sizes);
    set_size("MH4N_DECODE_THREADS", g_dev.decode_threads, "decode threads", sizes, sizeof sizes);
    set_size("MH4N_VMA_BLOCK_MB", g_dev.vma_block_mb, "GPU blocks MB", sizes, sizeof sizes);
    if (g_dev.pipeline_workers > 0) {
        const size_t o = strlen(sizes);
        snprintf(sizes + o, sizeof sizes - o, "%spipeline builders %d", o ? ", " : "", g_dev.pipeline_workers);
    }
    if (g_dev.decay && mallopt(M_DECAY_TIME, 1) == 1) {
        const size_t o = strlen(sizes);
        snprintf(sizes + o, sizeof sizes - o, "%sfreed memory back within a second", o ? ", " : "");
    }
    static const char *const tiers[] = {"2 GB or less", "3 GB", "4 GB", "6 GB", "8 GB", "12 GB or more"};
    LOG("[device] profile %s: %s%s; the player's options and effects as they are\n", tiers[g_dev.tier],
        sizes[0] ? sizes : "the runtime's own sizes", g_dev.read_ahead ? ", the game's code read ahead" : "");
    pthread_t t;
    if (pthread_create(&t, NULL, guard_main, NULL) == 0) pthread_detach(t);
}

// ---- the code read ahead, at the game's first picture
static void *read_ahead_main(void *arg) {
    (void)arg;
    pthread_setname_np(pthread_self(), "zax-readahead");
    setpriority(PRIO_PROCESS, (id_t)gettid(), 19);  // (nothing waits for it: the frame threads first)
    FILE *f = fopen("/proc/self/maps", "re");
    if (!f) return NULL;
    struct { unsigned long lo, hi; } parts[64];
    int n = 0;
    double bytes = 0;
    char line[512];
    while (fgets(line, sizeof line, f) && n < 64) {
        unsigned long lo = 0, hi = 0;
        char perms[8] = "";
        if (sscanf(line, "%lx-%lx %7s", &lo, &hi, perms) != 3 || hi <= lo || perms[0] != 'r' || perms[1] == 'w') continue;
        if (!strstr(line, "_code") || !strstr(line, ".so")) continue;  // (the game's code library: libmh4u_code_projectzax.so)
        parts[n].lo = lo, parts[n].hi = hi, n++;
        bytes += (double)(hi - lo);
    }
    fclose(f);
    const long avail = available_mb(), size_mb = (long)(bytes / 1048576.0);
    const long need = size_mb * 3 > 1536 ? size_mb * 3 : 1536;
    if (!n) {
        LOG("[device] the game's code read ahead: no code library mapped\n");
        return NULL;
    }
    if (avail >= 0 && avail < need) {
        LOG("[device] the game's code not read ahead: %ld MB of it, %ld MB of the system's memory free (%ld wanted)\n", size_mb,
            avail, need);
        return NULL;
    }
    const int64_t t0 = zax_now_ns();
    int asked = 0;
    for (int i = 0; i < n; i++)
        if (madvise((void *)parts[i].lo, parts[i].hi - parts[i].lo, MADV_WILLNEED) == 0) asked++;
    LOG("[device] the game's code read ahead: %ld MB in %d parts (%d asked, %.1f ms; %ld MB of the system's memory free)\n",
        size_mb, n, asked, (zax_now_ns() - t0) / 1e6, avail);
    return NULL;
}

void zax_device_game_shown(void) {
    static atomic_bool done;
    if (!g_dev.read_ahead || atomic_exchange(&done, true)) return;
    pthread_t t;
    if (pthread_create(&t, NULL, read_ahead_main, NULL) == 0) pthread_detach(t);
}
