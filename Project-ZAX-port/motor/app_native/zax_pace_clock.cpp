// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// Motor Zax: the display's clock (zax_pace.h). A thread of its own (zax-vsync) asks Choreographer for vsyncs: a pair in a
// row five times a second, every one while the runtime's pacing trace is on. Each pair measures the period (a running
// average; a different period is taken only when two pairs in a row agree on it, so a vsync the thread slept through
// is not a new rate) and gives the grid's phase (the second one's time). Where the system says when its rate changes
// (Android 11+) that period is taken at once. Where it gives its frame timelines with each vsync (Android 13+), their
// lead (when a buffer queued by a timeline's deadline is shown, less that deadline) is how early a buffer has to be
// queued: the presents' margin (zax_pace_present.cpp), measured instead of asked.
// What it measures is the runtime's too: the game's emulated VBlank follows the display's vsync (mh4n/pacing_trace.h).
// The surface's frame-rate vote is here as well: without one, a Galaxy dropped its panel to 60 Hz and the app to 15
// frames a second for tens of seconds at a time.
//   ZAX_VBLANK_LOCK=off    the VBlank keeps its own clock; =<us>: that long after the display's vsync (default 0)
//   ZAX_FRAME_RATE_VOTE=0  no vote
// (the older MH4U_VBLANK_LOCK and MH4U_FRAME_RATE_VOTE are read too)
// The frame-rate calls (Android 11, 12) as weak references: null on an older Android, where __builtin_available says
// they are not there; the NDK's way to call what came after minSdk. (Before any header that reads <android/versioning.h>.)
#define __ANDROID_UNAVAILABLE_SYMBOLS_ARE_WEAK__ 1

#include "zax_pace.h"
#include "zax_pace_internal.h"

#include <SDL3/SDL.h>
#include <android/choreographer.h>
#include <android/log.h>
#include <android/looper.h>
#include <android/native_window.h>
#include <dlfcn.h>

#include <algorithm>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <thread>

#include "mh4n/host_thread_name.h"
#include "mh4n/pacing_trace.h"

namespace {

// ---- Choreographer, looked up at run time (the app starts at API 28)
struct TimelineData;  // AChoreographerFrameCallbackData (API 33)
using VsyncCallback = void (*)(const TimelineData*, void*);
using PostVsync = int32_t (*)(AChoreographer*, VsyncCallback, void*);
using TimelineFrameTime = int64_t (*)(const TimelineData*);
using TimelineCount = size_t (*)(const TimelineData*);
using TimelineAt = int64_t (*)(const TimelineData*, size_t);
using Frame64 = void (*)(int64_t, void*);
using PostFrame64 = void (*)(AChoreographer*, Frame64, void*);  // (API 29)
using FrameLong = void (*)(long, void*);
using PostFrameLong = void (*)(AChoreographer*, FrameLong, void*);
using RateChanged = void (*)(int64_t, void*);
using RegisterRate = void (*)(AChoreographer*, RateChanged, void*);  // (API 30)

struct Choreo {
    AChoreographer* self = nullptr;
    PostVsync post_vsync = nullptr;
    TimelineFrameTime frame_time = nullptr;
    TimelineCount count = nullptr;
    TimelineCount preferred = nullptr;
    TimelineAt shown_at = nullptr;
    TimelineAt deadline = nullptr;
    PostFrame64 post64 = nullptr;
    PostFrameLong post_long = nullptr;
    RegisterRate register_rate = nullptr;
} g_choreo;

// ---- what is measured (written by the clock's thread, read by any)
std::atomic<int64_t> g_period{0};
std::atomic<int64_t> g_vsync{0};
std::atomic<int64_t> g_lead{0};
std::atomic<uint32_t> g_rate_changes{0};

struct Measure {
    bool every = false;     // every vsync (the pacing trace)
    int taken = 0;          // of the pair being taken
    int64_t first = 0;      // its first vsync
    double average = 0;     // the period, ns
    double candidate = 0;   // a different period seen once
    int64_t system = 0;     // the period the system said last (0: it says nothing)
    int64_t leads[8] = {};  // the frame timelines' last leads
    int nlead = 0;
} g_m;

void Publish(int64_t vsync) {
    const int64_t period = static_cast<int64_t>(std::llround(g_m.average));
    const int64_t before = g_period.exchange(period, std::memory_order_relaxed);
    if (before == 0 || std::llabs(before - period) > period / 20) {
        g_rate_changes.fetch_add(1, std::memory_order_relaxed);
        // (the frame timelines' lead of the old rate is not this one's: measured again from the next vsyncs)
        g_m.nlead = 0;
        g_lead.store(0, std::memory_order_relaxed);
    }
    g_vsync.store(vsync, std::memory_order_relaxed);
    mh4n::pacing::g_display_period_ns.store(static_cast<std::uint64_t>(period), std::memory_order_relaxed);
    mh4n::pacing::g_display_vsync_ns.store(static_cast<std::uint64_t>(vsync), std::memory_order_relaxed);
}

bool Near(double a, double b, double share) { return std::fabs(a - b) <= share * b; }

// A pair's distance d (ns) into the period
void Learn(double d) {
    Measure& m = g_m;
    if (m.average <= 0) {
        m.average = d;
        return;
    }
    if (Near(d, m.average, 0.05)) {  // (the period as it was)
        m.average += (d - m.average) / 16;
        m.candidate = 0;
        return;
    }
    if (m.system > 0 && Near(d, static_cast<double>(m.system), 0.05)) {  // (the period the system said)
        m.average = static_cast<double>(m.system);
        m.candidate = 0;
        return;
    }
    const double k = d / m.average, whole = std::round(k);
    if (whole >= 2 && Near(k, whole, 0.04) && m.system > 0) return;  // (a vsync slept through: the system says new rates)
    if (m.candidate > 0 && Near(d, m.candidate, 0.05)) {  // (two pairs in a row agree: a new rate)
        m.average = d;
        m.candidate = 0;
        return;
    }
    m.candidate = d;  // (once: a vsync slept through, or the first sign of a new rate)
}

void Ask();

void Took(int64_t t, int64_t lead) {
    Measure& m = g_m;
    if (lead > 0 && lead < 200000000) {
        m.leads[m.nlead % 8] = lead;
        ++m.nlead;
        const int n = std::min(m.nlead, 8);
        g_lead.store(*std::min_element(m.leads, m.leads + n), std::memory_order_relaxed);  // (the shortest: the system's own)
    }
    if (m.every && m.average > 0) {
        mh4n::pacing::MarkAt(mh4n::pacing::kVsync, static_cast<std::uint32_t>(m.average / 1000), static_cast<std::uint64_t>(t));
    }
    if (m.taken == 0) {
        m.first = t;
        m.taken = 1;
        Ask();
        return;
    }
    const double d = static_cast<double>(t - m.first);
    if (d > 2e6 && d < 100e6) {  // (between 10 and 500 Hz, a missed vsync or two included)
        Learn(d);
        if (m.average > 0) Publish(t);
    }
    m.first = t;
    if (m.every) {
        Ask();
        return;
    }
    m.taken = 2;
}

void OnTimeline(const TimelineData* data, void*) {
    const Choreo& c = g_choreo;
    const int64_t t = c.frame_time(data);
    int64_t lead = 0;
    if (c.count != nullptr && c.preferred != nullptr && c.shown_at != nullptr && c.deadline != nullptr && c.count(data) > 0) {
        const size_t i = std::min(c.preferred(data), c.count(data) - 1);
        lead = c.shown_at(data, i) - c.deadline(data, i);
    }
    Took(t, lead);
}
void OnFrame64(int64_t t, void*) { Took(t, 0); }
void OnFrameLong(long t, void*) { Took(static_cast<int64_t>(t), 0); }

void OnRate(int64_t period, void*) {
    if (period <= 0) return;
    g_m.system = period;
    g_m.average = static_cast<double>(period);
    g_m.candidate = 0;
    if (g_vsync.load(std::memory_order_relaxed) != 0) Publish(g_vsync.load(std::memory_order_relaxed));
    // (log.txt: at most a line every 5 s and 40 in all; a panel that changes its rate by itself, an LTPO one, would fill it)
    static int64_t told_at = 0;
    static int lines = 0;
    const int64_t now = zax_now_ns();
    if (lines < 40 && (told_at == 0 || now - told_at >= 5000000000LL)) {
        told_at = now, ++lines;
        std::fprintf(stderr, "[perf] the display runs at %.1f Hz now (vsync every %.2f ms)\n", 1e9 / static_cast<double>(period),
                     static_cast<double>(period) / 1e6);
    }
}

void Ask() {
    const Choreo& c = g_choreo;
    if (c.self == nullptr) return;  // (no Choreographer: nothing to ask; the host tests feed the vsyncs themselves)
    if (c.post_vsync != nullptr && c.frame_time != nullptr) {
        c.post_vsync(c.self, OnTimeline, nullptr);
    } else if (c.post64 != nullptr) {
        c.post64(c.self, OnFrame64, nullptr);
    } else {
        c.post_long(c.self, OnFrameLong, nullptr);
    }
}

void Run() {
    mh4n::SetHostThreadName("zax-vsync");
    ALooper_prepare(0);
    Choreo& c = g_choreo;
    c.self = AChoreographer_getInstance();
    if (void* lib = dlopen("libandroid.so", RTLD_NOW)) {
#define ZAX_SYM(field, name) c.field = reinterpret_cast<decltype(c.field)>(dlsym(lib, name))
        ZAX_SYM(post_vsync, "AChoreographer_postVsyncCallback");
        ZAX_SYM(frame_time, "AChoreographerFrameCallbackData_getFrameTimeNanos");
        ZAX_SYM(count, "AChoreographerFrameCallbackData_getFrameTimelinesLength");
        ZAX_SYM(preferred, "AChoreographerFrameCallbackData_getPreferredFrameTimelineIndex");
        ZAX_SYM(shown_at, "AChoreographerFrameCallbackData_getFrameTimelineExpectedPresentationTimeNanos");
        if (c.shown_at == nullptr) ZAX_SYM(shown_at, "AChoreographerFrameCallbackData_getFrameTimelineExpectedPresentTimeNanos");
        ZAX_SYM(deadline, "AChoreographerFrameCallbackData_getFrameTimelineDeadlineNanos");
        ZAX_SYM(post64, "AChoreographer_postFrameCallback64");
        ZAX_SYM(post_long, "AChoreographer_postFrameCallback");
        ZAX_SYM(register_rate, "AChoreographer_registerRefreshRateCallback");
#undef ZAX_SYM
    }
    if (c.self == nullptr || (c.post_vsync == nullptr && c.post64 == nullptr && c.post_long == nullptr)) {
        __android_log_print(ANDROID_LOG_WARN, "MotorZax", "display clock: no Choreographer");
        std::fprintf(stderr, "[perf] the display's clock: no Choreographer here (each picture shown when ready)\n");
        return;
    }
    if (c.register_rate != nullptr) c.register_rate(c.self, OnRate, nullptr);
    g_m.every = mh4n::pacing::Trace::Get().On();
    std::fprintf(stderr, "[perf] the display's clock: %s%s%s\n",
                 c.post_vsync != nullptr && c.frame_time != nullptr ? "vsyncs with the system's frame timelines" : "vsyncs",
                 c.register_rate != nullptr ? ", the rate as the system says it" : "",
                 g_m.every ? ", every vsync (the pacing trace)" : ", a pair five times a second");
    for (;;) {
        g_m.taken = 0;
        Ask();
        while (g_m.taken < 2) ALooper_pollOnce(1000, nullptr, nullptr, nullptr);
        ALooper_pollOnce(200, nullptr, nullptr, nullptr);  // (a rate change may wake it sooner: a pair more, that's all)
    }
}

// ---- the surface's vote
std::atomic<void*> g_vote_window{nullptr};
std::atomic<float> g_vote_fps{0.f};

}  // namespace

extern "C" {

void zax_clock_start(void) {
    static std::atomic<bool> started{false};
    if (started.exchange(true)) return;
    const char* lock = zax_env("ZAX_VBLANK_LOCK", "MH4U_VBLANK_LOCK");
    if (lock != nullptr && std::strcmp(lock, "off") == 0) {
        std::fprintf(stderr, "[perf] the game's VBlank keeps its own clock (VBLANK_LOCK=off)\n");
    } else {
        const long us = lock != nullptr ? std::strtol(lock, nullptr, 10) : 0;
        mh4n::pacing::g_vblank_lock_ns.store(static_cast<std::int64_t>(std::max(0L, us)) * 1000, std::memory_order_relaxed);
    }
    std::thread(Run).detach();
}

int64_t zax_clock_period_ns(void) { return g_period.load(std::memory_order_relaxed); }
int64_t zax_clock_vsync_ns(void) { return g_vsync.load(std::memory_order_relaxed); }
int64_t zax_clock_lead_ns(void) { return g_lead.load(std::memory_order_relaxed); }
uint32_t zax_clock_rate_changes(void) { return g_rate_changes.load(std::memory_order_relaxed); }

void zax_pace_vote(void* sdl_window, float fps) {
    if (sdl_window != nullptr) g_vote_window.store(sdl_window, std::memory_order_relaxed);
    if (fps > 0) g_vote_fps.store(fps, std::memory_order_relaxed);
    zax_pace_vote_again();
}

namespace {

// The surface's vote for `fps`: the content is made at that rate (FIXED_SOURCE: the panel at it or a multiple). Android
// 12's call may change the panel's rate even when the switch shows (ALWAYS); Android 11's has no say in that; before
// Android 11 there is no vote (kNoVote).
constexpr int32_t kNoVote = INT32_MIN;
int32_t VoteRate(ANativeWindow* surface, float fps) {
    if (__builtin_available(android 31, *))
        return ANativeWindow_setFrameRateWithChangeStrategy(surface, fps, ANATIVEWINDOW_FRAME_RATE_COMPATIBILITY_FIXED_SOURCE,
                                                            ANATIVEWINDOW_CHANGE_FRAME_RATE_ALWAYS);
    if (__builtin_available(android 30, *))
        return ANativeWindow_setFrameRate(surface, fps, ANATIVEWINDOW_FRAME_RATE_COMPATIBILITY_FIXED_SOURCE);
    return kNoVote;
}
}  // namespace

void zax_pace_vote_again(void) {
    static const bool off = [] {
        const char* v = zax_env("ZAX_FRAME_RATE_VOTE", "MH4U_FRAME_RATE_VOTE");
        return v != nullptr && std::strcmp(v, "0") == 0;
    }();
    auto* window = static_cast<SDL_Window*>(g_vote_window.load(std::memory_order_relaxed));
    float fps = g_vote_fps.load(std::memory_order_relaxed);
    if (off || window == nullptr || fps <= 0) return;
    auto* surface = static_cast<ANativeWindow*>(
        SDL_GetPointerProperty(SDL_GetWindowProperties(window), SDL_PROP_WINDOW_ANDROID_WINDOW_POINTER, nullptr));
    if (surface == nullptr) return;
    const int32_t r = VoteRate(surface, fps);
    static float told = -1;
    static int32_t told_r = 1;
    if (fps != told || r != told_r) {
        told = fps, told_r = r;
        std::fprintf(stderr, "[perf] the surface's vote: %.0f frames a second (%s)\n", fps,
                     r == 0 ? "taken" : r == kNoVote ? "no vote before Android 11" : "refused");
    }
}

#ifdef ZAX_PACE_TEST
// (the host tests, motor/app_native/tests: vsyncs and rate changes fed by hand)
void zax_clock_test_vsync(int64_t t, int64_t lead) { Took(t, lead); }
void zax_clock_test_rate(int64_t period) { OnRate(period, nullptr); }
int zax_clock_test_pair_taken(void) { return g_m.taken; }
void zax_clock_test_next_pair(void) { g_m.taken = 0; }
#endif

}  // extern "C"
