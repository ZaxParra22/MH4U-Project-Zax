// (0.2.0-beta 135) The dynamic resolution's governor (zax_scale_governor.h) with the renderer's waits for the GPU:
//   c++ -std=c++20 -I.. zax_scale_governor_test.cpp -o /tmp/g && /tmp/g
// The cases are the POCO X5 Pro's measured ones (per-pass timestamps and the pacing trace of 1-12-2026).
#include <cstdio>
#include <cstdlib>

#include "zax_scale_governor.h"

static int fails = 0;
static void check(bool ok, const char* what) {
    std::printf("%s %s\n", ok ? "ok  " : "FAIL", what);
    fails += ok ? 0 : 1;
}

// `seconds` of frames of `frame_ms`, each with `span_ms` of the GPU's span and `wait_ms` of the renderer waiting for it;
// the scale it ends at (starting at `q`)
static int run(ZaxScaleGovernor& g, int q, double frame_ms, double span_ms, double wait_ms, int seconds, int fps = 60,
               int lo = 4, int hi = 12) {
    const int frames = static_cast<int>(seconds * 1000.0 / frame_ms);
    for (int i = 0; i < frames; ++i) {
        q = g.sample(static_cast<std::uint64_t>(frame_ms * 1e6), static_cast<std::uint64_t>(span_ms * 1e6),
                     static_cast<std::uint64_t>(wait_ms * 1e6), q, lo, hi, fps);
    }
    return q;
}

int main() {
    {
        // The Arena at x2 (8 quarters): 15.8 ms frames for a 60 FPS target, the GPU's span the whole frame (7.5 ms of work
        // and 8.3 of idle), the renderer never waiting for it: the processor is the limit, the scale stays
        ZaxScaleGovernor g;
        check(run(g, 8, 15.8 * 1.15, 15.8 * 1.15, 0.0, 20) == 8, "processor the limit, GPU span inflated by idle: no step down");
    }
    {
        // Before the change the same windows took the scale down: the old reading (span 100 %) is what the waits now overrule;
        // with the renderer waiting 30 % of each frame the GPU is the limit and the scale goes down
        ZaxScaleGovernor g;
        const int q = run(g, 12, 25.0, 24.0, 7.5, 6);
        check(q < 12 && q >= 4, "GPU the limit (renderer waiting 30 %): steps down");
    }
    {
        // Frames that fit (14 ms for 60 FPS) and no wait for the GPU: up a quarter after the windows of room
        ZaxScaleGovernor g;
        const int q = run(g, 8, 14.0, 14.0, 0.0, 20);
        check(q == 9, "room and no wait (span inflated): one quarter up after 15 s");
    }
    {
        // Frames that fit, but the renderer waits for the GPU now and then (3 %): no step up (the GPU is near its end)
        ZaxScaleGovernor g;
        const int q = run(g, 8, 14.0, 13.0, 0.42, 20);
        check(q == 8, "room but the renderer waits for the GPU: no step up");
    }
    {
        // A phone without GPU timestamps (span 0) whose renderer waits for the GPU: down
        ZaxScaleGovernor g;
        const int q = run(g, 10, 30.0, 0.0, 9.0, 6);
        check(q < 10, "no timestamps, renderer waiting: steps down");
    }
    {
        // A phone without GPU timestamps, slow frames, no wait: the processor, the scale stays
        ZaxScaleGovernor g;
        const int q = run(g, 10, 30.0, 0.0, 0.0, 10);
        check(q == 10, "no timestamps, no wait: the scale stays");
    }
    std::printf("%s (%d failed)\n", fails ? "SOME FAILED" : "all right", fails);
    return fails ? 1 : 0;
}
