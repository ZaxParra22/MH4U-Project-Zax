// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// Motor Zax: what the parts of the frame's pace (zax_pace.h) tell one another.
#pragma once

#include <stdbool.h>
#include <stddef.h>
#include <stdint.h>
#include <sys/types.h>

#ifdef __cplusplus
extern "C" {
#endif

// ---- zax_pace_clock.cpp: the display's clock
void zax_clock_start(void);             // its thread (once)
int64_t zax_clock_period_ns(void);      // the vsync period (0 while not known)
int64_t zax_clock_vsync_ns(void);       // a recent vsync's time, CLOCK_MONOTONIC (0 while not known)
int64_t zax_clock_lead_ns(void);        // how long before its vsync a buffer has to be queued, as the system's frame
                                        // timelines say (Android 13+; 0 while not known)
uint32_t zax_clock_rate_changes(void);  // one more each time the display changes its rate

// ---- zax_pace_watch.c: the phone's heat as the system says it (zax_heat.cpp)
float zax_pace_thermal_headroom(int forecast_s);  // the system's forecast that many seconds on (1.0: it throttles hard); NAN
float zax_pace_battery_c(void);                   // the battery's temperature in C; NAN where nothing says

// ---- zax_pace_present.cpp: the presents' times
void zax_present_set_deadline_query(int64_t (*query)(void));
int zax_present_vsyncs(void);           // the vsyncs a game frame took at the last present (1: shown when ready; 0: none)
int zax_present_game_vblanks(void);     // the emulated VBlanks a game frame takes as the hooks pace it (0: its own clock)

// ---- zax_pace_threads.c: the frame threads
pid_t zax_threads_tid(int role);        // the latest thread of that role (0: none yet)
void zax_threads_start(void);           // the placing thread (once)
void zax_threads_describe(char* out, size_t size);  // what is in force, for the minute's line

// ---- zax_pace_watch.c: the minute's lines
void zax_watch_start(void);             // its thread (once)
int64_t zax_now_ns(void);               // CLOCK_MONOTONIC
// An environment setting by its Motor Zax name, else by its older MH4U_* name (NULL: neither is set)
const char* zax_env(const char* name, const char* old_name);

#ifdef __cplusplus
}
#endif
