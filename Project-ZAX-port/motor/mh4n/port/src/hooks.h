// Native code around game functions: the port's hooks on the hook points that the code
// library was recompiled with (config/hooks.txt).
#pragma once

#include <cstdint>
#include <array>
#include <string>
#include <vector>

#include "platform.h"

struct RCodeInfo;
struct RCtx;

namespace Port::Hooks {

/// Gives the hooks the platform they run on (see platform.h). Call it once, before Install, and
/// keep the platform alive for as long as the hooks can run. Hooks installed without one log
/// nowhere and change nothing outside the guest.
void SetPlatform(Platform* platform);

/// Installs the port's hooks on a freshly loaded code library. Options come from
/// "mh4u.ini" in the platform's user directory (`key = value` lines: fps, widescreen,
/// trace_frames), and environment variables override them (MH4U_FPS, MH4U_WIDESCREEN,
/// MH4U_TRACE_FRAMES). Returns lines for the log: options in effect and hooks the library
/// has no hook point for (it was built with an older hooks.txt).
std::vector<std::string> Install(const RCodeInfo& info);

/// The frontend's surface shape, called before Install: the `widescreen = match` option
/// takes it (the Android app passes its whole screen; the desktop app passes its window).
/// Without it, match resolves to off and the log says so.
void SetWindowSize(std::uint32_t width, std::uint32_t height);

/// The part of the top screen's picture the frontend shows now, a fraction of its width centred (1 or 0: all of it):
/// the PC app's window made narrower than the shape the game started with shows the middle of the wide picture, and the
/// hunting HUD's sides (hud_edges) go to the edges of that part from the next frame on. Any thread.
void SetShownWidth(float fraction);

/// Changes one of the options above while the game runs (the runner's --set, for tests: one
/// player of a session at another frame rate once everyone is in, say; the app's in-game
/// menu). Only options that the hooks read as the game runs can change: fps, refresh_rate,
/// dither, render_flags_set, render_flags_clear, kick, target, skip, skip_panel, skip_hint,
/// touch_overlay, quest_overlay, target_overlay (these redo the screen layout at once),
/// hud_edges, single_screen, the screen filters (bloom, motion_blur, depth_of_field, radial_blur, haze) and
/// the trace_* options. Call it on the emulation thread. Returns false for any other key.
bool SetOption(const std::string& key, const std::string& value);

/// Whether the game offers to skip the wait after a quest is complete (the 20 seconds before
/// the return, while the touch screen's kick button reads "Skip"): worked out once a frame on
/// the emulation thread, safe to read from any thread.
bool SkipOffered();

/// A cinematic currently offers the native fixed Skip touch button on the lower LCD.
bool CinematicSkipOffered();
/// One of the game's films (the story's videos) is playing: «Saltar» is offered, and presses START.
bool MoviePlaying();
void TapCinematicSkip();

/// The 3DS button that skips (mh4u.ini's skip: "ZR", ...), or "" when none.
std::string SkipButton();

/// The 3DS buttons held together to end the wait after a quest (mh4u.ini's skip_end:
/// "ZL+ZR", ...), or "" when none.
std::string SkipEndButtons();

/// How much of the hold of those buttons is done, 0..1 (1 once the player has asked).
float EndSkipHold();

/// Whether this player has asked to end the wait (the hold done); the wait ends once every
/// port console in the session has (NetSync::EndSkipPending names those that haven't).
bool EndSkipRequested();

/// mh4u.ini's skip_hint: 0 no hint on the screen while the skip is offered, 1 a hint, 2 a
/// flashing one.
int SkipHint();

/// In quests, switches the touch overlay between the map alone (quest_overlay) and the whole
/// touch screen (for the chat or the item shortcuts), until switched back. Safe to call from
/// any thread; it takes effect a moment later.
void ToggleQuestMap();

/// quick_items (1.0.1.1): whether the app shows the quest's item shortcuts panel on the main screen (GameState's
/// items_slot says where it is while it shows). Any thread.
bool QuickItemsOn();

/// The app's mouse camera: a turn to add, in degrees (to the right, up), taken by the camera's
/// input hook the next time the game turns the camera by its buttons. Safe from any thread.
void AddCameraTurn(float yaw_degrees, float pitch_degrees);
/// (0.4.59) The camera round to the hunter's front (true: the layered gear's panel open in the town) or back to where
/// it was (false). Any thread.
void FaceHunterCamera(bool front);
/// Whether that hook ran in the last moment (the game is in a camera the mouse can turn): the
/// app uses the C-stick's way otherwise.
bool CameraTurnActive();
/// A turn not taken yet is dropped (the mouse stopped being the camera).
void ClearCameraTurn();

/// The app's ZL and ZR held (a controller's triggers, the touch controls' kick and target buttons), for the port's
/// own buttons (kick, target, skip, skip_end): the game reads ZL and ZR only from the Circle Pad Pro, with its option
/// on, and without it these are how the port's buttons see them. The game's own use of them is unchanged. Any thread.
void SetHostTriggers(bool zl, bool zr);

/// (0.4.40, Project Zax) The touch controls' Kick button held: the kick the touch panel's button gives (the action
/// injected into the pad's update, as the `kick` option's button does), each update while it is held. The game itself
/// refuses it where the panel's would be (the weapon out, no quest). Any thread.
void SetKickHeld(bool held);

/// (0.2.0-beta 148, Project Zax: «Apuntado libre») The touch controls' shot button dragged as a stick, its left and right
/// (-1000 to 1000; 0 let go): with the bow or a bowgun out and the sight down, the hunter turns by it and the camera stays
/// still. Answers what the last update of the game's pad found: 0 no bow or bowgun out, 1 out of the sight (the hunter
/// is turned), 2 in the sight (nothing turned: the drag is the sight's, the C-stick). Any thread.
int SetFreeAim(int way, int up = 0);  // (171: up, the drag's up and down, 1000 the finger all the way up)
/// (0.0.5) The free aim's state as the last game frame left it, without asking anything: 0 no bow or bowgun out, 1 out of
/// the sight, 2 in the sight (the controller's right stick goes by it, zax_mandos.h). Safe from any thread.
int FreeAimState();

/// (0.2.0-beta 148, Project Zax: «Paso atrás» del arco) The app's evade key pressed for the bow's step back: answers the
/// stick's angle toward the hunter's back (facing units off the camera's look: 0 up, 0x4000 left, 0x8000 down; -1 no
/// bow out: nothing is done), and turns him back to his facing of now as the game's roll ends. Any thread.
int BeginBackstep();

/// (0.4.44, Project Zax) The app's button «Diálogo rápido» held: in a conversation, the conversation goes on page after
/// page by itself (the mod's fast text, in the port's own code: zax_mod_port.h), and stops at the message's end for
/// the player. Any thread.
void SetFastTalkHeld(bool held);

/// (0.4.44, Project Zax) the mod's item wheel in the port's own code (zax_mod_port.h). The pouch of this console's
/// hunter, read at the next frame after AskPouch: each slot with an item (0-23), its quantity and the game's own name
/// for it. Any thread.
struct PouchItem {
    int slot = 0, item = 0, count = 0;
    std::string name;
};
void AskPouch();
std::vector<PouchItem> Pouch(bool* known = nullptr);
/// (0.2.0-beta 102) The item box, read over the next frames after AskBox (with a save loaded, no menu of the game open):
/// each item with any, its count and its name. Any thread.
void AskBox();
std::vector<PouchItem> Box(bool* known = nullptr);
/// (0.4.55, Motor Zax) An item's picture as the running game has it, known from the first pouch read on: the cell of
/// the icon sheet's item area (0-119: ten a row, 24 pixels each) and the colour the game tints it with (ARGB). False
/// before that, for an id the game has none of, or in a game whose table is not where this one's is. ItemLanguage: the
/// game's language at the last pouch read (-1 none yet), the one the sheet is read in. Any thread.
bool ItemLook(int item, int* cell, std::uint32_t* argb);
int ItemLanguage();
/// The same for a piece of gear: the cell of its equipment type (1-6 body, arms, waist, legs, head and talisman, 7-20
/// the weapons) and its rarity's colour (`rarity` 0 the first), both from the running game's own tables.
bool GearLook(int type, int rarity, int* cell, std::uint32_t* argb);
/// The wheel's pick: `item` put on the item bar at the next frame the hunter can take it (the app then uses it with
/// the button that uses the bar's item). WheelResult: 0 waiting, 1 on the bar, 2 not carried, 3 not now.
void WheelSelect(int item);
int WheelResult();

/// (0.4.44, Project Zax) The Hunting Horn's songs (the mod's, in the port's own code): while this console's hunter
/// holds a horn in a quest and the option horn_songs is on, the songs it can play (at most eight, in the game's
/// order). Each: its notes in the order they are played (1 white, 2 purple, 3 red, 4 blue, 5 green, 6 yellow, 7 aqua,
/// 8 orange), its name, `lit` notes matching the last ones played (`state` 1) or all of them (2), and its effect on the
/// hunter: 1 on, 2 in its encore, with its seconds left. Empty otherwise. Any thread.
struct HornRow {
    int notes[4] = {}, count = 0, lit = 0, state = 0, effect = 0;
    float seconds_left = 0.0f;
    std::string name;
};
std::vector<HornRow> HornSongs();

/// (0.4.44, Project Zax) the mod's rare materials' exchange in the port's own code. ExchangeAsk: read these items at
/// the next frame (what the pouch and the box hold, the room in the box, the game's name); ExchangeItems: that reading,
/// and whether a trade can be made now (a town, no menu of the game open). ExchangeTrade: `pay` (item, how many) taken,
/// the box first, and one `rare` given into the box; ExchangeResult: 0 none yet, 1 done, 2 not enough, 3 no room in the
/// box, 4 not now. Any thread.
struct ExchangeItem {
    int item = 0, count = 0, room = 0;
    std::string name;
};
void ExchangeAsk(const std::vector<int>& items);
std::vector<ExchangeItem> ExchangeItems(bool* can = nullptr);
void ExchangeTrade(int rare, const std::vector<std::pair<int, int>>& pay);
int ExchangeResult();

/// (0.4.44, Project Zax) the mod's weapon tree in the port's own code. TreeAsk: read the class (weapon type 7-20)
/// at the next frame; TreeText: that reading, a line each ("T type melee count money can", then "W id rarity attack
/// affinity element element_value status status_value slots price flags owned upgradable forge_price recipe_state\tname"
/// a weapon, flags 1 worn, 2 had, 4 forged from a recipe; "K id children...", "U id item n..." the upgrade into it,
/// "C id item n..." its recipe, "I item count\tname" the materials). TreeBuy: kind 1 forge, 2 upgrade a copy in the
/// box; TreeResult: 0 none yet, 1 done, 2 materials, 3 box full, 4 not offered or not now, 5 money, 6 no copy to
/// upgrade. Any thread; the purchases only in a town with no menu of the game open.
void TreeAsk(int type);
std::string TreeText();
void TreeBuy(int kind, int type, int id);
int TreeResult();
/// (0.4.57, Project Zax) The weapon tree in the Smithy itself (zax_smithy_tree.h): with it wanted, a weapon class chosen
/// in Forge Weapons opens the app's tree where the game has its list. SmithyTreeState: `wanted` (the app's switch is on
/// and its screen can draw the tree), and what there is: its low two bits 0 nothing, 1 entered, 2 open, and 4 while
/// the Smithy's own update runs; the class in the next byte; from bit 16 a number that changes each time the tree is entered (TreeText is that class's reading by
/// then). SmithyTreeKeys: the keys the Smithy read since the last call, a letter and a digit each (U, D with the rows of
/// the step, L, R, A; B too while the app has a window open, SmithyTreeModal). SmithyTreeOrder, for the tree `serial`:
/// kind 1 the weapon `id` under the cursor, shown as `way` (0 its create recipe, 1 its upgrade) in the game's panels,
/// with the game's sound `sound` (0 none); 2 leave, as B; 3 the weapon's "new" mark seen; 4 the sound alone. Safe from
/// any thread.
int SmithyTreeState(bool wanted);
std::string SmithyTreeKeys();
void SmithyTreeOrder(int serial, int kind, int id, int way, int sound);
void SmithyTreeModal(bool on);
/// (0.4.57d) The Smithy's menu line of layered gear (zax_smithy_tree.h): `wanted`, the app's layered gear is on (the
/// engine adds the line only without the mod in the game, whose own line is there); `closed`, the app's screen the line
/// opened was closed (the Smithy goes back to its menu). Bit 0: the line was chosen and the Smithy waits for the app's
/// layered gear; bit 1: the menus carry the line now. SmithyTreeOrder also takes kind 5 (the palico's piece `id`:
/// made by the game's own list, its own question) and 6 (on from Hone's tree to the game's own choices of honing).
int SmithyLineState(bool wanted, bool closed);
/// (0.4.58) The Smithy's layered gear screen (zax_smithy_looks.h), opened by its line: SmithyLooksState, its level (0
/// none, 1 the entry in the Smithy's own menu, 2 the looks, drawn by the app), the character (bits 4-7: 0 the hunter,
/// 1-2 a cat) and from bit 16 a number that changes each time the looks are shown (SmithyLooksText is theirs by then:
/// "S who parts first\tname", per part "P index type worn chosen none\tname" and its ZaxTreeModel lines). The app's
/// orders (SmithyTreeOrder, with that number): 10 the look under its cursor (`id`: a piece, 0 none, -1 its own) for the
/// part `way`, 11 a look chosen (the app keeps it: ZaxMod.look), 13 back to the entry; the keys as the tree's (B
/// is the engine's).
int SmithyLooksState();
std::string SmithyLooksText();

/// (0.4.44, Project Zax) the mod's layered gear in the port's own code. LayeredSet: the looks, each (type, id,
/// look): the piece `id` of `type` drawn as the piece `look` of the same type (0: no armour, armour only), written
/// in a town with no menu of the game open, the pieces left out given their own models back; LayeredAsk / LayeredText:
/// "can", then the worn ("W type id\tname": the weapon, then body, arms, waist, legs, head) and the looks offered
/// ("O type id\tname": pieces of those types in the box or had once).
void LayeredSet(const std::vector<std::array<int, 3>>& looks);
void LayeredAsk();
std::string LayeredText();

/// (0.4.40, Project Zax) the mod (GPL-3.0: see THIRD_PARTY_NOTICES) when it is the code mod: the options its START
/// menu's Mod Settings keeps in the character's save (zax_mod.h). Found once its options' block is in the
/// running code; read and changed on the emulation thread, once a frame, as its own menu changes them (the save
/// keeps them when the game saves).
struct ZaxModState {
    static constexpr int kOptions = 52;
    bool found = false;   // the code mod's options block is in the running code
    bool saved = false;   // a character is loaded (its choices can change)
    std::uint16_t version = 0;
    std::uint8_t count[kOptions] = {};    // the option's values; 0: this build has no such option
    std::uint8_t initial[kOptions] = {};  // the place it was installed with
    std::uint8_t value[kOptions] = {};    // the place in use: the character's choice, else `initial`
    bool chosen[kOptions] = {};           // the character chose it (else the installed default)
    std::uint8_t wheel = 0;               // the item wheel's switch in the save: 0 not chosen (off), 1 on, 2 off
};
/// Any thread: the last frame's reading.
ZaxModState ZaxModNow();
/// Any thread: option `id` to its value `place`, from the next frame. False without the mod, without a loaded
/// character, or for a place the option doesn't have.
bool ZaxModChoose(int id, int place);
/// Any thread: the item wheel on or off (its switch in the save, as its Radial Menu screen sets it).
bool ZaxModWheel(bool on);

/// The lock-on (the app's long press on L, a controller's right stick click): while on, the quest
/// camera turns toward the Target Cam's monster, else the nearest large one in the hunter's area,
/// every frame, eased; a turn by hand stops it for a moment. Safe from any thread.
void SetLockOn(bool on);
bool LockOn();
/// Whether it is on and the camera followed a monster in the last moment (for the app's light).
bool LockOnFollowing();
/// 1 a living eligible target, 0 none, -1 the local camera has not supplied a recent sample.
int LockTargetAvailable();
/// The Target Cam's monster as the hunt camera saw it last: 1.., 0 none, -1 not seen yet (not in a hunt).
int TargetCamMonster();
/// (Project ZAX) The monster the lock-on follows (its unit in the game's memory), 0 with the lock-on off or with no
/// monster to follow: the app's mark on it (hunt_aids.cpp's LockMark). On the emulation thread.
std::uint32_t LockedMonster();

/// (0.2.0-beta, Zax: «al mantener [Fijar]… cabeza, cola, cuerpo, ala, piernas, algo así tipo Outlanders») The part of
/// the monster the lock-on aims at: the camera turns to it and the app's light sits on it. Any thread.
enum LockPart : int { LOCK_PART_BODY = 0, LOCK_PART_HEAD = 1, LOCK_PART_TAIL = 2, LOCK_PART_LIMB = 3, LOCK_PART_LEGS = 4 };
void SetLockPart(int part);
/// The parts the monster the lock-on follows (or would follow) has: bit n for LockPart n, bit 8 its forelimbs are arms
/// (not wings), bits 12-14 the part chosen now, bit 15 a monster is known. Any thread.
int LockPartsInfo();
/// The point of the chosen part of `monster` in the world, false for its body or a part it has not (the caller then
/// takes its body). On the emulation thread.
bool LockPartPoint(RCtx* ctx, std::uint32_t monster, float* point);

/// The app's swipe on the item bar: turns the bar `steps` items (> 0 to the right, as L+A does; < 0 to the left, as L+Y),
/// one a frame, by the game's own step (the touch screen's swipe on the bar), without L, which also turns the camera
/// behind the hunter. Taken while the bar is on the screen and the hunter may pick an item; a step that can't be taken
/// waits a moment and is dropped. A few wait at most. Safe from any thread.
void ScrollItemBar(int steps);
/// The app's finger held on the item bar: the bar open, its neighbours shown, as while L is held (without L). Any thread.
void HoldItemBarOpen(bool open);

/// A tap on the target camera (the app's tap on its icon, which the single-screen mod puts on the top screen): what the
/// touch screen's panel does with a tap (one monster: on and off; two: the first, the second, off). In a hunt, at the
/// next frame. Also without that panel in the player's layout, where the game alone keeps no Target Cam: the port marks
/// by the panel's rules (hooks.cpp, FreeTargetStep). Any thread.
void TapTargetCamera();

/// The parts of the hunting HUD the player can move (the app's layout editor; hud_<key> = dx dy in mh4u.ini, top-screen
/// pixels to the right and down): the clock, the health and stamina bars, the sharpness, the name plates, the area's
/// map, the target camera (the single-screen mod's) and the item bar, in that order.
// (0.2.0-beta: the weapon's own gauge is a part of its own; 132: the Frenzy virus' mark too, the last)
// (0.2.0-beta 155: the game's own target camera panel and its Signal panel, out of the touch screen: the tenth and
// eleventh)
constexpr int HUD_PART_COUNT = 11;
/// The part's key: "clock", "bars", "sharpness", "party", "map", "target", "items", "weapon", "frenzy", "lock", "signal".
const char* HudPartKey(int part);

/// What the game is doing, for the app's touch controls (docs/research/game-state.md): worked out
/// from the game's memory once a frame on the emulation thread (after the main loop's frame), a
/// copy safe to take from any thread. -1 is "not known" (another version of the game, a place no
/// rule covers yet): the app keeps its own choice then.
struct GameState {
    enum Place { PLACE_UNKNOWN = -1, PLACE_OTHER, PLACE_TOWN, PLACE_QUEST };
    int place = PLACE_UNKNOWN;  // the area on top: a town (the villages and the Gathering Hall), a
                                // quest, or another (the title, the creation, the Arena's equipment)
    int town_panel = -1;        // in a town: the touch screen's page (cLbMain+0x172d5): 2 the town map,
                                // 18 Hunters for Hire, 5 Guild Cards, 8 Gestures, 11 Friends, 0 a page
                                // inside those (docs/research/game-state.md); -1 not known
    int menu = -1;              // 1 a menu or a window of the game's has the buttons (the START menu,
                                // a talk, the World Map, a list), 0 the hunter is played
    int front_end = 0;          // 1 the intro and the title, the choice of a save, the character's
                                // creation (lists the stick moves through: no menu pad there)
    int weapon = -1;            // in a quest: the hunter's class, uWeaponNN in the game's weapon
                                // numbers (1 the sword and shield, 4 the bowguns, 10 the bow)
    int weapon_drawn = -1;      // in a quest: 1 the weapon is out, 0 sheathed
    // (Project ZAX) single-screen mode as the hooks really have it, for the app to follow instead of guessing from the
    // game's region: `single_screen` 1 the touch screen's menus are being drawn on the top screen (the option is on
    // and the game's functions are known), 0 they are not; `single_screen_known` 1 this code library has the
    // addresses the mode needs, 0 it doesn't (the option does nothing then); -1 each before the game's first frame
    int single_screen = -1;
    int single_screen_known = -1;
    int action = -1;            // in a quest: the hunter's action (hunter+0x244, the hunter's virtual 33: 0x43
                                // standing, 0x42 and 0x04 running, 0x05xx a sword and shield's drawn moves...)
    int ranged = 0;             // 1 a bow, 2 a bowgun (light or heavy), 0 anything else
    int bow_type = 0;           // in a quest: the game's Bow Controls, 1 R draws and shoots (X the aiming mode), 0 X
                                // draws and shoots (R aims)
    int item_bar_shown = -1;    // 1 the item bar is drawn at item_bar, 0 it isn't, -1 not known
    int selected_pouch_slot = -1; // usable belt slot, while the local hunter's weapon is sheathed
    float item_bar[4] = {};     // left, top, right, bottom: fractions of the top screen's picture
    int top_width = 400;        // the top screen's picture in the game's pixels (wider with wide_render)
    // (0.2.0-beta, Zax: «trae el mapa, que sea ajustable») the quest's map panel the app draws on the main screen by itself
    // when the touch screen is not shown in a corner (touch_overlay off): its touch-panel slot, -1 none. Its place is
    // hud[4] (the HUD editor's «Mapa»: moved and sized as any part), the panel's two slots cut from the touch screen
    int map_slot = -1;
    // (0.2.0-beta, Zax: «extraigas la función como iconos sin depender de la pantalla inferior») the touch panel taken as
    // the quest's Signal: its slot while a quest's small panels are up, -1 none. The app's «Señal» button taps it there.
    int signal_slot = -1;
    // (0.2.0-beta, Zax: «considera a todos los monstruos») the Target Cam's monster: its row of the game's monster table
    // (the game's numbers of its monsters: 1 Rathian, 2 Rathalos, 15 Great Jaggi...), -1 none chosen or not in a quest.
    // The app's «Cámara de objetivo» button shows that monster's picture (the player's own pack, ZaxPackIcons)
    int target_kind = -1;
    // (0.2.0-beta, Zax: «que se marque y se desmarque con su mira») with none chosen, the monster a tap would choose: the
    // first of the Target Cam's two the hunter has found (as its panel shows it before the tap), -1 none found yet. The
    // button shows it unmarked, and target_kind's with its sight once marked
    int target_next_kind = -1;
    int items_slot = -1;        // quick_items (1.0.1.1): the quest's item shortcuts panel the app shows on the main
                                // screen: its touch-panel slot (0-2 the left column from the top, 3-5 the right one)
                                // while a quest's small panels are up, -1 none (no such panel in the player's layout,
                                // the quest menu or a big panel on the touch screen, out of quests, the option off)
    int items_wide = 0;         // 1 the panel's wide form: that slot and the one beside it (slot + 3)
    int touch_items_slot = -1;  // the same panel on the touch screen now whatever quick_items says (the PC's keys tap
    int touch_items_wide = 0;   // its items): its slot while a quest's small panels are up, -1 none; its wide form
    std::uint32_t frame = 0;    // the game's frame counter when this was worked out
    struct HudPart {
        int shown = 0;          // 1 drawn in the last frames
        int seen = 0;           // drawn at least once since the game started
        float rect[4] = {};     // its art where it is drawn (or, not shown, would be): left, top, right, bottom,
                                // fractions of the top screen's picture
        float scale = 1.0f;
        float pivot[2] = {};     // top-screen pixels, before the user offset
        float offset[2] = {};   // the player's offset (hud_<key>) it is drawn with, top-screen pixels
        // (1.0.2's HUD size is the port's own per-part scale above: `anchor` and `hidden` stay at 0 for its app code)
        float anchor[2] = {};
        int hidden = 0;
    };
    int quest_map_measured = 0;
    int quest_map_panel = 0;   // (0 since 0.4.30: no cut of the touch screen stands in for a top-screen map)
    float map_view[4] = {0,0,400,240};
    HudPart hud[HUD_PART_COUNT];  // HudPartKey's order
};
GameState CurrentGameState();
/// (0.4.59, Project ZAX) The local hunter's health and stamina as the game keeps them, for the app's own bars
/// (zax_vitals_bars: the game's own are drawn off the picture then, zax_vitals.h): his health, the health he can get
/// back (never under it) and its maximum (100 at a quest's start, 150 at most); his stamina and its maximum (150 to
/// 900: 600 is the bar's "100"). `known`: read this frame from a quest's local hunter and within the game's ranges.
/// `hidden`: the player hid the HUD's bars part in the layout editor. `quest`: a number that changes with each quest.
/// As the last game frame read them; all zero with the option off. Safe from any thread.
struct HunterVitals {
    bool known = false;
    bool hidden = false;
    int health = 0, health_max = 0, health_red = 0;
    float stamina = 0, stamina_max = 0;
    std::uint32_t quest = 0;
    /// (0.4.60) what ails him, as the app's bars colour it (zax_vitals_logic.h Blight): 0 nothing, 1 fire, 2 thunder,
    /// 3 water, 4 ice, 5 dragon, 6 poison, 7 blast, 8 paralysis, 9 sleep, 10 stun, 11 Frenzy, 12 bleeding, 13 defense
    /// down, 14 stench, 15 snowman
    int blight = 0;
    /// (0.2.0-beta 171, Zax: «integra esos efectos de estado con los iconos encima») every state the game has on him:
    /// the two words its party list reads for its icons (zax_vitals.h says each bit), 0 when not known
    std::uint32_t ailments = 0, blights = 0;
    /// (0.2.0-beta, Zax: «la espada se rompe al bajar de color») his blade's sharpness, read from the game
    /// (zax_vitals.h): `sharp_known` false with a bow or a bowgun, or out of the game's ranges; the
    /// level (0 red to 6 purple), the points left, and where each colour ends (its cap for the last one), in points
    bool sharp_known = false;
    int sharp_level = 0, sharp_points = 0;
    int sharp_ends[7] = {};
    int effects = 7;  // (0.2.0-beta) the option zax_vitals_fx
};
HunterVitals Vitals();
/// The option zax_vitals_bars as the last game frame had it. Safe from any thread.
bool VitalsBarsOn();
/// (0.4.59) The option zax_vitals_style: 0 «Trenza», 1 «Trenza con brea», 2 «Holo». Safe from any thread.
int VitalsStyle();
/// (0.2.0-beta, Project Zax) The local hunter's weapon as the game itself keeps it, for the touch controls' «Botones
/// vivos» (zax_vivos.h says where each number is and which of the game's own functions shows what it means). Read once
/// a frame; nothing is written to the game. `known`: read this frame from a quest's local hunter and within the game's
/// ranges; all at their defaults otherwise. Safe from any thread.
struct WeaponLive {
    bool known = false;
    int weapon = -1;            // the weapon's kind as the game's HUD takes it (GameState::weapon's numbers; 4 the
                                // heavy bowgun, 6 the light one)
    int form = 0;               // a switch axe or a charge blade: 1 its sword, 0 its axe
    int charge = 0;             // a great sword, a hammer or a bow being charged: the level now (0 to 3)...
    int charge_before = 0;      // ...the level before it (a great sword held too long: 2 after 3)...
    int charge_time = 0;        // ...the time held, in the game's ticks (60 a second)...
    int charge_full = 0;        // ...and, a bow: 1 it is past its last level
    int gauge = 0;              // 0 to 100: the long sword's spirit, the dual blades' demon gauge, the charge blade's
                                // sword energy (30 yellow, 46 red, 72 too much)
    int gauge2 = 0;             // the long sword's aura (1 white, 2 yellow, 3 red); a charge blade: over 0 its shield
                                // is charged (4: about to end)
    int demon = 0;              // the dual blades: bit 0 the demon mode, bit 1 the archdemon mode
    int phial = 0;              // the switch axe's gauge, 0 to 100 (from 42 up the sword can be used)
    int clip = 0;               // rounds loaded (a bowgun), shells (a gunlance) or phials filled (a charge blade)...
    int clip_size = 0;          // ...of this many
    int ammo = 0;               // a bowgun: the kind of ammunition loaded...
    int ammo_left = 0;          // ...and how many of it are left in the pouch
    int coating = 0xff;         // a bow: the coating on the string, 0xff none
    int aim = 0;                // bit 0 the aiming mode is on, bit 1 a quick aim is held
    std::uint32_t condition = 0;  // the hunter's condition word: bits 22, 23, 24 the glaive's red, orange and white
                                // extracts; bit 27 the long sword's gauge is held full
    int weapon_time = 0;        // the weapon's own timer: the long sword's aura and the charge blade's shield run
                                // down on it (the shield from 18000 at most)
    int common_time = 0;        // a gunlance: the wyvern's fire cooling, from 7200 down to 0
    int attack_type = 0;        // a gunlance: % 3 its shells, 0 normal, 1 wide, 2 long
    int kinsect = -1;           // the glaive's kinsect: 0 at rest on the arm, 1 out, -1 not known
    int kinsect_stamina = 0;
    int pl_st = 0;              // the hunter's own state numbers, as the game's code names them (pbw->pl_st, act_st and
    int act_st = 0;             // act_no): which set of moves he is in and which move of it. Handed over as they are:
    int act_no = 0;             // the app uses one only once a hunt's trace has shown what it stands for
    int riding = 0;             // (129) 1: he rides a monster (pw->mEmRideFlag)
};
WeaponLive Weapon();
/// (0.2.0-beta 122, Zax: «quiero recrear este ataque y adaptarlo a nuestros botones») The great sword's new chain, the
/// app's «Menú › Controles › Ataques» (zax_cadena.h): the app says whether it is on and which slash of it the finger
/// holds (0 none, 1 the charge, 2 the strong, 3 the absolute), and when a slash is let go. Any thread.
void GsChainState(bool on, int held);
void GsChainStruck(int step);
/// (122) The finger holds Ataque in a chain's window for step 2 (the strong) or 3 (the absolute): the game is asked for
/// the strong charge as soon as the slash may be followed. 0 drops it.
void GsChainWant(int step);
/// What the chain adds to a hit landing now on a monster: a percentage of the hit's own damage at once (the strong
/// slash's), and in `second_blow` the percentage of it the absolute's second blow takes a moment later (0 none). The
/// game's thread (hunt_aids.cpp).
int GsChainBonus(int* second_blow);
/// The absolute's second blow landed: its pause and flash.
void GsChainImpact();
bool GsChainWanted();
/// The time since the absolute slash's last impact in ms (-1: none in the last 2 s); the hunter's halo: 0 none,
/// 1 white, 2 yellow, 3 orange, 4 red. Any thread.
int GsChainFlashMs();
int GsChainGlow();
/// The hunter's middle in the world while the halo is lit (the game's thread: hunt_aids.cpp places it on the picture).
bool GsChainHunter(float* point);
void SetMapVisibleViewport(float l,float t,float r,float b);
/// Bitmask of the last rendered game frame. Town interact=1, dialog=2,
/// nearby hand-gather/carve=4, selected item count drawn=8, weapon sheathed in quest=16.
int ContextActions();
int ReadDirectMenu(int* geometry);
bool QueueDirectMenu(int serial,int index);
/// The item box's board as the Android side sees it: the lit cell, and a move of ours that the board did not follow.
void ObserveBoard(int col,int row);
void RefuseBoard();

#ifndef __ANDROID__
/// (the PC app's Discord Rich Presence, presence.cpp) the area map's layout the top screen drew last: ui<n>, the map's
/// stage + 280 for most (ui281 the Ancestral Steppe; presence.cpp StageOfLayout), -1 none since ClearMapLayout. Any thread.
int MapLayoutSeen();
void ClearMapLayout();
#endif

/// How many of the port's hook points the code library loaded last didn't have (it was built
/// with an older config/hooks.txt, so the options behind them don't work until it is rebuilt).
int MissingHookPoints();

/// The touch_overlay option: "top-right 30 85" (corner, height in % of the window's, opacity
/// in %), "on" (top right, 30%, 85%) or "off".
ScreenOverlay ParseOverlay(std::string value);

/// The quest's touch panels: six slots of 160x68 touch-screen pixels under a 36-pixel bar, in
/// two columns of three. The map takes two slots one above the other, the target camera one.
constexpr int PANEL_SLOT_WIDTH = 160, PANEL_SLOT_HEIGHT = 68, PANEL_SLOTS_TOP = 36;

/// A touch panel shown on its own over the game in a quest (the map, the target camera):
/// whether it is, its height as a fraction of the window's (0: at the touch overlay's scale)
/// and, when `placed`, where: x and y from 0 (its left or top edge at the window's) to 1 (its
/// right or bottom edge at the window's), fractions of the room the window leaves beside and
/// above it, so that it stays in the window at any size. Not placed, the map goes in the touch
/// overlay's corner and the target camera right under the map (over it if there is no room).
struct PanelView {
    bool on = false;
    float height = 0.0f;
    bool placed = false;
    float x = 1.0f, y = 0.0f;
};

/// The quest_overlay option: "map" (while a quest's touch panels are up, the touch overlay
/// shows the map panel alone, at its own scale), "map 40" (the map 40% of the window's
/// height), "map 40 at 100 0" (and at x = 100%, y = 0%: the top-right corner) or "off".
PanelView ParseQuestOverlay(std::string value);
/// The target_overlay option: "on" (with the map, the target camera panel in a view of its
/// own beside it), "on 12" (12% of the window's height), "on 12 at 100 20" or "off".
PanelView ParseTargetOverlay(std::string value);
/// The options' text for these ("map 40 at 100 0", "on", "off"), numbers to 0.1%.
std::string FormatQuestOverlay(const PanelView& map);
std::string FormatTargetOverlay(const PanelView& target);

/// Where a panel's view goes in the end: its height (a fraction of the window's) and its place
/// (as PanelView's x and y).
struct Placement {
    float height = 0.0f, x = 1.0f, y = 0.0f;
};
Placement MapPlacement(const ScreenOverlay& touch, const PanelView& map);
Placement TargetPlacement(const ScreenOverlay& touch, const PanelView& map,
                          const PanelView& target);

/// The touch overlay `touch` cut down to the quest's map in touch-panel slot `map_slot` (0-2
/// the left column from the top, 3-5 the right one), placed as `map` says, and with
/// `target_slot` >= 0 the target camera panel in that slot as a further view placed as
/// `target` says.
ScreenOverlay QuestOverlay(const ScreenOverlay& touch, int map_slot, const PanelView& map,
                           int target_slot = -1, const PanelView& target = {});

/// The app's layout editor: while on, the touch overlay shows the map and the target camera
/// as in a quest (in the slots a quest last had them, else the default panel layout's), even
/// outside quests. Call it on the emulation thread.
void SetLayoutEditing(bool on);

/// What the touch overlay shows in a quest (quest_overlay), worked out once a frame. The map
/// alone while the quest's small touch panels are up; the whole touch screen while the quest
/// menu or a big panel is on it (both take taps), when the panels have no map, and once the
/// panels have been gone from the touch screen for a while (the quest is over). Through
/// shorter breaks, a change of area or a cutscene, and while someone talks (the panels stay
/// on the touch screen but don't run), it keeps what it shows, so that the corner doesn't jump
/// between the two. A change shows once it has lasted a moment. Times are emulated seconds,
/// so the frame rate makes no difference.
class QuestOverlayChoice {
public:
    static constexpr double SETTLE = 0.1;  // a change shows once it has lasted this long
    static constexpr double HOLD = 5.0;    // without the panels this long: out of the quest
    static constexpr int FREE = -2;        // `forced`: no slot forced

    /// One frame at `time`: `panels` whether the small panels ran, with the map in `map_slot`
    /// (-1 none); `map_drawn` whether the map panel was drawn on the touch screen all the same;
    /// `touch_ui` whether the quest menu or a big panel was up. `forced` overrides the choice
    /// (-1: the whole touch screen). Returns true when Shown() changes.
    bool Update(double time, bool panels, int map_slot, bool map_drawn, bool touch_ui, int forced = FREE);

    /// The map's slot the overlay shows, or -1 for the whole touch screen.
    int Shown() const {
        return shown;
    }

private:
    int shown = -1;
    int next = -1;           // what the frames since `next_since` asked for
    double next_since = 0;
    bool panels_seen = false;
    double panels_last = 0;  // when the small panels last ran or were drawn
};

} // namespace Port::Hooks
