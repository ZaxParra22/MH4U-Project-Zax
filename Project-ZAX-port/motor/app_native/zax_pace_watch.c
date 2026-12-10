// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// Motor Zax: the minute's lines in log.txt (zax_pace.h), on a thread of their own (zax-watch, nice 10): read on the
// presenting thread, /proc/self/maps (thousands of lines the kernel writes out under the process's memory map lock) took
// it a while once a minute.
//   [mem]  the process's memory map entries (against vm.max_map_count), its resident memory and the system's available
//          memory. Entries that keep growing are listed by kind; past 85 % of the most the system allows (and half of
//          that grown since the start), the screens go to the app as pixels from then on (zax_pantallas_sin_compartir):
//          the buffers shared each frame and their sync files were what ran a PowerVR out of entries.
//   [perf] the minute's game frames and FPS, the limit and how its frames were timed; the process's CPU in cores and its
//          five busiest threads (by name: a pool's threads together); the frame threads' CPU time per game frame; major
//          page faults (pages read back from storage: memory short); the thermal status and headroom; each CPU
//          cluster's clock now, its most and the most the system allows it now when that is lower (the phone holding
//          itself back); the battery's temperature; the GPU's clock; the frame intervals; and what the threads' placing
//          has in force.
// Once, the build ids of the app's libraries, the player's code library and the GPU driver's: a crash's
// "libmain.so+<offset>" is then a function of the very build that ran.
//   ZAX_TEST_MAPS_LIMIT=<n>  (a test) n map entries taken as the system's most (MH4U_TEST_MAPS_LIMIT too)
#define _GNU_SOURCE
#include <dirent.h>
#include <dlfcn.h>
#include <fcntl.h>
#include <limits.h>
#include <link.h>
#include <math.h>
#include <pthread.h>
#include <stdatomic.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/resource.h>
#include <time.h>
#include <unistd.h>

#include "zax_registro.h"
#include "zax_pace.h"
#include "zax_heat.h"
#include "zax_pace_internal.h"
#include "zax_sysfs.h"

#define LOG(...) fprintf(stderr, __VA_ARGS__)

extern volatile uint64_t g_zax_cuadros;  // (zax_main.cpp: the game's frames shown)
void zax_pantallas_sin_compartir(void);    // (zax_pantallas.cpp)

int64_t zax_now_ns(void) {
    struct timespec ts;
    clock_gettime(CLOCK_MONOTONIC, &ts);
    return (int64_t)ts.tv_sec * 1000000000ll + ts.tv_nsec;
}

const char *zax_env(const char *name, const char *old_name) {
    const char *v = getenv(name);
    return v || !old_name ? v : getenv(old_name);
}

// ---- the thermal service (API 30, its headroom 31)
typedef struct AThermalManager AThermalManager;
static struct {
    AThermalManager *(*acquire)(void);
    int (*status)(AThermalManager *);
    float (*headroom)(AThermalManager *, int);
    AThermalManager *manager;
} g_thermal;
static pthread_once_t g_thermal_once = PTHREAD_ONCE_INIT;
static void thermal_load(void) {
    void *lib = dlopen("libandroid.so", RTLD_NOW);
    if (!lib) return;
    g_thermal.acquire = (__typeof__(g_thermal.acquire))dlsym(lib, "AThermal_acquireManager");
    g_thermal.status = (__typeof__(g_thermal.status))dlsym(lib, "AThermal_getCurrentThermalStatus");
    g_thermal.headroom = (__typeof__(g_thermal.headroom))dlsym(lib, "AThermal_getThermalHeadroom");
    if (g_thermal.acquire) g_thermal.manager = g_thermal.acquire();
}

int zax_pace_thermal_status(void) {
    pthread_once(&g_thermal_once, thermal_load);
    return g_thermal.manager && g_thermal.status ? g_thermal.status(g_thermal.manager) : -1;
}

static float thermal_headroom(void) {  // (1.0: at the point the phone throttles hard)
    pthread_once(&g_thermal_once, thermal_load);
    return g_thermal.manager && g_thermal.headroom ? g_thermal.headroom(g_thermal.manager, 0) : NAN;
}

float zax_pace_thermal_headroom(int forecast_s) {  // (zax_heat.cpp: the forecast that many seconds on)
    pthread_once(&g_thermal_once, thermal_load);
    return g_thermal.manager && g_thermal.headroom ? g_thermal.headroom(g_thermal.manager, forecast_s) : NAN;
}

float zax_pace_battery_c(void) {  // (the battery's sysfs; NAN: none. 0.4.73: no Java broadcast ever came here)
    // (0.2.0-beta 97) Where the system forbids that folder (the POCO F3's log: one SELinux denial every 2 s for the whole
    // session, each written to the system's log), three failures in a row are the answer: not asked again.
    static int failures = 0;  // (two threads may read it: a lost count only asks once more)
    if (failures >= 3) return NAN;
    long tenths = zax_sys_number("/sys/class/power_supply/battery/temp");
    // (0.0.6) -1 is zax_sys_number's «could not read»: it used to pass the range as -0.1 C, so the count never reached
    // three and the denial went on every 2 s (POCO F3's log again)
    if (tenths != -1 && tenths > -400 && tenths < 1500) {
        failures = 0;
        return (float)tenths / 10.0f;
    }
    ++failures;
    return NAN;
}

// ---- [mem]
typedef struct {
    char name[48];
    long count;
} MapKind;

static int more_first(const void *a, const void *b) {
    const long x = ((const MapKind *)a)->count, y = ((const MapKind *)b)->count;
    return (y > x) - (y < x);
}

// The process's mappings counted by what they map, the `top` kinds with the most (a driver's device file can take tens
// of thousands, the anonymous ones a few thousand)
static void map_kinds(char *out, size_t size, int top) {
    enum { MOST = 96 };
    static MapKind kinds[MOST];  // (the watch's thread only)
    int count = 0;
    long others = 0;
    out[0] = 0;
    FILE *maps = fopen("/proc/self/maps", "re");
    if (maps == NULL) return;
    char line[512];
    while (fgets(line, sizeof line, maps) != NULL) {
        const bool whole = strchr(line, '\n') != NULL;
        int path_at = -1;  // (address perms offset dev inode, then the path when there is one)
        sscanf(line, "%*s %*s %*s %*s %*s %n", &path_at);
        const char *path = path_at > 0 ? line + path_at : "";
        const size_t length = strcspn(path, "\n");
        char what[48];
        snprintf(what, sizeof what, "%.*s", length > 0 ? (int)length : 11, length > 0 ? path : "(anonymous)");
        int k = 0;
        for (; k < count && strcmp(kinds[k].name, what) != 0; k++) {
        }
        if (k == count && count < MOST) {
            memcpy(kinds[count].name, what, sizeof what);
            kinds[count++].count = 0;
        }
        if (k < count) kinds[k].count += 1;
        else others += 1;
        if (!whole)  // (a line longer than the buffer: the rest of it is not another mapping)
            for (int c = fgetc(maps); c != EOF && c != '\n'; c = fgetc(maps)) {
            }
    }
    fclose(maps);
    qsort(kinds, (size_t)count, sizeof kinds[0], more_first);
    size_t used = 0;
    for (int k = 0; k < count && k < top && used < size; k++)
        used += (size_t)snprintf(out + used, size - used, "%s%ld %s", k > 0 ? ", " : "", kinds[k].count, kinds[k].name);
    if (others > 0 && used < size) snprintf(out + used, size - used, " and %ld more of other kinds", others);
}

// The process's mappings against the most the kernel allows (vm.max_map_count): logged each minute, listed by kind once
// they have grown a lot, and past 85 % of the most (and grown by half of that) the screens stop being shared buffers
// and go to the app as pixels: the buffers shared each frame and their sync files were what ran a PowerVR out of them.
static void watch_memory(void) {
    static long most = -1, start_maps = -1, start_rss = -1, valve = -1;
    static bool as_pixels;
    if (most < 0) {
        most = zax_sys_number("/proc/sys/vm/max_map_count");  // (apps may not read it: the kernel's default is 65530)
        if (most < 0) most = 0;
        const char *test = zax_env("ZAX_TEST_MAPS_LIMIT", "MH4U_TEST_MAPS_LIMIT");
        const long asked = test != NULL ? atol(test) : 0;
        valve = asked > 0 ? asked : (most > 0 ? most : 65530) / 100 * 85;
    }
    const long maps = zax_sys_lines("/proc/self/maps");
    const long rss_kb = zax_sys_field("/proc/self/status", "VmRSS"), free_kb = zax_sys_field("/proc/meminfo", "MemAvailable");
    if (start_maps < 0) {
        start_maps = maps;
        start_rss = rss_kb;
    }
    const long grown = maps - start_maps;
    char of_most[32] = "";
    if (most > 0) snprintf(of_most, sizeof of_most, " of %ld", most);
    const bool tracking = zax_seguimiento() != 0;  // (0.0.6: the lines only with the tracking on)
    if (tracking)
        LOG("[mem] %ld map entries%s (%+ld since the start), resident %ld MB (%+ld), the system's available %ld MB\n", maps,
            of_most, grown, rss_kb / 1024, (rss_kb - start_rss) / 1024, free_kb / 1024);
    const long list_past = valve / 4 < 10000 ? valve / 4 : 10000;
    if (tracking && grown > list_past) {
        char biggest[512];  // (the four kinds with the most entries)
        map_kinds(biggest, sizeof biggest, 4);
        LOG("[mem] who has the most mappings: %s\n", biggest);
    }
    if (as_pixels || maps <= valve || grown <= valve / 2) return;
    as_pixels = true;
    LOG("[mem] %ld map entries, still growing: from now on the screens reach the app as pixels\n", maps);
    zax_pantallas_sin_compartir();
}

// ---- [perf]
// A /proc stat file ("pid (comm) state ppid ..."): comm (15 bytes at most), utime + stime, majflt. The fields are counted
// from the last ')', as comm may hold spaces and parentheses of its own.
static bool stat_of(const char *path, char name[16], unsigned long long *ticks, unsigned long long *majflt) {
    char text[512];
    if (zax_sys_text(path, text, sizeof text) <= 0) return false;
    const char *comm = strchr(text, '(');
    char *after = strrchr(text, ')');
    if (comm == NULL || after == NULL || after < comm) return false;
    const int comm_len = (int)(after - comm - 1);
    snprintf(name, 16, "%.*s", comm_len < 15 ? comm_len : 15, comm + 1);
    enum { STATE, MAJFLT = 12 - 3, UTIME = 14 - 3, STIME = 15 - 3, WANTED };  // (field numbers as proc(5) gives them)
    unsigned long long field[WANTED] = {0};
    int got = 0;
    char *rest = NULL;
    for (char *word = strtok_r(after + 1, " ", &rest); word != NULL && got < WANTED; word = strtok_r(NULL, " ", &rest)) {
        field[got] = got == STATE ? 0 : strtoull(word, NULL, 10);  // (the state is a letter)
        got++;
    }
    if (got < WANTED) return false;
    *ticks = field[UTIME] + field[STIME];
    if (majflt != NULL) *majflt = field[MAJFLT];
    return true;
}

// A devfreq device that is a GPU's clock (not its memory bus)
static bool gpu_device(const char *name) {
    static const char *const gpus[] = {"mali", "gpu", "g3d", "kgsl", "pvr"}, *const buses[] = {"bw", "bus"};
    bool gpu = false;
    for (size_t i = 0; i < sizeof gpus / sizeof gpus[0]; i++) gpu = gpu || strstr(name, gpus[i]) != NULL;
    for (size_t i = 0; i < sizeof buses / sizeof buses[0]; i++) gpu = gpu && strstr(name, buses[i]) == NULL;
    return gpu;
}

// Where this phone tells its GPU's clock, and how many of it make a MHz: Adreno's kgsl (Hz), the kernel's gpu_clock
// (MHz), MediaTek's GED (KHz), a Mali's misc device (Hz), else the first devfreq device that is a GPU (Hz)
static bool gpu_source(char *path, size_t size, long *per_mhz) {
    static const struct {
        const char *path;
        long per_mhz;
    } known[] = {{"/sys/class/kgsl/kgsl-3d0/gpuclk", 1000000},
                 {"/sys/kernel/gpu/gpu_clock", 1},
                 {"/sys/kernel/ged/hal/current_freqency", 1000},
                 {"/sys/class/misc/mali0/device/cur_freq", 1000000}};
    for (size_t i = 0; i < sizeof known / sizeof known[0]; i++)
        if (zax_sys_number(known[i].path) > 0) {
            snprintf(path, size, "%s", known[i].path);
            *per_mhz = known[i].per_mhz;
            return true;
        }
    DIR *devfreq = opendir("/sys/class/devfreq");
    bool found = false;
    for (struct dirent *e; !found && devfreq != NULL && (e = readdir(devfreq)) != NULL;) {
        if (!gpu_device(e->d_name)) continue;
        snprintf(path, size, "/sys/class/devfreq/%s/cur_freq", e->d_name);
        found = zax_sys_number(path) > 0;
    }
    if (devfreq != NULL) closedir(devfreq);
    *per_mhz = 1000000;
    return found;
}

// The GPU's clock in MHz; -1 when no source here can be read (looked for again every tenth minute, else kept)
static long gpu_mhz(void) {
    static char path[320];  // (a devfreq device's name may be long)
    static long per_mhz;
    static bool known;
    static int wait_minutes;
    if (!known) {
        if (wait_minutes > 0) {
            wait_minutes--;
            return -1;
        }
        known = gpu_source(path, sizeof path, &per_mhz);
        if (!known) {
            wait_minutes = 9;
            return -1;
        }
    }
    const long value = zax_sys_number(path);
    return value > 0 ? value / per_mhz : -1;
}

// (135, after a Samsung's log: the system held every core at 0.85 GHz of 1.8-2.0, and the game at a 60 FPS limit ran
// at 20) The lowest share of its most clock the system lets any cluster run at now (1: none held; 0: not known)
static double cpu_cap_share(void) {
    int n = (int)sysconf(_SC_NPROCESSORS_CONF);
    if (n > 32) n = 32;
    double lowest = 1.0;
    bool any = false;
    for (int c = 0; c < n; c++) {
        char path[96];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpufreq/cpuinfo_max_freq", c);
        const long most = zax_sys_number(path);
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpufreq/scaling_max_freq", c);
        const long allowed = zax_sys_number(path);
        if (most > 0 && allowed > 0) {
            const double share = (double)allowed / (double)most;
            if (share < lowest) lowest = share;
            any = true;
        }
    }
    return any ? lowest : 0.0;
}
void zax_aviso_cpu_limitada(double share, double fps, double limit);  // (zax_capa.cpp: once a session)

// "CPU 0-3 1.32/1.80 GHz, 4-6 2.02/2.21, 7 2.40/2.42 (held at 1.92)": the cores by cluster (the same most), each
// cluster's fastest core now and the cluster's most; the most the system allows now when that is lower
static void cpu_clusters(char *out, size_t size) {
    int n = (int)sysconf(_SC_NPROCESSORS_CONF);
    if (n > 32) n = 32;
    long most[32], now[32], allowed[32];
    for (int c = 0; c < n; c++) {
        char path[96];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpufreq/cpuinfo_max_freq", c);
        most[c] = zax_sys_number(path);
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpufreq/scaling_cur_freq", c);
        now[c] = zax_sys_number(path);
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpufreq/scaling_max_freq", c);
        allowed[c] = zax_sys_number(path);
    }
    size_t o = 0;
    out[0] = 0;
    for (int c = 0; c < n && o < size;) {
        int e = c;
        while (e + 1 < n && most[e + 1] == most[c]) e++;
        long fastest = -1, cap = -1;
        for (int k = c; k <= e; k++) {
            if (now[k] > fastest) fastest = now[k];
            if (allowed[k] > cap) cap = allowed[k];
        }
        if (most[c] > 0 && fastest > 0) {
            char cores[16];
            if (e > c) snprintf(cores, sizeof cores, "%d-%d", c, e);
            else snprintf(cores, sizeof cores, "%d", c);
            o += (size_t)snprintf(out + o, size - o, "%s%s %.2f/%.2f%s", o ? ", " : "CPU ", cores, fastest / 1e6, most[c] / 1e6,
                                  o ? "" : " GHz");
            if (cap > 0 && cap < most[c] * 98 / 100 && o < size)
                o += (size_t)snprintf(out + o, size - o, " (held at %.2f)", cap / 1e6);
        }
        c = e + 1;
    }
    if (!o) snprintf(out, size, "CPU clocks ?");
}

// "; limit L FPS: the game on every VBlank, each picture shown when ready"
static void limit_state(char *out, size_t size) {
    const int vblanks = zax_present_game_vblanks(), vsyncs = zax_present_vsyncs();
    char game[48] = "the game at its own pace", shown[48] = "nothing on screen yet";
    if (vblanks > 1) snprintf(game, sizeof game, "a game frame each %d VBlanks", vblanks);
    else if (vblanks == 1) snprintf(game, sizeof game, "a game frame every VBlank");
    if (vsyncs > 1) snprintf(shown, sizeof shown, "%d vsyncs a frame on screen", vsyncs);
    else if (vsyncs == 1) snprintf(shown, sizeof shown, "on screen as soon as ready");
    snprintf(out, size, "; limit %.0f FPS: %s, %s", zax_pace_fps(), game, shown);
}

#define TASKS 192
typedef struct { int32_t tid; unsigned long long ticks; } Task;

static void watch_minute(void) {
    static Task before[TASKS];
    static int nbefore = -1;  // (-1: the first call only takes the counts)
    static int64_t at;
    static uint64_t frames_before;
    static unsigned long long ticks_before, faults_before;
    const int64_t now = zax_now_ns();
    const uint64_t frames = g_zax_cuadros;
    char name[16];
    unsigned long long ticks = 0, faults = 0;
    if (!stat_of("/proc/self/stat", name, &ticks, &faults)) return;
    static Task tasks[TASKS];
    static struct { char name[16]; unsigned long long ticks; int threads; } named[TASKS];
    int n = 0, names = 0;
    const pid_t role_tid[ZAX_PACE_ROLES] = {zax_threads_tid(ZAX_PACE_GAME), zax_threads_tid(ZAX_PACE_RENDER),
                                            zax_threads_tid(ZAX_PACE_PRESENT)};
    unsigned long long role_ticks[ZAX_PACE_ROLES] = {0};
    DIR *dir = opendir("/proc/self/task");
    if (!dir) return;
    for (struct dirent *e; (e = readdir(dir)) != NULL && n < TASKS;) {
        char *rest = NULL;
        const long id = strtol(e->d_name, &rest, 10);
        if (id <= 0 || *rest != 0) continue;  // (".", "..": not threads)
        char stat_path[64];
        snprintf(stat_path, sizeof stat_path, "/proc/self/task/%ld/stat", id);
        unsigned long long t = 0;
        if (!stat_of(stat_path, name, &t, NULL)) continue;
        tasks[n].tid = (int32_t)id;
        tasks[n].ticks = t;
        unsigned long long was = 0;  // (a thread new since the last minute: all its time is this minute's)
        for (int i = 0; i < nbefore; i++)
            if (before[i].tid == tasks[n].tid) {
                was = before[i].ticks;
                break;
            }
        const int32_t tid = tasks[n].tid;
        ++n;
        if (nbefore < 0 || t <= was) continue;
        for (int r = 0; r < ZAX_PACE_ROLES; r++)
            if (role_tid[r] == tid) role_ticks[r] = t - was;
        int k = 0;
        while (k < names && strcmp(named[k].name, name)) k++;
        if (k == names) {
            memcpy(named[k].name, name, sizeof name);
            named[k].ticks = 0;
            named[k].threads = 0;
            names++;
        }
        named[k].ticks += t - was;
        named[k].threads++;
    }
    closedir(dir);
    if (nbefore >= 0 && now > at) {
        const double secs = (double)(now - at) / 1e9, hz = (double)sysconf(_SC_CLK_TCK);
        const uint64_t shown = frames - frames_before;
        char line[640], limit[128];
        limit_state(limit, sizeof limit);
        int len = snprintf(line, sizeof line, "[perf] %.0f s: %llu of the game's frames on screen (%.1f FPS%s); %.2f cores busy",
                           secs, (unsigned long long)shown, (double)shown / secs, limit, (double)(ticks - ticks_before) / hz / secs);
        for (int k = 0; k < 5 && len < (int)sizeof line - 48; k++) {
            int best = -1;
            for (int i = 0; i < names; i++)
                if (named[i].threads > 0 && (best < 0 || named[i].ticks > named[best].ticks)) best = i;
            if (best < 0 || named[best].ticks / hz / secs < 0.01) break;
            char count[16] = "";
            if (named[best].threads > 1) snprintf(count, sizeof count, " x%d", named[best].threads);
            len += snprintf(line + len, sizeof line - (size_t)len, "%s %s%s %.2f", k ? "," : ":", named[best].name, count,
                            named[best].ticks / hz / secs);
            named[best].threads = 0;
        }
        if (shown > 0 && len < (int)sizeof line - 80) {
            static const char *const roles[ZAX_PACE_ROLES] = {"game", "render", "present"};
            bool any = false;
            for (int r = 0; r < ZAX_PACE_ROLES && len < (int)sizeof line - 40; r++) {
                if (!role_tid[r]) continue;
                bool dup = false;
                for (int q = 0; q < r; q++) dup |= role_tid[q] == role_tid[r];
                if (dup) continue;
                len += snprintf(line + len, sizeof line - (size_t)len, "%s %s %.1f", any ? "," : "; CPU a frame:", roles[r],
                                role_ticks[r] / hz * 1e3 / (double)shown);
                any = true;
            }
            if (any && len < (int)sizeof line - 4) len += snprintf(line + len, sizeof line - (size_t)len, " ms");
        }
        char thermal[96] = "", clusters[200], battery[32], gpu[32], intervals[160], placing[200];
        const int status = zax_pace_thermal_status();
        if (status >= 0) {
            const float h = thermal_headroom();
            if (isnan(h)) snprintf(thermal, sizeof thermal, "; thermal status %d", status);
            else snprintf(thermal, sizeof thermal, "; thermal status %d, headroom %.2f", status, h);
        }
        cpu_clusters(clusters, sizeof clusters);
        {  // (135) every core held under 60 % of its clock two minutes running, and the game short of its limit: say it
            static int held_minutes;
            const double share = cpu_cap_share();
            const double fps = (double)shown / secs, set = zax_pace_fps();
            const double target = set >= 15 && set <= 240 ? set : 30;  // (the game's own pace, or no limit: its 30)
            held_minutes = share > 0 && share < 0.6 && shown > 0 && fps < target * 0.9 ? held_minutes + 1 : 0;
            if (held_minutes == 2) zax_aviso_cpu_limitada(share, fps, target);
        }
        const float battery_c = zax_pace_battery_c();
        if (!isnan(battery_c)) snprintf(battery, sizeof battery, "battery %.1f C", battery_c);
        else snprintf(battery, sizeof battery, "battery ? C");
        const long mhz = gpu_mhz();
        if (mhz > 0) snprintf(gpu, sizeof gpu, "GPU %ld MHz", mhz);
        else snprintf(gpu, sizeof gpu, "GPU ? MHz");
        zax_registro_minuto(intervals, sizeof intervals);
        zax_threads_describe(placing, sizeof placing);
        char heat[128];
        zax_heat_describe(heat, sizeof heat);
        LOG("%s; %llu major page faults%s; %s; %s; %s; %s; %s; %s (at %s)\n", line, faults - faults_before, thermal, clusters,
            battery, gpu, intervals[0] ? intervals : "no intervals measured", placing, heat, zax_reloj());
    }
    memcpy(before, tasks, sizeof(Task) * (size_t)n);
    nbefore = n;
    at = now;
    frames_before = frames;
    ticks_before = ticks;
    faults_before = faults;
}

// ---- the build ids, once
typedef struct {
    char *line;
    int used, size;
} Ids;

// The libraries whose ids are worth a line: the app's, the player's code library and the GPU driver's
static bool worth_an_id(const char *base) {
    static const char *const ours[] = {"libmain.so", "libSDL3.so"}, *const code[] = {"mh4u_code", "_code_native"},
                             *const gpu[] = {"vulkan", "GLES", "adreno", "mali", "pvr", "usc", "glnext", "mesa"};
    for (size_t i = 0; i < sizeof ours / sizeof ours[0]; i++)
        if (strcmp(base, ours[i]) == 0) return true;
    for (size_t i = 0; i < sizeof code / sizeof code[0]; i++)
        if (strstr(base, code[i]) != NULL) return true;
    for (size_t i = 0; i < sizeof gpu / sizeof gpu[0]; i++)
        if (strstr(base, gpu[i]) != NULL) return true;
    return false;
}

// The GNU build id among a PT_NOTE segment's notes (each a header, then its owner's name and its data, both padded to
// 4 bytes); its length in *len, NULL when the segment has none
static const unsigned char *gnu_build_id(const unsigned char *notes, size_t bytes, unsigned *len) {
    size_t at = 0;
    while (at + sizeof(ElfW(Nhdr)) <= bytes) {
        ElfW(Nhdr) note;
        memcpy(&note, notes + at, sizeof note);
        const size_t owner = at + sizeof note, data = owner + ((note.n_namesz + 3u) & ~3u);
        if (data + note.n_descsz > bytes) return NULL;
        if (note.n_type == NT_GNU_BUILD_ID && note.n_namesz == 4 && memcmp(notes + owner, "GNU", 4) == 0) {
            *len = note.n_descsz;
            return notes + data;
        }
        at = data + ((note.n_descsz + 3u) & ~3u);
    }
    return NULL;
}

static int build_id_of(struct dl_phdr_info *info, size_t size, void *data) {
    (void)size;
    Ids *ids = data;
    const char *path = info->dlpi_name, *slash = path != NULL ? strrchr(path, '/') : NULL;
    const char *base = slash != NULL ? slash + 1 : path;
    if (base == NULL || base[0] == 0 || !worth_an_id(base) || ids->used > ids->size - 120) return 0;
    for (int i = 0; i < info->dlpi_phnum; i++) {
        const ElfW(Phdr) *segment = &info->dlpi_phdr[i];
        if (segment->p_type != PT_NOTE) continue;
        unsigned len = 0;
        const unsigned char *id = gnu_build_id((const unsigned char *)(uintptr_t)(info->dlpi_addr + segment->p_vaddr),
                                               segment->p_memsz, &len);
        if (id == NULL) continue;
        ids->used += snprintf(ids->line + ids->used, (size_t)(ids->size - ids->used), "%s %s ", ids->used > 18 ? "," : "", base);
        for (unsigned k = 0; k < len && k < 20 && ids->used < ids->size - 3; k++)
            ids->used += snprintf(ids->line + ids->used, (size_t)(ids->size - ids->used), "%02x", id[k]);
        return 0;
    }
    return 0;
}

static void *watch_main(void *arg) {
    (void)arg;
    pthread_setname_np(pthread_self(), "zax-watch");
    setpriority(PRIO_PROCESS, (id_t)gettid(), 10);
    for (bool ids = false;; ids = true) {
        watch_memory();  // (the memory valve: always; its lines only with the tracking on)
        zax_registro_tope();  // (log.txt kept under 32 MB: zax_registro.h)
        if (!zax_seguimiento()) { sleep(60); continue; }  // (0.0.6, the public build: no minute lines, no build ids)
        watch_minute();
        if (!ids) {
            char line[1500];
            Ids ids = {line, 0, (int)sizeof line};
            ids.used = snprintf(line, sizeof line, "[app] build ids:");
            dl_iterate_phdr(build_id_of, &ids);
            LOG("%s\n", line);
        }
        sleep(60);
    }
    return NULL;
}

void zax_watch_start(void) {
    pthread_t t;
    if (pthread_create(&t, NULL, watch_main, NULL) == 0) pthread_detach(t);
}
