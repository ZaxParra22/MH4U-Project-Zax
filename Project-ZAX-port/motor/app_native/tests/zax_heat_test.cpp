// Motor Zax: the heat governor (zax_heat.cpp's zax_heat_step) and the job workers' pace (zax_job_poll.h), driven by hand.
//   sh tests/run_zax_heat_test.sh
#include <cmath>
#include <cstdio>

#include "../../mh4n/port/src/zax_job_poll.h"
#include "../zax_heat.h"

// (zax_heat.cpp's thread reads these; the tests never start it)
extern "C" float zax_pace_thermal_headroom(int) { return NAN; }
extern "C" int zax_pace_thermal_status(void) { return -1; }
extern "C" float zax_pace_battery_c(void) { return NAN; }

static int failures = 0;
#define CHECK(c, ...)                                         \
    do {                                                      \
        if (!(c)) {                                           \
            std::printf("FAIL %s:%d: ", __FILE__, __LINE__);  \
            std::printf(__VA_ARGS__);                         \
            std::printf("\n");                                \
            ++failures;                                       \
        }                                                     \
    } while (0)

// n looks, 2 s apart, all the same
static void looks(ZaxHeat& h, long long& t, int n, float headroom, int status, float battery, float gpu, bool allowed = true) {
    for (int i = 0; i < n; ++i) {
        ZaxHeatLook l{headroom, status, battery, gpu};
        t += 2000;
        zax_heat_step(&h, &l, t, allowed);
    }
}

int main() {
    {  // a cool phone stays cool and full
        ZaxHeat h{};
        long long t = 0;
        looks(h, t, 300, 0.4f, 0, 35.0f, 0.8f);
        CHECK(h.level == ZAX_HEAT_COOL && h.steps == 0, "cool: level %d steps %d", h.level, h.steps);
    }
    {  // the forecast nears the throttle with the GPU busy: hot within 4 s, one quarter step, then a second at very hot
        ZaxHeat h{};
        long long t = 0;
        looks(h, t, 1, 0.86f, 0, 38.0f, 0.8f);
        CHECK(h.level == ZAX_HEAT_COOL, "one look is not enough (%d)", h.level);
        looks(h, t, 1, 0.86f, 0, 38.0f, 0.8f);
        CHECK(h.level == ZAX_HEAT_HOT && h.steps == 1, "hot after two looks: level %d steps %d", h.level, h.steps);
        looks(h, t, 5, 0.97f, 1, 41.0f, 0.8f);  // (very hot, but the next step waits 45 s)
        CHECK(h.level == ZAX_HEAT_VERY_HOT && h.steps == 1, "very hot, the step waits: level %d steps %d", h.level, h.steps);
        looks(h, t, 20, 0.97f, 1, 41.0f, 0.8f);
        CHECK(h.steps == 2, "the second step after 45 s: %d", h.steps);
        // cooling: down a level a minute, a step back a minute after the last change, never a swing back and forth
        int changes = 0, steps_before = h.steps;
        for (int i = 0; i < 300; ++i) {
            looks(h, t, 1, 0.55f, 0, 37.0f, 0.6f);
            if (h.steps != steps_before) ++changes, steps_before = h.steps;
        }
        CHECK(h.level == ZAX_HEAT_COOL && h.steps == 0 && changes == 2, "cooled: level %d steps %d changes %d", h.level,
              h.steps, changes);
    }
    {  // hot with the CPU setting the pace: the resolution stays as chosen (it would cost the picture, not the heat)
        ZaxHeat h{};
        long long t = 0;
        looks(h, t, 60, 0.90f, 2, 43.0f, 0.3f);
        CHECK(h.level == ZAX_HEAT_HOT && h.steps == 0, "CPU-bound hot: level %d steps %d", h.level, h.steps);
    }
    {  // the menu's switch off: never a step, and a step already taken goes back
        ZaxHeat h{};
        long long t = 0;
        looks(h, t, 3, 0.90f, 2, 43.0f, 0.9f);
        CHECK(h.steps == 1, "a step: %d", h.steps);
        looks(h, t, 1, 0.90f, 2, 43.0f, 0.9f, false);
        CHECK(h.steps == 0, "switched off: %d", h.steps);
    }
    {  // a phone that says nothing but its battery: the battery alone
        ZaxHeat h{};
        long long t = 0;
        looks(h, t, 3, NAN, -1, 42.5f, 0.9f);
        CHECK(h.level == ZAX_HEAT_HOT && h.steps == 1, "battery 42.5: level %d steps %d", h.level, h.steps);
        // a temperature that hovers at the edge (41.9 .. 42.1) does not swing the level
        int changes = 0, level_before = h.level;
        for (int i = 0; i < 200; ++i) {
            looks(h, t, 1, NAN, -1, i % 2 ? 41.9f : 42.1f, 0.9f);
            if (h.level != level_before) ++changes, level_before = h.level;
        }
        CHECK(changes == 0, "at the edge the level held: %d changes", changes);
    }
    {  // the job workers' pace: while they find work, the shortest look; idle, twice the shortest and never more
        zax_job_poll::Pace p;
        long long now = 0, most = 0;
        bool idle = false;
        long long gap = p.Next(now, 1000000, 200000, &idle);
        CHECK(gap == 200000 && !idle, "first look: %lld", gap);
        for (int i = 0; i < 8; ++i) {  // straight back each time: 200, 400, 400 ...
            now = p.wake + 20000;
            gap = p.Next(now, 1000000, 200000, &idle);
            most = gap > most ? gap : most;
        }
        CHECK(gap == 400000 && idle, "idle: twice the shortest (%lld)", gap);
        CHECK(most == 400000, "never more than twice the shortest (%lld): a job waits 200 us more at most", most);
        now = p.wake + 900000;  // (it worked for 0.9 ms)
        gap = p.Next(now, 1000000, 200000, &idle);
        CHECK(gap == 200000 && !idle, "worked: the shortest again (%lld)", gap);
        // a second of idling: 5000 looks at 200 us before, how many now
        zax_job_poll::Pace q;
        long long tt = 0, wakes = 0;
        while (tt < 1000000000LL) {
            const long long g = q.Next(tt, 1000000, 200000, nullptr);
            tt += g + 20000;
            ++wakes;
        }
        CHECK(wakes < 2600, "an idle second: %lld looks (5000 before)", wakes);
        std::printf("job workers: an idle second takes %lld looks (5000 at 200 us before); a job waits 200 us more at most\n", wakes);
    }
    std::printf(failures ? "%d FAILED\n" : "all passed\n", failures);
    return failures ? 1 : 0;
}
