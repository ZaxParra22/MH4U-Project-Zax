// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
#pragma once
#include <atomic>
#include <cstdint>
#include "zax_color.h"

namespace zax_image {
enum class Mode : unsigned { Saved, Preview, Original };
constexpr unsigned pack(int black, int white, int brightness, Mode mode) {
    return unsigned(black) | (unsigned(white) << 8) | (unsigned(brightness) << 16) | (unsigned(mode) << 24);
}
inline std::atomic<unsigned> state{pack(0, 255, 100, Mode::Saved)};
inline void set(int black, int white, int light, Mode mode) {
    state.store(pack(black, white, light, mode), std::memory_order_relaxed);
}
inline bool matrix(ZaxColor colour, unsigned value, ZaxMatrizColor* out) {
    const auto mode = static_cast<Mode>(value >> 24);
    if (mode == Mode::Original) return false;
    const unsigned black = value & 255u, white = (value >> 8) & 255u;
    if (mode == Mode::Preview) colour.brillo = int((value >> 16) & 255u) - 100;
    if (zax_color_neutro(colour) && black == 0 && white == 255) return false;
    zax_color_matriz(colour, out);
    // Map the two chosen input levels onto display black and white after colour grading.
    const float gain = 255.0f / (white - black);
    for (auto& row : out->fila) {
        for (float& component : row) component *= gain;
        row[3] -= black * gain / 255.0f;
    }
    return true;
}
}
