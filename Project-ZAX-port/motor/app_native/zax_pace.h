// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// Motor Zax: the frame's pace (Motor Zax 0.4.61, written for it). One module for everything that times a frame on
// Android, in four parts that share zax_pace_internal.h:
//   zax_pace_clock.cpp    the display's clock (Choreographer), for the game's VBlank and the presents; the surface's vote
//   zax_pace_present.cpp  each buffer's presentation time on that clock, when the FPS limit keeps a cadence
//   zax_pace_threads.c    the threads a frame rests on: their priority, their cores and the system's performance session
//   zax_pace_watch.c      the minute's [perf] and [mem] lines in log.txt, the build ids, the thermal status
// The settings come from the environment (launch.txt's env=); the names are ZAX_*, and the older MH4U_* names are still
// read where one existed, so a test setup keeps working.
#pragma once

#include <stdbool.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

// The threads a frame rests on (each says which it is with zax_pace_thread)
enum {
    ZAX_PACE_GAME,     // the guest's code (mh4u-game)
    ZAX_PACE_RENDER,   // the runtime's renderer (mh4n-render), when it has a thread of its own
    ZAX_PACE_PRESENT,  // the app's loop that draws the window and presents it
    ZAX_PACE_ROLES
};

// ---- the start
// Once, on the presenting thread, when the window is made: the display's clock and the threads' placing start.
// deadline_query: the display's presentation deadline (ns, 0 if not known) from the activity, asked when the rate changes.
void zax_pace_start(int64_t (*deadline_query)(void));
// The calling thread carries that part of every frame. Cheap to call again (a thread-local check).
void zax_pace_thread(int role);

// ---- the limit
// The frame rate the frames are timed for (the settings' limit; the screen's rate when there is none): the performance
// session's target. fps <= 0: unchanged.
void zax_pace_set_fps(float fps);
float zax_pace_fps(void);
// The surface's frame-rate vote to the system (window: an SDL_Window*, or NULL for the one given before; fps <= 0: the
// vote given before), and the same vote again (the surface may be a new one).
void zax_pace_vote(void* sdl_window, float fps);
void zax_pace_vote_again(void);

// ---- each present (the presenting thread)
// Before SDL_RenderPresent: the buffer's presentation time. new_frame: it carries a new game frame; fps_cap: the limit.
void zax_pace_before_present(bool new_frame, float fps_cap);
// After it, every pass of the presenting loop: the frame threads' work for the session, the first picture's placing.
void zax_pace_after_present(bool new_frame);
// A buffer with a new game frame waits for its vsync to come (a present with nothing new now would only take a buffer)
bool zax_pace_frame_pending(void);

// ---- the app's life
void zax_pace_resume(void);  // back in the foreground: the vote again, the threads placed again

// ---- for the rest of the app
int zax_pace_thermal_status(void);  // 0 none, 1 light, 2 moderate, 3 severe and up; -1 where the phone does not say

#ifdef __cplusplus
}
#endif
