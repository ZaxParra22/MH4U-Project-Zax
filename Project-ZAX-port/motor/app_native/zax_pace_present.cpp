// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// Motor Zax: each buffer's presentation time (zax_pace.h). When the FPS limit keeps a cadence (every game frame a whole
// number of the display's vsyncs: 30 or 60 FPS on 120 Hz, 30 on 60 Hz, or the game on its VBlank held on the display's)
// each buffer carries the vsync it is to be shown at (EGL_ANDROID_presentation_time), so every frame stays on the screen
// as long as the one before: queued as soon as they were drawn, a 30 FPS game's frames on a 60 Hz screen fell on either
// side of a vsync as their work varied, and showed for 16 and 50 ms in turn instead of 33. Without a cadence (no limit,
// or one the refresh rate does not divide) each buffer is shown when ready, as fast as the frames come.
//
// The slots. A new frame's slot is the last frame's plus the cadence; when that is too soon (less than the margin from
// now), the first vsync past the margin, and the cadence goes on from there (that frame is shown a vsync late, once). A
// buffer without a new frame (a menu or the touch screen changed) goes into the latest slot taken. The time given is half
// a period before the slot's vsync: the system shows a buffer at the first vsync not before its time.
// The margin. What the system needs to show a buffer at a vsync (the frame timelines' lead, measured by the clock; where
// the system gives no timelines, the activity's presentation deadline; where neither, two periods), and 4 ms for the
// window's own drawing; worked out again when the display changes its rate. A buffer that reaches the screen later than
// its slot (EGL_ANDROID_get_frame_timestamps) a second time within 30 s adds 2 ms to it, up to three periods.
// The latency trim. The slots never move earlier by themselves (that would show a frame a vsync short); the game's VBlank
// moves later instead, so that its frames start later and still make the same slots: the input a frame reads is that
// much newer. Once the last 600 frames (300 at least) all had more than 2.5 ms to spare, and 150 frames went by without a
// miss (60 when the least spare is over a period), the VBlank moves later by the least spare less 2 ms (a quarter of a
// period at most at a time; three eighths over a period). It never moves back: a frame that misses its slot takes the
// cadence a vsync later instead.
//   ZAX_PRESENT_TIME=0      no times given
//   ZAX_PRESENT_MARGIN=<us> a fixed margin
//   ZAX_TRIM=0              no latency trim
// (the older MH4U_PRESENT_TIME, MH4U_PRESENT_MARGIN and MH4U_PHASE=0 are read too)
#include "zax_pace.h"
#include "zax_pace_internal.h"

#include <EGL/egl.h>
#include <EGL/eglext.h>

#include <algorithm>
#include <array>
#include <atomic>
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <utility>

#include "mh4n/pacing_trace.h"

namespace {

using SetPresentTime = EGLBoolean (*)(EGLDisplay, EGLSurface, EGLnsecsANDROID);
using NextFrameId = EGLBoolean (*)(EGLDisplay, EGLSurface, EGLuint64KHR*);
using FrameTimes = EGLBoolean (*)(EGLDisplay, EGLSurface, EGLuint64KHR, EGLint, const EGLint*, EGLnsecsANDROID*);
constexpr EGLint kTimestampsOn = 0x3430;         // EGL_TIMESTAMPS_ANDROID
constexpr EGLint kShownAt = 0x343A;              // EGL_DISPLAY_PRESENT_TIME_ANDROID
constexpr EGLnsecsANDROID kNotYet = -2;          // EGL_TIMESTAMP_PENDING_ANDROID
constexpr int64_t kMs = 1000000, kS = 1000000000;

bool EnvIs(const char* name, const char* old_name, const char* value) {
    const char* v = zax_env(name, old_name);
    return v != nullptr && std::strcmp(v, value) == 0;
}

int64_t (*g_deadline_query)() = nullptr;
std::atomic<int> g_vsyncs{0};  // (the minute's line)
bool g_paced = false;  // the last present kept a cadence

struct Cadence {
    int64_t last = 0;        // the slot of the latest buffer given a time
    int64_t last_frame = 0;  // the slot of the latest buffer with a new frame
    bool restart = false;    // the next new frame starts the cadence again (after a hitch)
} g_slots;

struct Margin {
    int64_t ns = 0;
    int64_t period = 0;          // the period it was worked out for
    int64_t set_at = 0;
    int64_t late_at = 0;         // when a buffer last reached the screen late
    uint32_t rate_changes = ~0u;
    bool measured = false;       // from the frame timelines' lead
} g_margin;

// The buffers sent lately, to see when each reached the screen
struct Sent {
    EGLuint64KHR id = 0;
    int64_t queued = 0, slot = 0, period = 0;
};
std::array<Sent, 16> g_sent;  // (a ring: the oldest entry is the one written next)
size_t g_sent_next = 0;

struct Trim {
    int64_t base = -1;  // the VBlank's offset before any move
    int64_t shift = 0;
    int64_t spare[600] = {};
    int count = 0, since = 0;
} g_trim;

void LateAgain(int64_t now, int64_t period, int64_t by) {
    Margin& m = g_margin;
    const bool again = m.late_at != 0 && now - m.late_at < 30 * kS;
    m.late_at = now;
    // (not in a margin's first 10 s, a load's time; one late buffer alone is a GPU's hitch whatever the margin)
    if (!again || now - m.set_at < 10 * kS || m.ns == 0 || m.ns >= 3 * period) return;
    m.late_at = 0;
    m.ns = std::min(m.ns + 2 * kMs, 3 * period);
    mh4n::pacing::Mark(mh4n::pacing::kAppMargin, static_cast<std::uint32_t>(m.ns / 1000));
    std::fprintf(stderr, "[perf] a buffer reached the screen %.1f ms after its vsync again: the margin is %.1f ms now\n",
                 static_cast<double>(by) / 1e6, static_cast<double>(m.ns) / 1e6);
}

// A buffer sent at s.queued reached the screen at `shown`: into the pacing trace (how long it took, in us), and when it
// was meant for a vsync and came more than half a period after it, a late one
void Reached(const Sent& s, int64_t shown, int64_t now) {
    const auto took_us = static_cast<std::uint32_t>((shown - s.queued) / 1000);
    mh4n::pacing::MarkAt(mh4n::pacing::kAppShown, took_us, static_cast<std::uint64_t>(shown));
    const int64_t late_by = s.slot != 0 ? shown - s.slot : 0;
    if (late_by > s.period / 2) LateAgain(now, s.period, late_by);
}

// When the buffers sent lately reached the screen; this one's entry (nullptr: the surface gives no frame ids)
Sent* Follow(EGLDisplay display, EGLSurface surface, int64_t now, int64_t period) {
    static NextFrameId next_id = nullptr;
    static FrameTimes times = nullptr;
    static EGLSurface for_surface = EGL_NO_SURFACE;
    if (surface != for_surface) {
        for_surface = surface;
        next_id = nullptr;
        times = nullptr;
        const char* ext = eglQueryString(display, EGL_EXTENSIONS);
        if (ext != nullptr && std::strstr(ext, "EGL_ANDROID_get_frame_timestamps") != nullptr &&
            eglSurfaceAttrib(display, surface, kTimestampsOn, EGL_TRUE) == EGL_TRUE) {
            next_id = reinterpret_cast<NextFrameId>(eglGetProcAddress("eglGetNextFrameIdANDROID"));
            times = reinterpret_cast<FrameTimes>(eglGetProcAddress("eglGetFrameTimestampsANDROID"));
        }
        for (Sent& s : g_sent) s = Sent{};
    }
    if (times != nullptr) {
        for (Sent& s : g_sent) {
            if (s.id == 0 || now - s.queued < 3 * std::max<int64_t>(s.period, 8 * kMs)) continue;
            const EGLint what[] = {kShownAt};
            EGLnsecsANDROID shown = 0;
            if (times(display, surface, s.id, 1, what, &shown) != EGL_TRUE) {
                s.id = 0;
                continue;
            }
            if (shown == kNotYet && now - s.queued < 500 * kMs) continue;
            if (shown > 0) Reached(s, shown, now);
            s.id = 0;
        }
    }
    if (next_id == nullptr) return nullptr;
    EGLuint64KHR id = 0;
    if (next_id(display, surface, &id) != EGL_TRUE) return nullptr;
    Sent* s = &g_sent[g_sent_next];
    g_sent_next = (g_sent_next + 1) % g_sent.size();
    *s = Sent{id, now, 0, period};
    return s;
}

void WorkOutMargin(int64_t now, int64_t period) {
    Margin& m = g_margin;
    const uint32_t changes = zax_clock_rate_changes();
    const int64_t lead = zax_clock_lead_ns();
    const bool stale = m.ns == 0 || changes != m.rate_changes || std::llabs(period - m.period) > period / 20 ||
                       (!m.measured && lead > 0);  // (the timelines' lead came after the first margin)
    if (!stale) return;
    m.rate_changes = changes;
    m.period = period;
    m.set_at = now;
    static const int64_t fixed = [] {
        const char* v = zax_env("ZAX_PRESENT_MARGIN", "MH4U_PRESENT_MARGIN");
        return v != nullptr ? static_cast<int64_t>(std::atoll(v)) * 1000 : int64_t{-1};
    }();
    const int64_t asked = lead > 0 || g_deadline_query == nullptr ? 0 : g_deadline_query();
    const int64_t need = lead > 0 ? lead : asked;
    m.measured = lead > 0;
    m.ns = fixed >= 0 ? fixed : need > 0 ? std::clamp<int64_t>(need + 4 * kMs, period / 2, 3 * period) : 2 * period;
    mh4n::pacing::Mark(mh4n::pacing::kAppMargin, static_cast<std::uint32_t>(m.ns / 1000));
    std::fprintf(stderr, "[perf] presents: a vsync every %.2f ms, margin %.1f ms (%s)\n", static_cast<double>(period) / 1e6,
                 static_cast<double>(m.ns) / 1e6,
                 fixed >= 0 ? "PRESENT_MARGIN" : lead > 0 ? "the system's frame timelines and 4 ms"
                              : asked > 0 ? "the display's presentation deadline and 4 ms" : "two periods");
}

// The vsyncs a game frame takes: as the hooks pace the game on its VBlank held on the display's vsync, else the limit's
// whole vsyncs when it divides the refresh rate, else 1 (each picture when ready)
int CadenceNow(int64_t period, float fps_cap) {
    const int vblanks = mh4n::pacing::g_frame_vblanks.load(std::memory_order_relaxed);
    const uint64_t vblank = mh4n::pacing::g_vblank_period_ns.load(std::memory_order_relaxed);
    if (vblanks > 0 && vblank > 0 && mh4n::pacing::g_vblank_lock_ns.load(std::memory_order_relaxed) >= 0) {
        // (the game's frame in the display's periods: the VBlank keeps 60 Hz when the system runs the panel at another
        // rate, and a 30 FPS limit's two VBlanks are then one 33.3 ms period, or four of 8.3 ms)
        const double periods = vblanks * static_cast<double>(vblank) / static_cast<double>(period);
        const long k = std::lround(periods);
        return k >= 1 && std::fabs(periods - static_cast<double>(k)) <= 0.03 * static_cast<double>(k) ? static_cast<int>(k) : 1;
    }
    const double refresh = 1e9 / static_cast<double>(period);
    if (fps_cap > 0 && fps_cap < refresh * 0.98) {
        const int k = std::max(1, static_cast<int>(std::lround(refresh / fps_cap)));
        if (std::fabs(refresh / k - fps_cap) <= 0.02 * fps_cap) return k;
    }
    return 1;
}

void Tell(int n, int64_t period, int64_t now) {  // (log.txt: how the buffers are timed, when that changes)
    static int told = -1, lines = 0;
    static int64_t told_period = 0, told_at = 0;
    if ((n == told && std::llabs(period - told_period) <= period / 20) || now - told_at < 5 * kS || lines >= 40) return;
    told = n, told_period = period, told_at = now, ++lines;
    if (n >= 2)
        std::fprintf(stderr, "[perf] presents: %d vsyncs a game frame at %.1f Hz (%.1f FPS kept even)\n", n,
                     1e9 / static_cast<double>(period), 1e9 / static_cast<double>(period) / n);
    else
        std::fprintf(stderr, "[perf] presents: each picture shown when ready at %.1f Hz\n", 1e9 / static_cast<double>(period));
}

void TrimNote(int64_t spare, bool missed, int64_t jump, int64_t period) {
    static const bool on = !EnvIs("ZAX_TRIM", "MH4U_PHASE", "0");
    if (!on) return;
    const int64_t lock = mh4n::pacing::g_vblank_lock_ns.load(std::memory_order_relaxed);
    if (lock < 0) return;  // (the VBlank keeps its own clock: nothing to move)
    Trim& t = g_trim;
    if (t.base < 0) t.base = lock;
    if (missed && jump > period) return;  // (a hitch, a load's or a texture's, is not the frames' usual spread)
    t.spare[t.count % 600] = spare;
    ++t.count;
    t.since = missed ? 0 : t.since + 1;
    if (t.count < 300) return;
    const int k = std::min(t.count, 600);
    const int64_t least = *std::min_element(t.spare, t.spare + k);
    if (least <= 5 * kMs / 2 || t.since < (least > period ? 60 : 150)) return;
    const int64_t step = std::min(least - 2 * kMs, least > period ? period * 3 / 8 : period / 4);
    t.shift = (t.shift + step) % period;
    mh4n::pacing::g_vblank_lock_ns.store((t.base + t.shift) % period, std::memory_order_relaxed);
    mh4n::pacing::Mark(mh4n::pacing::kAppPhase, static_cast<std::uint32_t>(t.shift / 1000));
    for (int i = 0; i < k; ++i) t.spare[i] -= step;
    t.since = 0;
}

// (0.2.0-beta 135, Zax: «mejoremos la latencia, está muy elevada») A slot holds every frame on the screen as long as the
// one before, and costs its latency: each buffer reaches the screen the margin (a vsync or two) after it is queued. A game
// that does not hold the cadence gets no evenness from the slots, only their latency (the POCO X5 Pro on 1-12-2026, from
// the present to the screen: 28.9 ms with slots, 23.1 ms without). So the slots are kept while the game holds the
// cadence (its new frames no more than a quarter late on it for 54 of the last 60) and the buffers go out when ready while
// it does not (more than 6 late of 60), back to the slots once 57 of 60 hold it again.
struct Holds {
    int64_t last = 0;      // the last new frame's present
    uint8_t late[60] = {};
    int n = 0, next = 0, count = 0, lates = 0;
    bool slots = true;
    int64_t off_since = 0;
} g_holds;
constexpr int kLateOff = 20, kLateOn = 6;
constexpr int64_t kOffAtLeast = 15 * kS;

bool HoldsCadence(bool new_frame, int n, int64_t now, int64_t period) {
    Holds& h = g_holds;
    if (h.n != n) {  // (another cadence: judged again from here, with its slots)
        h = Holds{};
        h.n = n;
    }
    if (new_frame) {
        if (h.last != 0 && now - h.last < 2 * kS) {
            const int64_t cadence = n * period;
            const uint8_t late = now - h.last > cadence + cadence / 4 ? 1 : 0;
            h.lates += late - h.late[h.next];
            h.late[h.next] = late;
            h.next = (h.next + 1) % 60;
            h.count = std::min(h.count + 1, 60);
        } else if (h.last != 0) {
            h = Holds{};  // (a pause, a load: counted again from here)
            h.n = n;
        }
        h.last = now;
    }
    if (h.count >= 60) {
        const bool was = h.slots;
        // (135, after the phones' logs: with 6 and 3 it went off and on again every second or two, and each turn was a
        // hitch) As 4u-native keeps it: the cadence holds, and a late frame is shown a vsync later once; it gives way
        // only when a third of the frames come late, and comes back after 15 s at the least with 6 or fewer
        if (h.slots && h.lates > kLateOff) h.slots = false, h.off_since = now;
        else if (!h.slots && h.lates <= kLateOn && now - h.off_since >= kOffAtLeast) h.slots = true;
        if (h.slots != was) {
            std::fprintf(stderr, "[perf] presents: %s (%d of the last 60 frames late on %d vsyncs)\n",
                         h.slots ? "the game holds the cadence again: each frame on its vsync"
                                 : "the game does not hold the cadence: each picture when ready, with less latency",
                         h.lates, n);
        }
    }
    return h.slots;
}

int64_t SlotFor(bool new_frame, int n, int64_t now, int64_t period, int64_t vsync) {
    Cadence& c = g_slots;
    const int64_t ready = now + g_margin.ns;
    const int64_t ahead = ready > vsync ? (ready - vsync + period - 1) / period : 0;
    const int64_t earliest = vsync + ahead * period;
    if (c.last != 0 && c.last < now - 4 * period * n) c = Cadence{};  // (nothing presented for a while: a new start)
    int64_t slot = std::max(earliest, c.last);
    if (!new_frame) return slot;
    const int64_t want = c.last_frame + (c.restart ? period : n * period);
    const bool missed = c.last_frame != 0 && want < earliest;
    const int64_t jump = missed ? earliest - want : 0;
    // (after a hitch, more than a period late, the cadence starts again from this frame: kept, the slots would stay late
    // by the whole hitch until the trim took it back)
    c.restart = missed && jump > period;
    if (c.last_frame != 0 && !missed) slot = std::max(slot, want);
    c.last_frame = slot;
    TrimNote(slot - ready, missed, jump, period);
    return slot;
}

}  // namespace

extern "C" {

void zax_present_set_deadline_query(int64_t (*query)(void)) { g_deadline_query = query; }
int zax_present_vsyncs(void) { return g_vsyncs.load(std::memory_order_relaxed); }
int zax_present_game_vblanks(void) { return mh4n::pacing::g_frame_vblanks.load(std::memory_order_relaxed); }

bool zax_pace_frame_pending(void) { return g_paced && g_slots.last_frame > zax_now_ns(); }

void zax_pace_before_present(bool new_frame, float fps_cap) {
    static const SetPresentTime set_time = EnvIs("ZAX_PRESENT_TIME", "MH4U_PRESENT_TIME", "0")
                                               ? nullptr
                                               : reinterpret_cast<SetPresentTime>(eglGetProcAddress("eglPresentationTimeANDROID"));
    const EGLSurface surface = eglGetCurrentSurface(EGL_DRAW);
    const EGLDisplay display = surface != EGL_NO_SURFACE ? eglGetCurrentDisplay() : EGL_NO_DISPLAY;
    if (display == EGL_NO_DISPLAY) return;  // (no surface current: nothing to time)
    const int64_t now = zax_now_ns();
    const int64_t period = zax_clock_period_ns(), vsync = zax_clock_vsync_ns();
    Sent* sent = Follow(display, surface, now, period);
    g_paced = false;
    if (set_time == nullptr || period <= 0 || vsync <= 0) {
        g_vsyncs.store(1, std::memory_order_relaxed);  // (no clock yet: shown when ready)
        return;
    }
    WorkOutMargin(now, period);
    const int n = CadenceNow(period, fps_cap);
    const bool slots = n >= 2 && HoldsCadence(new_frame, n, now, period);
    Tell(slots ? n : 1, period, now);
    g_vsyncs.store(slots ? n : 1, std::memory_order_relaxed);
    if (!slots) {
        g_slots = Cadence{};
        return;
    }
    g_paced = true;
    const int64_t slot = SlotFor(new_frame, n, now, period, vsync);
    g_slots.last = slot;
    if (sent != nullptr) sent->slot = slot;
    // (the time asked for is half a period before the slot's vsync: the compositor takes the buffer for that vsync)
    const auto ahead_us = static_cast<std::uint32_t>(std::max<int64_t>(0, slot - now) / 1000);
    set_time(display, surface, static_cast<EGLnsecsANDROID>(slot - period / 2));
    mh4n::pacing::Mark(mh4n::pacing::kAppPresentSlot, ahead_us);
}

}  // extern "C"
