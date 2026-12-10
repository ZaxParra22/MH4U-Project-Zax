// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// MH4U-Project Zax (Zax, 0.4.73): the options the game takes while it runs (zax_en_vivo.h); and the system's call for
// memory (ZaxJuego.onTrimMemory).
#include "zax_en_vivo.h"

#ifdef __ANDROID__
#include <jni.h>
#endif

#include <algorithm>
#include <atomic>
#include <cstdio>

#include "zax_ajustes.h"
#include "audio/app_audio.h"
#include "dsp_hle/mixers.h"
#include "gpu/native/native_gpu.h"
#include "mh4n/registry.h"
#include "mh4n/runtime.h"
#include "zax_pantallas.h"

namespace {

std::atomic<int> g_volume{-1};  // a volume waiting for the game's thread (-1: none)
std::atomic<int> g_base{100};   // (171) the volume the player chose, and the part of it the voice leaves (zax_volumen_voz)
std::atomic<int> g_factor{100};

void Aplicar() { g_volume.store(std::clamp(g_base.load() * g_factor.load() / 100, 0, 100)); }

// The volume is set on the game's own thread, at its next frame
void Watch(mh4n::Runtime& rt) {
    rt.OnFrame([&rt](mh4n::u32, mh4n::u64) {
        const int percent = g_volume.exchange(-1);
        if (percent >= 0 && !mh4n::app_audio::SetVolume(rt, percent))
            std::fprintf(stderr, "[Warning] Zax: the volume stays as it was (%d %% asked): there's no sound device open\n", percent);
    });
}
MH4N_REGISTER(mh4n::BootStep, "zz.zax.en_vivo", mh4n::BootStep{mh4n::Phase::Started, Watch});

// One on/off option of the renderer or the sound: set, and said in the log once
template <typename Poner>
void Opcion(const char* que, bool si, Poner&& poner) {
    poner(si);
    std::fprintf(stderr, "[Info] Zax: %s %s\n", que, si ? "on" : "off");
}

}  // namespace

void zax_en_vivo_inicio() {
    g_base.store(std::clamp(zax_ajuste_int("Audio", "Volume", 100), 0, 100));  // (171: what the game starts with)
    zax_pantallas_muestreo(zax_ajuste_bool("Graphics", "SmoothScale", true), zax_ajuste_int("Graphics", "Sharpness", 0));
    zax_reverb(zax_ajuste_bool("Audio", "Reverb", true));
    zax_sombras(zax_ajuste_bool("Graphics", "Shadows", true));
    // PS1 style in the renderer: the 3D world's textures at an eighth of their size (the filter) or a sixteenth (Brick),
    // the geometry snapped and affine (the filter); the screens' part is zax_pantallas_ps1, at the start too
    const bool filtro = zax_ajuste_bool("Graphics", "Ps1Filter", false);
    const bool ladrillo = zax_gama(zax_ajuste("Graphics", "LowEnd", "off")) == ZAX_GAMA_LADRILLO;
    mh4n::gpu::native::SetPs1Textures(ladrillo ? 5 : filtro ? 4 : 0);
    mh4n::gpu::native::SetPs1Geometry(filtro);
    if (filtro || ladrillo)
        std::fprintf(stderr, "[Info] Zax: the 3D world in the PS1 look: its textures at %s of their size%s\n",
                     ladrillo ? "a sixteenth" : "an eighth", filtro ? ", the geometry snapped and affine" : "");
    Opcion("outlined text", zax_ajuste_bool("Graphics", "TextOutline", false),
           [](bool si) { mh4n::gpu::native::SetTextOutline(si); });
}

void zax_volumen(int percent) {
    g_base.store(std::clamp(percent, 0, 100));
    Aplicar();
}

void zax_volumen_voz(int percent_of_it) {
    const int f = std::clamp(percent_of_it, 0, 100);
    if (g_factor.exchange(f) != f) Aplicar();
}

void zax_reverb(bool on) { Opcion("the game's reverb", on, [](bool si) { mh4n::dsp_hle::SetReverb(si); }); }

void zax_sombras(bool on) { Opcion("shadows", on, [](bool si) { mh4n::gpu::native::SetShadows(si); }); }

#ifdef __ANDROID__
// Memory short while the game runs, or the app in the background from MODERATE on (ZaxJuego.onTrimMemory): the
// renderer halves its texture budgets at its next picture and lets go of what it doesn't use
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxJuego_nativoMemoriaBaja(JNIEnv*, jclass, jint nivel) {
    mh4n::gpu::native::MemoryLow();
    std::fprintf(stderr, "[Info] Zax: Android wants memory back (trim level %d): smaller texture budgets from the next "
                         "picture\n", static_cast<int>(nivel));
}
#endif  // __ANDROID__
