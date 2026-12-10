// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// Motor Zax: the phone kept at a heat its clocks hold (zax_heat.h).
//
// Every 2 s, on a thread of its own (zax-heat, nice 10): a look at the phone, its level (cool, warm, hot, very hot) and
// what that holds. The level rises as soon as two looks in a row (4 s) say so, and falls one level at a time, once 30
// looks in a row (a minute) have been below it with a margin: the phone is not let to swing between two settings.
//   level from     enters warm / hot / very hot at       leaves them below
//   headroom       0.75 / 0.85 / 0.95                    0.65 / 0.78 / 0.88   (the system's forecast 10 s on)
//   status         light / moderate / severe             the same
//   battery        39.5 / 42 / 45 C                      38 / 40.5 / 43.5 C
// The resolution's quarter steps (hot: 1, very hot: 2) only where the GPU is busy half the time or more (a lower
// resolution there takes heat off; where the CPU sets the pace it would only cost the picture), only with the menu's
// switch on, one step at most every 45 s down and every 60 s back up.
#include "zax_heat.h"

#include <pthread.h>
#include <sys/resource.h>
#include <unistd.h>

#include <atomic>
#include <cmath>
#include <cstdio>
#include <ctime>

#include "mh4n/pacing_trace.h"
#include "zax_pace.h"
#include "zax_pace_internal.h"

namespace {

int Level(float headroom, int status, float battery, const float h_at[3], const float b_at[3]) {
    int l = 0;
    if (!std::isnan(headroom))
        for (int k = 0; k < 3; ++k)
            if (headroom >= h_at[k]) l = k + 1;
    if (status >= 3) l = l < 3 ? 3 : l;
    else if (status == 2) l = l < 2 ? 2 : l;
    else if (status == 1) l = l < 1 ? 1 : l;
    if (!std::isnan(battery))
        for (int k = 0; k < 3; ++k)
            if (battery >= b_at[k] && l < k + 1) l = k + 1;
    return l;
}

const char* const kNames[] = {"cool", "warm", "hot", "very hot"};

std::atomic<int> g_level{0}, g_steps{0};
std::atomic<bool> g_allowed{true};
// (the [perf] line's) the last look
std::atomic<float> g_headroom{NAN}, g_battery{NAN}, g_gpu{NAN};
std::atomic<int> g_status{-1};

int64_t NowMs() {
    timespec t;
    clock_gettime(CLOCK_MONOTONIC, &t);
    return static_cast<int64_t>(t.tv_sec) * 1000 + t.tv_nsec / 1000000;
}

void* Run(void*) {
    pthread_setname_np(pthread_self(), "zax-heat");
    setpriority(PRIO_PROCESS, static_cast<id_t>(gettid()), 10);
    ZaxHeat h{};
    uint64_t gpu_before = 0;
    int64_t at_before = 0;
    for (;;) {
        sleep(2);
        const int64_t now = NowMs();
        ZaxHeatLook look{};
        look.headroom = zax_pace_thermal_headroom(10);
        look.status = zax_pace_thermal_status();
        look.battery_c = zax_pace_battery_c();
        // the GPU's share of the time since the last look (the renderer's timestamps; NAN where it has none)
        const uint64_t gpu = mh4n::pacing::g_gpu_total_ns.load(std::memory_order_relaxed);
        look.gpu_share = gpu != 0 && gpu_before != 0 && gpu >= gpu_before && now > at_before
                             ? static_cast<float>(static_cast<double>(gpu - gpu_before) / 1e6 / static_cast<double>(now - at_before))
                             : NAN;
        gpu_before = gpu, at_before = now;
        const int level_was = h.level, steps_was = h.steps;
        zax_heat_step(&h, &look, now, g_allowed.load(std::memory_order_relaxed));
        g_level.store(h.level, std::memory_order_relaxed);
        g_steps.store(h.steps, std::memory_order_relaxed);
        mh4n::pacing::g_heat_level.store(h.level, std::memory_order_relaxed);
        g_headroom.store(look.headroom), g_battery.store(look.battery_c), g_gpu.store(look.gpu_share);
        g_status.store(look.status);
        static int lines = 0;
        if ((h.level != level_was || h.steps != steps_was) && lines++ < 200) {
            char why[160];
            int n = std::snprintf(why, sizeof why, "thermal status %d", look.status);
            if (!std::isnan(look.headroom)) n += std::snprintf(why + n, sizeof why - n, ", headroom 10 s on %.2f", look.headroom);
            if (!std::isnan(look.battery_c)) n += std::snprintf(why + n, sizeof why - n, ", battery %.1f C", look.battery_c);
            if (!std::isnan(look.gpu_share)) std::snprintf(why + n, sizeof why - n, ", GPU busy %.0f %%", look.gpu_share * 100);
            std::fprintf(stderr, "[heat] %s%s (%s): %s%s\n", kNames[h.level], h.level > level_was ? " now" : h.level < level_was ? " again" : "",
                         why, h.steps == 0 ? "the resolution as chosen" : h.steps == 1 ? "the resolution a quarter step below" :
                         "the resolution two quarter steps below", h.level >= ZAX_HEAT_HOT ? ", the job workers at the game's own pace" : "");
        }
    }
    return nullptr;
}

}  // namespace

extern "C" {

void zax_heat_step(ZaxHeat* h, const ZaxHeatLook* look, int64_t now_ms, bool steps_allowed) {
    static const float kEnterH[3] = {0.75f, 0.85f, 0.95f}, kLeaveH[3] = {0.65f, 0.78f, 0.88f};
    static const float kEnterB[3] = {39.5f, 42.0f, 45.0f}, kLeaveB[3] = {38.0f, 40.5f, 43.5f};
    const int raw = Level(look->headroom, look->status, look->battery_c, kEnterH, kEnterB);
    const int calm = Level(look->headroom, look->status, look->battery_c, kLeaveH, kLeaveB);
    h->raw = raw;
    if (raw > h->level) {
        h->down_run = 0;
        if (++h->up_run >= 2) h->level = raw, h->up_run = 0;
    } else if (calm < h->level) {
        h->up_run = 0;
        if (++h->down_run >= 30) h->level -= 1, h->down_run = 0;
    } else {
        h->up_run = h->down_run = 0;
    }
    // the resolution's steps: where the GPU is the busy part, by the level; one at a time, with their waits
    const bool gpu_bound = !std::isnan(look->gpu_share) && look->gpu_share >= 0.5f;
    const int want = !steps_allowed ? 0 : !gpu_bound && h->steps == 0 ? 0
                     : h->level >= ZAX_HEAT_VERY_HOT ? 2 : h->level >= ZAX_HEAT_HOT ? 1 : 0;
    const int64_t since = h->steps_at_ms != 0 ? now_ms - h->steps_at_ms : INT64_MAX;
    if (want > h->steps && since >= 45000) {
        ++h->steps, h->steps_at_ms = now_ms;
    } else if ((want < h->steps && since >= 60000) || (!steps_allowed && h->steps > 0)) {
        --h->steps, h->steps_at_ms = now_ms;
    }
}

void zax_heat_start(void) {
    static std::atomic<bool> started{false};
    if (started.exchange(true)) return;
    pthread_t t;
    if (pthread_create(&t, nullptr, Run, nullptr) == 0) pthread_detach(t);
}

int zax_heat_level(void) { return g_level.load(std::memory_order_relaxed); }
int zax_heat_steps(void) { return g_steps.load(std::memory_order_relaxed); }
void zax_heat_allow_steps(bool on) { g_allowed.store(on, std::memory_order_relaxed); }

void zax_heat_describe(char* out, size_t size) {
    const uint64_t looks = mh4n::pacing::g_job_looks.load(std::memory_order_relaxed);
    const uint64_t idle = mh4n::pacing::g_job_looks_idle.load(std::memory_order_relaxed);
    static uint64_t looks_before = 0, idle_before = 0;
    static int64_t at_before = 0;
    const int64_t now = NowMs();
    const double s = at_before != 0 && now > at_before ? (now - at_before) / 1000.0 : 0;
    const uint64_t dl = looks - looks_before, di = idle - idle_before;
    looks_before = looks, idle_before = idle, at_before = now;
    const int steps = zax_heat_steps();
    int n = std::snprintf(out, size, "heat %s%s", kNames[zax_heat_level()],
                          steps == 1 ? ", resolution a quarter below" : steps == 2 ? ", resolution two quarters below" : "");
    if (s > 0 && dl > 0 && n > 0 && static_cast<size_t>(n) < size)
        std::snprintf(out + n, size - static_cast<size_t>(n), ", job looks %.0f/s (%.0f %% idle)", dl / s, 100.0 * di / dl);
}

}  // extern "C"
