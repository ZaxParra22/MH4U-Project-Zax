// Motor Zax: the pace of the game's job workers' looks for work (hooks.cpp JobPollSleep; Motor Zax 0.4.63). Header only:
// the logic alone, so the tests (app_native/tests/zax_job_poll_test.cpp) drive it with their own clock.
//
// The game's job workers sleep 1 ms between their looks for work; the port shortens that to job_poll_us (200 us on the
// phones, above 60 FPS) because the game's main thread waits on them every frame. A worker that wakes, finds nothing and
// sleeps again within kIdleNs did not need that look: its next sleep is twice the shortest (kIdleTimes), never more, so
// a job that comes while it sleeps waits at most that (200 us more than before, at most, and the frame's jobs that come
// one after another are picked up at the shortest); a worker that found work (it stayed awake longer) looks again at the
// shortest. Half the wakes of an idle worker (each a guest thread switch on the game's own thread, and a core kept out
// of its idle state), and no frame rate lost: the most FPS stay the most FPS.
#pragma once

#include <algorithm>
#include <cstdint>

namespace zax_job_poll {

struct Pace {
    static constexpr std::int64_t kIdleNs = 150000;  // (a worker's look that found nothing takes some tens of us)
    static constexpr std::int64_t kIdleTimes = 2;    // an idle worker's sleep: twice the shortest, at most
    std::int64_t wake = 0;  // when the last sleep was to end (0: none yet)
    std::int64_t gap = 0;   // that sleep
    // The sleep for a look at `now` (ns) that asked `asked` (the game's 1 ms), the shortest `fast` (job_poll_us); *idle:
    // the look before found nothing (the worker came straight back)
    std::int64_t Next(std::int64_t now, std::int64_t asked, std::int64_t fast, bool* idle) {
        const bool nothing = wake != 0 && now - wake < kIdleNs;
        gap = nothing ? std::min({asked, fast * kIdleTimes, std::max(fast, gap * 2)}) : fast;
        wake = now + gap;
        if (idle != nullptr) *idle = nothing;
        return gap;
    }
};

}  // namespace zax_job_poll
