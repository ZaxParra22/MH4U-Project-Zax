// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// Motor Zax: the threads a frame rests on (zax_pace.h). Each says what it carries (zax_pace_thread): the game's thread
// (the guest's code), the runtime's renderer, the app's presenting loop. Three things keep them going:
//   priority  from the game's first picture on, a thread of its own (zax-place, nice 10; every 5 s and as soon as the app
//             is back in the foreground, when Android has given the threads its defaults again) sets the game's and the
//             renderer's threads at nice -10 (what Android gives the top app's RenderThread), the presenting loop at -8,
//             the runtime's preemption timer (mh4n-timer) and the vsync thread (zax-vsync) at -10 with them (the guest's
//             preemption must not wait behind its own thread), and any runtime worker (mh4n-*) that took a frame
//             thread's priority back to 0 (it would compete with the frame).
//   cores     on a SoC with small cores (by the scheduler's cpu_capacity, under half the largest; else by the cores'
//             parts: Cortex-A35, A53, A55, A510, A520), the frame threads on the other cores alone, while the system gives
//             no performance session (with one, the system chooses: that is what the session is for). Both on the small
//             cores was half of a Moto g06's frames at 60. The presenting loop joins them when there are three such cores
//             or more; with two, the two frame threads have them.
//   session   the system's performance hint session (ADPF, Android 13+): the three threads in one session, its target 70 %
//             of the frame period at the frame rate (zax_pace_set_fps), each frame's work reported: the busiest thread's
//             CPU time since the last present. The system then raises the clocks as the frames need them, rather than its
//             load tracking winding them down in every frame's waits. With every frame easy for a while (under half the
//             period), power efficiency on (Android 15); off as soon as they tighten.
//   ZAX_NICE=0          no priorities set
//   ZAX_CORES=0         no cores chosen; =2: and the app's other threads on the small cores
//   ZAX_ADPF=0          no session; ZAX_ADPF_TARGET=<pct> the target's share of the period (25-400)
//   ZAX_ADPF_EFFICIENT=0  power efficiency never on
//   ZAX_PACE_LOG=1      (a test aid) every 2 s: the frames, the work reported per frame (average, most), each frame
//                       thread's CPU time per frame (average / most), the target, the thermal status and headroom; with or
//                       without a session
//   ZAX_ADPF_RENEW=<s>  (a test aid, 5 s or more) the same target sent to the session again that often: a phone whose big
//                       cores stayed held at half their clock until the app lost the focus and got it back
// (the older names MH4N_PERF_NICE, MH4N_PERF_AFFINITY, MH4U_ADPF, MH4U_ADPF_TARGET, MH4U_ADPF_EFFICIENT, MH4U_ADPF_LOG and
// MH4U_ADPF_RENEW are read too)
#define _GNU_SOURCE
#include <android/api-level.h>
#include <dirent.h>
#include <dlfcn.h>
#include <errno.h>
#include <fcntl.h>
#include <pthread.h>
#include <sched.h>
#include <stdatomic.h>
#include <stdbool.h>
#include <stdint.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/resource.h>
#include <time.h>
#include <unistd.h>

#include "zax_device.h"
#include "zax_pace.h"
#include "zax_pace_internal.h"
#include "zax_sysfs.h"

#define LOG(...) fprintf(stderr, __VA_ARGS__)

// A thread of ours that nobody joins: made, then let go (false when it could not be made)
static bool start_detached(void *(*body)(void *)) {
    pthread_t thread;
    if (pthread_create(&thread, NULL, body, NULL) != 0) return false;
    pthread_detach(thread);
    return true;
}
#define MS 1000000LL

#define NICE_FRAME (-10)
#define NICE_PRESENT (-8)
#define PLACE_EVERY_S 5
#define PLACE_LOGS 40  // changes logged after the first pass, at most

// ---- the frame rate the frames are timed for
static _Atomic float g_fps = 60.0f;
void zax_pace_set_fps(float fps) {
    if (fps > 0) atomic_store(&g_fps, fps);
}
float zax_pace_fps(void) { return atomic_load(&g_fps); }

// ---- the threads
#define TRACKED 8
typedef struct {
    pid_t tid;
    clockid_t clock;  // its CPU time
    bool gone;        // (the presenting thread's) its clock stopped answering: the thread ended
    uint64_t cpu;     // (the presenting thread's) its CPU time at the last present
} Tracked;
static Tracked g_tracked[TRACKED];
static _Atomic int g_ntracked;  // entries complete below it
static _Atomic pid_t g_role_tid[ZAX_PACE_ROLES];
static _Atomic unsigned g_roles_seen;
static _Atomic unsigned g_role_changes;  // one more each time a role's thread is a new one
static pthread_mutex_t g_mu = PTHREAD_MUTEX_INITIALIZER;
static __thread unsigned t_roles;  // the roles the calling thread has said

void zax_pace_thread(int role) {
    if (role < 0 || role >= ZAX_PACE_ROLES) return;
    const unsigned bit = 1u << role;
    if (t_roles & bit) return;
    t_roles |= bit;
    const pid_t tid = gettid();
    pthread_mutex_lock(&g_mu);
    const int n = atomic_load_explicit(&g_ntracked, memory_order_relaxed);
    int i = 0;
    while (i < n && g_tracked[i].tid != tid) i++;
    if (i == n && n < TRACKED && pthread_getcpuclockid(pthread_self(), &g_tracked[n].clock) == 0) {
        g_tracked[n].tid = tid;
        g_tracked[n].gone = false;
        g_tracked[n].cpu = 0;
        atomic_store_explicit(&g_ntracked, n + 1, memory_order_release);
    }
    if (atomic_exchange(&g_role_tid[role], tid) != tid) atomic_fetch_add(&g_role_changes, 1);
    atomic_fetch_or(&g_roles_seen, bit);
    pthread_mutex_unlock(&g_mu);
}

pid_t zax_threads_tid(int role) { return role >= 0 && role < ZAX_PACE_ROLES ? atomic_load(&g_role_tid[role]) : 0; }

static Tracked *tracked_of(pid_t tid) {
    const int n = atomic_load_explicit(&g_ntracked, memory_order_acquire);
    for (int i = 0; i < n; i++)
        if (g_tracked[i].tid == tid) return &g_tracked[i];
    return NULL;
}

// The roles' threads now, each once: their tids into `tids` (at most ZAX_PACE_ROLES), "game 1234, render 1240" into list
static int frame_threads(int32_t *tids, char *list, size_t size) {
    static const char *const names[ZAX_PACE_ROLES] = {"game", "render", "present"};
    int k = 0;
    size_t o = 0;
    if (list) list[0] = 0;
    for (int r = 0; r < ZAX_PACE_ROLES; r++) {
        const pid_t tid = atomic_load(&g_role_tid[r]);
        if (!tid) continue;
        Tracked *t = tracked_of(tid);
        if (t && t->gone) continue;
        bool dup = false;
        for (int j = 0; j < k; j++) dup |= tids[j] == tid;
        if (list && o < size) o += (size_t)snprintf(list + o, size - o, "%s%s %d", o ? ", " : "", names[r], (int)tid);
        if (!dup) tids[k++] = tid;
    }
    return k;
}

// ---- the system's performance session (looked up at run time: API 33, the app starts at 28)
typedef struct APerformanceHintManager PerfManager;
typedef struct APerformanceHintSession PerfSession;
static struct {
    PerfManager *(*manager)(void);
    PerfSession *(*create)(PerfManager *, const int32_t *, size_t, int64_t);
    int64_t (*rate)(PerfManager *);
    int (*target)(PerfSession *, int64_t);
    int (*report)(PerfSession *, int64_t);
    int (*set_threads)(PerfSession *, const pid_t *, size_t);  // (API 34)
    int (*efficient)(PerfSession *, bool);                     // (API 35)
} g_api;
static pthread_once_t g_api_once = PTHREAD_ONCE_INIT;
static void load_api(void) {
    void *lib = dlopen("libandroid.so", RTLD_NOW);
    if (!lib) return;
#define ZAX_SYM(field, name) g_api.field = (__typeof__(g_api.field))dlsym(lib, name)
    ZAX_SYM(manager, "APerformanceHint_getManager");
    ZAX_SYM(create, "APerformanceHint_createSession");
    ZAX_SYM(rate, "APerformanceHint_getPreferredUpdateRateNanos");
    ZAX_SYM(target, "APerformanceHint_updateTargetWorkDuration");
    ZAX_SYM(report, "APerformanceHint_reportActualWorkDuration");
    ZAX_SYM(set_threads, "APerformanceHint_setThreads");
    ZAX_SYM(efficient, "APerformanceHint_setPreferPowerEfficiency");
#undef ZAX_SYM
}

enum { SESSION_NOT_YET, SESSION_MAKING, SESSION_MADE, SESSION_NONE };
static _Atomic int g_session_state;
static _Atomic(PerfSession *) g_session;
static _Atomic int64_t g_target;  // the target in force (ns)
static int g_pct = 70;
static unsigned g_session_changes;  // (the presenting thread's) g_role_changes when the session's threads were set
static struct { int n; int32_t tids[ZAX_PACE_ROLES]; char list[96]; int64_t target; } g_make;

static void poke_placing(void);

static int64_t target_for(float fps) {
    if (!(fps >= 1.0f)) fps = 60.0f;
    return (int64_t)(1e9 / fps * g_pct / 100.0);
}

static void *make_session(void *arg) {
    (void)arg;
    pthread_once(&g_api_once, load_api);
    PerfManager *m = NULL;
    if (!g_api.manager || !g_api.create || !g_api.target || !g_api.report) {
        const int api = android_get_device_api_level();
        LOG("[perf] no performance session: %s (Android API %d)\n",
            api < 33 ? "sessions start at API 33" : "the system has no performance hint functions", api);
    } else if (!(m = g_api.manager())) {
        LOG("[perf] no performance session: the system gives no hint manager\n");
    } else {
        PerfSession *s = g_api.create(m, g_make.tids, (size_t)g_make.n, g_make.target);
        if (s) {
            if (g_api.efficient) g_api.efficient(s, false);
            LOG("[perf] performance session: %s, target %.2f ms\n", g_make.list, g_make.target / 1e6);
            atomic_store(&g_target, g_make.target);
            atomic_store_explicit(&g_session, s, memory_order_release);
            atomic_store(&g_session_state, SESSION_MADE);
            poke_placing();  // (the cores are the system's to choose now)
            return NULL;
        }
        LOG("[perf] no performance session for %s (Android API %d, the phone's preferred update rate %lld ns; -1: it has "
            "none)\n", g_make.list, android_get_device_api_level(), g_api.rate ? (long long)g_api.rate(m) : 0ll);
    }
    atomic_store(&g_session_state, SESSION_NONE);
    return NULL;
}

static void maybe_make_session(void) {
    const unsigned need = 1u << ZAX_PACE_GAME | 1u << ZAX_PACE_PRESENT;
    if ((atomic_load(&g_roles_seen) & need) != need) return;  // (the game's thread is not running yet)
    const char *off = zax_env("ZAX_ADPF", "MH4U_ADPF");
    if (off && !strcmp(off, "0")) {
        LOG("[perf] no performance session (ADPF=0)\n");
        atomic_store(&g_session_state, SESSION_NONE);
        return;
    }
    const char *pct = zax_env("ZAX_ADPF_TARGET", "MH4U_ADPF_TARGET");
    if (pct && atoi(pct) > 0) g_pct = atoi(pct) < 25 ? 25 : atoi(pct) > 400 ? 400 : atoi(pct);
    g_make.n = frame_threads(g_make.tids, g_make.list, sizeof g_make.list);
    g_make.target = target_for(zax_pace_fps());
    g_session_changes = atomic_load(&g_role_changes);
    atomic_store(&g_session_state, SESSION_MAKING);
    if (!start_detached(make_session)) atomic_store(&g_session_state, SESSION_NONE);  // (its binder calls: off this thread)
}

// A role's thread is a new one (the renderer came after the session, the game's thread started again): the session's
// threads set again (API 34; below it, it keeps those it has)
static void regroup(PerfSession *s) {
    static bool stuck;
    if (stuck) return;
    int32_t tids[ZAX_PACE_ROLES];
    char list[96];
    const int n = frame_threads(tids, list, sizeof list);
    const int r = g_api.set_threads && n ? g_api.set_threads(s, (const pid_t *)tids, (size_t)n) : -1;
    if (r) {
        stuck = true;
        LOG("[perf] the performance session keeps its threads (%s not taken: %s)\n", list,
            g_api.set_threads ? "refused" : "no setThreads before API 34");
    } else {
        LOG("[perf] performance session: %s\n", list);
    }
}

// The frame's work for the session: the busiest frame thread's CPU time since the last present; each role's thread's
// into per_role (when given)
static int64_t frame_work(int64_t per_role[ZAX_PACE_ROLES]) {
    int32_t tids[ZAX_PACE_ROLES];
    const int n = frame_threads(tids, NULL, 0);
    int64_t work = 0;
    if (per_role)
        for (int r = 0; r < ZAX_PACE_ROLES; r++) per_role[r] = 0;
    for (int i = 0; i < n; i++) {
        Tracked *t = tracked_of(tids[i]);
        if (!t || t->gone) continue;
        struct timespec ts;
        if (clock_gettime(t->clock, &ts) != 0) {
            t->gone = true;
            atomic_fetch_add(&g_role_changes, 1);  // (it ended: the session leaves it)
            continue;
        }
        const uint64_t c = (uint64_t)ts.tv_sec * 1000000000ull + (uint64_t)ts.tv_nsec;
        const int64_t d = t->cpu ? (int64_t)(c - t->cpu) : 0;
        t->cpu = c;
        if (d > work) work = d;
        if (per_role)
            for (int r = 0; r < ZAX_PACE_ROLES; r++)
                if (zax_threads_tid(r) == tids[i]) per_role[r] = d;
    }
    return work;
}

// ---- the test aids
static int g_log = -1, g_renew = -1;  // ZAX_PACE_LOG; ZAX_ADPF_RENEW's seconds (0: off)

static void read_aids(void) {
    const char *v = zax_env("ZAX_PACE_LOG", "MH4U_ADPF_LOG");
    g_log = v && *v && strcmp(v, "0") != 0;
    v = zax_env("ZAX_ADPF_RENEW", "MH4U_ADPF_RENEW");
    g_renew = v ? atoi(v) : 0;
    g_renew = g_renew <= 0 ? 0 : g_renew < 5 ? 5 : g_renew;
    if (g_renew) LOG("[perf] ADPF_RENEW=%d: the session's target sent again every %d s (a test)\n", g_renew, g_renew);
}

// Every 2 s with ZAX_PACE_LOG: the frames, the work, each role's CPU time per frame, the target, the phone's heat
static void log_frames(int64_t work, const int64_t per_role[ZAX_PACE_ROLES], bool session) {
    static const char *const names[ZAX_PACE_ROLES] = {"game", "render", "present"};
    static int64_t since, frames, sum, most, role_sum[ZAX_PACE_ROLES], role_most[ZAX_PACE_ROLES];
    const int64_t now = zax_now_ns();
    if (!since) since = now;
    frames++, sum += work;
    if (work > most) most = work;
    for (int r = 0; r < ZAX_PACE_ROLES; r++) {
        role_sum[r] += per_role[r];
        if (per_role[r] > role_most[r]) role_most[r] = per_role[r];
    }
    if (now - since < 2000 * MS) return;
    char line[512];
    int o = snprintf(line, sizeof line, "[perf] 2 s: %lld frames, work %.2f ms average, %.2f most, target %.2f ms%s |",
                     (long long)frames, sum / 1e6 / frames, most / 1e6, (session ? atomic_load(&g_target) : target_for(zax_pace_fps())) / 1e6,
                     session ? "" : " (no session)");
    for (int r = 0; r < ZAX_PACE_ROLES && o < (int)sizeof line - 60; r++) {
        if (!zax_threads_tid(r)) continue;
        o += snprintf(line + o, sizeof line - (size_t)o, " %s %.2f/%.2f", names[r], role_sum[r] / 1e6 / frames, role_most[r] / 1e6);
        role_sum[r] = role_most[r] = 0;
    }
    const int status = zax_pace_thermal_status();
    if (status >= 0 && o < (int)sizeof line - 40) snprintf(line + o, sizeof line - (size_t)o, " | thermal status %d", status);
    LOG("%s\n", line);
    since = now, frames = sum = most = 0;
}

static void renew(PerfSession *s) {
    static int64_t last;
    static unsigned sent;
    if (!g_renew || !s) return;
    const int64_t now = zax_now_ns();
    if (!last) last = now;
    if (now - last < (int64_t)g_renew * 1000 * MS) return;
    last = now;
    const int64_t target = atomic_load(&g_target);
    const int r = g_api.target(s, target);
    if (r || ++sent <= 3 || sent % 20 == 0)
        LOG("[perf] the session's target %.2f ms sent again (%u times)%s\n", target / 1e6, sent, r ? ": not taken" : "");
}

// Power efficiency (API 35), as the frames need: on after `need` runs of 60 easy frames in a row (each under half the
// period, the longest under 80 % of it), off at once when they tighten (over 70 % on average, or one over the period); on
// for less than a minute, the next time waits twice as many runs (a phone fast enough on its big cores and not on its
// efficient ones went back and forth all the time otherwise)
static void follow_efficiency(PerfSession *s, int64_t work) {
    static int off = -1, frames, easy, need = 5;
    static int64_t sum, longest, on_since;
    static bool on;
    if (off < 0) {
        // (137, Zax: «que el sistema no frene nada») the power efficiency is never asked for unless ZAX_ADPF_EFFICIENT=1:
        // with it the system ran the frame threads on the slower cores whenever the frames looked easy
        const char *e = zax_env("ZAX_ADPF_EFFICIENT", "MH4U_ADPF_EFFICIENT");
        off = !g_api.efficient || !(e && !strcmp(e, "1"));
    }
    if (off) return;
    sum += work;
    if (work > longest) longest = work;
    if (++frames < 60) return;
    const int64_t avg = sum / frames, period = atomic_load(&g_target) * 100 / g_pct;
    const bool tight = avg > period * 7 / 10 || longest > period;
    easy = avg < period / 2 && longest < period * 8 / 10 ? easy + 1 : 0;
    frames = 0, sum = longest = 0;
    const bool want = !tight && (on || easy >= need);
    if (want == on) return;
    on = want;
    g_api.efficient(s, want);
    const int64_t now = zax_now_ns();
    if (want) {
        on_since = now, easy = 0;
    } else {
        need = now - on_since < 60000 * MS ? (need * 2 > 80 ? 80 : need * 2) : 5;
    }
    LOG("[perf] the session's power efficiency %s (frames %.1f ms of %.1f)\n", want ? "on" : "off", avg / 1e6, period / 1e6);
}

// ---- the cores and the priorities
static int g_nice = 1, g_cores = 1;  // ZAX_NICE, ZAX_CORES
static cpu_set_t g_fast, g_small, g_every;
static int g_ncpu;
static bool g_cores_ok;  // small cores, and two others at least
static char g_cores_how[160];
static _Atomic bool g_shown;
static pthread_mutex_t g_place_mu = PTHREAD_MUTEX_INITIALIZER;
static pthread_cond_t g_place_cv;
static bool g_go, g_poke;  // (under g_place_mu) the first picture was shown; place again now
static _Atomic int g_placed_present;  // the presenting loop is on the fast cores too

static void cpus_text(const cpu_set_t *set, char *out, size_t size) {  // "0-3", "4-7", "0,2-3"
    size_t used = 0;
    int run = -1;  // (the first core of the run being read)
    out[0] = 0;
    for (int c = 0; c <= g_ncpu && used < size; c++) {
        const bool in = c < g_ncpu && CPU_ISSET(c, set);
        if (in && run < 0) run = c;
        if (in || run < 0) continue;
        const char *comma = used > 0 ? "," : "";
        if (c - 1 > run) used += (size_t)snprintf(out + used, size - used, "%s%d-%d", comma, run, c - 1);
        else used += (size_t)snprintf(out + used, size - used, "%s%d", comma, run);
        run = -1;
    }
}

// The small cores by their parts in /proc/cpuinfo ("processor : 3" then "CPU part : 0xd05"): Cortex-A53, A35, A55, A510,
// A520 and A7, and (0.2.0-beta) the Snapdragons' own names for their small ones (Qualcomm's Kryo Silver: 0x801, 0x803,
// 0x805, which a kernel without the scheduler's capacities shows); the rest fast. How many cores had a part.
static int cores_by_part(cpu_set_t *small, cpu_set_t *fast) {
    static const unsigned little[] = {0xd03, 0xd04, 0xd05, 0xd46, 0xd80, 0xc07, 0x801, 0x803, 0x805};
    FILE *info = fopen("/proc/cpuinfo", "re");
    if (info == NULL) return 0;
    int core = -1, parts = 0;
    char line[256], key[64], value[64];
    while (fgets(line, sizeof line, info) != NULL) {
        if (sscanf(line, "%63[^:]: %63s", key, value) != 2) continue;
        for (size_t end = strlen(key); end > 0 && (key[end - 1] == ' ' || key[end - 1] == '\t'); end--) key[end - 1] = 0;
        if (strcmp(key, "processor") == 0) {
            core = atoi(value);
        } else if (strcmp(key, "CPU part") == 0 && core >= 0 && core < g_ncpu) {
            const unsigned part = (unsigned)strtoul(value, NULL, 16);
            bool is_little = false;
            for (size_t i = 0; i < sizeof little / sizeof little[0]; i++) is_little = is_little || part == little[i];
            CPU_SET(core, is_little ? small : fast);
            parts++;
        }
    }
    fclose(info);
    return parts;
}

static void find_cores(void) {
    g_ncpu = (int)sysconf(_SC_NPROCESSORS_CONF);
    if (g_ncpu > CPU_SETSIZE) g_ncpu = CPU_SETSIZE;
    CPU_ZERO(&g_fast);
    CPU_ZERO(&g_small);
    CPU_ZERO(&g_every);
    for (int c = 0; c < g_ncpu; c++) CPU_SET(c, &g_every);
    if (g_ncpu < 3) {
        snprintf(g_cores_how, sizeof g_cores_how, "%d cores", g_ncpu);
        return;
    }
    int cap[CPU_SETSIZE], top = 0;
    bool all = true;
    for (int c = 0; c < g_ncpu; c++) {
        char path[96];
        snprintf(path, sizeof path, "/sys/devices/system/cpu/cpu%d/cpu_capacity", c);
        cap[c] = (int)zax_sys_number(path);
        if (cap[c] <= 0) all = false;
        if (cap[c] > top) top = cap[c];
    }
    const char *by = "the scheduler's capacities";
    if (all) {
        for (int c = 0; c < g_ncpu; c++) CPU_SET(c, cap[c] * 2 < top ? &g_small : &g_fast);
    } else {
        // (no capacities: the cores' parts, from /proc/cpuinfo)
        by = "the cores' parts";
        const int known = cores_by_part(&g_small, &g_fast);
        if (known < g_ncpu) {
            snprintf(g_cores_how, sizeof g_cores_how, "the cores unknown (%d of %d parts)", known, g_ncpu);
            CPU_ZERO(&g_fast);
            CPU_ZERO(&g_small);
            return;
        }
    }
    char fast[64], small[64];
    cpus_text(&g_fast, fast, sizeof fast);
    cpus_text(&g_small, small, sizeof small);
    g_cores_ok = CPU_COUNT(&g_small) > 0 && CPU_COUNT(&g_fast) >= 2;
    snprintf(g_cores_how, sizeof g_cores_how, "fast %s, small %s (by %s)", fast, CPU_COUNT(&g_small) ? small : "none", by);
}

static bool thread_name(pid_t tid, char *out, size_t size) {
    char comm[48];
    snprintf(comm, sizeof comm, "/proc/self/task/%d/comm", (int)tid);
    if (zax_sys_text(comm, out, size) <= 0) return false;
    out[strcspn(out, "\n")] = 0;
    return true;
}

static void place_all(bool first) {
    static int logs, nice_refused, cores_refused;
    const pid_t game = zax_threads_tid(ZAX_PACE_GAME), render = zax_threads_tid(ZAX_PACE_RENDER),
                present = zax_threads_tid(ZAX_PACE_PRESENT);
    const bool session = atomic_load(&g_session_state) == SESSION_MADE;
    // (the presenting loop on the fast cores with the frame threads when there are three of them)
    const bool present_fast = CPU_COUNT(&g_fast) >= 3;
    atomic_store(&g_placed_present, g_cores && g_cores_ok && !session && present_fast);
    DIR *d = opendir("/proc/self/task");
    if (!d) return;
    int others = 0;
    for (struct dirent *e; (e = readdir(d)) != NULL;) {
        const pid_t tid = (pid_t)atoi(e->d_name);
        char name[32];
        if (tid <= 0 || !thread_name(tid, name, sizeof name)) continue;
        const bool frame = tid == game || tid == render || (!render && !strcmp(name, "mh4n-render"));
        const bool presenting = !frame && tid == present;
        const bool timing = !frame && !presenting && (!strcmp(name, "mh4n-timer") || !strcmp(name, "zax-vsync"));
        const bool worker = !frame && !presenting && !timing && !strncmp(name, "mh4n-", 5);
        // (0.2.0-beta 133, Zax: «los hilos antiguos… presentaban más rendimiento, compara») The pipeline builders as they
        // were up to 131: the runtime's own nice 5, on any core. 132 sent them to the small cores at nice 10, and on the
        // same phone and the same list of 12752 the list took 61 s instead of 21 (12.2 ms a build instead of 4.4) and 822
        // draws were left out in its first 20 s instead of 14; the frame's own threads were placed as before either way.
        char said[160] = "";
        if (g_nice && (frame || presenting || timing || worker)) {
            errno = 0;
            const int had = getpriority(PRIO_PROCESS, (id_t)tid);
            const bool known = errno == 0;  // (-1 is a nice value too: errno tells)
            int target = had < 0 ? 0 : had;  // (a worker: never above the others)
            if (frame || timing) target = NICE_FRAME;
            else if (presenting) target = NICE_PRESENT;
            if (known && had != target) {
                if (setpriority(PRIO_PROCESS, (id_t)tid, target) != 0) {
                    if (nice_refused++ == 0) LOG("[perf] %s %d: nice %d not taken (%s)\n", name, (int)tid, target, strerror(errno));
                } else {
                    snprintf(said, sizeof said, "nice %d -> %d", had, target);
                }
            }
        }
        const cpu_set_t *want = NULL;
        if (g_cores && g_cores_ok) {
            if (frame || presenting) want = session ? &g_every : frame || present_fast ? &g_fast : &g_every;
            else if (g_cores >= 2 && !timing) want = session ? &g_every : &g_small;
        }
        if (want) {
            cpu_set_t on_now;
            CPU_ZERO(&on_now);
            const bool asked = sched_getaffinity(tid, sizeof on_now, &on_now) == 0;
            if (asked && !CPU_EQUAL(&on_now, want)) {
                char a[64], b[64];  // (from, to)
                cpus_text(&on_now, a, sizeof a);
                cpus_text(want, b, sizeof b);
                if (sched_setaffinity(tid, sizeof *want, want) == 0) {
                    if (!frame && !presenting) {
                        others++;
                    } else {
                        const size_t o = strlen(said);
                        snprintf(said + o, sizeof said - o, "%scores %s -> %s", o ? ", " : "", a, b);
                    }
                } else if (!cores_refused++) {
                    LOG("[perf] %s %d: cores %s not taken (%s)\n", name, (int)tid, b, strerror(errno));
                }
            }
        }
        if (said[0] && (first || logs++ < PLACE_LOGS))
            LOG("[perf] %s %s %d: %s\n", first ? "placed" : "placed again", name, (int)tid, said);
    }
    closedir(d);
    if (others && (first || logs++ < PLACE_LOGS))
        LOG("[perf] %s: %d other threads on the %s cores\n", first ? "placed" : "placed again", others,
            session ? "system's" : "small");
}

// Until the next round is due (PLACE_EVERY_S on) or poke_placing asks for one now
static void wait_round(void) {
    struct timespec due;
    clock_gettime(CLOCK_MONOTONIC, &due);
    due.tv_sec += PLACE_EVERY_S;
    pthread_mutex_lock(&g_place_mu);
    for (int r = 0; !g_poke && r != ETIMEDOUT;) r = pthread_cond_timedwait(&g_place_cv, &g_place_mu, &due);
    g_poke = false;
    pthread_mutex_unlock(&g_place_mu);
}

static void *place_main(void *arg) {
    (void)arg;
    pthread_setname_np(pthread_self(), "zax-place");
    setpriority(PRIO_PROCESS, (id_t)gettid(), 10);  // (nothing waits for it)
    pthread_mutex_lock(&g_place_mu);
    while (!g_go) pthread_cond_wait(&g_place_cv, &g_place_mu);
    pthread_mutex_unlock(&g_place_mu);
    for (bool first = true;; first = false) {
        place_all(first);
        wait_round();
    }
    return NULL;
}

static void poke_placing(void) {
    pthread_mutex_lock(&g_place_mu);
    g_poke = true;
    pthread_cond_signal(&g_place_cv);
    pthread_mutex_unlock(&g_place_mu);
}

static int env_switch(const char *name, const char *old_name, int fallback) {
    const char *v = zax_env(name, old_name);
    return v && *v ? atoi(v) : fallback;
}

void zax_threads_start(void) {
    static atomic_bool started;
    if (atomic_exchange(&started, true)) return;
    g_nice = env_switch("ZAX_NICE", "MH4N_PERF_NICE", 1) > 0;
    g_cores = env_switch("ZAX_CORES", "MH4N_PERF_AFFINITY", 1);
    g_cores = g_cores < 0 ? 0 : g_cores > 2 ? 2 : g_cores;
    find_cores();
    LOG("[perf] the frame threads: %s; cores %s%s\n", g_nice ? "nice -10 (the presenting loop -8)" : "priorities as given",
        g_cores_how, !g_cores ? ", none chosen (CORES=0)" : g_cores_ok ? "" : ", none chosen (nothing to gain here)");
    pthread_condattr_t monotonic;  // (its timed waits by CLOCK_MONOTONIC: a change of the wall clock is no round)
    if (pthread_condattr_init(&monotonic) == 0) {
        pthread_condattr_setclock(&monotonic, CLOCK_MONOTONIC);
        pthread_cond_init(&g_place_cv, &monotonic);
        pthread_condattr_destroy(&monotonic);
    } else {
        pthread_cond_init(&g_place_cv, NULL);
    }
    if (g_nice || (g_cores && g_cores_ok)) start_detached(place_main);
}

void zax_threads_describe(char *out, size_t size) {
    const int state = atomic_load(&g_session_state);
    char fast[64] = "";
    cpus_text(&g_fast, fast, sizeof fast);
    const bool chosen = g_cores && g_cores_ok && state != SESSION_MADE;
    snprintf(out, size, "frame threads %s%s%s, %s; %s", g_nice ? "at nice -10" : "at their own priority",
             chosen ? " on cores " : "", chosen ? fast : "", chosen && atomic_load(&g_placed_present) ? "the presenting loop too"
                                                                                                    : "the presenting loop free",
             state == SESSION_MADE ? "performance session" : state == SESSION_NONE ? "no performance session" : "no session yet");
    if (state == SESSION_MADE) {
        const size_t o = strlen(out);
        snprintf(out + o, size - o, " (target %.2f ms)", atomic_load(&g_target) / 1e6);
    }
}

// ---- the start and each present
void zax_pace_start(int64_t (*deadline_query)(void)) {
    zax_pace_thread(ZAX_PACE_PRESENT);
    zax_present_set_deadline_query(deadline_query);
    zax_clock_start();
    zax_threads_start();
}

void zax_pace_after_present(bool new_frame) {
    zax_pace_thread(ZAX_PACE_PRESENT);
    static pthread_once_t watch_once = PTHREAD_ONCE_INIT;
    pthread_once(&watch_once, zax_watch_start);
    if (new_frame && !atomic_load_explicit(&g_shown, memory_order_relaxed)) {
        atomic_store(&g_shown, true);  // (the game's first picture: its threads are all made by now)
        zax_device_game_shown();       // (the code library is mapped: read ahead where the phone has memory to spare)
        pthread_mutex_lock(&g_place_mu);
        g_go = true;
        pthread_cond_signal(&g_place_cv);
        pthread_mutex_unlock(&g_place_mu);
    }
    if (g_log < 0) read_aids();
    const int state = atomic_load(&g_session_state);
    if (state == SESSION_NOT_YET) maybe_make_session();
    PerfSession *s = state == SESSION_MADE ? atomic_load_explicit(&g_session, memory_order_acquire) : NULL;
    if (!s) {
        if (g_log) {  // (the test aid's line without a session: the frame threads' CPU time all the same)
            int64_t per_role[ZAX_PACE_ROLES];
            const int64_t work = frame_work(per_role);
            log_frames(work, per_role, false);
        }
        return;
    }
    const unsigned changes = atomic_load(&g_role_changes);
    if (changes != g_session_changes) {
        g_session_changes = changes;
        regroup(s);
    }
    const int64_t target = target_for(zax_pace_fps());
    if (target != atomic_load(&g_target)) {
        static int refused;
        if (g_api.target(s, target) == 0) atomic_store(&g_target, target);
        else if (!refused++) LOG("[perf] the session's target %.2f ms not taken\n", target / 1e6);
    }
    int64_t per_role[ZAX_PACE_ROLES];
    const int64_t work = frame_work(per_role);
    if (work > 0) {
        g_api.report(s, work);
        follow_efficiency(s, work);
    }
    renew(s);
    if (g_log) log_frames(work, per_role, true);
}

void zax_pace_resume(void) {
    zax_pace_vote_again();  // (the surface may be a new one)
    poke_placing();         // (Android gave the threads its own cores back)
}
