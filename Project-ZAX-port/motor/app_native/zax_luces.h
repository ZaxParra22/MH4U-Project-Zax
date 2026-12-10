// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax: the lights over the hunt's picture, the phone's and the PC's (zax_main.cpp, pc/motor/zax_pc_main.cpp):
// the lock-on's light and the great sword's chain halo, drawn with the SDL renderer over the top screen's picture, under
// the touch screen's panel and the controls. (0.0.1 for PC: moved here from zax_main.cpp as they were, for both.)
#pragma once

#include <SDL3/SDL.h>

#include <algorithm>
#include <cmath>

#include "hooks.h"
#include "hunt_aids.h"

namespace zax_luces {

// (Project ZAX) The lock-on's light: a point of light on the monster the camera follows (Port::HuntAids::LockMark: the
// middle of its body, or (0.2.0-beta) the part chosen on the wheel of parts), only with the lock_light option a mod turns
// on. Over the top screen's picture and under the touch screen's panel and the controls. Three fans of rings: a faint
// dark seat that keeps it readable on snow and sky, the glow (added, as light is) and the bright point. (0.2.0-beta, Zax:
// «que el punto blanco sea más pequeño, pequeño y sutil») about half its old size, and fainter: the point 1 of the
// 3DS's pixels across its middle, its glow gone by 4.
inline void LuzDeFijado(SDL_Renderer* r, const SDL_FRect& arriba) {
    float fx = 0, fy = 0;
    if (arriba.w <= 0 || arriba.h <= 0 || !Port::HuntAids::LockMark(&fx, &fy)) return;
    const float u = std::clamp(arriba.h / 240.f, .75f, 8.f);  // (one of the 3DS's pixels on this window)
    const float cx = arriba.x + fx * arriba.w, cy = arriba.y + fy * arriba.h;
    struct Anillo {
        float radio, alfa;  // (the radius in 3DS pixels)
    };
    constexpr int kLados = 36, kMax = 5;
    const auto abanico = [&](const Anillo* anillos, int n, float rr, float gg, float bb, SDL_BlendMode modo) {
        SDL_Vertex v[kMax * kLados + 1];
        int idx[3 * kLados + 6 * kLados * (kMax - 1)];
        v[0] = SDL_Vertex{SDL_FPoint{cx, cy}, SDL_FColor{rr, gg, bb, anillos[0].alfa}, SDL_FPoint{0, 0}};
        for (int a = 1; a < n; ++a)
            for (int k = 0; k < kLados; ++k) {
                const float ang = 6.28318531f * k / kLados, radio = anillos[a].radio * u;
                v[1 + (a - 1) * kLados + k] = SDL_Vertex{SDL_FPoint{cx + radio * std::cos(ang), cy + radio * std::sin(ang)},
                                                         SDL_FColor{rr, gg, bb, anillos[a].alfa}, SDL_FPoint{0, 0}};
            }
        int m = 0;
        for (int k = 0; k < kLados; ++k) {
            const int sig = (k + 1) % kLados;
            idx[m++] = 0, idx[m++] = 1 + k, idx[m++] = 1 + sig;
            for (int a = 1; a + 1 < n; ++a) {
                const int p = 1 + (a - 1) * kLados + k, q = 1 + (a - 1) * kLados + sig;
                idx[m++] = p, idx[m++] = p + kLados, idx[m++] = q;
                idx[m++] = q, idx[m++] = p + kLados, idx[m++] = q + kLados;
            }
        }
        SDL_SetRenderDrawBlendMode(r, modo);
        SDL_RenderGeometry(r, nullptr, v, 1 + (n - 1) * kLados, idx, m);
    };
    static constexpr Anillo kAsiento[] = {{0, .24f}, {1.9f, .20f}, {3.6f, 0}};
    static constexpr Anillo kBrillo[] = {{0, .50f}, {1.2f, .36f}, {2.4f, .12f}, {3.9f, 0}};
    static constexpr Anillo kPunto[] = {{0, .92f}, {.95f, .92f}, {1.55f, 0}};
    SDL_BlendMode antes = SDL_BLENDMODE_NONE;
    SDL_GetRenderDrawBlendMode(r, &antes);
    abanico(kAsiento, 3, .03f, .03f, .04f, SDL_BLENDMODE_BLEND);
    abanico(kBrillo, 4, 1.f, .98f, .92f, SDL_BLENDMODE_ADD);
    abanico(kPunto, 3, 1.f, 1.f, 1.f, SDL_BLENDMODE_BLEND);
    SDL_SetRenderDrawBlendMode(r, antes);
}

// (0.2.0-beta 122, Zax approved docs/propuestas/2026-11-30-gran-espada-cadena.png: «el cazador brilla según la carga»)
// The great sword's new chain («Ataques»): a soft halo around the hunter while he charges, its colour by the level
// (white, yellow, orange; red for the absolute slash), and the absolute's impact: the top screen's picture flashes white
// to red and fades in a fifth of a second. Over the picture, under the panel and the controls, as the lock-on's light.
inline void HaloDeCadena(SDL_Renderer* r, const SDL_FRect& arriba) {
    if (arriba.w <= 0 || arriba.h <= 0) return;
    SDL_BlendMode antes = SDL_BLENDMODE_NONE;
    SDL_GetRenderDrawBlendMode(r, &antes);
    const int nivel = Port::Hooks::GsChainGlow();
    float fx = 0, fy = 0;
    static float ultimo_x = .5f, ultimo_y = .55f;  // (128) where the hunter last was on the picture: the impact's rings
    if (nivel > 0 && Port::HuntAids::HunterMark(&fx, &fy)) {
        ultimo_x = fx, ultimo_y = fy;
        static constexpr float kColor[5][3] = {{0, 0, 0}, {1.f, 1.f, 1.f}, {1.f, .84f, .31f}, {1.f, .55f, .16f},
                                               {.94f, .20f, .18f}};
        const float u = std::clamp(arriba.h / 240.f, .75f, 8.f);
        const float cx = arriba.x + fx * arriba.w, cy = arriba.y + fy * arriba.h;
        const float latido = .82f + .18f * std::sin(SDL_GetTicks() * (.006f + .002f * nivel));
        constexpr int kLados = 40;
        // three rings: the bright middle fading out to nothing at 26 of the 3DS's pixels (a little taller than wide)
        // (128, Zax: «el golpe absoluto tenga un color… dorado, rojo fuego o morado… que quede como ataque definitivo»)
        // the absolute's halo is fire: a gold heart, a flickering red-orange body and a purple edge, wider
        const bool fuego = nivel >= 4;
        const float llama = fuego ? .5f + .5f * std::sin(SDL_GetTicks() * .021f) * std::sin(SDL_GetTicks() * .013f + 1.f) : 0.f;
        const float radios[3] = {0.f, (fuego ? 16.f : 13.f) * u, (fuego ? 36.f : 26.f) * u},
                    alfas[3] = {(fuego ? .46f : .34f) * latido, (fuego ? .30f : .20f) * latido, 0.f};
        SDL_Vertex v[1 + 2 * kLados];
        int idx[3 * kLados + 6 * kLados];
        const float* c = kColor[std::min(nivel, 4)];
        const float tonos[3][3] = {{fuego ? 1.f : c[0], fuego ? .82f : c[1], fuego ? .34f : c[2]},
                                   {fuego ? .98f : c[0], fuego ? .22f + .30f * llama : c[1], fuego ? .06f : c[2]},
                                   {fuego ? .62f : c[0], fuego ? .14f : c[1], fuego ? .90f : c[2]}};
        v[0] = SDL_Vertex{SDL_FPoint{cx, cy}, SDL_FColor{tonos[0][0], tonos[0][1], tonos[0][2], alfas[0]}, SDL_FPoint{0, 0}};
        for (int a = 1; a < 3; ++a)
            for (int k = 0; k < kLados; ++k) {
                const float ang = 6.28318531f * k / kLados;
                // (fire licks: the absolute's edge wavers)
                const float borde = fuego ? 1.f + .10f * std::sin(ang * 5.f + SDL_GetTicks() * .012f) * a : 1.f;
                v[1 + (a - 1) * kLados + k] = SDL_Vertex{
                    SDL_FPoint{cx + radios[a] * borde * std::cos(ang), cy + radios[a] * borde * 1.25f * std::sin(ang)},
                    SDL_FColor{tonos[a][0], tonos[a][1], tonos[a][2], alfas[a]}, SDL_FPoint{0, 0}};
            }
        int m = 0;
        for (int k = 0; k < kLados; ++k) {
            const int sig = (k + 1) % kLados, p = 1 + k, q = 1 + sig;
            idx[m++] = 0, idx[m++] = p, idx[m++] = q;
            idx[m++] = p, idx[m++] = p + kLados, idx[m++] = q;
            idx[m++] = q, idx[m++] = p + kLados, idx[m++] = q + kLados;
        }
        SDL_SetRenderDrawBlendMode(r, SDL_BLENDMODE_ADD);
        SDL_RenderGeometry(r, nullptr, v, 1 + 2 * kLados, idx, m);
    }
    // (128) the absolute's impact, the finishing blow's: the picture flashes white, then gold, orange, fire red and a
    // purple fading out over 0.7 s, while three shock rings of fire run out from where the hunter is
    const int ms = Port::Hooks::GsChainFlashMs();
    if (ms >= 0 && ms < 700) {
        const float t = ms / 700.f;
        static constexpr float kRampa[6][3] = {{1.f, 1.f, 1.f}, {1.f, .84f, .30f}, {1.f, .52f, .10f},
                                               {.96f, .16f, .07f}, {.62f, .12f, .88f}, {.30f, .04f, .50f}};
        const float pos = std::min(t * 5.f, 4.999f);
        const int i = static_cast<int>(pos);
        const float f = pos - i;
        float col[3];
        for (int k = 0; k < 3; ++k) col[k] = kRampa[i][k] + (kRampa[i + 1][k] - kRampa[i][k]) * f;
        SDL_SetRenderDrawBlendMode(r, SDL_BLENDMODE_ADD);
        SDL_SetRenderDrawColorFloat(r, col[0], col[1], col[2], .55f * (1.f - t) * (1.f - t));
        SDL_RenderFillRect(r, &arriba);
        const float u = std::clamp(arriba.h / 240.f, .75f, 8.f);
        const float cx = arriba.x + ultimo_x * arriba.w, cy = arriba.y + ultimo_y * arriba.h;
        constexpr int kLados = 48;
        for (int anillo = 0; anillo < 3; ++anillo) {
            const float ta = std::clamp((ms - anillo * 90) / 520.f, 0.f, 1.f);
            if (ta <= 0.f || ta >= 1.f) continue;
            const float rad = (12.f + 150.f * (1.f - (1.f - ta) * (1.f - ta))) * u, grueso = (9.f - 6.f * ta) * u;
            const float* c = kRampa[1 + std::min(anillo + static_cast<int>(ta * 2.f), 3)];
            const float alfa = .70f * (1.f - ta);
            SDL_Vertex v[2 * kLados];
            int idx[6 * kLados];
            for (int k = 0; k < kLados; ++k) {
                const float ang = 6.28318531f * k / kLados, cs = std::cos(ang), sn = std::sin(ang) * 1.25f;
                v[k] = SDL_Vertex{SDL_FPoint{cx + (rad - grueso) * cs, cy + (rad - grueso) * sn}, SDL_FColor{c[0], c[1], c[2], 0.f},
                                  SDL_FPoint{0, 0}};
                v[kLados + k] = SDL_Vertex{SDL_FPoint{cx + rad * cs, cy + rad * sn}, SDL_FColor{c[0], c[1], c[2], alfa}, SDL_FPoint{0, 0}};
            }
            int m = 0;
            for (int k = 0; k < kLados; ++k) {
                const int sig = (k + 1) % kLados;
                idx[m++] = k, idx[m++] = kLados + k, idx[m++] = sig;
                idx[m++] = sig, idx[m++] = kLados + k, idx[m++] = kLados + sig;
            }
            SDL_RenderGeometry(r, nullptr, v, 2 * kLados, idx, m);
        }
    }
    SDL_SetRenderDrawBlendMode(r, antes);
}

}  // namespace zax_luces
