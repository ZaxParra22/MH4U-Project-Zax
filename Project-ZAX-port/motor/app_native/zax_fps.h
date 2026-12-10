// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// Motor Zax: the FPS counter's numbers (zax_fps.cpp). The game's own frames are counted (never the menus' redraws): their rate, their time, the slowest 1 %, the last 64 for the trace. On Android the
// plate is the app's own view above the game (ZaxPerf.java reads them by JNI); on a PC it is drawn in the overlay's
// ImGui frame. Every 30 s of play a [Info] perf line goes to the log (TRAER-LOG reads it back).
#pragma once

#include <stdbool.h>
#include <stdint.h>

#ifdef __cplusplus
extern "C" {
#endif

void zax_fps_set(bool visible, float fps_cap, bool spanish);  // the settings (any thread)
float zax_fps_cap(void);                                       // the FPS limit as last set (any thread)
// (0.4.71) The cap of a limit as the menu's Límite de FPS keeps it in the game's option «fps»: 0 the game's own 30, «Sin
// límite» (1000) the screen's own rate (60 while it is not known yet), else the limit itself
float zax_fps_limit_cap(int limit);
void zax_fps_resume(void);                                     // back in front: the history starts again
void zax_fps_frame(uint64_t ns);                               // host thread: the time between two of the game's pictures
void zax_fps_poll(void);                                       // host main thread, each loop pass
bool zax_fps_visible(void);                                    // the counter is on
void zax_fps_draw(float w, float h);                           // (PC) the plate, in the overlay's ImGui frame
bool zax_fps_rect(float r[4]);                                 // the plate as last drawn, in display pixels (the editor)
// (touch.cpp) where the layout in use has the plate (moved in the layout editor): its top left; false at its own place
void zax_fps_lugar(float x, float y);                          // (PC) the plate's place: fractions of the room it has
void zax_fps_lugar_leer(float* x, float* y);
bool touch_fps_place(float w, float h, float pw, float ph, float* x0, float* y0);

#ifdef __cplusplus
}
struct ImFont;
// (PC) the plate's fonts: the figures' (a bold monospace) and the words' (null: the frame's own)
extern "C" void zax_fps_fonts(ImFont* figures, ImFont* words);
#endif
