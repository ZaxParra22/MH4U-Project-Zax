// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// (Project ZAX) The monsters' health bars and the damage numbers, over the hunt's picture.
//
// What they show is what mh4n's hunt_aids.cpp reads of the game (each large monster's health as the game keeps it; each
// hit's damage and where it landed). This app's controls and menus are its own (Java): these are drawn in a frame of
// Dear ImGui of their own, over the game (until 0.4.32 neither was drawn on the phone).
//
// Here they get a frame of Dear ImGui of their own with nothing else in it: no windows and no input (there is no platform
// backend: the frame is given its size and its time by hand), only what zax_caza.h puts on the background list, drawn by
// the SDL renderer backend over the top screen's picture and under the touch screen's panel and the controls, as the
// lock-on's light is. Nothing is made, and no frame is run, until one of the options is on in a quest:
// monster_health_bar and damage_numbers, both off unless a mod (or mh4u.ini) turns them on.
//
// 0.4.33: drawn this app's way: the bars as "the thread of life" and the numbers with their own figures and sparks, the
// figures Crimson Text Bold Italic's digits (zax_hunt_digits.h, SIL Open Font License). 0.4.73: all of it in
// zax_caza.cpp.
//
// 0.4.71: the same Dear ImGui draws the port's own line over the game (zax_capa.h: the notices and the credits) in a
// frame of its own after the touch screen's panel (DrawNotes), anywhere in the game, while it has something to show.
#pragma once

#include <SDL3/SDL.h>
#include <unistd.h>

#include <algorithm>
#include <cstdio>
#include <atomic>
#include <initializer_list>

#include "hunt_aids.h"
#include "hooks.h"
#include "zax_capa.h"
#include "zax_caza.h"
#include "zax_hunt_digits.h"
#include "zax_vitals_bars.h"  // (0.4.59: the hunter's own health and stamina bars)
#include "imgui.h"
#include "imgui_impl_sdlrenderer3.h"

namespace zax_hunt {

inline bool g_ready = false, g_failed = false;
inline Uint64 g_last_ns = 0;

// (0.4.33) Where the player put the monsters' health bars in the app's layout editor (ZaxHudLayoutPanel): their block's
// top right corner, thousandths of the top screen's picture from its left and top edges (-1: their own place, the top
// right corner clear of the HUD), and their size in percent (50 to 200). Kept in mh4u-app.ini, [Graphics] MonsterBars*.
inline std::atomic<int> g_bars_x{-1}, g_bars_y{-1}, g_bars_size{100};
// The editor is open: the bars are drawn (a stand-in when no monster is there) wherever the player is, to be moved.
inline std::atomic<bool> g_editing{false};
// (0.4.38) Hidden in the layout editor ([Graphics] MonsterBarsHidden): not drawn at all, the editor's box stays.
inline std::atomic<bool> g_bars_hidden{false};

inline void LoadPlace() {
    const int x = zax_ajuste_int("Graphics", "MonsterBarsX", -1), y = zax_ajuste_int("Graphics", "MonsterBarsY", -1);
    const bool placed = x >= 0 && x <= 1000 && y >= 0 && y <= 1000;
    g_bars_x.store(placed ? x : -1);
    g_bars_y.store(placed ? y : -1);
    g_bars_size.store(std::clamp(zax_ajuste_int("Graphics", "MonsterBarsSize", 100), 50, 200));
    g_bars_hidden.store(zax_ajuste_int("Graphics", "MonsterBarsHidden", 0) != 0);
}

inline const char* FirstFont(std::initializer_list<const char*> paths) {
    for (const char* p : paths) {
        if (access(p, R_OK) == 0) return p;
    }
    return nullptr;
}

/// Dear ImGui with a system font and its SDL renderer backend, made at the first frame that needs it.
inline bool Ready(SDL_Renderer* renderer) {
    if (g_ready || g_failed) return g_ready;
    IMGUI_CHECKVERSION();
    if (ImGui::GetCurrentContext() == nullptr) ImGui::CreateContext();
    ImGuiIO& io = ImGui::GetIO();
    io.ConfigFlags |= ImGuiConfigFlags_NoMouse | ImGuiConfigFlags_NoMouseCursorChange | ImGuiConfigFlags_NoKeyboard;
    io.IniFilename = io.LogFilename = nullptr;  // (nothing of the overlay is written to the phone)
    if (io.Fonts->Fonts.empty()) {  // (the first of the system's fonts that is there)
        ImFontConfig cfg;
        cfg.SizePixels = 32.0f;
        const char* sans = FirstFont({"/system/fonts/SourceSansPro-SemiBold.ttf", "/system/fonts/Roboto-Medium.ttf",
                                      "/system/fonts/DroidSans-Bold.ttf", "/system/fonts/RobotoStatic-Regular.ttf",
                                      "/system/fonts/Roboto-Regular.ttf"});
        ImFont* font = sans ? io.Fonts->AddFontFromFileTTF(sans, cfg.SizePixels, &cfg) : nullptr;
        if (!font) io.Fonts->AddFontDefaultVector(&cfg);
        ImGui::GetStyle().FontSizeBase = cfg.SizePixels;
        std::fprintf(stderr, "[Info] App: the hunt's bars and numbers: Dear ImGui %s, font %s\n", IMGUI_VERSION,
                     font ? sans : "Dear ImGui's own");
    }
    static bool cifras = false;
    if (!cifras) {  // (0.4.33: the numbers' own figures)
        cifras = true;
        ImFontConfig cfg;
        cfg.FontDataOwnedByAtlas = false;  // (the bytes are the app's, zax_hunt_digits.h)
        cfg.SizePixels = 32.0f;
        std::snprintf(cfg.Name, sizeof cfg.Name, "Crimson Text Bold Italic (digits)");
        ImFont* digits = io.Fonts->AddFontFromMemoryTTF(const_cast<unsigned char*>(kZaxHuntDigits), (int)kZaxHuntDigitsSize,
                                                        cfg.SizePixels, &cfg);
        zax_caza_cifras(digits);
        std::fprintf(stderr, "[Info] App: the damage numbers' figures: %s\n", digits ? "Crimson Text Bold Italic" : "none");
    }
    if (io.BackendRendererUserData == nullptr && !ImGui_ImplSDLRenderer3_Init(renderer)) {
        g_failed = true;
        std::fprintf(stderr, "[Info] App: the hunt's bars and numbers cannot be drawn: no renderer backend\n");
        return false;
    }
    g_ready = true;
    return true;
}

/// The renderer's device was reset: the font's texture is made again at the next frame.
inline void DeviceReset() {
    if (g_ready) ImGui_ImplSDLRenderer3_DestroyDeviceObjects();
}

/// One frame: over the top screen's picture at `top` (window pixels), in a window of `width` by `height` pixels.
inline void Draw(SDL_Renderer* renderer, const SDL_FRect& top, int width, int height) {
    // (the editor's too: no bars to move; 0.4.59: nor the hunter's own bars)
    // (135) nor the Rise blade, which has its own switch («Filo del arma») and draws with the bars off
    if (!Port::HuntAids::HealthBarOn() && !Port::HuntAids::DamageNumbersOn() && !Port::Hooks::VitalsBarsOn() &&
        !Port::Hooks::Vitals().sharp_known)
        return;
    if (width <= 0 || height <= 0 || top.w <= 0 || top.h <= 0 || !Ready(renderer)) return;
    ImGuiIO& io = ImGui::GetIO();
    io.DisplaySize = ImVec2(static_cast<float>(width), static_cast<float>(height));
    io.DisplayFramebufferScale = ImVec2(1.0f, 1.0f);
    const Uint64 now = SDL_GetTicksNS();
    io.DeltaTime = g_last_ns != 0 && now > g_last_ns ? std::clamp(static_cast<float>(now - g_last_ns) / 1e9f, 1e-4f, 0.25f)
                                                     : 1.0f / 60.0f;
    g_last_ns = now;
    ImGui_ImplSDLRenderer3_NewFrame();
    ImGui::NewFrame();
    zax_caza_numeros(top);  // (each returns at once with its option off)
    zax_caza_barras(top);
    zax_vitals::Draw(top);   // (0.4.59: the hunter's own bars, in place of the game's)
    ImGui::Render();
    ImGui_ImplSDLRenderer3_RenderDrawData(ImGui::GetDrawData(), renderer);
}

/// (0.4.71) The port's own line over everything the engine draws (zax_capa.h): in a window of `width` by `height`
/// pixels, after the touch screen's panel; nothing is made while it has nothing to show.
inline void DrawNotes(SDL_Renderer* renderer, int width, int height) {
    if (width <= 0 || height <= 0 || !zax_capa_wants_draw() || !Ready(renderer)) return;
    ImGuiIO& io = ImGui::GetIO();
    io.DisplaySize = ImVec2(static_cast<float>(width), static_cast<float>(height));
    io.DisplayFramebufferScale = ImVec2(1.0f, 1.0f);
    io.DeltaTime = 1.0f / 60.0f;  // (its fades go by SDL's clock, not by ImGui's)
    ImGui_ImplSDLRenderer3_NewFrame();
    ImGui::NewFrame();
    zax_capa_draw();
    ImGui::Render();
    ImGui_ImplSDLRenderer3_RenderDrawData(ImGui::GetDrawData(), renderer);
}

}  // namespace zax_hunt

// (zax_caza.h) The bars' place and size as the app's layout editor left them: `x`, `y` stay -1 for their own place.
extern "C" bool zax_bars_place(float* x, float* y, float* k) {
    const int px = zax_hunt::g_bars_x.load(), py = zax_hunt::g_bars_y.load();
    *k = static_cast<float>(std::clamp(zax_hunt::g_bars_size.load(), 50, 200)) / 100.0f;
    if (px >= 0 && py >= 0) *x = static_cast<float>(px) / 1000.0f, *y = static_cast<float>(py) / 1000.0f;
    return true;
}
extern "C" bool zax_bars_editing() { return zax_hunt::g_editing.load(); }
extern "C" int zax_hunt_bars_x() { return zax_hunt::g_bars_x.load(); }
extern "C" int zax_hunt_bars_y() { return zax_hunt::g_bars_y.load(); }
extern "C" bool zax_bars_hidden() { return zax_hunt::g_bars_hidden.load(); }
