// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// Motor Zax: the phone kept at a heat its clocks hold (zax_heat.c, Motor Zax 0.4.63). A phone that gets too hot lowers
// its own clocks, hard and unevenly: the frame rate drops and swings, and the picture stutters. The engine looks ahead
// (the system's forecast of its thermal headroom 10 s on, its thermal status, the battery's temperature) and keeps it
// from getting there, by the least that shows:
//   - always, at no cost to the picture: the game never draws more frames than the screen shows (hooks.cpp: "Sin limite"
//     at the screen's own rate), and its job workers look for work less often while there is none (zax_job_poll.h);
//   - hot, with the GPU the busy part: the resolution a quarter step below what the player chose (two at most), one step
//     at most every 45 s, and back up one step a minute after it has cooled. Never when the CPU sets the pace (a lower
//     resolution would cost the picture and not the heat), and never with the menu's «Bajar un paso si el teléfono se
//     calienta» off;
//   - hot, whatever sets the pace: the job workers back to the game's own millisecond between looks.
// Every change goes to the log as a [heat] line, and the minute's [perf] line says where it stands.
#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

enum { ZAX_HEAT_COOL, ZAX_HEAT_WARM, ZAX_HEAT_HOT, ZAX_HEAT_VERY_HOT };

// What one look at the phone gave: the headroom forecast (1.0: the point it throttles hard; NAN where the phone does not
// say), the thermal status (0 none .. 6; -1 where it does not say), the battery's temperature in C (NAN: unknown) and
// the GPU's share of the time (0..1; NAN while not measured)
typedef struct {
    float headroom;
    int status;
    float battery_c;
    float gpu_share;
} ZaxHeatLook;

// The governor itself (a plain value: tests/zax_heat_test.c drives it by hand)
typedef struct {
    int level;           // ZAX_HEAT_*
    int steps;           // quarter steps of resolution held down (0..2)
    int up_run, down_run;
    int64_t steps_at_ms; // when the steps last changed (0: never)
    int raw;             // the last look's level, before the waits
} ZaxHeat;

// One look (every 2 s): the level and the steps move by it. steps_allowed: the menu's switch.
void zax_heat_step(ZaxHeat* h, const ZaxHeatLook* look, int64_t now_ms, bool steps_allowed);

// The running engine's: its thread (once, after zax_pace_start), what it holds now, and a few words for the [perf] line
void zax_heat_start(void);
int zax_heat_level(void);
int zax_heat_steps(void);
void zax_heat_allow_steps(bool on);  // (zax_render_settings.h: the menu's switch)
void zax_heat_describe(char* out, size_t size);

#ifdef __cplusplus
}
#endif
