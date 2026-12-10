// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
// Project Zax's in-game radial settings. The JNI entry points run in the game Activity;
// the guest hooks and the SDL colour shader are each updated on their owning thread.
#pragma once
namespace zax_radial {
enum class Kind { GameSwitch, GameLevel, Fov, OffsetX, OffsetY, Volume, Reverb, Shadows, Colour, Fps, ScaleFilter, Sharpness, LogDetail };
struct Setting {
    const char* id;
    Kind kind;
    const char* key;
    int initial;
    int low;
    int high;
};
// (0.4.48, Zax: "quiero nativos ... hasta ilimitado") the frame-rate limit: 0 the game's own, 15 to 240, or
// kFpsUnlimited, "Sin limite": real frames as fast as the phone makes them (hooks.cpp: the emulated VBlank at 1000 Hz)
constexpr int kFpsUnlimited = 1000;
// (Motor Zax PC, Zax: «en FPS superemos la meta de 165», «sin límite como port nativo de PC») the highest numbered
// limit: the phone's screens stop at 240 Hz, a PC's monitor goes past it (240, 280, 360 Hz). (Past 200 the game stood
// still on the PC while its own limiter paced it; the PC paces as the phone does now, zax_pc_main.cpp MH4U_PACE.)
#ifdef __ANDROID__
constexpr int kFpsMax = 240;
#else
constexpr int kFpsMax = 360;
#endif
constexpr Setting settings[] = {
    {"fps_limit",Kind::Fps,"fps",0,0,kFpsUnlimited},
    // (0.2.0-beta 97, Zax: «que también el paso parejo esté en ajustes») the hooks' steady pacing: live. (133, Zax:
    // «siguen los tirones») on unless set off, under its own key (even_pace): the old one stood off in the files.
    // (0.2.0-beta 135, Zax: «que los fps dinámicos en el sistema no estén activados, solo por botón») off unless the
    // player turns it on with its switch
    {"steady",Kind::GameSwitch,"even_pace",0,0,1},
    // (0.0.4, Zax: «liberar FPS… que esté como botón esa nota») a limit past the screen's rate kept as it is: on unless
    // turned off, as the beta 172 had it (hooks.cpp RefreshRate)
    {"fps_free",Kind::GameSwitch,"fps_free",1,0,1},
    {"dither",Kind::GameSwitch,"dither",0,0,1},
    {"antialiasing",Kind::GameSwitch,"antialiasing",1,0,1},
    {"smooth_scale",Kind::ScaleFilter,"SmoothScale",1,0,1},
    {"sharpness",Kind::Sharpness,"Sharpness",0,0,100},
    {"bloom", Kind::GameSwitch, "bloom", 1, 0, 1},
    {"motion_blur", Kind::GameSwitch, "motion_blur", 1, 0, 1},
    // (its bar: 0 to 100, 50 the game's own length)
    {"motion_blur_strength", Kind::GameLevel, "motion_blur_strength", 50, 0, 100},
    {"depth_of_field", Kind::GameSwitch, "depth_of_field", 1, 0, 1},
    {"radial_blur", Kind::GameSwitch, "radial_blur", 1, 0, 1},
    {"haze", Kind::GameSwitch, "haze", 1, 0, 1},
    {"hud_edges", Kind::GameSwitch, "hud_edges", 1, 0, 1},
    {"monsters_on_map", Kind::GameSwitch, "monsters_on_map", 0, 0, 1},
    // (0.4.44) the mod's features in the port's own code (ZaxPanel): holding the gathering, carving or mining button
    // gathers again (jM5557's comfort, the hooks' qol_hold_gather: live, off unless set)
    {"hold_gather", Kind::GameSwitch, "qol_hold_gather", 0, 0, 1},
    // (0.4.44) the Hunting Horn's songs under the map, after the mod's (horn_songs: live, off unless set)
    {"horn_songs", Kind::GameSwitch, "horn_songs", 0, 0, 1},
    // (0.0.7 prueba 404) the hunter's own view (first_person: live, off unless set)
    {"first_person", Kind::GameSwitch, "first_person", 0, 0, 1},
    // (0.0.7 prueba 419) its page's settings
    {"fp_fov", Kind::GameLevel, "fp_fov", 1, 0, 2},
    {"fp_shake", Kind::GameLevel, "fp_shake", 100, 0, 100},
    {"fp_free", Kind::GameSwitch, "fp_free", 1, 0, 1},
    {"fp_return", Kind::GameLevel, "fp_return", 1, 0, 2},
    {"fp_eye", Kind::GameLevel, "fp_eye", 50, 0, 100},
    {"fp_lock_third", Kind::GameSwitch, "fp_lock_third", 0, 0, 1},
    // (0.0.7 prueba 422) the town's camera turned by the port's drag
    {"town_camera", Kind::GameSwitch, "town_camera", 1, 0, 1},
    // (135, Zax: «el registro que tenga interruptor… para evitar sobrecargas») the detailed log: off unless turned on
    // (zax_registro.cpp: off, the engine's lines from Warning up, and the summaries)
    {"log_detail", Kind::LogDetail, "Detailed", 0, 0, 1},
    // (135) the wait for a stalled player of the port (the engine's net_sync: live, off unless set)
    {"net_sync", Kind::GameSwitch, "net_sync", 0, 0, 1},
    // (0.0.4) on unless turned off, as the engine has it (hooks.cpp: qol_drink_walk = qol_drink_legs = true): with no
    // line in mh4u.ini the menu read «off» while the hunter walked as he drank
    {"drink_walk", Kind::GameSwitch, "qol_drink_walk", 1, 0, 1},
    {"drink_legs", Kind::GameSwitch, "qol_drink_legs", 1, 0, 1},
    {"lock_light", Kind::GameSwitch, "lock_light", 0, 0, 1},
    {"monster_focus", Kind::GameSwitch, "monster_focus", 0, 0, 1},
    // (171, Zax: «la barra de vida de los monstruos… en funciones adicionales, y con su interruptor») on unless turned
    // off, as the engine has it (hunt_aids.cpp: health_bar = true): with no line in mh4u.ini the switch read off
    {"monster_health_bar", Kind::GameSwitch, "monster_health_bar", 1, 0, 1},
    // (0.4.59) the hunter's own health and stamina bars in place of the game's (the hooks' zax_vitals_bars: live, on
    // unless turned off in Menú › Funciones: part of the port, the mods «Barras vivas» are no more)
    {"vitals_bars", Kind::GameSwitch, "zax_vitals_bars", 1, 0, 1},
    // (0.4.59) their look: 0 «Trenza», 1 «Trenza con brea», 2 «Holo», 3 «Línea» (0.2.0-beta, the default) (the hooks' zax_vitals_style: live)
    {"vitals_style", Kind::GameLevel, "zax_bar_type", 3, 0, 3},  // (0.2.0-beta: its own key, see hooks)
    // (0.2.0-beta) the sharpness gauge: 0 the game's, 2 «Filo Rise»; the bars' effects (bits)
    {"sharp_style", Kind::GameLevel, "zax_sharp_style", 2, 0, 2},
    {"vitals_fx", Kind::GameLevel, "zax_vitals_fx", 7, 0, 7},
    {"damage_numbers", Kind::GameSwitch, "damage_numbers", 0, 0, 1},
    {"fov", Kind::Fov, "fov", 100, 50, 200},
    {"hud_map_x", Kind::OffsetX, "hud_map", 50, 0, 100},
    {"hud_map_y", Kind::OffsetY, "hud_map", 50, 0, 100},
    {"hud_bars_x", Kind::OffsetX, "hud_bars", 50, 0, 100},
    {"hud_bars_y", Kind::OffsetY, "hud_bars", 50, 0, 100},
    {"volume", Kind::Volume, "Volume", 100, 0, 100},
    {"reverb", Kind::Reverb, "Reverb", 1, 0, 1},
    {"shadows", Kind::Shadows, "Shadows", 1, 0, 1},
    {"brightness", Kind::Colour, "Brightness", 100, 0, 200},
    {"contrast", Kind::Colour, "Contrast", 100, 0, 200},
    {"saturation", Kind::Colour, "Saturation", 100, 0, 200}
};
std::atomic<int> changed_fps{-1};
std::atomic<bool> colour_changed{false};
std::mutex edit_lock;

// (0.4.48) The screen's refresh rate as zax_pace_clock.cpp measures its vsync (60 while not known)
inline float zax_screen_hz() {
    const auto ns = mh4n::pacing::g_display_period_ns.load(std::memory_order_relaxed);
    return ns != 0 ? static_cast<float>(1e9 / static_cast<double>(ns)) : 60.f;
}

void update_colour() {
    int cap=changed_fps.exchange(-1);
    if(cap>=0){
        float vote=static_cast<float>(cap ? cap : 30);
        // (0.4.48) "Sin limite": the surface asks for the screen's fastest rate (a vote of 240: Android takes the nearest
        // the screen has; topeDeCuadros picks it among the screen's modes) and the hints aim at the screen's own period
        const bool unlimited=cap>=kFpsUnlimited;
        zax_pace_set_fps(unlimited ? zax_screen_hz() : vote);
        // (0.4.71) and the cap the presents' cadence and the frame generation take (zax_fps_cap: until now always 30)
        zax_fps_set(true, unlimited ? zax_screen_hz() : vote, settings_spanish());
        zax_pace_vote(nullptr,unlimited ? 240.f : vote);
#ifdef __ANDROID__
        zax_jni_llamar("topeDeCuadros", "(F)V", static_cast<double>(unlimited ? 240.f : vote));  // (a float goes as a double)
#endif
    }
    if (colour_changed.exchange(false)) {
        ZaxColor colour{};
        zax_ajustes_color(&colour);
        zax_pantallas_color(colour);
    }
}

bool game_setting(Kind k) {
    return k == Kind::Fps || k == Kind::GameSwitch || k == Kind::GameLevel || k == Kind::Fov || k == Kind::OffsetX ||
           k == Kind::OffsetY;
}

const Setting* find(const std::string& name) {
    for (const Setting& s : settings) if (name == s.id) return &s;
    return nullptr;
}
bool game_bool(std::string value, bool fallback) {
    for (char& c : value) c = static_cast<char>(std::tolower(static_cast<unsigned char>(c)));
    if (value == "on" || value == "true" || value == "yes" || value == "1") return true;
    if (value == "off" || value == "false" || value == "no" || value == "0") return false;
    return fallback;
}
std::pair<float,float> offsets(const char* key) {
    std::istringstream in(zax_opcion(key, "0 0"));
    float x = 0, y = 0;
    if (!(in >> x >> y) || !std::isfinite(x) || !std::isfinite(y)) return {0, 0};
    return {x,y};
}
int read(const Setting& s) {
    switch (s.kind) {
    case Kind::Fps: {
        const int fps = std::atoi(zax_opcion(s.key,"0").c_str());
        return fps >= kFpsUnlimited ? kFpsUnlimited : std::clamp(fps,0,kFpsMax);
    }
    case Kind::ScaleFilter: return zax_ajuste_bool("Graphics",s.key,true);
    case Kind::Sharpness: return std::clamp(zax_ajuste_int("Graphics",s.key,0),0,100);
    case Kind::LogDetail: return zax_ajuste_bool("Log", s.key, false) ? 1 : 0;
    case Kind::GameSwitch: {
        bool fallback=s.initial!=0;
        if(std::strcmp(s.key,"dither")==0) fallback=zax_escala_usada(zax_ajuste_int("Graphics","RenderScale",100),zax_adreno_arreglo_pedido())==1;
        // The game enables edge smoothing by default.
        return game_bool(zax_opcion(s.key),fallback);
    }
    case Kind::GameLevel: {
        const std::string raw = zax_opcion(s.key);
        char* end = nullptr;
        const long level = std::strtol(raw.c_str(), &end, 10);
        return end == raw.c_str() ? s.initial : static_cast<int>(std::clamp<long>(level, s.low, s.high));
    }
    case Kind::Fov: {
        const std::string raw = zax_opcion(s.key, "1");
        char* end = nullptr;
        const float fov = std::strtof(raw.c_str(), &end);
        return end == raw.c_str() || !std::isfinite(fov) || fov <= 0 ? 100 :
            static_cast<int>(std::lround(std::clamp(fov, .5f, 2.f) * 100));
    }
    case Kind::OffsetX:
    case Kind::OffsetY: {
        const auto [x,y] = offsets(s.key);
        const float step = s.kind == Kind::OffsetX ? x / .96f : y / .6f;
        return static_cast<int>(std::lround(std::clamp(step, -50.f, 50.f))) + 50;
    }
    case Kind::Colour: return 100 + std::clamp(zax_ajuste_int("Colour", s.key, 0), -100, 100);
    case Kind::Volume: return std::clamp(zax_ajuste_int("Audio", s.key, 100), 0, 100);
    case Kind::Reverb: return zax_ajuste_bool("Audio", s.key, true);
    case Kind::Shadows: return zax_ajuste_bool("Graphics", s.key, true);
    }
    return -1;
}
bool write(const Setting& s, int value) {
    if (value < s.low || value > s.high) return false;
    if(s.kind==Kind::Fps){
        if ((value>0 && value<15) || (value>kFpsMax && value!=kFpsUnlimited) || !zax_opcion_poner(s.key,std::to_string(value))) return false;
        changed_fps.store(value);
        return true;
    }
    if (s.kind == Kind::GameSwitch) return zax_opcion_poner(s.key, value ? "on" : "off");
    if (s.kind == Kind::GameLevel) return zax_opcion_poner(s.key, std::to_string(value));
    if (s.kind == Kind::Fov) return zax_opcion_poner(s.key, std::to_string(value / 100.f));
    if (s.kind == Kind::OffsetX || s.kind == Kind::OffsetY) {
        auto [x,y] = offsets(s.key);
        if (s.kind == Kind::OffsetX) x = (value - 50) * .96f;
        else y = (value - 50) * .6f;
        return zax_opcion_poner(s.key, std::to_string(x) + " " + std::to_string(y));
    }
    switch (s.kind) {
    case Kind::Volume: zax_ajuste_poner_int("Audio", s.key, value); break;
    case Kind::Reverb: zax_ajuste_poner("Audio", s.key, value ? "on" : "off"); break;
    case Kind::Shadows: zax_ajuste_poner("Graphics", s.key, value ? "on" : "off"); break;
    case Kind::ScaleFilter: zax_ajuste_poner("Graphics",s.key,value?"on":"off"); break;
    case Kind::Sharpness: zax_ajuste_poner_int("Graphics",s.key,value); break;
    case Kind::Colour: zax_ajuste_poner_int("Colour", s.key, value - 100); break;
    case Kind::LogDetail: zax_ajuste_poner("Log", s.key, value ? "on" : "off"); break;
    default: return false;
    }
    if (!zax_ajustes_guardar_pronto()) {  // (0.4.55: a bar's steps write the file once)
        zax_ajustes_releer();
        return false;
    }
    switch (s.kind) {
    case Kind::Volume: zax_volumen(value); break;
    case Kind::Reverb: zax_reverb(value != 0); break;
    case Kind::Shadows: zax_sombras(value != 0); break;
    case Kind::ScaleFilter: case Kind::Sharpness:
        zax_pantallas_muestreo(zax_ajuste_bool("Graphics","SmoothScale",true),zax_ajuste_int("Graphics","Sharpness",0)); break;
    case Kind::Colour: colour_changed.store(true); break;
    case Kind::LogDetail: zax_registro_detalle(value != 0); break;
    default: return false;
    }
    return true;
}
// (0.0.1 for PC) the setting by its name, while the game runs (the game's own options once its settings are known)
inline const Setting* available(const std::string& name) {
    if (g_juego.load() == nullptr) return nullptr;
    const Setting* s = find(name);
    if (s && game_setting(s->kind) && Port::Hooks::CurrentGameState().single_screen_known != 1) return nullptr;
    return s;
}
// What ZaxRadial.nativeRead and nativeWrite do, without JNI (the PC's menu): -1 / false for a setting not there now
inline int leer(const std::string& name) {
    const Setting* s = available(name);
    if (!s) return -1;
    std::lock_guard lock(edit_lock);
    return read(*s);
}
inline bool escribir(const std::string& name, int value) {
    const Setting* s = available(name);
    if (!s) return false;
    std::lock_guard lock(edit_lock);
    return write(*s, value);
}
#ifdef __ANDROID__
const Setting* available(JNIEnv* env, jstring name) {
    if (!name || g_juego.load() == nullptr) return nullptr;
    const char* chars = env->GetStringUTFChars(name, nullptr);
    if (!chars) return nullptr;
    const std::string n(chars);
    env->ReleaseStringUTFChars(name, chars);
    return available(n);
}
#endif
} // namespace zax_radial

#ifdef __ANDROID__
extern "C" JNIEXPORT jint JNICALL
Java_com_mh4u_projectzax_ZaxRadial_nativeRead(JNIEnv* env, jclass, jstring key) {
    const auto* setting = zax_radial::available(env, key);
    if (!setting) return -1;
    std::lock_guard lock(zax_radial::edit_lock);
    return zax_radial::read(*setting);
}

extern "C" JNIEXPORT jboolean JNICALL
Java_com_mh4u_projectzax_ZaxRadial_nativeWrite(JNIEnv* env, jclass, jstring key, jint value) {
    const auto* setting = zax_radial::available(env, key);
    if (!setting) return JNI_FALSE;
    std::lock_guard lock(zax_radial::edit_lock);
    return zax_radial::write(*setting, value) ? JNI_TRUE : JNI_FALSE;
}
#endif  // __ANDROID__
