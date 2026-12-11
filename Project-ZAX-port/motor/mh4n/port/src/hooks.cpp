#include "../../native/include/mh4n/stereo_depth.h"  // (the scene pass's switches: PublishSceneSwitches)
#include "../../native/include/mh4n/native_calls.h"  // (0.4.44: the port's native functions, zax_mod_port.h)
#include "hooks.h"

#include "game_addr.h"
#include "hunt_aids.h"
#ifndef __ANDROID__
#include "presence.h"  // (where the player is: the PC app's Discord Rich Presence)
#endif
#include "weapon_tree.h"
#include "onescreen.h"
#include "zax_quest_map.h"
#include "swkbd_bridge.h"
#include "gather.h"  // (gather everything in one press, 1.0.1)
#include "zax_drink_walk.h"  // (moving while the hunter drinks)
#include "zax_drink_legs.h"  // (and his legs walking as he does)
#include "zax_focus_pivot.h"  // (0.4.36: the focus turns him in steps)

#include <algorithm>
#include <unordered_map>
#include <unordered_set>
#include <atomic>
#include <chrono>
#include <cctype>
#include <cmath>
#include <cstdint>
#include <cstdlib>
#include <cstring>
#include <fstream>
#include <initializer_list>
#include <iterator>
#include <map>
#include <mutex>
#include <set>
#include <sstream>
#include <string_view>
#include <thread>
#include <utility>
#include <vector>
#include <fmt/format.h>
#if __has_include("mh4n/pacing_trace.h")
#include "mh4n/guest_sleep.h"
#include "mh4n/pacing_trace.h"
#define PACE_MARK(kind, value) mh4n::pacing::Mark(mh4n::pacing::kind, (value))
#define PACE_GAME_FRAME(value) mh4n::pacing::g_game_frame.store((value), std::memory_order_relaxed)
#else
#define PACE_MARK(kind, value) ((void)0)
#define PACE_GAME_FRAME(value) ((void)0)
#endif

// Guest memory is read and written like recompiled code does, in the mode the build selects
// (RC_PAGED for Azahar's page table, flat otherwise: see tools/recomp/runtime/recomp.h).
extern "C" {
#include "recomp.h"
}

#include "zax_scene_skip.h"
#include "zax_job_poll.h"  // (Motor Zax 0.4.63: the job workers' looks, paced)

namespace mh4n::y2r { std::int64_t LastConversionNs(); }  // (y2r_u.cpp: when a film's frame was last converted)

namespace Port::Hooks {

namespace {

// ── The platform: everything the hooks use from the program that runs the game (platform.h).

/// What the hooks do when no platform was set: nothing.
class NullPlatform final : public Platform {
public:
    void Log(LogLevel, const std::string&) override {}
    std::string UserDir() override { return {}; }
    void SetRefreshRate(double) override {}
    void SetTopScreenRows(std::uint32_t) override {}
    double GameSeconds() override { return 0.0; }
    bool IsRunning() override { return false; }
    void RefreshScreenLayout() override {}
    void SetScreenOverlay(const ScreenOverlay&) override {}
    void SetTopScreenWidth(std::uint32_t) override {}
    bool SetOption(const std::string&, const std::string&) override { return false; }
    std::string GetOption(const std::string&) override { return {}; }
    void InstallNetSync(NetSyncMode, double, std::vector<std::string>&) override {}
    void VoteEndSkip(bool) override {}
    bool EndSkipAgreed() override { return true; }  // no room, no peers
};
NullPlatform null_platform;
Platform* platform = &null_platform;

Platform& P() {
    return *platform;
}

template <typename... Args>
void LogInfo(fmt::format_string<Args...> format, Args&&... args) {
    P().Log(LogLevel::Info, fmt::format(format, std::forward<Args>(args)...));
}

// USA v1.3.0 addresses and offsets (docs/research/system-services.md, widescreen.md). The addresses are GameAddrs
// (game_addr.h, config/port_addresses.txt): another version's library gives each one's address in that version.
GameAddr SMAIN_INSTANCE{0x01057194};  // sMhMain*: the engine's main system (an sMain)
constexpr u32 SMAIN_RATE = 0x2c;            // f32: the unit of delta, in frames per second (60)
constexpr u32 SMAIN_CAP = 0x30;             // f32: frame-rate cap of the frame limiter
constexpr u32 SMAIN_FPS = 0x34;             // f32: measured frame rate, refreshed each second
constexpr u32 SMAIN_DELTA = 0x5c;           // f32: last frame's length in 1/rate s
GameAddr VBLANK_TOP{0x0110d004};      // VBlank counters kept by the GX library
GameAddr VBLANK_BOTTOM{0x0110d008};
GameAddr FRAMES_SUBMITTED{0x010571d4};
GameAddr SLTRENDER_INSTANCE{0x010572cc};
constexpr u32 SLTRENDER_DISPLAY_SKIP = 0x8aa8;  // u32[2] mDisplaySkip: top, bottom
// Render settings word: bits set by sLtRender's property setters (0x00bf685c registers them):
// 0x1 mVSyncEdit, 0x4 mTripleBufferRenderWaitEdit, 0x8 mUpsideToTopEdit, 0x10 mYFlipEdit,
// 0x40 mULCDEnableEdit, 0x100 mParallelRenderingEdit, 0x400 mFSAA_2D,
// 0x100000 mDitherDisplay0, 0x200000 mDitherDisplay1, 0x400000 mProfileRFPS
constexpr u32 SLTRENDER_RENDER_FLAGS = 0x6ba8;
constexpr u32 RENDER_DITHER = 0x300000;         // mDitherDisplay0 | mDitherDisplay1
constexpr u32 RENDER_STEREO = 0x40;             // mULCDEnableEdit: the top screen drawn once per eye
constexpr u32 RENDER_ANTIALIASING = 0x4400;     // mFSAA_2D (0x400) and 0x4000: the game's anti-aliasing
                                                // (the community's Trinity Disabler clears both; without
                                                // them the edges are jagged)
GameAddr SAREA_INSTANCE{0x01057298};      // sMhArea*: the game areas alive (scene-observable.md)
GameAddr SCAMERA_INSTANCE{0x0105729c};    // sMhCamera*
constexpr u32 SCAMERA_VIEWPORTS = 0x18;         // 8 viewports of 0x1a8 bytes
constexpr u32 VIEWPORT_SIZE = 0x1a8;
constexpr u32 VIEWPORT_CAMERA = 0x04;           // uCamera*
constexpr u32 VIEWPORT_DISPLAY = 0x16;          // u8: 0 top screen, 1 bottom screen
constexpr u32 VIEWPORT_SCENE_TEXTURE = 0x0c;    // sub-scene texture: region from its size
constexpr u32 VIEWPORT_Y0 = 0x28, VIEWPORT_Y1 = 0x30;  // region rows (the screen's width)
constexpr u32 VIEWPORT_MODE = 0x15;             // u8 mMode: 0 the whole 400 rows, 2..9 halves or
                                                // quarters of them, 1 and >= 10 a region its
                                                // owner sets (0xa: the virtual-rect mode)
constexpr u32 SLTRENDER_SCENE = 0x6c28;         // nDraw::Scene*: the main render target
constexpr u32 SLTRENDER_TOP_TRANSFER_Y = 0x6e1c;   // u32: first row of the top screen's image in
                                                   // the composited target (512 - 400 = 112)
constexpr u32 SLTRENDER_BOTTOM_TRANSFER_Y = 0x6e24;  // u32: the same for the bottom screen's (112)
constexpr u32 SCENE_TARGET = 0x50, TARGET_TEXTURES = 0x34, TEXTURE_SIZE = 0x18;
constexpr u32 TOP_ROWS = 400, LCD_COLUMNS = 240;   // top screen in framebuffer orientation
constexpr float NATIVE_ASPECT = 400.0f / 240.0f;

float ReadF32(RCtx* ctx, u32 addr) {
    const u32 v = rd32(ctx, addr);
    float f;
    std::memcpy(&f, &v, sizeof(f));
    return f;
}

void WriteF32(RCtx* ctx, u32 addr, float f) {
    u32 v;
    std::memcpy(&v, &f, sizeof(v));
    wr32(ctx, addr, v);
}

/// Options from <Azahar user dir>/mh4u.ini, overridden by environment variables.
struct Options {
    float fps_cap = 0;      // fps / MH4U_FPS: frame-rate cap, 0 = the game's own
    // pace / MH4U_PACE: what starts a frame. vblank: the top screen's emulated VBlank, as a console's vsync does (one
    // frame start a VBlank, or every n-th one for a cap of 1/n of the refresh rate; a frame that runs past its VBlank
    // starts the next at once, so a slow scene is not halved); limiter: the game's own limiter alone (its clock, so
    // its frames drift against the VBlank and the display's vsync, and a picture now and then is shown twice or never).
    // limiter unless set (the Android app sets vblank): the deterministic runs keep the reference's timeline
    bool pace_vblank = false;
    // limiter_sleep / MH4U_LIMITER_SLEEP: the game's limiter sleeps whole milliseconds and then spins on the clock for
    // the rest (1 to 2 ms a frame at full speed: a core busy for nothing, and heat); on: the port sleeps most of it,
    // to within a fraction of a millisecond, and the limiter spins only that (off unless set, as pace)
    bool limiter_sleep = false;
    // even_pace / MH4U_EVEN_PACE (with pace = vblank): when the game cannot hold the cap, it runs at an even half (a
    // third...) of it, every 2nd (3rd...) VBlank, instead of swinging between them (on a 120 Hz screen: 60 steady instead
    // of 70 to 110); back up once its frames have room for the faster rate again, or a try of it holds. (0.2.0-beta 133,
    // Zax: «siguen los tirones, busca la causa real») On unless set off: measured on the POCO X5 Pro, frames shown as soon
    // as ready by a game that could not hold 60 stayed 16, 25 and 33 ms in turn (one in six for 25 ms or more), the
    // stutter seen. Its old key (steady) is not read: it stood off in the players' files. (0.2.0-beta 135, Zax: «que los
    // fps dinámicos en el sistema no estén activados, solo por botón») Off unless set on: the menu's «Paso parejo»
    bool steady = false;
    // fps_free (0.0.4, Zax: «pongamos en ajustes de FPS liberar FPS… que esté como botón esa nota»): on, a numbered limit
    // past the screen's rate is kept as it is (the 171's way: 240 on a 120 Hz screen makes 240 frames); off (the default,
    // the 142's way) it is the screen's own rate. With the even pace on it is always the screen's. (0.0.4, Zax: «el
    // rendimiento de la última beta era la idea») on unless turned off, as the beta 172 had it
    bool free_fps = true;
    float refresh_rate = 0; // refresh_rate / MH4U_REFRESH_RATE: emulated LCD Hz, 0 = the 3DS's
    // job_poll_us / MH4U_JOB_POLL_US: with a frame-rate cap above 60, the game's job workers look for work every that
    // many microseconds instead of every 1 ms (their SleepThread in the loop at JOB_POLL_SLEEP_RET); the main thread
    // waits on them each frame. 0 (the default): the game's own millisecond
    u32 job_poll_us = 0;
    // job_poll_all / MH4U_JOB_POLL_ALL (a measurement aid for the phones): job_poll_us at any cap, 60 and below too
    bool job_poll_all = false;
                            // (or, with an fps above 60, that fps: see RefreshRate)
    float widescreen = 0;   // widescreen / MH4U_WIDESCREEN: top-screen aspect ratio, 0 = native
    bool widescreen_match = false;  // widescreen = match: the top screen takes the frontend's
                                    // window shape (SetWindowSize), resolved by Install
    bool wide_render = false;  // wide_render / MH4U_WIDE_RENDER: render the wider image itself
    u32 trace_every = 0;    // trace_frames / MH4U_TRACE_FRAMES: log frame timing every n frames
    bool trace_panels = false;  // trace_panels / MH4U_TRACE_PANELS: log touch-panel activity
    // (0.2.0-beta 130, Zax: «quita el rastreador que ocupa carga… los añadidos para rastrear») the lines that were only
    // there to learn the game while it played (the HUD's groups, the focus's census, the gatherings and drinks, the
    // touch panels' every tap): off unless trace_dev / MH4U_TRACE_DEV asks for them
    bool trace_dev = false;
    u32 render_set = 0, render_clear = 0;  // render_flags_set/_clear: bits of the render word
    bool dither = true;     // dither / MH4U_DITHER: the game's dither pattern on both screens
    bool stereo_3d = false; // stereo_3d / MH4U_STEREO_3D: the game's stereoscopic 3D (a second pass
                            // of the top screen for the right eye, even with the 3D slider at 0)
    bool antialiasing = true;  // antialiasing / MH4U_ANTIALIASING: the game's own anti-aliasing (off
                               // saves its pass at a high internal resolution, where it matters less)
    float fov = 1.0f;       // fov / MH4U_FOV: the top screen's cameras' vertical field of view times
                            // this, 0.5 to 2 (GetProjMatrix; the MHGU port's Field of view)
    u32 kick_button = 0;    // kick / MH4U_KICK: 3DS button that kicks (the game's pad bits)
    u32 target_button = 0;  // target / MH4U_TARGET: 3DS button for the target camera panel
    u32 skip_button = 0x800;  // skip / MH4U_SKIP: 3DS button that taps the touch screen's Skip
                              // once a quest is complete (ZR unless set: the kick does nothing then)
    u32 skip_end_buttons = 0x400 | 0x800;  // skip_end / MH4U_SKIP_END: buttons held together to end
                                           // the wait after a quest (ZL+ZR), with everyone's say-so online
    float skip_end_hold = 1.0f;  // skip_end_hold / MH4U_SKIP_END_HOLD: seconds they are held
    u32 signal_panel = 0;   // signal_panel: the touch panel's type the app's «Señal» taps (0: found by itself)
    u32 skip_panel = 0xb;   // skip_panel: the touch-screen button whose tap the skip button makes
                            // (the panel manager's Skip, 0xb, as the stylus's tap on it shows)
    int skip_hint = 1;      // skip_hint / MH4U_SKIP_HINT: 0 off, 1 a hint on screen, 2 flashing
    ScreenOverlay touch_overlay;  // touch_overlay / MH4U_TOUCH_OVERLAY (custom layout)
    PanelView quest_overlay{true};   // quest_overlay / MH4U_QUEST_OVERLAY: in quests, the map
                                     // alone, at its size and place
    PanelView target_overlay{true};  // target_overlay / MH4U_TARGET_OVERLAY: with it, the
                                     // target camera panel in a view of its own
    int quest_overlay_test = -1;  // quest_overlay_test / MH4U_QUEST_OVERLAY_TEST: show the map's
                                  // part of slot n all the time (to check the drawing)
    bool quick_items = false;     // quick_items / MH4U_QUICK_ITEMS (1.0.1.1): the quest's item shortcuts panel for
                                  // the app to show on the main screen (GameState::items_slot)
    bool bow_aim = false;         // bow_aim / MH4U_BOW_AIM (1.0.1.1): a bow's shot goes to the monster as it is let go
                                  // (BowAimStep), on unless "off"
    bool monster_focus = true;    // monster_focus (Project ZAX, 0.4.34): the focus on the monster (FocusStep); 0.4.37:
                                  // part of the port, on always (the mod «Enfoque al monstruo» is no more)
    bool hud_edges = true;  // hud_edges / MH4U_HUD_EDGES: with wide_render, HUD to the edges
    u32 trace_layout = 0;   // trace_layout / MH4U_TRACE_LAYOUT: log HUD objects every n frames
    NetSyncMode net_sync = NetSyncMode::Off;  // net_sync / MH4U_NET_SYNC ((Motor Zax 135) off unless turned on, as 4u-native 1.0.2)
    float net_sync_slack = 0;  // net_sync_slack / MH4U_NET_SYNC_SLACK: ms, 0 = the default
    u32 filters_off = 0;    // bloom, motion_blur, depth_of_field, radial_blur, haze = off: the
                            // screen filters (FILTER_* bits) the port skips
    int motion_blur_strength = 50;  // motion_blur_strength: the motion blur's bar, 0 to 100; 50 is the game's own
                                    // (FilterRender)
    bool trace_filters = false;  // trace_filters / MH4U_TRACE_FILTERS: log the filters drawn
    bool trace_state = false;    // trace_state / MH4U_TRACE_STATE: log the game's state (GameState) as it changes
    bool trace_state_actions = false;  // trace_state = actions: the hunter's every action too
    bool trace_weapon = false;   // trace_weapon / MH4U_TRACE_WEAPON: log what changes in the hunter's object (WeaponProbe)
                                 // and, a line a change, the weapon's state the app's keys are given (zax_vivos.h)
    u32 hud_probe = 0;      // hud_probe (tests): the top-screen layout object with this hash drawn off the screen
    // Comforts after jM5557's MH4U QOL mods (Qol* below), each off unless set: qol_hold_gather (holding A carves,
    // gathers, mines and catches bugs again and again), qol_flex_cancel (moving, rolling or another action ends the flex
    // after a drink), qol_sharpen_cancel (B while sharpening rolls out of it), qol_rewards_no_limit (the rewards
    // screen's countdown stands still)
    bool qol_hold_gather = false, qol_flex_cancel = false, qol_sharpen_cancel = false, qol_rewards_no_limit = false;
    // (0.4.44, Project Zax) horn_songs: the Hunting Horn's songs for the app to draw (HornSongs), off unless set
    bool horn_songs = false;
    // (0.0.7 prueba 404, Zax: «un mod de primera persona con interruptor en Añadidos») first_person: the top screen's
    // player camera seen from the hunter's eyes, its look the game's own camera's within a head's limits (FirstPersonView)
    bool first_person = false;
    // (0.0.7 prueba 419, Zax approved the page: Añadidos › Primera persona) its settings: the view's width (0 normal,
    // 1 wide, 2 very wide), how much of the head's motion shows (0-100), the free look (on), how the look comes back on
    // the move (0 never, 1 soft, 2 quick), the eyes' height (0-100, 50 as is), the game's camera while locked on (off)
    int fp_fov = 1, fp_shake = 100, fp_return = 1, fp_eye = 50;
    bool fp_free = true, fp_lock_third = false;
    // (0.0.7 prueba 422, Zax: «en el pueblo no se puede mover la cámara, ni en tercera persona: haz un mod para que sea
    // posible en el pueblo u otros lugares que no abarque la misión») town_camera: where the game's own camera takes no
    // turn (its turnByInput does not run), the port's drag orbits the view about where the game's camera looks (TownView)
    bool town_camera = true;
    // qol_drink_walk (MH4U-project Zax, QolDrinkWalk below): the circle pad moves the hunter while he drinks, at the pace
    // he last walked or ran at; the drink keeps its own time. Off unless set
    bool qol_drink_walk = true;   // (0.4.37: part of the port, on always; the mod «Beber en marcha» is no more)
    // qol_drink_legs (MH4U-project Zax, QolDrinkLegs below): with qol_drink_walk, the legs walk while the hunter drinks
    // and moves (the walk he last walked with, played over the drink on his legs' joints alone). Off unless set
    bool qol_drink_legs = true;   // (0.4.37: the same)
    // rewards_send_all: choosing "Send to Item Box" on the quest's rewards screen sends every reward that fits at once
    // (Alfonso's idea, S43; QolRewardsSendAll below), off unless set
    bool rewards_send_all = false;
    // supply_box_wait (tests, 1.0.2): the supply box keeps the game's wait between items (SupplyBoxStep below: without
    // it, always, each item can be followed by the next at once); off unless set, and live
    bool supply_box_wait = false;
    // dlc_flags (1.0.1): with the game's DLC installed, the save's DLC flag set so that the game uses it in every save
    // (DlcFlagsStep below), on unless "off"; read at the start
    bool dlc_flags = true;
    // single_screen / MH4U_SINGLE_SCREEN: the touch screen's menus drawn on the top screen by the game (onescreen.cpp,
    // after Heavenfall's arrangement); off unless set
    bool single_screen = false;
    bool effects = true;    // effects / MH4U_EFFECTS = off: the game's particle effects are not drawn (Effects below)
    // hud_<part> = dx dy: a part of the hunting HUD moved by this much (top-screen pixels, right and down: the app's
    // layout editor drags it; item_bar is hud_items as an earlier version wrote it)
    float hud_dx[HUD_PART_COUNT] = {}, hud_dy[HUD_PART_COUNT] = {};
    float hud_scale[HUD_PART_COUNT] = {1, 1, 1, 1, 1, 1, 1, 1, 1, 1, 1};
    u32 hud_hidden = 0;  // (0.4.38, hud_hidden) a bit per part hidden in the layout editor: drawn off the picture
    // (0.4.59, zax_vitals_bars) the app draws the hunter's health and stamina bars in place of the game's (zax_vitals.h)
    bool zax_vitals_bars = true;  // (0.4.59, Zax: part of the port, on from the start, like qol_drink_walk; Menú › Funciones turns it off)
    // (0.4.59) their look: 0 «Trenza» (three strands), 1 «Trenza con brea» (two dark ones woven in), 2 «Holo» (ghosts and rings)
    // (0.2.0-beta) 3 «Línea» (Zax, docs/propuestas/2026-11-29-vida-filo-v6.png): thin bars and the blade's sharpness
    int zax_vitals_style = 3;
    // (0.2.0-beta) the sharpness gauge: 0 the game's, 2 «Filo Rise» (the app's blade)
    int zax_sharp_style = 2;
    // (0.2.0-beta) the bars' effects, a bit each: 1 sparks on a hit and a heal, 2 the stamina's sparks, 4 the rails grow
    // and shrink with his maximum (off: they jump to it)
    int zax_vitals_fx = 7;
};

// The screen filters an option can turn off (see SCREEN_FILTERS below), by option name.
constexpr u32 FILTER_BLOOM = 1u << 0, FILTER_MOTION_BLUR = 1u << 1, FILTER_DEPTH_OF_FIELD = 1u << 2,
              FILTER_RADIAL_BLUR = 1u << 3, FILTER_HAZE = 1u << 4;
constexpr std::pair<const char*, u32> FILTER_OPTIONS[] = {{"bloom", FILTER_BLOOM},
                                                          {"motion_blur", FILTER_MOTION_BLUR},
                                                          {"depth_of_field", FILTER_DEPTH_OF_FIELD},
                                                          {"radial_blur", FILTER_RADIAL_BLUR},
                                                          {"haze", FILTER_HAZE}};

// One switch for each effect: the engine's own depth of field (the scene pass of the renderer, with its bar) is drawn
// only while the game's own effect of that name is on. (0.4.40) The engine's glow follows its own bar alone: the menu's
// "Resplandor" is one bar, 0 nothing at all, and the game's own bloom a choice under it (it can shimmer above 1x).
void PublishSceneSwitches(const Options& o) {
    mh4n::glow_on.store(true, std::memory_order_relaxed);
    mh4n::field_on.store(!(o.filters_off & FILTER_DEPTH_OF_FIELD), std::memory_order_relaxed);
}

/// The 3DS buttons by name, and the bit sPad::processInput gives each in the held word.
constexpr std::pair<const char*, u32> PAD_BITS[] = {
    {"A", 0x2000}, {"B", 0x4000},  {"X", 0x1000},  {"Y", 0x8000},  {"L", 0x100},
    {"R", 0x200},  {"ZL", 0x400},  {"ZR", 0x800},  {"START", 0x8}, {"UP", 0x10},
    {"DOWN", 0x40}, {"LEFT", 0x80}, {"RIGHT", 0x20}};

/// A 3DS button name -> the bit sPad::processInput gives it in the held word.
u32 PadBit(std::string name) {
    std::transform(name.begin(), name.end(), name.begin(), [](unsigned char c) { return std::toupper(c); });
    for (const auto& [n, bit] : PAD_BITS) {
        if (name == n) {
            return bit;
        }
    }
    return 0;
}

/// The name of the 3DS button with that bit ("ZR"), or "".
std::string PadName(u32 bit) {
    for (const auto& [n, b] : PAD_BITS) {
        if (b == bit) {
            return n;
        }
    }
    return "";
}

/// "ZL+ZR" -> the bits of those buttons (0 for a name that isn't one, or "off").
u32 PadBits(const std::string& names) {
    u32 bits = 0;
    std::stringstream in(names);
    std::string name;
    while (std::getline(in, name, '+')) {
        name.erase(std::remove_if(name.begin(), name.end(), [](unsigned char c) { return std::isspace(c); }),
                   name.end());
        const u32 bit = PadBit(name);
        if (bit == 0) {
            return 0;
        }
        bits |= bit;
    }
    return bits;
}

/// The names of the buttons in `bits`, "ZL+ZR".
std::string PadNames(u32 bits) {
    std::string names;
    for (const auto& [n, b] : PAD_BITS) {
        if (bits & b) {
            names += (names.empty() ? "" : "+") + std::string(n);
        }
    }
    return names;
}

bool IsOn(const std::string& value) {
    return value == "1" || value == "true" || value == "on" || value == "yes";
}

bool IsOff(const std::string& value) {
    return value == "0" || value == "false" || value == "off" || value == "no";
}

/// The HUD's parts the player can move (HUD_PARTS below), by their keys: hud_<key> in mh4u.ini.
constexpr const char* HUD_KEYS[HUD_PART_COUNT] = {"clock", "bars", "sharpness", "party", "map", "target", "items", "weapon",
                                                  "frenzy", "lock", "signal"};

/// "hud_bars" -> the part's index, else -1.
int HudPartIndex(const std::string& key) {
    if (key.compare(0, 4, "hud_") != 0) {
        return -1;
    }
    for (int k = 0; k < HUD_PART_COUNT; ++k) {
        if (key.compare(4, std::string::npos, HUD_KEYS[k]) == 0) {
            return k;
        }
    }
    return -1;
}
Options options;
u64 frames = 0;
u64 dialog_drawn_at = 0, item_count_drawn_at = 0, box_frame_at = 0;
// (0.0.1) what a talk shows while it waits, for telling a question from a line (TalkAsks, zax_mod_port.h): the groups
// drawn in the frame while a talk is up (their name and screen, each once), and when ui006's plates were last drawn
struct TalkGroup { u32 hash; u32 screen; };
TalkGroup talk_drawn[96];
int talk_drawn_count = 0;
u64 talk_plate_at = 0;
GameAddr box_full_window{0x01083854};
std::atomic<int> context_actions{0};
int missing_hook_points = 0;  // in the code library Install saw last
std::atomic<bool> quest_map_off{false};  // ToggleQuestMap: the whole touch screen in quests too

// The frontend's surface shape (Port::SetWindowSize), for `widescreen = match`.
u32 window_width = 0;
u32 window_height = 0;

// An overlay or widescreen read at boot has to have the screen layout worked out again once
// the game draws (see Frame): Android works the layout out as the surface appears, before
// the game starts and Install() reads the options. The portrait flag is captured in Install
// too, which runs on the Java thread; the frame hook runs on the guest fiber and must not
// call JNI.
bool relayout_for_overlay = false;
bool relayout_portrait = false;

/// "16:9", "1.7778", "off"/"0" -> aspect ratio (0 = native).
float ParseAspect(const std::string& v) {
    const auto colon = v.find(':');
    if (colon != std::string::npos) {
        const float w = std::strtof(v.c_str(), nullptr);
        const float h = std::strtof(v.c_str() + colon + 1, nullptr);
        return h > 0 ? w / h : 0.0f;
    }
    return std::max(0.0f, std::strtof(v.c_str(), nullptr));
}

void Set(Options& o, const std::string& key, const std::string& value) {
    if (key == "fps") {
        o.fps_cap = std::max(0.0f, std::strtof(value.c_str(), nullptr));
    } else if (key == "pace") {
        o.pace_vblank = value != "limiter";
    } else if (key == "limiter_sleep") {
        o.limiter_sleep = IsOn(value);
    } else if (key == "even_pace") {
        o.steady = IsOn(value);
    } else if (key == "fps_free") {
        o.free_fps = IsOn(value);
    } else if (key == "refresh_rate") {
        o.refresh_rate = std::max(0.0f, std::strtof(value.c_str(), nullptr));
    } else if (key == "job_poll_all") {
        o.job_poll_all = IsOn(value);
    } else if (key == "job_poll_us") {
        o.job_poll_us = static_cast<u32>(std::clamp(std::strtol(value.c_str(), nullptr, 10), 0L, 1000L));
    } else if (key == "widescreen") {
        // match: the frontend passes its window's shape (Port::SetWindowSize) and Install
        // resolves it; the other values are the aspect ratio itself
        o.widescreen_match = value == "match" || value == "auto" || value == "screen";
        o.widescreen = o.widescreen_match ? 0.0f : ParseAspect(value);
    } else if (key == "wide_render") {
        o.wide_render = IsOn(value);
    } else if (key == "dither") {
        o.dither = IsOn(value);
    } else if (key == "stereo_3d") {
        o.stereo_3d = IsOn(value);
    } else if (key == "antialiasing") {
        o.antialiasing = IsOn(value);
    } else if (key == "fov") {
        const float f = std::strtof(value.c_str(), nullptr);
        o.fov = f > 0.0f ? std::clamp(f, 0.5f, 2.0f) : 1.0f;
    } else if (key == "render_flags_set") {
        o.render_set = static_cast<u32>(std::strtoul(value.c_str(), nullptr, 0));
    } else if (key == "render_flags_clear") {
        o.render_clear = static_cast<u32>(std::strtoul(value.c_str(), nullptr, 0));
    } else if (key == "trace_panels") {
        o.trace_panels = IsOn(value);
    } else if (key == "trace_dev") {
        o.trace_dev = IsOn(value);
    } else if (key == "kick") {
        o.kick_button = PadBit(value);
    } else if (key == "target") {
        o.target_button = PadBit(value);
    } else if (key == "skip") {
        o.skip_button = PadBit(value);
    } else if (key == "skip_end") {
        o.skip_end_buttons = PadBits(value);
    } else if (key == "skip_end_hold") {
        o.skip_end_hold = std::clamp(std::strtof(value.c_str(), nullptr), 0.2f, 10.0f);
    } else if (key == "signal_panel") {
        o.signal_panel = static_cast<u32>(std::clamp(std::strtol(value.c_str(), nullptr, 0), 0L, 0xffL));
    } else if (key == "skip_panel") {
        o.skip_panel = static_cast<u32>(std::clamp(std::strtol(value.c_str(), nullptr, 0), 0L, 0xffL));
    } else if (key == "skip_hint") {
        o.skip_hint = IsOff(value) ? 0 : value == "flash" ? 2 : 1;
    } else if (key == "touch_overlay") {
        o.touch_overlay = ParseOverlay(value);
    } else if (key == "quest_overlay") {
        o.quest_overlay = ParseQuestOverlay(value);
    } else if (key == "target_overlay") {
        o.target_overlay = ParseTargetOverlay(value);
    } else if (key == "quick_items") {
        o.quick_items = IsOn(value);
    } else if (key == "bow_aim") {
        o.bow_aim = !IsOff(value);
    } else if (key == "monster_focus") {
        (void)value;  // (0.4.37: part of the port, on always)
    } else if (key == "quest_overlay_test") {
        // a slot the map can start in: 0, 1, 3 or 4
        const long slot = std::strtol(value.c_str(), nullptr, 10);
        o.quest_overlay_test = slot >= 0 && slot <= 4 && slot != 2 ? static_cast<int>(slot) : -1;
    } else if (key == "net_sync") {
        o.net_sync = ParseNetSyncMode(value);
    } else if (key == "net_sync_slack") {
        o.net_sync_slack = std::max(0.0f, std::strtof(value.c_str(), nullptr));
    } else if (key == "hud_edges") {
        o.hud_edges = IsOn(value);
    } else if (key == "trace_layout") {
        o.trace_layout = static_cast<u32>(std::max(0L, std::strtol(value.c_str(), nullptr, 10)));
    } else if (key == "trace_frames") {
        o.trace_every = static_cast<u32>(std::max(0L, std::strtol(value.c_str(), nullptr, 10)));
    } else if (key == "motion_blur_strength") {
        char* end = nullptr;
        const long n = std::strtol(value.c_str(), &end, 10);
        o.motion_blur_strength = end == value.c_str() ? 50 : static_cast<int>(std::clamp(n, 0L, 100L));
    } else if (key == "trace_filters") {
        o.trace_filters = IsOn(value);
    } else if (Gather::SetOption(key, value)) {
        // gather_all, gather_trace (gather.cpp keeps them)
    } else if (key == "qol_hold_gather") {
        o.qol_hold_gather = IsOn(value);
    } else if (key == "world_sharpness") {
        // (171, Zax: «el filo de World se quita para siempre») an old file's line: read past, nothing kept
    } else if (key == "horn_songs") {
        o.horn_songs = IsOn(value);
    } else if (key == "first_person") {
        o.first_person = IsOn(value);
    } else if (key == "fp_fov" || key == "fp_shake" || key == "fp_return" || key == "fp_eye") {
        char* end = nullptr;
        const long v = std::strtol(value.c_str(), &end, 10);
        if (end != value.c_str()) {
            if (key == "fp_fov") o.fp_fov = static_cast<int>(std::clamp(v, 0L, 2L));
            else if (key == "fp_shake") o.fp_shake = static_cast<int>(std::clamp(v, 0L, 100L));
            else if (key == "fp_return") o.fp_return = static_cast<int>(std::clamp(v, 0L, 2L));
            else o.fp_eye = static_cast<int>(std::clamp(v, 0L, 100L));
        }
    } else if (key == "town_camera") {
        o.town_camera = IsOn(value);
    } else if (key == "fp_free") {
        o.fp_free = IsOn(value);
    } else if (key == "fp_lock_third") {
        o.fp_lock_third = IsOn(value);
    } else if (key == "qol_flex_cancel") {
        o.qol_flex_cancel = IsOn(value);
    } else if (key == "qol_drink_walk") {
        // (0.0.5c, Zax: «que los interruptores… respondan activo y desactivo, desde correr bebiendo») the menu's «Beber en
        // marcha» is obeyed: since 0.4.37 its value was taken and dropped, so the hunter walked as he drank with it off.
        // On unless the player turns it off
        o.qol_drink_walk = value.empty() || IsOn(value);
    } else if (key == "qol_drink_legs") {
        o.qol_drink_legs = value.empty() || IsOn(value);
    } else if (key == "qol_sharpen_cancel") {
        o.qol_sharpen_cancel = IsOn(value);
    } else if (key == "qol_rewards_no_limit") {
        o.qol_rewards_no_limit = IsOn(value);
    } else if (key == "rewards_send_all") {
        o.rewards_send_all = IsOn(value);
    } else if (key == "supply_box_wait") {
        o.supply_box_wait = IsOn(value);
    } else if (key == "dlc_flags") {
        o.dlc_flags = !IsOff(value);
    } else if (key == "single_screen") {
        o.single_screen = IsOn(value);
    } else if (key == "effects") {
        o.effects = !IsOff(value);
    } else if (HuntAids::SetOption(key, value)) {
        // monsters_on_map, damage_numbers (hunt_aids.cpp keeps them)
    } else if (WeaponTree::SetOption(key, value)) {
        // weapon_tree, weapon_tree_trace (weapon_tree.cpp keeps them; 1.0.2)
    } else if (key == "trace_state") {
        o.trace_state = IsOn(value) || value == "actions";
        o.trace_state_actions = value == "actions";
    } else if (key == "trace_weapon") {
        o.trace_weapon = IsOn(value);
    } else if (key == "hud_probe") {
        o.hud_probe = static_cast<u32>(std::strtoul(value.c_str(), nullptr, 16));
    } else if (key == "zax_vitals_bars") {
        o.zax_vitals_bars = IsOn(value);
    } else if (key == "zax_sharp_style") {
        o.zax_sharp_style = std::clamp(std::atoi(value.c_str()), 0, 2);
    } else if (key == "zax_vitals_fx") {
        o.zax_vitals_fx = std::clamp(std::atoi(value.c_str()), 0, 7);
    } else if (key == "zax_bar_type") {
        // (0.2.0-beta) the bars' look under its own key: the old zax_vitals_style (Trenza for most) is left behind, so
        // «Estilo Rise» (3) is what everyone gets until they choose
        o.zax_vitals_style = std::clamp(std::atoi(value.c_str()), 0, 3);
    } else if (key == "zax_vitals_style") {
    } else if (key == "hud_hidden") {
        char* end = nullptr;
        const unsigned long mask = std::strtoul(value.c_str(), &end, 10);
        o.hud_hidden = end != value.c_str() ? static_cast<u32>(mask & ((1u << HUD_PART_COUNT) - 1)) : 0;
    } else if (const int part = key == "item_bar" ? 6 /* (the part of the items) */ : HudPartIndex(key); part >= 0) {
        float dx = 0, dy = 0;
        std::istringstream coords(value);
        if (!(coords >> dx >> dy) || !std::isfinite(dx) || !std::isfinite(dy)) return;
        int percent = 100;
        if (coords >> percent) o.hud_scale[part] = std::clamp(percent, 50, 200) * .01f;
        else o.hud_scale[part] = 1.0f;
        // (0.2.0-beta 132, Zax: «amplía el rango de movimiento») across the whole of a wider picture (up to 1024 pixels,
        // the most a top screen has here), not 400: a part at one edge reaches the other
        o.hud_dx[part] = std::clamp(dx, -1024.0f, 1024.0f);
        o.hud_dy[part] = std::clamp(dy, -240.0f, 240.0f);
    } else {
        for (const auto& [name, bit] : FILTER_OPTIONS) {
            if (key == name) {
                // on (the game's own, as on a 3DS) unless turned off
                o.filters_off = IsOff(value) ? o.filters_off | bit : o.filters_off & ~bit;
            }
        }
    }
}

std::string Trim(const std::string& s) {
    const auto b = s.find_first_not_of(" \t\r\n");
    const auto e = s.find_last_not_of(" \t\r\n");
    return b == std::string::npos ? "" : s.substr(b, e - b + 1);
}

Options LoadOptions(std::vector<std::string>& log) {
    Options o;
    Gather::Reset();  // (gather.cpp's options are read with these: off unless set)
    Gather::SetLog([](const std::string& line) { LogInfo("{}", line); });
    const std::string path = P().UserDir() + "mh4u.ini";
    // through the platform, not std::ifstream: on Android the user folder is not the host's
    // root, and only the host's file layer translates the guest path to the file under it.
    std::vector<std::string> lines;
    if (P().ReadTextLines(path, lines)) {
        for (auto& line : lines) {
            line = Trim(line.substr(0, line.find('#')));
            const auto eq = line.find('=');
            if (eq != std::string::npos) {
                Set(o, Trim(line.substr(0, eq)), Trim(line.substr(eq + 1)));
            }
        }
        log.push_back("options from " + path);
    }
    const std::pair<const char*, const char*> env[] = {
        {"MH4U_FPS", "fps"},
        {"MH4U_REFRESH_RATE", "refresh_rate"},
        {"MH4U_JOB_POLL_US", "job_poll_us"},
        {"MH4U_JOB_POLL_ALL", "job_poll_all"},
        {"MH4U_PACE", "pace"},
        {"MH4U_LIMITER_SLEEP", "limiter_sleep"},
        {"MH4U_EVEN_PACE", "even_pace"},
        {"MH4U_WIDESCREEN", "widescreen"},
        {"MH4U_WIDE_RENDER", "wide_render"},
        {"MH4U_TRACE_FRAMES", "trace_frames"},
        {"MH4U_TRACE_PANELS", "trace_panels"},
        {"MH4U_TRACE_DEV", "trace_dev"},
        {"MH4U_KICK", "kick"},
        {"MH4U_TARGET", "target"},
        {"MH4U_SKIP", "skip"},
        {"MH4U_SKIP_END", "skip_end"},
        {"MH4U_SKIP_END_HOLD", "skip_end_hold"},
        {"MH4U_SKIP_HINT", "skip_hint"},
        {"MH4U_TOUCH_OVERLAY", "touch_overlay"},
        {"MH4U_QUEST_OVERLAY", "quest_overlay"},
        {"MH4U_TARGET_OVERLAY", "target_overlay"},
        {"MH4U_QUEST_OVERLAY_TEST", "quest_overlay_test"},
        {"MH4U_QUICK_ITEMS", "quick_items"},
        {"MH4U_BOW_AIM", "bow_aim"},
        {"MH4U_HUD_EDGES", "hud_edges"},
        {"MH4U_DITHER", "dither"},
        {"MH4U_STEREO_3D", "stereo_3d"},
        {"MH4U_ANTIALIASING", "antialiasing"},
        {"MH4U_FOV", "fov"},
        {"MH4U_RENDER_FLAGS_SET", "render_flags_set"},
        {"MH4U_RENDER_FLAGS_CLEAR", "render_flags_clear"},
        {"MH4U_TRACE_LAYOUT", "trace_layout"},
        {"MH4U_NET_SYNC", "net_sync"},
        {"MH4U_NET_SYNC_SLACK", "net_sync_slack"},
        {"MH4U_BLOOM", "bloom"},
        {"MH4U_MOTION_BLUR", "motion_blur"},
        {"MH4U_DEPTH_OF_FIELD", "depth_of_field"},
        {"MH4U_RADIAL_BLUR", "radial_blur"},
        {"MH4U_HAZE", "haze"},
        {"MH4U_TRACE_FILTERS", "trace_filters"},
        {"MH4U_TRACE_STATE", "trace_state"},
        {"MH4U_TRACE_WEAPON", "trace_weapon"},
        {"MH4U_QOL_HOLD_GATHER", "qol_hold_gather"},
        {"MH4U_GATHER_ALL", "gather_all"},
        {"MH4U_QOL_FLEX_CANCEL", "qol_flex_cancel"},
        {"MH4U_QOL_DRINK_WALK", "qol_drink_walk"},
        {"MH4U_QOL_DRINK_LEGS", "qol_drink_legs"},
        {"MH4U_QOL_SHARPEN_CANCEL", "qol_sharpen_cancel"},
        {"MH4U_QOL_REWARDS_NO_LIMIT", "qol_rewards_no_limit"},
        {"MH4U_REWARDS_SEND_ALL", "rewards_send_all"},
        {"MH4U_DLC_FLAGS", "dlc_flags"},
        {"MH4U_SINGLE_SCREEN", "single_screen"},
        {"MH4U_EFFECTS", "effects"},
        {"MH4U_MONSTERS_ON_MAP", "monsters_on_map"},
        {"MH4U_DAMAGE_NUMBERS", "damage_numbers"}};
    for (const auto& [var, key] : env) {
        if (const char* value = std::getenv(var)) {
            Set(o, key, value);
        }
    }
    if (Gather::On()) log.push_back("gather everything in one press: on");
    return o;
}

/// (0.2.0-beta 133) The phone's screen rate as the app's clock has it (pacing::g_display_period_ns), 0 while not known.
float DisplayRate();

/// The emulated screen refresh rate to use: refresh_rate when set; otherwise an fps above 60
/// (the game presents at most once per VBlank, so more frames need more VBlanks), else 0 (the
/// 3DS's 59.83 Hz). (0.2.0-beta 133) A limit past what the screen shows (240 on a 120 Hz screen) is the screen's own
/// rate: its VBlank is then held on the screen's vsync (gsp FollowDisplay) and the even pace steps on the screen's own
/// steps; the frames past it were never seen and only cost clock and heat, and a 240 Hz VBlank beat against a 120 Hz
/// screen. «Sin límite» (1000) stays as it is.
/// (0.2.0-beta 171, Zax: «solo se limita a 120 fps, quita ese limitante, que llegue hasta donde quiera llegar») That
/// holds only with the even pace on («Ritmo de FPS»: an even step is a whole number of the screen's vsyncs, so its
/// fastest is the screen's own rate). Without it the limit is the limit: 240 on a 120 Hz screen is a 240 Hz VBlank, held
/// on the screen's vsync two to one (gsp FollowDisplay), and the game makes every frame the phone has time for.
float RefreshRate() {
    if (options.refresh_rate > 0) {
        return options.refresh_rate;
    }
    if (options.fps_cap <= 60.0f) return 0.0f;
    // (0.0.4, Zax: «nuestro rendimiento bajó bastante… recupera el rendimiento que teníamos en la beta 142») back to the
    // 142's rule, with or without the even pace: a numbered limit past the screen's rate is the screen's own rate. The
    // frames past it were never on screen; making them (240 on a 120 Hz screen) only heated the phone until it held its
    // fast cores at about half their clock (1.32 of 2.40 GHz in Zax's log of 0.0.2), and the hunt ran slower than at 120.
    // «Sin límite» (1000) stays as it is, as it did in the 142. Only with «Liberar FPS» off (fps_free) or the even pace on:
    // on (the default, Zax: «el rendimiento de la última beta era la idea»), the limit is kept as the beta 172 kept it.
#ifdef __ANDROID__
    if (options.fps_cap < 1000.0f && (options.steady || !options.free_fps)) {
        const float display = DisplayRate();
        if (display >= 30.0f && options.fps_cap > display * 1.02f) return display;
    }
#endif
    // (Motor Zax PC, Zax: «en FPS superemos la meta de 165») on the PC the limit is the limit, past the monitor too: a 200
    // on a 165 Hz monitor is a 200 Hz VBlank (the screen shows the newest picture)
    return options.fps_cap;
}
std::atomic<float> applied_refresh{0.0f};  // (133) what the GSP was last given (0: the 3DS's)
/// The emulated refresh rate given to the GSP when it differs from the last one given (`always`: even when not).
void ApplyRefreshRate(bool always) {
    const float want = RefreshRate();
    if (!always && std::fabs(want - applied_refresh.load(std::memory_order_relaxed)) <= 0.5f) return;
    applied_refresh.store(want, std::memory_order_relaxed);
    P().SetRefreshRate(want);  // (0: the 3DS's)
}

GameAddr SVC_SLEEP_THREAD{0x0010d934};  // nn::svc::SleepThread(s64 ns), r0:r1 (the limiter's own sleep)
// The return address of the job workers' SleepThread(1 ms) between their looks for work (the loop of 0x00bfa7ec, which
// compares two threads' ids and sleeps when the caller is not the one that hands the work out)
GameAddr JOB_POLL_SLEEP_RET{0x00bfa898};

u64 HostNs();
/// job_poll_us (guest_sleep.h): that sleep no longer than the option says while the cap is above 60. (Motor Zax 0.4.63)
/// Paced (zax_job_poll.h): a worker that found nothing looks again after twice the shortest, one that worked at the
/// shortest: half the idle wakes, the frame's jobs picked up as fast. Never slower for the heat: no limit of its own.
std::int64_t JobPollSleep(std::uint32_t return_address, std::int64_t ns) {
    const std::int64_t most = static_cast<std::int64_t>(options.job_poll_us) * 1000;
    if (return_address != JOB_POLL_SLEEP_RET || most <= 0 || ns <= most || !(options.fps_cap > 60.0f || options.job_poll_all)) {
        return ns;
    }
#if __has_include("mh4n/pacing_trace.h")
    thread_local zax_job_poll::Pace pace;  // (a guest thread runs on a host thread of its own: one pace a worker)
    bool idle = false;
    const std::int64_t gap = pace.Next(static_cast<std::int64_t>(HostNs()), ns, most, &idle);
    mh4n::pacing::g_job_looks.fetch_add(1, std::memory_order_relaxed);
    if (idle) mh4n::pacing::g_job_looks_idle.fetch_add(1, std::memory_order_relaxed);
    return gap;
#else
    return most;
#endif
}
constexpr float NATIVE_REFRESH = 59.831f;     // the 3DS's LCD

#if __has_include("mh4n/pacing_trace.h")
float DisplayRate() {
    const u64 p = mh4n::pacing::g_display_period_ns.load(std::memory_order_relaxed);
    return p != 0 ? static_cast<float>(1e9 / static_cast<double>(p)) : 0.0f;
}
/// The emulated VBlank: its next host time and period (the GSP publishes them); false while not known.
bool VBlankGrid(u64& next, u64& period) {
    next = mh4n::pacing::g_next_vblank_ns.load(std::memory_order_relaxed);
    period = mh4n::pacing::g_vblank_period_ns.load(std::memory_order_relaxed);
    return next != 0 && period != 0;
}
/// The GPU's time so far (the renderer's timestamps), 0 while not known.
u64 GpuTotalNs() {
    return mh4n::pacing::g_gpu_total_ns.load(std::memory_order_relaxed);
}
/// (0.2.0-beta 135) The renderer's waits for the GPU so far (pacing_trace.h g_gpu_wait_ns): the GPU is the limit only then.
u64 GpuWaitNs() {
    return mh4n::pacing::g_gpu_wait_ns.load(std::memory_order_relaxed);
}
/// The VBlanks a frame takes now, for the app's buffer times (0: the frames are not on the VBlank's grid).
void PublishFrameVBlanks(int n) {
    mh4n::pacing::g_frame_vblanks.store(n, std::memory_order_relaxed);
}
/// (Motor Zax 97) The steady pacing's step and what the last step down was for, for the app's dynamic resolution.
void PublishSteady(int step, bool processor) {
    mh4n::pacing::g_steady_step.store(step, std::memory_order_relaxed);
    mh4n::pacing::g_steady_processor.store(processor ? 1 : 0, std::memory_order_relaxed);
}
#else
void PublishSteady(int, bool) {}
float DisplayRate() {
    return 0.0f;
}
bool VBlankGrid(u64&, u64&) {
    return false;
}
u64 GpuTotalNs() {
    return 0;
}
u64 GpuWaitNs() {
    return 0;
}
void PublishFrameVBlanks(int) {}
#endif

u64 HostNs() {
    return static_cast<u64>(std::chrono::duration_cast<std::chrono::nanoseconds>(
                                std::chrono::steady_clock::now().time_since_epoch())
                                .count());
}

/// Calls a game function with r0:r1, its registers left as they were (UpdateFrameTiming's own address as the return).
GameAddr CALL_GAME_RETURN{0x006442f8};  // the return address the game's functions are called with (updateFrameTiming)

void CallGame64(RCtx* ctx, u32 function, u64 arg) {
    u32 regs[16];
    std::copy(std::begin(ctx->r), std::end(ctx->r), regs);
    const u32 flags[4] = {ctx->fn, ctx->fz, ctx->fc, ctx->fv};
    const u32 expect_next = ctx->expect_next;
    ctx->expect_next = 0;
    ctx->r[0] = static_cast<u32>(arg);
    ctx->r[1] = static_cast<u32>(arg >> 32);
    ctx->r[14] = CALL_GAME_RETURN;
    rc_call(ctx, function);
    std::copy(std::begin(regs), std::end(regs), ctx->r);
    ctx->fn = flags[0];
    ctx->fz = flags[1];
    ctx->fc = flags[2];
    ctx->fv = flags[3];
    ctx->expect_next = expect_next;
}

u64 pace_start_ns = 0;     // when the last frame started, on the VBlank's grid when it waited for one (pace = vblank)

/// steady: the VBlanks a frame now takes (1: the cap's own rate). A frame's cost is the longer of its own time (start to
/// the limiter, without the wait for the VBlank) and the GPU's time a frame (pacing::g_gpu_total_ns, over the last 8: its
/// timestamps come a frame or two late, a few at once): a GPU-bound phone's game thread only waits. A step down when more
/// than 1 frame in 10 of the last 60 cost more than the current interval; a step up when 95 % of the last 120 would have
/// fit the faster one with 15 % to spare. The GPU's clock drops with its load, so at the slower rate its time a frame
/// grows and may never show the room it has at full clock: after 20 s at a slower step the faster one is tried anyway
/// (back at once if it does not hold, and the next try waits twice as long, up to about 3 minutes).
struct Steady {
    int step = 1;
    u64 work[120] = {};
    u64 own[60] = {};      // (Motor Zax 97) the game's own time of the last 60 frames, without the GPU's
    int own_next = 0;
    bool processor = false;  // the last step down: the game's own time did not fit, whatever the GPU's
    int count = 0, next = 0;
    int since_change = 0;
    u64 gpu_at[9] = {};  // g_gpu_total_ns at the last 9 notes
    u64 wait_at[9] = {};  // (0.2.0-beta 135) g_gpu_wait_ns at the same notes
    int gpu_count = 0;
    int probe_after = 0;   // frames at a slower step before the faster one is tried (0: not set yet)
    bool probing = false;  // the step was lowered by a try, not by the costs
    void Reset() { step = 1, count = next = since_change = gpu_count = probe_after = 0, probing = false, processor = false; }
    void Note(u64 ns, u64 gpu_total, u64 wait_total) {
        own[own_next] = ns;
        own_next = (own_next + 1) % 60;
        for (int i = 8; i > 0; --i) gpu_at[i] = gpu_at[i - 1], wait_at[i] = wait_at[i - 1];
        gpu_at[0] = gpu_total;
        wait_at[0] = wait_total;
        gpu_count = std::min(gpu_count + 1, 9);
        // (0.2.0-beta 135, Zax: «con cálculos, sin adivinar») the GPU's span over the last 8 counts only while the renderer
        // waited for the GPU in them (5 % of that span at least): otherwise the span holds the GPU's idle time between the
        // renderer's submissions too (the POCO X5 Pro at x2: 8.3 ms of 15.8), and the pacing stepped down a game whose GPU
        // had time over
        if (gpu_count == 9 && gpu_at[8] != 0 && gpu_total >= gpu_at[8] && wait_total >= wait_at[8] &&
            (wait_total - wait_at[8]) * 20 >= gpu_total - gpu_at[8]) {
            ns = std::max(ns, (gpu_total - gpu_at[8]) / 8);
        }
        work[next] = ns;
        next = (next + 1) % 120;
        count = std::min(count + 1, 120);
        ++since_change;
    }
    int Update(u64 period, int base, int max_step) {
        if (since_change < 60) return step;
        const auto nth = [&](int last, double share) {
            u64 v[120];
            const int n = std::min(last, count);
            for (int i = 0; i < n; ++i) v[i] = work[(next - 1 - i + 120) % 120];
            std::sort(v, v + n);
            return v[std::min(n - 1, static_cast<int>(n * share))];
        };
        const u64 interval = static_cast<u64>(base * step) * period;
        const int per_second = static_cast<int>(1e9 / static_cast<double>(interval));
        if (step < max_step && nth(60, 0.90) > interval + period / 8) {
            // (a failed try doubles the wait for the next one; slower for the costs: the first wait)
            probe_after = probing ? std::min(probe_after * 2, 9 * 20 * per_second / 2) : 0;
            probing = false;
            {
                u64 v[60];
                const int n = std::min(60, count);
                for (int i = 0; i < n; ++i) v[i] = own[(own_next - 1 - i + 60) % 60];
                std::sort(v, v + n);
                processor = v[std::min(n - 1, static_cast<int>(n * 0.90))] > interval + period / 8;
            }
            ++step, since_change = 0;
        } else if (step > 1 && since_change >= 120 &&
                   nth(120, 0.95) * 100 < static_cast<u64>(base * (step - 1)) * period * 85) {
            --step, since_change = 0, probe_after = 0, probing = false;
        } else if (step > 1) {
            if (probe_after == 0) probe_after = 20 * per_second;
            if (since_change >= probe_after) {
                --step, since_change = 0, probing = true;
            }
        } else if (since_change >= 600) {
            probing = false;  // (held the faster rate a while: a try that worked)
        }
        return step;
    }
};
Steady steady;
u64 limiter_done_ns = 0;   // when the limiter last let a frame go (limiter_sleep)
u64 sleep_late_ns = 300000;  // how late the sleeps wake up, a slow average (the margin left to the limiter's spin)

/// sMain::updateFrameTiming(this): the frame limiter. Delta time is counted in 1/60 s
/// whatever the cap, and gameplay scales with it, so the cap is what limits the frame rate.
///
/// Pacing (pace = vblank, the app's default): a frame that is early starts on the next VBlank when that comes by a
/// quarter of a period after the start the cap asks for (one a VBlank, or one every n when the cap is 1/n of the
/// refresh rate), else at that start. The game hands its picture over
/// during the next frame and the GSP latches it at a VBlank, so frames that start on the VBlank reach the screen one each
/// VBlank; frames timed by the limiter's own clock drift against the VBlank, and where they cross it a VBlank gets two
/// pictures (one never shown) and the next none (the last one shown twice). A frame that is on time or late starts the
/// next at once: no wait at all, so a scene that cannot hold the rate loses nothing (waiting for the next VBlank there
/// put a Moto g06 at 3x on whole steps of vsyncs: 48.7 -> 65.8 ms a frame). The VBlank's times come from the GSP
/// (pacing::g_next_vblank_ns), not from the game's VBlank counter, which moves only once the game's interrupt thread has
/// run. The limiter then only measures the frame (its cap is set half again above the rate: it never waits itself).
/// Otherwise (pace = limiter, or a cap the VBlank does not divide) the limiter waits, and with limiter_sleep most of
/// its wait is a sleep to within a fraction of a millisecond instead of its spin on the clock.
void UpdateFrameTiming(RCtx* ctx, RFunc original) {
    PACE_MARK(kLimiterIn, 0);
    const u32 cap_addr = ctx->r[0] + SMAIN_CAP;
    const float cap = options.fps_cap > 0 ? options.fps_cap : ReadF32(ctx, cap_addr);
    u64 vb_next = 0, vb_period = 0;
    const bool grid = options.pace_vblank && VBlankGrid(vb_next, vb_period);
    const float refresh = grid ? static_cast<float>(1e9 / static_cast<double>(vb_period))
                               : RefreshRate() > 0 ? RefreshRate() : NATIVE_REFRESH;
    const int every = cap > 0 ? std::max(1, static_cast<int>(std::lround(refresh / cap))) : 1;
    // (133) a cap at or past the VBlank's rate (240 on a VBlank held at a 120 Hz screen's): a frame every VBlank
    const bool on_vblank = grid && cap > 0 && (cap >= refresh * 0.98f || std::fabs(refresh / every - cap) <= 0.02f * cap);
    // (133) the screen's rate can change while the game runs (the system's 60 and 120 Hz): the VBlank follows it
    if ((frames & 63) == 0 && frames > 0) ApplyRefreshRate(false);
    if (on_vblank) {
        WriteF32(ctx, cap_addr, cap * 1.5f);
        const s64 now = static_cast<s64>(HostNs()), p = static_cast<s64>(vb_period);
        s64 start = now;
        int frame_every = every;
        // (Project Zax, 0.4.48) not at the phone's "Sin limite" (1000): there is no even step of a 1000 Hz VBlank to hold
        if (options.steady && pace_start_ns != 0 && options.fps_cap < 1000.0f) {
            steady.Note(static_cast<u64>(now - static_cast<s64>(pace_start_ns)), GpuTotalNs(), GpuWaitNs());
            frame_every = every * steady.Update(vb_period, every, std::max(1, static_cast<int>(refresh / 20.0f) / every));
        } else {
            steady.Reset();
        }
        PublishFrameVBlanks(frame_every);
        PublishSteady(steady.step, steady.step > 1 && steady.processor);
        if (pace_start_ns != 0) {
            // the start the cap asks for; on time or late: now. Early: on the next VBlank if it comes by a quarter of a
            // period after that start (the frames fall back onto the VBlank's grid whenever they have the slack), else
            // at that start (the cap's own cadence, off the grid for now)
            const s64 wanted = static_cast<s64>(pace_start_ns) + frame_every * p;
            if (now + 100000 < wanted) {
                // (the first VBlank after now and not more than a quarter of a period before that start: with a cap of
                // 1/n of the rate, one n VBlanks on)
                const s64 d = std::max(now + 100000, wanted - p / 4) - static_cast<s64>(vb_next);
                const s64 k = d >= 0 ? (d + p - 1) / p : -((-d) / p);
                const s64 vblank = static_cast<s64>(vb_next) + k * p;
                start = vblank <= wanted + p / 4 ? vblank : wanted;
                CallGame64(ctx, SVC_SLEEP_THREAD, static_cast<u64>(start - now + (start == vblank ? 150000 : 0)));
                PACE_MARK(kSleep, static_cast<u32>((start - now) / 1000));
            }
        }
        pace_start_ns = static_cast<u64>(start);
    } else {
        PublishFrameVBlanks(0);
        PublishSteady(1, false);
        if (options.fps_cap > 0) {
            WriteF32(ctx, cap_addr, options.fps_cap);
        }
        if (options.limiter_sleep && cap > 0 && limiter_done_ns != 0) {
            const u64 period = static_cast<u64>(1e9 / cap);
            const u64 margin = std::clamp<u64>(sleep_late_ns + 100000, 200000, 2000000);
            const u64 start = HostNs(), target = limiter_done_ns + period;
            if (start + margin + 500000 < target) {
                const u64 want = target - margin - start;
                CallGame64(ctx, SVC_SLEEP_THREAD, want);
                const u64 slept = HostNs() - start;
                const u64 late = slept > want ? slept - want : 0;
                sleep_late_ns = (sleep_late_ns * 15 + std::min<u64>(late, 3000000)) / 16;
                PACE_MARK(kSleep, static_cast<u32>(want / 1000));
            }
        }
    }
    original(ctx);
    limiter_done_ns = HostNs();
    PACE_MARK(kLimiterOut, 0);
}

/// sMhMain::frame(this): one iteration of the main loop.
void WideTransfer(RCtx* ctx);
void UpdateQuestOverlay(RCtx* ctx);
void PushExtracts();
void UpdateGameState(RCtx* ctx);
void QuestMapReport(RCtx* ctx);
bool CreatingCharacter(RCtx* ctx);
void ItemBarStep(RCtx* ctx);
namespace ZaxVitals {  // (0.4.59: the hunter's own bars, zax_vitals.h)
bool Replaces(u32 hash);
bool ReplacesSharpness(u32 hash);
void Frame(RCtx* ctx);
}  // namespace ZaxVitals
namespace ZaxVivos {  // (0.2.0-beta: the hunter's weapon state for the app's «Botones vivos», zax_vivos.h)
void Frame(RCtx* ctx);
}  // namespace ZaxVivos
namespace ZaxCadena {  // (0.2.0-beta 122: the great sword's new chain, zax_cadena.h)
void Frame(RCtx* ctx);
}  // namespace ZaxCadena
void TraceFilters();
void FiltersCensus();
void EffectsApply(RCtx* ctx);
bool GameFunctionsKnown();  // (EffectsApply's check: the game's vtables hold the functions the port's addresses name)
bool QolRewardsHold(RCtx* ctx, u32* screen, u32* left, u32* part);  // (jM5557's comforts, below)
void QolRewardsKeep(RCtx* ctx, u32 screen, u32 left, u32 part);
void QolRewardsSendAll(RCtx* ctx);  // (Send to Item Box sends every reward, below)
void DlcFlagsStep(RCtx* ctx);       // (the installed DLC in every save, below)
void SupplyBoxStep(RCtx* ctx);      // (the supply box without the wait between items, below; 1.0.2)
void ZaxModStep(RCtx* ctx);     // (0.4.40: the mod's options, zax_mod.h below)
void ModPortFrameEnd(RCtx* ctx);
u32 WideRows();                     // (wide_render's width of the top screen, or 0: below)

std::atomic<int> test_stall_ms{0};  // (tests: test_stall, the runner's --set; 1.0.2)

void FirstPersonLog();
constexpr bool kFpMeasures = false;  // (0.0.7) the first person's measures (pruebas 405-413), kept for a test build
void FirstPersonRestore(RCtx* ctx);
void Frame(RCtx* ctx, RFunc original) {
    // (0.0.7, the public build: prueba 405's measure, FirstPersonLog, is left out)
    FirstPersonRestore(ctx);  // (prueba 407: the game's camera values back before its update)
    PACE_MARK(kFrameStart, static_cast<u32>(frames));
    PACE_GAME_FRAME(static_cast<u32>(frames));
    if (relayout_for_overlay) {
        // The renderer works the screen layout out when the window changes. Android does that
        // as the surface appears, before the game starts and Install() reads the touch
        // overlay and widescreen options, so they would not take effect until the next resize
        // (seen on the device). Work the layout out again on the first frame, renderer up.
        relayout_for_overlay = false;
        P().RefreshScreenLayoutFor(relayout_portrait);
    }
    if (frames == 0 && RefreshRate() > 0) {
        // the game presents at most once per VBlank: more VBlanks allow more than 60 fps
        ApplyRefreshRate(true);
    }
#ifdef __ANDROID__
    constexpr bool active_stereo=false;
    const u32 render_set=options.render_set & ~RENDER_STEREO;
#else
    const bool active_stereo=options.stereo_3d;
    const u32 render_set=options.render_set;
#endif
    const u32 clear = options.render_clear | (options.dither ? 0 : RENDER_DITHER) |
                      (active_stereo ? 0 : RENDER_STEREO) | (options.antialiasing ? 0 : RENDER_ANTIALIASING);
    if (active_stereo || options.render_set || clear) {
        // the game reads these bits every frame (the community's quality cheats write the same
        // word); without the dither bits it draws no dither pattern, which an upscaled picture
        // shows as a screen-door grid; without the stereo bit it draws the top screen once (one
        // eye) instead of twice, as the community's "3D off" cheat does
        if (const u32 r = rd32(ctx, SLTRENDER_INSTANCE)) {
            const u32 flags = rd32(ctx, r + SLTRENDER_RENDER_FLAGS);
            wr32(ctx, r + SLTRENDER_RENDER_FLAGS, (flags & ~clear) | render_set | (active_stereo ? RENDER_STEREO : 0));
        }
    }
    WideTransfer(ctx);
    EffectsApply(ctx);
    Gather::Before(ctx);  // (gather everything in one press: gather.cpp)
    if (const std::string line = Keyboard::Frame(ctx); !line.empty()) LogInfo("{}", line);  // (the phone's keyboard)
    // (single-screen mode calls two of the game's functions: never with the addresses of another version; in a wider
    // picture its menus are cut to the console's 400 pixels, MH4N_ONESCREEN_NO_CUT=1 shows them as 1.0 did, for A/B)
    static const bool onescreen_no_cut = std::getenv("MH4N_ONESCREEN_NO_CUT") != nullptr;
    OneScreen::SetPictureRows(WideRows() > TOP_ROWS ? WideRows() : TOP_ROWS);  // (130: the town's pieces at its edge)
    PushExtracts();  // (155: the target camera's and the Signal's panels for the top screen, below)
    OneScreen::SetWideRows(WideRows());  // (0.0.6 prueba 382)
    if (const std::string line = OneScreen::Frame(ctx, options.single_screen && GameFunctionsKnown(),
                                                  WideRows() > TOP_ROWS && !onescreen_no_cut,
                                                  options.single_screen && GameFunctionsKnown() && CreatingCharacter(ctx));
        !line.empty())
        LogInfo("{}", line);
    if (const std::string touches = OneScreen::TakeTouchLog(); !touches.empty()) LogInfo("{}", touches);  // (158)
    u32 rewards = 0, rewards_left = 0, rewards_part = 0;
    const bool rewards_held = QolRewardsHold(ctx, &rewards, &rewards_left, &rewards_part);
    DlcFlagsStep(ctx);
    SupplyBoxStep(ctx);
    if (test_stall_ms > 0) {  // (the runner's --set, for tests: this frame stalls that long, once)
        const int ms = test_stall_ms.exchange(0);
        LogInfo("test stall: {} ms", ms);
        std::this_thread::sleep_for(std::chrono::milliseconds(ms));
    }
    P().NetSyncFrame();  // (net_sync: may wait for a port console in the room that stalled; 1.0.2)
    original(ctx);
    if (rewards_held) {
        QolRewardsKeep(ctx, rewards, rewards_left, rewards_part);
    }
    QolRewardsSendAll(ctx);
    Gather::After(ctx);
    ++frames;
    UpdateQuestOverlay(ctx);
    UpdateGameState(ctx);
    QuestMapReport(ctx);
    ItemBarStep(ctx);
    HuntAids::Frame(ctx);  // (monsters on the map, damage numbers: hunt_aids.cpp)
    ZaxVitals::Frame(ctx);  // (0.4.59: the hunter's health and stamina for the app's own bars)
    ZaxVivos::Frame(ctx);   // (0.2.0-beta: his weapon's state for the app's «Botones vivos»)
    ZaxCadena::Frame(ctx);  // (0.2.0-beta 122: the great sword's new chain: its halo and the absolute's pause)
#ifndef __ANDROID__
    Presence::Frame(ctx);  // (where the player is, for the PC app's Discord Rich Presence: presence.cpp)
#endif
    WeaponTree::Frame(ctx);  // (the Smithy's weapon tree: weapon_tree.cpp; 1.0.2)
    ZaxModStep(ctx);   // (0.4.40: the mod's options as its own menu changes them)
    ModPortFrameEnd(ctx);   // (0.4.44: the mod in the port: the pouch and the wheel the app asked for)
    if (options.trace_filters) {
        TraceFilters();
    }
    FiltersCensus();
    if (options.trace_every == 0 || frames % options.trace_every != 0) {
        return;
    }
    const u32 main = rd32(ctx, SMAIN_INSTANCE);
    const u32 render = rd32(ctx, SLTRENDER_INSTANCE);
    if (main == 0 || render == 0) {
        return;
    }
    LogInfo("frame {}: delta {:.3f} fps {:.2f} rate {:.1f} cap {:.1f} vblanks {}/{} "
            "submitted {} display skip {}/{} render flags {:08X}",
            frames, ReadF32(ctx, main + SMAIN_DELTA), ReadF32(ctx, main + SMAIN_FPS),
            ReadF32(ctx, main + SMAIN_RATE), ReadF32(ctx, main + SMAIN_CAP), rd32(ctx, VBLANK_TOP),
            rd32(ctx, VBLANK_BOTTOM), rd32(ctx, FRAMES_SUBMITTED),
            rd32(ctx, render + SLTRENDER_DISPLAY_SKIP),
            rd32(ctx, render + SLTRENDER_DISPLAY_SKIP + 4),
            rd32(ctx, render + SLTRENDER_RENDER_FLAGS));
}

/// Whether `camera` is shown on the bottom screen (only top-screen views get widened).
bool CameraOnDisplay(RCtx* ctx, u32 camera, u8 display) {
    const u32 scamera = rd32(ctx, SCAMERA_INSTANCE);
    if (scamera == 0) {
        return false;
    }
    for (u32 i = 0; i < 8; ++i) {
        const u32 vp = scamera + SCAMERA_VIEWPORTS + i * VIEWPORT_SIZE;
        if (rd32(ctx, vp + VIEWPORT_CAMERA) == camera && rd8(ctx, vp + VIEWPORT_DISPLAY) == display) {
            return true;
        }
    }
    return false;
}

bool OnBottomScreen(RCtx* ctx, u32 camera) { return CameraOnDisplay(ctx, camera, 1); }

u64 scene_camera_frame = 0;
ZaxSceneSkip cinematic_skip;
s64 SteadyNs();

/// The cameras' getProjMatrix(): returns the projection by value (result pointer in r0,
/// the camera in r1). Widescreen: divide m00 so the view gets wider by target/native
/// (Hor+); culling and stereo are derived from this matrix, so they follow. The frontend
/// shows the top screen stretched to the same aspect ratio (Azahar's aspect setting). An
/// aspect ratio narrower than the 3DS's (16:10, 4:3) narrows the view the same way, so that
/// the picture squeezed to that shape keeps its proportions.
u32 WideRows();

int FirstPersonOnProjection(RCtx* ctx, u32 camera);
void GetProjMatrix(RCtx* ctx, RFunc original) {
    const u32 out = ctx->r[0];
    const u32 camera = ctx->r[1];
    const bool fp_now = FirstPersonOnProjection(ctx, camera) == 1;  // (prueba 407; 422: 2 is the town's orbit)
    original(ctx);
    // with wide_render the game's own aspect is already W/240; what is left (a target wider
    // than the widest render target, or narrower than the 3DS's) is done here and the frontend
    // stretches or squeezes the picture to it
    const float rendered = WideRows() ? WideRows() / static_cast<float>(LCD_COLUMNS) : NATIVE_ASPECT;
    if (options.widescreen > 0.0f && std::fabs(options.widescreen - rendered) > 0.001f &&
        !OnBottomScreen(ctx, camera)) {
        WriteF32(ctx, out, ReadF32(ctx, out) * rendered / options.widescreen);
    }
    // fov: the vertical angle times the factor, as the MHGU port's camera_fovy (the horizontal one
    // follows through the aspect). A perspective matrix only (m33 0; m11 = cot(fovy / 2)), on the
    // top screen; m00 and m11 scaled alike, so the aspect and an off-centre frustum stay as they are
    if (options.fov != 1.0f && !OnBottomScreen(ctx, camera) && ReadF32(ctx, out + 60) == 0.0f) {
        const float m11 = ReadF32(ctx, out + 20);
        if (m11 > 0.0f) {
            const float fovy = 2.0f * std::atan(1.0f / m11);
            const float wanted = std::clamp(fovy * options.fov, 0.05f, 3.0f);
            const float k = std::tan(fovy * 0.5f) / std::tan(wanted * 0.5f);
            WriteF32(ctx, out, ReadF32(ctx, out) * k);
            WriteF32(ctx, out + 20, m11 * k);
        }
    }
    // (prueba 419) the first person's width: the view opened up, so the hands and the feet come into it
    if (fp_now && options.fp_fov > 0 && ReadF32(ctx, out + 60) == 0.0f) {
        const float m11 = ReadF32(ctx, out + 20);
        if (m11 > 0.0f) {
            const float fovy = 2.0f * std::atan(1.0f / m11);
            const float wanted = std::clamp(fovy * (options.fp_fov == 2 ? 1.45f : 1.22f), 0.05f, 2.6f);
            const float k = std::tan(fovy * 0.5f) / std::tan(wanted * 0.5f);
            WriteF32(ctx, out, ReadF32(ctx, out) * k);
            WriteF32(ctx, out + 20, m11 * k);
        }
    }
    // (0.4.32: asked with the damage numbers alone until now, so the lock-on's light was only placed with them on)
    if (HuntAids::ProjectionWanted() && !OnBottomScreen(ctx, camera)) {
        HuntAids::Projection(ctx, camera, out);  // (where the damage numbers and the lock-on's light go: hunt_aids.cpp)
    }
}

// ── True widescreen (wide_render, experimental): the top screen is rendered W pixels wide
// instead of 400 (docs/research/widescreen.md, "What has to grow"). The aspect ratio,
// projection, culling, GPU viewport and display transfer all follow from the sizes below.

/// W: the widescreen width rounded to whole 8-pixel tiles, or 0 when off. The scene target is
/// a texture with a power-of-two number of rows: 512 up to W = 512, then 1024 (twice the VRAM,
/// which the game has room for). PICA framebuffers have at most 1024 rows, so that is the limit;
/// a wider aspect ratio would get the rest from the projection (anamorphic).
constexpr u32 MAX_WIDE_ROWS = 1024;
u32 WideRows() {
    if (!options.wide_render || options.widescreen <= NATIVE_ASPECT) {
        return 0;
    }
    const u32 rows = static_cast<u32>(std::lround(LCD_COLUMNS * options.widescreen / 8.0f)) * 8;
    return std::min(rows, MAX_WIDE_ROWS);
}

/// nDraw::Scene::Scene(this, params): params {columns, rows, ...}; the main scene target.
void SceneCtor(RCtx* ctx, RFunc original) {
    const u32 rows = WideRows();
    const u32 params = ctx->r[1];
    if (rows && rd32(ctx, params) == LCD_COLUMNS && rd32(ctx, params + 4) == TOP_ROWS) {
        wr32(ctx, params + 4, rows);
        LogInfo("wide render: scene target {}x{}", rows, LCD_COLUMNS);
    }
    original(ctx);
}

/// nDraw::DisplayBuffer::init(this, columns, rows, format, ...): the top screen's buffers;
/// Azahar's LCD then has to show that many rows.
void DisplayBufferInit(RCtx* ctx, RFunc original) {
    const u32 rows = WideRows();
    if (rows && ctx->r[1] == LCD_COLUMNS && ctx->r[2] == TOP_ROWS) {
        ctx->r[2] = rows;
        P().SetTopScreenRows(rows);
    }
    original(ctx);
}

/// The rows each viewport with a region of its owner's was last given here, so that the region
/// is moved once and not again on every call.
struct OwnerRegion {
    u32 viewport, y0, y1;
};
std::vector<OwnerRegion> owner_regions;

/// sCamera::Viewport::updateRegion(this): top-screen viewports drawn into the scene target.
/// The regions updateRegion computes from the 400 rows (modes 0 and 2..9, every call) are
/// scaled to the wider target. A region its owner set (mode 1, >= 10), such as the weapon
/// preview at the smithy, stays as it is between calls; it frames a 3D view inside a HUD box,
/// and the HUD is centred in the wider picture, so it moves by half the extra rows, once (a
/// region over the whole 400 rows is widened instead).
void UpdateRegion(RCtx* ctx, RFunc original) {
    const u32 viewport = ctx->r[0];
    original(ctx);
    const u32 rows = WideRows();
    if (!rows || rd8(ctx, viewport + VIEWPORT_DISPLAY) != 0 ||
        rd32(ctx, viewport + VIEWPORT_SCENE_TEXTURE) != 0) {
        return;
    }
    const u32 render = rd32(ctx, SLTRENDER_INSTANCE);
    if (render == 0 || rd32(ctx, render + SLTRENDER_SCENE) == 0) {
        return;
    }
    const u8 mode = rd8(ctx, viewport + VIEWPORT_MODE);
    if (mode == 0 || (mode >= 2 && mode <= 9)) {
        for (const u32 field : {VIEWPORT_Y0, VIEWPORT_Y1}) {
            const u32 y = rd32(ctx, viewport + field);
            if (y <= TOP_ROWS) {
                wr32(ctx, viewport + field, y * rows / TOP_ROWS);
            }
        }
        return;
    }
    if (mode == 0xa) {
        return; // setupDraw puts its own rectangle in (a tunable makes it W rows)
    }
    const u32 y0 = rd32(ctx, viewport + VIEWPORT_Y0);
    const u32 y1 = rd32(ctx, viewport + VIEWPORT_Y1);
    auto it = std::find_if(owner_regions.begin(), owner_regions.end(),
                           [viewport](const OwnerRegion& r) { return r.viewport == viewport; });
    if (it != owner_regions.end() && it->y0 == y0 && it->y1 == y1) {
        return; // moved already
    }
    // (0.0.6 prueba 380, Zax: «corrige la espada»; prueba 379's measure: the Smithy's weapon view comes as rows 352-528 of
    // 536) its owner counts it from the far edge of the wider picture, so it lands half the extra rows (68) off the HUD box
    // that frames it, which is centred: brought back by those rows, once, the weapon is drawn inside its box again
    const u32 half = (rows - TOP_ROWS) / 2;
    if (y0 <= y1 && y1 > TOP_ROWS && y1 <= rows && y0 >= half && (y1 - y0) < TOP_ROWS) {
        const u32 new_y0 = y0 - half, new_y1 = y1 - half;
        wr32(ctx, viewport + VIEWPORT_Y0, new_y0);
        wr32(ctx, viewport + VIEWPORT_Y1, new_y1);
        if (it == owner_regions.end()) owner_regions.push_back({viewport, new_y0, new_y1});
        else it->y0 = new_y0, it->y1 = new_y1;
        return;
    }
    if (y0 > y1 || y1 > TOP_ROWS) {
        return; // not a region of the native 400 rows
    }
    const bool whole = y0 == 0 && y1 == TOP_ROWS;
    const u32 shift = (rows - TOP_ROWS) / 2;
    const u32 new_y0 = whole ? 0 : y0 + shift;
    const u32 new_y1 = whole ? rows : y1 + shift;
    wr32(ctx, viewport + VIEWPORT_Y0, new_y0);
    wr32(ctx, viewport + VIEWPORT_Y1, new_y1);
    if (it == owner_regions.end()) {
        owner_regions.push_back({viewport, new_y0, new_y1});
    } else {
        it->y0 = new_y0;
        it->y1 = new_y1;
    }
}

/// The display transfer copies the top screen from row `512 - 400` of the composited target
/// (the GPU draws from the bottom up, so the image ends at the last row). With W rows, the
/// image starts at `height - W`; the sLtRender constructor writes 112, so set it every frame.
/// The bottom screen is drawn into the same target afterwards, in the region (0, 80)-(240, 400)
/// (viewport 7), and copied from row `height - 400`: still 112 while the target has 512 rows,
/// but 624 once a W over 512 makes it 1024 rows tall.
void WideTransfer(RCtx* ctx) {
    const u32 rows = WideRows();
    const u32 render = rows ? rd32(ctx, SLTRENDER_INSTANCE) : 0;
    const u32 scene = render ? rd32(ctx, render + SLTRENDER_SCENE) : 0;
    const u32 target = scene ? rd32(ctx, scene + SCENE_TARGET) : 0;
    const u32 textures = target ? rd32(ctx, target + TARGET_TEXTURES) : 0;
    const u32 texture = textures ? rd32(ctx, textures) : 0;
    if (texture == 0) {
        return;
    }
    const u32 height = (rd32(ctx, texture + TEXTURE_SIZE) >> 16) & 0x7FFF;
    if (height >= rows && rd32(ctx, render + SLTRENDER_TOP_TRANSFER_Y) != height - rows) {
        wr32(ctx, render + SLTRENDER_TOP_TRANSFER_Y, height - rows);
        LogInfo("wide render: top screen transferred from row {} of {}", height - rows, height);
    }
    if (height >= TOP_ROWS && rd32(ctx, render + SLTRENDER_BOTTOM_TRANSFER_Y) != height - TOP_ROWS) {
        wr32(ctx, render + SLTRENDER_BOTTOM_TRANSFER_Y, height - TOP_ROWS);
        LogInfo("wide render: bottom screen transferred from row {} of {}", height - TOP_ROWS,
                height);
    }
}

// ── The HUD in wide render (docs/research/widescreen.md, "2D HUD"). The rLayout HUD keeps
// its 400-pixel layout space, centred in the wider picture. Each layout object's translation
// goes to the GPU as a shader constant written by 0x00ae65a4; the objects that make up the
// sides of the hunting HUD get theirs moved by half the extra width, out to the edges. They
// are told apart by the hash at the start of each object (its name's, it seems: the same
// objects have the same hashes in every run). Layout x grows to the left: pixel = 200 - x.
constexpr u32 CDRAW_OBJECT_CONSTANTS = 0x83c;  // cDraw: where 0x00ae65a4 put (x, y, z, 1), or 0
constexpr u32 CDRAW_SCREEN = 0x1bc;             // cDraw: bits 1-5, the screen being drawn (0 top)
constexpr u32 LAYOUT_TOUCH_SCREEN = 7;          //   (7 the touch screen's: viewport 7)
//
// The parts of the hunting HUD, which the player can move (the app's layout editor: hud_<key> in mh4u.ini) and which
// keep to their side of a wider picture (hud_edges). Each is a group of layout objects, by hash, and the box its art
// takes on the 400x240 screen where the game puts it: measured on the runner's screenshots (USA v1.3.0, the
// single-screen mod's target camera too) by drawing each object off the screen for a frame and taking the pixels that
// changed. The other top-screen objects of a hunt are the markers over the world (the A prompt, the arrows), the
// windows (a talk, the quest's start) and objects that drew nothing in the runs.
//   clock    the quest's clock: 2E7FA61D
//   bars     health (its fill, 8293D551) and stamina (the frame of both, D07F4AA2)
//   sharpness  the weapon's sharpness (BD56507D), a bow's gauge in its place (FF5A1702), and two objects drawn
//            beside them that showed nothing (B2DA1296, 138BE89E, a bow's)
//   party    the name plates: the hunter 8AC1CCC4, the Palico FDC6FC52, a second hunter and their Palico in local
//            play (64CFADE8, 13C89D7E), and four rows that were empty with two players (4639C2C3, 60497133,
//            174E41A5, 892AD406: a larger party's); the box is the first row's
//   map      the area's map at the top screen's right (not in the Arena): an object per area of each map, named
//            ui<map>a<area>_l_<layer> (the area itself was ui293a00_l_area_2, 65DD1792, on an expedition, with its
//            numbers ui293a00_l_suuji, DA514713; the names are in the code image, MapObjectHashes below); the box is
//            the area's on that expedition, a little larger. Its icons are layout ui250's (MapIconHashes: the hunters
//            and Palicoes, the monsters, the traps, the call circles), drawn on the top screen's map on an expedition
//            (A82B82DA ui250_l_icon_004 is this hunter's arrow); they go with the part, but say nothing of whether it
//            is drawn: a quest that shows no map on the top screen draws them there too. Before, the area moved alone:
//            moved in the layout editor, the map left the hunter's arrow, the monsters and the ivy (ui293a06_l_tsuta)
//            behind (4u-native #65, an expedition). 4273292C, once in this part, is ui222_point, the expedition's
//            points log at the left: it stays where the game puts it
//   target   the target camera on the top screen (the single-screen mod's, 42A3E03D)
//   items    the item bar: the item selection (1833E2C8), its name (3C598C15), the selected item's count (D329C787,
//            drawn while the item has one: found on the phone with trace_layout, the box from the screenshots) and,
//            with a bow or a bowgun, the coating or the ammo above it (18AFCC8C)
// A part's box is the union of the boxes of its objects drawn in the last frames (the first of each part when none is).
// The names behind the hashes are in the layouts (romfs <language>\lyt\quest\ui202, ui203, ui205, ui601: each object's
// record starts with its name's hash and a pointer to the name): ui202 is the left block (ui202_time the clock,
// ui202_tairyoku and ui202_stamina the bars, ui202_kireaji the sharpness, ui202_tati 'B2DA1296' the long sword's gauge,
// ui202_aucher00 and ui202_a_bin the bow's), ui203 the name plates, ui205 the item bar (ui205_archer_base 18AFCC8C the
// bow's coating). The other weapons' gauges of ui202, all drawn below or beside the sharpness (the layout puts their
// panes 34 to 107 pixels from the left, 21 to 39 down), and the bowgun's ammo above the item bar (ui205_bowgun_base, in
// the bow's place) were left where the game puts them in its 400 pixels while the rest went to the edges: a Charge
// Blade's phials 68 pixels right of the sharpness they belong under (Discord, an Oppo Reno 4 with "HUD at the screen's
// edges"). They go with their part now (after the measured ones, so HUD_MAP_AREA stays). Not moved: ui202_max
// (7D586A04: panes at 377 pixels in the layout, on the bars' rows; never seen drawn).
constexpr int HUD_CLOCK = 0, HUD_BARS = 1, HUD_SHARPNESS = 2, HUD_PARTY = 3, HUD_MAP = 4, HUD_TARGET = 5, HUD_ITEMS = 6;
// (0.2.0-beta, Zax: «esto del afilado es de los viales como también de los insectos, que se separe, que se pueda mover
// con el HUD») the weapons' own gauges (a charge blade's phials, an insect glaive's extracts, a switch axe's gauge, the
// long sword's, the horn's notes, the shells, a bowgun's ammo) are a part of their own, moved, sized and hidden apart
// from the sharpness. Its box is the layout's panes of those gauges (34 to 107 pixels from the left, 21 to 39 down).
constexpr int HUD_WEAPON = 7;
// (0.2.0-beta 132, Zax: «la barra de Rise: el elemento… que sea independiente junto a esos cuadros negros») the Frenzy
// virus' mark (ui202_virus: its dark plate with its stripes and the Frenzy's purple icon under it), a part of its own:
// moved, sized and hidden apart from the bars, and drawn as the game draws it (since 106 the app had it only while
// the hunter had the Frenzy, because it sat over the bars' left end; out of their box now, it stays). Its box: where
// the game draws it, under the bars' left end (measured on Zax's captures of 30-11, 4edccb70 and 1ea52b38).
constexpr int HUD_FRENZY = 8;
// (0.2.0-beta 155, Zax: «de fijar es mejor que lo extraigas de la pantalla inferior y lo pongas en la principal… que se
// pueda mover con la interfaz principal, por donde se mueve la barra de vida, estamina… al igual que la señal») the
// game's own target camera panel (lyt\quest\ui601: one monster or two, and its mark) and its Signal panel (ui610's one
// slot panels showing their ui610_sign), taken from the touch screen to the top one (onescreen.cpp, SetExtract): two
// parts of their own. Their boxes: where the port puts them at first, at 75 % (the target camera's slot, 160 x 68; the
// Signal's square, 40 x 37, ten pixels above its slot's centre), at the picture's right.
constexpr int HUD_LOCK = 9, HUD_SIGNAL = 10;
// -1 the left side, 1 the right (hud_edges), 0 where the game puts it in its 400 pixels: the map and the target camera,
// as before they were parts (at the right edge they would be under the touch controls' right thumb)
constexpr int HUD_SIDE[HUD_PART_COUNT] = {-1, -1, -1, -1, 0, 0, 1, -1, -1, 1, 1};
// (0.0.7a, Zax: «con bordes negros para nada… que en cada dispositivo llene la imagen») on a screen narrower than the
// game's 400 pixels (a 4:3 tablet) the picture fills it and its sides are past the screen's: what the screen shows of
// it, across, in its pixels (the frame before's; the whole picture when it shows all but a few pixels), so the HUD's
// sides are the screen's and no part is kept where it can't be seen
float hud_visible[2] = {0, 0};
// (0.0.7a, Zax: «misma posición de mi teléfono a todos, sea cual sea») the HUD as on Zax's phone (a picture 536 pixels
// across: its sides 68 pixels out of the game's 400), made smaller about the middle on a screen that shows less of it
constexpr float kBaseRows = 536.0f, kBaseEdge = (kBaseRows - 400.0f) * 0.5f;
float hud_shrink = 1.0f;
struct HudObject {
    u32 hash;
    int part;
    float x0, y0, x1, y1;  // its art at the game's place, 400x240 pixels (0: not known, it adds nothing to the box)
};
constexpr HudObject HUD_OBJECTS[] = {
    {0x2E7FA61D, HUD_CLOCK, 2, 1, 43, 42},
    {0xD07F4AA2, HUD_BARS, 44, 1, 277, 14},
    {0x8293D551, HUD_BARS, 44, 4, 277, 8},
    {0xBD56507D, HUD_SHARPNESS, 46, 15, 91, 27},
    {0xFF5A1702, HUD_SHARPNESS, 50, 17, 87, 30},
    {0xB2DA1296, HUD_WEAPON, 0, 0, 0, 0},  // (ui202_tati, the long sword's gauge)
    {0x138BE89E, HUD_SHARPNESS, 0, 0, 0, 0},
    {0x8AC1CCC4, HUD_PARTY, 3, 46, 89, 57},
    {0xFDC6FC52, HUD_PARTY, 0, 0, 0, 0},
    {0x64CFADE8, HUD_PARTY, 0, 0, 0, 0},
    {0x13C89D7E, HUD_PARTY, 0, 0, 0, 0},
    {0x4639C2C3, HUD_PARTY, 0, 0, 0, 0},
    {0x60497133, HUD_PARTY, 0, 0, 0, 0},
    {0x174E41A5, HUD_PARTY, 0, 0, 0, 0},
    {0x892AD406, HUD_PARTY, 0, 0, 0, 0},
    {0, HUD_MAP, 300, 44, 366, 120},  // (the area objects: MapObjectHashes)
    {0x42A3E03D, HUD_TARGET, 361, 13, 388, 38},
    {0x1833E2C8, HUD_ITEMS, 296, 193, 347, 224},
    {0x3C598C15, HUD_ITEMS, 273, 223, 377, 238},
    {0x18AFCC8C, HUD_ITEMS, 269, 179, 389, 192},
    {0xD329C787, HUD_ITEMS, 331, 210, 351, 228},  // (the selected item's count, drawn while it has one)
    // (from the layouts, above: the other weapons' gauges at the sharpness, the Frenzy at the bars, a bowgun's ammo)
    {0x8D5C9685, HUD_FRENZY, 44, 15, 75, 43},  // ui202_virus (the Frenzy virus' mark, under the bars' left end: 132)
    {0x74EDBE16, HUD_SHARPNESS, 0, 0, 0, 0},  // ui202_kireaji_down (the sharpness going down)
    {0x836F2760, HUD_WEAPON, 34, 21, 107, 39},  // ui202_mushi (the insect glaive's extracts)
    {0x33733FB2, HUD_WEAPON, 34, 21, 107, 39},  // ui202_slash_axe (the switch axe's gauge)
    {0x7F2F0061, HUD_WEAPON, 34, 21, 107, 39},  // ui202_souken (the dual blades' demon gauge)
    {0xED4909B6, HUD_WEAPON, 34, 21, 107, 39},  // ui202_bowgun00 (a bowgun's loaded ammo)
    {0x9A4E3920, HUD_WEAPON, 34, 21, 107, 39},  // ui202_bowgun01
    {0x363B1363, HUD_WEAPON, 34, 21, 107, 39},  // ui202_hue (the hunting horn's notes)
    {0x60E2CD34, HUD_WEAPON, 34, 21, 107, 39},  // ui202_gunlance (its shells)
    {0xAF07386B, HUD_WEAPON, 34, 21, 107, 39},  // ui202_guard_axe (the charge blade's phials and shield)
    {0x506257B6, HUD_WEAPON, 34, 21, 107, 39},  // ui202_reload (a bowgun's reload)
    {0x4C5C38E3, HUD_WEAPON, 34, 21, 107, 39},  // ui202_tamakazu30
    {0xFBC91CF3, HUD_WEAPON, 34, 21, 107, 39},  // ui202_b_tama (a bowgun's ammo)
    {0x81F165C8, HUD_WEAPON, 34, 21, 107, 39},  // ui202_panel_bin
    {0xFFC7E011, HUD_WEAPON, 34, 21, 107, 39},  // ui202_panel_tama
    {0x68DBFF2A, HUD_ITEMS, 269, 179, 389, 192},  // ui205_bowgun_base (a bowgun's ammo above the item bar)
    // (155) out of the touch screen (onescreen.cpp's SetExtract places their slot's centre at the box's)
    {0x35A4D0AB, HUD_LOCK, 270, 48, 366, 92},  // ui601_panel01 (the target camera: two monsters; 158: their icons)
    {0xFEF62AB1, HUD_LOCK, 0, 0, 0, 0},         // ui601_target00 (its mark on the one chosen)
    {0x4476056C, HUD_SIGNAL, 258, 115, 378, 165},  // ui610_panel_1x1 (158: the Signal's whole panel, as the game's)
    {0x4CD68449, HUD_SIGNAL, 0, 0, 0, 0},          // ui610_panel_1x1_2
    {0x3BD1B4DF, HUD_SIGNAL, 0, 0, 0, 0},          // ui610_panel_1x1_3
    {0xA5B5217C, HUD_SIGNAL, 0, 0, 0, 0},          // ui610_panel_1x1_4
    {0xD2B211EA, HUD_SIGNAL, 0, 0, 0, 0},          // ui610_panel_1x1_5
    {0x4BBB4050, HUD_SIGNAL, 0, 0, 0, 0},          // ui610_panel_1x1_6
};
// A single stable pivot for every layout group belonging to a part; independent of which
// bars, item label, status icons or terrain layers happen to be visible this frame.
constexpr float HudPivot(int part, bool vertical) {
    for (const auto& object : HUD_OBJECTS)
        if (object.part == part && object.x1 > object.x0)
            return vertical ? object.y0 : object.x0;
    return 0.0f;
}
constexpr int HUD_OBJECT_COUNT = static_cast<int>(std::size(HUD_OBJECTS));
constexpr int HUD_MAP_AREA = 15;  // (HUD_OBJECTS' index of the area objects)
/// (155) A part's first object (for a group taken from the touch screen whose name another part also has: ui601_panel00).
constexpr int FirstObjectOf(int part) {
    for (int i = 0; i < HUD_OBJECT_COUNT; ++i)
        if (HUD_OBJECTS[i].part == part) return i;
    return -1;
}

/// The layout's name hash: the CRC-32 of the name without its final inversion (makeNameKey 0x005ed628).
u32 LayoutNameHash(std::string_view name) {
    u32 crc = 0xFFFFFFFF;
    for (const char c : name) {
        crc ^= static_cast<u8>(c);
        for (int b = 0; b < 8; ++b) {
            crc = crc & 1 ? (crc >> 1) ^ 0xEDB88320 : crc >> 1;
        }
    }
    return crc;
}

/// The hashes of every area map's objects (sorted): ui<270-302>a<00-12>_l_ and the layers the code image names (area,
/// area_1 .. area_6, icon, map1, map2, yaji, koware, suuji) and tsuta (the ivy), and the areas' objects named without
/// the _l_ (koware, rajyan); the names that don't exist cost nothing. (The maps' layouts, eng/data/*_map.arc of USA
/// v1.3.0: every root object of an area's layout, ui<map>a<area>, is one of these, up to ui302's.)
// (Motor Zax) The named objects of every area map, each with its map (ui<map>), sorted by hash: what MapObjectHashes
// and the PC's map note (NoteMapSeen) both read, made once.
const std::vector<std::pair<u32, int>>& NamedMapObjects() {
    static const std::vector<std::pair<u32, int>> named = [] {
        std::vector<std::pair<u32, int>> v;
        static constexpr const char* layers[] = {"area", "area_1", "area_2", "area_3", "area_4", "area_5", "area_6",
                                                 "icon", "map1", "map2", "yaji", "koware", "suuji", "tsuta"};
        static constexpr const char* bare[] = {"koware", "rajyan"};
        for (int map = 270; map <= 302; ++map) {
            for (int area = 0; area <= 12; ++area) {
                for (const char* layer : layers) {
                    v.emplace_back(LayoutNameHash(fmt::format("ui{}a{:02}_l_{}", map, area, layer)), map);
                }
                for (const char* layer : bare) {
                    v.emplace_back(LayoutNameHash(fmt::format("ui{}a{:02}_{}", map, area, layer)), map);
                }
            }
        }
        std::sort(v.begin(), v.end());
        return v;
    }();
    return named;
}

const std::vector<u32>& MapObjectHashes() {
    static const std::vector<u32> hashes = [] {
        std::vector<u32> v{
#include "zax_area_map_parts.inc"
        };
        for (const auto& [hash, map] : NamedMapObjects()) {
            v.push_back(hash);
        }
        std::sort(v.begin(), v.end());
        return v;
    }();
    return hashes;
}

#ifndef __ANDROID__
// (Motor Zax) The PC app's Discord Rich Presence names the map (presence.cpp): the map of the area map's object drawn
// last (a named one; the parts zax_area_map_parts.inc adds name no map), -1 none since ClearMapLayout.
std::atomic<int> zax_map_seen{-1};
void NoteMapSeen(u32 hash) {
    const auto& named = NamedMapObjects();
    const auto at = std::lower_bound(named.begin(), named.end(), std::make_pair(hash, 0));
    if (at != named.end() && at->first == hash) {
        zax_map_seen.store(at->second, std::memory_order_relaxed);
    }
}
#endif

/// The hashes of the area map's icons (sorted): layout ui250's ui250_l_icon_000 .. 017 (the traps, this hunter's arrow
/// at 004, the other hunters and the Palicoes, the monsters) and ui250_sign_1 .. 4 (the call circles).
const std::vector<u32>& MapIconHashes() {
    static const std::vector<u32> hashes = [] {
        std::vector<u32> v;
        for (int i = 0; i <= 17; ++i) {
            v.push_back(LayoutNameHash(fmt::format("ui250_l_icon_{:03}", i)));
        }
        for (int i = 1; i <= 4; ++i) {
            v.push_back(LayoutNameHash(fmt::format("ui250_sign_{}", i)));
        }
        std::sort(v.begin(), v.end());
        return v;
    }();
    return hashes;
}

/// HUD_OBJECTS' index of a top-screen layout object, or -1.
int HudObjectOf(u32 hash) {
    for (int i = 0; i < HUD_OBJECT_COUNT; ++i) {
        if (HUD_OBJECTS[i].hash == hash && hash != 0) {
            return i;
        }
    }
    if (!std::binary_search(MapObjectHashes().begin(), MapObjectHashes().end(), hash)) {
        return -1;
    }
#ifndef __ANDROID__
    NoteMapSeen(hash);  // (which map: the PC app's Discord Rich Presence)
#endif
    return HUD_MAP_AREA;
}

bool HeapPointer(u32 p);
bool IsMapTile(u32 hash);
bool quest_hud_visible = false;
u32 hud_quest_epoch = 0;  // (0.4.40) quests begun this run (the map's lines in the log are each quest's)
// A quest can use an anonymous group for the terrain. Its root hash
// does not identify the map. Resolve the group once from its area-specific pane IDs.
bool QuestMapPanes(RCtx* ctx, u32 group) {
    const u32 first = rd32(ctx, group + 0x08);
    if (!HeapPointer(first)) return false;
    const u32 root_hash = rd32(ctx, group), first_hash = rd32(ctx, first), child = rd32(ctx, first + 0x20);
    struct Entry { u32 first, root_hash, first_hash, child; bool match; };
    static std::unordered_map<u32, Entry> cache;
    auto hit = cache.find(group);
    if (hit != cache.end() && hit->second.first == first && hit->second.root_hash == root_hash &&
        hit->second.first_hash == first_hash && hit->second.child == child) return hit->second.match;
    const auto& hashes = MapObjectHashes();
    // (0.4.38) deeper and wider: a whole map's group (every area's layers, the routes, the ivy) runs past the 128 panes
    // looked at before, and its terrain sprites (IsMapTile) say it too; the editor moved the hunter's arrow and not the
    // map when the group went unrecognised (Zax's video of 24/11)
    u32 stack[128] = {first};
    int depth = 1, remaining = 512;   // (0.4.39: 2048 in 0.4.38 found nothing more and costs each new group)
    bool match = false;
    while (depth && remaining-- > 0) {
        u32 pane = stack[--depth];
        if (!HeapPointer(pane)) continue;
        const u32 name = rd32(ctx, pane);
        if (std::binary_search(hashes.begin(), hashes.end(), name) || IsMapTile(name)) { match = true; break; }
        u32 next = rd32(ctx, pane + 0x14), below = rd32(ctx, pane + 0x20);
        if (next && depth < 127) stack[depth++] = next;
        if (below && depth < 128) stack[depth++] = below;
    }
    if (cache.size() >= 4096) cache.clear();
    cache[group] = {first, root_hash, first_hash, child, match};
    return match;
}

// Geometry read from the same sprite records used by nLayout's quad upload (00ae7044).
// All coordinates are neutral guest pixels. Never accumulate from the HUD-adjusted projection.
u64 map_tile_frame=0,map_seen_frame=0;
u64 map_terrain_frame=0;  // (0.4.38) the frame the map's terrain was last drawn (its icons follow it)
QuestMap::Bounds map_tiles,live_map_tiles,map_viewport{0,0,400,240};
std::mutex map_view_mutex;
QuestMap::Bounds map_visible_fraction{0,0,1,1};
bool IsMapTile(u32 hash) {
    static constexpr u32 ids[] = {
#include "zax_quest_map_tiles.inc"
    };
    return std::binary_search(std::begin(ids),std::end(ids),hash);
}
void MeasureMapPanes(RCtx* ctx,u32 pane,const QuestMap::Affine& parent,const QuestMap::Camera& camera,float parent_z,
                     int depth,int& budget,bool any_sprite=false) {
    while (HeapPointer(pane) && depth<12 && budget>0) {
        --budget;
        const u32 data=rd32(ctx,pane+8), kind=rd8(ctx,pane+0x10);
        if (HeapPointer(data) && kind==0 && (any_sprite || IsMapTile(rd32(ctx,pane)))) {
            const u32 flags=rd32(ctx,data+0x58);
            if (flags&0x80) {
                const int origin=flags&15;
                const float w=ReadF32(ctx,data+0x20),h=ReadF32(ctx,data+0x24);
                const auto pose=parent.child(ReadF32(ctx,data+0x10),ReadF32(ctx,data+0x14),
                    ReadF32(ctx,data+0x28),ReadF32(ctx,data+0x2c),ReadF32(ctx,data+0x50));
                for(int i=0;i<4;i++) {
                    const auto q=pose.point(((origin/3)*.5f-(i&1))*w,((origin%3)*.5f-(i>>1))*h);
                    map_tiles.add(camera.project(q,parent_z+ReadF32(ctx,data+0x18)));
                }
            }
        } else if (HeapPointer(data) && kind==1 && (rd32(ctx,data+0x24)&1)) {
            const auto pose=parent.child(ReadF32(ctx,data),ReadF32(ctx,data+4),
                ReadF32(ctx,data+0x10),ReadF32(ctx,data+0x14),ReadF32(ctx,data+0x1c));
            MeasureMapPanes(ctx,rd32(ctx,pane+0x20),pose,camera,parent_z+ReadF32(ctx,data+8),depth+1,budget,any_sprite);
        }
        pane=rd32(ctx,pane+0x14);
    }
}
bool WatchingQuestMap();                         // the quest's touch panels (below)
bool WatchingQuestItems();
void NoteTouchScreenObject(float x, float y);
void NoteHudObject(int object);                  // the game's state (below)

/// 0x00ae65a4(object, cDraw): uploads a layout object's translation and colour.
void LayoutObjectConstants(RCtx* ctx, RFunc original) {
    const u32 object = ctx->r[0];
    const u32 draw = ctx->r[1];
    original(ctx);
    const u32 rows = options.hud_edges ? WideRows() : 0;
    const bool trace = options.trace_layout && frames % options.trace_layout == 0;
    const u32 constants = rd32(ctx, draw + CDRAW_OBJECT_CONSTANTS);
    const u32 screen = rd32(ctx, draw + CDRAW_SCREEN) >> 1 & 0x1f;
    OneScreen::ObjectScissor(ctx, object, draw, screen);  // (every object: the scissor goes back after a cut one)
    if (constants == 0) {
        return;
    }
    const u32 hash = rd32(ctx, object);
    if (dialog_drawn_at != 0 && frames - dialog_drawn_at <= 2) {  // (0.0.1: TalkAsks' note of a waiting talk)
        if (hash == 0x5547DCD4u || hash == 0x2240EC42u || hash == 0xBB49BDF8u) talk_plate_at = frames;  // ui006_button00-02
        bool seen = false;
        for (int i = 0; i < talk_drawn_count && !seen; ++i) seen = talk_drawn[i].hash == hash && talk_drawn[i].screen == screen;
        if (!seen && talk_drawn_count < static_cast<int>(std::size(talk_drawn))) talk_drawn[talk_drawn_count++] = {hash, screen};
    }
    int object_index = screen == 0 ? HudObjectOf(hash) : -1;
    if (screen == 0) {  // (155) the panels taken from the touch screen: their own parts, whatever their names
        if (const int taken = OneScreen::ExtractedPart(object); taken >= 0)
            object_index = FirstObjectOf(taken == 0 ? HUD_LOCK : HUD_SIGNAL);
    }
    const bool map_icon = screen == 0 && object_index < 0 &&
        std::binary_search(MapIconHashes().begin(), MapIconHashes().end(), hash);
    // (0.0.5c, Zax: «el mapa en las primeras partidas no se puede ajustar; en arena y partidas avanzadas sí»; his log:
    // the low rank's map, groups 9A532725 and E9BCCFFD, drawn at -272, -16 as the map's icons, with sprites no list
    // names) a group the HUD does not know, drawn where the map's icons are drawn, is the map's terrain too: the editor
    // frames it and moves it with its icons, whatever map it is
    static float icon_at[2] = {0, 0};
    static u64 icon_frame = 0;
    if (map_icon) icon_at[0] = ReadF32(ctx, constants), icon_at[1] = ReadF32(ctx, constants + 4), icon_frame = frames;
    const auto with_icons = [&] {
        if (icon_frame == 0 || frames - icon_frame > 30 || (icon_at[0] == 0 && icon_at[1] == 0)) return false;
        return std::fabs(ReadF32(ctx, constants) - icon_at[0]) < 0.5f && std::fabs(ReadF32(ctx, constants + 4) - icon_at[1]) < 0.5f;
    };
    if (screen==0 && quest_hud_visible && !map_icon && object_index<0 && (QuestMapPanes(ctx,object) || with_icons()))
        object_index=HUD_MAP_AREA;
    if (screen==0 && quest_hud_visible) {
        // (log.txt, 0.4.38) what the map is made of in a hunt: the terrain's group when it is first recognised, and the
        // top-screen groups the HUD does not know (a few dozen a session at most): what to look at if the editor still
        // moves the hunter's arrow alone
        static std::unordered_set<u32> told;
        static u32 told_epoch = 0;
        if (told_epoch != hud_quest_epoch) told.clear(), told_epoch = hud_quest_epoch;
        // (160, Zax's capture: the HUD editor said «Mapa: el juego no lo ha dibujado aquí» with the map on screen) the
        // first 32 of each quest go to the log by default: which group the map's terrain is, when it is not recognised
        if ((options.trace_dev ? told.size() < 96 : told.size() < 64) && told.insert(hash).second) {
            if (map_icon)
                LogInfo("hud map: the map's icon {:08X} drawn at {:.1f}, {:.1f}", hash, ReadF32(ctx, constants),
                        ReadF32(ctx, constants + 4));
            else if (object_index == HUD_MAP_AREA)
                LogInfo("hud map: the terrain's group {:08X} recognised ({})", hash,
                        std::binary_search(MapObjectHashes().begin(), MapObjectHashes().end(), hash) ? "by its name"
                                                                                                   : "by its panes");
            else if (object_index >= 0)
                // (171, a measure: Zax marked a purple icon and a purple bar by the sharpness as things he cannot move)
                // the groups the HUD knows too, with their part and where the game draws them
                LogInfo("hud: {:08X} drawn, part {} (at {:.1f}, {:.1f})", hash, HUD_KEYS[HUD_OBJECTS[object_index].part],
                        ReadF32(ctx, constants), ReadF32(ctx, constants + 4));
            else if (object_index < 0 && !map_icon)
            {
                // (0.4.39) its first pane, that pane's first child and next, and where the group is drawn (layout units):
                // enough to tell the map's terrain from the rest in a player's log
                const u32 p0 = rd32(ctx, object + 0x08);
                const u32 c0 = HeapPointer(p0) ? rd32(ctx, p0 + 0x20) : 0, n0 = HeapPointer(p0) ? rd32(ctx, p0 + 0x14) : 0;
                LogInfo("hud map: a top-screen group the HUD does not know: {:08X} (first pane {:08X}, its child {:08X}, "
                        "next {:08X}; at {:.1f}, {:.1f})", hash, HeapPointer(p0) ? rd32(ctx, p0) : 0u,
                        HeapPointer(c0) ? rd32(ctx, c0) : 0u, HeapPointer(n0) ? rd32(ctx, n0) : 0u,
                        ReadF32(ctx, constants), ReadF32(ctx, constants + 4));
            }
        }
    }
    const float width=WideRows()?static_cast<float>(WideRows()):static_cast<float>(TOP_ROWS);
    if (object_index==HUD_MAP_AREA && quest_hud_visible) {
        if (map_tile_frame!=frames) {map_tile_frame=frames;map_tiles={};}
        QuestMap::Affine group;
        group.tx=ReadF32(ctx,constants);group.ty=ReadF32(ctx,constants+4);
        QuestMap::Camera camera{width};
        camera.active=OneScreen::MapOrtho(ctx,draw,camera.ortho);
        int budget=512;
        const bool had=map_tiles.valid();
        MeasureMapPanes(ctx,rd32(ctx,object+0x08),group,camera,ReadF32(ctx,constants+8),0,budget);
        if (!had && !map_tiles.valid()) {
            // (0.4.38) a terrain whose sprites the list does not name (another map, another language's archive): its
            // shown sprites, whatever their names, give the map's box, so the editor frames the whole map
            budget=512;
            MeasureMapPanes(ctx,rd32(ctx,object+0x08),group,camera,ReadF32(ctx,constants+8),0,budget,true);
        }
    }
    // (0.4.38) the map's icons (the hunter's arrow, the monsters, the signs) go with its terrain and never alone: moved
    // and scaled only while the terrain is recognised and moved too (frames: this one or the one before), so the arrow
    // can never be off the map (Zax's video of 24/11: the arrow moved, the map stayed)
    if (object_index == HUD_MAP_AREA) map_terrain_frame = frames;
    const bool icon_follows = map_icon && map_terrain_frame != 0 && frames - map_terrain_frame <= 2;
    const int part = map_icon ? (icon_follows ? HUD_MAP : -1) : object_index >= 0 ? HUD_OBJECTS[object_index].part : -1;
    float scale = part >= 0 ? options.hud_scale[part] : 1.0f;
    float tx = 0, ty = 0;
    if (part >= 0) {
        // (0.0.7a, Zax: «como mi teléfono, pero para ellos: en lugares similares sin romper nada») a narrower screen:
        // as on Zax's phone, made smaller (OneScreen); a wider one: each side at its own edge, as ever
        const float edge = hud_shrink < 1.0f ? (options.hud_edges ? HUD_SIDE[part] * kBaseEdge : 0)
                         : rows ? HUD_SIDE[part] * (static_cast<float>(rows) - TOP_ROWS) * .5f : 0;
        tx = options.hud_dx[part] + edge + (HudPivot(part,false)-TOP_ROWS*.5f)*(1-scale);
        ty = options.hud_dy[part] + (HudPivot(part,true)-LCD_COLUMNS*.5f)*(1-scale);
    }
    if (part==HUD_MAP && live_map_tiles.valid()) {
        const auto layout=QuestMap::place(live_map_tiles,map_viewport,scale,options.hud_dx[part],options.hud_dy[part]);
        scale=layout.scale;
        tx=layout.dx+(live_map_tiles.l-width*.5f)*(1-scale);
        ty=layout.dy+(live_map_tiles.t-LCD_COLUMNS*.5f)*(1-scale);
    }
    OneScreen::ObjectConstants(ctx, object, draw, constants, screen, tx, ty, scale,part==HUD_MAP?width:0, part == HUD_MAP);
    // (0.2.0-beta 158, Zax: «quita el icono de fijar círculo que hicimos, se queda este nuevo») the game's round target
    // camera icon on the top screen is not drawn: the target camera's panel taken from the touch screen (HUD_LOCK) is it
    if ((part >= 0 && (options.hud_hidden >> part & 1)) || part == HUD_TARGET ||
        (part == HUD_BARS && ZaxVitals::Replaces(hash)) ||
        (part == HUD_SHARPNESS && ZaxVitals::ReplacesSharpness(hash))) {
        // (0.4.38) hidden in the layout editor: drawn far below the picture (as hud_probe), its own place kept
        // (0.4.59) and the game's own bars while the app draws its own in their place (zax_vitals.h)
        WriteF32(ctx, constants + 4, ReadF32(ctx, constants + 4) + 2000.0f);
    }
    if (trace) {
        LogInfo("layout: frame {} object {:08X} hash {:08X} screen {} at {:.1f}, {:.1f}", frames, object,
                hash, screen, ReadF32(ctx, constants), ReadF32(ctx, constants + 4));
    }
    if (screen == LAYOUT_TOUCH_SCREEN && quest_hud_visible) {
        // (0.4.40, log.txt) the touch screen's groups in each quest, once each: where the caravan quests' map is drawn
        // when the top screen shows none (Zax: "en partida de caravana no se puede ajustar el mapa")
        static std::unordered_set<u32> touch_told;
        static u32 touch_epoch = 0;
        if (touch_epoch != hud_quest_epoch) touch_told.clear(), touch_epoch = hud_quest_epoch;
        if (options.trace_dev && touch_told.size() < 64 && touch_told.insert(hash).second) {
            const u32 p0 = rd32(ctx, object + 0x08);
            LogInfo("hud map: a touch-screen group {:08X} (first pane {:08X}{}; at {:.1f}, {:.1f})", hash,
                    HeapPointer(p0) ? rd32(ctx, p0) : 0u,
                    std::binary_search(MapObjectHashes().begin(), MapObjectHashes().end(), hash) || QuestMapPanes(ctx, object)
                        ? ", a map's terrain" : "",
                    ReadF32(ctx, constants), ReadF32(ctx, constants + 4));
        }
    }
    if (screen == LAYOUT_TOUCH_SCREEN) {
#ifndef __ANDROID__
        // (the touch screen's map panel names the map too, when the top screen shows no area map)
        if (std::binary_search(MapObjectHashes().begin(), MapObjectHashes().end(), hash)) NoteMapSeen(hash);
#endif
        if (WatchingQuestMap() || WatchingQuestItems()) {
            NoteTouchScreenObject(ReadF32(ctx, constants), ReadF32(ctx, constants + 4));
        }
        return;
    }
    if (screen != 0) {
        return;
    }
    // The roots of lyt/common/ui005's five conversation layouts. Their name
    // hashes are present in core_common.arc. Only top-screen draw calls arrive here.
    switch (hash) {
    case 0xD2CB6311: case 0xA5CC5387: case 0x3CC5023D: case 0x4BC232AB: case 0xD5A6A708:
        dialog_drawn_at = frames; break;
    case 0xDDCEF529u: box_frame_at=frames;break; // ui400_boxwaku00, visible box grid
    case 0xD329C787: item_count_drawn_at = frames; break;
    }
    if (options.hud_probe != 0 && hash == options.hud_probe) {
        WriteF32(ctx, constants + 4, ReadF32(ctx, constants + 4) + 2000.0f);
    }
    if (object_index < 0 && !map_icon) {
        return;
    }
    if (!map_icon) {
        NoteHudObject(object_index);
    }
}

/// Sets every tunable with this name (config/tunables.txt); returns how many there were.
u32 SetTunables(const RCodeInfo& info, std::string_view name, u32 value) {
    u32 set = 0;
    for (u32 i = 0; i < info.tunable_count; ++i) {
        if (info.tunable_names[i] && name == info.tunable_names[i]) {
            info.tunables[i] = value;
            ++set;
        }
    }
    return set;
}

/// Shows the top screen at the widescreen aspect ratio: every screen layout gets a top
/// screen that wide, and the single-screen layout uses the matching aspect setting.
void SetScreenAspect(float aspect, std::vector<std::string>& log) {
    P().SetTopScreenWidth(static_cast<u32>(std::lround(LCD_COLUMNS * aspect)));
    // the platform's names for the aspect ratios the single-screen layout knows
    const std::pair<float, const char*> known[] = {{16.0f / 9.0f, "16:9"},
                                                   {16.0f / 10.0f, "16:10"},
                                                   {21.0f / 9.0f, "21:9"},
                                                   {4.0f / 3.0f, "4:3"}};
    std::string choice = "stretch";
    for (const auto& [value, ratio] : known) {
        if (std::fabs(aspect - value) < 0.01f) {
            choice = ratio;
        }
    }
    P().SetOption("aspect_ratio", choice);
    log.push_back(choice == "stretch"
                      ? "screen layouts show the top screen wider; single screen stretches it to the window"
                      : "screen layouts show the top screen at that aspect ratio");
}

// ── Touch panels (docs/research/second-screen.md): tracing, to map panel ids to actions
// before binding them to buttons.
GameAddr PANEL_MANAGER{0x0109a350};
constexpr u32 PANEL_FLAGS = 0xcc;     // u16: event flags of the last touch (0x0200 tapped)
constexpr u32 PANEL_ID = 0xce;        // u16: id of the panel touched
constexpr u32 SMHPAD_INJECTED = 0x3f0;   // u32: gameplay action bits set by panels
constexpr u32 SMHPAD_INJECTED_MENU = 0x3f4;
constexpr u32 SPAD_HELD = 0x2c + 0x60;   // u32: buttons held, as sPad::processInput encodes them
constexpr u32 ACTION_KICK = 0x0001;      // the action no button produces: panel 7, the kick
u32 last_panel_touch = 0xFFFFFFFF;
// The target camera panel (panel type 13). Each frame the quest HUD's target driver
// (0x00b94804) runs the panel's taps through 0x00b8d024, which also takes a request byte
// as a tap: with one monster it toggles the target camera on it, with two it cycles
// first, second, off (a monster not yet seen gets the "no" sound). The HUD clears the byte
// at the end of the same update (0x00b9dfe0), and the game sets it itself from a menu
// action in one control mode only. sCamera+0xed5 is the result: 0 off, n monster n.
GameAddr QUEST_HUD{0x0108260c};     // static (getQuestHud 0x0013f230)
constexpr u32 HUD_TARGET_REQUEST = 0x27e;  // u8: toggle the target camera as a tap would
// The quest HUD's update (0x00b9dfe0) switches on its state: in state 2 (hunting) it runs the
// panels' state machine (0x00b9ba38) unless the panel manager is busy (0x002a4da0, as it is
// while the area changes), and that runs the small panels in its states 0 and 1, a big panel
// in 2 and the way back in 3. START takes the HUD to states 3 and 4 while the quest menu is
// open (its touch screen has Customize Panels, Panel Schemes and the like); 0 and 1 set the
// HUD up again afterwards. While someone talks the HUD isn't updated at all.
constexpr u32 HUD_STATE = 0x2a8;        // u8
constexpr u8 HUD_HUNTING = 2, HUD_MENU_OPENING = 3, HUD_MENU = 4;
constexpr u8 HUD_BOX_OPENING = 9, HUD_BOX = 10;  // the supply box (or the item box at camp) open, traced on the Galaxy
// (1.0.2) The delivery box's window (Deliver, the quantity to hand in): the quest HUD's update (0x00b9dfe0) goes from
// hunting (2) to 11 and then 12 for it, as to 9 and 10 for the supply box: the same opening steps, asked by the HUD's
// byte +0x1c5 (the supply box's +0x1be) or by the quest's +0x9de (the supply box's +0x9dc). 4u-native #73: the hunt's
// layout stayed over it, without the menu pad for the quantity.
constexpr u8 HUD_DELIVERY_OPENING = 11, HUD_DELIVERY = 12;
constexpr u32 HUD_PANEL_STATE = 0x2a9;  // u8
constexpr u8 PANELS_BIG = 2;
constexpr u32 PANEL_BUSY = 0xac;        // u8 (panel manager)
u32 target_held = 0;
std::atomic<bool> target_tap_asked{false};  // TapTargetCamera
// (0.2.0-beta) a tap on the target camera while the player's layout has no target camera panel: FreeTargetStep marks
// (below), and the sound it asks for plays at the next pad update (0 none)
bool target_free_tap = false;
u32 target_free_sound = 0, target_free_sound_fn = 0;
// The skip after a quest (docs/research/second-screen.md, "Skipping the wait after a quest").
// Once the quest is complete the touch screen shows "Skip" (the panel manager's fixed
// button 0xb) while the scene of the monster's end plays, and a tap on it skips the scene;
// the game handles that tap inside PanelManager::processTouch (0x002951fc), in the state
// machine that follows the hit test (0x00292ea4: for 0xb the camera's skip), not through
// isTapped. So the skip button's tap is made where the hit test leaves its result:
// processTouch calls 0x0028f2f0 (whether touches are allowed) with the hit in r5, the index
// of the touched button plus event flags; the hook on it puts the Skip button's index there
// for three frames, "pressed", "held" and "released on it, activated", as the maintainer's
// log shows the stylus's tap (4001, 1001, 0A01), and processTouch goes on as for a real tap.
// UpdateSkip (below, once a frame) works out when the skip is offered.
void SceneProjection(RCtx* ctx, RFunc original) {
    if (CameraOnDisplay(ctx,ctx->r[1],0)) scene_camera_frame = frames;
    GetProjMatrix(ctx, original);
}
constexpr u16 PANEL_TAP_FLAGS = 0x0a00;  // released on the button pressed (0x0800), activated
                                         // (0x0200)
constexpr u16 PANEL_PRESS_FLAGS = 0x4000;  // pressed on the button
constexpr u16 PANEL_HELD_FLAGS = 0x1000;   // still on it
constexpr u32 PANEL_MODE = 0xb1;         // u8: which buttons the touch screen has (the id table)
GameAddr PANEL_ID_TABLES{0x00df5410};  // u32[4] per mode: the slot of each hit index
constexpr u32 PANEL_SLOT_IDS = 0xb4;     // u8[]: the id of the panel in each slot (processTouch 0x00295800)
GameAddr PANEL_TOUCH_ALLOWED{0x0028f2f0};  // the call processTouch makes with the hit in r5
GameAddr PANEL_PROCESS_TOUCH{0x002951fc};  // PanelManager::processTouch
GameAddr PANEL_TOUCH_ALLOWED_RETURN{0x002957a4};  // its return address in processTouch
// That return address in the running version of the game: Install moves it with processTouch,
// whose code is the same in the other versions (only where it sits differs)
u32 panel_touch_allowed_return = PANEL_TOUCH_ALLOWED_RETURN;
// The wait itself (aQuest::playing 0x0065c18c, hooked as QuestPlaying below)
constexpr u32 AQUEST_WAIT_LEFT = 0x3c;    // s32: units of the wait left (loaded from the holder's
                                          // +0xad60: 20 s × sMain+0x2c)
constexpr u32 AQUEST_END_STAGE = 0x48;    // u32: the end sequence's stage, 0 while waiting
constexpr u32 AQUEST_END_REWARDS = 3;     // that stage once the rewards are up (UpdateGameState)
constexpr u32 QUEST_STATE_PHASE = 0x24;   // u8 in the state block: 0 playing, 1 waiting, then over
constexpr u8 QUEST_PHASE_WAITING = 1;
std::atomic<bool> skip_offered{false};   // SkipOffered()
bool skip_held = false;                  // the skip button, last frame
int skip_tap = 0;                        // frames of the tap left: 3 pressed, 2 held, 1 released
bool skip_tap_direct = false;            // the tap couldn't go through the hit test: write
                                         // the id and flags after processTouch instead
bool skip_tap_seen = false;              // isTapped has reported that tap
u32 skip_polls = 0;                      // isTapped asked about the button while offered
// The end of the wait (skip_end): the buttons held for skip_end_hold seconds ask for it; the
// wait is cut once every port console in the session asks (NetSync), by QuestPlaying
double end_hold_since = 0;               // emulated seconds when the hold began, 0 while not held
std::atomic<float> end_hold_fraction{0}; // EndSkipHold(): 0..1 of the hold, 1 once asked
std::atomic<bool> end_requested{false};  // EndSkipRequested(): this player asked
bool end_cut = false;                    // the wait was cut this quest
void UpdateSkip(RCtx* ctx);
double EmulatedSeconds();

/// The hit index that is the button `panel` on the touch screen now, or -1. processTouch
/// turns a hit index into a slot through the mode's table (0x00df5410) and the slot into
/// the panel's id through the manager's slot bytes (+0xb4 + slot); the maintainer's log
/// showed a hit on index 2 (slot 7 in mode 0) becoming panel 0, so both steps are taken here.
int PanelIndex(RCtx* ctx, u32 panel) {
    const u32 mode = rd8(ctx, PANEL_MANAGER + PANEL_MODE);
    for (u32 index = 0; index < 4; ++index) {
        const u32 slot = rd32(ctx, PANEL_ID_TABLES + mode * 16 + index * 4) & 0xFF;
        if (slot != 0 && rd8(ctx, PANEL_MANAGER + PANEL_SLOT_IDS + slot) == panel) {
            return static_cast<int>(index);
        }
    }
    return -1;
}

/// 0x0028f2f0 (whether touches are allowed), called by processTouch with the hit test's
/// result in r5 (kept in r5 across the call): while the skip button's tap is being made, the
/// Skip button's index goes there, pressed one frame and released the next, so processTouch
/// handles it as it would the stylus.
void PanelTouchAllowed(RCtx* ctx, RFunc original) {
    const bool from_process_touch = ctx->r[14] == panel_touch_allowed_return;
    original(ctx);
    if (from_process_touch) {
        // Mode zero's fixed button 11 is the game's Skip. Kick is 7 and Menu is 9.
        // Only the actually assigned hit receives the flags. There is no fallback to a
        // face button, direct panel memory, or the separate quest-return countdown.
        const bool cinema = scene_camera_frame && frames - scene_camera_frame <= 2;
        const bool allowed = cinema && ctx->r[0] != 0 && skip_tap == 0 &&
            rd8(ctx, PANEL_MANAGER + PANEL_MODE) == 0;
        const int index = allowed ? PanelIndex(ctx, 0xb) : -1;
        const int flags = cinematic_skip.sample(index >= 0, SteadyNs());
        if (flags) {
            ctx->r[5] = static_cast<u32>(index) | flags;
            return;
        }
    }
    if (!from_process_touch || skip_tap == 0) {
        return;
    }
    const int index = PanelIndex(ctx, options.skip_panel);
    if (index < 0) {
        // no such button on this touch screen: the direct write after processTouch instead
        const u32 mode = rd8(ctx, PANEL_MANAGER + PANEL_MODE);
        LogInfo("skip: no hit index is button {} (mode {}: slots {} {} {} {}, their panels {} {} {} {}); the tap "
                "is written after processTouch instead",
                options.skip_panel, mode, rd32(ctx, PANEL_ID_TABLES + mode * 16) & 0xFF,
                rd32(ctx, PANEL_ID_TABLES + mode * 16 + 4) & 0xFF, rd32(ctx, PANEL_ID_TABLES + mode * 16 + 8) & 0xFF,
                rd32(ctx, PANEL_ID_TABLES + mode * 16 + 12) & 0xFF,
                rd8(ctx, PANEL_MANAGER + PANEL_SLOT_IDS + (rd32(ctx, PANEL_ID_TABLES + mode * 16) & 0xFF)),
                rd8(ctx, PANEL_MANAGER + PANEL_SLOT_IDS + (rd32(ctx, PANEL_ID_TABLES + mode * 16 + 4) & 0xFF)),
                rd8(ctx, PANEL_MANAGER + PANEL_SLOT_IDS + (rd32(ctx, PANEL_ID_TABLES + mode * 16 + 8) & 0xFF)),
                rd8(ctx, PANEL_MANAGER + PANEL_SLOT_IDS + (rd32(ctx, PANEL_ID_TABLES + mode * 16 + 12) & 0xFF)));
        skip_tap_direct = true;
        return;
    }
    const u16 flags = skip_tap == 3 ? PANEL_PRESS_FLAGS : skip_tap == 2 ? PANEL_HELD_FLAGS : PANEL_TAP_FLAGS;
    const u32 hit = static_cast<u32>(index) | flags;
    ctx->r[5] = hit;
    LogInfo("skip: {} the touch screen's button {} (hit {:04X}, touches {})",
            skip_tap == 3 ? "pressing" : skip_tap == 2 ? "holding" : "releasing", options.skip_panel, hit,
            ctx->r[0] ? "allowed" : "not allowed");
    --skip_tap;
}

/// PanelManager::processTouch(): runs the touch groups, leaves the touched panel's id.
void PanelProcessTouch(RCtx* ctx, RFunc original) {
    original(ctx);
    if (skip_tap_direct) {
        skip_tap_direct = false;
        skip_tap = 0;
        skip_tap_seen = false;
        wr8(ctx, PANEL_MANAGER + PANEL_ID, options.skip_panel);
        wr16(ctx, PANEL_MANAGER + PANEL_FLAGS, PANEL_TAP_FLAGS);
        LogInfo("skip: a tap on the touch screen's button {} (written after processTouch)",
                options.skip_panel);
        return;
    }
    const bool skipping = skip_offered.load(std::memory_order_relaxed);
    if (!options.trace_panels && !skipping) {
        return;
    }
    const u32 touch = rd16(ctx, PANEL_MANAGER + PANEL_ID) | rd16(ctx, PANEL_MANAGER + PANEL_FLAGS) << 16;
    if (touch != last_panel_touch && !(touch >> 16 & 0x8000) && (skipping || options.trace_panels)) {
        // while the skip is offered, taps are logged anyway: a tap on the touch screen's Skip
        // says which button it is (skip_panel)
        LogInfo("{}: touch on panel {} flags {:04X}", skipping ? "skip" : "panels",
                touch & 0xFF, touch >> 16);
    }
    last_panel_touch = touch;
}

namespace SmithyTree {
void Prologue(RCtx* ctx, u32 caller, bool tapped);  // (0.4.57: the weapon tree in the Smithy, zax_smithy_tree.h below)
bool EntryListUp();  // (0.4.65: its list of who to dress is the Smithy's menu, zax_smithy_looks.h: zax_menu_cursor.inc)
}

/// PanelManager::isTapped(id): polled by the code that reacts to each panel.
void PanelIsTapped(RCtx* ctx, RFunc original) {
    const u32 id = ctx->r[0];
    const u32 caller = ctx->r[14];
    original(ctx);
    SmithyTree::Prologue(ctx, caller, ctx->r[0] != 0);  // (the Smithy's update asks this first: its state 7 is the port's)
    if (id == options.skip_panel && skip_offered.load(std::memory_order_relaxed)) {
        ++skip_polls;
        if (ctx->r[0] != 0 && !skip_tap_seen) {
            skip_tap_seen = true;
            LogInfo("skip: button {} tapped, handled at {:08X}", id, caller);
            return;
        }
    }
    if (options.trace_panels && ctx->r[0] != 0) {
        LogInfo("panels: panel {} tapped, handled at {:08X}", id, caller);
    }
}

/// sMhPad::update(this): turns pad state and the panels' injected bits into actions.
/// The kick button injects the kick for the next update, like the touch panel does (the
/// button keeps its own action too, so pick one the game doesn't use).
std::atomic<u32> host_triggers{0};  // SetHostTriggers: ZL 0x400 and ZR 0x800, as the held word has them
std::atomic<bool> kick_held{false};  // (0.4.40) SetKickHeld: the touch controls' Kick button

void ItemBarHold(RCtx* ctx);  // (the item bar by touch, below)
bool TargetPanelInLayout(RCtx* ctx);  // (the target camera's panel in the player's layout, below)
void TargetFreeSound(RCtx* ctx);      // (the sound of the port's own mark, FreeTargetStep below)
void LockShotStep(RCtx* ctx, u32 held);  // (a bow's or a bowgun's shot to the monster locked on, below)
void QolPadStep(RCtx* ctx, u32 pad);  // (jM5557's comforts, below)
namespace ZaxCadena {
void PadStep(RCtx* ctx, u32 pad);  // (0.2.0-beta 123: the great sword's chain keeps Ataque's press from the game, zax_cadena.h)
}  // namespace ZaxCadena
void FastTalkPad(RCtx* ctx);  // (0.4.44: the mod's fast talk in the port's own code, zax_mod_port.h below)
bool TalkAsks(RCtx* ctx, bool talking);  // (0.0.1: a talk that waits for an answer, zax_mod_port.h below)

void ApplyMenuCursor(RCtx* ctx,u32 pad);

void MhPadUpdate(RCtx* ctx, RFunc original) {
    const u32 pad = ctx->r[0];
    if (options.trace_panels) {
        const u32 gameplay = rd32(ctx, pad + SMHPAD_INJECTED);
        const u32 menu = rd32(ctx, pad + SMHPAD_INJECTED_MENU);
        if (gameplay || menu) {
            LogInfo("panels: injected actions {:04X}, menu actions {:04X}", gameplay, menu);
        }
    }
    original(ctx);
    ApplyMenuCursor(ctx,pad);
    PACE_MARK(kPadRead, rd32(ctx, pad + SPAD_HELD));  // (the pacing trace: the frame that reads a press)
    // (the app's ZL and ZR too: the game has them only through the Circle Pad Pro, with its option on)
    const u32 held = rd32(ctx, pad + SPAD_HELD) | host_triggers.load(std::memory_order_relaxed);
    if ((options.kick_button && (held & options.kick_button)) || kick_held.load(std::memory_order_relaxed)) {
        wr32(ctx, pad + SMHPAD_INJECTED, rd32(ctx, pad + SMHPAD_INJECTED) | ACTION_KICK);
    }
    bool target_tap = target_tap_asked.exchange(false);  // (the app's tap on the icon)
    if (options.target_button) {
        // a press, not a hold: one request per press, as one tap
        const u32 now = held & options.target_button;
        if (now && !target_held) {
            target_tap = true;
        }
        target_held = now;
    }
    if (target_tap && rd8(ctx, QUEST_HUD + HUD_STATE) == HUD_HUNTING) {
        // the panel's request byte, as its tap (its rules and its sounds; only while hunting: the HUD clears it).
        // (0.2.0-beta) Without the panel in the player's layout the game never reads that byte (0x00b94804): the port
        // marks by itself, by the panel's rules (FreeTargetStep)
        if (TargetPanelInLayout(ctx)) {
            wr8(ctx, QUEST_HUD + HUD_TARGET_REQUEST, 1);
        } else {
            target_free_tap = true;
        }
    }
    TargetFreeSound(ctx);
    ItemBarHold(ctx);
    QolPadStep(ctx, pad);
    ZaxCadena::PadStep(ctx, pad);
    FastTalkPad(ctx);
    LockShotStep(ctx, held);
    UpdateSkip(ctx);
    const bool offered = skip_offered.load(std::memory_order_relaxed);
    // the end of the wait: the combo held for skip_end_hold seconds, once per quest
    const u32 combo = options.skip_end_buttons;
    const bool combo_held = combo && (held & combo) == combo;
    if (offered && combo_held && !end_requested.load(std::memory_order_relaxed)) {
        const double now = EmulatedSeconds();
        if (end_hold_since == 0) {
            end_hold_since = now;
        }
        const float fraction = std::min(1.0f, static_cast<float>((now - end_hold_since) / options.skip_end_hold));
        end_hold_fraction.store(fraction, std::memory_order_relaxed);
        if (fraction >= 1.0f) {
            end_requested.store(true, std::memory_order_relaxed);
            P().VoteEndSkip(true);
            LogInfo("skip: {} held {:.1f} s: asking to end the wait", PadNames(combo),
                    options.skip_end_hold);
        }
    } else {
        end_hold_since = 0;
        if (!end_requested.load(std::memory_order_relaxed)) {
            end_hold_fraction.store(0.0f, std::memory_order_relaxed);
        }
    }
    // the touch screen's Skip: a press while it is offered, one tap per press; not while the
    // rest of the combo is held (a combo that includes this button is the end, not the skip)
    const u32 rest = combo & ~options.skip_button;
    const bool rest_held = rest && (held & rest) == rest;
    const bool skip_now = options.skip_button && (held & options.skip_button);
    if (skip_now && !skip_held && offered && !rest_held) {
        skip_tap = 3;
        skip_tap_seen = false;
        LogInfo("skip: {} pressed", PadName(options.skip_button));
    }
    skip_held = skip_now;
}

/// aQuest's playing state (this, state block), once a frame during a quest. Once the quest is
/// complete, state +0x24 is 1 while the wait before the return runs (the carving time): +0x40
/// of the quest area accumulates the frame's delta (sMain+0x5c) and takes one off the counter
/// at +0x3c per whole unit; when the counter is 0 or less the game sets sGameControl+0x2f89
/// and its end sequence (0x0065a378, stage at +0x48, 0 while waiting) goes on to the "Quest
/// Complete" stamp. Once this player has asked to end the wait (skip_end held) and every port
/// console in the session has too, the counter is set to 0 here: what running out of time does.
void QuestPlaying(RCtx* ctx, RFunc original) {
    const u32 quest = ctx->r[0];
    const u32 state = ctx->r[1];
    if (end_requested.load(std::memory_order_relaxed) && !end_cut && P().EndSkipAgreed()) {
        const std::int32_t left = static_cast<std::int32_t>(rd32(ctx, quest + AQUEST_WAIT_LEFT));
        if (rd8(ctx, state + QUEST_STATE_PHASE) == QUEST_PHASE_WAITING &&
            rd32(ctx, quest + AQUEST_END_STAGE) == 0 && left > 0) {
            wr32(ctx, quest + AQUEST_WAIT_LEFT, 0);
            end_cut = true;
            LogInfo("skip: everyone asked; the wait ended with {} units left", left);
        }
    }
    original(ctx);
}

// ── Quest start (docs/research/system-services.md, "A loading race at the start of a
// quest"). Right before a quest starts, 0x0069b21c builds a list of quest-file resources by
// asking the resource manager for each id of a table (0x0069af14); 0x00b7c010 then has
// 0x0069b4d0 copy the quest's data out of that list and releases it (0x006bc838). A file
// that is still being set up at that moment is left out of the list. At 60 fps that is a
// quest nobody starts; at higher frame rates it is often the one being started, which
// then runs on an empty stage: the hunter falls into a void and the quest fails. Until its
// quest is in the list, startQuest is put off a frame and the list released, so that the
// game builds it again.
GameAddr QUEST_HOLDER{0x00fbeffc};      // the object that holds the current quest
constexpr u32 QUEST_TABLE = 0xe604;           // holder: u16 quest ids, 0-terminated
constexpr u32 QUEST_LIST = 0xe608;            // holder: the resources found for them
constexpr u32 QUEST_LIST_COUNT = 0xe610;
constexpr u32 RESOURCE_BUFFER = 0x64;         // resource: its file contents
GameAddr QUEST_FLOW_PARAMS{0x00edbe90}; // [this]+0x9788: what 0x00b7c010 starts
GameAddr QUEST_LIST_RELEASE{0x006bc838};
GameAddr QUEST_START{0x00b7c010};
constexpr u32 QUEST_HOLD_MAX_FRAMES = 600;

/// The quest id 0x00b7c010 is about to set up (its three branches), or 0.
u32 NextQuestId(RCtx* ctx) {
    const u32 base = rd32(ctx, QUEST_FLOW_PARAMS);
    if (!base) {
        return 0;
    }
    const u32 p = base + 0x9788;
    if (rd8(ctx, p + 0x18)) {
        const u32 id = rd16(ctx, p + 0x1a);
        if (id != 0xffff) {
            return id;
        }
        const u32 which = rd8(ctx, p + 0x19);
        return which < 3 ? 0xafc8 + which : 0;
    }
    return rd8(ctx, p + 0x89) ? rd16(ctx, p + 0x8c) : rd16(ctx, p + 0x3c);
}

/// Whether the list was built from a table with quest `id` but doesn't have it: the quest's
/// file was not ready when 0x0069af14 asked for it (0x006ae870 reads an entry's quest id at
/// buffer + [buffer] + 0x20).
bool QuestLeftOut(RCtx* ctx, u32 holder, u32 id) {
    const u32 list = rd32(ctx, holder + QUEST_LIST);
    const u32 table = rd32(ctx, holder + QUEST_TABLE);
    const u32 count = list ? rd32(ctx, holder + QUEST_LIST_COUNT) : 0;
    if (!list || !table || count > 4096) {
        return false;
    }
    bool in_table = false;
    for (u32 i = 0; i < 4096; ++i) {
        const u32 t = rd16(ctx, table + 2 * i);
        if (t == 0) {
            break;
        }
        in_table = in_table || t == id;
    }
    if (!in_table) {
        return false;
    }
    for (u32 i = 0; i < count; ++i) {
        const u32 res = rd32(ctx, list + 4 * i);
        const u32 data = res ? rd32(ctx, res + RESOURCE_BUFFER) : 0;
        const u32 header = data ? rd32(ctx, data) : 0;
        if (header != 0 && header < 0x10000 && rd16(ctx, data + header + 0x20) == id) {
            return false;
        }
    }
    return true;
}

/// Calls a recompiled game function with one argument, leaving the caller's registers as
/// they were.
void CallGame(RCtx* ctx, u32 function, u32 arg) {
    u32 regs[16];
    std::copy(std::begin(ctx->r), std::end(ctx->r), regs);
    const u32 flags[4] = {ctx->fn, ctx->fz, ctx->fc, ctx->fv};
    const u32 expect_next = ctx->expect_next;
    ctx->expect_next = 0;
    ctx->r[0] = arg;
    ctx->r[14] = QUEST_START;
    rc_call(ctx, function);
    std::copy(std::begin(regs), std::end(regs), ctx->r);
    ctx->fn = flags[0];
    ctx->fz = flags[1];
    ctx->fc = flags[2];
    ctx->fv = flags[3];
    ctx->expect_next = expect_next;
}

u32 quest_start_held = 0;

/// QuestFlow::startQuest(this).
void StartQuest(RCtx* ctx, RFunc original) {
    const u32 holder = rd32(ctx, QUEST_HOLDER);
    const u32 id = NextQuestId(ctx);
    if (holder && id && quest_start_held < QUEST_HOLD_MAX_FRAMES && QuestLeftOut(ctx, holder, id)) {
        if (quest_start_held++ == 0) {
            LogInfo("quest {}: its file wasn't ready for the quest list; building the list again",
                    id);
        }
        CallGame(ctx, QUEST_LIST_RELEASE, holder);
        rc_hook_return(ctx);
        return;
    }
    if (quest_start_held) {
        LogInfo("quest {}: started after {} more frames{}", id, quest_start_held,
                quest_start_held >= QUEST_HOLD_MAX_FRAMES ? " (gave up)" : "");
        quest_start_held = 0;
    }
    original(ctx);
}

// ── The wait after a quest is complete (docs/research/second-screen.md, "Skipping the wait
// after a quest"). The quest holder's status byte says how the quest stands: 3 and 7 complete
// (0x006a62c8 reads 3, 4 and 7 as complete, 5 and 6 as failed and abandoned). From the moment
// it is complete, the quest area (aQuest, 0x0065c18c) counts down the 20 seconds before the
// return (from the holder's +0xad60, set by 0x006b2de0); when they are over it sets
// sGameControl+0x2f89 and its end sequence (0x0065a378) plays the "Quest Complete" stamp and
// sets the status to 4. So the skip is offered while the status is 3 or 7, until 0x2f89 is
// set (if it wasn't at the start), and for 25 seconds at most: quests that end at once (the
// arena, training) leave the status as it was without a wait.
constexpr u32 QUEST_STATUS = 0xad24;             // u8 in the quest holder
GameAddr GAME_CONTROL{0x00fb6b7c};         // sGameControl*
constexpr u32 GAME_CONTROL_RETURN_DUE = 0x2f89;  // u8: the wait is over
constexpr double SKIP_MOST_SECONDS = 25.0;
bool skip_complete = false;     // last frame: the quest complete
double skip_since = 0;          // when it was
u32 skip_due_at_start = 0;      // GAME_CONTROL_RETURN_DUE then

/// Once a frame (sMhPad::update): whether the game offers the skip now.
void UpdateSkip(RCtx* ctx) {
    const u32 holder = rd32(ctx, QUEST_HOLDER);
    const u32 status = holder ? rd8(ctx, holder + QUEST_STATUS) : 0;
    const bool complete = status == 3 || status == 7;
    const u32 control = rd32(ctx, GAME_CONTROL);
    const u32 due = control ? rd8(ctx, control + GAME_CONTROL_RETURN_DUE) : 0;
    const double now = EmulatedSeconds();
    if (complete && !skip_complete) {
        skip_since = now;
        skip_due_at_start = due;
        skip_polls = 0;
        LogInfo("skip: quest complete (status {}, return {})", status, due ? "due" : "not due");
    }
    skip_complete = complete;
    const bool offered =
        complete && now - skip_since < SKIP_MOST_SECONDS && !(skip_due_at_start == 0 && due != 0);
    if (offered != skip_offered.load(std::memory_order_relaxed)) {
        skip_offered.store(offered, std::memory_order_relaxed);
        if (offered) {
            LogInfo("skip: offered ({} taps the touch screen's button {})",
                    options.skip_button ? PadName(options.skip_button) : "no button", options.skip_panel);
        } else {
            LogInfo("skip: no longer offered after {:.1f} s (status {}, return {}); the game asked about "
                    "button {} {} times",
                    now - skip_since, status, due ? "due" : "not due", options.skip_panel, skip_polls);
        }
        skip_tap = 0;
        skip_tap_direct = false;
        end_hold_since = 0;
        end_hold_fraction.store(0.0f, std::memory_order_relaxed);
        if (end_requested.exchange(false)) {
            P().VoteEndSkip(false);
        }
        end_cut = false;
    }
}

// ── The touch screen during a quest (docs/research/second-screen.md, "The quest's touch
// panels"). While the quest's small touch panels are up, the HUD's panel state machine
// (0x00b9ba38) runs them once a frame through 0x00b92e24; it doesn't while a big panel
// (the full map and the like) covers the touch screen. The panels sit in six slots, two
// columns of three under the touch screen's top bar; a panel takes one slot, or two one
// above the other (the slot below is then marked hidden), or two side by side. The map is
// one shape only, two slots tall. With quest_overlay, the touch screen in the corner of
// the custom layout shows the map alone while the panels are up, and with target_overlay the
// target camera panel in a view of its own beside it.
GameAddr QUEST_PANELS{0x01082cec};  // (getter 0x001287a4)
constexpr u32 PANEL_TYPES = 0x7a;         // u16 per slot
constexpr u32 PANEL_HIDDEN = 0xb1;        // u8: a bit per slot covered by the panel before it
constexpr u32 PANEL_SLOTS = 6;
constexpr u32 PANEL_TYPE_MAP = 6;
constexpr u32 PANEL_TYPE_TARGET = 13;     // one slot only
constexpr u32 PANEL_TYPE_ITEMS = 16;      // the item shortcuts: one slot (type 17 its wide form, the slot and the one
constexpr u32 PANEL_TYPE_ITEMS_WIDE = 17; // beside it, in the left column), second-screen.md's "Panel shapes"
constexpr int SLOT_WIDTH = PANEL_SLOT_WIDTH, SLOT_HEIGHT = PANEL_SLOT_HEIGHT;  // touch-screen pixels
constexpr int SLOTS_TOP = PANEL_SLOTS_TOP;

/// (0.2.0-beta) Whether the player's touch-screen layout has the target camera's panel: the game's own test, type 13 in
/// any of the six slots (0x00b84ee8), which the Target Cam's driver (0x00b94804) asks each frame.
bool TargetPanelInLayout(RCtx* ctx) {
    for (u32 slot = 0; slot < PANEL_SLOTS; ++slot) {
        if (rd16(ctx, QUEST_PANELS + PANEL_TYPES + 2 * slot) == PANEL_TYPE_TARGET) {
            return true;
        }
    }
    return false;
}

bool quest_panels_ran = false;  // this frame
u64 quest_panels_frame = 0;     // the frame they last ran at
int quest_map_slot = -1;        // the map's slot the last time the panels ran, -1 none
int quest_target_slot = -1;     // the target camera's then, -1 none
int map_slot_seen = -1;         // the last slot a quest had the map in (the layout editor's)
int target_slot_seen = -1;      // and the target camera
bool quest_map_drawn = false;   // this frame: the map panel drawn on the touch screen
bool layout_editing = false;    // SetLayoutEditing
QuestOverlayChoice quest_choice;
int applied_map_slot = -1, applied_target_slot = -1;  // what the touch overlay shows
// quick_items (1.0.1.1): the item shortcuts panel, as the map's (the same choice: shown while the small panels are up,
// kept through short breaks and while it is still drawn, gone with the quest menu, a big panel or the quest's end)
int quest_items_slot = -1;      // its slot the last time the panels ran, -1 none
// (0.2.0-beta) The Signal's panel, for the app's «Señal» button (GameState::signal_slot). Its type is not one of those
// the port knows by name (0 none, 1 the camera pad, 6 the map, 13 the target camera, 14 the kick, 16 and 17 the item
// shortcuts): the first panel of a slot of its own that is none of those is taken as it, unless mh4u.ini's signal_panel
// names the type. Each layout's choice goes to the log once.
int quest_signal_slot = -1;
u64 signal_logged = ~0ull;
// (0.2.0-beta, Zax: «considera a todos los monstruos ya que eso se cambia según el monstruo») the Target Cam's monster for
// the app's «Cámara de objetivo» button: its row of the monster table (INFO_KIND), -1 none chosen (LockOnStep, each frame
// of a hunt; GameState::target_kind)
std::atomic<int> target_kind_now{-1};
// (0.2.0-beta, Zax: «que se marque y se desmarque con su mira») and the monster a tap would choose while none is: the
// first of the Target Cam's two found (FreeTargetStep; GameState::target_next_kind), -1 none found yet
std::atomic<int> target_next_kind_now{-1};
bool quest_items_wide = false;  // and in its wide form
bool quest_items_drawn = false; // this frame: drawn on the touch screen
bool items_wide_shown = false;  // the form of the slot items_choice shows
QuestOverlayChoice items_choice;
QuestOverlayChoice app_map_choice;  // (0.2.0-beta: GameState::map_slot, the map the app draws itself)
QuestOverlayChoice touch_items_choice;  // (the same, whatever quick_items says: GameState::touch_items_slot)
bool touch_items_wide = false;
u32 quest_panel_types[PANEL_SLOTS] = {};  // the panels' types the last time they ran, and the slots covered (+0xb1)
u32 quest_panel_hidden = 0;
u64 items_missing_logged = 0;  // (the panels last said to have no item shortcuts panel: once per layout)
u32 last_panel_states = 0xFFFFFFFF;  // trace_panels: the HUD's states last frame

/// Whether the touch screen's layout objects are looked at for the map panel's. While someone
/// talks the HUD isn't updated, so the panels don't run, but the touch screen still shows them.
bool WatchingQuestMap() {
    return quest_map_slot >= 0 && !quest_map_drawn && options.quest_overlay.on &&
           options.touch_overlay.height > 0;
}
/// The same for the item shortcuts panel (quick_items).
bool WatchingQuestItems() {
    return quest_items_slot >= 0 && !quest_items_drawn && options.quick_items;
}

/// A layout object drawn on the touch screen at (x, y) (layout units, which grow to the left
/// and up): every object of a panel sits at its slot's corner.
void NoteTouchScreenObject(float x, float y) {
    const auto at_slot = [x, y](int slot) {
        const int column = slot / 3, row = slot % 3;
        return std::fabs(x + static_cast<float>(SLOT_WIDTH * column)) < 0.5f &&
               std::fabs(y + static_cast<float>(SLOTS_TOP + SLOT_HEIGHT * row)) < 0.5f;
    };
    if (WatchingQuestMap() && at_slot(quest_map_slot)) {
        quest_map_drawn = true;
    }
    if (WatchingQuestItems() && at_slot(quest_items_slot)) {
        quest_items_drawn = true;
    }
}

/// QuestHud::updatePanels(): the quest's small touch panels, once a frame while they are up.
void FreeTargetHold(RCtx* ctx);  // (0.2.0-beta: the Target Cam without its panel, below)

void QuestPanels(RCtx* ctx, RFunc original) {
    original(ctx);
    FreeTargetHold(ctx);
    quest_panels_ran = true;
    quest_panels_frame = frames;
    quest_map_slot = -1;
    quest_target_slot = -1;
    quest_items_slot = -1;
    quest_signal_slot = -1;
    const u32 hidden = rd8(ctx, QUEST_PANELS + PANEL_HIDDEN);
    quest_panel_hidden = hidden;
    for (u32 slot = 0; slot < PANEL_SLOTS; ++slot) {
        quest_panel_types[slot] = rd16(ctx, QUEST_PANELS + PANEL_TYPES + 2 * slot);
        if (hidden >> slot & 1) {
            continue;
        }
        const u32 type = quest_panel_types[slot];
        if (type == PANEL_TYPE_MAP && slot % 3 < 2 && quest_map_slot < 0) {
            quest_map_slot = static_cast<int>(slot);
        } else if (type == PANEL_TYPE_TARGET && quest_target_slot < 0) {
            quest_target_slot = static_cast<int>(slot);
        } else if ((type == PANEL_TYPE_ITEMS || (type == PANEL_TYPE_ITEMS_WIDE && slot < 3)) && quest_items_slot < 0) {
            quest_items_slot = static_cast<int>(slot);
            quest_items_wide = type == PANEL_TYPE_ITEMS_WIDE;
        }
    }
    {
        u64 key = u64{hidden} << 48;
        for (u32 slot = 0; slot < PANEL_SLOTS; ++slot) {
            const u32 type = quest_panel_types[slot];
            key ^= u64{type & 0xff} << (8 * slot);
            if ((hidden >> slot & 1) || quest_signal_slot >= 0) continue;
            const bool below_covered = slot % 3 < 2 && (hidden >> (slot + 1) & 1);  // (a panel two slots tall)
            const bool known = type == 0 || type == 1 || type == PANEL_TYPE_MAP || type == PANEL_TYPE_TARGET || type == 14 ||
                               type == PANEL_TYPE_ITEMS || type == PANEL_TYPE_ITEMS_WIDE;
            if (options.signal_panel != 0 ? type == options.signal_panel : (!known && !below_covered))
                quest_signal_slot = static_cast<int>(slot);
        }
        if (key != signal_logged) {
            signal_logged = key;
            std::string slots;
            for (u32 slot = 0; slot < PANEL_SLOTS; ++slot)
                slots += fmt::format(" {}:{}{}", slot, quest_panel_types[slot], hidden >> slot & 1 ? " (covered)" : "");
            LogInfo("signal: touch panels{}; the app's Signal button taps {}", slots,
                    quest_signal_slot >= 0 ? fmt::format("slot {} (type {}{})", quest_signal_slot, quest_panel_types[quest_signal_slot],
                                                         options.signal_panel ? ", signal_panel" : ", taken as the Signal")
                                           : std::string("nothing: no panel that can be the Signal in this layout"));
        }
    }
    if (quest_map_slot >= 0) {
        map_slot_seen = quest_map_slot;
        target_slot_seen = quest_target_slot;
    }
}

/// (0.2.0-beta 155) For onescreen.cpp: the target camera's and the Signal's panels' slots while the small panels run,
/// and where the HUD's parts put them (as LayoutObjectConstants moves a part's objects).
void PushExtracts() {
    const bool panels_up = quest_panels_frame != 0 && frames - quest_panels_frame <= 2;
    const u32 rows = options.hud_edges ? WideRows() : 0;
    for (int which = 0; which < 2; ++which) {
        const int part = which == 0 ? HUD_LOCK : HUD_SIGNAL;
        const float scale = options.hud_scale[part];
        const float edge = hud_shrink < 1.0f ? (options.hud_edges ? HUD_SIDE[part] * kBaseEdge : 0)  // (0.0.7a, as above)
                         : rows ? HUD_SIDE[part] * (static_cast<float>(rows) - TOP_ROWS) * .5f : 0;
        const float tx = (options.hud_dx[part] + edge + (HudPivot(part, false) - TOP_ROWS * .5f) * (1 - scale)) * hud_shrink;
        const float ty = (options.hud_dy[part] + (HudPivot(part, true) - LCD_COLUMNS * .5f) * (1 - scale)) * hud_shrink;
        const int slot = !panels_up ? -1 : which == 0 ? quest_target_slot : quest_signal_slot;
        OneScreen::SetExtract(which, slot, scale * hud_shrink, tx, ty, (options.hud_hidden >> part & 1) != 0);
    }
}

/// Emulated time in seconds.
double EmulatedSeconds() {
    return P().GameSeconds();
}

/// The map's slot the touch overlay shows, -1 for the whole touch screen.
int ShownMapSlot() {
    if (options.touch_overlay.height <= 0 || !options.quest_overlay.on) {
        return -1;
    }
    if (layout_editing) {
        return map_slot_seen >= 0 ? map_slot_seen : 0;  // the default layout's (Type A)
    }
    return quest_choice.Shown();
}

/// The target camera panel's slot shown beside the map in `map_slot`, -1 none.
int ShownTargetSlot(int map_slot) {
    if (map_slot < 0 || !options.target_overlay.on) {
        return -1;
    }
    const bool stand_in = layout_editing || options.quest_overlay_test >= 0;
    const int seen = layout_editing ? target_slot_seen : quest_target_slot;
    if (seen >= 0 || !stand_in) {
        return seen;
    }
    // the slot of the map's column the map leaves (in the default layout, the target's)
    return map_slot / 3 * 3 + (map_slot % 3 == 0 ? 2 : 0);
}

/// The touch overlay as the options and the quest's panels now say.
void ApplyQuestOverlay(bool force) {
    const int map = ShownMapSlot();
    const int target = ShownTargetSlot(map);
    if (!force && map == applied_map_slot && target == applied_target_slot) {
        return;
    }
    const bool changed = map != applied_map_slot || target != applied_target_slot;
    applied_map_slot = map;
    applied_target_slot = target;
    P().SetScreenOverlay(map < 0 ? options.touch_overlay
                                 : QuestOverlay(options.touch_overlay, map, options.quest_overlay,
                                                target, options.target_overlay));
    if (frames > 0 && P().IsRunning()) {
        // the screen layout is worked out when it changes, so work it out again
        P().RefreshScreenLayout();
    }
    if (!changed || options.touch_overlay.height <= 0) {
        return;
    }
    if (map < 0) {
        LogInfo("touch overlay: the whole touch screen");
    } else if (target < 0) {
        LogInfo("touch overlay: the quest's map (panel slot {})", map);
    } else {
        LogInfo("touch overlay: the quest's map (panel slot {}) and target camera (slot {})", map,
                target);
    }
}

/// Once a frame: the part of the touch screen the touch overlay shows in quests (see
/// QuestOverlayChoice).
void UpdateQuestOverlay(RCtx* ctx) {
    const bool panels = quest_panels_ran;
    const u8 hud = rd8(ctx, QUEST_HUD + HUD_STATE);
    const bool map_drawn = quest_map_drawn && hud == HUD_HUNTING;
    const bool items_drawn = quest_items_drawn && hud == HUD_HUNTING;
    quest_panels_ran = false;
    quest_map_drawn = false;
    quest_items_drawn = false;
    const u8 panel_state = rd8(ctx, QUEST_HUD + HUD_PANEL_STATE);
    {  // (the item shortcuts panel on the touch screen, whatever quick_items says: GameState::touch_items_slot)
        const bool touch_ui_now = hud == HUD_MENU_OPENING || hud == HUD_MENU ||
                                  (hud == HUD_HUNTING && panel_state == PANELS_BIG);
        touch_items_choice.Update(EmulatedSeconds(), panels, quest_items_slot, items_drawn, touch_ui_now);
        if (panels && quest_items_slot >= 0 && touch_items_choice.Shown() == quest_items_slot) touch_items_wide = quest_items_wide;
    }
    if (options.quick_items) {  // (the item shortcuts for the app's main screen: GameState::items_slot)
        const bool touch_ui_now = hud == HUD_MENU_OPENING || hud == HUD_MENU ||
                                  (hud == HUD_HUNTING && panel_state == PANELS_BIG);
        const int was = items_choice.Shown();
        items_choice.Update(EmulatedSeconds(), panels, quest_items_slot, items_drawn, touch_ui_now,
                            quest_map_off ? -1 : QuestOverlayChoice::FREE);
        if (panels && quest_items_slot >= 0 && items_choice.Shown() == quest_items_slot) {
            items_wide_shown = quest_items_wide;  // (the form the player's layout has now)
        }
        if (items_choice.Shown() != was) {
            if (items_choice.Shown() >= 0) items_wide_shown = quest_items_wide;
            if (items_choice.Shown() >= 0) {
                LogInfo("quick items: f{} the item shortcuts (panel slot {}{}) on the main screen",
                        rd32(ctx, FRAMES_SUBMITTED), items_choice.Shown(), items_wide_shown ? ", wide" : "");
            } else {
                LogInfo("quick items: f{} none shown", rd32(ctx, FRAMES_SUBMITTED));
            }
        }
        if (panels && quest_items_slot >= 0) {
            items_missing_logged = 0;
        } else if (panels) {  // (the small panels run without an item shortcuts panel: say what they are, once a layout)
            u64 key = u64{quest_panel_hidden} << 48 | 1;
            for (u32 slot = 0; slot < PANEL_SLOTS; ++slot) key ^= u64{quest_panel_types[slot] & 0xff} << (8 * slot);
            if (key != items_missing_logged) {
                items_missing_logged = key;
                std::string slots;
                for (u32 slot = 0; slot < PANEL_SLOTS; ++slot) {
                    const u32 t = quest_panel_types[slot];
                    slots += fmt::format(" {}:{}{}", slot, t,
                                         quest_panel_hidden >> slot & 1 ? " (covered)"
                                         : t == PANEL_TYPE_MAP          ? " map"
                                         : t == PANEL_TYPE_TARGET       ? " target camera"
                                         : t == 1                       ? " camera pad"
                                         : t == 14                      ? " special attack"
                                                                        : "");
                }
                LogInfo("quick items: f{} this quest's touch panels have no item shortcuts panel (type {} or {}); slots{}",
                        rd32(ctx, FRAMES_SUBMITTED), PANEL_TYPE_ITEMS, PANEL_TYPE_ITEMS_WIDE, slots);
            }
        }
    } else if (items_choice.Shown() >= 0 || items_missing_logged != 0) {  // (off: nothing kept for when it is on again)
        if (items_choice.Shown() >= 0) LogInfo("quick items: f{} off, none shown", rd32(ctx, FRAMES_SUBMITTED));
        items_choice = {};
        items_missing_logged = 0;
    }
    if (options.trace_panels) {
        const u32 states = hud | panel_state << 8 | rd8(ctx, PANEL_MANAGER + PANEL_BUSY) << 16 |
                           (panels ? 1u : 0u) << 24 | (map_drawn ? 1u : 0u) << 25;
        if (states != last_panel_states) {
            LogInfo("panels: at {:.2f} s HUD state {}, panel state {}, panel manager {}, small panels {}, "
                    "map {}, target camera {}",
                    EmulatedSeconds(), hud, panel_state, states >> 16 & 0xFF ? "busy" : "free",
                    panels ? "ran" : "not run", map_drawn ? "drawn" : "not drawn",
                    panels ? fmt::format("in slot {}", quest_target_slot) : std::string("-"));
            last_panel_states = states;
        }
    }
    const bool touch_ui = hud == HUD_MENU_OPENING || hud == HUD_MENU ||
                          (hud == HUD_HUNTING && panel_state == PANELS_BIG);
    // (0.2.0-beta) with no touch screen in a corner, the map is the app's to draw: the same choice as the overlay's
    if (options.touch_overlay.height <= 0 && options.quest_overlay.on) {
        if (app_map_choice.Update(EmulatedSeconds(), panels, quest_map_slot, map_drawn, touch_ui,
                                  quest_map_off ? -1 : QuestOverlayChoice::FREE))
            LogInfo("hud map: the app draws the quest's map {}", app_map_choice.Shown() >= 0
                        ? fmt::format("(touch-panel slot {})", app_map_choice.Shown()) : std::string("no more"));
    } else if (app_map_choice.Shown() >= 0) {
        app_map_choice = {};
    }
    if (!options.quest_overlay.on || options.touch_overlay.height <= 0) {
        return;
    }
    const int forced = quest_map_off                     ? -1
                       : options.quest_overlay_test >= 0 ? options.quest_overlay_test
                                                         : QuestOverlayChoice::FREE;
    quest_choice.Update(EmulatedSeconds(), panels, quest_map_slot, map_drawn, touch_ui, forced);
    ApplyQuestOverlay(false);
}

// ── Screen filters (docs/research/screen-filters.md). The engine's post-processing passes are
// units of uFilter's subclasses that register with sScene; each frame the scene calls their
// render(this, cDraw*) (virtual slot 12), which draws the pass into the scene's target: bloom
// adds a glow made from the bright parts of the picture at a quarter of its resolution, depth
// of field mixes in a blurred quarter-resolution copy by distance, motion blur blends in the
// frames before. A pass turned off returns at once, as if its filter weren't there (the
// community's "bloom off" cheat for MH4G writes a `bx lr` over the start of bloom's render).
// Classes are told apart by their vtable, since some share a render function.
struct ScreenFilter {
    GameAddr vtable;   // USA v1.3.0's (game_addr.h)
    const char* name;  // in the log
    u32 option;        // the FILTER_* bit that turns it off, 0 none
};
ScreenFilter SCREEN_FILTERS[] = {
    {0x00e5e7f4, "bloom", FILTER_BLOOM},
    {0x00e624d0, "motion blur", FILTER_MOTION_BLUR},
    {0x00e5bafc, "depth of field", FILTER_DEPTH_OF_FIELD},
    {0x00e5e844, "bokeh", FILTER_DEPTH_OF_FIELD},
    {0x00e62520, "radial blur", FILTER_RADIAL_BLUR},
    {0x00e6313c, "radial blur (MH)", FILTER_RADIAL_BLUR},
    {0x00e61e08, "multi blur", FILTER_MOTION_BLUR},
    {0x00e5d56c, "haze", FILTER_HAZE},
    {0x00e5ff74, "haze (MH)", FILTER_HAZE},
    {0x00e62f28, "colour correction", 0},
    {0x00e5e970, "colour", 0},
    {0x00e5d474, "fade", 0},
    {0x00e61cbc, "cross-fade", 0},
    {0x00e62480, "image plane", 0},
    {0x00e63ac4, "image plane range", 0},
    {0x00e60ff8, "outline", 0},
    {0x00e611a4, "TV noise", 0},
};
static_assert(std::size(SCREEN_FILTERS) <= 32);
u32 filters_drawn = 0, filters_skipped = 0;  // bits: SCREEN_FILTERS index, since the last log line
u32 filters_logged = 0xFFFFFFFF, skipped_logged = 0xFFFFFFFF;
double filters_since = 0;
// (log.txt, always) Which filters the game has drawn or the port skipped in this place (a village, a quest), said once
// for each place as soon as a new one appears: what the game really uses, for whoever reads a player's log.
u32 filters_seen = 0, filters_seen_skipped = 0, filters_seen_said = 0, filters_seen_skipped_said = 0, filters_seen_lines = 0;
int filters_seen_place = -2;

// uMotionBlurFilter (its properties, registered at 0x003b065c: mVelocityLimite and mVelocityScale, floats, and
// mSampleCount): how long a streak a moving thing leaves, and the longest one. render (0x003b0804) copies both into the
// uniforms of each of its draws, so the bar's factor is in them only while render runs: the game's own values go back
// into its object before the hook returns, and at 50 (the game's own) nothing is written at all.
GameAddr MOTION_BLUR_VTABLE{0x00e624d0};
constexpr u32 MOTION_BLUR_LIMIT = 0x38, MOTION_BLUR_SCALE = 0x3c;
u32 motion_blur_logged = 0;

/// render(this, cDraw*) of a screen filter class.
void FilterRender(RCtx* ctx, RFunc original) {
    const u32 self = ctx->r[0];
    const u32 vtable = rd32(ctx, self);
    for (u32 i = 0; i < std::size(SCREEN_FILTERS); ++i) {
        if (SCREEN_FILTERS[i].vtable != vtable) {
            continue;
        }
        if (SCREEN_FILTERS[i].option & options.filters_off) {
            filters_skipped |= 1u << i;
            filters_seen_skipped |= 1u << i;
            rc_hook_return(ctx);
            return;
        }
        filters_drawn |= 1u << i;
        filters_seen |= 1u << i;
        break;
    }
    const int strength = options.motion_blur_strength;
    if (vtable != MOTION_BLUR_VTABLE || strength == 50) {
        original(ctx);
        return;
    }
    const float limit = ReadF32(ctx, self + MOTION_BLUR_LIMIT), scale = ReadF32(ctx, self + MOTION_BLUR_SCALE);
    if (!std::isfinite(limit) || !std::isfinite(scale)) {  // (not the object this version's addresses describe)
        original(ctx);
        return;
    }
    const float factor = static_cast<float>(strength) / 50.0f;  // (0 none, 1 the game's own, 2 twice as long)
    WriteF32(ctx, self + MOTION_BLUR_LIMIT, limit * factor);
    WriteF32(ctx, self + MOTION_BLUR_SCALE, scale * factor);
    original(ctx);
    WriteF32(ctx, self + MOTION_BLUR_LIMIT, limit);
    WriteF32(ctx, self + MOTION_BLUR_SCALE, scale);
    if (motion_blur_logged != static_cast<u32>(strength) + 1) {
        motion_blur_logged = static_cast<u32>(strength) + 1;
        LogInfo("motion blur: drawn at {}% of the game's own length (its velocity scale {:.4f} and limit {:.4f}, times {:.2f})",
                strength * 2, scale, limit, factor);
    }
}

std::string FilterNames(u32 bits) {
    std::string names;
    for (u32 i = 0; i < std::size(SCREEN_FILTERS); ++i) {
        if (bits >> i & 1) {
            names += (names.empty() ? "" : ", ") + std::string(SCREEN_FILTERS[i].name);
        }
    }
    return names.empty() ? "none" : names;
}

// ── Effects (1.0's S27: an option to turn the particles and effects off; players who turn it off lose the
// effects that warn of an attack too, the owner's call). The engine's effects are units of a few classes (the DTI
// table, config/mt_classes.tsv: uEffect and its subclasses uMhEffect, uMhStageEft, uCameraEffect, and uSimpleEffect,
// uMhSimpleEffect), each drawn by the scene through render(this, cDraw*), virtual slot 12 (+0x30), as the screen filters
// are; their particles (cParticleGenerator*) are drawn from there. Off, that slot of each class's vtable points at
// uFilter's empty render (`bx lr`, 0x00627bd8): the effects still play (their sounds, timing and what they do to the
// game), nothing of them is drawn. The game's code reads the slot from memory at every call, so the change applies at
// once, and On writes the original back. A vtable that holds neither value (another version or region of the game) is
// left alone and logged once. The vtables were found as the filters' (screen-filters.md: slot 5 of a class's vtable is
// its getDTI), USA v1.3.0.
struct EffectClass {
    GameAddr vtable;   // USA v1.3.0's (game_addr.h), as the screen filters'
    GameAddr render;   // its slot 12, as the game has it
    const char* name;  // in the log
};
GameAddr EMPTY_RENDER{0x00627bd8};  // uFilter::render: bx lr
EffectClass EFFECT_CLASSES[] = {
    {0x00e6b990, 0x00affcb4, "uEffect"},
    {0x00e6d12c, 0x00affcb4, "uMhEffect"},
    {0x00e5d8dc, 0x00affcb4, "uMhStageEft"},
    {0x00e5f5e8, 0x00affcb0, "uCameraEffect"},
    {0x00e60168, 0x00339890, "uSimpleEffect"},
    {0x00e618fc, 0x00339890, "uMhSimpleEffect"},
};
int effects_applied = -1;  // (the state written: 1 drawn, 0 left out, -1 not yet)
bool effects_unknown = false;

void EffectsApply(RCtx* ctx) {
    const int want = options.effects ? 1 : 0;
    if (want == effects_applied || effects_unknown) {
        return;
    }
    for (const EffectClass& e : EFFECT_CLASSES) {
        const u32 slot = rd32(ctx, e.vtable + 0x30);
        if (slot != e.render && slot != EMPTY_RENDER) {
            effects_unknown = true;
            LogInfo("effects: {}'s vtable {:08x} holds {:08x} where {:08x} was expected (another version of the game): "
                    "the Effects option does nothing", e.name, u32{e.vtable}, slot, u32{e.render});
            return;
        }
    }
    for (const EffectClass& e : EFFECT_CLASSES) {
        wr32(ctx, e.vtable + 0x30, want ? u32{e.render} : u32{EMPTY_RENDER});
    }
    LogInfo("effects: the game's particle effects {} ({} classes)", want ? "drawn" : "left out", std::size(EFFECT_CLASSES));
    effects_applied = want;
}

// false for a library of another version made without its addresses (EUR v1.1.0 made before 1.0): the vtables EffectsApply
// checks (at the first frame, before single-screen mode's step) don't hold what the port's addresses say, so
// single-screen mode, which calls two of the game's functions, stays off
bool GameFunctionsKnown() { return !effects_unknown; }

/// Once a frame with trace_filters: the filters drawn and skipped over the last second, logged
/// when they change (a filter can draw every other frame, so a frame alone says too little).
void TraceFilters() {
    const double now = EmulatedSeconds();
    if (now - filters_since < 1.0) {
        return;
    }
    if (filters_drawn != filters_logged || filters_skipped != skipped_logged) {
        LogInfo("screen filters at {:.1f} s: {}{}", now, FilterNames(filters_drawn),
                filters_skipped ? " (skipped: " + FilterNames(filters_skipped) + ")" : "");
        filters_logged = filters_drawn;
        skipped_logged = filters_skipped;
    }
    filters_drawn = filters_skipped = 0;
    filters_since = now;
}

// ── The mouse turns the camera (docs/research/camera.md) ──
//
// sMhCamera::turnByInput (0x00bfcfd8; this, input, invert flags) turns the camera's input
// angles by the camera buttons' bits (D-pad, C-stick, the touch screen's camera pad): the
// pitch at input+8 and the yaw at input+0xc, u16 angles (0x10000 = a turn), the pitch kept
// within +-0x3f00. The quest camera (sMhCamera::updatePlayerCamera 0x00c0095c) then eases its
// rig (sMhCamera+0xe40: pitch +0x80/+0x88, yaw +0x84/+0x8c) toward them. The hook adds the
// mouse's turn after the original: to the input angles, and for the main camera
// (input = sMhCamera+0xe80) to the rig as well, so that the turn shows in the same frame
// instead of being eased in.
constexpr u32 CAMERA_INPUT_MAIN = 0xe80;   // sMhCamera: the player camera's input angles
constexpr u32 CAMERA_RIG = 0xe40;          // sMhCamera: its rig
constexpr u32 INPUT_PITCH = 0x08, INPUT_YAW = 0x0c;
constexpr u32 RIG_PITCH = 0x80, RIG_PITCH_NOW = 0x88, RIG_YAW = 0x84, RIG_YAW_NOW = 0x8c;
constexpr int PITCH_LIMIT = 0x3f00;        // the game's own limit, either way
// "camera left" (pad action 0x0800, input bit 6) adds to the yaw, "camera up" (0x2000, bit 2)
// to the pitch: the mouse to the right turns the other way, the mouse up as "camera up"
constexpr float YAW_SIGN = -1.0f, PITCH_SIGN = 1.0f;
constexpr float UNITS_PER_DEGREE = 65536.0f / 360.0f;

std::atomic<double> camera_turn_yaw{0.0}, camera_turn_pitch{0.0};  // degrees not taken yet
std::atomic<s64> camera_hook_ran_at{0};    // steady-clock ns of its last run
std::atomic<s64> town_camera_at{0};        // (prueba 422) steady-clock ns the town's camera last took the drag
constexpr float kTownPitchSign = -1.0f;     // (prueba 422: a drag up lifts the view)
float camera_rest_yaw = 0.0f, camera_rest_pitch = 0.0f;  // angle units' fractions left over

s64 SteadyNs() {
    return std::chrono::duration_cast<std::chrono::nanoseconds>(
               std::chrono::steady_clock::now().time_since_epoch())
        .count();
}

u32 AddPitch(u32 pitch, int delta) {
    const int now = static_cast<s16>(static_cast<u16>(pitch));
    return static_cast<u16>(std::clamp(now + delta, -PITCH_LIMIT, PITCH_LIMIT));
}

// ── The game's state for the app's touch controls (docs/research/game-state.md) ──
//
// Worked out once a frame, after the main loop's frame, from the game's own objects: the area on
// top of sArea's list says where the game is (scene-observable.md); in a town the lobby's
// controller (cLbMain) has a byte that is set while a menu, a talk or the World Map has the
// buttons; in a quest the hunter is sPlayer's unit for this console's player number, a class per
// weapon, and the quest's START menu is the quest HUD's state. Every pointer is checked for the
// heap and every object for its class before a field of it is read, so another version of the
// game, or a moment between areas, reads as "not known" (-1).
constexpr u32 AREA_COUNT = 0x3818, AREA_TABLE = 0x3820;  // sArea: the areas alive, topmost last
constexpr u32 VT_AINIT = 0x00e64d94, VT_AGAMESYS = 0x00e6c100, VT_ADEMO = 0x00e64d5c,
              VT_ANEWGAME = 0x00e6c138, VT_ACONTINUE = 0x00e6c778, VT_AVILLAGE = 0x00e6c170,
              VT_AQUEST = 0x00e655c8, VT_AARENA = 0x00e650bc;  // USA v1.3.0's (UpdateGameState switches on
              // UsaAddress of the scene's vtable); the areas' classes (their vtables)
GameAddr LOBBY{0x00edbe90};          // cLbMain*: the towns' controller (null in quests)
GameAddr VT_CLBMAIN{0x00e6b544};
constexpr u32 LOBBY_BUSY = 0x225;          // u8: 1 while a menu, a talk or the map has the buttons
constexpr u32 LOBBY_PANEL = 0x172d5;       // u8: the touch screen's page (GameState::town_panel)
GameAddr SPLAYER{0x00fb83e8};        // sPlayer*
constexpr u32 SPLAYER_UNITS = 0xa98;       // uPlayer*[4], by player number
constexpr u32 GAME_CONTROL_PLAYER = 0x2f;  // s8: this console's player number
constexpr u32 GAME_CONTROL_NO_UNITS = 0x5a;  // u8: 1 where sPlayer has no units (the towns)
// The game's own "is a menu open" (0x005e7144, asked by the touch panels and the quest HUD): the START
// menu's byte, four window bits beside it, and in a town or a quest a byte of the quest HUD's
GameAddr GAME_MENU{0x0108b9bc};      // (its getter 0x0012580c)
constexpr u32 GAME_MENU_OPEN = 0x04;       // u8: the START menu is up (in towns and quests alike)
constexpr u32 GAME_MENU_WINDOWS = 0x1e;    // u16: bits 0-3
GameAddr HUD_MENU_PANEL{0x01083858}; // u8 (0x00b89288 reads it)
constexpr u32 GAME_CONTROL_MODE = 0x2b;    // u8: 1 a quest, 2 a town, 3 the Arena's equipment
// Whether the weapon is out: a byte of the hunter's state object ([hunter+0xe30], the one camera.md
// calls its input object), which the hunter's virtual 50 (0x00b2a598) sets and 0x00b084d0 tests for 1
// (123 callers; the touch screen's kick is refused with it)
constexpr u32 HUNTER_STATE = 0xe30;
constexpr u32 HUNTER_ACTION = 0x244;       // u16: the hunter's action (its virtual 33)
constexpr u32 STATE_WEAPON_OUT = 0x6f9;    // u8: 1 out, 0 sheathed
// The hunter's class, uWeapon00..14 in the game's weapon numbers (no 05 and 06): the vtables, from
// each class's getDTI (virtual 5) in config/mt_classes.tsv. 4 is both bowguns, 10 the bow.
GameAddr WEAPON_VTABLES[15] = {0x00e6edbc, 0x00e6ef2c, 0x00e6f09c, 0x00e6f20c, 0x00e6f37c, 0, 0,
                                    0x00e6f4ec, 0x00e6f65c, 0x00e6f7cc, 0x00e6f93c, 0x00e6faac,
                                    0x00e6fc1c, 0x00e6fd8c, 0x00e6fefc};
constexpr int WEAPON_BOWGUN = 4, WEAPON_BOW = 10;
// The HUD's parts (HUD_OBJECTS above): each is drawn while it is on the top screen, where the game draws it (its boxes)
// moved by the hooks (hud_edges, the player's offset), in the HUD's 400 pixels centred in a wider picture.
constexpr u64 HUD_PART_FRAMES = 3;         // drawn within this many frames: shown

std::mutex game_state_mutex;
// (171) the start is the front end before the game's first frame says so (UpdateGameState)
GameState FreshGameState() {
    GameState s;
    s.front_end = 1;
    return s;
}
GameState game_state = FreshGameState();   // CurrentGameState(), under the mutex
GameState game_state_logged;               // trace_state: the last state logged

/// Once a frame: the screen filters the game has drawn (or the options skipped) since the hunter came to this place, said
/// once a second at most and only when one more has shown up; a handful of lines in a session's log.
void FiltersCensus() {
    const int place = game_state.place;
    if (place != filters_seen_place) {
        filters_seen_place = place;
        filters_seen = filters_seen_skipped = filters_seen_said = filters_seen_skipped_said = 0;
        return;
    }
    if (frames % 60 != 0 || filters_seen_lines >= 24 ||
        (filters_seen == filters_seen_said && filters_seen_skipped == filters_seen_skipped_said)) {
        return;
    }
    ++filters_seen_lines;
    filters_seen_said = filters_seen;
    filters_seen_skipped_said = filters_seen_skipped;
    LogInfo("screen filters {}: the game has drawn {}{}",
            place == GameState::PLACE_QUEST ? "in a quest" : place == GameState::PLACE_TOWN ? "in a town" : "elsewhere",
            FilterNames(filters_seen),
            filters_seen_skipped ? "; skipped as the options say: " + FilterNames(filters_seen_skipped) : "");
}
u64 hud_drawn_at[HUD_PART_COUNT] = {};     // frames when each part was last drawn (0 never)
u64 hud_object_drawn_at[HUD_OBJECT_COUNT] = {};  // the same for each object
u64& item_bar_drawn_at = hud_drawn_at[HUD_ITEMS];
constexpr u64 ITEM_BAR_FRAMES = HUD_PART_FRAMES;

void NoteHudObject(int object) {
    hud_object_drawn_at[object] = frames;
    hud_drawn_at[HUD_OBJECTS[object].part] = frames;
}

// (log.txt, 0.4.32) In a hunt, once it has gone on for two seconds and again whenever it changes: what the quest's touch
// panels hold, and which of the game's own parts it draws on the top screen: its map (the game leaves it out while
// the map is one of the touch screen's panels) and the target camera's icon. For a map and the target camera on the
// main screen with the lower screen hidden: what a player's quest really has. A dozen lines a session at most.
u64 quest_map_report_key = ~u64{0};
u32 quest_map_reports = 0;
u64 quest_hunting_since = 0;

void QuestMapReport(RCtx* ctx) {
    const bool hunting = quest_hud_visible && rd8(ctx, QUEST_HUD + HUD_STATE) == HUD_HUNTING;
    if (!hunting) {
        quest_hunting_since = 0;
        return;
    }
    if (quest_hunting_since == 0) quest_hunting_since = frames;
    if (frames - quest_hunting_since < 60 || frames % 30 != 0 || quest_map_reports >= 12) return;
    const auto shown = [](int part) { return hud_drawn_at[part] != 0 && frames - hud_drawn_at[part] <= 30; };
    const bool map_top = shown(HUD_MAP), target_top = shown(HUD_TARGET);
    u64 key = (map_top ? 1u : 0u) | (target_top ? 2u : 0u) | u64{quest_panel_hidden & 0x3f} << 2 |
              (quest_map_off.load(std::memory_order_relaxed) ? 1u << 8 : 0u);
    for (u32 slot = 0; slot < PANEL_SLOTS; ++slot) key ^= u64{quest_panel_types[slot] & 0xff} << (8 * slot + 9);
    if (key == quest_map_report_key) return;
    quest_map_report_key = key;
    ++quest_map_reports;
    std::string slots;
    for (u32 slot = 0; slot < PANEL_SLOTS; ++slot) {
        const u32 t = quest_panel_types[slot];
        slots += fmt::format(" {}:{}{}", slot, t,
                             quest_panel_hidden >> slot & 1 ? " (covered)"
                             : t == PANEL_TYPE_MAP          ? " map"
                             : t == PANEL_TYPE_TARGET       ? " target camera"
                             : t == PANEL_TYPE_ITEMS || t == PANEL_TYPE_ITEMS_WIDE ? " items"
                                                            : "");
    }
    LogInfo("quest map: f{} touch panels{}; on the top screen the game draws its map: {}, the target camera's icon: {}{}",
            rd32(ctx, FRAMES_SUBMITTED), slots, map_top ? "yes" : "no", target_top ? "yes" : "no",
            quest_map_off.load(std::memory_order_relaxed) ? " (the map panel turned off: the whole touch screen)" : "");
}

/// A pointer to a game object in the application heap (or 0).
bool HeapPointer(u32 p) {
    return p >= 0x08000000 && p < 0x10000000 && (p & 3) == 0;
}

/// The local hunter's unit in a quest, or 0: sPlayer's unit for this console's player number, as
/// sPlayer::getPlayer (0x00af9a60) gives it, if its class is one of the weapons'.
u32 LocalHunter(RCtx* ctx, int* weapon) {
    const u32 control = rd32(ctx, GAME_CONTROL);
    const u32 players = rd32(ctx, SPLAYER);
    if (!HeapPointer(control) || !HeapPointer(players) || rd8(ctx, control + GAME_CONTROL_NO_UNITS) == 1) {
        return 0;
    }
    const s8 number = static_cast<s8>(rd8(ctx, control + GAME_CONTROL_PLAYER));
    if (number < 0 || number > 3) {
        return 0;
    }
    const u32 hunter = rd32(ctx, players + SPLAYER_UNITS + 4 * static_cast<u32>(number));
    if (!HeapPointer(hunter)) {
        return 0;
    }
    const u32 vtable = rd32(ctx, hunter);
    for (int i = 0; i < 15; ++i) {
        if (WEAPON_VTABLES[i] != 0 && WEAPON_VTABLES[i] == vtable) {
            *weapon = i;
            return hunter;
        }
    }
    return 0;
}

// (0.2.0-beta, Project Zax) trace_weapon / MH4U_TRACE_WEAPON: what changes in the hunter's own object as he fights, to
// find where the game keeps each weapon's state (the charge's level, the demon mode, the phials, the ammunition...) for
// the touch controls' «Botones vivos». Every frame the object is compared with the frame before; a word that changes is
// logged with its place and its two values, but only a byte's first few changes: what moves all the time (his place,
// his timers) goes quiet at once, and what changes now and then (a mode, a level, a count) stays in sight. Off unless
// asked for: it reads 48 KB of the game's memory a frame and writes nothing to it.
constexpr u32 PROBE_FROM = 0x100, PROBE_BYTES = 0xc000, PROBE_CHANGES = 6, PROBE_LINES = 24;
std::vector<u8> probe_before, probe_count;
u32 probe_hunter = 0;
int probe_weapon = -2;

void WeaponProbe(RCtx* ctx, u32 hunter, int weapon, u32 action) {
    if (hunter + PROBE_FROM + PROBE_BYTES >= 0x10000000) return;
    if (hunter != probe_hunter || weapon != probe_weapon || probe_before.size() != PROBE_BYTES) {
        probe_hunter = hunter;
        probe_weapon = weapon;
        probe_before.assign(PROBE_BYTES, 0);
        probe_count.assign(PROBE_BYTES, 0);
        for (u32 i = 0; i < PROBE_BYTES; ++i) probe_before[i] = rd8(ctx, hunter + PROBE_FROM + i);
        LogInfo("weapon probe: hunter {:08X}, weapon {}, from +{:X}, {} bytes", hunter, weapon, PROBE_FROM, PROBE_BYTES);
        return;
    }
    u32 lines = 0;
    for (u32 word = 0; word < PROBE_BYTES; word += 4) {
        u32 was = 0, is = 0;
        bool changed = false, said = false;
        for (u32 b = 0; b < 4; ++b) {
            const u8 now = rd8(ctx, hunter + PROBE_FROM + word + b);
            const u8 before = probe_before[word + b];
            was |= u32{before} << (8 * b);
            is |= u32{now} << (8 * b);
            if (now == before) continue;
            changed = true;
            if (probe_count[word + b] < PROBE_CHANGES) {
                ++probe_count[word + b];
                said = true;
            }
            probe_before[word + b] = now;
        }
        if (changed && said && lines < PROBE_LINES) {
            LogInfo("weapon probe: f{} w{} act {:04X} +{:04X}: {:08X} -> {:08X}", frames, weapon, action,
                    PROBE_FROM + word, was, is);
            ++lines;
        }
    }
}

/// 1 the hunter's weapon is out, 0 sheathed, -1 not known.
int WeaponOut(RCtx* ctx, u32 hunter) {
    const u32 state = rd32(ctx, hunter + HUNTER_STATE);
    if (!HeapPointer(state)) {
        return -1;
    }
    const u8 out = rd8(ctx, state + STATE_WEAPON_OUT);
    return out <= 1 ? out : -1;
}

/// The game's own answer to "is a menu open" (0x005e7144).
bool GameMenuOpen(RCtx* ctx) {
    if (rd8(ctx, GAME_MENU + GAME_MENU_OPEN) != 0 || (rd16(ctx, GAME_MENU + GAME_MENU_WINDOWS) & 0xf) != 0) {
        return true;
    }
    const u32 control = rd32(ctx, GAME_CONTROL);
    const u8 mode = HeapPointer(control) ? rd8(ctx, control + GAME_CONTROL_MODE) : 0;
    return (mode == 1 || mode == 2) && rd8(ctx, HUD_MENU_PANEL) != 0;
}

// The game's Bow Controls: a byte of its options (option n is the byte sGameControl+0x64+n, as 0x002b02fc reads it; the
// bow's code asks option 0x14, 0x00cb40b0 and others), 1: R draws and shoots and X raises the aiming mode, 0: X draws and
// shoots and R aims. Seen on the PC runner with the hunter's actions (trace_state = actions; the test save has 1, and so
// had the RG406V's in 1.0's tests: "R pressed, 0569 until it is let go" was the draw).
constexpr u32 GAME_OPTION_BOW_CONTROLS = 0x64 + 0x14;
bool BowControlsR(RCtx* ctx) {
    const u32 control = rd32(ctx, GAME_CONTROL);
    return HeapPointer(control) && rd8(ctx, control + GAME_OPTION_BOW_CONTROLS) == 1;
}

/// Calls a game function with up to four arguments, the caller's registers and flags kept; returns its r0.
u32 CallGame(RCtx* ctx, u32 function, std::initializer_list<u32> args) {
    u32 regs[16];
    std::copy(std::begin(ctx->r), std::end(ctx->r), regs);
    const u32 flags[4] = {ctx->fn, ctx->fz, ctx->fc, ctx->fv};
    const u32 expect_next = ctx->expect_next;
    ctx->expect_next = 0;
    int i = 0;
    for (const u32 a : args) {
        ctx->r[i++] = a;
    }
    ctx->r[14] = function;  // (any address: the call ends when the function returns)
    rc_call(ctx, function);
    const u32 result = ctx->r[0];
    std::copy(std::begin(regs), std::end(regs), ctx->r);
    ctx->fn = flags[0];
    ctx->fz = flags[1];
    ctx->fc = flags[2];
    ctx->fv = flags[3];
    ctx->expect_next = expect_next;
    return result;
}

// ── The item bar by touch (the app's swipe on the bar) ──
//
// The hunter's item-bar handler (0x00b15394, from the player's update) turns the bar while L is held and Y or A is
// pressed: it plays sound 7, takes the next pouch slot that holds an item from 0x00b31fa4(hunter, slot, 0 the next
// slot up, A's way, the bar's right / 1 down, Y's, its left) into the selected slot of the hunter's item info
// ([hunter+0xa29c]+0x584) and sets bit 1 (A) or 2 (Y) of +0x589, the bar's turn. The pouch's slots 0-23 hold items,
// 44 is the bar's empty place, "(No Item)", between the last and the first. The touch screen's swipe on the bar
// (0x00ba6b38) takes the same step without L: the strip follows the finger (a swipe to the right brings the item on
// the left, Y's way). The app's swipe takes it here, after the game's frame, one step a frame, under the handler's own
// conditions (the hunter is this console's, not in the states the handler closes the bar in, the quest not ending):
// L is not pressed, so the camera is not turned behind the hunter at each step, as the buttons' way did.
constexpr u32 HUNTER_ITEMS = 0xa29c;        // the hunter's item info*
constexpr u32 ITEMS_SLOT = 0x584;           // u16: the selected pouch slot
constexpr u32 ITEMS_TURN = 0x589;           // u8: bit 1 turned left, bit 2 right (the bar's animation)
GameAddr FN_ITEM_NEXT{0x00b31fa4};    // (hunter, slot, 0 left / 1 right): the next slot with an item
GameAddr FN_IS_LOCAL{0x00d04f6c};     // (hunter): nonzero for this console's hunter
GameAddr FN_PLAY_SOUND{0x00312928};   // (the sound manager, sound)
GameAddr SOUND_MANAGER{0x00fccd6c};   // its pointer
constexpr u32 SOUND_ITEM_TURN = 7;
GameAddr FN_HOLDER_ASK{0x006b3fe0};   // (holder, 5): nonzero, no item now
GameAddr FN_HOLDER_ENDING{0x006b3c84};  // (holder): nonzero, no item now
constexpr u32 STATE_MODE = 0x371;           // u8 of the hunter's state object: 8 and 9, and 6 with
constexpr u32 STATE_MODE_ACTION = 0x372;    //   u16 0x1a here, close the bar; 0 with 0x78 or 0x79 too
constexpr s64 ITEM_STEP_KEEP = 600'000'000; // ns a step the hunter can't take now waits (a swing, a roll)
std::atomic<int> item_steps_asked{0};       // ScrollItemBar: steps not taken yet, > 0 to the right
std::atomic<s64> item_steps_at{0};          // steady ns of the last
int item_test_steps = 0;                    // the item_step option (tests)

/// Whether the hunter's item-bar handler would let the hunter pick an item now.
bool ItemSelectAllowed(RCtx* ctx, u32 hunter) {
    const u32 state = rd32(ctx, hunter + HUNTER_STATE);
    const u32 holder = rd32(ctx, QUEST_HOLDER);
    if (!HeapPointer(state) || !HeapPointer(holder) || CallGame(ctx, FN_IS_LOCAL, {hunter}) == 0) {
        return false;
    }
    const u8 mode = rd8(ctx, state + STATE_MODE);
    const u16 action = rd16(ctx, state + STATE_MODE_ACTION);
    if (mode == 8 || mode == 9 || (mode == 6 && action == 0x1a) || (mode == 0 && (action == 0x78 || action == 0x79))) {
        return false;
    }
    return CallGame(ctx, FN_HOLDER_ASK, {holder, 5}) == 0 && CallGame(ctx, FN_HOLDER_ENDING, {holder}) == 0;
}

// The bar open, as while L is held (its neighbours shown): the handler opens it when L is held or when bit 20 of the
// item info's +0xec is set, and closes it (sound 2) when neither is. HoldItemBarOpen sets the bit from sMhPad's update,
// before the player's, for as long as the app's finger holds the bar.
constexpr u32 ITEMS_FLAGS = 0xec;
constexpr u32 ITEMS_FLAG_OPEN = 0x100000;
std::atomic<bool> item_open_asked{false};   // HoldItemBarOpen
u32 item_open_set = 0;                      // the item info whose bit the hooks set, 0 none

void ItemBarHold(RCtx* ctx) {
    const bool asked = item_open_asked.load(std::memory_order_relaxed);
    if (!asked && item_open_set == 0) {
        return;
    }
    int weapon = -1;
    const u32 hunter = asked ? LocalHunter(ctx, &weapon) : 0;
    const u32 items = hunter ? rd32(ctx, hunter + HUNTER_ITEMS) : 0;
    if (item_open_set != 0 && item_open_set != items) {
        // (let go, or another hunter's info now: the bit the hooks set goes, if that info is still a hunter's)
        if (HeapPointer(item_open_set)) {
            wr32(ctx, item_open_set + ITEMS_FLAGS, rd32(ctx, item_open_set + ITEMS_FLAGS) & ~ITEMS_FLAG_OPEN);
        }
        item_open_set = 0;
    }
    if (asked && HeapPointer(items)) {
        wr32(ctx, items + ITEMS_FLAGS, rd32(ctx, items + ITEMS_FLAGS) | ITEMS_FLAG_OPEN);
        item_open_set = items;
    }
}

/// Once a frame (Frame, after the original): one step of the item bar the app asked for, if the hunter can take it.
void ItemBarStep(RCtx* ctx) {
    if (item_test_steps != 0) {
        item_steps_asked += item_test_steps;
        item_steps_at = SteadyNs();
        item_test_steps = 0;
    }
    const int asked = item_steps_asked.load(std::memory_order_relaxed);
    if (asked == 0) {
        return;
    }
    const bool old = SteadyNs() - item_steps_at.load(std::memory_order_relaxed) > ITEM_STEP_KEEP;
    int weapon = -1;
    const u32 hunter = LocalHunter(ctx, &weapon);
    const u32 items = hunter ? rd32(ctx, hunter + HUNTER_ITEMS) : 0;
    const bool bar = item_bar_drawn_at != 0 && frames - item_bar_drawn_at <= ITEM_BAR_FRAMES;
    if (!HeapPointer(items) || !bar || GameMenuOpen(ctx) || !ItemSelectAllowed(ctx, hunter)) {
        if (old) {
            item_steps_asked = 0;  // (not now: dropped once it has waited a moment)
        }
        return;
    }
    const int dir = asked > 0 ? 1 : -1;
    item_steps_asked.fetch_sub(dir, std::memory_order_relaxed);
    const u32 slot = rd16(ctx, items + ITEMS_SLOT);
    // (to the right, A's way: the next slot up, 0x00b31fa4's 0, the turn's bit 1; to the left, Y's: 1, bit 2)
    const u32 next = CallGame(ctx, FN_ITEM_NEXT, {hunter, slot, dir > 0 ? 0u : 1u}) & 0xffff;
    wr16(ctx, items + ITEMS_SLOT, static_cast<u16>(next));
    wr8(ctx, items + ITEMS_TURN, static_cast<u8>(rd8(ctx, items + ITEMS_TURN) | (dir > 0 ? 2 : 4)));
    if (const u32 sound = rd32(ctx, SOUND_MANAGER); sound != 0) {
        CallGame(ctx, FN_PLAY_SOUND, {sound, SOUND_ITEM_TURN});
    }
    if (options.trace_state) {
        LogInfo("item bar: frame {} slot {} -> {} ({})", frames, slot, next, dir > 0 ? "right" : "left");
    }
}

// ── Comforts after jM5557's MH4U QOL mods (github.com/jM5557/MH4U-QOL-Cheats; their "USA v1.1" is this v1.3.0's code) ──
//
// Their code patches change the game's code, which this port runs translated ahead of time: a patch like theirs needs a
// code library made again with it. These do the same from the hooks instead, each behind its option (off unless set),
// with the same tests and the same game calls as their patches. Their patches run inside the hunter's update (at
// 0x00b14a44 and in the input copy at 0x00b1ceec); these run at the end of sMhPad's update, which comes before the
// hunter's in each frame, so the hunter's update sees what they did that same frame.
constexpr u32 SMHPAD_PRESSED = 0x94;           // u32: the buttons pressed this frame (SPAD_HELD's bits)
constexpr u32 SMHPAD_COMMANDS = 0x30c;         // u16: the game's commands held; +4 those pressed this frame (the hunter's
constexpr u32 SMHPAD_COMMANDS_PRESSED = 0x310; //   input takes both from here: 0x00b1ce88)
constexpr u32 SMHPAD_STICK = 0xff0000;         // the held word's circle pad directions
constexpr u32 SMHPAD_FACE_BUTTONS = 0xf000;    // A, B, X and Y
constexpr u32 STATE_REST_MODE = 0x370;         // u8 of the hunter's state object: the mode its actions go back to
constexpr u16 ACTION_NEUTRAL = 0x00, ACTION_NEUTRAL_MOVING = 0x18;  // (mode 0: standing, and walking)
constexpr u16 ACTION_FLEX = 0x57;              // (mode 0) the flex after a drink
constexpr u16 ACTION_SHARPEN = 0x5a;           // (mode 0) sharpening with a whetstone
GameAddr FN_SET_ACTION{0x00b1d764};      // (hunter, mode, 4, 0; a fifth argument on the stack, 0): the mode's
                                               // neutral action, as their patches end the flex or the sharpening
GameAddr FN_FACE_STICK{0x00b3d0d8};      // (hunter): turn to the circle pad (their patch, when it is pushed)
GameAddr FN_AFTER_SET_ACTION{0x00b67070};  // (hunter): their patch's call after FN_SET_ACTION
GameAddr FN_ROLL_REFUSED{0x00b185c8};    // (hunter): nonzero where the hunter can't roll now
GameAddr FN_ROLL{0x00b0d734};            // (hunter): the roll
// The gathering actions (mode 0): carving, gathering, mining and catching bugs (their patch's table of actions)
constexpr u16 GATHER_ACTIONS[] = {0x4d, 0x4e, 0x51, 0x52, 0x53, 0x54, 0x8f, 0x90, 0x94, 0x95, 0x96, 0xa7, 0xa8, 0xa9, 0xaa, 0xab, 0xac};
bool qol_gathering = false;     // the hunter was gathering with a button held (their patch's first flag)
bool qol_gather_again = false;  // a held button was taken as a press after a gathering (their second flag)
u8 qol_gather_rest_mode = 0;    // the rest mode while it gathered (their third byte)
bool qol_rewards_logged = false;

/// A game call with a fifth argument: four in registers and one in a word of stack below the caller's (the stack
/// pointer put back afterwards).
u32 CallGame5(RCtx* ctx, u32 function, std::initializer_list<u32> args, u32 fifth) {
    const u32 sp = ctx->r[13];
    ctx->r[13] = sp - 8;
    wr32(ctx, sp - 8, fifth);
    const u32 result = CallGame(ctx, function, args);
    ctx->r[13] = sp;
    return result;
}

bool GatherAction(u16 action) {
    return std::find(std::begin(GATHER_ACTIONS), std::end(GATHER_ACTIONS), action) != std::end(GATHER_ACTIONS);
}

/// "Hold A to Carve, Gather, Mine, Catch Bugs": while a gathering action runs, and the frame it ends, the commands held
/// count as pressed, so a held A starts the next one at once; if that press started anything but a gathering or the
/// neutral actions, the next frame sends the hunter back to its neutral action (both as their patch does).
void QolHoldGather(RCtx* ctx, u32 pad, u32 hunter, u32 state) {
    const u8 mode = rd8(ctx, state + STATE_MODE);
    const u16 action = rd16(ctx, state + STATE_MODE_ACTION);
    if (qol_gather_again) {
        qol_gather_again = false;
        if (mode != 0 || (action != ACTION_NEUTRAL && action != ACTION_NEUTRAL_MOVING && !GatherAction(action))) {
            qol_gathering = false;
            CallGame5(ctx, FN_SET_ACTION, {hunter, qol_gather_rest_mode, 4, 0}, 0);
            if (options.trace_dev) LogInfo("qol: the held button started action {:02X} mode {}, not a gathering: back to neutral", action, mode);
            return;
        }
    }
    const u16 held = rd16(ctx, pad + SMHPAD_COMMANDS);
    if ((held & 0x3fc) == 0 || mode != 0) {
        qol_gathering = false;
        return;
    }
    if (action == ACTION_NEUTRAL || action == ACTION_NEUTRAL_MOVING) {
        if (qol_gathering) {
            wr16(ctx, pad + SMHPAD_COMMANDS_PRESSED, rd16(ctx, pad + SMHPAD_COMMANDS_PRESSED) | held);
            qol_gather_again = true;
        }
    } else if (GatherAction(action)) {
        if (!qol_gathering && options.trace_dev) {
            LogInfo("qol: gathering (action {:02X}) with a button held", action);
        }
        qol_gathering = true;
        qol_gather_rest_mode = rd8(ctx, state + STATE_REST_MODE);
        wr16(ctx, pad + SMHPAD_COMMANDS_PRESSED, rd16(ctx, pad + SMHPAD_COMMANDS_PRESSED) | held);
    } else {
        qol_gathering = false;
    }
}

/// "Interruptable Flex" and "Whetstone Sharpening Cancel": the flex after a drink ends when the circle pad is pushed or
/// A, B, X or Y is pressed (not while L is held), and sharpening ends when B is pressed, with a roll where the hunter
/// can roll. The drink's effect has already been given when the flex starts.
void QolCancel(RCtx* ctx, u32 pad, u32 hunter, u32 state) {
    if (rd8(ctx, state + STATE_MODE) != 0) {
        return;
    }
    const u16 action = rd16(ctx, state + STATE_MODE_ACTION);
    // (171, Zax: «que el consumo demore su tiempo normal… quita ese consumo rápido») moving while drinking no longer
    // ends the flex after the drink by itself: that cut the drink short. Only its own option (qol_flex_cancel) does.
    const bool flex = options.qol_flex_cancel && action == ACTION_FLEX;
    const bool sharpen = options.qol_sharpen_cancel && action == ACTION_SHARPEN;
    if (!flex && !sharpen) {
        return;
    }
    const u32 held = rd32(ctx, pad + SPAD_HELD);
    const u32 pressed = rd32(ctx, pad + SMHPAD_PRESSED);
    const bool go = flex ? (held & SMHPAD_STICK) != 0 || ((held & 0x100) == 0 && (pressed & SMHPAD_FACE_BUTTONS) != 0)
                         : (pressed & 0x4000) != 0;  // (L 0x100, B 0x4000)
    if (!go) {
        return;
    }
    if (held & SMHPAD_STICK) {
        CallGame(ctx, FN_FACE_STICK, {hunter});
    }
    CallGame5(ctx, FN_SET_ACTION, {hunter, rd8(ctx, state + STATE_REST_MODE), 4, 0}, 0);
    CallGame(ctx, FN_AFTER_SET_ACTION, {hunter});
    bool rolled = false;
    if (sharpen && CallGame(ctx, FN_ROLL_REFUSED, {hunter}) == 0) {
        CallGame(ctx, FN_ROLL, {hunter});
        rolled = true;
    }
    if (options.trace_dev) LogInfo("qol: {} ended{}", flex ? "the flex" : "the sharpening", rolled ? " with a roll" : "");
}

// -- Moving while the hunter drinks (MH4U-project Zax; zax_drink_walk.h) --
//
// The game's drink (mode 0, action 0x55: the action its own "faster drinking" cheat names, assets/cheats/comer_rapido.txt)
// keeps the hunter where he stands until its motion ends. With qol_drink_walk on, while that action runs and the circle
// pad is pushed, the hunter's place ([hunter+0xe30]+0x10, the one the camera reads) is moved a step a frame, here, before
// the hunter's update: FN_FACE_STICK gives the heading the pad asks for ([hunter+0xa29c]+0xb0, as the flex's end uses it),
// and the step is the pace the hunter last walked or ran at with his weapon away, learned from the game's own places.
// The drink is the game's: its motion, its time and its effect are untouched, so by this alone the legs do not walk (the
// hunter glides in the drinking pose); qol_drink_legs has them walk (QolDrinkLegs, zax_drink_legs_game.inc). The flex
// that follows ends on the pad as with qol_flex_cancel.
//
// What is not known from the game's code is read off the game as it runs (zax_drink_walk.h): the pace, the way a heading
// points, and what the game makes of each step (kept, changed by a wall or a slope, or undone: after five undone in a
// row no more are taken in that drink). Each drink that took steps leaves one line in the log with all of it.
constexpr u16 ACTION_DRINK = 0x55;        // (mode 0) drinking
constexpr u16 ACTION_EAT = 0x56;          // (mode 0) eating: the same function of the game's as the drink (0x00b57b2c, with 1)
constexpr u32 STATE_PLACE_X = 0x10;       // f32 x, y, z of the hunter's state object: his place (HUNTER_POINT below)
constexpr u32 WORK_HEADING = 0xb0;        // u16 of the hunter's work object ([hunter+0xa29c]): the heading he turns to
constexpr u32 PAD_R = 0x200;              // (PAD_BITS' R)
ZaxDrinkWalk drink_walk;
int drink_walk_logged = -1;               // the state last logged (ready, and how headings are known)
u64 drink_walk_logged_at = 0;             // and the frame it was logged at (not more than once every ten seconds)

/// Whether the hunter may be walking by the game's own means: his weapon away, in the two modes of standing and going
/// about, and in none of the actions that hold him in place.
bool DrinkWalkLearns(RCtx* ctx, u32 state) {
    const u8 mode = rd8(ctx, state + STATE_MODE);
    const u16 action = rd16(ctx, state + STATE_MODE_ACTION);
    if (mode > 1 || rd8(ctx, state + STATE_WEAPON_OUT) != 0) {
        return false;
    }
    return mode != 0 || (action != ACTION_DRINK && action != ACTION_EAT && action != ACTION_FLEX && action != ACTION_SHARPEN &&
                         !GatherAction(action));
}

#include "zax_drink_legs_game.inc"  // (LogHunterMotions, QolDrinkLegs, QolDrinkLegsLetGo)

void QolDrinkWalk(RCtx* ctx, u32 pad, u32 hunter, u32 state) {
    const u32 control = rd32(ctx, GAME_CONTROL);
    const u32 main = rd32(ctx, SMAIN_INSTANCE);
    const u32 work = rd32(ctx, hunter + HUNTER_ITEMS);
    const u32 held = rd32(ctx, pad + SPAD_HELD);
    ZaxDrinkWalk::Frame f;
    f.hunting = HeapPointer(control) && rd8(ctx, control + GAME_CONTROL_MODE) == 1 && HeapPointer(work) && main != 0;
    if (f.hunting) {
        // (0.4.32: the meal as the drink. Both are one function of the game's, which sets one motion and waits for its end)
        const u16 action = rd16(ctx, state + STATE_MODE_ACTION);
        f.drinking = rd8(ctx, state + STATE_MODE) == 0 && (action == ACTION_DRINK || action == ACTION_EAT);
        f.walking = DrinkWalkLearns(ctx, state);
        f.pad = (held & SMHPAD_STICK) != 0;
        f.run = (held & PAD_R) != 0;
        f.delta = ReadF32(ctx, main + SMAIN_DELTA);
        if (f.drinking && f.pad) {
            CallGame(ctx, FN_FACE_STICK, {hunter});  // (the heading the pad asks for now, as the flex's end takes it)
        }
        f.x = ReadF32(ctx, state + STATE_PLACE_X);
        f.y = ReadF32(ctx, state + STATE_PLACE_X + 4);
        f.z = ReadF32(ctx, state + STATE_PLACE_X + 8);
        f.heading = rd16(ctx, work + WORK_HEADING);
    }
    LogHunterMotions(ctx, hunter, state, f);
    ZaxDrinkWalk::Drink drink;
    bool ended = false;
    // (0.0.5c, Zax: «beber corriendo o caminando: incluso cuando el personaje está quieto hace esa animación») the legs
    // walk only while the hunter really goes somewhere: the step written last frame has to be seen in his place now (a
    // wall, a slope or the game holding him undoes it, and then he stands in the drink's own pose)
    static float seen_x = 0.0f, seen_z = 0.0f, wrote = 0.0f;
    static bool seen = false;
    static u64 went_at = 0;
    if (f.hunting) {
        const float dx = f.x - seen_x, dz = f.z - seen_z, went = std::sqrt(dx * dx + dz * dz);
        if (seen && wrote > 0.0f && went >= wrote * 0.35f && went <= wrote * 4.0f) went_at = frames;
        seen_x = f.x, seen_z = f.z, seen = true;
    } else {
        seen = false;
    }
    const ZaxDrinkWalk::Step step = drink_walk.Advance(f, &drink, &ended);
    wrote = 0.0f;
    if (step.move) {
        const float sx = step.x - f.x, sz = step.z - f.z;
        wrote = std::sqrt(sx * sx + sz * sz);
        WriteF32(ctx, state + STATE_PLACE_X, step.x);
        WriteF32(ctx, state + STATE_PLACE_X + 8, step.z);
    }
    // (the first step of a drink is let walk: its place is seen next frame; after that, only steps that took)
    static u64 stepping_since = 0;
    if (!step.move) stepping_since = 0;
    else if (stepping_since == 0) stepping_since = frames;
    const bool goes = step.move && (frames - stepping_since <= 2 || frames - went_at <= 3);
    if (options.qol_drink_legs || drink_legs.Busy()) {
        QolDrinkLegs(ctx, hunter, f, goes);
    }
    static constexpr const char* kWays[] = {"taken as the camera's angles", "seen in the hunter's own walking",
                                            "seen mirrored in the hunter's own walking"};
    const int way = static_cast<int>(drink_walk.HeadingWay());
    const int now = drink_walk.Ready() ? 1 + way : 0;
    if (now != drink_walk_logged && (drink_walk_logged < 0 || frames - drink_walk_logged_at >= 600)) {
        drink_walk_logged = now;
        drink_walk_logged_at = frames;
        LogInfo("qol: moving while drinking {}: pace {:.2f}, {:.2f} with R; headings {} ({:.0f} frames: as they are "
                "{:.2f} at {:.0f} degrees, mirrored {:.2f} at {:.0f})",
                now ? "is ready" : "waits for the hunter to walk", drink_walk.Pace(false), drink_walk.Pace(true), kWays[way],
                drink_walk.Frames(), drink_walk.SameTight(), drink_walk.SameDegrees(), drink_walk.MirroredTight(),
                drink_walk.MirroredDegrees());
    }
    if (ended && options.trace_dev && (drink.steps > 0 || !drink_walk.Ready())) {
        LogInfo("qol: a drink of {} frames: {} steps, {:.1f} far; the game kept {}, changed {}, undid {}{}; rise {:.1f}; "
                "pace {:.2f}, {:.2f} with R; headings {}",
                drink.frames, drink.steps, drink.distance, drink.kept, drink.changed, drink.undone,
                drink.gave_up ? " (no more steps after that)" : "", drink.rise, drink_walk.Pace(false), drink_walk.Pace(true),
                kWays[way]);
    }
}

/// Once a frame, at the end of sMhPad's update: the comforts that are on, for this console's hunter in a quest.
void QolPadStep(RCtx* ctx, u32 pad) {
    if (!options.qol_hold_gather) {
        qol_gathering = qol_gather_again = false;
    }
    if (!options.qol_drink_walk) {
        drink_walk.Pause();
    }
    if (!options.qol_hold_gather && !options.qol_flex_cancel && !options.qol_sharpen_cancel && !options.qol_drink_walk &&
        !drink_legs.Busy()) {
        return;
    }
    int weapon = -1;
    const u32 hunter = LocalHunter(ctx, &weapon);
    const u32 state = hunter ? rd32(ctx, hunter + HUNTER_STATE) : 0;
    if (!HeapPointer(state) || CallGame(ctx, FN_IS_LOCAL, {hunter}) == 0) {
        qol_gathering = qol_gather_again = false;
        drink_walk.Pause();
        return;
    }
    if (options.qol_hold_gather) {
        QolHoldGather(ctx, pad, hunter, state);
    }
    if (options.qol_drink_walk) {
        QolDrinkWalk(ctx, pad, hunter, state);
    } else if (drink_legs.Busy()) {
        QolDrinkLegsLetGo(ctx, hunter);
    }
    QolCancel(ctx, pad, hunter, state);
}

// "No Time Limit on Rewards Screen": the rewards screen's update (0x00acccd0, called by 0x0065c590 with the object at
// REWARDS_SCREEN) in its states 1 and 2 (+4) gathers the frame's delta at +0x18, and each whole unit takes one off the
// countdown at +0x14 (1/60 s units: 10800 is the 180 the screen shows). Their patch skips the gathering; here the
// countdown is held at a value in the middle of its second, set before the game's frame and put back after it, so the
// one or two units a frame takes off never change the number shown (held on the second's edge, it showed 180 and 179
// in turns on the RG406V).
GameAddr REWARDS_SCREEN{0x00ef32b4};  // the rewards screen's object*
constexpr u32 REWARDS_STATE = 0x04;   // s8
constexpr u32 REWARDS_LEFT = 0x14;    // s32: the countdown
constexpr u32 REWARDS_PART = 0x18;    // f32: the part of a unit gathered
std::int32_t qol_rewards_value = 0;   // the value it is held at (qol_rewards_logged: holding)

bool QolRewardsHold(RCtx* ctx, u32* screen, u32* left, u32* part) {
    if (!options.qol_rewards_no_limit) {
        qol_rewards_logged = false;
        return false;
    }
    *screen = rd32(ctx, REWARDS_SCREEN);
    const s8 state = HeapPointer(*screen) ? static_cast<s8>(rd8(ctx, *screen + REWARDS_STATE)) : 0;
    if (state != 1 && state != 2) {
        qol_rewards_logged = false;
        return false;
    }
    const std::int32_t now = static_cast<std::int32_t>(rd32(ctx, *screen + REWARDS_LEFT));
    if (!qol_rewards_logged) {
        qol_rewards_value = now >= 90 ? now - now % 60 - 30 : now;
    }
    if (now != qol_rewards_value) {
        wr32(ctx, *screen + REWARDS_LEFT, static_cast<u32>(qol_rewards_value));
    }
    *left = static_cast<u32>(qol_rewards_value);
    *part = rd32(ctx, *screen + REWARDS_PART);
    return true;
}

void QolRewardsKeep(RCtx* ctx, u32 screen, u32 left, u32 part) {
    if (rd32(ctx, REWARDS_SCREEN) != screen) {
        return;
    }
    const s8 state = static_cast<s8>(rd8(ctx, screen + REWARDS_STATE));
    const std::int32_t now = static_cast<std::int32_t>(rd32(ctx, screen + REWARDS_LEFT));
    // (only the countdown's own step is undone: a new state or a fresh countdown is left alone)
    if ((state != 1 && state != 2) || now > static_cast<std::int32_t>(left) ||
        (now == static_cast<std::int32_t>(left) && rd32(ctx, screen + REWARDS_PART) == part)) {
        return;
    }
    wr32(ctx, screen + REWARDS_LEFT, left);
    wr32(ctx, screen + REWARDS_PART, part);
    if (!qol_rewards_logged) {
        qol_rewards_logged = true;
        LogInfo("qol: the rewards screen's countdown held at {}", static_cast<std::int32_t>(left));
    }
}

// ── "Send to Item Box" sends every reward at once (Alfonso's idea for MHGU, S43; the same in both ports) ──
//
// The rewards screen (REWARDS_SCREEN, its update 0x00acccd0) shows the quest's rewards in its states 1 and 2 (+4: the
// main list at +0x4a, the second at +0x10a; 48 slots of {u16 item, s16 count}, 8 a row). In each, sub-state 1 (+5) is
// its menu, Take Items / Send to Item Box / Sell Items & Exit (the cursor +6, 0..2); A there sets the sub-state to the
// cursor + 2 (0x00acd660), so 3 is Send to Item Box: from then on each A sends the reward under the cursor (+0x1ca
// column, +0x1cb row) to the item box (0x00acd968):
//   0x00af7954([0x00fb83e8]) is not 0 (nothing happens otherwise);
//   n = 0x00c1daa0(box, box + 0x5c); fits = 0x00c20540(box, item, box + 0x1ba, n), with box = [0x00fcf7ec];
//   an item whose entry in the item table (0x00f029e4, 20 bytes each) has bit 0x10 of +2: 0x00abfbe8(screen, slot);
//   else, if it fits: 0x00ab8b9c(screen, item), then left = 0x00c1ea00(box, item, count, out): 0 the slot is cleared,
//   else its count becomes left; if it does not fit: sound 3 and the slot stays;
//   sound 0x1f, and once 0x00ab4b10(screen, 0 / 1) says the list is empty: sub-state 1, cursor 2 (+9 = 1, redraw).
// Here, after the game's frame that entered sub-state 3, that same step runs for every slot of the list, in order, with
// the game's own calls (the box's room, what does not fit stays in the list, the item's own handling for those with bit
// 0x10), and the sound once. Emptied, the screen goes back to its menu as after the last A; with rewards left (the box
// full for them) it stays in Send to Item Box, as the game leaves it, so they can be seen and taken another way. The
// same writes the game makes: the box and the save change exactly as with one A a reward. jM5557's "Send All Rewards To
// Item Box (Hold X+Y)" code mod showed where this lives; this runs the game's own step instead.
//
// The Palico's lists too (1.0.1, Dark_Light's "Hacia el Baúl" in #suggestions: "se olvidó del gatito"). After the
// hunter's lists the screen shows the items the Palicos gathered, each list a state of its own with the same menu
// (0x00ad1094 picks the next state: 3 when the quest's holder [0x00fbeffc] has a count at +0xe553, 4 when +0xf2ac's low
// byte and the counts at +0xe556 or +0xe557 say so); their lists are in the quest's holder, not in the screen:
//   state 3, "Palico Items": 8 slots at holder + 0xe2e6, the cursor's column (+0x1ca) the slot. Its step (0x00ace0b0):
//     nothing when 0x00af7954 says there is nobody; the box's room and fit as above; an item with bit 0x10 of its
//     table entry: 0x00abfbe8(screen, slot); else, if it fits, 0x00c1ea00(box, item, count, out) (no 0x00ab8b9c here),
//     the slot cleared or left with what did not go in; if it does not fit: sound 3;
//   state 4: 32 slots at holder + 0xe386 (column + 8 x row, +0x1cb). Its step (0x00ace8dc) has no hunter check and calls
//     0x00ab8b9c(screen, item) before the box's add, as the hunter's lists do.
// Each then plays sound 0x1f, and once all its slots are empty (the step looks at every one) sets sub-state 1 and the
// cursor to 2, and +9 = 1 (redraw). The same step runs here for each slot, as for the hunter's lists.
constexpr u32 REWARDS_SUBSTATE = 0x05;     // s8: 1 the menu, 2 Take Items, 3 Send to Item Box, 4 Sell Items & Exit
constexpr u32 REWARDS_CURSOR = 0x06;       // s8: the menu's row
constexpr u32 REWARDS_REDRAW = 0x09;       // u8: 1 the screen's parts are laid out again
constexpr u32 REWARDS_LIST_MAIN = 0x4a, REWARDS_LIST_SECOND = 0x10a;  // 48 x {u16 item, s16 count}
constexpr u32 REWARDS_SLOTS = 48;
constexpr s8 REWARDS_SEND_TO_BOX = 3;
// (the game's addresses through GameAddr, listed in config/port_addresses.txt: they map in the other versions too)
const GameAddr& REWARDS_HUNTERS = SPLAYER;     // sPlayer*: FN_REWARDS_HAS_HUNTER(it) is 0 when there is nobody to give items to
GameAddr FN_REWARDS_HAS_HUNTER{0x00af7954};
GameAddr ITEM_BOX_OWNER{0x00fcf7ec};           // the item box's owner*
GameAddr FN_BOX_ROOM{0x00c1daa0};              // (box, box + 0x5c)
GameAddr FN_BOX_FITS{0x00c20540};              // (box, item, box + 0x1ba, room): 0 it does not fit
GameAddr FN_BOX_ADD{0x00c1ea00};               // (box, item, count, out*): what did not go in
GameAddr ITEM_TABLE{0x00f029e4};               // 20 bytes an item; +2 bit 0x10: an item the screen handles itself
GameAddr FN_REWARD_SPECIAL{0x00abfbe8};        // (screen, slot*)
GameAddr FN_REWARD_TAKEN{0x00ab8b9c};          // (screen, item)
GameAddr FN_REWARDS_EMPTY{0x00ab4b10};         // (screen, 0 main / 1 second): 1 the list is empty
constexpr u32 SOUND_REWARD_SENT = 0x1f;
// (the Palico's lists, in the quest's holder: QUEST_HOLDER)
constexpr u32 PALICO_ITEMS = 0xe2e6, PALICO_ITEMS_SLOTS = 8;            // state 3, "Palico Items"
constexpr u32 PALICO_SECOND = 0xe386, PALICO_SECOND_SLOTS = 32;         // state 4
u32 rewards_sent_screen = 0;  // the screen whose Send to Item Box was handled (0: none since it was left)

/// A list's step for every slot (Send to Item Box), with the game's own calls in the game's order: `taken` calls
/// FN_REWARD_TAKEN before the box's add (the hunter's lists and the Palico's second, not the Palico Items list).
/// Counts into sent (went in, wholly or partly), kept (still in the list) and special (the item's own handling).
void SendListToBox(RCtx* ctx, u32 screen, u32 list, u32 slots, bool taken, int& sent, int& kept, int& special) {
    // 0x00c1ea00's out* is a place in its caller's frame: a block below the guest's stack, the pointer put back after
    const u32 sp = ctx->r[13];
    const u32 out = (sp - 0x200) & ~7u;
    ctx->r[13] = out;
    for (u32 i = 0; i < slots; ++i) {
        const u32 slot = list + 4 * i;
        const u16 item = rd16(ctx, slot);
        if (item == 0) {
            continue;
        }
        const u32 room = CallGame(ctx, FN_BOX_ROOM, {rd32(ctx, ITEM_BOX_OWNER), rd32(ctx, ITEM_BOX_OWNER) + 0x5c});
        const u32 box = rd32(ctx, ITEM_BOX_OWNER);
        const u32 fits = CallGame(ctx, FN_BOX_FITS, {box, item, box + 0x1ba, room});
        if (rd8(ctx, ITEM_TABLE + 20u * item + 2) & 0x10) {
            CallGame(ctx, FN_REWARD_SPECIAL, {screen, slot});
            ++special;
            continue;
        }
        if (fits == 0) {
            ++kept;
            continue;
        }
        if (taken) {
            CallGame(ctx, FN_REWARD_TAKEN, {screen, item});
        }
        const s16 count = static_cast<s16>(rd16(ctx, slot + 2));
        const u32 left =
            CallGame(ctx, FN_BOX_ADD, {rd32(ctx, ITEM_BOX_OWNER), item, static_cast<u32>(static_cast<s32>(count)), out});
        if (left == 0) {
            wr16(ctx, slot, 0);
            wr16(ctx, slot + 2, 0);
        } else {
            wr16(ctx, slot + 2, static_cast<u16>(left));
            ++kept;
        }
        ++sent;
    }
    ctx->r[13] = sp;
}

void QolRewardsSendAll(RCtx* ctx) {
    const u32 screen = rd32(ctx, REWARDS_SCREEN);
    const s8 state = HeapPointer(screen) ? static_cast<s8>(rd8(ctx, screen + REWARDS_STATE)) : 0;
    const s8 sub = (state >= 1 && state <= 4) ? static_cast<s8>(rd8(ctx, screen + REWARDS_SUBSTATE)) : 0;
    if (options.trace_state) {  // (which of the screen's states a quest's end goes through)
        static s8 seen_state = 0, seen_sub = 0;
        const s8 any_sub = HeapPointer(screen) ? static_cast<s8>(rd8(ctx, screen + REWARDS_SUBSTATE)) : 0;
        if (state != seen_state || any_sub != seen_sub) {
            LogInfo("rewards screen: state {} sub-state {} (frame {})", state, any_sub, frames);
            seen_state = state, seen_sub = any_sub;
        }
    }
    if (sub != REWARDS_SEND_TO_BOX) {
        rewards_sent_screen = 0;  // (left: choosing it again runs again)
        return;
    }
    if (!options.rewards_send_all || rewards_sent_screen == screen) {
        return;
    }
    // (the hunter's lists and the Palico Items list do nothing with nobody to give items to; the Palico's second does
    // not ask, as the game's own step)
    const bool palico = state >= 3;
    if (state != 4 && CallGame(ctx, FN_REWARDS_HAS_HUNTER, {rd32(ctx, REWARDS_HUNTERS)}) == 0) {
        return;
    }
    const u32 holder = rd32(ctx, QUEST_HOLDER);
    if (palico && !HeapPointer(holder)) {
        return;
    }
    rewards_sent_screen = screen;
    const u32 list = state == 1   ? screen + REWARDS_LIST_MAIN
                     : state == 2 ? screen + REWARDS_LIST_SECOND
                     : state == 3 ? holder + PALICO_ITEMS
                                  : holder + PALICO_SECOND;
    const u32 slots = state <= 2 ? REWARDS_SLOTS : state == 3 ? PALICO_ITEMS_SLOTS : PALICO_SECOND_SLOTS;
    int sent = 0, kept = 0, special = 0;
    SendListToBox(ctx, screen, list, slots, state != 3, sent, kept, special);
    if (sent + special > 0) {
        CallGame(ctx, FN_PLAY_SOUND, {rd32(ctx, SOUND_MANAGER), SOUND_REWARD_SENT});
    }
    bool empty;
    if (palico) {  // (the Palico's steps look at every slot of their list themselves)
        empty = true;
        for (u32 i = 0; i < slots && empty; ++i) empty = rd16(ctx, list + 4 * i) == 0;
    } else {
        empty = CallGame(ctx, FN_REWARDS_EMPTY, {screen, state == 1 ? 0u : 1u}) != 0;
    }
    if (empty) {
        wr8(ctx, screen + REWARDS_SUBSTATE, 1);
        wr8(ctx, screen + REWARDS_CURSOR, 2);
    }
    wr8(ctx, screen + REWARDS_REDRAW, 1);
    static constexpr const char* lists[] = {"", "main", "second", "Palico Items", "Palico's second"};
    LogInfo("qol: Send to Item Box sent {} rewards at once ({} handled by the game's own step), {} left in the {} list{}",
            sent, special, kept, lists[state], empty ? ": back to the menu" : "");
}

// ── The supply box without the wait between items (1.0.2, S21: as the MHGU port has it) ──
//
// The supply box is the quest's holder's ([0x00fbeffc], QUEST_HOLDER): 40 slots of {u16 item, s16 count} at +0xdf66
// (row r and column c: slot 8r + c), the cursor's column and row at +0xe007 and +0xe008, and +0xe009 = 1 lays the
// window out again. Three timers in 1/60 s, each above 0 taken down by the frame's SMAIN_DELTA in the box's update
// (0x006a14c4, which the quest HUD runs while its +0x1be is set, in HUD_BOX): +0xe00c the wait for the host's answer,
// +0xe010 the box opening (20, from 0x006a1b44 as the hunter opens it) and +0xe014 the taken item's flight to the
// pouch. While any of them is above 0 the box's input step (0x0069f2c4) does nothing at all: no cursor, no A, no B.
//   - Alone (or a quest with flag 0x40000000): A on a slot asks the pouch's room (0x005e59cc); a count that doesn't fit
//     gets sound 3 and nothing else. Else +0xe00c = 0 and +0xe014 = 30, the flight starts (0x006a631c), the item goes
//     into the pouch (0x00b6d484), sound 9, the slot is emptied and +0xe009 = 1.
//   - Online: A on a slot not yet taken (+0xe018's bit) sends the request to the host (0x006ad66c), +0xe00c = 1800.
//     The host (0x006ad448, a request) marks the slot taken and answers everyone with it, or with 0xff when someone had
//     it first. The one who asked (0x006ad448, the answer) gets the item into the pouch and, with the box open, sound 9,
//     the flight and +0xe014 = 30; every console takes the host's taken slots and +0xe00c = 1.
// When +0xe014 runs out the update sets it to 0 and +0xe009 = 1 (0x006a1540), and the next press counts: that flight,
// half a second after every item, was the wait between items. Here, with the box open, a flight under way is left with
// 1/1024 to go before the game's frame: the box's update ends it in that frame, as it ends every flight, and the input
// step takes the next press. What is taken, the pouch's room, each item's limit, the requests and the host's answers
// online, and the waits for the opening and for the host, stay the game's. Memory only (the code library's id doesn't
// change): the game's addresses here are QUEST_HUD and QUEST_HOLDER. supply_box_wait = on (tests) leaves the flight.
constexpr u32 SUPPLY_SLOTS = 0xdf66, SUPPLY_SLOT_COUNT = 40;  // holder: {u16 item, s16 count}
constexpr u32 SUPPLY_FLIGHT = 0xe014;                          // holder: f32, the item's flight to the pouch (1/60 s)
constexpr float SUPPLY_FLIGHT_START = 30.0f;                    // (what 0x0069f47c and 0x006ad51c set)
constexpr float SUPPLY_FLIGHT_LAST = 1.0f / 1024;
constexpr u32 HUD_BOX_OPEN = 0x1be;                             // u8: the quest HUD runs the box's update
float supply_flight_seen = 0;  // +0xe014 after the last step: a larger one is a new item
u32 supply_taken = 0;          // the items taken since the box opened (trace_state's lines)
s64 supply_taken_ns = 0;       // when the last one was seen

void SupplyBoxStep(RCtx* ctx) {
    const u32 holder = rd32(ctx, QUEST_HOLDER);
    if (rd8(ctx, QUEST_HUD + HUD_STATE) != HUD_BOX || rd8(ctx, QUEST_HUD + HUD_BOX_OPEN) == 0 || !HeapPointer(holder)) {
        supply_flight_seen = 0, supply_taken = 0;
        return;
    }
    const float flight = ReadF32(ctx, holder + SUPPLY_FLIGHT);
    if (!(flight > 0.0f && flight <= SUPPLY_FLIGHT_START)) {  // (none under way; NaN or another value: not touched)
        supply_flight_seen = 0;
        return;
    }
    const bool taken = flight > supply_flight_seen;
    const bool cut = !options.supply_box_wait && flight > SUPPLY_FLIGHT_LAST;
    if (cut) {
        WriteF32(ctx, holder + SUPPLY_FLIGHT, SUPPLY_FLIGHT_LAST);
    }
    supply_flight_seen = cut ? SUPPLY_FLIGHT_LAST : flight;
    if (taken && options.trace_state) {
        u32 left = 0;
        for (u32 i = 0; i < SUPPLY_SLOT_COUNT; ++i) left += rd16(ctx, holder + SUPPLY_SLOTS + 4 * i) != 0;
        const s64 now = SteadyNs();
        const s64 since = ++supply_taken > 1 ? (now - supply_taken_ns) / 1000000 : 0;
        LogInfo("supply box: item {} taken (frame {}, {} ms after the last), {} slots with items; {}", supply_taken, frames,
                since, left, cut ? "its flight cut short" : "the game's flight");
        supply_taken_ns = now;
    }
}

// ── The installed DLC in every save (1.0.1, the owner's call: every save gets the DLC the player installed) ──
//
// The game asks the system about its add-on content title (am:app, then the NCCH archive: the DLC the player imported,
// mh4n fs/dlc_titles.h) only for a save whose flag 0xFE or 0xFF is set: 0x005daeb4 tests 0x00c1d860(save, 0xFE), then
// (save, 0xFF), and leaves the add-on content alone without either. 0x00c1d860(object, n) is bit n & 31 of the word at
// object + 0x30 + (n >> 5) * 4, and the save object is [0x00fcf7ec] (ITEM_BOX_OWNER). On the console the game's DLC
// menu sets the flags after an online step (frd:u RequestGameAuthentication) that no emulator answers, so a save that
// never got DLC on a console never asks, whatever is installed. The flags are the save's "system" file's (shared by
// the hunters). The order at a boot (the PC runner, build/save_hr): the boot's load of the system file in aGameSys at
// frame 9, the title screen's area from frame 27 (20 with --io-latency none), the title's own load of it again at
// frame 61 (40), and the question at frame ~180, before any hunter is chosen.
// dlc_flags (on unless "off", read at the start): with the game's add-on content title installed and readable
// (Platform::DlcInstalled), from the title screen's first frame on, whenever neither flag is set (the save's, or a
// load of a save without it), flag 0xFE is set in memory, before the game's frame. The first time in a run the save
// is copied to save_backups first (Platform::BackUpSave, where an import keeps the save it replaces) and one line
// says so; the game itself writes the flag into the save the next time it saves. A save that has the flag is neither
// copied nor logged. Without the copy (a save folder that can't be reached, no save yet) the flag is left clear in
// that run. 0xFF is left as it is: the game takes either. Why in memory and not answered at the check: the getter is
// one of the game's functions, and a hook point there would change the code library (config/hooks.txt is one of the
// files of its id). The community's cheat writes the same bit (the 4u-dlc test).
constexpr u32 SAVE_FLAG_WORDS = 0x30;    // u32[]: the save object's flags, bit n & 31 of word n >> 5
constexpr u32 DLC_FLAG = 0xfe, DLC_FLAG_OTHER = 0xff;  // (the DLC menu's two; the game asks with either)
int dlc_installed = -1;                  // Platform::DlcInstalled(), asked once (-1: not yet)
int dlc_flags_phase = 0;                 // 0 before the title screen, 1 from its first frame on
std::string dlc_flags_backup;            // the copy of the save made this run (empty: none yet)
bool dlc_flags_failed = false;           // the copy could not be made: the flag is left alone this run
u32 dlc_flags_set = 0;                   // how many times the flag was set this run (a load clears it again)

u32 TopAreaScene(RCtx* ctx) {  // (UsaAddress of the vtable of the area on top, as UpdateGameState works it out; 0)
    const u32 areas = rd32(ctx, SAREA_INSTANCE);
    const u32 count = HeapPointer(areas) ? rd32(ctx, areas + AREA_COUNT) : 0;
    const u32 top = count >= 1 && count <= 8 ? rd32(ctx, areas + AREA_TABLE + 4 * (count - 1)) : 0;
    return HeapPointer(top) ? UsaAddress(rd32(ctx, top)) : 0;
}

bool CreatingCharacter(RCtx* ctx) {
    return TopAreaScene(ctx) == VT_ANEWGAME;
}

void DlcFlagsStep(RCtx* ctx) {
    static_assert(DLC_FLAG >> 5 == DLC_FLAG_OTHER >> 5);
    const bool wanted = options.dlc_flags && !dlc_flags_failed && dlc_installed != 0;
    if (!wanted && !options.trace_state) {
        return;
    }
    const u32 scene = TopAreaScene(ctx);
    if (dlc_flags_phase == 0 && scene != VT_ADEMO && !options.trace_state) {
        return;  // (before the title screen nothing of the game's is read but sArea's list)
    }
    const u32 save = rd32(ctx, ITEM_BOX_OWNER);
    const u32 word = save + SAVE_FLAG_WORDS + (DLC_FLAG >> 5) * 4;
    const u32 flags = HeapPointer(save) ? rd32(ctx, word) : 0;
    const u32 bit = 1u << (DLC_FLAG & 31), other = 1u << (DLC_FLAG_OTHER & 31);
    if (options.trace_state) {  // (the two flags as the areas change: where a save's come from)
        static u32 seen_scene = 1, seen_flags = 1;
        const u32 shown = HeapPointer(save) ? (flags & (bit | other)) >> (DLC_FLAG & 31) : 4;
        if (scene != seen_scene || shown != seen_flags) {
            const char* fe = shown == 4 ? "-" : (shown & 1) ? "on" : "off";
            const char* ff = shown == 4 ? "-" : (shown & 2) ? "on" : "off";
            LogInfo("dlc flags: area {:08X}, 0xFE {} 0xFF {} (frame {})", scene, fe, ff, frames);
            seen_scene = scene, seen_flags = shown;
        }
    }
    if (!wanted || !HeapPointer(save) || (dlc_flags_phase == 0 && scene != VT_ADEMO)) {
        return;
    }
    if (dlc_installed < 0) {
        dlc_installed = P().DlcInstalled() ? 1 : 0;
        if (dlc_installed == 0) return;
    }
    dlc_flags_phase = 1;  // (from the title screen's first frame on: the boot's load of the save is done)
    if ((flags & (bit | other)) != 0) {
        return;  // the save's own flag, or the one set here
    }
    if (dlc_flags_backup.empty()) {
        std::string error;
        dlc_flags_backup = P().BackUpSave("dlc-flags", &error);
        if (dlc_flags_backup.empty()) {
            dlc_flags_failed = true;
            LogInfo("dlc flags: the save was not copied ({}), so its DLC flag is left as it is in this run", error);
            return;
        }
    }
    wr32(ctx, word, flags | bit);
    if (dlc_flags_set++ == 0) {
        LogInfo("dlc flags: the save had no DLC flag: flag 0xFE set, so the game uses the installed DLC (it keeps the "
                "flag in the save when it saves); the save as it was is in {}", dlc_flags_backup);
    } else if (options.trace_state) {
        LogInfo("dlc flags: flag 0xFE set again (a save without it loaded again, frame {})", frames);
    }
}

std::string FormatGameState(const GameState& s) {
    constexpr const char* places[] = {"other", "town", "quest"};
    std::string text = fmt::format("place {}{} menu {} weapon {} drawn {} action {:04X} ranged {}{} item bar ",
                                   s.place < 0 ? "-" : places[s.place], s.front_end ? " (the front end)" : "",
                                   s.menu, s.weapon, s.weapon_drawn,
                                   static_cast<u16>(s.action), s.ranged,
                                   s.ranged == 1 ? (s.bow_type ? " (R draws)" : " (X draws)") : "");
    if (s.item_bar_shown == 1) {
        text += fmt::format("at {:.3f} {:.3f} {:.3f} {:.3f}", s.item_bar[0], s.item_bar[1], s.item_bar[2],
                            s.item_bar[3]);
    } else {
        text += s.item_bar_shown == 0 ? "not shown" : "-";
    }
    return text;
}

#include "zax_menu_cursor.inc"
#include "zax_mod.h"  // (0.4.40: the mod's options for the port's panel; after ITEM_BOX_OWNER)
#include "zax_mod_port.h"     // (0.4.44: the mod's features in the port's own code, without the mod)
#include "zax_smithy_tree.h" // (0.4.57: its weapon tree where the game has its forge list)
#include "zax_smithy_looks.h" // (0.4.58: its layered gear screen, with the game's own preview)
#include "zax_vitals.h"       // (0.4.59: the hunter's health and stamina for the app's own bars)
#include "zax_vivos.h"        // (0.2.0-beta: the hunter's weapon state for the app's «Botones vivos»)
#include "zax_cadena.h"       // (0.2.0-beta 122: the great sword's new chain, the app's «Ataques»)

/// Once a frame (Frame, after the original): CurrentGameState's copy.
void UpdateGameState(RCtx* ctx) {
    GameState s;
    int context = 0;
    s.frame = rd32(ctx, FRAMES_SUBMITTED);
    // (Project ZAX) what the frame's hook did with single-screen mode (OneScreen::Frame's `on`), not what the file asks
    s.single_screen_known = GameFunctionsKnown() ? 1 : 0;
    s.single_screen = options.single_screen && GameFunctionsKnown() ? 1 : 0;
    const u32 areas = rd32(ctx, SAREA_INSTANCE);
    const u32 count = HeapPointer(areas) ? rd32(ctx, areas + AREA_COUNT) : 0;
    const u32 top = count >= 1 && count <= 8 ? rd32(ctx, areas + AREA_TABLE + 4 * (count - 1)) : 0;
    const u32 scene = HeapPointer(top) ? rd32(ctx, top) : 0;
    bool hold = false;  // between areas: the menu as it was
    switch (UsaAddress(scene)) {  // (the cases are USA v1.3.0's vtables)
    case VT_AVILLAGE: {
        s.place = GameState::PLACE_TOWN;
        const u32 lobby = rd32(ctx, LOBBY);
        if (HeapPointer(lobby) && rd32(ctx, lobby) == VT_CLBMAIN) {
            s.town_panel = rd8(ctx, lobby + LOBBY_PANEL);
            // The lobby's byte stays 1 after a gesture is done and the Gestures menu closed, until the hunter moves:
            // not a menu. Only on that way out of the touch screen's three menus (Guild Cards 5, Gestures 8, Friends
            // 11, back to the map 2 or Hunters for Hire 18) is the byte taken as stale, until it drops; a talk, the
            // item box or a shop set it from the map and are menus as before (docs/research/game-state.md).
            // (the way out passes a page 1 for a frame: whether one of the three was up since the page was last at rest)
            static bool from_menu = false;
            static bool busy_stale = false;
            const bool busy = rd8(ctx, lobby + LOBBY_BUSY) != 0;
            const int panel = s.town_panel;
            const bool rest = panel == 2 || panel == 18;
            if (panel == 5 || panel == 8 || panel == 11) from_menu = true;
            if (!busy || !rest) busy_stale = false;
            if (rest) {
                if (from_menu && busy) busy_stale = true;
                from_menu = false;
            }
            s.menu = (busy && !busy_stale) || GameMenuOpen(ctx) ? 1 : 0;
        }
        break;
    }
    case VT_AQUEST: {
        s.place = GameState::PLACE_QUEST;
        const u8 hud = rd8(ctx, QUEST_HUD + HUD_STATE);
        // The quest's end: its sequence's stage (0 while the quest runs and through the wait after it, 1 the "Quest
        // Complete" stamp, 2 the Guild's crest) is 3 once the rewards are up (Quest Rewards and the Reward Box, the
        // item box beside them, the sale): the game's windows have the buttons until the area goes
        const u32 end_stage = rd32(ctx, top + AQUEST_END_STAGE);
        const bool rewards = end_stage >= AQUEST_END_REWARDS && end_stage < 0x100;
        // (not the helpers' talks that come up by themselves in a hunt, as the Caravaneer's: the hunt's
        // layout has A and B for them, and nothing found tells them apart from the hunt yet)
        s.menu = hud == HUD_MENU_OPENING || hud == HUD_MENU || hud == HUD_BOX_OPENING || hud == HUD_BOX ||
                         hud == HUD_DELIVERY_OPENING || hud == HUD_DELIVERY || GameMenuOpen(ctx) || rewards ? 1 : 0;  // (1.0.2, #73)
        if (hud==HUD_BOX && !rewards) context |= 256;
        if (rewards && REWARDS_SCREEN.Known()) {
            const u32 reward=rd32(ctx,REWARDS_SCREEN);
            if (HeapPointer(reward)) {
                const int step=rd8(ctx,reward+REWARDS_SUBSTATE);
                if (step>=1 && step<=3) context |= step==3 ? 2048 : 1024;
            }
        }
        if (options.trace_state) {
            static u32 end_logged = 0;
            if (end_stage != end_logged) {
                LogInfo("state: frame {} the quest's end at stage {}{}", s.frame, end_stage, rewards ? " (the rewards)" : "");
                end_logged = end_stage;
            }
        }
        int weapon = -1;
        if (const u32 hunter = LocalHunter(ctx, &weapon)) {
            s.weapon = weapon;
            if (weapon==WEAPON_BOWGUN) {
                // The effect dispatcher (00b5c610) reads the equipped model from
                // the state at +31h. Light and heavy map to 6 and 4 respectively.
                const u32 state=rd32(ctx,hunter+HUNTER_STATE);
                if (HeapPointer(state) && rd8(ctx,state+0x31)==6) s.weapon=6;
            }
            s.ranged = weapon == WEAPON_BOW ? 1 : weapon == WEAPON_BOWGUN ? 2 : 0;
            s.bow_type = BowControlsR(ctx) ? 1 : 0;  // (the touch controls' shot and aim: R draws with 1)
            s.weapon_drawn = WeaponOut(ctx, hunter);
            s.action = rd16(ctx, hunter + HUNTER_ACTION);
            if (options.trace_weapon) WeaponProbe(ctx, hunter, s.weapon, static_cast<u32>(s.action));
            if (s.weapon_drawn==0 && s.menu==0) {
                context |= 16;
                const u32 pouch = rd32(ctx, hunter + HUNTER_ITEMS);
                if (HeapPointer(pouch)) {
                    const int slot = rd16(ctx, pouch + ITEMS_SLOT);
                    if (slot < 24) s.selected_pouch_slot = slot;
                }
                context |= Gather::NearbyPointFlags(ctx,hunter);
                if (item_count_drawn_at && frames-item_count_drawn_at<=2) context |= 8;
            }
            if (options.trace_panels) {  // (what tells a window over the hunt: the HUD's state, the hunter's +0x54c)
                static u32 last = ~0u;
                const u32 key = hud | rd8(ctx, hunter + 0x54c) << 8 | rd8(ctx, GAME_MENU + 4) << 16 |
                                (rd16(ctx, GAME_MENU + 0x1e) & 0xf) << 20 | rd8(ctx, HUD_MENU_PANEL) << 24;
                if (key != last) {
                    LogInfo("state: frame {} hud {} hunter+54c {} menu bytes {} {} {} action {:04X}", s.frame, hud,
                            key >> 8 & 0xff, key >> 16 & 0xf, key >> 20 & 0xf, key >> 24, s.action);
                    last = key;
                }
            }
        }
        break;
    }
    case VT_ADEMO:      // the intro, the title
    case VT_ANEWGAME:   // the character's creation
    case VT_ACONTINUE:  // the choice of a save
        s.front_end = 1;
        [[fallthrough]];
    case VT_AARENA:     // the Arena's equipment screen
        s.place = GameState::PLACE_OTHER;
        s.menu = 1;
        break;
    case VT_AGAMESYS:  // (loading)
    case VT_AINIT:
        hold = true;  // loading: aGameSys alone
        break;
    default: {
        // (171, a measure) a scene the port does not know: said once each, to learn which screens these are
        static std::unordered_set<u32> said;
        if (scene != 0 && said.size() < 16 && said.insert(scene).second)
            LogInfo("state: a scene the port does not know: {:08X} (USA {:08X})", scene, UsaAddress(scene));
        break;
    }
    }
    // (171, Zax, with a capture of the start's black screen and the menu pad on it: «que se quite el pad incluso desde
    // el inicio, aún aparece») the start is the front end too: from the program's first frame, through its loads and
    // whatever comes between its screens, until a town, a quest or the Arena's screen is the game's place; and from
    // there the loads and the unknown keep what was last known
    static int front_last = 1;
    const bool unplaced = s.place < 0;
    if (!unplaced) front_last = s.front_end;
    // (out of a quest, to a town or the title: no lock-on left on for the next hunt)
    if ((s.place == GameState::PLACE_TOWN || s.place == GameState::PLACE_OTHER) && LockOn()) {
        SetLockOn(false);
        LogInfo("lock-on: off (the quest is over)");
    }
    if (s.place==GameState::PLACE_TOWN && s.menu==0) context |= 1;
    // (0.4.60) the quest counter's board on the top screen (OneScreen::QuestBoardBits): 0x400000 one of its pages,
    // 0x800000 its levels' page; the touch controls show their up and down keys for it, and the rank's switch
    if (s.place==GameState::PLACE_TOWN && s.menu==1) context |= static_cast<int>(OneScreen::QuestBoardBits() & 3) << 22;
    // (0.2.0-beta 152) and on its levels' page the rank button the game shows: 0x1000000 the blue «Bajo» (the high rank's
    // page), 0x2000000 the red «Alto» (the low rank's), for the app's own key drawn as it
    if (s.place==GameState::PLACE_TOWN && s.menu==1) context |= static_cast<int>(OneScreen::QuestBoardBits() >> 2 & 3) << 24;
    // (0.4.40) A line said during the hunt itself (a guest hunter's, the Caravaneer's: "¡Prepárate para vértelas…!")
    // leaves the hunt's controls as they are: the hunter goes on fighting, and A (an attack button) still moves the line
    // on when it waits for it. Only a talk outside the hunt's own state (town, camp menus) is the controls' dialog.
    const bool hunt_line = s.place==GameState::PLACE_QUEST && s.menu==0 &&
                           rd8(ctx, QUEST_HUD + HUD_STATE) == HUD_HUNTING;
    if ((s.place==GameState::PLACE_TOWN || s.place==GameState::PLACE_QUEST) && !s.front_end &&
        dialog_drawn_at && frames-dialog_drawn_at<=2 && !hunt_line) context = 2;
    // (0.0.1, Zax: «ese caravanero con pad izquierda y derecha, encargada de gremio no nada de pad») a talk that asks
    // says so (0x40000000): the app's pad shows its left and right keys in it, and in no other talk. Until now the app
    // took any talk left waiting 1.5 s for a question, and the keys came up over anyone's lines.
    if (TalkAsks(ctx, dialog_drawn_at && frames-dialog_drawn_at<=2) && (context & 2) != 0) context |= 0x40000000;
    // (0.2.0-beta 171, Zax: «cuando se dialoga, que el botón de mano se convierta en nube de diálogo hasta terminar») a
    // line said during the hunt itself leaves the hunt's controls, and says so (0x4000000): the app draws its hand key
    // (interact) as the speech bubble while it lasts. Held 0.4 s past the last frame the window was drawn in, so the
    // key does not blink back to the hand between two lines of the same talk.
    {
        static u64 line_until = 0;
        if (hunt_line && !s.front_end && dialog_drawn_at && frames-dialog_drawn_at<=2) line_until = HostNs() + 400'000'000ull;
        if (line_until != 0 && s.place==GameState::PLACE_QUEST && !s.front_end && (context & 2) == 0) {
            if (HostNs() < line_until) context |= 0x4000000;
            else line_until = 0;
        } else if (s.place!=GameState::PLACE_QUEST) {
            line_until = 0;
        }
    }
    if (s.place==GameState::PLACE_TOWN && s.menu==1 && box_frame_at && frames-box_frame_at<=1) context |= 512;
    // (0.0.5a, Zax, with the town's arrival seen from the sky and the menu pad over it: «en cinemáticas también está
    // presente, quitarlo») a scene's own camera on the screen (the one the game's Skip goes with) and no talk in it is a
    // cinematic for the app (32): «Saltar» and the gear alone. Before, only a scene the game lets skip, or a film, said so.
    if (scene_camera_frame && frames - scene_camera_frame <= 2 && (context & 2) == 0) context |= 32;
    // Only inspect inventory/list cursors while the game routes HID to a menu.
    if (s.menu == 1 && (s.place == GameState::PLACE_TOWN || s.place == GameState::PLACE_QUEST) &&
        (context & 2) == 0) context |= 0x1000;
    if (OneScreen::ConfirmationOpen(ctx)) {
        context=(context & ~0x1f00) | 0x200002;
        s.menu=1;
    } else if ((context & 0x1f00) && box_full_window.Known() && rd8(ctx,box_full_window+4)) context &= ~0x1f00;
    // (0.0.6, Zax's phone: the run key over «¿Quieres guardar tu progreso?» on the way back to town) the game's «Sí» and
    // «No» bound in any of the four slots, out of a talk: a yes / no of the game, said as 0x200000 (the app shows no run
    // key and no quest board's keys under it). ConfirmationOpen above asks for them in the first two slots only.
    {
        const u32 plates = OneScreen::AnswerPlates(ctx);
        // (0.0.6) or the save's own window (its pieces, OneScreen's Frame): no run key over it either
        const bool answers = ((context & 2) == 0 && (plates & 0x100) != 0) || OneScreen::SaveWindowShown();
        if (answers) context |= 0x200000;
        static u32 plates_before = ~0u;
        static int plates_lines = 0;
        if (plates != plates_before && plates_lines < 24) {  // (a few lines a session: which slots the game's yes / no uses)
            plates_before = plates, ++plates_lines;
            LogInfo("yes / no: plates 0x{:X}, kinds {:08X}, place {}, menu {}, talk {}{}", plates, OneScreen::PromptKinds(ctx),
                    static_cast<int>(s.place), s.menu, (context & 2) != 0 ? 1 : 0, answers ? " (the app's run key hides)" : "");
        }
    }
    // (171, Zax's video: going into the house, the menu pad came up over the loading picture) a load says so (0x20000000:
    // the app shows no pad over it); before, a load was «nothing known», which is where the app shows its menu pad
    // (0.0.5c, Zax: «cuando se ponga pause que los botones ya no se encuentre presente solo para quitar el pause») the
    // game paused from its START menu (Menú › Pausa, solo): the list goes, its touch screen stays (OneScreen's
    // HuntStartPanelShown) and the HUD is no longer the menu's. Said (0x80000) once that has held 0.4 s, so the menu's
    // own way out (its touch screen fading after the list) is not taken for it: the app then shows its gear and one key,
    // the one that takes the pause away. Found on Zax's phone: the Start list's row 6 of 7 on its first page is «Pausa»
    {
        static int start_row = -1, start_rows = 0, start_page = -1;
        static u64 paused_since = 0;
        if (s.place != GameState::PLACE_QUEST) start_row = -1;
        else if (GAME_MENU.Known() && rd8(ctx, GAME_MENU + GAME_MENU_OPEN) && rd8(ctx, GAME_MENU) == 0 &&
                 rd8(ctx, GAME_MENU + 11) == 0) {
            start_rows = rd16(ctx, GAME_MENU + 12);
            start_page = rd8(ctx, GAME_MENU + 17);
            start_row = rd16(ctx, GAME_MENU + 20);
        }
        const bool looks = !hold && s.place == GameState::PLACE_QUEST && !s.front_end && s.menu == 0 &&
                           (context & 2) == 0 && start_page == 0 && start_rows == 7 && start_row == 6 &&
                           OneScreen::HuntStartPanelShown();
        if (!looks) paused_since = 0;
        else if (paused_since == 0) paused_since = HostNs();
        if (paused_since != 0 && HostNs() - paused_since >= 400'000'000ull) {
            context |= 0x80000;
            static bool said = false;
            if (!said) { LogInfo("state: the game is paused (Menú › Pausa): the app shows the key to resume"); said = true; }
        }
    }
    context_actions.store(hold ? 0x20000000 : s.front_end ? 0 : context, std::memory_order_relaxed);
    PublishMenuCursor(hold ? MenuCursor{} : ReadMenuCursor(ctx,s,context));
    // every part where it is drawn, or (not drawn now) where it would be: the HUD's 400 pixels centred in a wider
    // picture, the part moved by its side's edge (hud_edges) and the player's offset
    const float width = WideRows() ? static_cast<float>(WideRows()) : static_cast<float>(TOP_ROWS);
    {
        std::lock_guard lock(map_view_mutex);
        map_viewport={map_visible_fraction.l*width,map_visible_fraction.t*LCD_COLUMNS,
                      map_visible_fraction.r*width,map_visible_fraction.b*LCD_COLUMNS};
        // (hud_visible) only a cut worth it (more than 8 of its pixels): the slight overscan of a phone is not one
        if ((map_visible_fraction.r - map_visible_fraction.l) * width < width - 8.0f) {
            hud_visible[0] = map_visible_fraction.l * width, hud_visible[1] = map_visible_fraction.r * width;
        } else {
            hud_visible[0] = hud_visible[1] = 0;
        }
        // (0.0.7a) the menus as on the base's picture (536 across), smaller on a screen that shows less of it
        hud_shrink = std::min(1.0f, (hud_visible[1] > hud_visible[0] ? hud_visible[1] - hud_visible[0] : width) / kBaseRows);
        OneScreen::SetMenuShrink(hud_shrink);
        s.map_view[0]=map_viewport.l;s.map_view[1]=map_viewport.t;
        s.map_view[2]=map_viewport.r;s.map_view[3]=map_viewport.b;
    }
    s.top_width = static_cast<int>(width);
    for (int k = 0; k < HUD_PART_COUNT; ++k) {
        // its box: its objects' drawn in the last frames, or its first object's
        float box[4] = {1e9f, 1e9f, -1e9f, -1e9f};
        int first = -1;
        for (int i = 0; i < HUD_OBJECT_COUNT; ++i) {
            const HudObject& o = HUD_OBJECTS[i];
            if (o.part != k || o.x1 <= o.x0) {
                continue;
            }
            if (first < 0) {
                first = i;
            }
            if (hud_object_drawn_at[i] != 0 && frames - hud_object_drawn_at[i] <= HUD_PART_FRAMES) {
                box[0] = std::min(box[0], o.x0), box[1] = std::min(box[1], o.y0);
                box[2] = std::max(box[2], o.x1), box[3] = std::max(box[3], o.y1);
            }
        }
        if (box[2] < box[0] && first >= 0) {
            const HudObject& o = HUD_OBJECTS[first];
            box[0] = o.x0, box[1] = o.y0, box[2] = o.x1, box[3] = o.y1;
        }
        GameState::HudPart& out = s.hud[k];
        out.shown = hud_drawn_at[k] != 0 && frames - hud_drawn_at[k] <= HUD_PART_FRAMES ? 1 : 0;
        out.seen = hud_drawn_at[k] != 0 ? 1 : 0;
        out.offset[0] = options.hud_dx[k];
        out.offset[1] = options.hud_dy[k];
        const float wide = (width-TOP_ROWS)*.5f;
        const float origin = wide + (options.hud_edges ? HUD_SIDE[k] * (hud_shrink < 1.0f ? kBaseEdge : wide) : 0);
        const float px = HudPivot(k,false), py = HudPivot(k,true);
        out.scale = options.hud_scale[k];
        out.pivot[0] = px + origin;
        out.pivot[1] = py;
        for (int j=0; j<4; ++j) {
            const bool vertical = (j&1) != 0;
            const float local = box[j] + (j >= 2 ? 1.0f : 0.0f);
            out.rect[j] = (out.pivot[j&1] + (local-(vertical?py:px))*out.scale + out.offset[j&1])
                / (vertical ? LCD_COLUMNS : width);
        }
        // (0.0.7a) as drawn: as on Zax's phone, made smaller about the middle (OneScreen's menu_shrink)
        if (k != HUD_MAP && hud_shrink < 1.0f)
            for (float& r : out.rect) r = 0.5f + (r - 0.5f) * hud_shrink;
    }
    if (s.place==GameState::PLACE_QUEST && s.menu==0 && !s.front_end) {
        if (map_tiles.valid() && frames-map_tile_frame<=1) { live_map_tiles=map_tiles;map_seen_frame=frames; }
        else if (frames-map_seen_frame>HUD_PART_FRAMES) live_map_tiles={};
        if (live_map_tiles.valid()) {
            auto& part=s.hud[HUD_MAP];
            const auto layout=QuestMap::place(live_map_tiles,map_viewport,options.hud_scale[HUD_MAP],
                                            options.hud_dx[HUD_MAP],options.hud_dy[HUD_MAP]);
            part.pivot[0]=live_map_tiles.l;part.pivot[1]=live_map_tiles.t;
            part.scale=layout.scale;part.offset[0]=layout.dx;part.offset[1]=layout.dy;
            part.rect[0]=layout.bounds.l/width;part.rect[2]=layout.bounds.r/width;
            part.rect[1]=layout.bounds.t/LCD_COLUMNS;part.rect[3]=layout.bounds.b/LCD_COLUMNS;
            part.shown=part.seen=1;s.quest_map_measured=1;
        } else if (s.menu==0 && app_map_choice.Shown()>=0) {
            // (0.2.0-beta) the map panel the app draws itself (GameState::map_slot): top right of the picture, 36% of its
            // height at the editor's size 1 (its own shape, two slots of the touch screen), moved and sized as any part,
            // kept inside what the window shows
            s.map_slot=app_map_choice.Shown();
            auto& part=s.hud[HUD_MAP];
            const float k=std::clamp(options.hud_scale[HUD_MAP],0.4f,2.5f);
            const float h=0.36f*LCD_COLUMNS*k, w=h*static_cast<float>(PANEL_SLOT_WIDTH)/(2.0f*PANEL_SLOT_HEIGHT);
            const float vl=map_viewport.l+3,vt=map_viewport.t+3,vr=map_viewport.r-3,vb=map_viewport.b-3;
            const float left=std::clamp(vr-w+options.hud_dx[HUD_MAP],vl,std::max(vl,vr-w));
            const float top=std::clamp(vt+options.hud_dy[HUD_MAP],vt,std::max(vt,vb-h));
            part.rect[0]=left/width;part.rect[2]=(left+w)/width;
            part.rect[1]=top/LCD_COLUMNS;part.rect[3]=(top+h)/LCD_COLUMNS;
            part.shown=part.seen=1;s.quest_map_measured=1;
        }
    } else { live_map_tiles={};map_tiles={};map_tile_frame=map_seen_frame=0; }
    if (s.place!=GameState::PLACE_QUEST && app_map_choice.Shown()>=0) app_map_choice={};
    // the item bar's touch zone: the bar itself (the selection, its name and count), where the part is, but not the
    // coating or the ammo above it, whose place a bow's or a bowgun's touch controls use (the part's box has them)
    const GameState::HudPart& bar = s.hud[HUD_ITEMS];
    if (bar.shown && !(options.hud_hidden >> HUD_ITEMS & 1)) {  // (hidden: no touch zone where nothing is seen)
        constexpr float limits[] = {273,193,378,239}; // selection and name; exclude ammo
        s.item_bar_shown = 1;
        for (int j=0; j<4; ++j) {
            const int axis = j&1;
            const float pixel = bar.pivot[axis]+bar.offset[axis]+(limits[j]-HudPivot(HUD_ITEMS,axis!=0))*bar.scale;
            s.item_bar[j] = std::clamp(pixel/(axis ? LCD_COLUMNS : width),0.0f,1.0f);
        }
    } else {
        s.item_bar_shown = scene != 0 ? 0 : -1;
    }
    if (options.quick_items) {
        s.items_slot = items_choice.Shown();
        s.items_wide = s.items_slot >= 0 && items_wide_shown ? 1 : 0;
    }
    s.touch_items_slot = touch_items_choice.Shown();
    s.signal_slot = s.place == GameState::PLACE_QUEST && s.menu == 0 && frames - quest_panels_frame <= 3 ? quest_signal_slot : -1;
    s.target_kind = s.place == GameState::PLACE_QUEST ? target_kind_now.load(std::memory_order_relaxed) : -1;
    s.target_next_kind = s.place == GameState::PLACE_QUEST ? target_next_kind_now.load(std::memory_order_relaxed) : -1;
    s.touch_items_wide = s.touch_items_slot >= 0 && touch_items_wide ? 1 : 0;
    std::lock_guard lock(game_state_mutex);
    if (hold) {
        s.menu = game_state.menu;
        s.place = game_state.place;
        s.front_end = game_state.front_end;
    }
    if (unplaced) s.front_end = front_last;
    quest_hud_visible = s.place == GameState::PLACE_QUEST && s.menu == 0 && !s.front_end;
    {   // (0.4.40) each quest its own lines in the log about the map (an Arena first used them all up: a caravan
        // quest's map said nothing in Zax's runs)
        static int was_place = -1;
        if (s.place == GameState::PLACE_QUEST && was_place != GameState::PLACE_QUEST) {
            ++hud_quest_epoch;
            quest_map_reports = 0;
            quest_map_report_key = ~u64{0};
            LogInfo("hud map: quest {} begins (its map's lines follow)", hud_quest_epoch);
        }
        was_place = s.place;
    }
    game_state = s;
    if (options.trace_state && (s.place != game_state_logged.place || s.menu != game_state_logged.menu ||
                                s.weapon != game_state_logged.weapon ||
                                s.weapon_drawn != game_state_logged.weapon_drawn ||
                                s.bow_type != game_state_logged.bow_type ||
                                (options.trace_state_actions && s.action != game_state_logged.action) ||
                                s.item_bar_shown != game_state_logged.item_bar_shown ||
                                (s.item_bar_shown == 1 && (std::fabs(s.item_bar[0] - game_state_logged.item_bar[0]) > 0.01f ||
                                                           std::fabs(s.item_bar[1] - game_state_logged.item_bar[1]) > 0.01f)))) {
        LogInfo("state: frame {} {} (area {:08X})", s.frame, FormatGameState(s), scene);
        game_state_logged = s;
    }
}

// ── The lock-on (the app's touch controls: the Lock-on button; a controller's right stick click) ──
//
// While it is on, the quest camera turns toward a large monster every frame, eased, as in the newer
// games (the MHGU port's hle/mousecam.c), from the same hook as the mouse. The monster is the one the
// Target Cam has chosen (sMhCamera+0xed5: the n-th large monster, as 0x00bfea8c counts them), else the
// nearest large monster; only one in the hunter's area of the map and not dead, as the game's own L to
// the target (0x00bff694) asks. The angles are the game's (0x00c040fc, the camera's turn to its target):
// the yaw of the vector from the monster to the hunter, the pitch toward the monster from 170 units above
// the hunter's feet. A turn by hand (the drag, the C-stick, the D-pad) stops the following for a moment. With no
// monster to follow (another area, too far, a cart to camp) it stays on and waits, as the MHGU port's lock-on.
GameAddr SENEMY{0x00f32004};         // sEnemy*: 32 monster slots at +0x18 (0x0068fb9c)

constexpr u32 ENEMY_SLOTS = 0x18, ENEMY_SLOT_COUNT = 32;
constexpr u32 EM_INFO = 0xe28;             // monster: its status block
constexpr u32 INFO_KIND = 0x1c0;           // u8: its row of the monster table
constexpr u32 INFO_AREA = 0x14c;           // u8: the area of the map it is in
constexpr u32 INFO_STATE = 0x1ca;          // u8: 0xb, 0xe dead; 0xc with +0x1cb 0xff captured (0x0094d770)
GameAddr MONSTER_TABLE{0x00f3a020};  // [[[[table] + 4*kind]]]: bit 0 a large monster (0x0068882c)
constexpr u32 UNIT_POSITION = 0xd00;       // a unit's place (x, y, z floats; fps-observables.md)
constexpr u32 HUNTER_POINT = 0x10;         // [hunter+0xe30]+0x10: the hunter's place, as the camera reads it
constexpr u32 GAME_CONTROL_AREA = 0xc90;   // u32: the hunter's area of the map
constexpr u32 CAMERA_TARGET = 0xed5;       // u8: the Target Cam's monster, 1.., 0 none
constexpr float LOCK_EYE = 170.0f;         // the game's height of the eye above the hunter's feet
constexpr float LOCK_AIM = 90.0f;          // the camera aims this far above the monster's feet
// Looking up at a monster above the hunter (one flying: a Seltas Queen, a Rathalos in the air) the camera tilts at most
// about this far, eased toward it (a soft limit: tanh): the whole way up showed the sky from the ground, the hunter at
// the screen's foot (4u-native #62 of 1.0). Below the hunter, and up to a few degrees above, it follows as before.
constexpr float LOCK_UP_SOFT = 0x0c00;     // camera units (65536 a turn): 16.9 degrees
constexpr float LOCK_TAU = 0.12f;          // seconds to turn ~63% of the way (eased)
constexpr float LOCK_RANGE = 6000.0f;      // a monster farther than this is not followed
constexpr float LOCK_NEAR0 = 120.0f, LOCK_NEAR1 = 380.0f;  // under the monster the camera holds still
constexpr s64 LOCK_AFTER_TURN = 600'000'000;  // ns after a turn by hand before following again
std::atomic<bool> lock_on{false};          // SetLockOn
std::atomic<int> gs_candidate{-1};
std::atomic<s64> gs_sampled_at{0};
std::atomic<int> target_cam_now{-1};       // TargetCamMonster: the camera's CAMERA_TARGET each frame of a hunt
std::atomic<s64> lock_followed_at{0};      // steady ns when the camera last turned to a monster
s64 lock_hand_at = 0;                      // steady ns of the last turn by hand
u32 lock_monster = 0;                      // the monster followed last
double lock_time = 0;                      // emulated seconds of the last step
u32 view_yaw = 0;                          // the quest camera's yaw as drawn (its rig's), at its last step
// (Project ZAX) The focus on the monster (FocusStep, below): while it holds, the quest camera follows `focus_monster` as
// the lock-on would (behind the hunter, toward the monster), whether the lock-on is on or not.
bool focus_camera = false;
u32 focus_monster = 0;

/// A pointer the game keeps to its own data: the code's data and bss, the application heap, or the linear heap
/// (the monster table's rows live there).
bool DataPointer(u32 p) {
    return (p & 3) == 0 && ((p >= 0x00100000 && p < 0x01200000) || (p >= 0x08000000 && p < 0x10000000) ||
                            (p >= 0x14000000 && p < 0x1c000000) || (p >= 0x30000000 && p < 0x38000000));
}

/// Whether `monster` (any unit of sEnemy's) is a large monster, and its status block. The game's own test
/// (0x0091dee8 and 0x0068882c): bit 0 of [[[[0x00f3a020] + 4*row]]].
bool LargeMonster(RCtx* ctx, u32 monster, u32* info_out) {
    const u32 info = HeapPointer(monster) ? rd32(ctx, monster + EM_INFO) : 0;
    const u32 table = HeapPointer(info) ? rd32(ctx, MONSTER_TABLE) : 0;
    const u32 entry = DataPointer(table) ? rd32(ctx, table + 4 * rd8(ctx, info + INFO_KIND)) : 0;
    const u32 row = DataPointer(entry) ? rd32(ctx, entry) : 0;
    if (!DataPointer(row)) {
        return false;
    }
    *info_out = info;
    return (rd32(ctx, row) & 1) != 0;
}

/// The Target Cam's monster's row of the monster table (INFO_KIND), -1 none: the `chosen`-th large monster, counted as the
/// game counts them (LockTarget: every large monster of sEnemy's slots, wherever it is).
int TargetCamKind(RCtx* ctx, u32 chosen) {
    const u32 enemies = chosen != 0 ? rd32(ctx, SENEMY) : 0;
    if (!HeapPointer(enemies)) {
        return -1;
    }
    u32 large = 0;
    for (u32 i = 0; i < ENEMY_SLOT_COUNT; ++i) {
        u32 info = 0;
        if (LargeMonster(ctx, rd32(ctx, enemies + ENEMY_SLOTS + 4 * i), &info) && ++large == chosen) {
            return rd8(ctx, info + INFO_KIND);
        }
    }
    return -1;
}

// (0.2.0-beta, Zax: «no funciona independiente, depende tanto de la barra inferior… que funcione como el video, que se
// marque y se desmarque con su mira») The Target Cam without its touch panel. The game keeps it only while the player's
// layout has the panel: its driver (0x00b94804, each frame of the quest HUD) asks for it (0x00b84ee8, type 13) and,
// without it, reads neither the panel's taps nor the request byte (HUD_TARGET_REQUEST), and puts sCamera+0xed5 and the
// panel's two marks (QuestHud+0x274, +0x275) back to 0 whenever the camera has a monster (0x00b948b0). The port's
// button (and a pad's target button) then marks by itself, by the panel's rules (0x00b8d024): the Target Cam's monsters
// are the first two large ones (0x00c03b2c); one can be chosen once the hunter has found it, its status +0x34c 1 or 2,
// remembered by its number +0x1c4 while a monster of sEnemy's slots has it (the panel's two entries, +0x276 and
// +0x278); a tap with one found marks it or lets it go, with two goes to the first, the second, none, and one not found
// gets the "no" sound; the marked one is let go of once it is no longer found. The choice (free_target) goes back into
// sCamera+0xed5 in the camera's own update (FreeTargetStep, from turnByInput), before the camera's L step reads it
// (0x00bff694, called after turnByInput) and before the lock-on's step.
constexpr u32 INFO_FOUND = 0x34c;            // u8: 1 or 2 once the hunter has found the monster (0x00b8d140)
constexpr u32 INFO_NUMBER = 0x1c4;           // u16: the monster's number, the panel's entries (0x00b8d198)
constexpr u32 HUD_TARGET_MARKS = 0x274;      // u8[2]: the panel's marks on its two monsters (0x00b8d298)
GameAddr FN_PLAY_SOUND_UI{0x002fae88};       // (the sound manager, sound) in the bank of the Target Cam's "on"
constexpr u32 SOUND_TARGET_ON = 0xd0;        // FN_PLAY_SOUND_UI's (0x00b8d474)
constexpr u32 SOUND_TARGET_OFF = 2, SOUND_TARGET_NO = 3;  // FN_PLAY_SOUND's (0x00b8d45c, 0x00b8d444)
u8 free_target = 0;                          // the port's own choice: n, the n-th large monster; 0 none
u16 free_found[2] = {0xffff, 0xffff};        // the numbers of the monsters found, 0xffff none
u8 panel_target_last = 0;                    // sCamera+0xed5 the last frame the layout had the panel
bool target_panel_last = true;               // whether the layout had it last frame

/// The port's own mark put back right after the quest HUD's driver has taken it away (without the panel it does so each
/// frame, before the HUD's panels run): from the panels' update (QuestPanels), for the frames the camera's turnByInput
/// does not run (a camera mode of the game's own), when the camera's L step would read the driver's 0.
void FreeTargetHold(RCtx* ctx) {
    const u32 camera = rd32(ctx, SCAMERA_INSTANCE);
    if (free_target != 0 && HeapPointer(camera) && !TargetPanelInLayout(ctx) &&
        rd8(ctx, camera + CAMERA_TARGET) != free_target) {
        wr8(ctx, camera + CAMERA_TARGET, free_target);
    }
}

/// The sound FreeTargetStep asked for, at the pad update after it (where the port's other sounds play).
void TargetFreeSound(RCtx* ctx) {
    if (target_free_sound == 0) {
        return;
    }
    const u32 manager = rd32(ctx, SOUND_MANAGER);
    if (manager != 0 && (target_free_sound_fn != FN_PLAY_SOUND_UI || FN_PLAY_SOUND_UI.Known())) {
        CallGame(ctx, target_free_sound_fn, {manager, target_free_sound});
    }
    target_free_sound = 0;
}

/// The Target Cam's two monsters as its panel sees them, the port's own mark while the layout has no panel (above), and
/// the monster the app's button shows unmarked (GameState::target_next_kind). Each frame of the main camera, before the
/// lock-on's step.
void FreeTargetStep(RCtx* ctx, u32 camera) {
    u16 number[2] = {0xffff, 0xffff};
    int kind[2] = {-1, -1};
    bool found[2] = {false, false};
    u32 large = 0;
    const u32 enemies = rd32(ctx, SENEMY);
    if (HeapPointer(enemies)) {
        // an entry whose monster has left the slots is let go of (0x00b8d094: any monster of the 32 with that number)
        for (u16& entry : free_found) {
            bool there = false;
            for (u32 i = 0; i < ENEMY_SLOT_COUNT && entry != 0xffff && !there; ++i) {
                const u32 monster = rd32(ctx, enemies + ENEMY_SLOTS + 4 * i);
                const u32 info = HeapPointer(monster) ? rd32(ctx, monster + EM_INFO) : 0;
                there = HeapPointer(info) && rd16(ctx, info + INFO_NUMBER) == entry;
            }
            if (!there) {
                entry = 0xffff;
            }
        }
        for (u32 i = 0; i < ENEMY_SLOT_COUNT && large < 2; ++i) {
            u32 info = 0;
            if (!LargeMonster(ctx, rd32(ctx, enemies + ENEMY_SLOTS + 4 * i), &info)) {
                continue;
            }
            number[large] = static_cast<u16>(rd16(ctx, info + INFO_NUMBER));
            kind[large] = rd8(ctx, info + INFO_KIND);
            found[large] =
                number[large] != 0xffff && (number[large] == free_found[0] || number[large] == free_found[1]);
            const u8 status = rd8(ctx, info + INFO_FOUND);
            // found now: remembered in a free entry (0x00b8d1c4)
            if (!found[large] && number[large] != 0xffff && (status == 1 || status == 2)) {
                for (u16& entry : free_found) {
                    if (entry == 0xffff) {
                        entry = number[large];
                        found[large] = true;
                        break;
                    }
                }
            }
            ++large;
        }
    } else {
        free_found[0] = free_found[1] = 0xffff;
    }
    const bool panel = TargetPanelInLayout(ctx);
    if (panel) {
        // the game's own Target Cam. A mark of the port's goes to the panel when the panel is put back in the layout
        if (free_target != 0) {
            wr8(ctx, QUEST_HUD + HUD_TARGET_MARKS + free_target - 1, 1);
            wr8(ctx, camera + CAMERA_TARGET, free_target);
            free_target = 0;
        }
        target_free_tap = false;
        panel_target_last = rd8(ctx, camera + CAMERA_TARGET);
    } else {
        if (target_panel_last && free_target == 0) {
            free_target = panel_target_last;  // (the panel just taken out of the layout: its mark stays)
        }
        panel_target_last = 0;
        if (target_free_tap) {
            target_free_tap = false;
            const int count = (large > 0 && found[0] ? 1 : 0) + (large > 1 && found[1] ? 1 : 0);
            int want;
            if (count == 2) {  // (the first, the second, none)
                want = free_target == 0 ? 1 : free_target == 1 ? 2 : 0;
            } else {  // (the one found, on and off; with none found, the first: "no")
                const int only = large > 1 && found[1] && !found[0] ? 2 : 1;
                want = free_target == only ? 0 : only;
            }
            if (want == 0) {
                if (free_target != 0) {
                    target_free_sound = SOUND_TARGET_OFF, target_free_sound_fn = FN_PLAY_SOUND;
                }
                free_target = 0;
            } else if (want <= static_cast<int>(large) && found[want - 1]) {
                free_target = static_cast<u8>(want);
                target_free_sound = SOUND_TARGET_ON, target_free_sound_fn = FN_PLAY_SOUND_UI;
            } else {
                target_free_sound = SOUND_TARGET_NO, target_free_sound_fn = FN_PLAY_SOUND;
            }
            LogInfo("target cam (no panel in the layout): {}", free_target != 0
                        ? fmt::format("monster {} (kind {})", free_target, kind[free_target - 1])
                        : want != 0 ? std::string("monster not found yet") : std::string("none"));
        }
        if (free_target != 0 && (free_target > large || !found[free_target - 1])) {
            free_target = 0;  // (gone, or no longer found: let go of, as the panel does)
        }
        if (rd8(ctx, camera + CAMERA_TARGET) != free_target) {
            wr8(ctx, camera + CAMERA_TARGET, free_target);
        }
    }
    target_panel_last = panel;
    target_next_kind_now.store(found[0] ? kind[0] : found[1] ? kind[1] : -1, std::memory_order_relaxed);
}

/// The monster to follow (see above), or 0. `hx`, `hz`: the hunter's place.
u32 LockTarget(RCtx* ctx, u32 camera, float hx, float hz) {
    const u32 enemies = rd32(ctx, SENEMY);
    const u32 control = rd32(ctx, GAME_CONTROL);
    if (!HeapPointer(enemies) || !HeapPointer(control)) {
        return 0;
    }
    const u32 area = rd32(ctx, control + GAME_CONTROL_AREA);
    const u32 chosen = rd8(ctx, camera + CAMERA_TARGET);
    u32 large = 0, best = 0;
    float best_d = LOCK_RANGE * LOCK_RANGE, current_d = -1;
    for (u32 i = 0; i < ENEMY_SLOT_COUNT; ++i) {
        const u32 monster = rd32(ctx, enemies + ENEMY_SLOTS + 4 * i);
        u32 info = 0;
        if (!LargeMonster(ctx, monster, &info)) {
            continue;
        }
        ++large;  // (the Target Cam counts the large monsters, as 0x00bfea8c)
        const u8 state = rd8(ctx, info + INFO_STATE);
        const bool dead = state == 0xb || state == 0xe || (state == 0xc && rd8(ctx, info + INFO_STATE + 1) == 0xff);
        if (dead || rd8(ctx, info + INFO_AREA) != area) {
            continue;
        }
        if (chosen != 0) {
            if (large == chosen) {
                return monster;
            }
            continue;
        }
        const float dx = ReadF32(ctx, monster + UNIT_POSITION) - hx;
        const float dz = ReadF32(ctx, monster + UNIT_POSITION + 8) - hz;
        const float d = dx * dx + dz * dz;
        if (!std::isfinite(d)) {
            continue;
        }
        if (monster == lock_monster && d < LOCK_RANGE * LOCK_RANGE) {
            current_d = d;
        }
        if (d < best_d) {
            best_d = d;
            best = monster;
        }
    }
    if (chosen == 0 && current_d >= 0 && best != lock_monster && best_d >= current_d * 0.49f) {
        return lock_monster;  // (another one only when clearly nearer: no back and forth)
    }
    return best;
}

// (0.2.0-beta, Zax: «al mantener [Fijar] quiero que funcione como la propuesta que me diste: cabeza, cola, cuerpo, ala,
// piernas, algo así tipo Outlanders») The lock-on's part. MH4U's large monsters are rigged alike (their models,
// enemy\emNNN\mod\emNNN: the numbers of the bones): joint number 3 is the head; 140 and on, the tail from its root to its
// tip; 10-13 the left forelimb from the shoulder (6-9 the right one); 19-22 the left hind leg from the hip to the foot
// (15-18 the right one). A joint's number is the one its motions know it by (+0x97), its place in the world is its
// matrix's at +0x38 (zax_drink_legs_game.inc). The body stays the middle of the model's bounding sphere, as before. The
// forelimbs are wings on most monsters (spread sideways in the model's own pose) and arms on 22 skeletons (hanging down,
// the list below: each the hash of its joints' parents, mirrors and numbers, as focus_legs_shape's); a forelimb shorter
// than 0.4 of the hind leg is no part of its own (a stub). The part aimed at: its middle joint (the tail's, the wing's
// or arm's 12 / 8, the leg's knee 20 / 16, the head's 3), on the side that was nearer when it was chosen.
constexpr u32 JOINT_WORLD_X = 0x38, JOINT_WORLD_Z = 0x40;
constexpr u32 kArmSkeletons[] = {0x67dee147, 0x6ec21aad, 0xa5e1abcd, 0xadb2c8ca, 0xe9134fbb, 0x98a62426, 0xd55c0984,
                                 0x4ce47b52, 0xf21c404e, 0xe39ae240, 0x00bf82f4, 0x6ef6e99d, 0xed0833da, 0x4822a690,
                                 0xd068bfc1, 0x214eacd5, 0x9d2d7ea4, 0x09bab917, 0xc2dd0e42, 0xb3d366b9, 0x16188a20,
                                 0x0910e6c4};
struct MonsterParts {
    u32 monster = 0, count = 0, list = 0;
    int head = -1, tail = -1, limb[2] = {-1, -1}, leg[2] = {-1, -1};  // joints' places in the list, -1 none
    bool arms = false;
};
MonsterParts lock_parts;                        // the parts of the monster the lock-on follows or would follow
std::atomic<int> lock_part{Port::Hooks::LOCK_PART_BODY};  // SetLockPart
int lock_part_side = -1;                        // a forelimb's or a leg's side: 0 left, 1 right, -1 the nearer
std::atomic<int> lock_parts_info{0};            // LockPartsInfo

/// A joint's place in the world.
bool JointPoint(RCtx* ctx, u32 list, int joint, float* p) {
    const u32 j = list + static_cast<u32>(joint) * JOINT_SIZE;
    p[0] = ReadF32(ctx, j + JOINT_WORLD_X), p[1] = ReadF32(ctx, j + JOINT_WORLD_Y), p[2] = ReadF32(ctx, j + JOINT_WORLD_Z);
    return std::isfinite(p[0] + p[1] + p[2]);
}

/// The parts of `monster` (see above), found once a monster (and again if its joints change).
const MonsterParts& FindParts(RCtx* ctx, u32 monster) {
    MonsterParts& m = lock_parts;
    const u32 count = HeapPointer(monster) ? rd32(ctx, monster + MODEL_JOINTS) : 0;
    const u32 list = HeapPointer(monster) ? rd32(ctx, monster + MODEL_JOINT_LIST) : 0;
    if (m.monster == monster && m.count == count && m.list == list) {
        return m;
    }
    m = MonsterParts{};
    m.monster = monster, m.count = count, m.list = list;
    if (count < 4 || count >= 255 || !HeapPointer(list)) {
        return m;
    }
    int at[256];
    std::fill(std::begin(at), std::end(at), -1);
    u32 shape = 2166136261u;
    for (u32 i = 0; i < count; ++i) {
        const u32 joint = list + i * JOINT_SIZE;
        const u32 number = rd8(ctx, joint + JOINT_NUMBER);
        if (at[number] < 0) {
            at[number] = static_cast<int>(i);
        }
        shape = (shape ^ (rd8(ctx, joint + JOINT_PARENT) | static_cast<u32>(rd8(ctx, joint + JOINT_MIRROR)) << 8 |
                          number << 16)) * 16777619u;
    }
    m.head = at[3];
    int tail[20], tails = 0;
    for (int number = 140; number < 160; ++number) {
        if (at[number] >= 0) tail[tails++] = at[number];
    }
    m.tail = tails > 0 ? tail[tails / 2] : -1;
    // a chain's length (its bones', whatever its pose) and its joint to aim at: `want`, else the last (or first) there
    const auto chain = [&](const int (&numbers)[4], int want, bool last, int* joint) {
        float length = 0, before[3] = {}, p[3];
        bool any = false;
        *joint = at[want];
        for (const int number : numbers) {
            if (at[number] < 0 || !JointPoint(ctx, list, at[number], p)) continue;
            if (any) length += std::sqrt((p[0] - before[0]) * (p[0] - before[0]) + (p[1] - before[1]) * (p[1] - before[1]) +
                                         (p[2] - before[2]) * (p[2] - before[2]));
            if (*joint < 0 || (last && at[want] < 0)) *joint = at[number];
            std::copy(p, p + 3, before);
            any = true;
        }
        return length;
    };
    float limb_length[2], leg_length[2];
    limb_length[0] = chain({10, 11, 12, 13}, 12, true, &m.limb[0]);
    limb_length[1] = chain({6, 7, 8, 9}, 8, true, &m.limb[1]);
    leg_length[0] = chain({19, 20, 21, 22}, 20, false, &m.leg[0]);
    leg_length[1] = chain({15, 16, 17, 18}, 16, false, &m.leg[1]);
    for (int side = 0; side < 2; ++side) {
        if (m.limb[side] >= 0 && leg_length[side] > 0 && limb_length[side] < 0.4f * leg_length[side]) {
            m.limb[side] = -1;  // (a stub, no part of its own)
        }
    }
    m.arms = std::find(std::begin(kArmSkeletons), std::end(kArmSkeletons), shape) != std::end(kArmSkeletons);
    LogInfo("lock-on parts: monster {:08X}, {} joints (skeleton {:08x}): head {}, tail {}, {} {}/{}, legs {}/{}", monster,
            count, shape, m.head, m.tail, m.arms ? "arms" : "wings", m.limb[0], m.limb[1], m.leg[0], m.leg[1]);
    return m;
}

/// The joint of `part` of the monster whose parts are `m` (its side, `side`), -1 none.
int PartJoint(const MonsterParts& m, int part, int side) {
    switch (part) {
    case Port::Hooks::LOCK_PART_HEAD: return m.head;
    case Port::Hooks::LOCK_PART_TAIL: return m.tail;
    case Port::Hooks::LOCK_PART_LIMB: return m.limb[side] >= 0 ? m.limb[side] : m.limb[1 - side];
    case Port::Hooks::LOCK_PART_LEGS: return m.leg[side] >= 0 ? m.leg[side] : m.leg[1 - side];
    default: return -1;
    }
}

/// What the app's wheel of parts shows (LockPartsInfo): the parts `monster` has, and the one chosen.
void PublishParts(RCtx* ctx, u32 monster) {
    int info = lock_part.load(std::memory_order_relaxed) << 12;
    if (HeapPointer(monster)) {
        const MonsterParts& m = FindParts(ctx, monster);
        info |= 0x8000 | 1 << Port::Hooks::LOCK_PART_BODY;
        if (m.head >= 0) info |= 1 << Port::Hooks::LOCK_PART_HEAD;
        if (m.tail >= 0) info |= 1 << Port::Hooks::LOCK_PART_TAIL;
        if (m.limb[0] >= 0 || m.limb[1] >= 0) info |= 1 << Port::Hooks::LOCK_PART_LIMB;
        if (m.leg[0] >= 0 || m.leg[1] >= 0) info |= 1 << Port::Hooks::LOCK_PART_LEGS;
        if (m.arms) info |= 0x100;
    }
    lock_parts_info.store(info, std::memory_order_relaxed);
}

/// u16 angle units of the vector (x, z), as 0x00568c64.
int AngleUnits(float x, float z) {
    return static_cast<int>(std::lround(std::atan2(x, z) * 65536.0f / 6.28318531f)) & 0xffff;
}

/// The step toward the monster, for the main camera (after the turns of this frame).
void LockOnStep(RCtx* ctx, u32 camera, u32 input, bool turned_by_hand) {
    const s64 now = SteadyNs();
    if (turned_by_hand) {
        lock_hand_at = now;
    }
    const double time = EmulatedSeconds();
    const float dt = std::clamp(static_cast<float>(time - lock_time), 0.0f, 0.1f);
    lock_time = time;
    target_cam_now.store(rd8(ctx, camera + CAMERA_TARGET), std::memory_order_relaxed);
    {   // (0.2.0-beta) the chosen monster's kind, for the «Cámara de objetivo» button's picture
        const int kind = TargetCamKind(ctx, rd8(ctx, camera + CAMERA_TARGET));
        if (target_kind_now.exchange(kind, std::memory_order_relaxed) != kind) {
            LogInfo("target cam: {}", kind >= 0 ? fmt::format("monster {} (kind {})", rd8(ctx, camera + CAMERA_TARGET), kind)
                                                 : std::string("none"));
        }
    }
    const bool focus = focus_camera && focus_monster != 0;  // (the focus: its own monster, even with the lock-on off)
    const bool follow = (lock_on.load(std::memory_order_relaxed) || focus) && now - lock_hand_at >= LOCK_AFTER_TURN;
    if (!follow && now - gs_sampled_at.load(std::memory_order_acquire) < 100'000'000) return;
    int weapon = -1;
    const u32 hunter = LocalHunter(ctx, &weapon);
    const u32 state = hunter ? rd32(ctx, hunter + HUNTER_STATE) : 0;
    if (!HeapPointer(state)) {
        return;
    }
    const float hx = ReadF32(ctx, state + HUNTER_POINT), hy = ReadF32(ctx, state + HUNTER_POINT + 4),
                hz = ReadF32(ctx, state + HUNTER_POINT + 8);
    const u32 found = LockTarget(ctx, camera, hx, hz);
    gs_candidate.store(found != 0, std::memory_order_relaxed);
    gs_sampled_at.store(now, std::memory_order_release);
    PublishParts(ctx, found);  // (0.2.0-beta: the parts the app's wheel offers, of the monster it would follow)
    if (!follow) return;
    const u32 monster = focus ? focus_monster : found;
    if (!focus && monster != lock_monster) {
        LogInfo("lock-on: {}", monster ? fmt::format("monster {:08X}", monster)
                                       : std::string("no monster to follow (still on: it waits for one)"));
        lock_monster = monster;
    }
    if (monster == 0) {  // (none here now: in another area, too far, the hunter carted to camp. The lock-on stays on and
                         // the camera follows again once one is back, as the MHGU port's; the button, a controller's
                         // right stick click, the settings and the quest's end turn it off)
        return;
    }
    const float mx = ReadF32(ctx, monster + UNIT_POSITION), my = ReadF32(ctx, monster + UNIT_POSITION + 4),
                mz = ReadF32(ctx, monster + UNIT_POSITION + 8);
    const float dx = hx - mx, dz = hz - mz, distance = std::sqrt(dx * dx + dz * dz);
    if (!std::isfinite(distance) || !std::isfinite(my) || dt <= 0) {
        return;
    }
    // (0.2.0-beta) the part chosen on the app's wheel: the camera turns to it (a forelimb or a leg on the side that was
    // nearer when it was chosen), else to the body, LOCK_AIM above the feet
    float aim[3] = {mx, my + LOCK_AIM, mz};
    if (!focus) {
        const int part = lock_part.load(std::memory_order_relaxed);
        if (lock_part_side < 0 && (part == Port::Hooks::LOCK_PART_LIMB || part == Port::Hooks::LOCK_PART_LEGS)) {
            const MonsterParts& m = FindParts(ctx, monster);
            float d[2] = {1e30f, 1e30f}, p[3];
            for (int side = 0; side < 2; ++side) {
                const int joint = part == Port::Hooks::LOCK_PART_LIMB ? m.limb[side] : m.leg[side];
                if (joint >= 0 && JointPoint(ctx, m.list, joint, p)) d[side] = (p[0] - hx) * (p[0] - hx) + (p[2] - hz) * (p[2] - hz);
            }
            lock_part_side = d[1] < d[0] ? 1 : 0;
        }
        float p[3];
        if (Port::Hooks::LockPartPoint(ctx, monster, p)) std::copy(p, p + 3, aim);
    }
    const float ax = hx - aim[0], az = hz - aim[2], aim_distance = std::sqrt(ax * ax + az * az);
    // eased: a part of the way each frame, and less of it right under the monster
    const float near = std::clamp((distance - LOCK_NEAR0) / (LOCK_NEAR1 - LOCK_NEAR0), 0.0f, 1.0f);
    const float k = (1.0f - std::exp(-dt / LOCK_TAU)) * near;
    const int yaw_now = static_cast<int>(rd32(ctx, input + INPUT_YAW) & 0xffff);
    const int yaw_to = AngleUnits(ax, az);
    const int yaw = static_cast<int>(std::lround(static_cast<s16>(static_cast<u16>(yaw_to - yaw_now)) * k));
    const int pitch_now = static_cast<s16>(static_cast<u16>(rd32(ctx, input + INPUT_PITCH)));
    int pitch_to = std::clamp(static_cast<int>(static_cast<s16>(static_cast<u16>(
                                  AngleUnits(-(hy + LOCK_EYE - aim[1]), std::max(aim_distance, 1.0f))))),
                              -PITCH_LIMIT, PITCH_LIMIT);
    if (pitch_to > 0) {  // (up: toward the soft limit, never past it)
        pitch_to = static_cast<int>(std::lround(LOCK_UP_SOFT * std::tanh(static_cast<float>(pitch_to) / LOCK_UP_SOFT)));
    }
    const int pitch = static_cast<int>(std::lround((pitch_to - pitch_now) * k));
    lock_followed_at.store(now, std::memory_order_relaxed);
    if (yaw == 0 && pitch == 0) {
        return;
    }
    wr32(ctx, input + INPUT_YAW, static_cast<u16>(yaw_now + yaw));
    wr32(ctx, input + INPUT_PITCH, AddPitch(rd32(ctx, input + INPUT_PITCH), pitch));
    const u32 rig = camera + CAMERA_RIG;
    for (const u32 field : {RIG_YAW, RIG_YAW_NOW}) {
        wr32(ctx, rig + field, static_cast<u16>(rd32(ctx, rig + field) + yaw));
    }
    for (const u32 field : {RIG_PITCH, RIG_PITCH_NOW}) {
        wr32(ctx, rig + field, AddPitch(rd32(ctx, rig + field), pitch));
    }
}

// (171, Zax: «el fijado al monstruo del port sigue teniendo su auto apuntado, quítalo en todas las armas») What follows
// tells what this did until 0.2.0-beta 171; LockShotStep no longer turns the bowgun's shot (the facing's notes stay: the
// bow's aim, the focus and the free aim write it).
// ── A bowgun's shot with the lock-on on (S15 of 1.0: "the bow as the bowguns"), the MHGU port's (hle/mousecam.c
// mousecam_lock_shot): a bowgun's shot (A) with the weapon out turns the hunter to the monster the lock-on follows, from
// the press until a moment after the button is let go, so the shell leaves toward it. (A bow's shot: BowAimStep below.)
// The player's own aim (R held), crouching fire (X + A), a dodge (B), a sheathe (Y) and a turn of the camera by hand
// meanwhile are left alone. While the button is held the hunter turns at its press and then only while the circle pad
// is let be (a facing written every frame made a drawn bow walk toward the monster whatever way the stick went,
// 4u-native #58 of 1.0); once the button is let go it turns to the monster again: for SHOT_LEAVE whatever the stick,
// then until SHOT_AFTER only with the stick let be. The facing: a u16 in the camera's units at
// hunter+0xa350, which the game takes (written, the hunter turns round: MH4N_TEST_FACE_SPIN=a350 on the PC runner, the
// steppe's field script, 2026-11-13; +0xd24 and +0xe5c, docs/research/game-state.md's "For locked shots", are copies the
// game makes from it every frame: spun alone, they turned nothing and read the facing again at the next frame). Toward
// the monster it is atan2(mx - hx, mz - hz). Each update of the game's pad (sMhPad::update: before the hunter reads it)
//   MH4N_TEST_FACE_SPIN=<hex offsets, comma separated>: (tests) those u16s of the local hunter turned by 1/64 of a turn
//                       each frame in a quest, whatever the weapon, and logged every second: the one that is the facing
//                       turns the hunter round where it stands. MH4N_TEST_FACE_SPIN_FROM=<frame>: from that frame on
constexpr u32 HUNTER_FACING = 0xa350, HUNTER_FACING_COPY = 0xd24, HUNTER_FACING_COPY2 = 0xe5c;
constexpr u32 SHOT_A = 0x2000, SHOT_B = 0x4000, SHOT_X = 0x1000, SHOT_Y = 0x8000, SHOT_R = 0x200;  // (PAD_BITS')
void FaceSpinTest(RCtx* ctx) {
    static int parsed = -1;
    static std::vector<u32> fields;
    static u64 from = 0;
    if (parsed < 0) {
        parsed = 0;
        if (const char* f = std::getenv("MH4N_TEST_FACE_SPIN_FROM")) from = std::strtoull(f, nullptr, 10);
        if (const char* v = std::getenv("MH4N_TEST_FACE_SPIN")) {
            std::stringstream in(v);
            std::string one;
            while (std::getline(in, one, ',')) {
                if (!one.empty()) fields.push_back(static_cast<u32>(std::strtoul(one.c_str(), nullptr, 16)));
            }
            parsed = fields.empty() ? 0 : 1;
            LogInfo("lock-on: face spin test on {} field(s)", fields.size());
        }
    }
    if (parsed != 1 || frames < from) return;
    int weapon = -1;
    const u32 hunter = LocalHunter(ctx, &weapon);
    if (!hunter) return;
    static s64 said = 0;
    const s64 now = SteadyNs();
    std::string values;
    for (const u32 f : fields) {
        wr16(ctx, hunter + f, static_cast<u16>(rd16(ctx, hunter + f) + 0x400));
        values += fmt::format(" +{:x} {:04x}", f, rd16(ctx, hunter + f));
    }
    if (now - said > 1'000'000'000) {
        said = now;
        LogInfo("lock-on: face spin:{} (+d24 {:04x}, +e5c {:04x}, +a350 {:04x})", values, rd16(ctx, hunter + 0xd24),
                rd16(ctx, hunter + 0xe5c), rd16(ctx, hunter + 0xa350));
    }
}
// (tests) MH4N_TEST_BOW_TRACE=1: with a bow in hand in a quest, a line a frame from a press of X until a second after it
// is let go, and at each other change of the hunter's action: the game's frame, the buttons, the action, the weapon
// out, the facing, the camera's look (its yaw + 0x8000, in facing units) and the bearing and distance of the nearest
// large monster alive in the hunter's area
void BowTrace(RCtx* ctx, u32 held) {
    static int on = -1;
    if (on < 0) on = std::getenv("MH4N_TEST_BOW_TRACE") != nullptr;
    if (!on) return;
    static u32 was = 0, last_action = 0xffffffff;
    static s64 x_at = 0;
    int weapon = -1;
    const u32 hunter = LocalHunter(ctx, &weapon);
    if (!hunter || weapon != WEAPON_BOW) return;
    const s64 now = SteadyNs();
    {  // (the game's options, sGameControl+0x64 + n as 0x002b02fc reads them; MH4N_TEST_BOW_OPTION=n:v writes one)
        static std::string said;
        const u32 gc = rd32(ctx, GAME_CONTROL);
        if (HeapPointer(gc)) {
            static int opt = -2, val = 0;
            if (opt == -2) {
                opt = -1;
                const char* v = std::getenv("MH4N_TEST_BOW_OPTION");
                const char* colon = v ? std::strchr(v, ':') : nullptr;
                if (colon) opt = std::atoi(v), val = std::atoi(colon + 1);
            }
            if (opt >= 0 && opt < 0x20) wr8(ctx, gc + 0x64 + opt, static_cast<u8>(val));
            std::string bytes;
            for (u32 i = 0; i < 0x20; ++i) bytes += fmt::format(" {:02x}", rd8(ctx, gc + 0x64 + i));
            if (bytes != said) said = bytes, LogInfo("bow trace: options{}", bytes);
        }
    }
    if (held & SHOT_X) x_at = now;
    const u32 action = rd16(ctx, hunter + HUNTER_ACTION);
    const bool near_x = x_at != 0 && now - x_at < 1'000'000'000;
    if (!near_x && action == last_action && held == was) return;
    last_action = action, was = held;
    const u32 state = rd32(ctx, hunter + HUNTER_STATE);
    if (!HeapPointer(state)) return;
    const float hx = ReadF32(ctx, state + HUNTER_POINT), hz = ReadF32(ctx, state + HUNTER_POINT + 8);
    const u32 enemies = rd32(ctx, SENEMY), control = rd32(ctx, GAME_CONTROL);
    u32 best = 0;
    float best_d = 1e30f;
    if (HeapPointer(enemies) && HeapPointer(control)) {
        for (u32 i = 0; i < ENEMY_SLOT_COUNT; ++i) {
            const u32 m = rd32(ctx, enemies + ENEMY_SLOTS + 4 * i);
            u32 info = 0;
            if (!LargeMonster(ctx, m, &info) || rd8(ctx, info + INFO_AREA) != rd32(ctx, control + GAME_CONTROL_AREA)) continue;
            const float dx = ReadF32(ctx, m + UNIT_POSITION) - hx, dz = ReadF32(ctx, m + UNIT_POSITION + 8) - hz;
            if (dx * dx + dz * dz < best_d) best_d = dx * dx + dz * dz, best = m;
        }
    }
    const int bearing = best ? AngleUnits(ReadF32(ctx, best + UNIT_POSITION) - hx, ReadF32(ctx, best + UNIT_POSITION + 8) - hz) : -1;
    LogInfo("bow trace: f{} held {:06x}{}{}{} action {:04x} out {} facing {:04x} look {:04x} monster {:08X} bearing {:04x} "
            "distance {:.0f} lock {} at {:.0f},{:.0f}", rd32(ctx, FRAMES_SUBMITTED), held, held & SHOT_X ? " X" : "",
            held & SHOT_R ? " R" : "", held & SMHPAD_STICK ? " stick" : "", action, WeaponOut(ctx, hunter),
            rd16(ctx, hunter + HUNTER_FACING), (view_yaw + 0x8000) & 0xffff, best, bearing & 0xffff,
            best ? std::sqrt(best_d) : -1.0f, lock_on.load(std::memory_order_relaxed) ? "on" : "off", hx, hz);
}

// ── A bow's shot to the monster (bow_aim, on unless off: 1.0's S15, the owner's "the bow as the bowguns: letting go of
// the shot aims at the monster by itself"). 1.0 did it only with the lock-on on and from a press of X, which with the
// game's Bow Controls at R (BowControlsR; the test saves' setting) is the aiming mode, not the draw.
// The game's own steps tell the shot, whatever the button, the Bow Controls or the controls (touch, a controller, keys):
// a draw is the hunter's action BOW_DRAW (charging; BOW_DRAW_WALK with the stick pushed), the shot that ends it BOW_SHOT
// (once the draw's least time is over, the button let go before) or BOW_SHOT_CHARGED (charged: as the button is let go),
// BOW_SHOT_NEXT the next one of a chain, and BOW_AIMING the bow raised: the aiming mode, and a moment after each shot.
// Seen on the PC runner with trace_state = actions (Bow Controls 0: X draws and shoots, R the aiming mode; 1: the other
// way). The arrow leaves where the hunter faces (HUNTER_FACING), so the facing is written toward the monster:
//   - as the draw's button is let go: that frame whatever the stick, the frames after it until the shot only while the
//     circle pad is let be (with it pushed the drawn hunter walks where it faces: written every frame of a draw, as 1.0
//     did, it walked toward the monster whatever the stick, 4u-native #58);
//   - through the shot's first BOW_SHOT_FRAMES frames, whatever the stick (the arrow leaves within them).
// Never during the draw itself, and not in the aiming mode (BOW_AIMING entered other than after a shot or a draw: the
// player's own aim). The monster: the lock-on's, else the Target Cam's, else the nearest large one in view (within
// BOW_VIEW_CONE of the camera's look); alive, in the hunter's area and within LOCK_RANGE. With the camera turned by hand
// since just before the draw (the drag on the shot button, the C-stick: the player's aim) only one within BOW_AIM_CONE
// of the camera's look; with none there the hunter is turned to the camera's look instead (the drawn hunter doesn't turn
// with the camera by itself: the drag turned the view and not the shot), so the arrow goes where the player aimed.
constexpr u32 BOW_AIMING = 0x565, BOW_DRAW = 0x569, BOW_DRAW_WALK = 0x505, BOW_SHOT = 0x573, BOW_SHOT_CHARGED = 0x56c,
              BOW_SHOT_NEXT = 0x576;
constexpr int BOW_SHOT_FRAMES = 10;     // frames of a shot the facing is written
constexpr int BOW_VIEW_CONE = 0x2000;   // a monster in view: within 45 degrees of the camera's look, either way
constexpr int BOW_AIM_CONE = 0x1000;    // the camera turned by hand: within 22.5 degrees of its look
constexpr s64 BOW_HAND_BEFORE = 300'000'000;  // ns before the draw a turn by hand still counts as the player's aim

bool BowShotAction(u32 action) {
    return action == BOW_SHOT || action == BOW_SHOT_CHARGED || action == BOW_SHOT_NEXT;
}

/// The bow's monster (see above), or 0. `look`: the camera's look in facing units; `aimed`: the camera was turned by hand.
u32 BowTarget(RCtx* ctx, float hx, float hz, int look, bool aimed, const char** why) {
    const u32 enemies = rd32(ctx, SENEMY), control = rd32(ctx, GAME_CONTROL);
    if (!HeapPointer(enemies) || !HeapPointer(control)) return 0;
    const u32 area = rd32(ctx, control + GAME_CONTROL_AREA);
    const u32 locked = lock_on.load(std::memory_order_relaxed) ? lock_monster : 0;
    const int chosen = target_cam_now.load(std::memory_order_relaxed);  // (the n-th large monster, 0 none)
    u32 large = 0, targeted = 0, nearest = 0;
    float best = LOCK_RANGE * LOCK_RANGE;
    for (u32 i = 0; i < ENEMY_SLOT_COUNT; ++i) {
        const u32 monster = rd32(ctx, enemies + ENEMY_SLOTS + 4 * i);
        u32 info = 0;
        if (!LargeMonster(ctx, monster, &info)) continue;
        ++large;  // (the Target Cam counts the large monsters, as LockTarget)
        const u8 state = rd8(ctx, info + INFO_STATE);
        const bool dead = state == 0xb || state == 0xe || (state == 0xc && rd8(ctx, info + INFO_STATE + 1) == 0xff);
        if (dead || rd8(ctx, info + INFO_AREA) != area) continue;
        const float dx = ReadF32(ctx, monster + UNIT_POSITION) - hx, dz = ReadF32(ctx, monster + UNIT_POSITION + 8) - hz;
        const float d = dx * dx + dz * dz;
        if (!std::isfinite(d) || d >= LOCK_RANGE * LOCK_RANGE || d < 1.0f) continue;
        const int off = std::abs(static_cast<s16>(static_cast<u16>(AngleUnits(dx, dz) - look)));
        if (aimed && off > BOW_AIM_CONE) continue;  // (the player aimed elsewhere)
        if (monster == locked) {
            *why = "the lock-on's";
            return monster;
        }
        if (chosen > 0 && static_cast<int>(large) == chosen) targeted = monster;
        if (off <= BOW_VIEW_CONE && d < best) best = d, nearest = monster;
    }
    *why = targeted ? "the Target Cam's" : "the nearest in view";
    return targeted ? targeted : nearest;
}

void SetFacing(RCtx* ctx, u32 hunter, u16 facing);

/// The hunter turned to face `monster` (its copies too, as the game makes them); false when it can't be.
bool FaceMonster(RCtx* ctx, u32 hunter, u32 monster, u16* facing) {
    const u32 state = rd32(ctx, hunter + HUNTER_STATE);
    u32 info = 0;
    if (!HeapPointer(state) || !LargeMonster(ctx, monster, &info)) return false;
    const float hx = ReadF32(ctx, state + HUNTER_POINT), hz = ReadF32(ctx, state + HUNTER_POINT + 8);
    const float mx = ReadF32(ctx, monster + UNIT_POSITION), mz = ReadF32(ctx, monster + UNIT_POSITION + 8);
    if (!std::isfinite(hx + hz + mx + mz) || (mx - hx) * (mx - hx) + (mz - hz) * (mz - hz) < 1.0f) return false;
    *facing = static_cast<u16>(AngleUnits(mx - hx, mz - hz));
    SetFacing(ctx, hunter, *facing);
    return true;
}

/// The hunter's facing written (its copies too).
void SetFacing(RCtx* ctx, u32 hunter, u16 facing) {
    for (const u32 field : {HUNTER_FACING, HUNTER_FACING_COPY, HUNTER_FACING_COPY2}) {
        wr16(ctx, hunter + field, facing);
    }
}

bool BowDrawAction(u32 action) {
    return action == BOW_DRAW || action == BOW_DRAW_WALK;
}

// «Apuntado libre» (FreeAimStep, below): the shot button's drag, its state for the app and its last turn
std::atomic<int> free_aim_way{0};
std::atomic<int> free_aim_up{0};  // (171) the drag's up and down too: 1000 the finger all the way up, -1000 down
std::atomic<s64> free_aim_asked_at{0};
std::atomic<int> free_aim_state{0};      // 0 none (no bow or bowgun out), 1 out of the sight: turned, 2 in the sight
std::atomic<s64> free_aim_turned_at{0};  // steady ns of the last turn
// (171, Zax: «que la cámara se mueva con el arco… cámara y arma, los dos vinculados») the turn the camera has not taken
// yet, in the hunter's own angle units: the camera's hook (CameraTurnByInput) takes it, so both turn as one
std::atomic<int> free_aim_camera{0};

/// One update of the game's pad: `hunter` the local hunter with a bow in hand, else 0.
//   MH4N_TEST_BOW_NO_PREAIM=1: (tests) nothing written as the draw is let go, only through the shot
void BowAimStep(RCtx* ctx, u32 hunter, u32 held) {
    static int no_preaim = -1;
    if (no_preaim < 0) no_preaim = std::getenv("MH4N_TEST_BOW_NO_PREAIM") != nullptr;
    static u32 last = 0;           // the hunter's action at the last step
    static bool aiming = false;    // the aiming mode is up (BOW_AIMING entered from the hunter's other moves)
    static s64 draw_at = 0;        // steady ns of the draw's start
    static bool let_go = false;    // the draw's button was let go: the shot comes
    static int shot_frames = 0;    // frames of the shot left to face the monster
    static u32 target = 0;         // the shot's monster (0: none)
    static int aim = -1;           // else the facing the player aimed with the camera (-1: none, as the game has it)
    static bool chosen = false;    // the monster was looked for, for this shot
    // (171, Zax: «el fijado al monstruo… quítalo en todas las armas») with the lock-on on the arrow is not turned to the
    // monster (it went to its middle, not to the part chosen): it leaves where the hunter faces, the player's own aim
    if (!hunter || !options.bow_aim || lock_on.load(std::memory_order_relaxed)) {
        last = 0, aiming = let_go = chosen = false, shot_frames = 0, target = 0, aim = -1;
        return;
    }
    const s64 now = SteadyNs();
    const u32 action = rd16(ctx, hunter + HUNTER_ACTION);
    if (action != last) {
        if (action == BOW_AIMING && !BowDrawAction(last) && !BowShotAction(last)) {
            aiming = true;
        } else if (action != BOW_AIMING && !BowDrawAction(action) && !BowShotAction(action)) {
            aiming = false;
        }
        if (BowDrawAction(action) && !BowDrawAction(last)) draw_at = now, let_go = chosen = false, target = 0, aim = -1;
        shot_frames = BowShotAction(action) && !aiming ? BOW_SHOT_FRAMES : 0;
        if (!BowShotAction(action) && !BowDrawAction(action)) let_go = chosen = false, target = 0, aim = -1;
        last = action;
    }
    if (aiming) return;
    // the draw's button: X, or R with the game's Bow Controls at R (BowControlsR); let go, the shot comes. Its frame is
    // faced whatever the stick (a charged draw shoots at the next one), the frames after it only with the stick let be
    const u32 draw_button = BowControlsR(ctx) ? SHOT_R : SHOT_X;
    const bool letting_go = BowDrawAction(action) && !let_go && !(held & draw_button);
    if (letting_go) let_go = true;
    const bool facing_now = shot_frames > 0 ||
                            (!no_preaim && BowDrawAction(action) && let_go && (letting_go || !(held & SMHPAD_STICK)));
    if (shot_frames > 0) --shot_frames;
    if (!facing_now) return;
    if (!chosen) {
        chosen = true;
        if (free_aim_turned_at.load(std::memory_order_relaxed) >= draw_at - BOW_HAND_BEFORE) {
            // («Apuntado libre») the player turned the hunter with the shot button's drag: the arrow goes where he faces
            target = 0, aim = -1;
            LogInfo("bow aim: the hunter was turned by the free aim: the shot left where he faces");
            return;
        }
        const u32 state = rd32(ctx, hunter + HUNTER_STATE);
        if (!HeapPointer(state)) return;
        const float hx = ReadF32(ctx, state + HUNTER_POINT), hz = ReadF32(ctx, state + HUNTER_POINT + 8);
        // the camera's look (its yaw is that of the vector from the hunter to the eye), else the hunter's facing
        const int look = CameraTurnActive() ? static_cast<int>((view_yaw + 0x8000) & 0xffff)
                                            : static_cast<int>(rd16(ctx, hunter + HUNTER_FACING));
        const bool aimed = lock_hand_at >= draw_at - BOW_HAND_BEFORE;
        const char* why = "";
        target = std::isfinite(hx + hz) ? BowTarget(ctx, hx, hz, look, aimed, &why) : 0;
        const u16 before = static_cast<u16>(rd16(ctx, hunter + HUNTER_FACING));
        const char* when = BowDrawAction(action) ? "the draw let go" : "the shot";
        u16 facing = 0;
        if (target && FaceMonster(ctx, hunter, target, &facing)) {
            LogInfo("bow aim: {} turned to monster {:08X}, {} (facing {:04x} -> {:04x}{})", when, target, why, before,
                    facing, aimed ? ", the camera turned by hand" : "");
        } else if (aimed) {
            // the player turned the camera (the drag on the shot, the C-stick) and no monster is where it looks: the
            // drawn hunter doesn't turn with the camera, so it is turned to its look, the arrow where the player aimed
            target = 0, aim = look;
            SetFacing(ctx, hunter, static_cast<u16>(aim));
            LogInfo("bow aim: {} turned to the camera's look, turned by hand away from the monsters (facing {:04x} -> "
                    "{:04x})", when, before, aim);
        } else {
            target = 0;
            LogInfo("bow aim: no monster in view for this shot");
        }
        return;
    }
    u16 facing = 0;
    if (target) {
        FaceMonster(ctx, hunter, target, &facing);
    } else if (aim >= 0) {
        SetFacing(ctx, hunter, static_cast<u16>(aim));
    }
}

// ── The focus on the monster (Project ZAX, 0.4.34, monster_focus: off unless a mod turns it on; the owner's choice of
// three, "B · Enfoque", as Wilds' focus) ──
//
// While the player holds the weapon's charge or its attack (FocusButtons: the buttons each weapon charges, shoots and
// strikes with), with the weapon out and the circle pad let be, the hunter turns to the monster from any side (0.4.36:
// in steps, with his feet: ZaxFocusPivot and FocusLegsStep below), and the quest camera goes behind him looking at it (LockOnStep, as the lock-on's,
// whether the lock-on is on or not). Let go, he keeps turning to it for FOCUS_AFTER with the pad let be, so the blow that
// leaves on the release goes to it. The circle pad pushed: the player's way, nothing written. The monster: the lock-on's
// (the Fijación mod's), else the Target Cam's, else the nearest large one alive in the hunter's area, within LOCK_RANGE;
// chosen as the hold starts, kept until it ends (or the monster dies, leaves the area, goes out of range).
// Never: in a dodge (B pressed: FOCUS_DODGE after it), with the weapon's guard or its aim held (FocusButtons' `not`),
// with Y or L held (the items, the sheathe), with a menu of the game's up, with the hunter carried faster than
// FOCUS_STILL (thrown, knocked back, a lunge: a hold that moves him is not "still"), and for the bow, in the aiming mode.
// The facing is the one the bow's and the bowgun's shots write (HUNTER_FACING and its copies).
//   Each new action of the hunter seen while the buttons are held is logged once per weapon ("focus: census"), with
//   whether the focus turned in it and the hunter's speed: the actions each weapon charges and strikes in, to make
//   the rule narrower per weapon once they are known.
constexpr s64 FOCUS_AFTER = 250'000'000;      // ns after the buttons are let go
constexpr s64 FOCUS_DODGE = 700'000'000;      // ns after B is pressed
constexpr float FOCUS_STILL = 600.0f;         // units a second (the hunter's height is about 170)

// 0.4.40 (the owner: "que el seguimiento se aplique con todas las armas y todos los ataques que existen"):
//  - every attack, not only the held ones: after an attack button the focus holds for as long as the hunter is in an
//    action that is not one of his standing or walking ones with that weapon (FocusNeutral: seen as he stands or
//    walks with the weapon out and no button, never taken from a list), so a whole combo, a tap or a release is
//    followed, not only a charge;
//  - each new action of an attack is aimed: for FOCUS_AIM after it begins he turns quickly to the monster, even as
//    the attack carries him (ZaxFocusPivot's quick steps; the pad pushed is still the player's way);
//  - the guard of the sword and shield, the lance, the gunlance, the charge blade and the great sword ends it only held
//    alone: with X or A it is an attack (the lance's counter and charge, the gunlance's Wyvern's Fire, the charge
//    blade's morph); the aims (the bowguns', the insect glaive's kinsect) end it always.
constexpr s64 FOCUS_AIM = 180'000'000;        // ns of a new attack action in which the blow is aimed
constexpr s64 FOCUS_AIM_AFTER = 450'000'000;  // ns after its button (pressed, or let go) the action has to begin in
constexpr s64 FOCUS_CHAIN = 4'000'000'000;    // ns after an attack button at most (a weapon whose stances are not known)
constexpr s64 FOCUS_UNKNOWN = 900'000'000;    // ns after it while none of his stances with that weapon is known
// (171) with the lock-on on, a blow is turned only from near: this far from the part chosen, or from the middle of the
// monster with none chosen (its body is all round it); units (the hunter's height is about 170)
constexpr float FOCUS_NEAR_PART = 600.0f, FOCUS_NEAR_BODY = 900.0f;

struct FocusButtons {
    u32 hold = 0, never = 0;  // the buttons that hold the focus; those that end it (an aim)
    u32 guard = 0;            // the guard: ends it held alone (without X or A)
};
/// Each weapon's buttons (the game's own controls: X, A and R, as ZaxWeaponProfile has them).
FocusButtons FocusButtonsFor(RCtx* ctx, int weapon) {
    switch (weapon) {
    case 0: return {SHOT_X | SHOT_A, 0, SHOT_R};        // the great sword: its charge (X, X + A), its slashes; R its guard
    case 2: return {SHOT_R | SHOT_X | SHOT_A, 0, 0};     // the hammer: its charge (R), its blows
    case 4: return {SHOT_A, SHOT_R, 0};                  // the bowguns: the shot (and crouching fire, X + A); not
                                                         // the reload (X alone) nor the aim (R)
    case 7: case 8: case 12:
        // the long sword (the spirit on R), the switch axe (the morph on R), the hunting horn (the recital on R)
        return {SHOT_X | SHOT_A | SHOT_R, 0, 0};
    case 10: return {BowControlsR(ctx) ? SHOT_R : SHOT_X, 0, 0};  // the bow: the draw (BowFocusAction below)
    case 11: return {SHOT_X | SHOT_A, 0, 0};             // the dual blades: R is the demon mode, neither
    case 13: return {SHOT_X | SHOT_A, SHOT_R, 0};        // the insect glaive: R the kinsect's aim
    case 1: case 3: case 9: case 14:
        // sword and shield, lance, gunlance (its shells and Wyvern's Fire too), charge blade (its charged slashes, its
        // morph, its discharges): X and A, R their guard
        return {SHOT_X | SHOT_A, 0, SHOT_R};
    default: return {};
    }
}

/// His standing and walking actions with each weapon (0.4.40, see above): an action is his own, not an attack's, when he
/// walks in it with the pad pushed and no button, or stands in it with no button for FOCUS_NEUTRAL_STILL.
class FocusNeutral {
public:
    static constexpr int kWeapons = 16, kMost = 24;
    bool Known(int weapon) const { return Ok(weapon) && count_[weapon] > 0; }
    bool Has(int weapon, u16 action) const {
        if (!Ok(weapon)) return false;
        for (int i = 0; i < count_[weapon]; ++i) if (list_[weapon][i] == action) return true;
        return false;
    }
    /// True when it was new.
    bool Add(int weapon, u16 action) {
        if (!Ok(weapon) || Has(weapon, action) || count_[weapon] >= kMost) return false;
        list_[weapon][count_[weapon]++] = action;
        return true;
    }
    void Forget() { *this = FocusNeutral(); }

private:
    static bool Ok(int weapon) { return weapon >= 0 && weapon < kWeapons; }
    u16 list_[kWeapons][kMost] = {};
    int count_[kWeapons] = {};
};
FocusNeutral focus_neutral;
u32 focus_neutral_hunter = 0;
constexpr s64 FOCUS_NEUTRAL_QUIET = 450'000'000;    // ns with no button before a walk's action counts as his own
constexpr s64 FOCUS_NEUTRAL_STILL = 1'600'000'000;  // ns with no button, standing, before a standing action does
bool focus_legs_wanted = false;  // (FocusTurn: a calm step runs and he stands: his walk over his legs)

/// The focus' monster (see above), or 0.
u32 FocusTarget(RCtx* ctx, float hx, float hz) {
    const u32 enemies = rd32(ctx, SENEMY), control = rd32(ctx, GAME_CONTROL);
    if (!HeapPointer(enemies) || !HeapPointer(control)) return 0;
    const u32 area = rd32(ctx, control + GAME_CONTROL_AREA);
    const u32 locked = lock_on.load(std::memory_order_relaxed) ? lock_monster : 0;
    const int chosen = target_cam_now.load(std::memory_order_relaxed);
    u32 large = 0, targeted = 0, nearest = 0, lock_found = 0;
    float best = LOCK_RANGE * LOCK_RANGE;
    for (u32 i = 0; i < ENEMY_SLOT_COUNT; ++i) {
        const u32 monster = rd32(ctx, enemies + ENEMY_SLOTS + 4 * i);
        u32 info = 0;
        if (!LargeMonster(ctx, monster, &info)) continue;
        ++large;
        const u8 state = rd8(ctx, info + INFO_STATE);
        const bool dead = state == 0xb || state == 0xe || (state == 0xc && rd8(ctx, info + INFO_STATE + 1) == 0xff);
        if (dead || rd8(ctx, info + INFO_AREA) != area) continue;
        const float dx = ReadF32(ctx, monster + UNIT_POSITION) - hx, dz = ReadF32(ctx, monster + UNIT_POSITION + 8) - hz;
        const float d = dx * dx + dz * dz;
        if (!std::isfinite(d) || d >= LOCK_RANGE * LOCK_RANGE) continue;
        if (monster == locked) lock_found = monster;
        if (chosen > 0 && static_cast<int>(large) == chosen) targeted = monster;
        if (d < best) best = d, nearest = monster;
    }
    return lock_found ? lock_found : targeted ? targeted : nearest;
}

/// Whether `monster` can still be faced: large, alive, in the hunter's area and within LOCK_RANGE of (hx, hz).
bool FocusStillThere(RCtx* ctx, u32 monster, float hx, float hz) {
    u32 info = 0;
    const u32 control = rd32(ctx, GAME_CONTROL);
    if (!HeapPointer(control) || !LargeMonster(ctx, monster, &info)) return false;
    const u8 state = rd8(ctx, info + INFO_STATE);
    if (state == 0xb || state == 0xe || (state == 0xc && rd8(ctx, info + INFO_STATE + 1) == 0xff)) return false;
    if (rd8(ctx, info + INFO_AREA) != rd32(ctx, control + GAME_CONTROL_AREA)) return false;
    const float dx = ReadF32(ctx, monster + UNIT_POSITION) - hx, dz = ReadF32(ctx, monster + UNIT_POSITION + 8) - hz;
    const float d = dx * dx + dz * dz;
    return std::isfinite(d) && d < LOCK_RANGE * LOCK_RANGE;
}


// ── The focus' steps (0.4.36): his feet as he turns ──
//
// While a step of the turn runs (ZaxFocusPivot), the walk he walks with his weapon out is laid over his legs, the way
// the legs walk while he drinks (zax_drink_legs.h and its game side, zax_drink_legs_game.inc: the hunter's second
// motion, its records cut down to the lower body, its weight brought in and out over a few frames; the charge, the
// attack, goes on in the first motion untouched). His walk, not his run: the owner's "pasos, no correr". Which joints
// are his legs and which motion is that walk are seen as he walks with the weapon out (he has to have done so a moment
// in this hunter), apart from the drink's (seen with the weapon away). The walk is played at the pace that makes half
// of it, one step, last as long as a step of the turn. Without them (not seen yet, or the game uses his second motion
// then) he turns in the same steps with his feet as they are, and the log says why, once a hold.
ZaxDrinkLegs focus_legs;
ZaxDrinkLegs::Skeleton focus_skeleton;
ZaxDrinkLegs::Legs focus_found;
ZaxDrinkLegs::Loops focus_loops;
u32 focus_legs_hunter = 0, focus_legs_joints = 0, focus_legs_shape = 0;
int focus_legs_tries = 0, focus_legs_lines = 0;
float focus_legs_x = 0, focus_legs_z = 0;
bool focus_legs_placed = false, focus_legs_told = false;
bool focus_borrow_refused = false;  // (0.4.40) the walk with the weapon away was not taken over his legs
u32 focus_legs_said = 0xffffffff;

template <typename... Args>
void FocusLegsLog(fmt::format_string<Args...> format, Args&&... args) {
    if (options.trace_dev && focus_legs_lines < LEGS_LINES) {
        ++focus_legs_lines;
        LogInfo("focus: legs: {}", fmt::format(format, std::forward<Args>(args)...));
    }
}

/// Once an update of the pad: `engaged` the focus holds, `stepping` a step of its turn runs, `pad` the circle pad pushed.
void FocusLegsStep(RCtx* ctx, u32 hunter, bool engaged, bool stepping, bool pad) {
    u32 count = 0, list = 0;
    ZaxDrinkLegs::Tick t;
    t.there = LegsMissing(ctx, hunter, &count, &list) == nullptr;
    if (!t.there) {
        focus_legs_placed = false;
        focus_loops.Rest();
        focus_legs.Forget();
        return;
    }
    const u32 first = hunter + MODEL_MOTIONS, state = rd32(ctx, hunter + HUNTER_STATE), main = rd32(ctx, SMAIN_INSTANCE);
    const float delta = main != 0 ? ReadF32(ctx, main + SMAIN_DELTA) : 1.0f;
    std::uint8_t parent[ZaxDrinkLegs::kJoints], mirror[ZaxDrinkLegs::kJoints];
    u32 shape = 2166136261u;
    for (u32 i = 0; i < count; ++i) {
        const u32 joint = list + i * JOINT_SIZE;
        parent[i] = static_cast<std::uint8_t>(rd8(ctx, joint + JOINT_PARENT));
        mirror[i] = static_cast<std::uint8_t>(rd8(ctx, joint + JOINT_MIRROR));
        shape = (shape ^ (parent[i] | static_cast<u32>(mirror[i]) << 8 | rd8(ctx, joint + JOINT_NUMBER) << 16)) * 16777619u;
    }
    if (hunter != focus_legs_hunter || count != focus_legs_joints || shape != focus_legs_shape) {
        focus_legs_hunter = hunter, focus_legs_joints = count, focus_legs_shape = shape;
        focus_found = {};
        focus_legs_tries = 0;
        focus_loops.Forget();
        focus_legs_placed = false;
        focus_borrow_refused = false;
        focus_skeleton.Start(static_cast<int>(count), parent, mirror);
    }
    // (0.4.40) his legs as the drink's legs found them in his walk with the weapon away (the same skeleton): he does
    // not have to have walked with the weapon out first for his feet to step
    if (!focus_found.found && drink_legs_found.found && drink_legs_hunter == hunter && drink_legs_joints == count &&
        drink_legs_shape == shape) {
        focus_found = drink_legs_found;
        FocusLegsLog("his legs are the {} joints seen in his walk with the weapon away", focus_found.count);
    }
    // his own walking with the weapon out: which motion it is, and how his skeleton stands in it
    const bool out = HeapPointer(state) && rd8(ctx, state + STATE_WEAPON_OUT) == 1;
    const float x = HeapPointer(state) ? ReadF32(ctx, state + STATE_PLACE_X) : 0.0f, z = HeapPointer(state) ? ReadF32(ctx, state + STATE_PLACE_X + 8) : 0.0f;
    bool counted = false;
    if (out && pad && !engaged && focus_legs_placed && delta >= 0.05f && delta <= 8.0f) {
        const float dx = x - focus_legs_x, dz = z - focus_legs_z;
        if (std::sqrt(dx * dx + dz * dz) / delta >= LEGS_WALKING_PACE) {
            counted = focus_loops.Watch(false, static_cast<std::uint16_t>(rd16(ctx, first + MOTION_NUMBER)),
                                        rd32(ctx, first + MOTION_ATTRIBUTES), ReadF32(ctx, first + MOTION_PACE),
                                        ReadF32(ctx, first + MOTION_LAST), delta);
        }
    }
    if (!counted) focus_loops.Rest();
    focus_legs_x = x, focus_legs_z = z;
    focus_legs_placed = std::isfinite(x + z);
    const ZaxDrinkLegs::Loop walk = focus_loops.Get(false);
    if (walk.motion != focus_legs_said && walk.motion != 0xffff) {
        focus_legs_said = walk.motion;
        FocusLegsLog("with the weapon out he walks with motion {:#06x} at pace {:.2f}", walk.motion, walk.pace);
    }
    if (counted && !focus_found.found && focus_legs_tries < LEGS_TRIES) {
        float y[ZaxDrinkLegs::kJoints];
        for (u32 i = 0; i < count; ++i) y[i] = ReadF32(ctx, list + i * JOINT_SIZE + JOINT_WORLD_Y);
        focus_skeleton.Add(y);
        if (focus_skeleton.Ready()) {
            focus_found = focus_skeleton.Find();
            if (focus_found.found) {
                FocusLegsLog("his legs are {} of his {} joints (the lower body {})", focus_found.count, count,
                             focus_found.count + focus_found.above);
            } else {
                ++focus_legs_tries;
                FocusLegsLog("his legs were not found among his {} joints: {}", count, focus_found.why);
                focus_skeleton.Start(static_cast<int>(count), parent, mirror);
            }
        }
    }
    t.hunter = hunter;
    t.wanted = options.monster_focus;
    t.drinking = engaged;  // (the time the legs may be used in: the focus holds)
    t.moving = stepping;   // (and they step while a step of the turn runs)
    t.run = false;
    const u16 first_state = static_cast<u16>(rd16(ctx, first + MOTION_STATE));
    t.settled = rd16(ctx, first + MOTION_NUMBER) != 0xffff && (first_state & MOTION_MARKED) == 0;
    t.blending = (first_state & MOTION_BLENDING) != 0;
    t.delta = delta;
    LegsGame game(ctx, hunter, count);
    // (0.4.40) no walk of his with the weapon out seen yet: the one he walks with with the weapon away, while the game
    // takes it (if it does not, never again in this hunter)
    static ZaxDrinkLegs::Loops borrowed;
    const bool borrow = !focus_loops.Known() && !focus_borrow_refused && drink_legs_hunter == hunter && drink_legs_loops.Known();
    if (borrow && !focus_legs.Busy()) borrowed = drink_legs_loops;
    const ZaxDrinkLegs::Now now = focus_legs.Advance(t, focus_found, borrow ? borrowed : focus_loops, game);
    if (borrow && (now == ZaxDrinkLegs::Now::NotTaken || now == ZaxDrinkLegs::Now::NoLegs)) {
        focus_borrow_refused = true;
        FocusLegsLog("the walk with the weapon away does not serve with it out; his feet step once he walks with it out");
    }
    using Now = ZaxDrinkLegs::Now;
    if (now == Now::Started || now == Now::Retaken) {
        // (half of the walk, one step of it, as long as a step of the turn)
        const float last = game.Last();
        const float pace = last > 4.0f ? std::clamp(last * 0.5f / (ZaxFocusPivot::kStepSeconds * 60.0f), 0.25f, 4.0f) : 1.0f;
        WriteF32(ctx, game.motion + MOTION_PACE, pace);
        FocusLegsLog("stepping: the walk {:#06x} over his legs at pace {:.2f} ({} of their joints have a track in it)",
                     focus_legs.Motion(), pace, game.turned);
    } else if (now == Now::Ended) {
        FocusLegsLog("let go after {:.0f} frames of steps", focus_legs.Frames());
    } else if (now == Now::Taken) {
        FocusLegsLog("the game set his second motion itself (a new action)");
    } else if (now == Now::NotTaken || now == Now::NotBuilt || now == Now::NoLegs) {
        FocusLegsLog("the walk could not be laid over his legs ({})", now == Now::NotTaken ? "the game did not take it"
                                                                      : now == Now::NotBuilt ? "the model did not take it in"
                                                                                             : "it has no tracks for the legs");
    }
    focus_legs_told = focus_legs_told && engaged;
    if (engaged && stepping && now == Now::Nothing && !focus_legs.Busy() && !focus_legs_told) {
        focus_legs_told = true;
        const u16 second = static_cast<u16>(rd16(ctx, game.motion + MOTION_NUMBER));
        FocusLegsLog("this turn steps without the legs' walk: {}",
                     !focus_found.found ? "his legs are not known yet (walk a moment with the weapon out)"
                     : walk.motion == 0xffff ? "no walk of his with the weapon out has been seen yet"
                     : second != 0xffff ? fmt::format("the game plays {:#06x} as his second motion", second)
                                        : std::string("the charge's motion is not settled yet"));
    }
}

ZaxFocusPivot focus_pivot;

// One update of the game's pad: `hunter` the local hunter (0 out of quests), `weapon` its class, `held` the buttons.

/// The focus' turn (see above); true while it holds (for its steps, FocusLegsStep).
bool FocusTurn(RCtx* ctx, u32 hunter, int weapon, u32 held) {
    static u32 was = 0;
    static s64 last_ns = 0, let_go_ns = 0, dodge_ns = 0, button_ns = 0, attack_ns = 0, action_ns = 0, quiet_ns = 0;
    static bool holding = false, chain = false;
    static u32 target = 0, last_action = 0xffffffff;
    static float px = 0, pz = 0, speed = 0;
    static std::set<u32> census;  // (weapon << 16 | action: logged once)
    const u32 pressed = held & ~was, released = was & ~held;
    was = held;
    const s64 now = SteadyNs();
    const float dt = last_ns ? std::clamp(static_cast<float>(now - last_ns) / 1e9f, 0.0f, 0.1f) : 0.0f;
    last_ns = now;
    focus_legs_wanted = false;
    const auto stop = [&] {
        if ((holding || focus_camera) && options.trace_dev) LogInfo("focus: off after {} steps", focus_pivot.Steps());
        holding = focus_camera = false, target = focus_monster = 0;
        chain = false;
        focus_pivot.Reset();
        return false;
    };
    if (hunter != focus_neutral_hunter) focus_neutral.Forget(), focus_neutral_hunter = hunter;
    if (!options.monster_focus || !hunter || WeaponOut(ctx, hunter) != 1 || GameMenuOpen(ctx)) return stop();
    // (171, Zax, 6-12: «el icono de enfocar… ese tipo Dark Souls, pero en esta ocasión que a los ataques no los dirija»;
    // and the same day: «el fijado al monstruo del port sigue teniendo su auto apuntado, quítalo en todas las armas; solo
    // cuando se dan ataques en corta distancia que se aplique y funcione, porque todo se centra al medio, no en la cabeza,
    // la cola, el brazo») with the lock-on on: no shot is turned (the bow and the bowguns: not here, not in BowAimStep
    // and not in LockShotStep), and a blow is turned only from near, and to the part chosen on the wheel of parts
    // (LockPartPoint), not to the middle of the monster
    const bool locked = lock_on.load(std::memory_order_relaxed);
    if (locked && (weapon == WEAPON_BOW || weapon == WEAPON_BOWGUN)) return stop();
    const u32 state = rd32(ctx, hunter + HUNTER_STATE);
    if (!HeapPointer(state)) return stop();
    const float hx = ReadF32(ctx, state + HUNTER_POINT), hz = ReadF32(ctx, state + HUNTER_POINT + 8);
    if (!std::isfinite(hx + hz)) return stop();
    // how fast the hunter is being carried (eased over a few frames)
    if (dt > 0) {
        const float v = std::sqrt((hx - px) * (hx - px) + (hz - pz) * (hz - pz)) / dt;
        speed = std::isfinite(v) ? speed + (std::min(v, 5000.0f) - speed) * std::min(1.0f, dt / 0.08f) : speed;
    }
    px = hx, pz = hz;
    if (pressed & SHOT_B) dodge_ns = now;
    const FocusButtons b = FocusButtonsFor(ctx, weapon);
    const u32 action = rd16(ctx, hunter + HUNTER_ACTION);
    if (action != last_action) last_action = action, action_ns = now;
    // (0.4.40) his own standing and walking actions with this weapon: no button for a while, walking with the pad or
    // standing long enough
    constexpr u32 kButtons = SHOT_A | SHOT_B | SHOT_X | SHOT_Y | SHOT_R | 0x100;  // (and L)
    if (held & kButtons) quiet_ns = now;
    const bool walking = (held & SMHPAD_STICK) && speed > 60.0f && now - quiet_ns >= FOCUS_NEUTRAL_QUIET;
    const bool standing = !(held & SMHPAD_STICK) && speed < 40.0f && now - quiet_ns >= FOCUS_NEUTRAL_STILL &&
                          now - action_ns >= FOCUS_NEUTRAL_QUIET;
    if ((walking || standing) && focus_neutral.Add(weapon, static_cast<u16>(action)) && options.trace_dev) {
        LogInfo("focus: weapon {} action {:04x} is one of his own ({})", weapon, action, walking ? "he walks in it" : "he stands in it");
    }
    // (0.4.40) an attack: from its button until he is back in one of his own actions (or a dodge)
    const u32 guard_alone = (held & b.guard) && !(held & (SHOT_X | SHOT_A)) ? b.guard : 0;
    if (pressed & b.hold) chain = true, button_ns = attack_ns = now;
    if (chain && (released & b.hold)) attack_ns = now;  // (a charge let go: its blow begins now)
    if (chain) {
        const s64 since = now - button_ns;
        const bool own = focus_neutral.Has(weapon, static_cast<u16>(action));
        if ((own && since > 200'000'000) || since > FOCUS_CHAIN || (!focus_neutral.Known(weapon) && since > FOCUS_UNKNOWN) ||
            now - dodge_ns < FOCUS_DODGE || guard_alone || (held & b.never)) {
            chain = false;
        }
    }
    // a dodge, the guard (alone) or the aim, the items or the sheathe: the player's own, the focus ends at once
    // (0.2.0-beta 149) the shot button dragged with «Apuntado libre» (FreeAimStep): the player's own aim, while the drag
    // lasts and a moment after he was last turned by it, so the arrow or the bullet leaves where he aimed
    const bool free_aim = now - free_aim_asked_at.load(std::memory_order_relaxed) < 250'000'000 ||
                          now - free_aim_turned_at.load(std::memory_order_relaxed) < 400'000'000;
    const bool blocked = now - dodge_ns < FOCUS_DODGE || (held & b.never) || guard_alone || (held & (SHOT_Y | 0x100)) ||
                         free_aim;
    bool hold = ((held & b.hold) != 0 || chain) && !blocked;
    if (weapon == WEAPON_BOW) hold = hold && (BowDrawAction(action) || BowShotAction(action));  // (not the aiming mode)
    if (hold) let_go_ns = now;
    const bool after = !hold && holding && now - let_go_ns < FOCUS_AFTER;
    const bool still = speed < FOCUS_STILL;
    // each new action of an attack (its first blow, the next one of a combo, the release of a charge) is aimed
    // (an action that begins well after the button: the attack's recovery, not aimed)
    const bool aim = hold && chain && now - action_ns < FOCUS_AIM && action_ns >= attack_ns &&
                     action_ns - attack_ns < FOCUS_AIM_AFTER && !focus_neutral.Has(weapon, static_cast<u16>(action));
    if (held & b.hold || chain) {  // (the census: the actions the buttons and the attacks are in)
        const u32 key = static_cast<u32>(weapon) << 16 | action;
        if (options.trace_dev && census.size() < 400 && census.insert(key).second) {
            LogInfo("focus: census weapon {} action {:04x} speed {:.0f}{}{}{}", weapon, action, speed,
                    hold && (still || aim) ? " turns" : "", aim ? " (aimed)" : "", held & SMHPAD_STICK ? " (pad pushed)" : "");
        }
    }
    if (blocked || (!hold && !after)) return stop();
    if (!holding) {  // (the hold starts: its monster)
        holding = true;
        target = FocusTarget(ctx, hx, hz);
        if (options.trace_dev)
            LogInfo("focus: on, weapon {} action {:04x}{}, {}", weapon, action, chain ? " (an attack)" : "",
                    target ? fmt::format("monster {:08X}", target) : std::string("no monster here"));
    } else if (target && !FocusStillThere(ctx, target, hx, hz)) {
        if (options.trace_dev) LogInfo("focus: monster {:08X} gone", target);
        target = 0;
    }
    focus_monster = target;
    focus_camera = target != 0 && hold;
    // (0.4.36) in steps, as someone places their feet (ZaxFocusPivot); the pad pushed: the player's way. (0.4.40) As an
    // attack begins, a quick aim even as it carries him; otherwise only standing.
    float mx = target ? ReadF32(ctx, target + UNIT_POSITION) : 0.0f, mz = target ? ReadF32(ctx, target + UNIT_POSITION + 8) : 0.0f;
    float reach = FOCUS_NEAR_BODY;
    if (locked && target == lock_monster && target) {  // (the lock-on's part: its point, where the camera looks too)
        float p[3] = {mx, 0.0f, mz};
        if (Port::Hooks::LockPartPoint(ctx, target, p) && std::isfinite(p[0] + p[2])) mx = p[0], mz = p[2], reach = FOCUS_NEAR_PART;
    }
    const float away2 = (mx - hx) * (mx - hx) + (mz - hz) * (mz - hz);
    const bool there = target && std::isfinite(mx + mz) && away2 >= 1.0f && (!locked || away2 <= reach * reach);
    const bool free = there && !(held & SMHPAD_STICK) && (still || aim);
    const int facing = rd16(ctx, hunter + HUNTER_FACING);
    const int next = focus_pivot.Advance(facing, there ? AngleUnits(mx - hx, mz - hz) : facing, free, dt, aim);
    // (0.0.7a, Zax: «la cámara le puede seguir pero no los ataques») the camera follows the monster (focus_camera,
    // above); the hunter and his blows are not turned to it: he faces where the player sends him
    (void)next, (void)facing;
    focus_legs_wanted = false;
    return true;
}

/// One update of the game's pad: the focus' turn, then its steps' legs.
void FocusStep(RCtx* ctx, u32 hunter, int weapon, u32 held) {
    const bool engaged = FocusTurn(ctx, hunter, weapon, held);
    if (hunter && (options.monster_focus || focus_legs.Busy())) {
        FocusLegsStep(ctx, hunter, engaged, engaged && focus_legs_wanted, (held & SMHPAD_STICK) != 0);
    }
}

// ── Free aim (MH4U-project Zax, 0.2.0-beta 148, «Apuntado libre»; Zax: «conseguir que el arco apunte donde el joystick
// indique sin afectar a la cámara», «que solo esté ligado al botón dinámico que tienen aquellos que ocupan ataques a
// distancia») ──
// The app's switch «Apuntado libre» on, the touch controls' shot button dragged as a stick (bow and bowguns) hands its
// left and right here (SetFreeAim, -1000 to 1000, every move and 0 as it is let go). With the bow or a bowgun out and
// the sight down, each update of the game's pad turns the hunter by it, and with him where the arrow or the bullet
// leaves (HUNTER_FACING and its copies, as the bow's aim writes them). (171) The camera turns with him by the same
// angle: before, it got nothing and stayed still, and the bow pointed one way while the view looked another.
// Fine at first, quicker held and dragged far. In the sight (the bowgun's, [hunter+0xa29c]+0x50d; the bow's aiming
// mode entered from its other moves) nothing is turned: the state says so and the app hands the drag to the C-stick,
// the sight's own. A turn of the last moment leaves the bow's aim (BowAimStep) and the bowgun's lock shot be: the shot
// goes where the player turned him. An ask older than FREE_AIM_STALE is let go (the app gone, a lost touch).
// (the free aim's state: declared above BowAimStep, which reads free_aim_turned_at)
constexpr s64 FREE_AIM_STALE = 250'000'000;
constexpr u32 WORK_SIGHT = 0x50d;        // u8 of the hunter's work object ([hunter+0xa29c]): the bowgun's sight up
constexpr float FREE_AIM_SLOW = 40.0f, FREE_AIM_FAST = 200.0f;  // degrees a second: the least, and what a full drag adds
// (171, Zax: «cuando deslizo hacia arriba va hacia abajo, y a veces no funciona arriba abajo») the drag's up and down,
// out of the sight too (there it did nothing): the view tilts the way the finger goes, up for up. Only past a third of
// the drag, so that a turn to the side does not tilt it; degrees a second, the least and what a full drag adds.
constexpr float FREE_AIM_UP_FROM = 0.33f, FREE_AIM_UP_SLOW = 14.0f, FREE_AIM_UP_FAST = 70.0f;

void FreeAimStep(RCtx* ctx, u32 hunter, int weapon) {
    static s64 since = 0, last = 0;
    static u32 last_action = 0;
    static bool bow_sight = false;
    static float carry = 0.0f;
    static bool logged = false;
    const s64 now = SteadyNs();
    const s64 before = last;
    last = now;
    int state = 0;
    bool turning = false;
    if (hunter && (weapon == WEAPON_BOW || weapon == WEAPON_BOWGUN) && WeaponOut(ctx, hunter) == 1) {
        const u32 action = rd16(ctx, hunter + HUNTER_ACTION);
        if (action != last_action) {  // (the bow's aiming mode as BowAimStep tells it: not the moment after a shot)
            if (action == BOW_AIMING && !BowDrawAction(last_action) && !BowShotAction(last_action)) bow_sight = true;
            else if (action != BOW_AIMING && !BowDrawAction(action) && !BowShotAction(action)) bow_sight = false;
            last_action = action;
        }
        const u32 work = rd32(ctx, hunter + HUNTER_ITEMS);
        const bool sight = weapon == WEAPON_BOW ? bow_sight : HeapPointer(work) && rd8(ctx, work + WORK_SIGHT) != 0;
        state = sight ? 2 : 1;
        const int way = free_aim_way.load(std::memory_order_relaxed);
        const float up = std::clamp(free_aim_up.load(std::memory_order_relaxed) / 1000.0f, -1.0f, 1.0f);
        const float tilt = (std::abs(up) - FREE_AIM_UP_FROM) / (1.0f - FREE_AIM_UP_FROM);  // (over 0: it tilts)
        const bool fresh = now - free_aim_asked_at.load(std::memory_order_relaxed) < FREE_AIM_STALE;
        if (!sight && fresh && way == 0 && tilt > 0.0f) {  // (up or down alone: the same count of the time held)
            turning = true;
            if (since == 0) since = now, carry = 0.0f;
        }
        if (!sight && fresh && tilt > 0.0f && CameraTurnActive()) {
            const float held_s = since ? static_cast<float>(now - since) / 1e9f : 0.0f;
            const float dps = (FREE_AIM_UP_SLOW + FREE_AIM_UP_FAST * tilt * tilt) * std::min(1.0f, 0.45f + 0.9f * held_s);
            const float dt = before ? std::clamp(static_cast<float>(now - before) / 1e9f, 0.0f, 0.05f) : 1.0f / 60.0f;
            // (0.0.6, Zax: «sigue invertido: cuando subo el joystick mira abajo y abajo mira arriba») the finger up looks
            // up: a positive pitch is the camera's «up» as the mouse's (PITCH_SIGN), the look raised. 171 had it the other
            // way round, reading the sight's C-stick for the camera's own turn.
            AddCameraTurn(0.0f, (up > 0 ? 1.0f : -1.0f) * dps * dt);
            static int up_lines = 0;
            if (up_lines < 6 && since != 0 && now - since < 40'000'000) {
                ++up_lines;
                LogInfo("free aim: the drag {} tilts the view {} ({}, out of the sight)", up > 0 ? "up" : "down",
                        up > 0 ? "up" : "down", weapon == WEAPON_BOW ? "bow" : "bowgun");
            }
        }
        if (!sight && fresh && way != 0) {
            turning = true;
            if (since == 0) since = now, carry = 0.0f;
            const float w = std::clamp(way / 1000.0f, -1.0f, 1.0f);
            const float held_s = static_cast<float>(now - since) / 1e9f;
            const float dps = (FREE_AIM_SLOW + FREE_AIM_FAST * w * w) * std::min(1.0f, 0.45f + 0.9f * held_s);
            const float dt = before ? std::clamp(static_cast<float>(now - before) / 1e9f, 0.0f, 0.05f) : 1.0f / 60.0f;
            // (dragged right: the facing goes down, as the camera's right turn takes it; the code mod's way)
            carry += -(w > 0 ? 1.0f : -1.0f) * dps * dt * 65536.0f / 360.0f;
            const int units = static_cast<int>(carry);
            carry -= static_cast<float>(units);
            if (units != 0) {
                SetFacing(ctx, hunter, static_cast<u16>(rd16(ctx, hunter + HUNTER_FACING) + units));
                free_aim_turned_at.store(now, std::memory_order_relaxed);
                // (171) the camera goes round with him by the same angle (while its hook runs: not in a scene)
                if (CameraTurnActive()) free_aim_camera.fetch_add(units, std::memory_order_relaxed);
                else free_aim_camera.store(0, std::memory_order_relaxed);
                if (!logged) {
                    logged = true;
                    LogInfo("free aim: the hunter turned by the shot button's drag ({}), the camera with him",
                            weapon == WEAPON_BOW ? "bow" : "bowgun");
                }
            }
        }
    } else {
        last_action = 0, bow_sight = false;
    }
    if (!turning) since = 0;
    free_aim_state.store(state, std::memory_order_relaxed);
}

// ── The bow's step back (MH4U-project Zax, 0.2.0-beta 148, «Paso atrás»; Zax: «cuando estás con arco hay una acción
// para regresar hacia atrás o salto hacia atrás como para esquivar») ──
// MH4U's bow has no backstep of its own (Generations' Guild Style brought one), so the port makes it of the game's own
// moves: with the switch on, the bow out and the stick let be, the touch controls' evade key pushes the circle pad
// toward the hunter's back and gives the evade, and the game rolls him backward; as the roll ends he is turned back
// to where he faced, so the aim is kept. Each update of the pad keeps for the app the stick's angle that points to his
// back (backstep_dir: in facing units off the camera's look; 0x8000, the stick down, when the camera's yaw isn't known);
// BeginBackstep (the app's press) takes his facing; the roll is the first change of his action after it, and its end
// the next one (or BACKSTEP_LONGEST without one).
std::atomic<int> backstep_dir{-1};     // -1: no bow out
std::atomic<bool> backstep_asked{false};
constexpr s64 BACKSTEP_LONGEST = 1'600'000'000;
constexpr int BACKSTEP_EASE = 5;       // frames to turn him back

void BackstepStep(RCtx* ctx, u32 hunter, int weapon) {
    static int phase = 0;              // 0 none, 1 asked (the roll to begin), 2 rolling, 3 turning back
    static u16 facing = 0;
    static u32 action = 0;
    static s64 since = 0;
    static int ease = 0;
    const bool bow = hunter && weapon == WEAPON_BOW && WeaponOut(ctx, hunter) == 1;
    if (!bow) {
        backstep_dir.store(-1, std::memory_order_relaxed);
        backstep_asked.store(false, std::memory_order_relaxed);
        phase = 0;
        return;
    }
    const u16 now_facing = static_cast<u16>(rd16(ctx, hunter + HUNTER_FACING));
    const int look = CameraTurnActive() ? static_cast<int>((view_yaw + 0x8000) & 0xffff) : -1;
    backstep_dir.store(look < 0 ? 0x8000 : (now_facing + 0x8000 - look) & 0xffff, std::memory_order_relaxed);
    const s64 now = SteadyNs();
    const u32 act = rd16(ctx, hunter + HUNTER_ACTION);
    if (backstep_asked.exchange(false, std::memory_order_relaxed)) {
        phase = 1, facing = now_facing, action = act, since = now;
        LogInfo("backstep: asked (facing {:04x}, action {:04X})", facing, act);
    }
    if (phase == 0) return;
    if (now - since > BACKSTEP_LONGEST && phase < 3) {
        phase = 3, ease = BACKSTEP_EASE;
    }
    if (phase == 1 && act != action) {
        phase = 2, action = act;
    } else if (phase == 2 && act != action) {
        phase = 3, ease = BACKSTEP_EASE;
    }
    if (phase == 3) {
        const int left = static_cast<s16>(static_cast<u16>(facing - now_facing));
        const int step = ease <= 1 ? left : left / ease;
        SetFacing(ctx, hunter, static_cast<u16>(now_facing + step));
        if (--ease <= 0) {
            phase = 0;
            LogInfo("backstep: done, turned back to {:04x}", facing);
        }
    }
}

void LockShotStep(RCtx* ctx, u32 held) {
    FaceSpinTest(ctx);
    BowTrace(ctx, held);
    int weapon = -1;
    const u32 hunter = LocalHunter(ctx, &weapon);
    BowAimStep(ctx, hunter && weapon == WEAPON_BOW ? hunter : 0, held);
    FreeAimStep(ctx, hunter, weapon);  // (0.2.0-beta 148: «Apuntado libre»)
    BackstepStep(ctx, hunter, weapon);  // (0.2.0-beta 148: «Paso atrás» del arco)
    FocusStep(ctx, hunter, weapon, held);
    // (171, Zax: «el fijado al monstruo del port sigue teniendo su auto apuntado, quítalo en todas las armas») a
    // bowgun's shot with the lock-on on was turned here to the middle of the monster: no more, it leaves where the
    // player faces the hunter
}

// (0.4.59, Zax: «quiero ver al cazador… también con la otra ruta mediante el botón») The layered gear's panel opened in
// the town by its button: the camera goes round to the hunter's front (three quarters of it), so the looks chosen are
// seen on him beside the panel; it goes back to where it was when the panel closes. The eye's yaw (the vector from the
// hunter to the eye, as the lock-on's) is his facing for his front (the camera's look, the yaw + 0x8000, is in facing
// units: see the bow's aim); eased in a few frames, on the input angles and the rig as the lock-on turns them.
std::atomic<int> face_ask{0};          // 1 to his front, 2 back
int face_mode = 0, face_from = -1;     // (the camera's hook) the turn under way; the yaw before it
s64 face_since = 0;
constexpr int FACE_SIDE = 0x1c00;      // ~40 degrees off his front: three quarters
constexpr s64 FACE_LONGEST = 1'500'000'000;

void FaceStep(RCtx* ctx, u32 camera, u32 input) {
    if (const int ask = face_ask.exchange(0, std::memory_order_relaxed); ask != 0) {
        if (ask == 1 && face_from < 0) face_from = static_cast<int>(rd32(ctx, input + INPUT_YAW) & 0xffff);
        face_mode = ask == 2 && face_from < 0 ? 0 : ask;
        face_since = SteadyNs();
    }
    if (face_mode == 0) return;
    int target;
    if (face_mode == 1) {
        int weapon = -1;
        u32 hunter = TownHunter(ctx);
        if (hunter == 0) hunter = LocalHunter(ctx, &weapon);
        if (hunter == 0) { face_mode = 0; return; }
        target = (static_cast<int>(rd16(ctx, hunter + HUNTER_FACING)) + FACE_SIDE) & 0xffff;
    } else {
        target = face_from;
    }
    const int now = static_cast<int>(rd32(ctx, input + INPUT_YAW) & 0xffff);
    const int left = static_cast<s16>(static_cast<u16>(target - now));
    const bool done = std::abs(left) < 0x60 || SteadyNs() - face_since > FACE_LONGEST;
    const int yaw = done ? left : static_cast<int>(std::lround(left * 0.22f));
    if (done) {
        if (face_mode == 2) face_from = -1;
        face_mode = 0;
    }
    if (yaw == 0) return;
    wr32(ctx, input + INPUT_YAW, static_cast<u16>(now + yaw));
    const u32 rig = camera + CAMERA_RIG;
    for (const u32 field : {RIG_YAW, RIG_YAW_NOW}) wr32(ctx, rig + field, static_cast<u16>(rd32(ctx, rig + field) + yaw));
}

void CameraTurnByInput(RCtx* ctx, RFunc original) {
    const u32 camera = ctx->r[0];
    const u32 input = ctx->r[1];
    const bool main_camera = input == camera + CAMERA_INPUT_MAIN;
    const auto angles = [&] { return (rd32(ctx, input + INPUT_YAW) & 0xffff) | rd32(ctx, input + INPUT_PITCH) << 16; };
    const u32 before = main_camera ? angles() : 0;
    original(ctx);
    camera_hook_ran_at.store(SteadyNs(), std::memory_order_relaxed);
    const u32 r0 = ctx->r[0];  // (the original's result stays)
    const bool game_turned = main_camera && angles() != before;  // (the C-stick, the D-pad)
    const float yaw_units = static_cast<float>(camera_turn_yaw.exchange(0.0)) * UNITS_PER_DEGREE * YAW_SIGN +
                            camera_rest_yaw;
    const float pitch_units = static_cast<float>(camera_turn_pitch.exchange(0.0)) * UNITS_PER_DEGREE *
                                  PITCH_SIGN +
                              camera_rest_pitch;
    int yaw = static_cast<int>(yaw_units);
    const int pitch = static_cast<int>(pitch_units);
    camera_rest_yaw = yaw_units - static_cast<float>(yaw);
    camera_rest_pitch = pitch_units - static_cast<float>(pitch);
    // (171) «Apuntado libre»: the hunter's turn of this frame, the main camera's too (the camera's yaw is his facing
    // plus a constant: FaceStep), so the bow and the view stay on the same line
    if (main_camera) yaw += std::clamp(free_aim_camera.exchange(0, std::memory_order_relaxed), -0x2000, 0x2000);
    if (yaw != 0 || pitch != 0) {
        wr32(ctx, input + INPUT_YAW, static_cast<u16>(rd32(ctx, input + INPUT_YAW) + yaw));
        wr32(ctx, input + INPUT_PITCH, AddPitch(rd32(ctx, input + INPUT_PITCH), pitch));
        if (main_camera) {
            const u32 rig = camera + CAMERA_RIG;
            for (const u32 field : {RIG_YAW, RIG_YAW_NOW}) {
                wr32(ctx, rig + field, static_cast<u16>(rd32(ctx, rig + field) + yaw));
            }
            for (const u32 field : {RIG_PITCH, RIG_PITCH_NOW}) {
                wr32(ctx, rig + field, AddPitch(rd32(ctx, rig + field), pitch));
            }
        }
    }
    if (main_camera) {
        FreeTargetStep(ctx, camera);  // (0.2.0-beta: the Target Cam without its panel, before anything reads it)
        FaceStep(ctx, camera, input);
        LockOnStep(ctx, camera, input, game_turned || yaw != 0 || pitch != 0);
        view_yaw = rd32(ctx, camera + CAMERA_RIG + RIG_YAW_NOW) & 0xffff;
    }
    ctx->r[0] = r0;
}

struct Hook {
    u32 addr;          // USA v1.3.0's (config/hooks.txt)
    const char* name;  // as in config/hooks.txt
    RHookFn fn;
};
// ── (0.0.7 prueba 404, Zax: «que la cámara simule la vista del cazador… que siga la cámara normal, que no esté tan
// fijado, que se mueva con límites de la cabeza… como si fuera bodycam, donde se vean las manos y los pies») First person:
// uMhCamera::getViewMatrix (0x00b70fe0; out in r0, the camera in r1) makes the view from the camera's eye, target and up
// (camera + 0x40, + 0x60, + 0x50) through MtMatrix::lookAt. With first_person on, for the top screen's player camera with
// the local hunter in the world (no scene's camera this frame), the eye is put at the hunter's eyes (his feet's place,
// kFpEye up and kFpAhead ahead of his facing) and the target where the game's own camera looks from there: its yaw kept
// within kFpYaw of where the hunter faces (a head turns so far), its pitch within kFpDown below and kFpUp above the
// level (down to his hands and feet). Only the view is made so: the camera's own values are put back at once, so the
// game's camera (its turn, its lock, the touch controls' drag) goes on as ever and the switch off is the game's view.
constexpr float kFpEye = 150.0f, kFpAhead = 22.0f, kFpLook = 600.0f;
constexpr float kFpYaw = 1.40f;   // 80 degrees either side of the facing
constexpr float kFpDown = 1.10f;  // 63 degrees down
constexpr float kFpUp = 0.62f;    // 35 degrees up
constexpr float kFpLevel = 0.17f;
constexpr float kFpTownUp = 40.0f;  // (the town's: the eyes this far above where the camera looks) // the game's camera looks a little down on the hunter: this much is taken as level
float fp_up[3] = {0.0f, 1.0f, 0.0f};  // (the view's up this frame)
bool FpHead(RCtx* ctx, u32 hunter, float px, float pz, float* x, float* y, float* z);
// (prueba 405, a measure: 404's view showed no change on Zax's phone) what the hook sees, every two seconds while on
struct FpSeen { u32 lookats = 0, calls = 0, no_hunter = 0, no_state = 0, scene = 0, other_screen = 0, made = 0; u64 at = 0; u32 cam = 0, vt = 0; };
FpSeen fp_seen;
[[maybe_unused]] void FirstPersonLog() {  // (a measure: not called in the public build)
    if (!options.first_person || frames - fp_seen.at < 120) return;
    LogInfo("first person: {} other views, {} calls in 2 s: {} made, no hunter {}, no state {}, a scene {}, not the top screen {}; camera {:08x} "
            "(class {:08x})", fp_seen.lookats, fp_seen.calls, fp_seen.made, fp_seen.no_hunter, fp_seen.no_state, fp_seen.scene,
            fp_seen.other_screen, fp_seen.cam, fp_seen.vt);
    const u64 at = frames;
    fp_seen = {};
    fp_seen.at = at;
}
// (prueba 406: 405's measure: getViewMatrix is never called as a function, the view is made by MtMatrix::lookAt
// (0x00b70ff0: out r0, eye r1, target r2, up r3) straight from the camera's fields) the hook is on lookAt: a call whose
// eye and target are a camera's own (+ 0x40, + 0x60) is that camera's view
bool FirstPersonPlace(RCtx* ctx, u32 camera, float (&mine)[6]);
// (prueba 407: 406's measure: no lookAt either while the game drew) the view laid on the camera's own fields as its
// projection is asked for (GetProjMatrix, as the top screen is drawn), and the game's values put back as the next frame
// starts (FirstPersonRestore, from Frame), so the game's camera goes on from its own
struct FpHeld { u32 camera = 0; float eye[3]{}, target[3]{}; float mine[6]{}; };
FpHeld fp_held;
void FirstPersonRestore(RCtx* ctx) {
    if (fp_held.camera == 0) return;
    const u32 c = fp_held.camera;
    fp_held.camera = 0;
    // (only if nobody wrote there since: the game's own camera, a new one, keeps its values)
    bool ours = true;
    for (int i = 0; i < 3 && ours; ++i)
        ours = ReadF32(ctx, c + 0x40 + 4 * i) == fp_held.mine[i] && ReadF32(ctx, c + 0x60 + 4 * i) == fp_held.mine[3 + i];
    if (!ours) return;
    for (int i = 0; i < 3; ++i) {
        WriteF32(ctx, c + 0x40 + 4 * i, fp_held.eye[i]);
        WriteF32(ctx, c + 0x60 + 4 * i, fp_held.target[i]);
    }
}
// (prueba 409: 408's measure: the camera's eye and target written as its projection is asked for changed nothing, the
// view is made before) the view matrix the game keeps (where its lookAt left it: found once by its numbers, in the
// camera or its viewport) is the one the picture is drawn with: ours is written there, every frame, as the projection
// is asked for; the camera's own eye and target are never touched
void FpLookAt(const float e[3], const float t[3], const float up[3], float view[16]) {
    float f[3] = {t[0] - e[0], t[1] - e[1], t[2] - e[2]};
    const float fl = std::sqrt(f[0] * f[0] + f[1] * f[1] + f[2] * f[2]);
    if (fl > 1e-6f) for (float& c : f) c /= fl;
    float s[3] = {up[1] * f[2] - up[2] * f[1], up[2] * f[0] - up[0] * f[2], up[0] * f[1] - up[1] * f[0]};
    const float sl = std::sqrt(s[0] * s[0] + s[1] * s[1] + s[2] * s[2]);
    if (sl > 1e-6f) for (float& c : s) c /= sl;
    const float u[3] = {f[1] * s[2] - f[2] * s[1], f[2] * s[0] - f[0] * s[2], f[0] * s[1] - f[1] * s[0]};
    for (int r = 0; r < 3; ++r) {
        view[r * 4 + 0] = -s[r];
        view[r * 4 + 1] = u[r];
        view[r * 4 + 2] = -f[r];
        view[r * 4 + 3] = 0.0f;
    }
    view[12] = s[0] * e[0] + s[1] * e[1] + s[2] * e[2];
    view[13] = -(u[0] * e[0] + u[1] * e[1] + u[2] * e[2]);
    view[14] = f[0] * e[0] + f[1] * e[1] + f[2] * e[2];
    view[15] = 1.0f;
}
std::vector<u32> fp_view_at;  // (camera-relative places the game's view matrix was found at; 0x80000000 | n: viewport n's)
u64 fp_search_told = 0;
bool FpMatches(RCtx* ctx, u32 at, const float (&v)[16]) {
    for (int k = 0; k < 16; ++k) {
        const float g = ReadF32(ctx, at + 4 * k);
        if (!(std::fabs(g - v[k]) <= 0.02f + 0.001f * std::fabs(v[k]))) return false;
    }
    return true;
}
int FirstPersonOnProjection(RCtx* ctx, u32 camera) {
    if (!HeapPointer(camera) || !CameraOnDisplay(ctx, camera, 0)) return 0;
    // (prueba 422) the town's camera: where the game's own takes no turn, the port's drag is taken here, as an orbit
    // about where the game's camera looks (yaw any way round, the height within a range), kept while it is so
    static float town_yaw = 0, town_pitch = 0;
    const bool town = options.town_camera && !CameraTurnActive() && frames - scene_camera_frame > 2;
    if (town) {
        town_camera_at.store(SteadyNs(), std::memory_order_relaxed);
        const double y = camera_turn_yaw.exchange(0.0), p = camera_turn_pitch.exchange(0.0);
        constexpr float kRad = 3.14159265f / 180.0f;
        town_yaw += static_cast<float>(y) * kRad * YAW_SIGN;
        town_pitch = std::clamp(town_pitch + static_cast<float>(p) * kRad * kTownPitchSign, -0.6f, 1.0f);
    } else {
        town_yaw = town_pitch = 0;
    }
    const bool town_turned = town && (town_yaw != 0 || town_pitch != 0);
    if (!options.first_person && !town_turned) return 0;
    float game_view[16], e[3], t[3], up[3];
    for (int i = 0; i < 3; ++i) {
        e[i] = ReadF32(ctx, camera + 0x40 + 4 * i);
        t[i] = ReadF32(ctx, camera + 0x60 + 4 * i);
        up[i] = ReadF32(ctx, camera + 0x50 + 4 * i);
    }
    FpLookAt(e, t, up, game_view);
    const u32 scamera = rd32(ctx, SCAMERA_INSTANCE);
    if (fp_view_at.empty()) {  // (once: where the game keeps this view)
        for (u32 o = 0; o + 64 <= 0x600; o += 4)
            if (FpMatches(ctx, camera + o, game_view)) fp_view_at.push_back(o);
        for (u32 n = 0; n < 8 && HeapPointer(scamera); ++n) {
            const u32 vp = scamera + SCAMERA_VIEWPORTS + n * VIEWPORT_SIZE;
            for (u32 o = 0; o + 64 <= VIEWPORT_SIZE; o += 4)
                if (FpMatches(ctx, vp + o, game_view)) fp_view_at.push_back(0x80000000u | n << 16 | o);
        }
        if (kFpMeasures && frames - fp_search_told > 300) {  // (a measure: off in the public build)
            fp_search_told = frames;
            std::string where;
            for (const u32 w : fp_view_at) where += fmt::format(" {:08x}", w);
            LogInfo("first person: the game's view matrix found at:{}{}", where.empty() ? " nowhere" : where,
                    fmt::format(" (eye {:.0f},{:.0f},{:.0f})", e[0], e[1], e[2]));
        }
        if (fp_view_at.empty()) return 0;
    }
    // (prueba 422) the town's orbit: the eye taken round the place the game's camera looks at
    float e2[3] = {e[0], e[1], e[2]};
    if (town_turned) {
        const float vx = e[0] - t[0], vy = e[1] - t[1], vz = e[2] - t[2];
        const float flat = std::sqrt(vx * vx + vz * vz), len = std::sqrt(vx * vx + vy * vy + vz * vz);
        if (len > 1.0f && std::isfinite(len)) {
            const float yaw1 = std::atan2(vx, vz) + town_yaw;
            const float el1 = std::clamp(std::atan2(vy, flat) + town_pitch, -0.35f, 1.35f);
            e2[0] = t[0] + len * std::sin(yaw1) * std::cos(el1);
            e2[1] = t[1] + len * std::sin(el1);
            e2[2] = t[2] + len * std::cos(yaw1) * std::cos(el1);
        }
    }
    float view[16];
    int made = 2;
    float mine[6];
    bool fp_ok = false;
    if (options.first_person) {  // (the first person from the orbited eye: the camera's own values put back at once)
        for (int i = 0; i < 3; ++i) WriteF32(ctx, camera + 0x40 + 4 * i, e2[i]);
        fp_ok = FirstPersonPlace(ctx, camera, mine);
        for (int i = 0; i < 3; ++i) WriteF32(ctx, camera + 0x40 + 4 * i, e[i]);
    }
    if (fp_ok) {
        const float me[3] = {mine[0], mine[1], mine[2]}, mt[3] = {mine[3], mine[4], mine[5]};
        FpLookAt(me, mt, fp_up, view);
        made = 1;
    } else if (town_turned) {
        const float world_up[3] = {0.0f, 1.0f, 0.0f};
        FpLookAt(e2, t, world_up, view);
    } else {
        return 0;
    }
    for (const u32 w : fp_view_at) {
        const u32 at = (w & 0x80000000u) ? scamera + SCAMERA_VIEWPORTS + ((w >> 16) & 7) * VIEWPORT_SIZE + (w & 0xffff)
                                         : camera + w;
        for (int k = 0; k < 16; ++k) WriteF32(ctx, at + 4 * k, view[k]);
    }
    return made;
}
void FirstPersonView(RCtx* ctx, RFunc original) {
    const u32 camera = ctx->r[1] - 0x40;
    if (!options.first_person || !HeapPointer(camera) || ctx->r[2] != camera + 0x20 || !CameraOnDisplay(ctx, camera, 0)) {
        if (options.first_person) ++fp_seen.lookats;
        original(ctx);
        return;
    }
    int weapon = -1;
    ++fp_seen.calls; fp_seen.cam = camera; fp_seen.vt = rd32(ctx, camera);
    const u32 hunter = options.first_person && HeapPointer(camera) ? LocalHunter(ctx, &weapon) : 0;
    const u32 state = hunter ? rd32(ctx, hunter + HUNTER_STATE) : 0;
    if (!hunter || !HeapPointer(state) || frames - scene_camera_frame <= 2 || !CameraOnDisplay(ctx, camera, 0)) {
        if (options.first_person) {
            if (!hunter) ++fp_seen.no_hunter;
            else if (!HeapPointer(state)) ++fp_seen.no_state;
            else if (frames - scene_camera_frame <= 2) ++fp_seen.scene;
            else ++fp_seen.other_screen;
        }
        original(ctx);
        return;
    }
    ++fp_seen.made;
    if (fp_held.camera == camera) {  // (already laid on the camera's fields: the view is ours)
        original(ctx);
        return;
    }
    float eye[3], target[3];
    for (int i = 0; i < 3; ++i) {
        eye[i] = ReadF32(ctx, camera + 0x40 + 4 * i);
        target[i] = ReadF32(ctx, camera + 0x60 + 4 * i);
    }
    const float px = ReadF32(ctx, state + 0x10), py = ReadF32(ctx, state + 0x14), pz = ReadF32(ctx, state + 0x18);
    const float dx = target[0] - eye[0], dy = target[1] - eye[1], dz = target[2] - eye[2];
    const float flat = std::sqrt(dx * dx + dz * dz);
    if (!std::isfinite(px + py + pz + dx + dy + dz) || flat + std::fabs(dy) < 1.0e-3f) {
        original(ctx);
        return;
    }
    constexpr float kPi = 3.14159265f;
    const float facing = static_cast<float>(rd16(ctx, hunter + 0xa350)) * (2.0f * kPi / 65536.0f);
    float yaw = std::atan2(dx, dz), pitch = std::atan2(dy, flat) + kFpLevel;
    float off = yaw - facing;
    while (off > kPi) off -= 2.0f * kPi;
    while (off < -kPi) off += 2.0f * kPi;
    yaw = facing + std::clamp(off, -kFpYaw, kFpYaw);
    pitch = std::clamp(pitch, -kFpDown, kFpUp);
    const float ex = px + std::sin(facing) * kFpAhead, ey = py + kFpEye, ez = pz + std::cos(facing) * kFpAhead;
    const float fx = std::sin(yaw) * std::cos(pitch), fy = std::sin(pitch), fz = std::cos(yaw) * std::cos(pitch);
    const float mine[6] = {ex, ey, ez, ex + fx * kFpLook, ey + fy * kFpLook, ez + fz * kFpLook};
    for (int i = 0; i < 3; ++i) {
        WriteF32(ctx, camera + 0x40 + 4 * i, mine[i]);
        WriteF32(ctx, camera + 0x60 + 4 * i, mine[3 + i]);
    }
    original(ctx);
    for (int i = 0; i < 3; ++i) {  // (the camera's own, for the game's next frame)
        WriteF32(ctx, camera + 0x40 + 4 * i, eye[i]);
        WriteF32(ctx, camera + 0x60 + 4 * i, target[i]);
    }
}

/// (prueba 408: 407's measure: in the town LocalHunter has none, its unit is not one of the quest's weapon classes)
/// this console's player's unit, whatever its class, as sPlayer keeps it
u32 FpHunter(RCtx* ctx) {
    int weapon = -1;
    if (const u32 h = LocalHunter(ctx, &weapon)) return h;
    const u32 control = rd32(ctx, GAME_CONTROL), players = rd32(ctx, SPLAYER);
    if (!HeapPointer(control) || !HeapPointer(players)) return 0;
    const s8 number = static_cast<s8>(rd8(ctx, control + GAME_CONTROL_PLAYER));
    if (number < 0 || number > 3) return 0;
    const u32 hunter = rd32(ctx, players + SPLAYER_UNITS + 4 * static_cast<u32>(number));
    return HeapPointer(hunter) ? hunter : 0;
}
constexpr float kFpFace = 20.0f, kFpHeadUp = 5.0f;  // (prueba 420: 7 and 3 left the helmet's and shoulders' spikes in sight)
//  // (prueba 411: the eyes, from the head's joint)
constexpr float kFpTilt = 0.18f;  // (prueba 420: 10 degrees; 0.30 with a running lean stared at the ground)
constexpr float kFpLevelShare = 0.5f;  // (prueba 420: half of the head's own up and down kept)
constexpr float kFpUpGain = 3.0f;
float fp_off_pitch = 0.0f;  // (prueba 415: the free look's pitch now)
constexpr float kFpFreeYaw = 2.10f, kFpFreeDown = 1.20f, kFpFreeUp = 1.25f;  // (prueba 414: the free look's reach: 120, 69, 57 degrees)  // (prueba 412: the look 17 degrees under the head's own, his hands and feet in sight)
/// (prueba 412) the head joint and which axes of its world matrix (rows at + 8, + 0x18, + 0x28) point ahead and up,
/// learnt as he stands upright facing ahead; learnt again for another hunter or another model
struct FpHeadAxes { u32 hunter = 0, count = 0; int joint = -1, ahead = -1, up = -1; float ahead_sign = 1, up_sign = 1; };
FpHeadAxes fp_axes;
bool FpHeadView(RCtx* ctx, u32 hunter, float px, float pz, float facing, float (&head)[3], float (&fwd)[3], float (&up)[3]) {
    const u32 count = rd32(ctx, hunter + 0x220), list = rd32(ctx, hunter + 0x224);
    if (count < 8 || count > 255 || !HeapPointer(list)) return false;
    if (fp_axes.hunter != hunter || fp_axes.count != count) fp_axes = FpHeadAxes{hunter, count};
    auto axis = [&](u32 j, int a, float (&v)[3]) {
        for (int k = 0; k < 3; ++k) v[k] = ReadF32(ctx, j + 8 + 0x10 * a + 4 * k);
        const float l = std::sqrt(v[0] * v[0] + v[1] * v[1] + v[2] * v[2]);
        if (!(l > 1.0e-4f) || !std::isfinite(l)) return false;
        for (float& c : v) c /= l;
        return true;
    };
    static u64 dumped = 0;  // (prueba 413, a measure: his middle's joints, every 10 s, seen against his facing)
    if (kFpMeasures && frames - dumped > 1200) {  // (off in the public build)
        dumped = frames;
        std::string line;
        const float ax = std::sin(facing), az = std::cos(facing);
        for (u32 i = 0; i < count; ++i) {
            const u32 j = list + i * 0xa8;
            const u8 mirror = rd8(ctx, j + 0x98);
            const float jx = ReadF32(ctx, j + 0x38) - px, jy = ReadF32(ctx, j + 0x3c), jz = ReadF32(ctx, j + 0x40) - pz;
            if (!std::isfinite(jx + jy + jz) || jx * jx + jz * jz > 80.0f * 80.0f) continue;
            line += fmt::format(" {}{}p{}:a{:.0f},s{:.0f},y{:.0f}", i, mirror == i || mirror == 0xff ? "c" : "", rd8(ctx, j + 0x95),
                                jx * ax + jz * az, jx * az - jz * ax, jy);
            for (int a = 0; a < 3; ++a) {
                float v[3];
                for (int k = 0; k < 3; ++k) v[k] = ReadF32(ctx, j + 8 + 0x10 * a + 4 * k);
                line += fmt::format("|{:.1f},{:.1f}", v[0] * ax + v[2] * az, v[1]);
            }
        }
        LogInfo("first person: his joints (number, c middle, p parent: ahead, side, height | each axis ahead, up):{}", line);
    }
    if (fp_axes.joint < 0) {  // (learning: the highest joint down his middle, standing, its axes plain)
        float hx, hy, hz;
        if (!FpHead(ctx, hunter, px, pz, &hx, &hy, &hz)) return false;
        int which = -1;
        for (u32 i = 0; i < count && which < 0; ++i) {
            const u32 j = list + i * 0xa8;
            if (ReadF32(ctx, j + 0x3c) == hy && ReadF32(ctx, j + 0x38) == hx) which = static_cast<int>(i);
        }
        if (which < 0) return false;
        const u32 j = list + static_cast<u32>(which) * 0xa8;
        const float ahead[3] = {std::sin(facing), 0.0f, std::cos(facing)};
        int fa = -1, ua = -1;
        float fs = 1, us = 1, fbest = 0.85f, ubest = 0.85f;
        for (int a = 0; a < 3; ++a) {
            float v[3];
            if (!axis(j, a, v)) return false;
            const float df = v[0] * ahead[0] + v[2] * ahead[2], du = v[1];
            if (std::fabs(df) > fbest) { fbest = std::fabs(df); fa = a; fs = df < 0 ? -1.0f : 1.0f; }
            if (std::fabs(du) > ubest) { ubest = std::fabs(du); ua = a; us = du < 0 ? -1.0f : 1.0f; }
        }
        if (fa < 0 || ua < 0 || fa == ua) return false;  // (not standing upright this frame: learnt later)
        fp_axes.joint = which, fp_axes.ahead = fa, fp_axes.up = ua, fp_axes.ahead_sign = fs, fp_axes.up_sign = us;
        LogInfo("first person: the head is joint {} of {}, ahead its axis {}{}, up its axis {}{}", which, count,
                fs < 0 ? "-" : "+", fa, us < 0 ? "-" : "+", ua);
    }
    const u32 j = list + static_cast<u32>(fp_axes.joint) * 0xa8;
    head[0] = ReadF32(ctx, j + 0x38), head[1] = ReadF32(ctx, j + 0x3c), head[2] = ReadF32(ctx, j + 0x40);
    if (!std::isfinite(head[0] + head[1] + head[2])) return false;
    if (!axis(j, fp_axes.ahead, fwd) || !axis(j, fp_axes.up, up)) return false;
    for (int k = 0; k < 3; ++k) fwd[k] *= fp_axes.ahead_sign, up[k] *= fp_axes.up_sign;
    return true;
}
/// (prueba 411) his head's place in the world this frame: of the joints down his middle (each its own mirror, or none),
/// near his feet's column, the highest (the joint's world matrix at + 8, its place at + 0x38: zax_drink_legs_game.inc)
bool FpHead(RCtx* ctx, u32 hunter, float px, float pz, float* x, float* y, float* z) {
    const u32 count = rd32(ctx, hunter + 0x220), list = rd32(ctx, hunter + 0x224);
    if (count < 8 || count > 255 || !HeapPointer(list)) return false;
    float best = -1.0e9f;
    bool found = false;
    for (u32 i = 0; i < count; ++i) {
        const u32 j = list + i * 0xa8;
        const u8 mirror = rd8(ctx, j + 0x98);
        if (mirror != i && mirror != 0xff) continue;
        const float jx = ReadF32(ctx, j + 0x38), jy = ReadF32(ctx, j + 0x3c), jz = ReadF32(ctx, j + 0x40);
        if (!std::isfinite(jx + jy + jz)) continue;
        const float ox = jx - px, oz = jz - pz;
        if (ox * ox + oz * oz > 60.0f * 60.0f) continue;  // (a joint left where the model was made)
        if (jy > best) { best = jy; *x = jx; *y = jy; *z = jz; found = true; }
    }
    return found;
}
bool FirstPersonPlace(RCtx* ctx, u32 camera, float (&mine)[6]) {
    // (prueba 419: «Tercera persona al fijar») while the camera follows a monster the lock-on chose, the game's own view
    if (options.fp_lock_third && SteadyNs() - lock_followed_at.load(std::memory_order_relaxed) < 300000000) return false;
    ++fp_seen.calls; fp_seen.cam = camera; fp_seen.vt = rd32(ctx, camera);
    const u32 hunter = FpHunter(ctx);
    const u32 state = hunter ? rd32(ctx, hunter + HUNTER_STATE) : 0;
    if (!hunter) {
        // (prueba 410: in the town sPlayer gives no unit) the eyes where the game's camera looks (it follows the hunter,
        // about his chest), a little up, and the look the camera's own
        ++fp_seen.no_hunter;
        if (frames - scene_camera_frame <= 2) return false;
        float e[3], t[3];
        for (int i = 0; i < 3; ++i) { e[i] = ReadF32(ctx, camera + 0x40 + 4 * i); t[i] = ReadF32(ctx, camera + 0x60 + 4 * i); }
        const float dx = t[0] - e[0], dy = t[1] - e[1], dz = t[2] - e[2], flat = std::sqrt(dx * dx + dz * dz);
        if (!std::isfinite(dx + dy + dz + t[0] + t[1] + t[2]) || flat < 1.0e-3f) return false;
        const float yaw = std::atan2(dx, dz), pitch = std::clamp(std::atan2(dy, flat) + kFpLevel, -kFpDown, kFpUp);
        const float fx = std::sin(yaw) * std::cos(pitch), fy = std::sin(pitch), fz = std::cos(yaw) * std::cos(pitch);
        const float ex = t[0] + std::sin(yaw) * kFpAhead, ey = t[1] + kFpTownUp, ez = t[2] + std::cos(yaw) * kFpAhead;
        const float m[6] = {ex, ey, ez, ex + fx * kFpLook, ey + fy * kFpLook, ez + fz * kFpLook};
        for (int i = 0; i < 6; ++i) mine[i] = m[i];
        ++fp_seen.made;
        return true;
    }
    if (!HeapPointer(state)) { ++fp_seen.no_state; return false; }
    if (frames - scene_camera_frame <= 2) { ++fp_seen.scene; return false; }
    float eye[3], target[3];
    for (int i = 0; i < 3; ++i) {
        eye[i] = ReadF32(ctx, camera + 0x40 + 4 * i);
        target[i] = ReadF32(ctx, camera + 0x60 + 4 * i);
    }
    const float px = ReadF32(ctx, state + 0x10), py = ReadF32(ctx, state + 0x14), pz = ReadF32(ctx, state + 0x18);
    const float dx = target[0] - eye[0], dy = target[1] - eye[1], dz = target[2] - eye[2];
    const float flat = std::sqrt(dx * dx + dz * dz);
    if (!std::isfinite(px + py + pz + dx + dy + dz) || flat + std::fabs(dy) < 1.0e-3f) return false;
    // (his place is where the game's camera looks, give or take: else it is not his place, and nothing is done)
    {
        const float tx = target[0] - px, tz = target[2] - pz;
        if (tx * tx + tz * tz > 600.0f * 600.0f) { ++fp_seen.other_screen; return false; }
    }
    constexpr float kPi = 3.14159265f;
    const float facing = static_cast<float>(rd16(ctx, hunter + 0xa350)) * (2.0f * kPi / 65536.0f);
    float yaw = std::atan2(dx, dz), pitch = std::atan2(dy, flat) + kFpLevel;
    float off = yaw - facing;
    while (off > kPi) off -= 2.0f * kPi;
    while (off < -kPi) off += 2.0f * kPi;
    yaw = facing + std::clamp(off, -kFpYaw, kFpYaw);
    pitch = std::clamp(pitch, -kFpDown, kFpUp);
    // (0.0.7 prueba 411, Zax: «que siga toda la animación de la cabeza, agitamiento… que se vean las manos, el hombro, el
    // pecho, que no se vea como cámara adelante») the eyes are his head's: the highest joint down his middle, where the
    // game puts it this frame (it bobs, shakes and leans with every motion), a hair before his face; without it, his
    // feet's place and an eye's height
    fp_up[0] = 0.0f, fp_up[1] = 1.0f, fp_up[2] = 0.0f;
    // (0.0.7 prueba 412, Zax: «sigue sin seguir a la cabeza… cuando ruedo tampoco la cámara le sigue; seamos la cabeza
    // como tal») the head itself: its joint (learnt once as he stands: the highest down his middle, the axes of its world
    // matrix that point where he faces and up) gives the eyes' place and their look, a little down (kFpTilt: his hands,
    // his weapon and his feet in sight), and their up: he rolls, the view rolls; he bows, it bows
    float head[3], fwd[3], up[3];
    if (FpHeadView(ctx, hunter, px, pz, facing, head, fwd, up)) {
        // (prueba 419: «Movimiento de cabeza») the head's motion eased by how much of it the player wants to see
        {
            static float sh[3], sf[3], su[3];
            static u64 seen_at = 0;
            const float a = options.fp_shake >= 100 || frames - seen_at > 3 ? 1.0f : 0.05f + 0.95f * options.fp_shake / 100.0f;
            seen_at = frames;
            for (int i = 0; i < 3; ++i) {
                sh[i] += (head[i] - sh[i]) * a, sf[i] += (fwd[i] - sf[i]) * a, su[i] += (up[i] - su[i]) * a;
                head[i] = sh[i];
            }
            const float fl = std::sqrt(sf[0] * sf[0] + sf[1] * sf[1] + sf[2] * sf[2]), ul = std::sqrt(su[0] * su[0] + su[1] * su[1] + su[2] * su[2]);
            if (fl > 1.0e-4f && ul > 1.0e-4f) for (int i = 0; i < 3; ++i) fwd[i] = sf[i] / fl, up[i] = su[i] / ul;
        }
        // (0.0.7 prueba 421, Zax: «el personaje no responde al giro del joystick ni con la cámara, solo va en línea recta;
        // como estaba antes») with the free look on, the eyes look where the game's own camera looks (the drag and the
        // right stick turn it, and the pad goes by it, as ever), from the head's place; the head's own motion (its bob,
        // its nods, its roll, its shakes: how it moves against its eased self) is laid over that look, as much as
        // «Movimiento de cabeza» says. Off, the eyes are the head's alone (below)
        if (options.fp_free) {
            static float slow_yaw = 0, slow_pitch = 0, slow_roll = 0;
            static u64 slow_at = 0;
            auto wrap = [&](float a) { while (a > kPi) a -= 2.0f * kPi; while (a < -kPi) a += 2.0f * kPi; return a; };
            const float hz = std::sqrt(fwd[0] * fwd[0] + fwd[2] * fwd[2]);
            const float head_yaw = std::atan2(fwd[0], fwd[2]), head_pitch = std::atan2(fwd[1], hz);
            // the roll: the head's up against the up a level look would have
            float lvl_up[3] = {-fwd[0] * fwd[1], hz * hz, -fwd[2] * fwd[1]};
            const float ll = std::sqrt(lvl_up[0] * lvl_up[0] + lvl_up[1] * lvl_up[1] + lvl_up[2] * lvl_up[2]);
            float head_roll = 0;
            if (ll > 1.0e-4f) {
                for (float& c : lvl_up) c /= ll;
                const float cr[3] = {lvl_up[1] * up[2] - lvl_up[2] * up[1], lvl_up[2] * up[0] - lvl_up[0] * up[2], lvl_up[0] * up[1] - lvl_up[1] * up[0]};
                head_roll = std::atan2(cr[0] * fwd[0] + cr[1] * fwd[1] + cr[2] * fwd[2],
                                       lvl_up[0] * up[0] + lvl_up[1] * up[1] + lvl_up[2] * up[2]);
            }
            if (frames - slow_at > 3) slow_yaw = head_yaw, slow_pitch = head_pitch, slow_roll = head_roll;
            slow_at = frames;
            slow_yaw += wrap(head_yaw - slow_yaw) * 0.08f, slow_pitch += (head_pitch - slow_pitch) * 0.08f;
            slow_roll += (head_roll - slow_roll) * 0.08f;
            const float share = options.fp_shake / 100.0f;
            const float d_yaw = std::clamp(wrap(head_yaw - slow_yaw), -0.5f, 0.5f) * share;
            const float d_pitch = std::clamp(head_pitch - slow_pitch, -0.5f, 0.5f) * share;
            const float d_roll = std::clamp(wrap(head_roll - slow_roll), -0.6f, 0.6f) * share;
            // the game's camera's look: its yaw as it is, its pitch from its own level, up reaching further
            const float cam_yaw = std::atan2(dx, dz);
            float cam_pitch = std::atan2(dy, flat) + kFpLevel;
            if (cam_pitch > 0) cam_pitch *= kFpUpGain;
            const float yaw2 = cam_yaw + d_yaw, pitch2 = std::clamp(cam_pitch + d_pitch - kFpTilt, -kFpFreeDown, kFpFreeUp);
            const float f2[3] = {std::sin(yaw2) * std::cos(pitch2), std::sin(pitch2), std::cos(yaw2) * std::cos(pitch2)};
            float u2[3] = {-f2[0] * f2[1], std::cos(pitch2) * std::cos(pitch2), -f2[2] * f2[1]};
            const float ul = std::sqrt(u2[0] * u2[0] + u2[1] * u2[1] + u2[2] * u2[2]);
            if (ul > 1.0e-4f) for (float& c : u2) c /= ul;
            {  // rolled about the look
                const float c = std::cos(d_roll), sn = std::sin(d_roll), d = f2[0] * u2[0] + f2[1] * u2[1] + f2[2] * u2[2];
                const float x[3] = {f2[1] * u2[2] - f2[2] * u2[1], f2[2] * u2[0] - f2[0] * u2[2], f2[0] * u2[1] - f2[1] * u2[0]};
                for (int i = 0; i < 3; ++i) u2[i] = u2[i] * c + x[i] * sn + f2[i] * d * (1.0f - c);
            }
            // «Volver la mirada al correr»: on the move, with the camera let be, the game's camera comes round behind him
            {
                static float expect = 1.0e9f;
                static u64 turned = 0;
                if (expect < 1.0e8f && std::fabs(wrap(cam_yaw - expect)) > 0.003f) turned = frames;
                expect = 1.0e9f;
                static float lpx = 0, lpz = 0;
                const bool moving = std::hypot(px - lpx, pz - lpz) > 0.5f;
                lpx = px, lpz = pz;
                const float k = options.fp_return == 0 ? 0.0f : options.fp_return == 2 ? 0.08f : 0.03f;
                const u32 sm = rd32(ctx, SCAMERA_INSTANCE);
                if (k > 0 && moving && frames - turned > 50 && HeapPointer(sm)) {
                    const float step = wrap(facing - cam_yaw) * k;
                    const int units = static_cast<int>(std::lround(step * 65536.0f / (2.0f * kPi)));
                    if (units != 0) {
                        const u32 input = sm + CAMERA_INPUT_MAIN, rig = sm + CAMERA_RIG;
                        wr32(ctx, input + INPUT_YAW, static_cast<u16>((rd32(ctx, input + INPUT_YAW) & 0xffff) + units));
                        for (const u32 field : {RIG_YAW, RIG_YAW_NOW})
                            wr32(ctx, rig + field, static_cast<u16>((rd32(ctx, rig + field) & 0xffff) + units));
                        expect = cam_yaw + units * (2.0f * kPi / 65536.0f);
                    }
                } else {
                    expect = cam_yaw;
                }
            }
            const float lift = kFpHeadUp + (options.fp_eye - 50) * 0.3f;
            float fh[3] = {std::sin(head_yaw), 0.0f, std::cos(head_yaw)};
            const float e[3] = {head[0] + fh[0] * kFpFace, head[1] + lift, head[2] + fh[2] * kFpFace};
            const float m[6] = {e[0], e[1], e[2], e[0] + f2[0] * kFpLook, e[1] + f2[1] * kFpLook, e[2] + f2[2] * kFpLook};
            for (int i = 0; i < 6; ++i) mine[i] = m[i];
            for (int i = 0; i < 3; ++i) fp_up[i] = u2[i];
            ++fp_seen.made;
            return true;
        }
        // (0.0.7 prueba 420, Zax's video: the run's lean and the head's nods kept the eyes on the ground) half of the
        // head's own pitch is taken back toward the level: the head still bobs, rolls and turns, the eyes see ahead
        {
            const float horiz = std::sqrt(fwd[0] * fwd[0] + fwd[2] * fwd[2]);
            const float pitch_head = std::atan2(fwd[1], horiz);
            float rgt[3] = {fwd[1] * up[2] - fwd[2] * up[1], fwd[2] * up[0] - fwd[0] * up[2], fwd[0] * up[1] - fwd[1] * up[0]};
            const float rl = std::sqrt(rgt[0] * rgt[0] + rgt[1] * rgt[1] + rgt[2] * rgt[2]);
            if (rl > 1.0e-4f && horiz > 1.0e-3f) {
                for (float& c : rgt) c /= rl;
                const float a = -pitch_head * kFpLevelShare, c = std::cos(a), sn = std::sin(a);
                for (float* v : {fwd, up}) {
                    const float d = rgt[0] * v[0] + rgt[1] * v[1] + rgt[2] * v[2];
                    const float x[3] = {rgt[1] * v[2] - rgt[2] * v[1], rgt[2] * v[0] - rgt[0] * v[2], rgt[0] * v[1] - rgt[1] * v[0]};
                    for (int i = 0; i < 3; ++i) v[i] = v[i] * c + x[i] * sn + rgt[i] * d * (1.0f - c);
                }
            }
        }
        // (0.0.7 prueba 414, Zax: «sin romper la animación natural de la cabeza, que se pueda direccionar con el touch: una
        // cámara libre para ver a detalle») the game's camera turned by hand (the touch's drag, the right stick: its yaw and
        // pitch from frame to frame) turns the eyes from where the head looks, by as much; the head's own motion stays
        // under it. Let be while he moves, the eyes come back to the head's look
        {
            static float last_yaw = 0, last_pitch = 0, off_yaw = 0, off_pitch = 0, last_px = 0, last_pz = 0;
            static u64 last_frame = 0, turned_at = 0;
            const float now_yaw = std::atan2(dx, dz), now_pitch = std::atan2(dy, flat);
            if (frames - last_frame <= 3) {
                float dyaw = now_yaw - last_yaw;
                while (dyaw > kPi) dyaw -= 2.0f * kPi;
                while (dyaw < -kPi) dyaw += 2.0f * kPi;
                const float dpitch = now_pitch - last_pitch;
                if (std::fabs(dyaw) < 0.5f && std::fabs(dpitch) < 0.5f) {  // (a jump is the game placing its camera anew)
                    off_yaw = std::clamp(off_yaw + dyaw, -kFpFreeYaw, kFpFreeYaw);
                    // (prueba 415, Zax: «no puedo mirar hacia arriba»: the game's own camera tilts up very little before
                    // its limit) above the head's look the drag counts kFpUpGain times
                    const float gain = off_pitch > 0.0f || (off_pitch == 0.0f && dpitch > 0.0f) ? kFpUpGain : 1.0f;
                    off_pitch = std::clamp(off_pitch + dpitch * gain, -kFpFreeDown, kFpFreeUp);
                    if (std::fabs(dyaw) + std::fabs(dpitch) > 0.002f) turned_at = frames;
                }
                const float moved = std::hypot(px - last_px, pz - last_pz);
                const float back = options.fp_return == 0 ? 1.0f : options.fp_return == 2 ? 0.80f : 0.92f;  // (prueba 419)
                if (moved > 0.5f && frames - turned_at > 45) { off_yaw *= back; off_pitch *= back; }
                if (!options.fp_free) off_yaw = off_pitch = 0;  // (prueba 419: «Mirada libre» off)
            } else {
                off_yaw = off_pitch = 0;
            }
            last_yaw = now_yaw, last_pitch = now_pitch, last_frame = frames, last_px = px, last_pz = pz;
            fp_off_pitch = off_pitch;
            // turned about the world's up by the yaw, then about the eyes' right by the pitch
            auto turn = [](float (&v)[3], const float (&k)[3], float a) {
                const float c = std::cos(a), sn = std::sin(a), d = k[0] * v[0] + k[1] * v[1] + k[2] * v[2];
                const float x[3] = {k[1] * v[2] - k[2] * v[1], k[2] * v[0] - k[0] * v[2], k[0] * v[1] - k[1] * v[0]};
                for (int i = 0; i < 3; ++i) v[i] = v[i] * c + x[i] * sn + k[i] * d * (1.0f - c);
            };
            const float world_up[3] = {0.0f, 1.0f, 0.0f};
            turn(fwd, world_up, off_yaw);
            turn(up, world_up, off_yaw);
            float right[3] = {fwd[1] * up[2] - fwd[2] * up[1], fwd[2] * up[0] - fwd[0] * up[2], fwd[0] * up[1] - fwd[1] * up[0]};
            const float rl = std::sqrt(right[0] * right[0] + right[1] * right[1] + right[2] * right[2]);
            if (rl > 1.0e-4f) {
                for (float& c : right) c /= rl;
                turn(fwd, right, off_pitch);
                turn(up, right, off_pitch);
            }
            // (0.0.7 prueba 418, Zax: «el seguimiento mediante cámara, mala idea; mejor el que no tenía seguimiento por
            // joystick y por cámara, así nativo, movimientos naturales») 416-417's turning of the game's camera toward the
            // view is gone: the pad goes by the game's own camera as ever
        }
        // (prueba 415) looking up, the look's tilt down goes away
        const float tilt = kFpTilt * std::clamp(1.0f - fp_off_pitch / 0.35f, 0.0f, 1.0f);
        const float c = std::cos(tilt), sn = std::sin(tilt);
        float f2[3], u2[3];
        for (int i = 0; i < 3; ++i) { f2[i] = fwd[i] * c - up[i] * sn; u2[i] = up[i] * c + fwd[i] * sn; }
        const float lift = kFpHeadUp + (options.fp_eye - 50) * 0.3f;  // (prueba 419: «Altura de los ojos», 15 either way)
        const float e[3] = {head[0] + fwd[0] * kFpFace + up[0] * lift, head[1] + fwd[1] * kFpFace + up[1] * lift,
                            head[2] + fwd[2] * kFpFace + up[2] * lift};
        const float m[6] = {e[0], e[1], e[2], e[0] + f2[0] * kFpLook, e[1] + f2[1] * kFpLook, e[2] + f2[2] * kFpLook};
        for (int i = 0; i < 6; ++i) mine[i] = m[i];
        for (int i = 0; i < 3; ++i) fp_up[i] = u2[i];
        ++fp_seen.made;
        return true;
    }
    float hx = px, hy = py + kFpEye, hz = pz;
    FpHead(ctx, hunter, px, pz, &hx, &hy, &hz);
    const float ex = hx + std::sin(facing) * kFpFace, ey = hy + kFpHeadUp, ez = hz + std::cos(facing) * kFpFace;
    const float fx = std::sin(yaw) * std::cos(pitch), fy = std::sin(pitch), fz = std::cos(yaw) * std::cos(pitch);
    const float m[6] = {ex, ey, ez, ex + fx * kFpLook, ey + fy * kFpLook, ez + fz * kFpLook};
    for (int i = 0; i < 6; ++i) mine[i] = m[i];
    ++fp_seen.made;
    return true;
}

constexpr Hook HOOKS[] = {
    {0x006442f8, "sMain::updateFrameTiming", UpdateFrameTiming},
    {0x00af5250, "sMhMain::frame", Frame},
    {0x00c46380, "uMhCamera::getProjMatrix", GetProjMatrix},
    {0x00b70ff0, "MtMatrix::lookAt", FirstPersonView},  // (prueba 404/406: first person, the camera's view)
    {0x002535f8, "uFreeCamera::getProjMatrix", GetProjMatrix},
    {0x0032e338, "uMotionCamera::getProjMatrix", SceneProjection},
    {0x00633188, "nDraw::Scene::Scene", SceneCtor},
    {0x0062e184, "nDraw::DisplayBuffer::init", DisplayBufferInit},
    {0x00aefd44, "sCamera::Viewport::updateRegion", UpdateRegion},
    {0x002951fc, "PanelManager::processTouch", PanelProcessTouch},
    {0x0028f2f0, "PanelManager::touchAllowed", PanelTouchAllowed},
    {0x00288f4c, "PanelManager::isTapped", PanelIsTapped},
    {0x00694c98, "sMhPad::update", MhPadUpdate},
    {0x00bfcfd8, "sMhCamera::turnByInput", CameraTurnByInput},
    {0x00b7c010, "QuestFlow::startQuest", StartQuest},
    {0x0065c18c, "aQuest::playing", QuestPlaying},
    {0x00ae65a4, "nLayout::objectConstants", LayoutObjectConstants},
    {0x00b92e24, "QuestHud::updatePanels", QuestPanels},
    {0x002bc238, "uBloomFilter::render", FilterRender},
    {0x003b0804, "uMotionBlurFilter::render", FilterRender},
    {0x001b0890, "uDOFFilter::render", FilterRender},
    {0x002bd53c, "uBokehFilter::render", FilterRender},
    {0x003b2938, "uRadialBlurFilter::render", FilterRender},
    {0x002d3168, "uMultiBlurFilter::render", FilterRender},
    {0x0025655c, "uHazeFilter::render", FilterRender},
    {0x003dd740, "uColorCorrectFilter::render", FilterRender},
    {0x002bffc0, "uColorFilter::render", FilterRender},
    {0x003a1a6c, "uCrossFadeFilter::render", FilterRender},
    {0x003aeccc, "uImagePlaneFilter::render", FilterRender},
    {0x0040a218, "uImagePlaneFilterRange::render", FilterRender},
    {0x003808ac, "uOutlineFilter::render", FilterRender},
    {0x00385c34, "uTVNoiseFilter::render", FilterRender},
};

/// Where a hook point is in this library: the libraries name their hook points, so another
/// version of the game (EUR, whose code sits a little further along) finds them by name;
/// a library without names is USA v1.3.0's.
u32 HookAddress(const RCodeInfo& info, const Hook& hook) {
    if (info.hook_names) {
        for (u32 i = 0; i < info.hook_count; ++i) {
            if (info.hook_names[i] && std::string_view(info.hook_names[i]) == hook.name) {
                return info.hook_addrs[i];
            }
        }
    }
    return hook.addr;
}

} // namespace

void SetPlatform(Platform* p) {
    platform = p ? p : &null_platform;
}

void SetWindowSize(std::uint32_t width, std::uint32_t height) {
    window_width = width;
    window_height = height;
}

std::vector<std::string> Install(const RCodeInfo& info) {
    std::vector<std::string> log;
    HuntAids::Reset();  // (its options are read with the others, below)
    HuntAids::SetLog([](const std::string& line) { LogInfo("{}", line); });
    options = LoadOptions(log);
    PublishSceneSwitches(options);
    // (gather.cpp calls the game's functions only when this library has them at this version's addresses)
    if (const std::string why = Gather::Check(info); !why.empty()) log.push_back(why);
    {
        // (the legs while he drinks call two functions of the game's models: only where this library has them, at this
        // version's addresses)
        const RFuncEntry* first = info.table;
        const RFuncEntry* last = info.table ? info.table + info.count : nullptr;
        const GameAddr* missing = nullptr;
        for (const GameAddr* fn : {&FN_MODEL_SET_MOTION, &FN_MODEL_TAKE_IN}) {
            const u32 address = *fn;
            const RFuncEntry* it = std::lower_bound(first, last, address, [](const RFuncEntry& e, u32 a) { return e.addr < a; });
            if (missing == nullptr && !(fn->Known() && it != last && it->addr == address && it->mode == 0)) {
                missing = fn;
            }
        }
        drink_legs_usable = missing == nullptr;
        if (options.qol_drink_legs) {
            log.push_back(drink_legs_usable
                              ? "the legs walk while drinking: on (with qol_drink_walk; the walk is played on the legs' joints alone)"
                              : fmt::format("the legs walk while drinking: off with this code library: {} (USA v1.3.0's {:08X})",
                                            missing->Known() ? fmt::format("it has no function at {:08X}", static_cast<u32>(*missing))
                                                             : std::string("no address of this version for the game's function"),
                                            missing->Usa()));
        }
    }
    if (HuntAids::MonstersOnMap()) log.push_back("monsters always on the map: large monsters kept painted (quests alone)");
    if (HuntAids::DamageNumbersOn()) log.push_back("damage numbers: each hit's damage over the monster (the app draws them)");
    if (options.widescreen_match) {
        // "match": the top screen takes the window's shape. It has to be resolved here, before
        // the game's first area (the layout and the code's size tunables are fixed in this
        // call) and the renderer does not exist yet, so the frontend passed its size.
        options.widescreen = window_height > 0 && window_width > window_height
                                 ? static_cast<float>(window_width) / window_height
                                 : 0.0f;
#ifdef __ANDROID__
        // Android uses one uniform display scale. Match the camera to the real guest
        // framebuffer, including tile rounding, before installing the widescreen hooks.
        if (options.wide_render && options.widescreen > 0.0f) {
            const u32 rows = WideRows();
            options.widescreen = rows ? rows / static_cast<float>(LCD_COLUMNS) : NATIVE_ASPECT;
        }
#endif
        log.push_back(options.widescreen > 0
                          ? fmt::format("widescreen: match, the window's shape {:.4f} ({}x{})",
                                        options.widescreen, window_width, window_height)
                          : "widescreen: match, but no landscape window size was passed; off");
    }
    // a new boot (Azahar can start the game again in the same process): nothing carries over
    // from the last one, whose emulated clock and game objects are gone
    frames = box_frame_at = dialog_drawn_at = item_count_drawn_at = 0;
    talk_plate_at = 0, talk_drawn_count = 0;
    context_actions.store(0,std::memory_order_relaxed);
    PublishMenuCursor({});
    dlc_installed = -1, dlc_flags_phase = 0, dlc_flags_backup.clear(), dlc_flags_failed = false, dlc_flags_set = 0;
    supply_flight_seen = 0, supply_taken = 0, supply_taken_ns = 0;
    owner_regions.clear();
    quest_start_held = 0;
    target_held = 0;
    scene_camera_frame = 0;
    cinematic_skip.sample(false,0);
    skip_offered = false;
    skip_held = skip_tap_direct = skip_tap_seen = skip_complete = false;
    skip_tap = 0;
    skip_polls = 0;
    end_hold_since = 0;
    end_hold_fraction = 0.0f;
    end_requested = false;
    end_cut = false;
    last_panel_touch = 0xFFFFFFFF;
    quest_panels_ran = false;
    quest_map_slot = -1;
    quest_map_drawn = false;
    quest_choice = {};
    quest_items_slot = -1, quest_items_wide = quest_items_drawn = items_wide_shown = false;
    items_choice = {};
    touch_items_choice = {}, touch_items_wide = false;
    items_missing_logged = 0;
    last_panel_states = 0xFFFFFFFF;
    filters_drawn = filters_skipped = 0;
    filters_logged = skipped_logged = 0xFFFFFFFF;
    filters_since = 0;
    filters_seen = filters_seen_skipped = filters_seen_said = filters_seen_skipped_said = filters_seen_lines = 0;
    filters_seen_place = -2;
    quest_map_report_key = ~u64{0};
    quest_map_reports = 0;
    quest_hunting_since = 0;
    motion_blur_logged = 0;
    camera_turn_yaw = camera_turn_pitch = 0.0;
    camera_hook_ran_at = 0;
    camera_rest_yaw = camera_rest_pitch = 0.0f;
    lock_on = false;
    free_target = 0;
    free_found[0] = free_found[1] = 0xffff;
    panel_target_last = 0;
    target_panel_last = true;
    target_free_tap = false;
    target_free_sound = 0;
    target_next_kind_now = -1;
    lock_part = LOCK_PART_BODY;
    lock_part_side = -1;
    lock_parts = MonsterParts{};
    lock_parts_info = 0;
    lock_followed_at = 0;
    gs_candidate = -1;
    gs_sampled_at = 0;
    lock_hand_at = 0;
    lock_monster = 0;
    lock_time = 0;
    for (int k = 0; k < HUD_PART_COUNT; ++k) {
        hud_drawn_at[k] = 0;
    }
    for (int i = 0; i < HUD_OBJECT_COUNT; ++i) {
        hud_object_drawn_at[i] = 0;
    }
    {
        std::lock_guard lock(game_state_mutex);
        quest_hud_visible = false;
        game_state_logged = GameState{};
        game_state = FreshGameState();  // (171, on the phone: the pad was back on the start's black screen; this put 0 here)
    }
    // local wireless play over network rooms, for any program on recompiled code
    P().InstallNetSync(options.net_sync, options.net_sync_slack, log);
    if (!info.set_hook || info.hook_count == 0) {
        return log; // a test program, or a library from before hook points
    }
    if (options.fps_cap > 0) {
        log.push_back(fmt::format("frame-rate cap {}", options.fps_cap));
    }
    if (RefreshRate() > 0) {
        log.push_back(fmt::format("emulated screen refresh rate {} Hz{} (experimental)", RefreshRate(),
                                  options.refresh_rate > 0 ? "" : ", as fps"));
    }
#if __has_include("mh4n/pacing_trace.h")  // (the runtime's headers, as guest_sleep.h above)
    if (options.job_poll_us > 0 && JOB_POLL_SLEEP_RET.Known()) {
        mh4n::g_sleep_filter = &JobPollSleep;
        log.push_back(fmt::format("the game's job workers look for work every {} us {} (not every 1 ms)",
                                  options.job_poll_us, options.job_poll_all ? "at any FPS limit" : "above 60 FPS"));
    }
#endif
    if (options.widescreen > 0) {
        log.push_back(WideRows() ? fmt::format("widescreen: top screen rendered {}x{} (experimental)",
                                               WideRows(), LCD_COLUMNS)
                                 : fmt::format("widescreen: 3D view {} to aspect ratio {:.4f}",
                                               options.widescreen > NATIVE_ASPECT ? "widened" : "narrowed",
                                               options.widescreen));
        SetScreenAspect(options.widescreen, log);
        if (WideRows()) {
            // the code's own 400s for the top screen (config/tunables.txt)
            const u32 set = SetTunables(info, "top_rows", WideRows());
            log.push_back(fmt::format("widescreen: {} of the code's top-screen sizes set to {}", set,
                                      WideRows()));
            if (options.hud_edges) {
                log.push_back(fmt::format("widescreen: the hunting HUD's sides moved {} pixels out to the edges",
                                          (WideRows() - TOP_ROWS) / 2));
            }
        }
    }
    if (options.trace_every) {
        log.push_back(fmt::format("tracing frame timing every {} frames", options.trace_every));
    }
    if (options.trace_panels) {
        log.push_back("tracing touch panels");
    }
    if (options.kick_button) {
        log.push_back(fmt::format("kick on pad button {:04X}", options.kick_button));
    }
    if (options.target_button) {
        log.push_back(fmt::format("target camera on pad button {:04X}", options.target_button));
    }
    if (options.skip_button) {
        log.push_back(fmt::format("skip after a quest on {} (a tap on the touch screen's button {})",
                                  PadName(options.skip_button), options.skip_panel));
    }
    if (options.skip_end_buttons) {
        log.push_back(fmt::format("the end of the wait after a quest on {} held {:.1f} s, with every port "
                                  "player's say-so",
                                  PadNames(options.skip_end_buttons), options.skip_end_hold));
    }
    P().SetScreenOverlay(options.touch_overlay);
    if (options.touch_overlay.height > 0 || options.widescreen > 0) {
        // Frame: the layout this boot computed before these options were read (Android works
        // it out as the surface appears, before the game starts) has to be worked out again
        // on the first frame. The portrait flag is read here because Install runs on the Java
        // thread that loads the code library, while Frame runs on the guest fiber.
        relayout_for_overlay = true;
        relayout_portrait = P().IsPortrait();
    }
    applied_map_slot = applied_target_slot = -1;
    if (const auto& overlay = options.touch_overlay; overlay.height > 0) {
        constexpr const char* corners[] = {"top left", "top right", "bottom left", "bottom right"};
        log.push_back(fmt::format("custom screen layout: the touch screen over the top screen, {}, "
                                  "{:.0f}% of the window's height, {:.0f}% opaque",
                                  corners[static_cast<int>(overlay.corner)], overlay.height * 100,
                                  overlay.opacity * 100));
        if (options.quest_overlay.on) {
            const Placement map = MapPlacement(overlay, options.quest_overlay);
            log.push_back(fmt::format("in quests the touch overlay shows the map alone, {:.1f}% of the "
                                      "window's height at {:.1f}% {:.1f}%",
                                      map.height * 100, map.x * 100, map.y * 100));
            if (options.target_overlay.on) {
                const Placement target = TargetPlacement(overlay, options.quest_overlay, options.target_overlay);
                log.push_back(fmt::format("and the target camera panel, {:.1f}% of the window's height at "
                                          "{:.1f}% {:.1f}%",
                                          target.height * 100, target.x * 100, target.y * 100));
            }
        }
    }
    if (options.trace_layout) {
        log.push_back(fmt::format("tracing HUD layout objects every {} frames", options.trace_layout));
    }
    if (!options.dither) {
        log.push_back("dithering off");
    }
    if (!options.stereo_3d) {
        log.push_back("stereoscopic 3D off: the top screen drawn once");
    }
    if (!options.antialiasing) {
        log.push_back("the game's anti-aliasing off");
    }
    if (options.fov != 1.0f) {
        log.push_back(fmt::format("field of view x{:.2f}", options.fov));
    }
    if (options.filters_off) {
        std::string off;
        for (const auto& [name, bit] : FILTER_OPTIONS) {
            if (options.filters_off & bit) {
                off += (off.empty() ? "" : ", ") + std::string(name);
            }
        }
        log.push_back("screen filters off: " + off);
    }
    if (options.motion_blur_strength != 50) {
        log.push_back(fmt::format("motion blur: its bar at {} (50 is the game's own length)", options.motion_blur_strength));
    }
    if (options.trace_filters) {
        log.push_back("tracing screen filters");
    }
    if (!options.effects) {
        log.push_back("the game's particle effects off");
    }
    if (options.trace_state) {
        log.push_back("tracing the game's state (menus, the weapon, the item bar)");
    }
    if (options.render_set || options.render_clear) {
        log.push_back(fmt::format("render flags: set {:08X}, clear {:08X} (experimental)",
                                  options.render_set, options.render_clear));
    }
    missing_hook_points = 0;
    panel_touch_allowed_return = PANEL_TOUCH_ALLOWED_RETURN;
    for (const Hook& hook : HOOKS) {
        const u32 addr = HookAddress(info, hook);
        if (!info.set_hook(addr, hook.fn)) {
            log.push_back(fmt::format("no hook point for {} at {:08X} (rebuild the code library)",
                                      hook.name, addr));
            ++missing_hook_points;
        } else if (hook.addr == PANEL_PROCESS_TOUCH.Usa()) {
            panel_touch_allowed_return = addr + (PANEL_TOUCH_ALLOWED_RETURN - PANEL_PROCESS_TOUCH);
        }
    }
    if (info.title_id != 0 && info.hook_names && info.hook_count > 0 &&
        HookAddress(info, HOOKS[0]) != HOOKS[0].addr) {
        log.push_back(fmt::format("hook points found by name: game {:016X}", info.title_id));
    }
    return log;
}

void FaceHunterCamera(bool front) { face_ask.store(front ? 1 : 2, std::memory_order_relaxed); }

void AddCameraTurn(float yaw_degrees, float pitch_degrees) {
    const auto add = [](std::atomic<double>& total, double v) {
        double now = total.load(std::memory_order_relaxed);
        while (!total.compare_exchange_weak(now, now + v, std::memory_order_relaxed)) {
        }
    };
    add(camera_turn_yaw, yaw_degrees);
    add(camera_turn_pitch, pitch_degrees);
}

bool CameraTurnActive() {
    const s64 at = camera_hook_ran_at.load(std::memory_order_relaxed);
    return at != 0 && SteadyNs() - at < 300'000'000;  // within 0.3 s
}

bool TownCameraActive() {
    const s64 at = town_camera_at.load(std::memory_order_relaxed);
    return options.town_camera && at != 0 && SteadyNs() - at < 300'000'000;
}

void ClearCameraTurn() {
    camera_turn_yaw = camera_turn_pitch = 0.0;
}

void SetHostTriggers(bool zl, bool zr) {
    host_triggers.store((zl ? PadBit("ZL") : 0u) | (zr ? PadBit("ZR") : 0u), std::memory_order_relaxed);
}

int BeginBackstep() {
    const int dir = backstep_dir.load(std::memory_order_relaxed);
    if (dir >= 0) backstep_asked.store(true, std::memory_order_relaxed);
    return dir;
}

int SetFreeAim(int way, int up) {
    free_aim_way.store(std::clamp(way, -1000, 1000), std::memory_order_relaxed);
    free_aim_up.store(std::clamp(up, -1000, 1000), std::memory_order_relaxed);
    free_aim_asked_at.store(SteadyNs(), std::memory_order_relaxed);
    return free_aim_state.load(std::memory_order_relaxed);
}

int FreeAimState() {
    return free_aim_state.load(std::memory_order_relaxed);
}

void SetKickHeld(bool held) {
    kick_held.store(held, std::memory_order_relaxed);
}

void SetFastTalkHeld(bool held) {
    fast_talk_held.store(held, std::memory_order_relaxed);
}

void AskPouch() {
    pouch_asked.store(true, std::memory_order_relaxed);
}

bool ItemLook(int item, int* cell, std::uint32_t* argb) {
    std::lock_guard lock(item_look_lock);
    if (item <= 0 || item >= static_cast<int>(item_looks.size())) return false;
    *cell = item_looks[item].cell, *argb = item_looks[item].argb;
    return true;
}
int ItemLanguage() { return item_language.load(std::memory_order_relaxed); }
bool GearLook(int type, int rarity, int* cell, std::uint32_t* argb) {
    std::lock_guard lock(item_look_lock);
    if (item_looks.empty() || type < 0 || type >= static_cast<int>(GEAR_TYPES)) return false;
    *cell = gear_cells[type];
    *argb = rarity_argb[std::clamp(rarity, 0, static_cast<int>(RARITIES) - 1)];
    return true;
}

void AskBox() {
    box_asked.store(true, std::memory_order_relaxed);
}
std::vector<PouchItem> Box(bool* known) {
    std::lock_guard lock(pouch_lock);
    if (known) *known = box_known;
    std::vector<PouchItem> out;
    for (const PouchSlot& s : box_read) out.push_back({s.slot, s.item, s.count, s.name});
    return out;
}

std::vector<PouchItem> Pouch(bool* known) {
    std::lock_guard lock(pouch_lock);
    if (known) *known = pouch_known;
    std::vector<PouchItem> out;
    for (const PouchSlot& s : pouch_read) out.push_back({s.slot, s.item, s.count, s.name});
    return out;
}

void WheelSelect(int item) {
    // (171) 0x10000 with it: an item not carried may come out of the item box (WheelStep)
    wheel_from_box.store(item >= 0 && (item & 0x10000) != 0, std::memory_order_relaxed);
    if (item >= 0) item &= 0xffff;
    wheel_result.store(0, std::memory_order_relaxed);
    wheel_asked_at.store(SteadyNs(), std::memory_order_relaxed);
    wheel_item.store(item, std::memory_order_relaxed);
}

int WheelResult() {
    return wheel_result.load(std::memory_order_relaxed);
}

std::vector<HornRow> HornSongs() {
    std::lock_guard lock(horn_lock);
    return horn_rows;
}

void ExchangeAsk(const std::vector<int>& items) {
    std::lock_guard lock(exchange_lock);
    exchange_asked = items;
}

std::vector<ExchangeItem> ExchangeItems(bool* can) {
    std::lock_guard lock(exchange_lock);
    if (can) *can = exchange_can;
    std::vector<ExchangeItem> out;
    for (const ItemReading& r : exchange_read) out.push_back({r.item, r.count, r.room, r.name});
    return out;
}

void ExchangeTrade(int rare, const std::vector<std::pair<int, int>>& pay) {
    exchange_result.store(0, std::memory_order_relaxed);
    std::lock_guard lock(exchange_lock);
    exchange_orders.push_back({rare, pay});
}

int ExchangeResult() {
    return exchange_result.load(std::memory_order_relaxed);
}

int SmithyTreeState(bool wanted) {
    std::lock_guard guard(SmithyTree::lock);
    SmithyTree::wanted = wanted;
    SmithyTree::app_asked = true;
    return SmithyTree::shared_open | (SmithyTree::seen.load(std::memory_order_relaxed) > 0 ? 4 : 0) |
           SmithyTree::shared_type << 8 | (SmithyTree::shared_serial & 0x7fff) << 16;
}

std::string SmithyTreeKeys() {
    std::string keys;
    std::lock_guard guard(SmithyTree::lock);
    SmithyTree::app_asked = true;
    keys.swap(SmithyTree::keys);
    return keys;
}

void SmithyTreeOrder(int serial, int kind, int id, int way, int sound) {
    std::lock_guard guard(SmithyTree::lock);
    if (SmithyTree::orders.size() < 64) SmithyTree::orders.push_back({serial, kind, id, way, sound});
}

void SmithyTreeModal(bool on) {
    std::lock_guard guard(SmithyTree::lock);
    SmithyTree::modal = on;
}

int SmithyLooksState() {
    std::lock_guard guard(SmithyTree::lock);
    SmithyTree::sel_app = true;
    return SmithyTree::sel_shared | SmithyTree::sel_who_shared << 4 | (SmithyTree::sel_serial & 0x7fff) << 16;
}

std::string SmithyLooksText() {
    std::lock_guard guard(SmithyTree::lock);
    return SmithyTree::sel_text;
}

int SmithyLineState(bool wanted, bool closed) {
    std::lock_guard guard(SmithyTree::lock);
    SmithyTree::line_wanted = wanted;
    SmithyTree::line_app = true;
    if (closed) SmithyTree::line_closed = true;
    return (SmithyTree::line_asked ? 1 : 0) | (SmithyTree::line_shown ? 2 : 0);
}

void LayeredSet(const std::vector<std::array<int, 3>>& looks) {
    std::lock_guard lock(layered_lock);
    layered_wanted.clear();
    for (const auto& l : looks) layered_wanted.push_back({l[0], l[1], l[2]});
    layered_dirty = true;
}

void LayeredAsk() {
    std::lock_guard lock(layered_lock);
    layered_asked = true;
}

std::string LayeredText() {
    std::lock_guard lock(layered_lock);
    return layered_text;
}

ZaxModState ZaxModNow() {
    std::lock_guard lock(mod_lock);
    return mod_state;
}

bool ZaxModChoose(int id, int place) {
    std::lock_guard lock(mod_lock);
    if (!mod_state.found || !mod_state.saved || id < 0 || id >= ZaxModState::kOptions || place < 0 ||
        place >= mod_state.count[id] || mod_requests.size() >= 64)
        return false;
    mod_requests.push_back({id, place});
    mod_state.value[id] = static_cast<std::uint8_t>(place);  // (as the next reading will say)
    mod_state.chosen[id] = true;
    return true;
}

bool ZaxModWheel(bool on) {
    std::lock_guard lock(mod_lock);
    if (!mod_state.found || !mod_state.saved || mod_requests.size() >= 64) return false;
    mod_requests.push_back({-1, on ? 1 : 2});
    mod_state.wheel = on ? 1 : 2;
    return true;
}

void SetLockOn(bool on) {
    if (lock_on.exchange(on) != on) {
        LogInfo("lock-on {}", on ? "on" : "off");
    }
}

bool LockOn() {
    return lock_on.load(std::memory_order_relaxed);
}

int LockTargetAvailable() {
    const s64 at = gs_sampled_at.load(std::memory_order_acquire);
    return at && SteadyNs()-at < 400'000'000 ? gs_candidate.load(std::memory_order_relaxed) : -1;
}

int TargetCamMonster() {
    return target_cam_now.load(std::memory_order_relaxed);
}

std::uint32_t LockedMonster() {
    return lock_on.load(std::memory_order_relaxed) ? lock_monster : 0;
}

void SetLockPart(int part) {
    part = std::clamp(part, static_cast<int>(LOCK_PART_BODY), static_cast<int>(LOCK_PART_LEGS));
    if (lock_part.exchange(part, std::memory_order_relaxed) != part) {
        LogInfo("lock-on: the part {}", part == LOCK_PART_HEAD ? "head" : part == LOCK_PART_TAIL ? "tail"
                                        : part == LOCK_PART_LIMB ? "forelimb" : part == LOCK_PART_LEGS ? "leg" : "body");
    }
    lock_part_side = -1;  // (the nearer side, at the camera's next step)
}

int LockPartsInfo() {
    return lock_parts_info.load(std::memory_order_relaxed);
}

bool LockPartPoint(RCtx* ctx, std::uint32_t monster, float* point) {
    const int part = lock_part.load(std::memory_order_relaxed);
    if (part == LOCK_PART_BODY || !HeapPointer(monster)) {
        return false;
    }
    const MonsterParts& m = FindParts(ctx, monster);
    const int joint = PartJoint(m, part, std::max(lock_part_side, 0));
    float p[3];
    if (joint < 0 || !JointPoint(ctx, m.list, joint, p)) {
        return false;  // (`point` as it was)
    }
    std::copy(p, p + 3, point);
    return true;
}

bool LockOnFollowing() {
    const s64 at = lock_followed_at.load(std::memory_order_relaxed);
    return lock_on.load(std::memory_order_relaxed) && at != 0 && SteadyNs() - at < 300'000'000;
}

#ifndef __ANDROID__
int MapLayoutSeen() {
    return zax_map_seen.load(std::memory_order_relaxed);
}
void ClearMapLayout() {
    zax_map_seen.store(-1, std::memory_order_relaxed);
}
#endif

int MissingHookPoints() {
    return missing_hook_points;
}

int ContextActions() { return context_actions.load(std::memory_order_relaxed); }

int ReadDirectMenu(int* out) { return MenuCursorSnapshot(out); }
bool QueueDirectMenu(int serial,int index) { return MenuCursorRequest(serial,index); }
void ObserveBoard(int col,int row) { BoardObserved(col,row); }
void RefuseBoard() { BoardRefused(); }

void SetMapVisibleViewport(float l,float t,float r,float b) {
    if (!(l>=0 && t>=0 && r<=1 && b<=1 && r>l+.05f && b>t+.05f)) return;
    std::lock_guard lock(map_view_mutex);map_visible_fraction={l,t,r,b};
}
GameState CurrentGameState() {
    std::lock_guard lock(game_state_mutex);
    return game_state;
}

bool QuickItemsOn() {
    return options.quick_items;
}

void ToggleQuestMap() {
    const bool off = !quest_map_off.load();
    quest_map_off = off;
    LogInfo("touch overlay: {} in quests", off ? "the whole touch screen" : "the map");
}

bool CinematicSkipOffered() { return cinematic_skip.visible(SteadyNs()); }
// (0.2.0-beta 171, Zax's capture of the story's film on the way to Val Habar: every button on it and no «Saltar») one of
// the game's films is playing: it converted a frame of it (y2r:u) a moment ago
bool MoviePlaying() {
    const s64 last = mh4n::y2r::LastConversionNs();
    return last != 0 && SteadyNs() - last < 500'000'000;
}
void TapCinematicSkip() { cinematic_skip.tap(SteadyNs()); }

bool SkipOffered() {
    return skip_offered.load(std::memory_order_relaxed);
}

std::string SkipEndButtons() {
    return PadNames(options.skip_end_buttons);
}

float EndSkipHold() {
    return end_hold_fraction.load(std::memory_order_relaxed);
}

bool EndSkipRequested() {
    return end_requested.load(std::memory_order_relaxed);
}

std::string SkipButton() {
    return PadName(options.skip_button);
}

int SkipHint() {
    return options.skip_hint;
}

const char* HudPartKey(int part) {
    return part >= 0 && part < HUD_PART_COUNT ? HUD_KEYS[part] : "";
}

HunterVitals Vitals() {
    std::lock_guard lock(ZaxVitals::vitals_mutex);
    return ZaxVitals::vitals_shared;
}

WeaponLive Weapon() {
    std::lock_guard lock(ZaxVivos::weapon_mutex);
    return ZaxVivos::weapon_shared;
}

// (0.2.0-beta 122) the great sword's new chain: zax_cadena.h
void GsChainState(bool chain_on, int finger_held) {
    if (!chain_on) {  // (off: nothing of the chain is left pending, the game is the game's)
        ZaxCadena::held.store(0, std::memory_order_relaxed);
        ZaxCadena::struck.store(0, std::memory_order_relaxed);
        ZaxCadena::want.store(0, std::memory_order_relaxed);
        ZaxCadena::pause_now.store(false, std::memory_order_relaxed);
    } else {
        ZaxCadena::held.store(std::clamp(finger_held, 0, 3), std::memory_order_relaxed);
    }
    ZaxCadena::on.store(chain_on, std::memory_order_relaxed);
}

void GsChainStruck(int step) {  // (the app's word only: which slash the game does is read from its own action)
    if (!ZaxCadena::on.load(std::memory_order_relaxed) || step < 1 || step > 3) return;
    LogInfo("cadena: the app let go of the {} slash", step == 3 ? "absolute" : step == 2 ? "strong" : "charged");
}

void GsChainWant(int step) {
    if (step < 2 || step > 3 || !ZaxCadena::on.load(std::memory_order_relaxed)) {
        ZaxCadena::want.store(0, std::memory_order_relaxed);
        return;
    }
    ZaxCadena::want_ns.store(ZaxCadena::Now(), std::memory_order_relaxed);
    ZaxCadena::want.store(step, std::memory_order_relaxed);
}

int GsChainBonus(int* second_blow) {
    *second_blow = 0;
    if (!ZaxCadena::on.load(std::memory_order_relaxed)) return 0;
    const int step = ZaxCadena::struck.load(std::memory_order_relaxed);
    if (step < 2 || ZaxCadena::Now() - ZaxCadena::struck_ns.load(std::memory_order_relaxed) > ZaxCadena::kWindowNs) {
        return 0;
    }
    if (step == 3) {  // the absolute: its first hit is the game's; the second blow follows (once)
        if (!ZaxCadena::impact_used.exchange(true, std::memory_order_relaxed)) *second_blow = ZaxCadena::kSecondBlow;
        return 0;
    }
    return ZaxCadena::kBonusStrong;
}

void GsChainImpact() {
    if (!ZaxCadena::on.load(std::memory_order_relaxed)) return;
    ZaxCadena::pause_now.store(true, std::memory_order_relaxed);
    ZaxCadena::flash_ns.store(ZaxCadena::Now(), std::memory_order_relaxed);
}

bool GsChainWanted() {
    return ZaxCadena::on.load(std::memory_order_relaxed);
}

int GsChainFlashMs() {
    const std::int64_t at = ZaxCadena::flash_ns.load(std::memory_order_relaxed);
    if (at == 0) return -1;
    const std::int64_t since = ZaxCadena::Now() - at;
    return since >= 0 && since < ZaxCadena::kFlashNs ? static_cast<int>(since / 1'000'000) : -1;
}

int GsChainGlow() {
    return ZaxCadena::glow.load(std::memory_order_relaxed);
}

bool GsChainHunter(float* point) {
    std::lock_guard lock(ZaxCadena::center_mutex);
    if (!ZaxCadena::center_known) return false;
    std::memcpy(point, ZaxCadena::center, sizeof ZaxCadena::center);
    return true;
}

bool VitalsBarsOn() {
    return ZaxVitals::vitals_on.load(std::memory_order_relaxed);
}

int VitalsStyle() {
    return ZaxVitals::vitals_style.load(std::memory_order_relaxed);
}

void TapTargetCamera() {
    target_tap_asked = true;
}

void HoldItemBarOpen(bool open) {
    item_open_asked = open;
}

void ScrollItemBar(int steps) {
    if (steps == 0) {
        return;
    }
    item_steps_at = SteadyNs();
    // (a few waiting at most: a long swipe while the hunter can't pick an item doesn't run on afterwards)
    const int now = item_steps_asked.load(std::memory_order_relaxed);
    item_steps_asked = std::clamp(now + steps, -4, 4);
}

bool SetOption(const std::string& key, const std::string& value) {
    if (HuntAids::SetOption(key, value)) {  // monsters_on_map, damage_numbers: taken at the next frame
        return true;
    }
    if (WeaponTree::SetOption(key, value)) {  // weapon_tree, weapon_tree_trace
        return true;
    }
    if (key == "lock_on") {  // (the runner's --set, for tests: the app calls SetLockOn)
        SetLockOn(IsOn(value));
        return true;
    }
    if (key == "camera_turn") {  // (tests: "yaw,pitch" in degrees, as the app's drag calls AddCameraTurn)
        char* rest = nullptr;
        const float yaw = std::strtof(value.c_str(), &rest);
        AddCameraTurn(yaw, rest && *rest == ',' ? std::strtof(rest + 1, nullptr) : 0.0f);
        return true;
    }
    if (key == "target_tap") {  // (tests: the app calls TapTargetCamera)
        TapTargetCamera();
        return true;
    }
    if (key == "item_open") {  // (tests: the app calls HoldItemBarOpen)
        HoldItemBarOpen(IsOn(value));
        return true;
    }
    if (key == "item_step") {  // (the runner's --set, for tests: the app calls ScrollItemBar)
        item_test_steps += static_cast<int>(std::strtol(value.c_str(), nullptr, 10));
        return true;
    }
    if (key == "net_sync" || key == "net_sync_slack") {  // (the app's switch, at once)
        Set(options, key, value);
        std::vector<std::string> lines;
        P().InstallNetSync(options.net_sync, options.net_sync_slack, lines);
        for (const std::string& line : lines) LogInfo("{}", line);
        return true;
    }
    if (key == "test_stall") {  // (the runner's --set, for tests: the next frame stalls that many ms)
        test_stall_ms = std::clamp(static_cast<int>(std::strtol(value.c_str(), nullptr, 10)), 0, 60000);
        return true;
    }
    if (Gather::SetOption(key, value)) {  // gather_all, gather_trace (and the tests' gather_test): at the next frame
        return true;
    }
    // the options the hooks read each time they run; the others are applied once at start-up
    static constexpr std::string_view live[] = {
        "fps", "refresh_rate", "even_pace", "fps_free", "dither", "stereo_3d", "antialiasing", "fov", "render_flags_set", "render_flags_clear",
        "kick",
        "target", "skip", "skip_panel", "skip_hint", "skip_end", "skip_end_hold", "touch_overlay",
        "quest_overlay", "target_overlay",
        "hud_edges", "trace_frames", "trace_layout", "trace_panels", "bloom", "motion_blur",
        "depth_of_field", "radial_blur", "haze", "trace_filters", "trace_state", "item_bar", "hud_probe",
        "supply_box_wait",
        "qol_hold_gather", "qol_flex_cancel", "qol_sharpen_cancel", "qol_rewards_no_limit", "rewards_send_all",
        "horn_songs", "first_person", "fp_fov", "fp_shake", "fp_free", "fp_return", "fp_eye", "fp_lock_third", "town_camera",
        "qol_drink_walk", "qol_drink_legs", "single_screen", "effects", "quick_items", "bow_aim",
        "motion_blur_strength", "monster_focus", "hud_hidden", "zax_vitals_bars", "zax_vitals_style",
        "zax_sharp_style", "zax_vitals_fx", "zax_bar_type"};
    if (std::find(std::begin(live), std::end(live), key) == std::end(live) && HudPartIndex(key) < 0) {
        return false;
    }
    Set(options, key, value);
    PublishSceneSwitches(options);
    if ((key == "refresh_rate" || key == "fps" || key == "even_pace" || key == "fps_free") && frames > 0) {
        ApplyRefreshRate(true); // 0: the 3DS's (0.0.4: a limit past the screen's rate is the screen's, as in the 142)
    }
    if (key == "touch_overlay" || key == "quest_overlay" || key == "target_overlay") {
        // the corner as the options now say, with the quest's map in it if it shows the map
        ApplyQuestOverlay(true);
    }
    return true;
}

void SetLayoutEditing(bool on) {
    if (on != layout_editing) {
        layout_editing = on;
        LogInfo("touch overlay: {}", on ? "the layout editor is up" : "the layout editor is done");
    }
    ApplyQuestOverlay(true);
}

ScreenOverlay ParseOverlay(std::string v) {
    std::transform(v.begin(), v.end(), v.begin(), [](unsigned char c) { return std::tolower(c); });
    using Corner = ScreenOverlay::Corner;
    ScreenOverlay overlay{0.30f, 0.85f, Corner::TopRight};
    std::istringstream words(v);
    std::string corner;
    words >> corner;
    std::replace(corner.begin(), corner.end(), '_', '-');
    const std::pair<const char*, Corner> corners[] = {{"top-left", Corner::TopLeft},
                                                      {"top-right", Corner::TopRight},
                                                      {"bottom-left", Corner::BottomLeft},
                                                      {"bottom-right", Corner::BottomRight}};
    const auto it = std::find_if(std::begin(corners), std::end(corners),
                                 [&](const auto& c) { return corner == c.first; });
    if (it == std::end(corners)) {
        return IsOn(corner) ? overlay : ScreenOverlay{};
    }
    overlay.corner = it->second;
    std::string height, opacity;
    if (words >> height) {
        overlay.height = std::clamp(std::strtof(height.c_str(), nullptr) / 100.0f, 0.05f, 1.0f);
    }
    if (words >> opacity) {
        overlay.opacity = std::clamp(std::strtof(opacity.c_str(), nullptr) / 100.0f, 0.1f, 1.0f);
    }
    return overlay;
}

namespace {

/// The rest of a panel view's option after its first word: "[SIZE] [at X Y]", in %.
PanelView ParsePanelView(std::istringstream& words) {
    PanelView view{true};
    std::string word;
    while (words >> word) {
        if (word == "at") {
            std::string x, y;
            if (words >> x >> y) {
                view.placed = true;
                view.x = std::clamp(std::strtof(x.c_str(), nullptr) / 100.0f, 0.0f, 1.0f);
                view.y = std::clamp(std::strtof(y.c_str(), nullptr) / 100.0f, 0.0f, 1.0f);
            }
            break;
        }
        view.height = std::clamp(std::strtof(word.c_str(), nullptr) / 100.0f, 0.03f, 1.0f);
    }
    return view;
}

/// A fraction as a percentage to 0.1, without a needless ".0".
std::string Percent(float fraction) {
    return fmt::format("{:g}", std::round(fraction * 1000.0f) / 10.0f);
}

std::string FormatPanelView(const char* on, const PanelView& view) {
    if (!view.on) {
        return "off";
    }
    std::string text = on;
    if (view.height > 0) {
        text += " " + Percent(view.height);
    }
    if (view.placed) {
        text += " at " + Percent(view.x) + " " + Percent(view.y);
    }
    return text;
}

std::string LowerCase(std::string v) {
    std::transform(v.begin(), v.end(), v.begin(), [](unsigned char c) { return std::tolower(c); });
    return v;
}

/// The part of the touch screen in `slot` that is `rows` slots tall, in fractions.
void CropToSlots(float& left, float& top, float& right, float& bottom, int slot, int rows) {
    // 0-2 are the left column from the top, 3-5 the right one
    const int column = slot / 3, row = slot % 3;
    const float x0 = static_cast<float>(column * SLOT_WIDTH);
    const float y0 = static_cast<float>(SLOTS_TOP + row * SLOT_HEIGHT);
    left = x0 / kBottomScreenWidth;
    right = (x0 + SLOT_WIDTH) / kBottomScreenWidth;
    top = y0 / kBottomScreenHeight;
    bottom = (y0 + static_cast<float>(rows * SLOT_HEIGHT)) / kBottomScreenHeight;
}

} // namespace

PanelView ParseQuestOverlay(std::string v) {
    std::istringstream words(LowerCase(v));
    std::string what;
    words >> what;
    if (what != "map" && !IsOn(what)) {
        return {};
    }
    return ParsePanelView(words);
}

PanelView ParseTargetOverlay(std::string v) {
    std::istringstream words(LowerCase(v));
    std::string what;
    words >> what;
    if (what != "target" && !IsOn(what)) {
        return {};
    }
    return ParsePanelView(words);
}

std::string FormatQuestOverlay(const PanelView& map) {
    return FormatPanelView("map", map);
}

std::string FormatTargetOverlay(const PanelView& target) {
    return FormatPanelView("on", target);
}

Placement MapPlacement(const ScreenOverlay& touch, const PanelView& map) {
    using Corner = ScreenOverlay::Corner;
    Placement p;
    // at the touch overlay's own scale unless a height is given
    p.height = map.height > 0 ? map.height
                              : touch.height * static_cast<float>(2 * SLOT_HEIGHT) / kBottomScreenHeight;
    if (map.placed) {
        p.x = map.x;
        p.y = map.y;
    } else {
        p.x = touch.corner == Corner::TopLeft || touch.corner == Corner::BottomLeft ? 0.0f : 1.0f;
        p.y = touch.corner == Corner::TopLeft || touch.corner == Corner::TopRight ? 0.0f : 1.0f;
    }
    return p;
}

Placement TargetPlacement(const ScreenOverlay& touch, const PanelView& map, const PanelView& target) {
    Placement p;
    p.height = target.height > 0 ? target.height
                                 : touch.height * static_cast<float>(SLOT_HEIGHT) / kBottomScreenHeight;
    p.height = std::min(p.height, 1.0f);
    if (target.placed) {
        p.x = target.x;
        p.y = target.y;
        return p;
    }
    // right under the map (over it if there is no room), on the same side: positions are in
    // fractions of the window's height, so this holds at any window size
    const Placement m = MapPlacement(touch, map);
    const float map_top = m.y * (1.0f - std::min(m.height, 1.0f));
    const float under = map_top + m.height;
    const float top = under + p.height <= 1.0f ? under : std::max(0.0f, map_top - p.height);
    p.x = m.x;
    p.y = p.height < 1.0f ? std::clamp(top / (1.0f - p.height), 0.0f, 1.0f) : 0.0f;
    return p;
}

ScreenOverlay QuestOverlay(const ScreenOverlay& touch, int map_slot, const PanelView& map,
                                   int target_slot, const PanelView& target) {
    ScreenOverlay overlay = touch;
    // the map takes two slots, one above the other
    CropToSlots(overlay.crop_left, overlay.crop_top, overlay.crop_right, overlay.crop_bottom, map_slot, 2);
    const Placement m = MapPlacement(touch, map);
    overlay.height = m.height;
    overlay.x = m.x;
    overlay.y = m.y;
    overlay.views = {};
    if (target_slot >= 0 && target_slot < static_cast<int>(PANEL_SLOTS) && target.on) {
        auto& view = overlay.views[0];
        CropToSlots(view.crop_left, view.crop_top, view.crop_right, view.crop_bottom, target_slot, 1);
        const Placement t = TargetPlacement(touch, map, target);
        view.height = t.height;
        view.x = t.x;
        view.y = t.y;
    }
    return overlay;
}

bool QuestOverlayChoice::Update(double time, bool panels, int map_slot, bool map_drawn, bool touch_ui,
                                int forced) {
    if (panels || map_drawn) {
        panels_seen = true;
        panels_last = time;
    }
    const bool gone = !panels_seen || time - panels_last >= HOLD;
    const int want = forced != FREE     ? forced
                     : panels           ? map_slot
                     : touch_ui || gone ? -1
                                        : shown; // a short break: keep what is shown
    if (want != next) {
        next = want;
        next_since = time;
    }
    if (want == shown || time - next_since < SETTLE) {
        return false;
    }
    shown = want;
    return true;
}

} // namespace Port::Hooks
