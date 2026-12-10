// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): the picture's colour, as the player sets it ([Colour] in mh4u-app.ini: the menu's
// Colour and the image calibration), folded into the draws that already put the game's two screens into the window
// (zax_pantallas.cpp): a few operations in the shader they run anyway, never a pass of its own, and nothing at all while
// every value is 0. Our overlay (the controls, the menus, the notices) is drawn over it afterwards, untouched.
//
// On the game's sRGB-encoded picture, as a television's picture menu works:
//   gamma        c^(2^(-gamma/100))                 the mid-tones brighter (+) or darker (-); black and white stay
//   temperature  per-channel gains, never above 1   warmer (+: blue, a little green, down) or cooler (-: red, a little green)
//   tint         per-channel gains, never above 1   magenta (+: green down) or green (-: red and blue down)
//   hue          a turn round the grey axis (degrees)
//   saturation   Rec. 709 luma + s (c - luma), s = 1 + saturation/100
//   contrast     k (c - 1/2) + 1/2, k = 1 + contrast/100
//   brightness   + brightness/400
// then clamped to 0..1. All but the gamma is one affine map: three rows of four.
#pragma once

#include <cmath>

struct ZaxColor {
    int tono = 0;         // hue, -180..180 degrees
    int temperatura = 0;  // -100..100, and so the rest
    int matiz = 0;        // tint
    int brillo = 0;
    int contraste = 0;
    int saturacion = 0;
    int gamma = 0;
};
inline constexpr int kZaxTonoMax = 180, kZaxColorMax = 100;

inline bool zax_color_neutro(const ZaxColor& c) {
    return c.tono == 0 && c.temperatura == 0 && c.matiz == 0 && c.brillo == 0 && c.contraste == 0 && c.saturacion == 0 &&
           c.gamma == 0;
}

// As the shader runs it: out = clamp(fila * vec4(pow(c, gamma), 1), 0, 1)
struct ZaxMatrizColor {
    float fila[3][4];
    float gamma;  // the exponent (1: none)
};

inline void zax_color_matriz(const ZaxColor& c, ZaxMatrizColor* m) {
    // the channels' gains (temperature, tint): each at most 1, so nothing white clips
    float g[3] = {1, 1, 1};
    if (const float t = c.temperatura / 100.0f; t > 0) {
        g[1] *= 1 - 0.06f * t, g[2] *= 1 - 0.18f * t;
    } else if (t < 0) {
        g[0] *= 1 + 0.18f * t, g[1] *= 1 + 0.06f * t;
    }
    if (const float t = c.matiz / 100.0f; t > 0) {
        g[1] *= 1 - 0.15f * t;
    } else if (t < 0) {
        g[0] *= 1 + 0.10f * t, g[2] *= 1 + 0.10f * t;
    }
    // the hue: a turn round (1, 1, 1) (Rodrigues: cos I + (1 - cos)/3 J + sin/sqrt(3) K, K the axis' cross product)
    const float a = c.tono * 3.14159265f / 180.0f, cs = std::cos(a), uno = (1 - cs) / 3.0f, sn = std::sin(a) * 0.57735027f;
    const float K[3][3] = {{0, -1, 1}, {1, 0, -1}, {-1, 1, 0}};
    float giro[3][3];
    for (int i = 0; i < 3; ++i)
        for (int j = 0; j < 3; ++j) giro[i][j] = (i == j ? cs : 0.0f) + uno + sn * K[i][j];
    // the saturation round Rec. 709 luma: each row (1 - s) w + s e_i
    const float s = 1 + c.saturacion / 100.0f, w[3] = {0.2126f, 0.7152f, 0.0722f};
    const float k = 1 + c.contraste / 100.0f;
    for (int i = 0; i < 3; ++i) {
        for (int j = 0; j < 3; ++j) {
            float suma = 0;
            for (int x = 0; x < 3; ++x) suma += ((1 - s) * w[x] + (i == x ? s : 0.0f)) * giro[x][j];
            m->fila[i][j] = k * suma * g[j];
        }
        m->fila[i][3] = 0.5f * (1 - k) + c.brillo / 400.0f;  // (the contrast round 1/2, and the brightness)
    }
    m->gamma = std::exp2(-c.gamma / 100.0f);
}
