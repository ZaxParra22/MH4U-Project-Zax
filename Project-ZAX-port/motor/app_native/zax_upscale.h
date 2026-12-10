// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// Motor Zax: the top screen scaled up sharply to the size it is shown at (zax_upscale.cpp, Motor Zax 0.4.63; the menu's
// Gráficos › Calidad › «Escalado adaptativo»: [Graphics] Upscale = fsr1 in mh4u-app.ini, its sharpness Fsr1Sharpness,
// the names the settings had). The game is drawn at the resolution the player chose and only then made larger: a lower
// resolution (less for the GPU, a cooler phone) keeps its edges. The method is AMD's FidelityFX Super Resolution 1.0
// (MIT: THIRD_PARTY_NOTICES), written for the Motor Zax in GL ES 3.1: its edge-adaptive 12-tap scaling (EASU) reads the
// picture with gathers, its weights and colours in half precision, and its sharpening (RCAS) goes straight into the
// window: two passes at the window's size where a copy would make three (through a picture of its own only while the
// colour filter is on or a render target is bound, where the filter then goes on it as on the game's own).
// Never with PS1 style (its pixels are meant to be blocks: checked as it draws), nor where the picture is shown at its
// size or smaller. The settings from any thread; the drawing on the main thread only (SDL's renderer's).
// (0.2.0-beta, Zax: «nativamente mejorar la resolución en x0.5 x1 x2 x3… nada de opciones de pulido o suavizado») Without
// FSR chosen, the top screen shown larger than it is drawn can take the Motor Zax's own reconstruction
// (zax_upscale_gl.cpp, Reconstruct: GL ES 3.0): the steps of the low resolutions drawn as the edges they stand for.
// (Zax, the same day: «ese arreglo visual quita fps, que se quede como opción… no activo predeterminadamente») The
// menu's Gráficos › Calidad › «Reconstrucción de bordes» turns it on ([Graphics] EdgeRebuild, 0 as it comes). The sharp
// squares (SmoothScale off) and PS1 style keep their own look; the Sharpness slider makes its edges steeper.
#pragma once

#include <SDL3/SDL.h>

struct ZaxPantalla;

// The settings (the menu, the start, the PC's panel): on, and the sharpness 0..1
void zax_upscale_set(bool on, float sharpness);
// (0.2.0-beta) The reconstruction's switch (any thread), and its state
void zax_upscale_rebuild_set(bool on);
bool zax_upscale_rebuild();
// `view` into `dst` of the window (win_w x win_h) scaled up sharply, and true; false: nothing drawn (off, not larger than
// its picture, PS1 style, a GPU without GL ES 3.1): draw it as before
bool zax_upscale_draw(SDL_Renderer* renderer, ZaxPantalla& view, const SDL_FRect& dst, int win_w, int win_h);
// The GL context was lost: made again when needed
void zax_upscale_reset();
