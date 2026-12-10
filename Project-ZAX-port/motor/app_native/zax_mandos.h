// MH4U-Project Zax: Copyright (C) 2026 ZaxParra22 <https://github.com/ZaxParra22>, author of this file.
// SPDX-License-Identifier: GPL-3.0-or-later, with the additional terms of section 7 in motor/ADDITIONAL-TERMS:
// keep this notice and the in-app credits; a modified version must say it is modified and must not use the names
// «MH4U-Project Zax», «Project Zax» or «ZaxParra22» as its own. Repository: https://github.com/ZaxParra22/MH4U-Project-Zax
#pragma once
// Included only by zax_main.cpp, after val_habar_input.h and the hooks.
// (0.2.0-beta, candidate 96, Project Zax; Zax approved docs/propuestas/2026-11-29-mandos-1-de-2.png and -2-de-2.png:
// «compatibilidad total con PS, Xbox y genéricos») The controllers: every one SDL opens (PlayStation, Xbox, and any
// generic one SDL has a mapping for), the last one used is the one that plays. What each of its buttons does is a table
// the app sends (ZaxMandos.java: the three styles and the player's own reassignments); its sticks go through the dead
// zones and the curve the player calibrated. Besides the console's buttons, a button can be one of the port's own
// actions (lock on, camera behind, kick, skip a scene, the port's menu, the item bar, the item wheel). The test page
// reads everything live (nativeVivo) while the game gets nothing (nativeProbar). Rumble when a charge level is reached,
// the light bar with the weapon's colour or the health, the DualSense's trigger resistance while a charging weapon is
// out, and the gyro aiming: each only when the controller says it can (SDL's capabilities), else nothing happens.
#include <SDL3/SDL.h>
#include <jni.h>
#include <algorithm>
#include <array>
#include <cmath>
#include <cstdint>
#include <mutex>
#include <string>

namespace zax_mandos {

// The controller's inputs as the app numbers them: SDL's buttons 0..25, then the left and right triggers.
constexpr int kEntradas = 28;
constexpr int kGatilloIzq = 26, kGatilloDer = 27;
// What a controller input can do (ZaxMandos.ACCIONES has the same order and the names).
enum Accion {
    A_A, A_B, A_X, A_Y, A_L, A_R, A_ZL, A_ZR, A_START, A_SELECT, A_UP, A_DOWN, A_LEFT, A_RIGHT,
    A_ESPECIAL,  // X and A together (the strong move of many weapons)
    A_FIJAR,     // the port's lock-on
    A_CAMARA,    // the camera behind the hunter: a short L
    A_PATADA,    // the touch panel's kick
    A_SALTAR,    // skip the scene, when the game lets it
    A_MENU,      // the port's menu (the app opens it)
    A_OBJ_ANT, A_OBJ_SIG,  // the item bar, one to each side
    A_RUEDA,     // held: the right stick chooses in the port's item wheel (the app draws it)
    kAcciones
};
// The config the app sends: these numbers, then one input per action (-1 none).
enum Cfg {
    C_VERSION, C_DZ_IZQ_IN, C_DZ_IZQ_OUT, C_DZ_DER_IN, C_DZ_DER_OUT, C_ANTI, C_CURVA, C_GATILLO, C_VIBRA, C_LUZ, C_GIRO,
    C_GIRO_SENS, C_CAM_X, C_CAM_Y, C_INV_X, C_INV_Y, C_CORRER, C_RESISTENCIA, C_INV_GIRO, kCfgFijos
};
constexpr int kCfg = static_cast<int>(kCfgFijos) + static_cast<int>(kAcciones);

struct Config {
    int dz_in[2] = {10, 12}, dz_out[2] = {95, 95};
    int anti = 0, curva = 1, gatillo = 50, vibra = 80, luz = 1, giro = 1, giro_sens = 100;
    int cam_x = 100, cam_y = 100, inv_x = 0, inv_y = 0, correr = 0, resistencia = 1, inv_giro = 0;
    std::array<int, kAcciones> mapa{};
    Config() {
        mapa.fill(-1);
        // (as the engine did before the app sends anything: by position, the lower button is the console's B)
        mapa[A_B] = SDL_GAMEPAD_BUTTON_SOUTH, mapa[A_A] = SDL_GAMEPAD_BUTTON_EAST;
        mapa[A_X] = SDL_GAMEPAD_BUTTON_NORTH, mapa[A_Y] = SDL_GAMEPAD_BUTTON_WEST;
        mapa[A_L] = SDL_GAMEPAD_BUTTON_LEFT_SHOULDER, mapa[A_R] = SDL_GAMEPAD_BUTTON_RIGHT_SHOULDER;
        // (0.0.1, Zax: «es con L1 o LB») the item wheel on the left shoulder, with the console's L
        mapa[A_RUEDA] = SDL_GAMEPAD_BUTTON_LEFT_SHOULDER;
        mapa[A_ZL] = kGatilloIzq, mapa[A_ZR] = kGatilloDer;
        mapa[A_SELECT] = SDL_GAMEPAD_BUTTON_BACK, mapa[A_START] = SDL_GAMEPAD_BUTTON_START;
        mapa[A_UP] = SDL_GAMEPAD_BUTTON_DPAD_UP, mapa[A_DOWN] = SDL_GAMEPAD_BUTTON_DPAD_DOWN;
        mapa[A_LEFT] = SDL_GAMEPAD_BUTTON_DPAD_LEFT, mapa[A_RIGHT] = SDL_GAMEPAD_BUTTON_DPAD_RIGHT;
        mapa[A_FIJAR] = SDL_GAMEPAD_BUTTON_RIGHT_STICK;
    }
};

struct Estado {
    std::mutex m;
    Config c;
    SDL_Gamepad* pads[4]{};
    SDL_Gamepad* activo = nullptr;
    bool probar = false;
    Uint64 ultimo_uso = 0;        // SDL ticks of the active controller's last input (0 never)
    int menu_pedido = 0;          // counts the port menu's presses (the app opens it when it changes)
    // (0.0.5c, Zax: «para acceder, select + start») the two together open the port's menu; each alone is held back a
    // moment (a press of the other in it is the pair) and, let go before that, still reaches the game as a short press
    bool par = false;
    Uint64 par_desde[2]{}, par_pulso[2]{};
    bool antes[kAcciones]{};      // each action's input last time (edges)
    Uint64 camara_hasta = 0;      // the short L of «camera behind»
    bool apunte_mando = false;    // (0.0.5) the right stick is turning the hunter with a bow or a bowgun out
    bool correr_on = false;
    bool rueda = false;           // the port's wheel is up: its input is held
    bool rueda_toma = false;      // the right stick went out with it up: the stick and that input are the wheel's
    Uint64 rueda_desde = 0;       // when its input went down (0: not held)
    float rueda_ang = 0, rueda_mag = 0;
    int carga_antes = 0;
    Uint64 luz_t = 0;
    std::uint32_t luz_rgb = 0xffffffff;
    int efecto = -1;              // the DualSense trigger effect sent last: 0 none, 1 resistance
    Uint64 giro_ns = 0;
    float vivo[kEntradas]{};
    float palancas[8]{};          // raw lx ly rx ry, then as the game gets them
};
inline Estado& E() { static Estado e; return e; }

inline bool Pulsada(SDL_Gamepad* p, int entrada, int gatillo_pct) {
    if (p == nullptr || entrada < 0 || entrada >= kEntradas) return false;
    if (entrada == kGatilloIzq || entrada == kGatilloDer) {
        const Sint16 v = SDL_GetGamepadAxis(p, entrada == kGatilloIzq ? SDL_GAMEPAD_AXIS_LEFT_TRIGGER : SDL_GAMEPAD_AXIS_RIGHT_TRIGGER);
        return v > 32767 * std::clamp(gatillo_pct, 5, 95) / 100;
    }
    return SDL_GetGamepadButton(p, static_cast<SDL_GamepadButton>(entrada));
}

// A stick through the dead zones, the anti-dead zone and the curve: -1..1 each axis.
inline void Palanca(const Config& c, int lado, float x, float y, float& ox, float& oy) {
    const float m = std::sqrt(x * x + y * y);
    const float in = c.dz_in[lado] / 100.f, out = std::max(in + .05f, c.dz_out[lado] / 100.f);
    if (m <= in || m <= 0) { ox = oy = 0; return; }
    float r = std::clamp((m - in) / (out - in), 0.f, 1.f);
    if (c.curva == 1) r = std::pow(r, 1.6f);
    else if (c.curva == 2) r = std::pow(r, .6f);
    r = c.anti / 100.f + (1 - c.anti / 100.f) * r;
    ox = x / m * r, oy = y / m * r;
}

inline void Agregado(SDL_JoystickID id) {
    auto& e = E();
    std::lock_guard<std::mutex> l(e.m);
    for (auto* p : e.pads) if (p != nullptr && SDL_GetGamepadID(p) == id) return;
    for (auto*& p : e.pads) {
        if (p != nullptr) continue;
        p = SDL_OpenGamepad(id);
        if (p == nullptr) return;
        if (SDL_GamepadHasSensor(p, SDL_SENSOR_GYRO)) SDL_SetGamepadSensorEnabled(p, SDL_SENSOR_GYRO, true);
        if (e.activo == nullptr) e.activo = p;
        std::fprintf(stderr, "[Info] Mandos: conectado «%s» (tipo %d)\n", SDL_GetGamepadName(p) ? SDL_GetGamepadName(p) : "?",
                     static_cast<int>(SDL_GetGamepadType(p)));
        return;
    }
}
// (0.0.5, Zax: «me comentan que algunos botones no reconoce o no hace girar») A controller SDL knows no mapping for
// arrives as a bare joystick and was never opened: none of its buttons did anything. It gets a mapping by its counts in
// the usual order of such pads (face buttons, shoulders, select and start, stick clicks; left stick, right stick, then
// the triggers; the D-pad on the first hat), which SDL then opens as any other (SDL_EVENT_GAMEPAD_ADDED). A button in
// the wrong place is put right in «Estilo y botones» (Personalizado). Its name and counts go to the log.
inline void JoystickAgregado(SDL_JoystickID id) {
    if (SDL_IsGamepad(id)) return;
    SDL_Joystick* j = SDL_OpenJoystick(id);
    if (j == nullptr) return;
    const int nb = SDL_GetNumJoystickButtons(j), na = SDL_GetNumJoystickAxes(j), nh = SDL_GetNumJoystickHats(j);
    char guid[64] = {};
    SDL_GUIDToString(SDL_GetJoystickGUID(j), guid, sizeof guid);
    std::string nombre = SDL_GetJoystickName(j) ? SDL_GetJoystickName(j) : "Mando";
    SDL_CloseJoystick(j);
    for (char& ch : nombre) if (ch == ',') ch = ' ';
    std::fprintf(stderr, "[Info] Mandos: «%s» sin mapeo (%d botones, %d ejes, %d crucetas): se le da uno\n", nombre.c_str(), nb, na, nh);
    if (nb + na + nh == 0) return;
    std::string m = std::string(guid) + "," + nombre;
    static constexpr const char* kBotones[] = {"a", "b", "x", "y", "leftshoulder", "rightshoulder", "back", "start", "leftstick", "rightstick"};
    for (int i = 0; i < nb && i < 10; ++i) m += std::string(",") + kBotones[i] + ":b" + std::to_string(i);
    static constexpr const char* kEjes[] = {"leftx", "lefty", "rightx", "righty", "lefttrigger", "righttrigger"};
    for (int i = 0; i < na && i < 6; ++i) m += std::string(",") + kEjes[i] + ":a" + std::to_string(i);
    if (nh > 0) m += ",dpup:h0.1,dpright:h0.2,dpdown:h0.4,dpleft:h0.8";
    if (SDL_AddGamepadMapping(m.c_str()) < 0)
        std::fprintf(stderr, "[Warning] Mandos: el mapeo de «%s» no se aceptó: %s\n", nombre.c_str(), SDL_GetError());
}
inline void Quitado(SDL_JoystickID id) {
    auto& e = E();
    std::lock_guard<std::mutex> l(e.m);
    for (auto*& p : e.pads) {
        if (p == nullptr || SDL_GetGamepadID(p) != id) continue;
        if (e.activo == p) e.activo = nullptr;
        SDL_CloseGamepad(p);
        p = nullptr;
    }
    if (e.activo == nullptr)
        for (auto* p : e.pads) if (p != nullptr) { e.activo = p; break; }
    e.efecto = -1, e.luz_rgb = 0xffffffff;
}
inline void Cerrar() {
    auto& e = E();
    std::lock_guard<std::mutex> l(e.m);
    for (auto*& p : e.pads) if (p != nullptr) { SDL_CloseGamepad(p); p = nullptr; }
    e.activo = nullptr;
}
inline SDL_Gamepad* De(SDL_JoystickID id) {
    for (auto* p : E().pads) if (p != nullptr && SDL_GetGamepadID(p) == id) return p;
    return nullptr;
}
// Who used a controller last: that one plays (two connected, the last that pressed something).
inline void Evento(const SDL_Event& ev) {
    auto& e = E();
    SDL_JoystickID id = 0;
    switch (ev.type) {
    case SDL_EVENT_GAMEPAD_BUTTON_DOWN: id = ev.gbutton.which; break;
    case SDL_EVENT_GAMEPAD_AXIS_MOTION:
        if (std::abs(ev.gaxis.value) < 9000) return;
        id = ev.gaxis.which; break;
    case SDL_EVENT_GAMEPAD_SENSOR_UPDATE: {
        std::lock_guard<std::mutex> l(e.m);
        if (ev.gsensor.sensor != SDL_SENSOR_GYRO || e.activo == nullptr || SDL_GetGamepadID(e.activo) != ev.gsensor.which) return;
        const Uint64 t = ev.gsensor.sensor_timestamp;
        const float dt = e.giro_ns != 0 && t > e.giro_ns ? std::min(.05f, (t - e.giro_ns) / 1e9f) : 0.f;
        e.giro_ns = t;
        if (e.probar || e.c.giro == 0 || dt <= 0 || !Port::Hooks::CameraTurnActive()) return;
        const auto w = Port::Hooks::Weapon();
        const auto s = Port::Hooks::CurrentGameState();
        if (s.place != Port::Hooks::GameState::PLACE_QUEST || s.menu != 0) return;
        const bool apunta = w.known && w.aim > 0;
        if (e.c.giro == 1 && !apunta) return;
        if (e.c.giro == 2 && s.weapon_drawn != 1) return;
        const float k = 57.2958f * dt * e.c.giro_sens / 100.f * (e.c.inv_giro ? -1.f : 1.f);
        const float yaw = -ev.gsensor.data[1] * k, pitch = ev.gsensor.data[0] * k;
        if (std::abs(yaw) + std::abs(pitch) > .01f) Port::Hooks::AddCameraTurn(yaw, pitch);
        return;
    }
    default: return;
    }
    std::lock_guard<std::mutex> l(e.m);
    if (auto* p = De(id)) e.activo = p;
    e.ultimo_uso = SDL_GetTicks();
}

// The controller's part of one input sample. Returns whether a controller is there.
inline bool Leer(mh4n::InputState& in, bool& fijar) {
    auto& e = E();
    std::lock_guard<std::mutex> l(e.m);
    fijar = false;
    SDL_Gamepad* p = e.activo;
    if (p == nullptr || !SDL_GamepadConnected(p)) {
        for (auto& v : e.vivo) v = 0;
        return false;
    }
    const Config& c = e.c;
    for (int i = 0; i < kEntradas; ++i) {
        if (i == kGatilloIzq || i == kGatilloDer)
            e.vivo[i] = std::max(0, static_cast<int>(SDL_GetGamepadAxis(p, i == kGatilloIzq ? SDL_GAMEPAD_AXIS_LEFT_TRIGGER : SDL_GAMEPAD_AXIS_RIGHT_TRIGGER))) / 32767.f;
        else e.vivo[i] = SDL_GetGamepadButton(p, static_cast<SDL_GamepadButton>(i)) ? 1.f : 0.f;
    }
    const auto eje = [&](SDL_GamepadAxis a) { return std::clamp(SDL_GetGamepadAxis(p, a) / 32767.f, -1.f, 1.f); };
    float lx = eje(SDL_GAMEPAD_AXIS_LEFTX), ly = eje(SDL_GAMEPAD_AXIS_LEFTY), rx = eje(SDL_GAMEPAD_AXIS_RIGHTX), ry = eje(SDL_GAMEPAD_AXIS_RIGHTY);
    float plx, ply, prx, pry;
    Palanca(c, 0, lx, ly, plx, ply);
    Palanca(c, 1, rx, ry, prx, pry);
    e.palancas[0] = lx, e.palancas[1] = ly, e.palancas[2] = rx, e.palancas[3] = ry;
    e.palancas[4] = plx, e.palancas[5] = ply, e.palancas[6] = prx, e.palancas[7] = pry;
    if (e.probar) { e.rueda = e.rueda_toma = false, e.rueda_desde = 0; return true; }  // (the test page: the game gets nothing)

    bool on[kAcciones]{};
    for (int a = 0; a < kAcciones; ++a) on[a] = Pulsada(p, c.mapa[a], c.gatillo);
    const Uint64 ahora = SDL_GetTicks();
    {
        static constexpr int kPar[2] = {SDL_GAMEPAD_BUTTON_BACK, SDL_GAMEPAD_BUTTON_START};
        static constexpr Uint64 kEspera = 140, kPulso = 90;
        bool abajo[2];
        for (int i = 0; i < 2; ++i) {
            abajo[i] = SDL_GetGamepadButton(p, static_cast<SDL_GamepadButton>(kPar[i]));
            if (abajo[i] && e.par_desde[i] == 0) e.par_desde[i] = ahora;
            if (!abajo[i] && e.par_desde[i] != 0) {
                // let go before its moment and not in the pair: the game gets its press now, short
                if (!e.par && ahora - e.par_desde[i] < kEspera) e.par_pulso[i] = ahora + kPulso;
                e.par_desde[i] = 0;
            }
        }
        if (abajo[0] && abajo[1] && !e.par) { e.par = true; ++e.menu_pedido; e.par_pulso[0] = e.par_pulso[1] = 0; }
        if (e.par && !abajo[0] && !abajo[1]) e.par = false;
        for (int i = 0; i < 2; ++i) {
            const bool suelto = e.par_desde[i] != 0 && ahora - e.par_desde[i] >= kEspera && !e.par;
            const bool pulso = ahora < e.par_pulso[i];
            for (int a = 0; a < kAcciones; ++a)
                if (c.mapa[a] == kPar[i]) on[a] = suelto || pulso;
        }
    }
    const auto flanco = [&](int a) { return on[a] && !e.antes[a]; };
    const auto s = Port::Hooks::CurrentGameState();
    const bool en_caza = s.place == Port::Hooks::GameState::PLACE_QUEST && s.menu == 0 && !s.front_end;

    // the item wheel: its input held brings it up (at once with the right stick out; else after a moment, so that a
    // tap of a button it shares does not flash it), and the right stick chooses in it. (0.0.1, Zax: «que sirva para
    // activar el menú radial y el joystick derecho para girar… es con L1 o LB»: the left shoulder, the console's L
    // too.) Until the stick goes out, a button it shares keeps doing its own (the camera, the item bar); from then on
    // the stick and that input are the wheel's, not the game's.
    const float rm = std::sqrt(prx * prx + pry * pry);
    if (!(on[A_RUEDA] && en_caza)) e.rueda = e.rueda_toma = false, e.rueda_desde = 0;
    else {
        if (e.rueda_desde == 0) e.rueda_desde = ahora;
        if (rm > .5f) e.rueda_toma = true;
        if (e.rueda_toma || ahora - e.rueda_desde >= 180) e.rueda = true;
    }
    if (e.rueda_toma && rm > .35f) e.rueda_ang = std::atan2(pry, prx), e.rueda_mag = rm;
    if (!e.rueda_toma) e.rueda_mag = 0;

    static constexpr std::pair<int, std::uint32_t> kBits[] = {
        {A_A, mh4n::kPadA}, {A_B, mh4n::kPadB}, {A_X, mh4n::kPadX}, {A_Y, mh4n::kPadY}, {A_L, mh4n::kPadL}, {A_R, mh4n::kPadR},
        {A_START, mh4n::kPadStart}, {A_SELECT, mh4n::kPadSelect}, {A_UP, mh4n::kPadUp}, {A_DOWN, mh4n::kPadDown},
        {A_LEFT, mh4n::kPadLeft}, {A_RIGHT, mh4n::kPadRight}};
    for (const auto& [a, bit] : kBits) {
        if (!on[a]) continue;
        if (e.rueda_toma && c.mapa[a] == c.mapa[A_RUEDA]) continue;
        in.buttons |= bit;
    }
    // «Correr» as a switch (Ajustes para cazar): with the weapon sheathed in the field, a press keeps R held until the
    // next press, the weapon comes out, or the stick has been let go
    if (c.correr == 1 && en_caza && s.weapon_drawn == 0) {
        if (flanco(A_R)) e.correr_on = !e.correr_on;
        if (std::abs(plx) + std::abs(ply) < .05f) e.correr_on = false;
        if (e.correr_on) in.buttons |= mh4n::kPadR;
        else in.buttons &= ~mh4n::kPadR;
    } else e.correr_on = false;
    if (on[A_ZL] && !(e.rueda_toma && c.mapa[A_ZL] == c.mapa[A_RUEDA])) in.zl = true;
    if (on[A_ZR] && !(e.rueda_toma && c.mapa[A_ZR] == c.mapa[A_RUEDA])) in.zr = true;
    if (on[A_ESPECIAL] && !(e.rueda_toma && c.mapa[A_ESPECIAL] == c.mapa[A_RUEDA])) in.buttons |= mh4n::kPadX | mh4n::kPadA;
    if (flanco(A_CAMARA)) e.camara_hasta = ahora + 90;
    if (ahora < e.camara_hasta) in.buttons |= mh4n::kPadL;
    if (on[A_PATADA] != e.antes[A_PATADA]) Port::Hooks::SetKickHeld(on[A_PATADA]);
    if (flanco(A_SALTAR)) Port::Hooks::TapCinematicSkip();
    if (flanco(A_MENU)) ++e.menu_pedido;
    if ((flanco(A_OBJ_ANT) || flanco(A_OBJ_SIG)) && !s.front_end && s.menu == 0 && s.item_bar_shown == 1)
        Port::Hooks::ScrollItemBar(on[A_OBJ_ANT] ? -1 : 1);
    fijar = on[A_FIJAR];
    for (int a = 0; a < kAcciones; ++a) e.antes[a] = on[a];

    in.circle_x = static_cast<s16>(std::lround(plx * 156)), in.circle_y = static_cast<s16>(std::lround(-ply * 156));
    if (!e.rueda) {
        const float sx = std::clamp(prx * c.cam_x / 100.f, -1.f, 1.f) * (c.inv_x ? -1 : 1);
        const float sy = std::clamp(pry * c.cam_y / 100.f, -1.f, 1.f) * (c.inv_y ? -1 : 1);
        // (0.0.5, Zax: «con el mando hay problemas de mover el arco… el comportamiento es único para los nuevos botones,
        // clásicos de 3DS y para mando») the bow and the bowguns on the controller, its own way: out of the sight the
        // right stick turns the hunter and the camera with him (the free aim, FreeAimStep), so the shot goes where the
        // view looks; in the sight it moves the sight, the stick up aiming up (the game's own stick up lowers it)
        const int apunte = en_caza ? Port::Hooks::FreeAimState() : 0;
        if (apunte == 1 && std::abs(sx) + std::abs(sy) > .12f) {
            Port::Hooks::SetFreeAim(static_cast<int>(std::lround(sx * 1000)), static_cast<int>(std::lround(-sy * 1000)));
            e.apunte_mando = true;
            in.cstick_x = in.cstick_y = 0;
        } else {
            if (e.apunte_mando) Port::Hooks::SetFreeAim(0), e.apunte_mando = false;
            in.cstick_x = static_cast<s16>(std::lround(sx * 156));
            // (0.0.6, Zax: «sigue invertido») in the sight as out of it: the stick up aims up (as the camera's)
            in.cstick_y = static_cast<s16>(std::lround(-sy * 156));
        }
    }
    return true;
}
// Whether a held moment (the short L) still has to end: the loop sends once more then.
// (0.0.4, Zax: «hay input lag en personas con control o mando») a controller is connected: the app's loop must not
// sleep long between looks at it (SDL's gamepad events wake nothing; only the next turn of the loop reads them)
inline bool Conectado() {
    auto& e = E();
    std::lock_guard<std::mutex> l(e.m);
    return e.activo != nullptr;
}

inline bool Pendiente() {
    auto& e = E();
    std::lock_guard<std::mutex> l(e.m);
    return e.camara_hasta != 0 && SDL_GetTicks() >= e.camara_hasta ? (e.camara_hasta = 0, true) : false;
}

// Once a loop: rumble at each charge level, the light bar, the DualSense triggers.
inline void Tick() {
    auto& e = E();
    std::lock_guard<std::mutex> l(e.m);
    SDL_Gamepad* p = e.activo;
    if (p == nullptr) return;
    // (97) every 30 ms is enough for a charge level's rumble: the loop may turn far more often than that
    static Uint64 visto = 0;
    const Uint64 t = SDL_GetTicks();
    if (t - visto < 30) return;
    visto = t;
    const auto w = Port::Hooks::Weapon();
    const int carga = w.known ? std::max(0, w.charge) : 0;
    if (carga > e.carga_antes && e.c.vibra > 0 && !e.probar) {
        const Uint16 f = static_cast<Uint16>(std::min(65535, 18000 * carga * e.c.vibra / 100));
        SDL_RumbleGamepad(p, f, f, static_cast<Uint32>(70 + 40 * carga));
    }
    e.carga_antes = carga;
    const Uint64 ahora = SDL_GetTicks();
    if (ahora - e.luz_t < 250) return;
    e.luz_t = ahora;
    const SDL_PropertiesID props = SDL_GetGamepadProperties(p);
    if (e.c.luz != 0 && SDL_GetBooleanProperty(props, SDL_PROP_GAMEPAD_CAP_RGB_LED_BOOLEAN, false)) {
        // the weapon's colour (the port's own palette for the 14 classes), or the health from green to red
        static constexpr std::uint32_t kArma[16] = {0xd0d0d0, 0xe0e0e0, 0xff9a2e, 0x6fb7ff, 0xffd24a, 0xa0a0ff, 0x8a5cff, 0x4fc3a1,
                                                    0x3a8cff, 0xff5a3a, 0xc8a2ff, 0x5ee08a, 0xe85bd0, 0xb3ff4a, 0x70e0ff, 0x9de05e};
        std::uint32_t rgb = 0x3070ff;
        const auto v = Port::Hooks::Vitals();
        if (e.c.luz == 2 && v.known && v.health_max > 0) {
            const float f = std::clamp(v.health / static_cast<float>(v.health_max), 0.f, 1.f);
            rgb = (static_cast<std::uint32_t>(255 * (1 - f)) << 16) | (static_cast<std::uint32_t>(220 * f) << 8) | 40;
        } else if (w.known && w.weapon >= 0 && w.weapon < 16) rgb = kArma[w.weapon];
        if (rgb != e.luz_rgb) {
            SDL_SetGamepadLED(p, (rgb >> 16) & 0xff, (rgb >> 8) & 0xff, rgb & 0xff);
            e.luz_rgb = rgb;
        }
    }
    // the DualSense: the right trigger hardens while a weapon that charges is out (great sword, hammer, bow)
    if (SDL_GetGamepadType(p) == SDL_GAMEPAD_TYPE_PS5) {
        const bool carga_arma = w.known && (w.weapon == 0 || w.weapon == 2 || w.weapon == 10 || w.weapon == 15);
        const auto s = Port::Hooks::CurrentGameState();
        const int quiere = e.c.resistencia && !e.probar && carga_arma && s.weapon_drawn == 1 ? 1 : 0;
        if (quiere != e.efecto) {
            Uint8 ds5[47]{};
            ds5[0] = 0x04 | 0x08;  // (the right and the left trigger's effects)
            const Uint8 nada[11] = {0x05};
            const Uint8 resiste[11] = {0x01, 0x00, 0x6e};
            std::copy(std::begin(quiere ? resiste : nada), std::end(quiere ? resiste : nada), ds5 + 10);
            std::copy(std::begin(nada), std::end(nada), ds5 + 21);
            SDL_SendGamepadEffect(p, ds5, sizeof ds5);  // (refused over a connection that can't: asked once, not every loop)
            e.efecto = quiere;
        }
    }
}

}  // namespace zax_mandos

// ---- the app's side (ZaxMandos.java)
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMandos_nativeConfig(JNIEnv* env, jclass, jintArray cfg) {
    using namespace zax_mandos;
    if (cfg == nullptr || env->GetArrayLength(cfg) < kCfg) return;
    jint v[kCfg];
    env->GetIntArrayRegion(cfg, 0, kCfg, v);
    if (v[C_VERSION] != 1) return;
    Config c;
    c.dz_in[0] = std::clamp<int>(v[C_DZ_IZQ_IN], 0, 50), c.dz_out[0] = std::clamp<int>(v[C_DZ_IZQ_OUT], 50, 100);
    c.dz_in[1] = std::clamp<int>(v[C_DZ_DER_IN], 0, 50), c.dz_out[1] = std::clamp<int>(v[C_DZ_DER_OUT], 50, 100);
    c.anti = std::clamp<int>(v[C_ANTI], 0, 40), c.curva = std::clamp<int>(v[C_CURVA], 0, 2), c.gatillo = std::clamp<int>(v[C_GATILLO], 5, 95);
    c.vibra = std::clamp<int>(v[C_VIBRA], 0, 100), c.luz = std::clamp<int>(v[C_LUZ], 0, 2), c.giro = std::clamp<int>(v[C_GIRO], 0, 2);
    c.giro_sens = std::clamp<int>(v[C_GIRO_SENS], 20, 300), c.cam_x = std::clamp<int>(v[C_CAM_X], 20, 300), c.cam_y = std::clamp<int>(v[C_CAM_Y], 20, 300);
    c.inv_x = v[C_INV_X] != 0, c.inv_y = v[C_INV_Y] != 0, c.correr = v[C_CORRER] != 0, c.resistencia = v[C_RESISTENCIA] != 0;
    c.inv_giro = v[C_INV_GIRO] != 0;
    for (int a = 0; a < kAcciones; ++a) c.mapa[a] = v[kCfgFijos + a] >= 0 && v[kCfgFijos + a] < kEntradas ? v[kCfgFijos + a] : -1;
    auto& e = E();
    std::lock_guard<std::mutex> l(e.m);
    e.c = c;
    e.efecto = -1, e.luz_rgb = 0xffffffff;
}
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMandos_nativeProbar(JNIEnv*, jclass, jboolean on) {
    auto& e = zax_mandos::E();
    std::lock_guard<std::mutex> l(e.m);
    e.probar = on;
    if (on && e.activo != nullptr) Port::Hooks::SetKickHeld(false);
}
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMandos_nativeVibrar(JNIEnv*, jclass, jint ms) {
    auto& e = zax_mandos::E();
    std::lock_guard<std::mutex> l(e.m);
    if (e.activo != nullptr) SDL_RumbleGamepad(e.activo, 30000, 30000, static_cast<Uint32>(std::clamp<int>(ms, 30, 600)));
}
// [0] controllers connected, [1] SDL's type, [2..29] the 28 inputs (0..1), [30..37] the sticks raw and as the game gets
// them, [38] battery % (-1 unknown), [39] capabilities (1 rumble, 2 light, 4 trigger rumble, 8 gyro, 16 DualSense),
// [40] ms since its last input (-1 never), [41] the wheel open, [42] its angle, [43] how far the stick is, [44] the port
// menu's presses. Returns how many it wrote (0: the array is short).
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxMandos_nativeVivo(JNIEnv* env, jclass, jfloatArray out) {
    using namespace zax_mandos;
    constexpr int n = 45;
    if (out == nullptr || env->GetArrayLength(out) < n) return 0;
    float v[n]{};
    auto& e = E();
    {
        std::lock_guard<std::mutex> l(e.m);
        for (auto* p : e.pads) if (p != nullptr) v[0] += 1;
        SDL_Gamepad* p = e.activo;
        if (p != nullptr && e.probar) {  // (the test page: read now, the main loop only reads on events)
            for (int i = 0; i < kEntradas; ++i) {
                if (i == kGatilloIzq || i == kGatilloDer)
                    e.vivo[i] = std::max(0, static_cast<int>(SDL_GetGamepadAxis(p, i == kGatilloIzq ? SDL_GAMEPAD_AXIS_LEFT_TRIGGER : SDL_GAMEPAD_AXIS_RIGHT_TRIGGER))) / 32767.f;
                else e.vivo[i] = SDL_GetGamepadButton(p, static_cast<SDL_GamepadButton>(i)) ? 1.f : 0.f;
            }
            const auto eje = [&](SDL_GamepadAxis a) { return std::clamp(SDL_GetGamepadAxis(p, a) / 32767.f, -1.f, 1.f); };
            e.palancas[0] = eje(SDL_GAMEPAD_AXIS_LEFTX), e.palancas[1] = eje(SDL_GAMEPAD_AXIS_LEFTY);
            e.palancas[2] = eje(SDL_GAMEPAD_AXIS_RIGHTX), e.palancas[3] = eje(SDL_GAMEPAD_AXIS_RIGHTY);
            Palanca(e.c, 0, e.palancas[0], e.palancas[1], e.palancas[4], e.palancas[5]);
            Palanca(e.c, 1, e.palancas[2], e.palancas[3], e.palancas[6], e.palancas[7]);
        }
        if (p != nullptr) {
            v[1] = static_cast<float>(SDL_GetGamepadType(p));
            for (int i = 0; i < kEntradas; ++i) v[2 + i] = e.vivo[i];
            for (int i = 0; i < 8; ++i) v[30 + i] = e.palancas[i];
            int pct = -1;
            SDL_GetGamepadPowerInfo(p, &pct);
            v[38] = static_cast<float>(pct);
            const SDL_PropertiesID props = SDL_GetGamepadProperties(p);
            int caps = 0;
            if (SDL_GetBooleanProperty(props, SDL_PROP_GAMEPAD_CAP_RUMBLE_BOOLEAN, false)) caps |= 1;
            if (SDL_GetBooleanProperty(props, SDL_PROP_GAMEPAD_CAP_RGB_LED_BOOLEAN, false)) caps |= 2;
            if (SDL_GetBooleanProperty(props, SDL_PROP_GAMEPAD_CAP_TRIGGER_RUMBLE_BOOLEAN, false)) caps |= 4;
            if (SDL_GamepadHasSensor(p, SDL_SENSOR_GYRO)) caps |= 8;
            if (SDL_GetGamepadType(p) == SDL_GAMEPAD_TYPE_PS5) caps |= 16;
            v[39] = static_cast<float>(caps);
        }
        v[40] = e.ultimo_uso == 0 ? -1.f : static_cast<float>(SDL_GetTicks() - e.ultimo_uso);
        v[41] = e.rueda ? 1.f : 0.f, v[42] = e.rueda_ang, v[43] = e.rueda_mag, v[44] = static_cast<float>(e.menu_pedido);
    }
    env->SetFloatArrayRegion(out, 0, n, v);
    return n;
}
extern "C" JNIEXPORT jstring JNICALL Java_com_mh4u_projectzax_ZaxMandos_nativeNombre(JNIEnv* env, jclass) {
    auto& e = zax_mandos::E();
    std::string nombre;
    {
        std::lock_guard<std::mutex> l(e.m);
        if (e.activo != nullptr && SDL_GetGamepadName(e.activo) != nullptr) nombre = SDL_GetGamepadName(e.activo);
    }
    return env->NewStringUTF(nombre.c_str());
}
