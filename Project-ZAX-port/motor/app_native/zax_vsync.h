// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
#pragma once
#include <SDL3/SDL.h>
#include <EGL/egl.h>
#include <cstring>
#include <jni.h>
#include <mutex>
#include "zax_ajustes.h"

namespace zax_vsync {
constexpr int unknown = -1, waiting = -2, fixed_on = 2, fixed_off = 3;
static std::mutex guard;
static int observed = unknown, requested = unknown;

inline int read() {
    std::lock_guard lock(guard);
    return requested == unknown ? observed : waiting;
}
inline bool request(bool enabled) {
    std::lock_guard lock(guard);
    if ((observed != 0 && observed != 1) || requested != unknown || observed == int(enabled)) return false;
    requested = int(enabled);
    return true;
}
// SDL can emulate the wait in software. The renderer property alone cannot distinguish that path.
inline int backend_state(SDL_Renderer* renderer) {
    const char* name = SDL_GetRendererName(renderer);
    if (!name || (std::strcmp(name, "opengles2") && std::strcmp(name, "opengl"))) return unknown;
    if (!SDL_GL_GetCurrentContext() || SDL_GL_GetCurrentWindow() != SDL_GetRenderWindow(renderer)) return unknown;
    EGLDisplay display = eglGetCurrentDisplay();
    EGLSurface surface = eglGetCurrentSurface(EGL_DRAW);
    EGLConfig config{};
    EGLint config_id, count, minimum, maximum;
    if (display == EGL_NO_DISPLAY || surface == EGL_NO_SURFACE ||
        !eglQuerySurface(display, surface, EGL_CONFIG_ID, &config_id)) return unknown;
    const EGLint criteria[] = {EGL_CONFIG_ID, config_id, EGL_NONE};
    if (!eglChooseConfig(display, criteria, &config, 1, &count) || count != 1 ||
        !eglGetConfigAttrib(display, config, EGL_MIN_SWAP_INTERVAL, &minimum) ||
        !eglGetConfigAttrib(display, config, EGL_MAX_SWAP_INTERVAL, &maximum)) return unknown;
    if (minimum > 0) return fixed_on;
    if (maximum == 0) return fixed_off;
    int swap = 0, configured = 0;
    if (!SDL_GL_GetSwapInterval(&swap) || !SDL_GetRenderVSync(renderer, &configured)) return unknown;
    // The SDL EGL backend sets this interval only after eglSwapInterval succeeds.
    return int(swap != 0);
}
// Called only by SDL's owner thread at startup, on renderer reset and in its event loop.
inline void apply(SDL_Renderer* renderer, bool initialize) {
    int target;
    {
        std::lock_guard lock(guard);
        target = requested;
    }
    const bool from_menu = target != unknown;
    if (!from_menu) {
        if (!initialize) return;
        target = int(zax_ajuste_bool("Graphics", "VSync", true));
    }
    const bool applied = SDL_SetRenderVSync(renderer, target);
    const int actual = backend_state(renderer);
    if (from_menu && applied && target == actual) {
        zax_ajuste_poner("Graphics", "VSync", target ? "on" : "off");
        if (!zax_ajustes_guardar()) SDL_LogWarn(SDL_LOG_CATEGORY_APPLICATION, "VSync changed for this session; preference could not be saved.");
    }
    {
        std::lock_guard lock(guard);
        observed = actual;
        if (from_menu) requested = unknown;
    }
}
inline void close() {
    std::lock_guard lock(guard);
    observed = requested = unknown;
}
}
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxVSync_read(JNIEnv*, jclass) {
    return zax_vsync::read();
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxVSync_write(JNIEnv*, jclass, jboolean enabled) {
    return zax_vsync::request(enabled);
}
