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
