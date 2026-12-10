// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// Motor Zax: what our own pass (zax_upscale.cpp) does with SDL's renderer around the game's top screen:
// its upright size, its picture drawn upright into a texture of ours, and a picture of ours shown in its place.
#pragma once

#include <SDL3/SDL.h>

#include "zax_pantallas.h"

namespace zax_sdl {

// The renderer drawing into `into` while this lives, then back into whatever it drew into before.
class TargetScope {
public:
    TargetScope(SDL_Renderer* renderer, SDL_Texture* into) : renderer_(renderer), before_(SDL_GetRenderTarget(renderer)) {
        SDL_SetRenderTarget(renderer_, into);
    }
    ~TargetScope() { SDL_SetRenderTarget(renderer_, before_); }
    TargetScope(const TargetScope&) = delete;
    TargetScope& operator=(const TargetScope&) = delete;

private:
    SDL_Renderer* renderer_;
    SDL_Texture* before_;
};

// The top screen's size upright: a render target's from its layout, a texture's as it is
inline void UprightSize(const ZaxPantalla& view, int* w, int* h) {
    *w = view.destino ? static_cast<int>(view.forma.UprightWidth()) : view.ancho;
    *h = view.destino ? static_cast<int>(view.forma.UprightHeight()) : view.alto;
}

// The top screen upright at w x h into `into` (an SDL render target), sent to the GPU at once: GL passes of ours that
// read the texture next find it complete
inline void DrawUprightInto(SDL_Renderer* renderer, SDL_Texture* into, ZaxPantalla& view, int w, int h) {
    {
        TargetScope target(renderer, into);
        zax_pantalla_derecha(view, w, h);
    }
    SDL_FlushRenderer(renderer);
}

// A w x h picture of ours shown where the top screen goes (`dst` of the window), the way the top screen is shown
inline void ShowAsTopScreen(SDL_Texture* picture, int w, int h, const SDL_FRect& dst, int win_w, int win_h) {
    ZaxPantalla as_top;
    as_top.arriba = true;
    as_top.textura = picture;
    as_top.ancho = w;
    as_top.alto = h;
    as_top.fuente = {0.0f, 0.0f, static_cast<float>(w), static_cast<float>(h)};
    zax_pantalla_dibujar(as_top, dst, win_w, win_h);
}

}  // namespace zax_sdl
