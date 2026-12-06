// Motor Zax: host tests of the frame's pace (zax_pace_clock.cpp, zax_pace_present.cpp), on a PC: the display's clock fed
// by hand, and the presents' times for frames that come on time, early, late or after a hitch. tests/run_zax_pace_test.sh
// builds and runs them (stand-ins for Android's headers in tests/stub).
#include <cmath>
#include <cstdint>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <vector>

#include <EGL/egl.h>
#include <EGL/eglext.h>

#include "mh4n/pacing_trace.h"
#include "zax_pace.h"
#include "zax_pace_internal.h"

extern "C" {
void zax_clock_test_vsync(int64_t t, int64_t lead);
void zax_clock_test_rate(int64_t period);
int zax_clock_test_pair_taken(void);
void zax_clock_test_next_pair(void);
}

namespace {

int g_failures = 0;
#define CHECK(cond, ...)                                  \
    do {                                                  \
        if (!(cond)) {                                    \
            ++g_failures;                                 \
            std::printf("FAIL %s:%d: ", __FILE__, __LINE__); \
            std::printf(__VA_ARGS__);                     \
            std::printf("\n");                            \
        }                                                 \
    } while (0)

constexpr int64_t kMs = 1000000;
constexpr int64_t k120 = 8333333, k60 = 16666667;

// ---- the clock: a pair of vsyncs at a time, as its thread takes them
void Pair(int64_t& t, int64_t gap, int64_t lead = 0) {
    zax_clock_test_next_pair();
    zax_clock_test_vsync(t, lead);
    t += gap;
    zax_clock_test_vsync(t, lead);
    t += 200 * kMs;
}

void TestClock() {
    int64_t t = 1000 * kMs;
    for (int i = 0; i < 5; ++i) Pair(t, k120, 11 * kMs);
    CHECK(std::llabs(zax_clock_period_ns() - k120) < 20000, "120 Hz: %lld", (long long)zax_clock_period_ns());
    CHECK(zax_clock_lead_ns() == 11 * kMs, "lead %lld", (long long)zax_clock_lead_ns());
    const uint32_t changes = zax_clock_rate_changes();
    Pair(t, 2 * k120);  // (a vsync slept through, once)
    CHECK(std::llabs(zax_clock_period_ns() - k120) < 20000, "a missed vsync is not a new rate: %lld",
          (long long)zax_clock_period_ns());
    Pair(t, k120);
    Pair(t, k60);  // (the panel at 60 Hz now: two pairs in a row say so)
    Pair(t, k60);
    CHECK(std::llabs(zax_clock_period_ns() - k60) < 20000, "60 Hz: %lld", (long long)zax_clock_period_ns());
    CHECK(zax_clock_rate_changes() != changes, "the rate change is counted");
    Pair(t, k120);
    Pair(t, k120);
    CHECK(std::llabs(zax_clock_period_ns() - k120) < 20000, "back at 120 Hz: %lld", (long long)zax_clock_period_ns());
    // the system says the rate: taken at once, and a missed vsync after it is not a new rate
    zax_clock_test_rate(k60);
    CHECK(zax_clock_period_ns() == k60, "the system's 60 Hz at once: %lld", (long long)zax_clock_period_ns());
    Pair(t, 2 * k60);
    CHECK(zax_clock_period_ns() == k60, "missed vsync with the system's rate: %lld", (long long)zax_clock_period_ns());
    Pair(t, 9 * kMs, 7 * kMs);  // (a shorter lead: the least of the last eight)
    CHECK(zax_clock_lead_ns() == 7 * kMs, "lead %lld", (long long)zax_clock_lead_ns());
    std::printf("clock: ok so far (%d failures)\n", g_failures);
}

}  // namespace

// ---- the presents: a fake time, a fake display clock and a fake EGL
namespace fake {
int64_t now = 0;
int64_t period = k120;
int64_t vsync0 = 0;  // a vsync of the grid
std::vector<int64_t> times;  // the presentation times given
}  // namespace fake

extern "C" {
int64_t test_now_ns(void) { return fake::now; }
}

namespace {
EGLBoolean FakeSetTime(EGLDisplay, EGLSurface, EGLnsecsANDROID t) {
    fake::times.push_back(t);
    return EGL_TRUE;
}
}  // namespace

extern "C" {
EGLDisplay eglGetCurrentDisplay(void) { return reinterpret_cast<EGLDisplay>(1); }
EGLSurface eglGetCurrentSurface(EGLint) { return reinterpret_cast<EGLSurface>(1); }
const char* eglQueryString(EGLDisplay, EGLint) { return ""; }
EGLBoolean eglSurfaceAttrib(EGLDisplay, EGLSurface, EGLint, EGLint) { return EGL_FALSE; }
__eglMustCastToProperFunctionPointerType eglGetProcAddress(const char* name) {
    if (std::strcmp(name, "eglPresentationTimeANDROID") == 0)
        return reinterpret_cast<__eglMustCastToProperFunctionPointerType>(&FakeSetTime);
    return nullptr;
}
}

namespace {

// The present of a frame that took `work` ns since the last; the grid's vsync is every fake::period
int64_t PresentFrame(int64_t at, bool new_frame, float cap) {
    fake::now = at;
    const size_t before = fake::times.size();
    zax_pace_before_present(new_frame, cap);
    return fake::times.size() > before ? fake::times.back() : -1;
}

bool OnGrid(int64_t t) {  // (half a period before a vsync of the grid)
    const int64_t slot = t + fake::period / 2;
    const int64_t off = ((slot - fake::vsync0) % fake::period + fake::period) % fake::period;
    return off < 1000 || fake::period - off < 1000;
}

void TestCadence() {
    mh4n::pacing::g_vblank_lock_ns.store(-1);  // (the game by its own clock: the limit sets the cadence)
    fake::times.clear();
    // 30 FPS on 120 Hz: 4 vsyncs a frame; the frames come on the game's own 33.3 ms clock, each up to 3 ms early or late
    const int64_t start = 2000 * kMs;
    int64_t t = start;
    std::srand(7);
    int64_t last = -1;
    int even = 0, odd = 0;
    for (int i = 0; i < 600; ++i) {
        t = start + i * 33333333LL + (std::rand() % 6000 - 3000) * 1000LL;
        const int64_t shown = PresentFrame(t, true, 30.f);
        CHECK(shown > 0, "frame %d given a time", i);
        CHECK(OnGrid(shown), "frame %d on the grid", i);
        if (last > 0) {
            const int64_t vs = (shown - last + fake::period / 2) / fake::period;
            if (vs == 4) ++even;
            else ++odd;
        }
        last = shown;
    }
    CHECK(zax_present_vsyncs() == 4, "cadence %d", zax_present_vsyncs());
    CHECK(odd <= 3, "frames off the cadence: %d of %d", odd, even + odd);
    std::printf("cadence 30 on 120 Hz: %d frames at 4 vsyncs, %d otherwise\n", even, odd);
    // a hitch of 60 ms: shown late once, the cadence on from there
    t += 33333333 + 60 * kMs;
    const int64_t after_hitch = PresentFrame(t, true, 30.f);
    t += 33333333;
    const int64_t next = PresentFrame(t, true, 30.f);
    CHECK((next - after_hitch + fake::period / 2) / fake::period <= 4, "after a hitch: %lld vsyncs",
          (long long)((next - after_hitch) / fake::period));
    // a buffer with nothing new goes into the latest slot
    t += 5 * kMs;
    const int64_t ui = PresentFrame(t, false, 30.f);
    // (the latest slot, or the first one far enough ahead for it: never one too soon)
    CHECK(ui >= next && ui - next <= fake::period, "a menu's buffer at the latest slot or the next free (%lld vs %lld)",
          (long long)ui, (long long)next);
    // no limit: no times, shown when ready
    t += 30 * kMs;
    CHECK(PresentFrame(t, true, 240.f) < 0, "no limit: no time given");
    CHECK(zax_present_vsyncs() == 1, "no limit: cadence 1");
}

// (135) A game that does not hold its cadence: its buffers go out when ready (no time given, less latency); back on the
// slots once it holds the cadence again
void TestHolds() {
    mh4n::pacing::g_vblank_lock_ns.store(-1);
    fake::times.clear();
    int64_t t = 9000 * kMs;
    int timed = 0;
    for (int i = 0; i < 200; ++i) {  // 60 FPS asked on 120 Hz (2 vsyncs), two frames in three 26 ms late on it
        t += (i % 3 != 0) ? 26 * kMs : 16666667;
        if (PresentFrame(t, true, 60.f) >= 0 && i >= 120) ++timed;
    }
    CHECK(timed == 0, "not holding the cadence: %d of the last 80 frames still timed", timed);
    CHECK(zax_present_vsyncs() == 1, "not holding the cadence: shown when ready (%d)", zax_present_vsyncs());
    int back_at = -1;
    for (int i = 0; i < 1400; ++i) {  // on time again: back after 15 s off at the least (135)
        t += 16666667 + (i % 2 ? 1 : -1) * 1500 * 1000LL;
        if (PresentFrame(t, true, 60.f) >= 0 && back_at < 0) back_at = i;
    }
    CHECK(back_at > 600 && back_at <= 1000, "the slots again after %d frames on time (15 s off at the least)", back_at);
    CHECK(zax_present_vsyncs() == 2, "holding the cadence: 2 vsyncs a frame (%d)", zax_present_vsyncs());
    std::printf("holds: no slots while two thirds of the frames are late, slots again after %d frames on time\n", back_at);
    // (135) 7 to 12 late frames of 60 (the phones' logs: it went off and on every second) keep the cadence: no turn
    int turns = 0, before = zax_present_vsyncs();
    for (int i = 0; i < 3000; ++i) {
        t += (i % 6 == 5) ? 26 * kMs : 16666667;
        PresentFrame(t, true, 60.f);
        if (zax_present_vsyncs() != before) ++turns, before = zax_present_vsyncs();
    }
    CHECK(turns == 0 && zax_present_vsyncs() == 2, "a frame in six late: the cadence turned %d times", turns);
    std::printf("holds: a frame in six late keeps the cadence (%d turns in 3000 frames)\n", turns);
}

void TestTrim() {
    // the game on its VBlank held on the display's: 2 VBlanks of 16.7 ms a frame = 4 vsyncs at 120 Hz. Each frame starts
    // at its VBlank (the display's vsync plus the lock) and is ready 5 ms later: the VBlank should move later until the
    // frames have about 2 ms to spare, never by more than a quarter of a period at a time, with no frame missing its slot
    mh4n::pacing::g_vblank_lock_ns.store(0);
    mh4n::pacing::g_frame_vblanks.store(2);
    mh4n::pacing::g_vblank_period_ns.store(16666667);
    fake::times.clear();
    const int64_t base = fake::vsync0 + 20000 * fake::period;
    int64_t lock_before = 0, biggest_step = 0, last = -1;
    int misses = 0;
    std::srand(11);
    for (int i = 0; i < 3000; ++i) {
        const int64_t lock = mh4n::pacing::g_vblank_lock_ns.load();
        const int64_t t = base + 4LL * i * fake::period + lock + 5 * kMs + (std::rand() % 1000 - 500) * 1000LL;
        const int64_t shown = PresentFrame(t, true, 30.f);
        if (last > 0 && i > 1500 && (shown - last + fake::period / 2) / fake::period != 4) ++misses;
        last = shown;
        const int64_t now_lock = mh4n::pacing::g_vblank_lock_ns.load();
        const int64_t step = ((now_lock - lock_before) % fake::period + fake::period) % fake::period;
        if (step > biggest_step) biggest_step = step;
        lock_before = now_lock;
    }
    const int64_t lock = mh4n::pacing::g_vblank_lock_ns.load();
    CHECK(zax_present_vsyncs() == 4, "VBlank cadence %d", zax_present_vsyncs());
    CHECK(lock > 2 * kMs && lock < 7 * kMs, "the VBlank moved later by what the frames had to spare (%lld)", (long long)lock);
    CHECK(biggest_step <= fake::period / 4 + 1000, "a step of %lld at most a quarter period", (long long)biggest_step);
    CHECK(misses == 0, "%d frames off the cadence once settled", misses);
    std::printf("trim: the VBlank %.2f ms after the vsync, steps up to %.2f ms, %d misses once settled\n", lock / 1e6,
                biggest_step / 1e6, misses);
    mh4n::pacing::g_vblank_lock_ns.store(-1);
    mh4n::pacing::g_frame_vblanks.store(0);
}

}  // namespace

// The fake display clock for the present tests (the clock's own tests above use the real one: see the build script)
int main() {
    TestClock();
    // From here the presents read the clock as the tests set it
    fake::vsync0 = 1000 * kMs;
    zax_clock_test_rate(k120);
    {
        int64_t t = fake::vsync0;
        for (int i = 0; i < 4; ++i) {
            zax_clock_test_next_pair();
            zax_clock_test_vsync(t, 9 * kMs);
            zax_clock_test_vsync(t + k120, 9 * kMs);
            t += 25 * k120;
        }
    }
    fake::period = zax_clock_period_ns();
    fake::vsync0 = zax_clock_vsync_ns();
    TestCadence();
    TestHolds();
    TestTrim();
    std::printf("%s (%d failures)\n", g_failures ? "FAILED" : "all passed", g_failures);
    return g_failures ? 1 : 0;
}
