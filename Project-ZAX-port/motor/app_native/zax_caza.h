// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): the hunt's aids over the top screen (zax_caza.cpp), drawn our way since 0.4.33: each
// large monster's health as "the thread of life" (its name in spaced capitals and a thin glowing line that drops at a
// hit, leaves the part lost lit for a moment and gives off embers), and each hit's damage in its own figures, weighed
// against the hunt's (red twice the usual or more, yellow the usual, white half or less), popping in and bursting into
// sparks. What they show is what the runtime reads of the game (mh4n port/src/hunt_aids.h); they go on Dear ImGui's
// background list in the overlay's own frame (zax_hunt_overlay.h), and draw nothing while their option is off.
#pragma once

#include <SDL3/SDL.h>

struct ImFont;

// The numbers' figures (Crimson Text Bold Italic's digits, zax_hunt_digits.h); without them no number is drawn
void zax_caza_cifras(ImFont* fuente);
// Over a top screen drawn at `arriba` (window pixels)
void zax_caza_numeros(const SDL_FRect& arriba);
void zax_caza_barras(const SDL_FRect& arriba);
// (PC, the layout editor) The monster's bar's block as it would be drawn now for one monster, in window pixels
bool zax_caza_caja_barras(const SDL_FRect& arriba, SDL_FRect* caja);

// (zax_hunt_overlay.h) Where the layout editor (ZaxHudLayoutPanel) put the bars: their block's top right corner, fractions
// of the top screen's picture (left as they are while the bars keep their own place), and their size (1 as they come);
// whether that editor is open; whether it hid them
extern "C" bool zax_bars_place(float* x, float* y, float* k);
extern "C" bool zax_bars_editing();
extern "C" bool zax_bars_hidden();
// (and as kept: thousandths of the picture, -1 their own place)
extern "C" int zax_hunt_bars_x();
extern "C" int zax_hunt_bars_y();
