#pragma once
// Included only by zax_main.cpp. UI-thread finger snapshots feed the runtime input pump.
#include <jni.h>
#include "zax_keyboard_jni.h"
#include <algorithm>
#include <chrono>
#include <mutex>
#include <cstdint>

namespace val_habar {
using Clock = std::chrono::steady_clock;
static std::mutex guard;
static bool hunt = false;
static bool right_stick_down = false;
// (0.4.39) The player let the lock-on go himself (the button, R3): the lock-on that follows the hunt (zax_lock_follow.h)
// must not ask for it again. Read and cleared there.
static bool player_released = false;
static int focus_state(bool toggle) {
    if (!hunt || !zax_ajuste_bool("Controls", "LockOn", true)) {
        if (Port::Hooks::LockOn()) Port::Hooks::SetLockOn(false);
        return 0;
    }
    // A target toggle may only arm an eligible local monster. Losing it disarms the camera,
    // so a new monster entering the area cannot silently inherit the previous lock.
    const int candidate = Port::Hooks::LockTargetAvailable();
    if (candidate <= 0) {
        if (Port::Hooks::LockOn()) Port::Hooks::SetLockOn(false);
        return 0;
    }
    if (toggle) {
        bool enable = !Port::Hooks::LockOn();
        player_released = !enable;
        if (enable && Port::Hooks::TargetCamMonster() <= 0) Port::Hooks::TapTargetCamera();
        Port::Hooks::SetLockOn(enable);
    }
    if (!Port::Hooks::LockOn()) return 1;
    return Port::Hooks::LockOnFollowing() ? 3 : 2;
}
struct CameraSurface {
    bool allowed = false, has_lower = false;
    float left = 0, top = 0, right = 0, bottom = 0;
};
static CameraSurface camera_surface;
static int keys = 0, cx = 0, cy = 0;
// (0.2.0-beta 96) «Clásico 3DS»: its ZL and ZR keys, bits 14 and 15 of the touch controls' word (as the console's HID has them)
static bool touch_zl = false, touch_zr = false;
// (0.4.40) The C-stick the touch controls hold (the mod's item wheel: its button's drag), -156..156, y up; 0 0 none.
static int stick_cx = 0, stick_cy = 0;
static Clock::time_point pulse_until[12]{};
static Clock::time_point pulse_from[12]{};  // (171) a pulse that starts later (val_habar_pulse's `after`)
// (0.2.0-beta 171) «Saltar» over one of the game's films: its A and START held until then (not cleared with the keys:
// the touch controls let go of everything as the film takes them away)
static Clock::time_point film_skip_until{};
static void clear() {
    keys = cx = cy = 0;
    touch_zl = touch_zr = false;
    stick_cx = stick_cy = 0;
    for (auto& e : pulse_until) e = {};
    for (auto& e : pulse_from) e = {};
}
}
inline void val_habar_camera_surface(bool allowed, bool has_lower, float left, float top, float right, float bottom) {
    std::lock_guard<std::mutex> lock(val_habar::guard);
    val_habar::camera_surface = {allowed, has_lower, left, top, right, bottom};
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_canTurnHere(JNIEnv*, jclass, jfloat x, jfloat y) {
    std::lock_guard<std::mutex> lock(val_habar::guard);
    const auto& s = val_habar::camera_surface;
    return s.allowed && x >= 0.5f && x <= 1 && y >= 0 && y <= 1 &&
           !(s.has_lower && x >= s.left && x < s.right && y >= s.top && y < s.bottom) &&
           (Port::Hooks::CameraTurnActive() || Port::Hooks::TownCameraActive());  // (prueba 422: the town's camera too)
}
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_turnCamera(JNIEnv*, jclass, jfloat yaw, jfloat pitch) {
    std::lock_guard<std::mutex> lock(val_habar::guard);
    if (val_habar::camera_surface.allowed && (Port::Hooks::CameraTurnActive() || Port::Hooks::TownCameraActive()))
        Port::Hooks::AddCameraTurn(yaw, pitch);
}
inline void val_habar_mode(bool hunt) {
    std::lock_guard<std::mutex> lock(val_habar::guard);
    if (val_habar::hunt != hunt) {
        val_habar::clear();
        val_habar::hunt = hunt;
        if (!hunt && Port::Hooks::LockOn()) Port::Hooks::SetLockOn(false);
    }
}
extern "C" JNIEXPORT jboolean JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_huntMode(JNIEnv*, jclass) {
    std::lock_guard<std::mutex> lock(val_habar::guard);
    return val_habar::hunt;
}
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_beltSlot(JNIEnv*, jclass) {
    const auto s = Port::Hooks::CurrentGameState();
    if (s.front_end || s.menu != 0 || s.place != Port::Hooks::GameState::PLACE_QUEST ||
        s.item_bar_shown != 1 || s.weapon_drawn != 0) return -1;
    return s.selected_pouch_slot;
}
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_contextActions(JNIEnv*, jclass) {
    // (0.2.0-beta 171) also over the game's films: «Saltar» and the gear alone, no other button on the video
    // (171, Zax: «que respondan al tacto desde el inicio, quitemos la cruceta») and the front end (the title, the saves,
    // the new hunter's screens: 0x8000000), where the app shows no pad: those screens answer the finger
    return Port::Hooks::ContextActions() | (Port::Hooks::CinematicSkipOffered() || Port::Hooks::MoviePlaying() ? 32 : 0) |
           (Port::Hooks::CurrentGameState().front_end != 0 ? 0x8000000 : 0) |
           (Port::OneScreen::CreationPlatesOnTop() ? 0x10000000 : 0);  // (the new hunter's own Accept / Back are up)
}
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_skipCinematic(JNIEnv*, jclass) {
    if (Port::Hooks::CinematicSkipOffered()) { Port::Hooks::TapCinematicSkip(); return; }
    if (!Port::Hooks::MoviePlaying()) return;
    // a film: the game skips it with a press (seen on the phone: the opening film goes with A), held long enough to span
    // a sample of the pad
    std::lock_guard<std::mutex> lock(val_habar::guard);
    val_habar::film_skip_until = val_habar::Clock::now() + std::chrono::milliseconds(130);
}
// 0 unavailable, 1 available, 2 armed, 3 tracking a real monster.
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_targetLock(JNIEnv*, jclass, jboolean toggle) {
    std::lock_guard<std::mutex> lock(val_habar::guard);
    return val_habar::focus_state(toggle);
}
// (0.2.0-beta, Zax: «al mantener [Fijar]… cabeza, cola, cuerpo, ala, piernas, algo así tipo Outlanders») the wheel of
// parts: what the monster has (Port::Hooks::LockPartsInfo: bit n the part n, bit 8 arms for wings, bits 12-14 the part
// now, bit 15 a monster known), and the part chosen, which turns the lock-on on when it is off (returns its state, as
// targetLock does)
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_lockParts(JNIEnv*, jclass) {
    return Port::Hooks::LockPartsInfo();
}
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_lockPart(JNIEnv*, jclass, jint part) {
    std::lock_guard<std::mutex> lock(val_habar::guard);
    Port::Hooks::SetLockPart(part);
    return val_habar::focus_state(!Port::Hooks::LockOn());
}
extern "C" JNIEXPORT jlong JNICALL Java_com_mh4u_projectzax_ZaxGsState_nativeState(JNIEnv*, jclass) {
    const auto s = Port::Hooks::CurrentGameState();
    if (s.place != Port::Hooks::GameState::PLACE_QUEST || s.menu != 0 || s.front_end || s.weapon < 0 || s.weapon > 14)
        return -1;
    const int drawn = std::clamp(s.weapon_drawn, -1, 1);
    const int action = s.action < 0 || s.action >= 0xffff ? -1 : s.action;
    const int candidate = Port::Hooks::LockTargetAvailable();
    return jlong(s.weapon==10 && s.bow_type==1 ? 16 : s.weapon+1) | (jlong(drawn+1)<<5) | (jlong(action+1)<<7) | (jlong(candidate+1)<<24);
}
// (0.2.0-beta, Project Zax) «Botones vivos»: the hunter's weapon as the game itself keeps it (Port::Hooks::Weapon(),
// port/src/zax_vivos.h), as whole numbers in a fixed order the app knows (ZaxArma.leer: the first is the order's
// version). Returns how many it wrote: 0 when nothing is known this frame (no hunt, another version of the game, a
// reading out of the game's ranges) or the array is too short. An app that never asks loses nothing.
// (0.2.0-beta 122, Zax: «quiero recrear este ataque y adaptarlo a nuestros botones») the great sword's new chain, the
// app's «Ataques» (port/src/zax_cadena.h): on or off and the slash the finger holds (each poll), a slash let go, and the
// absolute's impact for the app's flash (ms since it, -1 none).
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_gsCadena(JNIEnv*, jclass, jboolean on, jint held) {
    Port::Hooks::GsChainState(on == JNI_TRUE, held);
}
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_gsCadenaPedir(JNIEnv*, jclass, jint step) {
    Port::Hooks::GsChainWant(step);
}
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_gsCadenaGolpe(JNIEnv*, jclass, jint step) {
    Port::Hooks::GsChainStruck(step);
}
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_gsCadenaDestello(JNIEnv*, jclass) {
    return Port::Hooks::GsChainFlashMs();
}
extern "C" JNIEXPORT jint JNICALL Java_com_mh4u_projectzax_ZaxGsState_nativeWeapon(JNIEnv* env, jclass, jintArray out) {
    const Port::Hooks::WeaponLive w = Port::Hooks::Weapon();
    if (!w.known || out == nullptr) return 0;
    const jint v[] = {1, w.weapon, w.form, w.charge, w.charge_before, w.charge_time, w.charge_full, w.gauge, w.gauge2,
                      w.demon, w.phial, w.clip, w.clip_size, w.ammo, w.ammo_left, w.coating, w.aim,
                      static_cast<jint>(w.condition), w.weapon_time, w.common_time, w.attack_type, w.kinsect,
                      w.kinsect_stamina, w.pl_st, w.act_st, w.act_no, w.riding};
    const jsize n = static_cast<jsize>(sizeof v / sizeof v[0]);
    if (env->GetArrayLength(out) < n) return 0;
    env->SetIntArrayRegion(out, 0, n, v);
    return n;
}
inline void val_habar_controller_lock(bool down) {
    std::lock_guard<std::mutex> lock(val_habar::guard);
    if (down && !val_habar::right_stick_down) val_habar::focus_state(true);
    val_habar::right_stick_down = down;
}
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_snapshot(JNIEnv*, jclass, jint buttons, jint x, jint y, jboolean hunt, jboolean cancel) {
    using namespace val_habar;
    std::lock_guard<std::mutex> lock(guard);
    if (cancel) { clear(); return; }
    if (val_habar::hunt != static_cast<bool>(hunt)) return;
    const auto now = Clock::now();
    // A short touchscreen tap must span a HID sample at 30 fps.
    for (int i = 0; i < 12; ++i) {
        if ((buttons & ~keys) & (1 << i)) pulse_from[i] = now, pulse_until[i] = now + std::chrono::milliseconds(65);
    }
    keys = buttons & 0xfff;
    touch_zl = (buttons & (1 << 14)) != 0, touch_zr = (buttons & (1 << 15)) != 0;
    cx = std::clamp<int>(x,-156,156); cy = std::clamp<int>(y,-156,156);
}
// (0.2.0-beta 171) A button's press from a touch on the game's own picture (zax_main.cpp: the creation's «L R Category»,
// the title's «PRESS A»): held long enough to span a sample of the pad, as a tap on a key of the touch controls is
// (`ms`: about three of the game's frames. The game counts a held button's repeats in frames: at 240 FPS a press of
// 90 ms was twenty frames, and one touch on «R» went two to six categories on, seen on the phone)
// (171, the title's questions: a touch on «Yes» is the pad's left and then A) `after`: the press starts that many
// milliseconds from now, for the second button of a touch that is two presses
inline void val_habar_pulse(int bit, int ms, int after = 0) {
    if (bit < 0 || bit >= 12) return;
    std::lock_guard<std::mutex> lock(val_habar::guard);
    val_habar::pulse_from[bit] = val_habar::Clock::now() + std::chrono::milliseconds(std::clamp(after, 0, 1000));
    val_habar::pulse_until[bit] = val_habar::pulse_from[bit] + std::chrono::milliseconds(std::clamp(ms, 10, 90));
}
// (0.0.5c, Zax: «cuando se ponga pause que los botones ya no se encuentre presente solo para quitar el pause») the pause's
// key (ZaxMotorControls.resume): START, then A, then B while the game stays paused
extern "C" JNIEXPORT void JNICALL Java_com_mh4u_projectzax_ZaxMotorControls_resumeGame(JNIEnv*, jclass, jint step) {
    static constexpr int kBits[] = {3, 0, 1};
    if (step >= 0 && step < 3) val_habar_pulse(kBits[step], 80);
}
template<typename Input>
inline void val_habar_apply(Input& in) {
    using namespace val_habar;
    std::lock_guard<std::mutex> lock(guard);
    int held = keys;
    const auto now = Clock::now();
    for (int i = 0; i < 12; ++i) if (now >= pulse_from[i] && now < pulse_until[i]) held |= 1 << i;
    if (now < film_skip_until) held |= 1 << 0 | 1 << 3;  // (A and START)
    in.buttons |= held;
    if (touch_zl) in.zl = true;
    if (touch_zr) in.zr = true;
    if (cx || cy) { in.circle_x = cx; in.circle_y = cy; }
    if (stick_cx || stick_cy) { in.cstick_x = stick_cx; in.cstick_y = stick_cy; }
}
// (0.4.40) The touch controls' C-stick (ZaxMod.cstick: the item wheel's button); 0 0 lets it go.
inline void val_habar_cstick(int x, int y) {
    std::lock_guard<std::mutex> lock(val_habar::guard);
    val_habar::stick_cx = std::clamp(x, -156, 156);
    val_habar::stick_cy = std::clamp(y, -156, 156);
}
