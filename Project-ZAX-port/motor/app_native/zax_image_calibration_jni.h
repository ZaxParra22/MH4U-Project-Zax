// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
#pragma once
#include "zax_image_calibration.h"

namespace zax_image {
inline int stored_black() { return std::clamp(zax_ajuste_int("Colour", "BlackPoint", 0), 0, 64); }
inline int stored_white() { return std::clamp(zax_ajuste_int("Colour", "WhitePoint", 255), 191, 255); }
inline int stored_light() { return 100 + std::clamp(zax_ajuste_int("Colour", "Brightness", 0), -100, 100); }
inline void restore() { set(stored_black(), stored_white(), stored_light(), Mode::Saved); }
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_mh4u_projectzax_ZaxImagePanel_values(JNIEnv* env, jclass) {
    std::lock_guard lock(zax_radial::edit_lock);
    jint values[] = {zax_image::stored_black(), zax_image::stored_white(), zax_image::stored_light()};
    jintArray result = env->NewIntArray(3);
    if (result) env->SetIntArrayRegion(result, 0, 3, values);
    return result;
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_mh4u_projectzax_ZaxImagePanel_adjust(JNIEnv*, jclass, jint black, jint white, jint light, jint action) {
    using namespace zax_image;
    std::lock_guard lock(zax_radial::edit_lock);
    if (action == 3) { restore(); zax_radial::colour_changed.store(true); return JNI_TRUE; }
    if (black < 0 || black > 64 || white < 191 || white > 255 || light < 0 || light > 200) return JNI_FALSE;
    bool ok = true;
    if (action == 0) set(black, white, light, Mode::Preview);
    else if (action == 1) set(black, white, light, Mode::Original);
    else if (action == 2) {
        zax_ajuste_poner_int("Colour", "BlackPoint", black);
        zax_ajuste_poner_int("Colour", "WhitePoint", white);
        zax_ajuste_poner_int("Colour", "Brightness", light - 100);
        ok = zax_ajustes_guardar();
        if (!ok) zax_ajustes_releer();
        restore();
    } else return JNI_FALSE;
    zax_radial::colour_changed.store(true);
    return ok ? JNI_TRUE : JNI_FALSE;
}

extern "C" JNIEXPORT jintArray JNICALL
Java_com_mh4u_projectzax_ZaxImagePanel_swatches(JNIEnv* env, jclass) {
    static constexpr int steps[] = {0, 4, 8, 16, 32, 64, 128, 192, 223, 239, 247, 251, 255};
    ZaxColor colour{};
    zax_ajustes_color(&colour);
    ZaxMatrizColor m{};
    const bool calibrated = zax_image::matrix(colour, zax_image::state.load(std::memory_order_relaxed), &m);
    jint rgba[sizeof(steps) / sizeof(steps[0])];
    for (unsigned i = 0; i < sizeof(steps) / sizeof(steps[0]); ++i) {
        unsigned pixel = 0xff000000u;
        const float v = calibrated ? std::pow(steps[i] / 255.f, m.gamma) : 0.f;
        for (int ch = 0; ch < 3; ++ch) {
            const auto& r = m.fila[ch];
            const int n = calibrated ? int(std::lround(255 * std::clamp(v*(r[0]+r[1]+r[2])+r[3], 0.f, 1.f))) : steps[i];
            pixel |= unsigned(n) << (16 - ch * 8);
        }
        rgba[i] = static_cast<jint>(pixel);
    }
    jintArray result = env->NewIntArray(sizeof(steps) / sizeof(steps[0]));
    if (result) env->SetIntArrayRegion(result, 0, sizeof(steps) / sizeof(steps[0]), rgba);
    return result;
}
